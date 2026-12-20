package com.nizamkhadijah.laundrymanagement.data.local.database

import android.os.Looper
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
 * Coroutine-safe database access gate and exclusive maintenance coordinator (M6-01A).
 *
 * Responsibilities:
 * - Tracks active database operation leases using unique, owner-bound tokens (never thread identity).
 * - Rejects new operations immediately once maintenance closes the admission gate, avoiding
 *   starvation from continuously arriving work.
 * - Drains all currently active operations before entering exclusive maintenance without
 *   interrupting active Room transactions, closing/reopening [AppDatabase], or changing
 *   SQLite drivers/compatibility mode.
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
 * - [withDatabaseOperationBlocking] cannot inspect [CoroutineContext] elements, so callers
 *   must avoid nesting [withDatabaseOperationBlocking] inside an active
 *   [withDatabaseOperation] or [withMaintenance] call while maintenance might drain.
 * - Do not launch detached/unstructured coroutines that inherit the active lease context
 *   element beyond the lifetime of the enclosing [withDatabaseOperation] or [withMaintenance].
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

        return try {
            withContext(
                LeaseContextElement(
                    key = contextKey,
                    operationLease = lease,
                    maintenanceToken = null
                )
            ) {
                block()
            }
        } finally {
            releaseOperationLease(lease)
        }
    }

    /**
     * Executes a synchronous database operation under a shared operation lease.
     *
     * Never performs a blocking wait on the admission gate or on the main thread:
     * - Throws [DatabaseMainThreadAccessException] immediately if called on the main thread.
     * - Throws [DatabaseMaintenanceInProgressException] immediately if maintenance has closed
     *   the admission gate.
     *
     * Limitation: Because this function is non-suspending, it cannot inspect
     * [CoroutineContext] elements and therefore does not perform automatic nested-lease
     * reuse across suspend-to-blocking boundaries. Avoid invoking it inside an active
     * [withDatabaseOperation] or [withMaintenance] block if maintenance may start draining.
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

            withContext(
                LeaseContextElement(
                    key = contextKey,
                    operationLease = null,
                    maintenanceToken = acquisition.token
                )
            ) {
                block()
            }
        } finally {
            releaseMaintenanceToken(acquisition.token)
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
        if (!lease.belongsTo(this) || !lease.markReleased()) {
            return
        }
        val deferredToComplete: CompletableDeferred<Unit>?
        stateLock.withLock {
            if (!activeLeases.remove(lease)) {
                return
            }
            deferredToComplete = if (
                phase == DatabaseMaintenancePhase.DRAINING && activeLeases.isEmpty()
            ) {
                drainDeferred
            } else {
                null
            }
        }
        publishCurrentState()
        deferredToComplete?.complete(Unit)
    }

    private fun tryBeginMaintenance(): MaintenanceAcquisition? {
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
            val deferred = if (activeLeases.isEmpty()) {
                phase = DatabaseMaintenancePhase.MAINTENANCE_ACTIVE
                drainDeferred = null
                null
            } else {
                phase = DatabaseMaintenancePhase.DRAINING
                CompletableDeferred<Unit>().also { drainDeferred = it }
            }
            MaintenanceAcquisition(token = token, drainDeferred = deferred)
        }
        publishCurrentState()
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
        if (!token.belongsTo(this) || !token.markReleased()) {
            return
        }
        var changed = false
        stateLock.withLock {
            if (activeMaintenanceToken === token) {
                activeMaintenanceToken = null
                drainDeferred = null
                phase = DatabaseMaintenancePhase.IDLE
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

    private class OperationLease(private val owner: DatabaseOperationCoordinator) {
        private val released = AtomicBoolean(false)

        fun belongsTo(candidate: DatabaseOperationCoordinator): Boolean = owner === candidate
        fun isActive(): Boolean = !released.get()
        fun markReleased(): Boolean = released.compareAndSet(false, true)
    }

    private class MaintenanceToken(private val owner: DatabaseOperationCoordinator) {
        private val released = AtomicBoolean(false)

        fun belongsTo(candidate: DatabaseOperationCoordinator): Boolean = owner === candidate
        fun isActive(): Boolean = !released.get()
        fun markReleased(): Boolean = released.compareAndSet(false, true)
    }

    private class MaintenanceAcquisition(
        val token: MaintenanceToken,
        val drainDeferred: CompletableDeferred<Unit>?
    )

    private class LeaseContextElement(
        override val key: CoroutineContext.Key<LeaseContextElement>,
        val operationLease: OperationLease?,
        val maintenanceToken: MaintenanceToken?
    ) : CoroutineContext.Element {
        val isMaintenance: Boolean
            get() = maintenanceToken != null

        fun isActive(): Boolean {
            val opActive = operationLease?.isActive() == true
            val maintActive = maintenanceToken?.isActive() == true
            return opActive || maintActive
        }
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
