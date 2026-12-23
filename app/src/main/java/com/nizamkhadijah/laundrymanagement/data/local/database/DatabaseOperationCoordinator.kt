package com.nizamkhadijah.laundrymanagement.data.local.database

import android.os.Looper
import java.util.Collections
import java.util.IdentityHashMap
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.locks.ReentrantLock
import kotlin.concurrent.withLock
import kotlin.coroutines.CoroutineContext
import kotlin.coroutines.coroutineContext
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.buffer
import kotlinx.coroutines.flow.channelFlow
import kotlinx.coroutines.job
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout

/**
 * High-level lifecycle phase of the [DatabaseOperationCoordinator] maintenance gate.
 */
enum class DatabaseMaintenancePhase {
    IDLE,
    DRAINING,
    MAINTENANCE_ACTIVE
}

/**
 * Immutable UI-observable snapshot of the database maintenance gate.
 */
data class DatabaseMaintenanceState(
    val phase: DatabaseMaintenancePhase = DatabaseMaintenancePhase.IDLE,
    val activeOperationCount: Int = 0,
    val isAcceptingOperations: Boolean = true,
    val isMaintenanceRequested: Boolean = false
) {
    val isMaintenanceActive: Boolean
        get() = phase == DatabaseMaintenancePhase.MAINTENANCE_ACTIVE

    val isBlockingNewOperations: Boolean
        get() = phase != DatabaseMaintenancePhase.IDLE || !isAcceptingOperations
}

/**
 * Thrown when a new database operation or concurrent maintenance request is rejected
 * because maintenance draining or exclusive maintenance is currently in progress.
 */
class DatabaseMaintenanceInProgressException(
    message: String = "Operasi database sementara ditolak karena maintenance sedang berlangsung."
) : IllegalStateException(message)

/**
 * Thrown when a maintenance request exceeds its drain timeout while waiting for
 * in-flight database operations to finish.
 */
class DatabaseMaintenanceTimeoutException(
    message: String
) : IllegalStateException(message)

/**
 * Thrown when a coroutine attempts to acquire exclusive maintenance access while
 * already holding an active operation lease or maintenance lease on the same coordinator.
 */
class DatabaseMaintenanceReentrantException(
    message: String = "Tidak dapat mengambil akses maintenance saat lease aktif masih dipegang."
) : IllegalStateException(message)

/**
 * Thrown when [DatabaseOperationCoordinator.withDatabaseOperationBlocking] is invoked
 * on the Android main thread.
 */
class DatabaseMainThreadAccessException(
    message: String = "Operasi database blocking tidak boleh dijalankan pada main thread."
) : IllegalStateException(message)

/**
 * Thrown when an explicit [DatabaseOperationAccess] handle is invalid, belongs to a
 * different [DatabaseOperationCoordinator] or operation, has expired, or is missing
 * from the active coroutine context.
 */
class DatabaseOperationLeaseException(
    message: String
) : IllegalStateException(message)

/**
 * Opaque, non-releasable proof of an active lease owned by a specific
 * [DatabaseOperationCoordinator] invocation.
 *
 * Pass this handle explicitly from a suspending operation to a nested blocking operation
 * via [DatabaseOperationCoordinator.withDatabaseOperationBlocking] so the blocking call
 * inherits the parent lease without acquiring a second lease or relying on [ThreadLocal].
 *
 * External callers cannot construct, forge, or manually release this handle. It is
 * invalidated automatically when its issuing operation exits (normally, via exception,
 * or via cancellation).
 */
sealed interface DatabaseOperationAccess {
    /**
     * Snapshot flag indicating whether this handle is currently valid for diagnostics.
     * Authoritative admission checks are always performed under coordinator state locks.
     */
    val isActive: Boolean
}

