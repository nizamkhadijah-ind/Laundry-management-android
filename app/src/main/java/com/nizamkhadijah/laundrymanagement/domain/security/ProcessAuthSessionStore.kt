package com.nizamkhadijah.laundrymanagement.domain.security

import java.util.concurrent.atomic.AtomicReference

data class AuthenticatedOwnerSession(
    val businessId: String,
    val ownerId: String,
    val sessionGeneration: Long = 0L
)

enum class SessionInvalidationReason {
    CLEARED,
    REPLACED
}

class SessionMutationLease internal constructor(
    val session: AuthenticatedOwnerSession,
    private val store: ProcessAuthSessionStore
) : AutoCloseable {

    private val invalidationReason = AtomicReference<SessionInvalidationReason?>(null)

    internal fun invalidate(reason: SessionInvalidationReason) {
        invalidationReason.compareAndSet(null, reason)
    }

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
    private val stateLock = Any()
    private var activeSession: AuthenticatedOwnerSession? = null
    private var sessionGenerationCounter: Long = 0L
    private val activeMutationLeases = mutableSetOf<SessionMutationLease>()

    fun markAuthenticated(businessId: String, ownerId: String) {
        synchronized(stateLock) {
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
        val current = synchronized(stateLock) { activeSession } ?: return false
        return current.businessId == businessId && current.ownerId == ownerId
    }

    fun getAuthenticatedSession(): AuthenticatedOwnerSession? {
        return synchronized(stateLock) { activeSession }
    }

    fun clear() {
        synchronized(stateLock) {
            sessionGenerationCounter++
            activeSession = null
            invalidateAllLeasesLocked(SessionInvalidationReason.CLEARED)
        }
    }

    fun acquireMutationLease(): SessionMutationLease? {
        synchronized(stateLock) {
            val current = activeSession ?: return null
            val lease = SessionMutationLease(
                session = current,
                store = this
            )
            activeMutationLeases.add(lease)
            return lease
        }
    }

    internal fun checkLeaseValidity(lease: SessionMutationLease): SessionInvalidationReason? {
        synchronized(stateLock) {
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
                else -> null
            }
        }
    }

    internal fun releaseMutationLease(lease: SessionMutationLease) {
        synchronized(stateLock) {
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
