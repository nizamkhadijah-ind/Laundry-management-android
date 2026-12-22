package com.nizamkhadijah.laundrymanagement.domain.attachment

import java.util.Collections
import java.util.IdentityHashMap
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.locks.ReentrantLock
import kotlin.concurrent.withLock
import kotlin.coroutines.CoroutineContext
import kotlin.coroutines.coroutineContext
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout

/**
 * High-level lifecycle phase of the [AttachmentOperationCoordinator] snapshot gate.
 */
enum class AttachmentOperationPhase {
    IDLE,
    DRAINING,
    SNAPSHOT_ACTIVE
}

/**
 * Immutable UI- and diagnostics-observable snapshot of the attachment coordination gate.
 */
data class AttachmentCoordinatorState(
    val phase: AttachmentOperationPhase = AttachmentOperationPhase.IDLE,
    val activeOperationCount: Int = 0,
    val isAcceptingOperations: Boolean = true,
    val isSnapshotRequested: Boolean = false
) {
    val isSnapshotActive: Boolean
        get() = phase == AttachmentOperationPhase.SNAPSHOT_ACTIVE

    val isBlockingNewOperations: Boolean
        get() = phase != AttachmentOperationPhase.IDLE || !isAcceptingOperations
}

/**
 * Thrown when a normal attachment operation or concurrent snapshot request is rejected
 * because snapshot draining or exclusive snapshot execution is currently in progress.
 */
class AttachmentSnapshotInProgressException(
    message: String = "Operasi lampiran sementara ditolak karena snapshot/backup sedang berlangsung."
) : IllegalStateException(message)

/**
 * Thrown when an exclusive snapshot request exceeds its drain timeout while waiting for
 * in-flight normal attachment operations to finish.
 */
class AttachmentSnapshotTimeoutException(
    message: String
) : IllegalStateException(message)

/**
 * Thrown when a coroutine attempts to acquire exclusive snapshot access while already
 * holding an active normal operation lease or snapshot token on the same coordinator.
 */
class AttachmentSnapshotReentrantException(
    message: String = "Tidak dapat mengambil akses snapshot saat lease operasi lampiran aktif masih dipegang."
) : IllegalStateException(message)

/**
 * Thrown when an explicit [AttachmentOperationAccess] handle is invalid, belongs to a
 * different [AttachmentOperationCoordinator] or operation, has expired, or is missing
 * from the active coroutine context.
 */
class AttachmentOperationLeaseException(
    message: String
) : IllegalStateException(message)

/**
 * Opaque, non-releasable proof of an active lease owned by a specific
 * [AttachmentOperationCoordinator] invocation.
 *
 * Pass this handle explicitly from a suspending operation to a nested blocking helper or
 * sub-operation via [AttachmentOperationCoordinator.withAttachmentOperationBlocking] or
 * [AttachmentOperationCoordinator.withAttachmentOperation] so the nested call inherits the
 * parent lease without acquiring a second lease or relying on [ThreadLocal].
 *
 * External callers cannot construct, forge, or manually release this handle. It is
 * invalidated automatically when its issuing operation exits (normally, via exception,
 * or via cancellation).
 */
sealed interface AttachmentOperationAccess {
    /**
     * Snapshot flag indicating whether this handle is currently valid for diagnostics.
     * Authoritative admission checks are always performed under coordinator state locks.
     */
    val isActive: Boolean
}

/**
 * Coroutine-safe shared attachment operation gate and exclusive snapshot coordinator (M6-01B-25).
 *
 * Intended to be shared as a single instance via `AppContainer` between `AttachmentRepository`
 * and future backup/snapshot components so normal attachment file/metadata operations cannot
 * interleave with exclusive snapshot operations.
 *
 * Concurrency & coordination policy:
 * - Multiple normal attachment operations run concurrently under shared leases when [phase] is
 *   [AttachmentOperationPhase.IDLE] (file state serialization is handled by repository mutexes
 *   and unique staged file paths).
 * - Exclusive snapshot operations close admission immediately ([AttachmentOperationPhase.DRAINING]),
 *   wait for in-flight normal operations (including borrowed sub-calls) to drain within
 *   `timeoutMillis`, and enter [AttachmentOperationPhase.SNAPSHOT_ACTIVE] once active count reaches 0.
 * - While draining or snapshot-active, new normal operations and competing snapshot requests fail
 *   immediately with [AttachmentSnapshotInProgressException].
 * - All leases and snapshot gates release reliably on normal exit, exception, timeout, and
 *   coroutine cancellation without global mutable state, [ThreadLocal], or detached coroutines.
 *
 * Lock ordering contract (never invert):
 * 1. Session validation / session lease (if required)
 * 2. Database operation lease (`DatabaseOperationCoordinator`)
 * 3. Attachment operation lease ([AttachmentOperationCoordinator])
 * 4. Repository-local mutex
 * 5. `ProcessAuthSessionStore.stateLock` via its public API
 * 6. Room transaction (`withTransaction` / `runInTransaction`)
 *
 * Internal lock order inside this coordinator is strictly `publishLock -> stateLock`;
 * neither lock is ever held across caller blocks, suspension points, or file I/O.
 */