/**
 * Coroutine-safe database access gate and exclusive maintenance coordinator (M6-01A / M6-01A-FIX).
 *
 * Responsibilities:
 * - Tracks active database operation leases using unique, owner-bound tokens (never thread identity
 *   or [ThreadLocal]).
 * - Supports explicit, safe lease inheritance across suspend-to-blocking boundaries via opaque
 *   [DatabaseOperationAccess] handles.
 * - Rejects new operations immediately once maintenance closes the admission gate, avoiding
 *   starvation from continuously arriving work.
 * - Drains all currently active operations (including any in-flight borrowed blocking calls)
 *   before entering exclusive maintenance without interrupting active Room transactions,
 *   closing/reopening [AppDatabase], or changing SQLite drivers/compatibility mode.
 * - Reopens the admission gate reliably on normal completion, drain timeout, exception,
 *   or coroutine cancellation.
 *
 * Lock ordering contract (never invert):
 * 1. Session validation / session lease (if required)
 * 2. Database operation lease ([DatabaseOperationCoordinator])
 * 3. Attachment operation coordinator (if required)
 * 4. Repository-local mutex
 * 5. `ProcessAuthSessionStore.stateLock` via its public API
 * 6. Room transaction (`withTransaction` / `runInTransaction`)
 *
 * Internal lock order inside this coordinator is strictly `publishLock -> stateLock`;
 * neither lock is ever held across caller blocks, suspension points, or I/O.
 *
 * Scope & usage limitations:
 * - This foundation does NOT automatically protect DAOs or repositories that have not yet
 *   been wired through this coordinator.
 * - Wrapping a Flow factory call does NOT protect reactive Room Flow queries, because Room
 *   re-executes queries upon invalidation outside the factory scope. Flow integration must
 *   be designed explicitly in a later milestone.
 * - The zero-access overload [withDatabaseOperationBlocking] cannot inspect [CoroutineContext]
 *   and therefore cannot inherit an enclosing lease automatically. When calling blocking work
 *   from inside [withDatabaseOperation] or [withMaintenance], obtain a [DatabaseOperationAccess]
 *   handle (via [withDatabaseOperationWithAccess], [withMaintenanceWithAccess], or
 *   [currentOperationAccess]) and pass it explicitly to `withDatabaseOperationBlocking(access)`.
 * - Do not launch detached/unstructured coroutines or retain [DatabaseOperationAccess] handles
 *   beyond the lifetime of the enclosing operation block.
 */
