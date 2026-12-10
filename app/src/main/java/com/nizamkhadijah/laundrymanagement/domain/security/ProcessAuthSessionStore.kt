package com.nizamkhadijah.laundrymanagement.domain.security

import java.util.concurrent.atomic.AtomicReference
import java.util.concurrent.locks.ReentrantLock
import kotlin.concurrent.withLock

data class AuthenticatedOwnerSession(
    val businessId: String,
    val ownerId: String,
    val sessionGeneration: Long = 0L
)

enum class SessionInvalidationReason {
    CLEARED,
    REPLACED
}

sealed interface LeaseExecutionResult<out T> {
    data class Executed<T>(val value: T) : LeaseExecutionResult<T>
    data class Invalidated(val reason: SessionInvalidationReason) : LeaseExecutionResult<Nothing>
}

class SessionMutationLease internal constructor(
    val session: AuthenticatedOwnerSession,
    private val store: ProcessAuthSessionStore
) : AutoCloseable {

    private val invalidationReason = AtomicReference<SessionInvalidationReason?>(null)

    internal fun invalidate(reason: SessionInvalidationReason) {
        invalidationReason.compareAndSet(null, reason)
    }

    internal fun recordedInvalidationOrNull(): SessionInvalidationReason? = invalidationReason.get()

    internal fun belongsTo(candidateStore: ProcessAuthSessionStore): Boolean = store === candidateStore

    fun invalidationReasonOrNull(): SessionInvalidationReason? {
        val recorded = invalidationReason.get()
        if (recorded != null) return recorded
        return store.checkLeaseValidity(this)
    }

    fun isStillValid(): Boolean = invalidationReasonOrNull() == null

    override fun close() {
        store.releaseMutationLease(this)
    }
}

/**
 * Holds authenticated OWNER state strictly in process memory for the lifetime of the
 * running OS process. Never persisted to disk or SavedState so every cold start
 * requires OWNER PIN verification again, while returning from background within the
 * same process preserves the authenticated state.
 */
class ProcessAuthSessionStore {
    private val stateLock = ReentrantLock()
    private var activeSession: AuthenticatedOwnerSession? = null
    private var sessionGenerationCounter: Long = 0L
    private val activeMutationLeases = mutableSetOf<SessionMutationLease>()

    fun markAuthenticated(businessId: String, ownerId: String) {
        stateLock.withLock {
            val generation = ++sessionGenerationCounter
            activeSession = AuthenticatedOwnerSession(
                businessId = businessId,
                ownerId = ownerId,
                sessionGeneration = generation
            )
            invalidateAllLeasesLocked(SessionInvalidationReason.REPLACED)
        }
    }

    fun isAuthenticatedFor(businessId: String, ownerId: String): Boolean {
        val current = stateLock.withLock { activeSession } ?: return false
        return current.businessId == businessId && current.ownerId == ownerId
    }

    fun getAuthenticatedSession(): AuthenticatedOwnerSession? {
        return stateLock.withLock { activeSession }
    }

    fun clear() {
        stateLock.withLock {
            sessionGenerationCounter++
            activeSession = null
            invalidateAllLeasesLocked(SessionInvalidationReason.CLEARED)
        }
    }

    fun acquireMutationLease(): SessionMutationLease? {
        return stateLock.withLock {
            val current = activeSession ?: return null
            val lease = SessionMutationLease(
                session = current,
                store = this
            )
            activeMutationLeases.add(lease)
            lease
        }
    }

    /**
     * Executes a synchronous, non-suspending commit critical section (such as Room's
     * runInTransaction) strictly serialized against clear() and markAuthenticated().
     * Once clear() or markAuthenticated() returns, no prior-session mutation can enter
     * or commit inside this block; conversely, an in-progress commit finishes before a
     * concurrent clear() or markAuthenticated() takes effect.
     */
    fun <T> executeWithVerifiedLease(
        lease: SessionMutationLease,
        block: () -> T
    ): LeaseExecutionResult<T> {
        return stateLock.withLock {
            val invalidation = checkLeaseValidityLocked(lease)
            if (invalidation != null) {
                LeaseExecutionResult.Invalidated(invalidation)
            } else {
                LeaseExecutionResult.Executed(block())
            }
        }
    }

    fun activeMutationLeaseCount(): Int {
        return stateLock.withLock { activeMutationLeases.size }
    }

    internal fun checkLeaseValidity(lease: SessionMutationLease): SessionInvalidationReason? {
        return stateLock.withLock {
            checkLeaseValidityLocked(lease)
        }
    }

    private fun checkLeaseValidityLocked(lease: SessionMutationLease): SessionInvalidationReason? {
        lease.recordedInvalidationOrNull()?.let { return it }
        if (!lease.belongsTo(this)) {
            lease.invalidate(SessionInvalidationReason.REPLACED)
            return SessionInvalidationReason.REPLACED
        }
        val current = activeSession
        return when {
            current == null -> {
                lease.invalidate(SessionInvalidationReason.CLEARED)
                SessionInvalidationReason.CLEARED
            }
            current.sessionGeneration != lease.session.sessionGeneration ||
                current.businessId != lease.session.businessId ||
                current.ownerId != lease.session.ownerId -> {
                lease.invalidate(SessionInvalidationReason.REPLACED)
                SessionInvalidationReason.REPLACED
            }
            !activeMutationLeases.contains(lease) -> {
                lease.invalidate(SessionInvalidationReason.REPLACED)
                SessionInvalidationReason.REPLACED
            }
            else -> null
        }
    }

    internal fun releaseMutationLease(lease: SessionMutationLease) {
        stateLock.withLock {
            activeMutationLeases.remove(lease)
        }
    }

    private fun invalidateAllLeasesLocked(reason: SessionInvalidationReason) {
        if (activeMutationLeases.isEmpty()) return
        activeMutationLeases.forEach { lease ->
            lease.invalidate(reason)
        }
        activeMutationLeases.clear()
    }
}