class AttachmentOperationCoordinator(
    private val defaultSnapshotTimeoutMillis: Long = DEFAULT_SNAPSHOT_TIMEOUT_MILLIS
) {
    init {
        require(defaultSnapshotTimeoutMillis > 0L) {
            "defaultSnapshotTimeoutMillis must be > 0, got $defaultSnapshotTimeoutMillis"
        }
    }

    private val stateLock = ReentrantLock()
    private val publishLock = ReentrantLock()
    private val contextKey = object : CoroutineContext.Key<LeaseContextElement> {}

    private var phase: AttachmentOperationPhase = AttachmentOperationPhase.IDLE
    private var acceptingOperations: Boolean = true
    private val activeLeases: MutableSet<OperationLease> =
        Collections.newSetFromMap(IdentityHashMap())
    private var activeSnapshotToken: SnapshotToken? = null
    private var drainDeferred: CompletableDeferred<Unit>? = null

    private val _operationState = MutableStateFlow(AttachmentCoordinatorState())
    val operationState: StateFlow<AttachmentCoordinatorState> = _operationState.asStateFlow()

    val activeOperationCount: Int
        get() = stateLock.withLock { activeLeases.size }

    /**
     * Executes a suspending normal attachment operation under a shared operation lease.
     *
     * Nested calls within the same structured coroutine context reuse the active lease
     * (or active exclusive snapshot ownership) without double-counting or deadlocking
     * when a snapshot request begins draining.
     *
     * @throws AttachmentSnapshotInProgressException if snapshot draining or active snapshot is in progress.
     */
    suspend fun <T> withAttachmentOperation(block: suspend () -> T): T {
        val existing = coroutineContext[contextKey]
        if (existing != null && existing.isActive()) {
            return block()
        }

        val lease = tryAcquireOperationLease()
            ?: throw AttachmentSnapshotInProgressException()
        val access = LeaseAccessHandle(owner = this, token = lease)

        return try {
            withContext(LeaseContextElement(key = contextKey, access = access)) {
                block()
            }
        } finally {
            invalidateAccess(access)
            releaseOperationLease(lease)
        }
    }

    /**
     * Executes a suspending normal attachment operation and exposes an explicit, opaque
     * [AttachmentOperationAccess] handle scoped strictly to [block]'s lifetime.
     *
     * @throws AttachmentSnapshotInProgressException if snapshot draining or active snapshot is in progress.
     */
    suspend fun <T> withAttachmentOperationWithAccess(
        block: suspend (AttachmentOperationAccess) -> T
    ): T {
        val existing = coroutineContext[contextKey]
        if (existing != null && existing.isActive()) {
            val childAccess = LeaseAccessHandle(owner = this, token = existing.token)
            return try {
                withContext(LeaseContextElement(key = contextKey, access = childAccess)) {
                    block(childAccess)
                }
            } finally {
                invalidateAccess(childAccess)
            }
        }

        val lease = tryAcquireOperationLease()
            ?: throw AttachmentSnapshotInProgressException()
        val access = LeaseAccessHandle(owner = this, token = lease)

        return try {
            withContext(LeaseContextElement(key = contextKey, access = access)) {
                block(access)
            }
        } finally {
            invalidateAccess(access)
            releaseOperationLease(lease)
        }
    }

    /**
     * Executes a suspending attachment sub-operation after verifying that [access] is valid,
     * active, belongs to this coordinator, and matches the enclosing coroutine's active lease.
     *
     * @throws AttachmentOperationLeaseException if [access] is invalid, expired, from another
     *         coordinator, or does not match the current coroutine's active lease.
     */
    suspend fun <T> withAttachmentOperation(
        access: AttachmentOperationAccess,
        block: suspend () -> T
    ): T {
        val handle = validateAccessForSuspend(access)
        val borrowed = beginBorrow(handle)
        return try {
            block()
        } finally {
            endBorrow(borrowed.token)
        }
    }

    /**
     * Returns the explicit [AttachmentOperationAccess] handle bound to the current coroutine's
     * active operation or snapshot lease on this coordinator.
     *
     * @throws AttachmentOperationLeaseException if no active lease exists in the current
     *         coroutine context for this coordinator.
     */
    suspend fun currentOperationAccess(): AttachmentOperationAccess {
        val existing = coroutineContext[contextKey]
        if (existing == null || !existing.isActive()) {
            throw AttachmentOperationLeaseException(
                "Tidak ada lease operasi lampiran aktif pada coroutine ini."
            )
        }
        return existing.access
    }

    /**
     * Executes a synchronous standalone attachment operation under a new shared operation lease.
     * Fails immediately with [AttachmentSnapshotInProgressException] if a snapshot is draining
     * or active; never blocks waiting on the gate.
     */
    fun <T> withAttachmentOperationBlocking(block: () -> T): T {
        val lease = tryAcquireOperationLease()
            ?: throw AttachmentSnapshotInProgressException()

        return try {
            block()
        } finally {
            releaseOperationLease(lease)
        }
    }

    /**
     * Executes a synchronous attachment sub-operation by explicitly inheriting an active parent
     * [AttachmentOperationAccess] handle instead of acquiring a second lease.
     *
     * @throws AttachmentOperationLeaseException if [access] is invalid, from another coordinator,
     *         or no longer active.
     */
    fun <T> withAttachmentOperationBlocking(
        access: AttachmentOperationAccess,
        block: () -> T
    ): T {
        val borrowed = beginBorrow(access)
        return try {
            block()
        } finally {
            endBorrow(borrowed.token)
        }
    }

    /**
     * Acquires exclusive snapshot/backup coordination access by closing the admission gate and
     * waiting for all in-flight normal attachment operations to finish.
     *
     * @throws IllegalArgumentException if [timeoutMillis] is not positive.
     * @throws AttachmentSnapshotReentrantException if the current coroutine already holds
     *         an active operation lease or snapshot token for this coordinator.
     * @throws AttachmentSnapshotInProgressException if another snapshot request is
     *         already draining or active.
     * @throws AttachmentSnapshotTimeoutException if draining active operations times out.
     */
    suspend fun <T> withSnapshotOperation(
        timeoutMillis: Long = defaultSnapshotTimeoutMillis,
        block: suspend () -> T
    ): T = withSnapshotOperationWithAccess(timeoutMillis = timeoutMillis) { _ ->
        block()
    }

    /**
     * Acquires exclusive snapshot/backup coordination access and exposes an explicit, opaque
     * [AttachmentOperationAccess] handle scoped strictly to [block]'s lifetime.
     */
    suspend fun <T> withSnapshotOperationWithAccess(
        timeoutMillis: Long = defaultSnapshotTimeoutMillis,
        block: suspend (AttachmentOperationAccess) -> T
    ): T {
        require(timeoutMillis > 0L) {
            "timeoutMillis must be > 0, got $timeoutMillis"
        }

        val existing = coroutineContext[contextKey]
        if (existing != null && existing.isActive()) {
            val message = if (existing.isSnapshot) {
                "Snapshot lampiran tidak dapat diambil ulang saat akses eksklusif masih aktif."
            } else {
                "Snapshot lampiran tidak dapat diambil saat coroutine masih memegang operation lease."
            }
            throw AttachmentSnapshotReentrantException(message)
        }

        val acquisition = tryBeginSnapshot()
            ?: throw AttachmentSnapshotInProgressException(
                "Permintaan snapshot lampiran ditolak karena snapshot lain sedang berlangsung."
            )
        val access = LeaseAccessHandle(owner = this, token = acquisition.token)

        return try {
            val deferred = acquisition.drainDeferred
            if (deferred != null) {
                try {
                    withTimeout(timeoutMillis) {
                        deferred.await()
                    }
                } catch (_: TimeoutCancellationException) {
                    val remaining = activeOperationCount
                    throw AttachmentSnapshotTimeoutException(
                        "Snapshot lampiran dibatalkan setelah batas waktu ${timeoutMillis}ms " +
                            "karena masih ada $remaining operasi lampiran aktif."
                    )
                }
                promoteToSnapshotActive(acquisition.token)
            }

            withContext(LeaseContextElement(key = contextKey, access = access)) {
                block(access)
            }
        } finally {
            invalidateAccess(access)
            releaseSnapshotToken(acquisition.token)
        }
    }

    private suspend fun validateAccessForSuspend(access: AttachmentOperationAccess): LeaseAccessHandle {
        if (access !is LeaseAccessHandle) {
            throw AttachmentOperationLeaseException(
                "Akses lease lampiran tidak dikenali atau tidak berasal dari coordinator."
            )
        }
        if (access.owner !== this) {
            throw AttachmentOperationLeaseException(
                "Akses lease berasal dari AttachmentOperationCoordinator yang berbeda."
            )
        }
        val existing = coroutineContext[contextKey]
        if (existing == null || !existing.isActive()) {
            throw AttachmentOperationLeaseException(
                "Akses lease tidak dapat digunakan di luar operasi induk yang aktif."
            )
        }
        if (existing.token !== access.token) {
            throw AttachmentOperationLeaseException(
                "Akses lease berasal dari operasi lain dan tidak sesuai dengan coroutine ini."
            )
        }
        return access
    }

    private fun beginBorrow(access: AttachmentOperationAccess): LeaseAccessHandle {
        if (access !is LeaseAccessHandle) {
            throw AttachmentOperationLeaseException(
                "Akses lease lampiran tidak dikenali atau tidak berasal dari coordinator."
            )
        }
        if (access.owner !== this) {
            throw AttachmentOperationLeaseException(
                "Akses lease berasal dari AttachmentOperationCoordinator yang berbeda."
            )
        }
        val token = access.token
        stateLock.withLock {
            if (!access.isScopeActive()) {
                throw AttachmentOperationLeaseException(
                    "Akses lease lampiran sudah berakhir karena lingkup operasi induk telah selesai."
                )
            }
            if (token.isClosing()) {
                throw AttachmentOperationLeaseException(
                    "Akses lease lampiran sudah kedaluwarsa atau telah dilepas."
                )
            }
            val isLive = when (token) {
                is OperationLease -> activeLeases.contains(token)
                is SnapshotToken ->
                    activeSnapshotToken === token &&
                        phase == AttachmentOperationPhase.SNAPSHOT_ACTIVE
            }
            if (!isLive) {
                throw AttachmentOperationLeaseException(
                    "Akses lease lampiran tidak lagi aktif."
                )
            }
            token.activeBorrowCount += 1
        }
        return access
    }

    private fun endBorrow(token: LeaseToken) {
        var shouldPublish = false
        var deferredToComplete: CompletableDeferred<Unit>? = null
        stateLock.withLock {
            if (token.activeBorrowCount > 0) {
                token.activeBorrowCount -= 1
            }
            if (token.isClosing() && token.activeBorrowCount == 0) {
                when (token) {
                    is OperationLease -> {
                        val removed = activeLeases.remove(token)
                        if (removed) {
                            shouldPublish = true
                            if (phase == AttachmentOperationPhase.DRAINING && activeLeases.isEmpty()) {
                                deferredToComplete = drainDeferred
                            }
                        }
                    }

                    is SnapshotToken -> {
                        if (activeSnapshotToken === token) {
                            activeSnapshotToken = null
                            drainDeferred = null
                            phase = AttachmentOperationPhase.IDLE
                            acceptingOperations = true
                            shouldPublish = true
                        }
                    }
                }
            }
        }
        if (shouldPublish) {
            publishCurrentState()
        }
        deferredToComplete?.complete(Unit)
    }

    private fun invalidateAccess(access: LeaseAccessHandle) {
        stateLock.withLock {
            access.markScopeInactive()
        }
    }

    private fun tryAcquireOperationLease(): OperationLease? {
        val lease = stateLock.withLock {
            if (!acceptingOperations || phase != AttachmentOperationPhase.IDLE) {
                return null
            }
            OperationLease(owner = this).also { created ->
                activeLeases.add(created)
            }
        }
        publishCurrentState()
        return lease
    }

    private fun releaseOperationLease(lease: OperationLease) {
        if (lease.owner !== this || !lease.markClosing()) {
            return
        }
        var removed = false
        val deferredToComplete: CompletableDeferred<Unit>?
        stateLock.withLock {
            if (lease.activeBorrowCount > 0) {
                // Keep lease registered until already-admitted borrows finish so exclusive
                // snapshot cannot overlap active work. New borrows fail because isClosing() is true.
                return
            }
            removed = activeLeases.remove(lease)
            deferredToComplete = if (
                removed && phase == AttachmentOperationPhase.DRAINING && activeLeases.isEmpty()
            ) {
                drainDeferred
            } else {
                null
            }
        }
        if (removed) {
            publishCurrentState()
            deferredToComplete?.complete(Unit)
        }
    }

    private fun tryBeginSnapshot(): SnapshotAcquisition? {
        val acquisition = stateLock.withLock {
            if (activeSnapshotToken != null ||
                phase != AttachmentOperationPhase.IDLE ||
                !acceptingOperations
            ) {
                return null
            }
            val token = SnapshotToken(owner = this)
            activeSnapshotToken = token
            acceptingOperations = false
            val deferred = if (activeLeases.isEmpty()) {
                phase = AttachmentOperationPhase.SNAPSHOT_ACTIVE
                drainDeferred = null
                null
            } else {
                phase = AttachmentOperationPhase.DRAINING
                CompletableDeferred<Unit>().also { drainDeferred = it }
            }
            SnapshotAcquisition(token = token, drainDeferred = deferred)
        }
        publishCurrentState()
        return acquisition
    }

    private fun promoteToSnapshotActive(token: SnapshotToken) {
        val shouldThrow = stateLock.withLock {
            if (activeSnapshotToken !== token || !token.isActive()) {
                return
            }
            if (activeLeases.isNotEmpty()) {
                true
            } else {
                drainDeferred = null
                phase = AttachmentOperationPhase.SNAPSHOT_ACTIVE
                false
            }
        }
        if (shouldThrow) {
            throw AttachmentSnapshotTimeoutException(
                "Snapshot lampiran gagal memperoleh akses eksklusif karena masih ada operasi aktif."
            )
        }
        publishCurrentState()
    }

    private fun releaseSnapshotToken(token: SnapshotToken) {
        if (token.owner !== this || !token.markClosing()) {
            return
        }
        var changed = false
        stateLock.withLock {
            if (token.activeBorrowCount > 0) {
                return
            }
            if (activeSnapshotToken === token) {
                activeSnapshotToken = null
                drainDeferred = null
                phase = AttachmentOperationPhase.IDLE
                acceptingOperations = true
                changed = true
            }
        }
        if (changed) {
            publishCurrentState()
        }
    }

    private fun publishCurrentState() {
        // Strict lock order: publishLock -> stateLock.
        // stateLock is never held while MutableStateFlow notifies collectors.
        publishLock.withLock {
            val snapshot = stateLock.withLock { buildCoordinatorStateLocked() }
            _operationState.value = snapshot
        }
    }

    private fun buildCoordinatorStateLocked(): AttachmentCoordinatorState = AttachmentCoordinatorState(
        phase = phase,
        activeOperationCount = activeLeases.size,
        isAcceptingOperations = acceptingOperations,
        isSnapshotRequested = activeSnapshotToken != null
    )

    private sealed class LeaseToken(val owner: AttachmentOperationCoordinator) {
        private val closing = AtomicBoolean(false)

        // Guarded by owner.stateLock.
        var activeBorrowCount: Int = 0

        fun isClosing(): Boolean = closing.get()
        fun isActive(): Boolean = !closing.get()
        fun markClosing(): Boolean = closing.compareAndSet(false, true)
    }

    private class OperationLease(owner: AttachmentOperationCoordinator) : LeaseToken(owner)

    private class SnapshotToken(owner: AttachmentOperationCoordinator) : LeaseToken(owner)

    private class LeaseAccessHandle(
        val owner: AttachmentOperationCoordinator,
        val token: LeaseToken
    ) : AttachmentOperationAccess {
        private val scopeActive = AtomicBoolean(true)

        override val isActive: Boolean
            get() = scopeActive.get() && token.isActive()

        fun isScopeActive(): Boolean = scopeActive.get()

        fun markScopeInactive() {
            scopeActive.set(false)
        }

        override fun toString(): String = "AttachmentOperationAccess(active=$isActive)"
    }

    private class SnapshotAcquisition(
        val token: SnapshotToken,
        val drainDeferred: CompletableDeferred<Unit>?
    )

    private class LeaseContextElement(
        override val key: CoroutineContext.Key<LeaseContextElement>,
        val access: LeaseAccessHandle
    ) : CoroutineContext.Element {
        val token: LeaseToken
            get() = access.token

        val isSnapshot: Boolean
            get() = token is SnapshotToken

        fun isActive(): Boolean = access.isScopeActive() && token.isActive()
    }

    companion object {
        const val DEFAULT_SNAPSHOT_TIMEOUT_MILLIS: Long = 15_000L
    }
}