class DatabaseOperationCoordinator(
    private val defaultMaintenanceTimeoutMillis: Long = DEFAULT_MAINTENANCE_TIMEOUT_MILLIS,
    private val isMainThread: () -> Boolean = ::isRunningOnMainThread
) {
    init {
        require(defaultMaintenanceTimeoutMillis > 0L) {
            "defaultMaintenanceTimeoutMillis must be > 0, got $defaultMaintenanceTimeoutMillis"
        }
    }

    private val stateLock = ReentrantLock()
    private val publishLock = ReentrantLock()
    private val contextKey = object : CoroutineContext.Key<LeaseContextElement> {}

    private var phase: DatabaseMaintenancePhase = DatabaseMaintenancePhase.IDLE
    private var acceptingOperations: Boolean = true
    private val activeLeases: MutableSet<OperationLease> =
        Collections.newSetFromMap(IdentityHashMap())
    private var activeMaintenanceToken: MaintenanceToken? = null
    private var drainDeferred: CompletableDeferred<Unit>? = null
    private var idleSignal: CompletableDeferred<Unit>? = null

    private val _maintenanceState = MutableStateFlow(DatabaseMaintenanceState())
    val maintenanceState: StateFlow<DatabaseMaintenanceState> = _maintenanceState.asStateFlow()

    val activeOperationCount: Int
        get() = stateLock.withLock { activeLeases.size }

    /**
     * Executes a suspending database operation under a shared operation lease.
     *
     * Nested calls within the same structured coroutine context reuse the active lease
     * (or active exclusive maintenance ownership) without double-counting or deadlocking
     * when maintenance begins draining.
     *
     * @throws DatabaseMaintenanceInProgressException if maintenance has closed the admission gate.
     */
    suspend fun <T> withDatabaseOperation(block: suspend () -> T): T {
        val existing = coroutineContext[contextKey]
        if (existing != null && existing.isActive()) {
            return block()
        }

        val lease = tryAcquireOperationLease()
            ?: throw DatabaseMaintenanceInProgressException()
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
     * Executes a suspending database operation and exposes an explicit, opaque
     * [DatabaseOperationAccess] handle scoped strictly to [block]'s lifetime.
     *
     * Pass this handle explicitly to [withDatabaseOperationBlocking] when performing
     * synchronous work nested inside [block] (including across dispatcher switches such
     * as `withContext(Dispatchers.IO)`).
     *
     * If called inside an already active operation or maintenance block on this coordinator,
     * a child handle bound to the enclosing lease is issued and invalidated when [block] exits
     * without releasing the enclosing lease prematurely.
     *
     * @throws DatabaseMaintenanceInProgressException if maintenance has closed the admission gate.
     */
    suspend fun <T> withDatabaseOperationWithAccess(
        block: suspend (DatabaseOperationAccess) -> T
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
            ?: throw DatabaseMaintenanceInProgressException()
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
     * Executes a suspending database operation after verifying that [access] is valid,
     * active, belongs to this coordinator, and matches the enclosing coroutine's active lease.
     *
     * Prevents cross-coordinator and cross-operation lease reuse at suspend boundaries.
     *
     * @throws DatabaseOperationLeaseException if [access] is invalid, expired, from another
     *         coordinator, or does not match the current coroutine's active lease.
     */
    suspend fun <T> withDatabaseOperation(
        access: DatabaseOperationAccess,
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
     * Returns the explicit [DatabaseOperationAccess] handle bound to the current coroutine's
     * active operation or maintenance lease on this coordinator.
     *
     * @throws DatabaseOperationLeaseException if no active lease exists in the current
     *         coroutine context for this coordinator.
     */
    suspend fun currentOperationAccess(): DatabaseOperationAccess {
        val existing = coroutineContext[contextKey]
        if (existing == null || !existing.isActive()) {
            throw DatabaseOperationLeaseException(
                "Tidak ada lease operasi database aktif pada coroutine ini."
            )
        }
        return existing.access
    }

    /**
     * Executes a synchronous standalone database operation under a new shared operation lease.
     *
     * Never performs a blocking wait on the admission gate or on the main thread:
     * - Throws [DatabaseMainThreadAccessException] immediately if called on the main thread.
     * - Throws [DatabaseMaintenanceInProgressException] immediately if maintenance has closed
     *   the admission gate.
     *
     * When calling blocking work from inside an active [withDatabaseOperation] or
     * [withMaintenance] block, use the overload accepting an explicit
     * [DatabaseOperationAccess] instead so the call inherits the parent lease safely.
     */
    fun <T> withDatabaseOperationBlocking(block: () -> T): T {
        if (isMainThread()) {
            throw DatabaseMainThreadAccessException()
        }

        val lease = tryAcquireOperationLease()
            ?: throw DatabaseMaintenanceInProgressException()

        return try {
            block()
        } finally {
            releaseOperationLease(lease)
        }
    }

    /**
     * Executes a synchronous database operation by explicitly inheriting an active parent
     * [DatabaseOperationAccess] lease instead of acquiring a new lease.
     *
     * This avoids rejection during maintenance draining and prevents double-counting without
     * using [ThreadLocal] or relying on thread identity (safe across `withContext(Dispatchers.IO)`).
     *
     * Guarantees:
     * - Rejects main-thread invocations immediately with [DatabaseMainThreadAccessException].
     * - Rejects unrecognized, cross-coordinator, invalidated, or expired handles immediately
     *   with [DatabaseOperationLeaseException].
     * - Tracks the in-flight borrow atomically so maintenance cannot enter `MAINTENANCE_ACTIVE`
     *   while [block] is still executing, even if the parent scope begins closing concurrently.
     * - Releases the borrow reliably in `finally` on normal exit or exception.
     *
     * @throws DatabaseMainThreadAccessException if called on the main thread.
     * @throws DatabaseOperationLeaseException if [access] is invalid, from another coordinator,
     *         or no longer active.
     */
    fun <T> withDatabaseOperationBlocking(
        access: DatabaseOperationAccess,
        block: () -> T
    ): T {
        if (isMainThread()) {
            throw DatabaseMainThreadAccessException()
        }

        val borrowed = beginBorrow(access)
        return try {
            block()
        } finally {
            endBorrow(borrowed.token)
        }
    }

    /**
     * Collects a reactive database [Flow] (such as a Room `@Query` returning `Flow<T>`)
     * under maintenance-aware operation leases (M6-01B-26).
     *
     * Lifecycle guarantees:
     * - Waits without polling while maintenance is draining or active, subscribing only when
     *   [DatabaseMaintenancePhase.IDLE] and the admission gate is open.
     * - Holds an active operation lease across the entire subscription lifetime (including
     *   Room invalidation re-queries) and exposes [LeaseContextElement] in context.
     * - When maintenance transitions to [DatabaseMaintenancePhase.DRAINING], structurally cancels
     *   the active upstream collection, blocks post-drain emissions, waits for upstream unwinding
     *   to finish, and releases the lease in `finally`.
     * - When maintenance completes and returns to [DatabaseMaintenancePhase.IDLE], re-subscribes
     *   to [flowFactory] automatically to observe the latest database state.
     * - Propagates outer collector cancellation and upstream exceptions without swallowing them,
     *   always releasing any active lease in `finally`.
     */
    fun <T> observeDatabaseFlow(flowFactory: () -> Flow<T>): Flow<T> = channelFlow {
        val existing = coroutineContext[contextKey]
        if (existing != null && existing.isActive()) {
            flowFactory().collect { value ->
                send(value)
            }
            return@channelFlow
        }

        while (true) {
            currentCoroutineContext().ensureActive()
            val lease = acquireFlowLeaseOrWaitForIdle()
            val access = LeaseAccessHandle(owner = this@DatabaseOperationCoordinator, token = lease)
            var completedNormally = false

            try {
                withContext(LeaseContextElement(key = contextKey, access = access)) {
                    try {
                        coroutineScope {
                            val scopeJob = coroutineContext.job
                            val drainTriggered = AtomicBoolean(false)
                            val drainWatcher = launch(start = CoroutineStart.UNDISPATCHED) {
                                lease.awaitDrain()
                                drainTriggered.set(true)
                                scopeJob.cancel(DrainCancellationException())
                            }
                            try {
                                if (drainTriggered.get() || lease.isDrainRequested()) {
                                    throw DrainCancellationException()
                                }
                                flowFactory().collect { value ->
                                    if (drainTriggered.get() || lease.isDrainRequested()) {
                                        throw DrainCancellationException()
                                    }
                                    send(value)
                                }
                                completedNormally = true
                            } finally {
                                drainWatcher.cancel()
                            }
                        }
                    } catch (e: CancellationException) {
                        currentCoroutineContext().ensureActive()
                        if (!isDrainCancellation(e)) {
                            throw e
                        }
                    }
                }
            } finally {
                invalidateAccess(access)
                releaseOperationLease(lease)
            }

            if (completedNormally) {
                return@channelFlow
            }
        }
    }.buffer(Channel.RENDEZVOUS)

    /**
     * Acquires exclusive database maintenance access by closing the admission gate and
     * waiting for all in-flight operation leases to finish.
     *
     * [timeoutMillis] bounds the wait for active operations to drain before entering [block];
     * if draining exceeds [timeoutMillis], [DatabaseMaintenanceTimeoutException] is thrown
     * and the admission gate is safely reopened without interrupting active operations.
     *
     * @throws IllegalArgumentException if [timeoutMillis] is not positive.
     * @throws DatabaseMaintenanceReentrantException if the current coroutine already holds
     *         an active operation lease or maintenance token for this coordinator.
     * @throws DatabaseMaintenanceInProgressException if another maintenance request is
     *         already draining or active.
     * @throws DatabaseMaintenanceTimeoutException if draining active operations times out.
     */
    suspend fun <T> withMaintenance(
        timeoutMillis: Long = defaultMaintenanceTimeoutMillis,
        block: suspend () -> T
    ): T = withMaintenanceWithAccess(timeoutMillis = timeoutMillis) { _ ->
        block()
    }

    /**
     * Acquires exclusive database maintenance access and exposes an explicit, opaque
     * [DatabaseOperationAccess] handle scoped strictly to [block]'s lifetime so nested
     * blocking maintenance steps can inherit exclusive ownership safely.
     *
     * @throws IllegalArgumentException if [timeoutMillis] is not positive.
     * @throws DatabaseMaintenanceReentrantException if the current coroutine already holds
     *         an active operation lease or maintenance token for this coordinator.
     * @throws DatabaseMaintenanceInProgressException if another maintenance request is
     *         already draining or active.
     * @throws DatabaseMaintenanceTimeoutException if draining active operations times out.
     */
    suspend fun <T> withMaintenanceWithAccess(
        timeoutMillis: Long = defaultMaintenanceTimeoutMillis,
        block: suspend (DatabaseOperationAccess) -> T
    ): T {
        require(timeoutMillis > 0L) {
            "timeoutMillis must be > 0, got $timeoutMillis"
        }

        val existing = coroutineContext[contextKey]
        if (existing != null && existing.isActive()) {
            val message = if (existing.isMaintenance) {
                "Maintenance tidak dapat diambil ulang saat akses eksklusif masih aktif."
            } else {
                "Maintenance tidak dapat diambil saat coroutine masih memegang operation lease."
            }
            throw DatabaseMaintenanceReentrantException(message)
        }

        val acquisition = tryBeginMaintenance()
            ?: throw DatabaseMaintenanceInProgressException(
                "Permintaan maintenance ditolak karena maintenance lain sedang berlangsung."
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
                    throw DatabaseMaintenanceTimeoutException(
                        "Maintenance database dibatalkan setelah batas waktu ${timeoutMillis}ms " +
                            "karena masih ada $remaining operasi aktif."
                    )
                }
                promoteToMaintenanceActive(acquisition.token)
            }

            withContext(LeaseContextElement(key = contextKey, access = access)) {
                block(access)
            }
        } finally {
            invalidateAccess(access)
            releaseMaintenanceToken(acquisition.token)
        }
    }

    /**
     * Acquires exclusive database maintenance access and lets [block] release the database
     * maintenance gate early via `releaseMaintenance()` once SQLite-consistent work completes
     * (for example, after capturing a consistent DB snapshot + attachment metadata pair while
     * holding an inner [AttachmentOperationCoordinator] snapshot gate, before continuing with
     * attachment file packaging in Phase B).
     *
     * Calling `releaseMaintenance()` is idempotent and also happens unconditionally in `finally`
     * on normal exit, drain timeout, exception, or coroutine cancellation.
     */
    suspend fun <T> withMaintenanceEarlyRelease(
        timeoutMillis: Long = defaultMaintenanceTimeoutMillis,
        block: suspend (access: DatabaseOperationAccess, releaseMaintenance: () -> Unit) -> T
    ): T {
        require(timeoutMillis > 0L) {
            "timeoutMillis must be > 0, got $timeoutMillis"
        }

        val existing = coroutineContext[contextKey]
        if (existing != null && existing.isActive()) {
            val message = if (existing.isMaintenance) {
                "Maintenance tidak dapat diambil ulang saat akses eksklusif masih aktif."
            } else {
                "Maintenance tidak dapat diambil saat coroutine masih memegang operation lease."
            }
            throw DatabaseMaintenanceReentrantException(message)
        }

        val acquisition = tryBeginMaintenance()
            ?: throw DatabaseMaintenanceInProgressException(
                "Permintaan maintenance ditolak karena maintenance lain sedang berlangsung."
            )
        val access = LeaseAccessHandle(owner = this, token = acquisition.token)
        val releaseMaintenance: () -> Unit = {
            invalidateAccess(access)
            releaseMaintenanceToken(acquisition.token)
        }

        return try {
            val deferred = acquisition.drainDeferred
            if (deferred != null) {
                try {
                    withTimeout(timeoutMillis) {
                        deferred.await()
                    }
                } catch (_: TimeoutCancellationException) {
                    val remaining = activeOperationCount
                    throw DatabaseMaintenanceTimeoutException(
                        "Maintenance database dibatalkan setelah batas waktu ${timeoutMillis}ms " +
                            "karena masih ada $remaining operasi aktif."
                    )
                }
                promoteToMaintenanceActive(acquisition.token)
            }

            withContext(LeaseContextElement(key = contextKey, access = access)) {
                block(access, releaseMaintenance)
            }
        } finally {
            releaseMaintenance()
        }
    }

    private suspend fun validateAccessForSuspend(access: DatabaseOperationAccess): LeaseAccessHandle {
        if (access !is LeaseAccessHandle) {
            throw DatabaseOperationLeaseException(
                "Akses lease database tidak dikenali atau tidak berasal dari coordinator."
            )
        }
        if (access.owner !== this) {
            throw DatabaseOperationLeaseException(
                "Akses lease berasal dari DatabaseOperationCoordinator yang berbeda."
            )
        }
        val existing = coroutineContext[contextKey]
        if (existing == null || !existing.isActive()) {
            throw DatabaseOperationLeaseException(
                "Akses lease tidak dapat digunakan di luar operasi induk yang aktif."
            )
        }
        if (existing.token !== access.token) {
            throw DatabaseOperationLeaseException(
                "Akses lease berasal dari operasi lain dan tidak sesuai dengan coroutine ini."
            )
        }
        return access
    }

    private fun beginBorrow(access: DatabaseOperationAccess): LeaseAccessHandle {
        if (access !is LeaseAccessHandle) {
            throw DatabaseOperationLeaseException(
                "Akses lease database tidak dikenali atau tidak berasal dari coordinator."
            )
        }
        if (access.owner !== this) {
            throw DatabaseOperationLeaseException(
                "Akses lease berasal dari DatabaseOperationCoordinator yang berbeda."
            )
        }
        val token = access.token
        stateLock.withLock {
            if (!access.isScopeActive()) {
                throw DatabaseOperationLeaseException(
                    "Akses lease database sudah berakhir karena lingkup operasi induk telah selesai."
                )
            }
            if (token.isClosing()) {
                throw DatabaseOperationLeaseException(
                    "Akses lease database sudah kedaluwarsa atau telah dilepas."
                )
            }
            val isLive = when (token) {
                is OperationLease -> activeLeases.contains(token)
                is MaintenanceToken ->
                    activeMaintenanceToken === token &&
                        phase == DatabaseMaintenancePhase.MAINTENANCE_ACTIVE
            }
            if (!isLive) {
                throw DatabaseOperationLeaseException(
                    "Akses lease database tidak lagi aktif."
                )
            }
            token.activeBorrowCount += 1
        }
        return access
    }

    private fun endBorrow(token: LeaseToken) {
        var shouldPublish = false
        var deferredToComplete: CompletableDeferred<Unit>? = null
        var idleToComplete: CompletableDeferred<Unit>? = null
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
                            if (phase == DatabaseMaintenancePhase.DRAINING && activeLeases.isEmpty()) {
                                deferredToComplete = drainDeferred
                            }
                        }
                    }

                    is MaintenanceToken -> {
                        if (activeMaintenanceToken === token) {
                            activeMaintenanceToken = null
                            drainDeferred = null
                            phase = DatabaseMaintenancePhase.IDLE
                            acceptingOperations = true
                            idleToComplete = idleSignal
                            idleSignal = null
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
        idleToComplete?.complete(Unit)
    }

    private fun invalidateAccess(access: LeaseAccessHandle) {
        stateLock.withLock {
            access.markScopeInactive()
        }
    }

    private fun tryAcquireOperationLease(): OperationLease? {
        val lease = stateLock.withLock {
            if (!acceptingOperations || phase != DatabaseMaintenancePhase.IDLE) {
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
                // Keep lease registered until already-admitted blocking borrows finish so
                // exclusive maintenance cannot overlap with active work. New borrows are
                // already rejected because lease.isClosing() is true.
                return
            }
            removed = activeLeases.remove(lease)
            deferredToComplete = if (
                removed && phase == DatabaseMaintenancePhase.DRAINING && activeLeases.isEmpty()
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

    private suspend fun acquireFlowLeaseOrWaitForIdle(): OperationLease {
        while (true) {
            currentCoroutineContext().ensureActive()
            when (val attempt = tryAcquireFlowLeaseOrIdleSignal()) {
                is FlowLeaseAcquisition.Acquired -> return attempt.lease
                is FlowLeaseAcquisition.WaitForIdle -> attempt.idleSignal.await()
            }
        }
    }

    private fun tryAcquireFlowLeaseOrIdleSignal(): FlowLeaseAcquisition {
        var acquiredLease: OperationLease? = null
        val outcome = stateLock.withLock {
            if (acceptingOperations && phase == DatabaseMaintenancePhase.IDLE) {
                OperationLease(
                    owner = this,
                    drainSignal = CompletableDeferred()
                ).also { created ->
                    activeLeases.add(created)
                    acquiredLease = created
                }.let { FlowLeaseAcquisition.Acquired(it) }
            } else {
                val signal = idleSignal ?: CompletableDeferred<Unit>().also { idleSignal = it }
                FlowLeaseAcquisition.WaitForIdle(signal)
            }
        }
        if (acquiredLease != null) {
            publishCurrentState()
        }
        return outcome
    }

    private fun tryBeginMaintenance(): MaintenanceAcquisition? {
        var leasesToDrain: List<OperationLease> = emptyList()
        val acquisition = stateLock.withLock {
            if (activeMaintenanceToken != null ||
                phase != DatabaseMaintenancePhase.IDLE ||
                !acceptingOperations
            ) {
                return null
            }
            val token = MaintenanceToken(owner = this)
            activeMaintenanceToken = token
            acceptingOperations = false
            if (idleSignal == null) {
                idleSignal = CompletableDeferred()
            }
            val deferred = if (activeLeases.isEmpty()) {
                phase = DatabaseMaintenancePhase.MAINTENANCE_ACTIVE
                drainDeferred = null
                null
            } else {
                phase = DatabaseMaintenancePhase.DRAINING
                leasesToDrain = activeLeases.filter { it.drainSignal != null }
                leasesToDrain.forEach { it.markDrainRequested() }
                CompletableDeferred<Unit>().also { drainDeferred = it }
            }
            MaintenanceAcquisition(token = token, drainDeferred = deferred)
        }
        publishCurrentState()
        leasesToDrain.forEach { it.drainSignal?.complete(Unit) }
        return acquisition
    }

    private fun promoteToMaintenanceActive(token: MaintenanceToken) {
        val shouldThrow = stateLock.withLock {
            if (activeMaintenanceToken !== token || !token.isActive()) {
                return
            }
            if (activeLeases.isNotEmpty()) {
                true
            } else {
                drainDeferred = null
                phase = DatabaseMaintenancePhase.MAINTENANCE_ACTIVE
                false
            }
        }
        if (shouldThrow) {
            throw DatabaseMaintenanceTimeoutException(
                "Maintenance database gagal memperoleh akses eksklusif karena masih ada operasi aktif."
            )
        }
        publishCurrentState()
    }

    private fun releaseMaintenanceToken(token: MaintenanceToken) {
        if (token.owner !== this || !token.markClosing()) {
            return
        }
        var changed = false
        var idleToComplete: CompletableDeferred<Unit>? = null
        stateLock.withLock {
            if (token.activeBorrowCount > 0) {
                // Keep maintenance gate closed until already-admitted blocking borrows finish.
                return
            }
            if (activeMaintenanceToken === token) {
                activeMaintenanceToken = null
                drainDeferred = null
                phase = DatabaseMaintenancePhase.IDLE
                acceptingOperations = true
                idleToComplete = idleSignal
                idleSignal = null
                changed = true
            }
        }
        if (changed) {
            publishCurrentState()
            idleToComplete?.complete(Unit)
        }
    }

    private fun publishCurrentState() {
        // Strict lock order: publishLock -> stateLock.
        // stateLock is never held while MutableStateFlow notifies collectors.
        publishLock.withLock {
            val snapshot = stateLock.withLock { buildMaintenanceStateLocked() }
            _maintenanceState.value = snapshot
        }
    }

    private fun buildMaintenanceStateLocked(): DatabaseMaintenanceState = DatabaseMaintenanceState(
        phase = phase,
        activeOperationCount = activeLeases.size,
        isAcceptingOperations = acceptingOperations,
        isMaintenanceRequested = activeMaintenanceToken != null
    )

    private sealed class LeaseToken(val owner: DatabaseOperationCoordinator) {
        private val closing = AtomicBoolean(false)

        // Guarded by owner.stateLock.
        var activeBorrowCount: Int = 0

        fun isClosing(): Boolean = closing.get()
        fun isActive(): Boolean = !closing.get()
        fun markClosing(): Boolean = closing.compareAndSet(false, true)
    }

    private class OperationLease(
        owner: DatabaseOperationCoordinator,
        val drainSignal: CompletableDeferred<Unit>? = null
    ) : LeaseToken(owner) {
        private val drainRequested = AtomicBoolean(false)

        fun isDrainRequested(): Boolean = drainRequested.get()

        fun markDrainRequested() {
            drainRequested.set(true)
        }

        suspend fun awaitDrain() {
            drainSignal?.await()
        }
    }

    private class MaintenanceToken(owner: DatabaseOperationCoordinator) : LeaseToken(owner)

    private sealed interface FlowLeaseAcquisition {
        class Acquired(val lease: OperationLease) : FlowLeaseAcquisition
        class WaitForIdle(val idleSignal: CompletableDeferred<Unit>) : FlowLeaseAcquisition
    }

    private class DrainCancellationException :
        CancellationException("Koleksi Flow database dibatalkan sementara untuk maintenance.")

    private fun isDrainCancellation(throwable: Throwable): Boolean {
        var current: Throwable? = throwable
        while (current != null) {
            if (current is DrainCancellationException) {
                return true
            }
            current = current.cause
        }
        return false
    }

    private class LeaseAccessHandle(
        val owner: DatabaseOperationCoordinator,
        val token: LeaseToken
    ) : DatabaseOperationAccess {
        private val scopeActive = AtomicBoolean(true)

        override val isActive: Boolean
            get() = scopeActive.get() && token.isActive()

        fun isScopeActive(): Boolean = scopeActive.get()

        fun markScopeInactive() {
            scopeActive.set(false)
        }

        override fun toString(): String = "DatabaseOperationAccess(active=$isActive)"
    }

    private class MaintenanceAcquisition(
        val token: MaintenanceToken,
        val drainDeferred: CompletableDeferred<Unit>?
    )

    private class LeaseContextElement(
        override val key: CoroutineContext.Key<LeaseContextElement>,
        val access: LeaseAccessHandle
    ) : CoroutineContext.Element {
        val token: LeaseToken
            get() = access.token

        val isMaintenance: Boolean
            get() = token is MaintenanceToken

        fun isActive(): Boolean = access.isScopeActive() && token.isActive()
    }

    companion object {
        const val DEFAULT_MAINTENANCE_TIMEOUT_MILLIS: Long = 15_000L

        private fun isRunningOnMainThread(): Boolean {
            return try {
                val mainLooper = Looper.getMainLooper()
                mainLooper != null && Looper.myLooper() === mainLooper
            } catch (_: RuntimeException) {
                false
            }
        }
    }
}
