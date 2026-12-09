package com.nizamkhadijah.laundrymanagement.domain.security

data class AuthenticatedOwnerSession(
    val businessId: String,
    val ownerId: String
)

/**
 * Holds authenticated OWNER state strictly in process memory for the lifetime of the
 * running OS process. Never persisted to disk or SavedState so every cold start
 * requires OWNER PIN verification again, while returning from background within the
 * same process preserves the authenticated state.
 */
class ProcessAuthSessionStore {
    @Volatile
    private var activeSession: AuthenticatedOwnerSession? = null

    fun markAuthenticated(businessId: String, ownerId: String) {
        activeSession = AuthenticatedOwnerSession(
            businessId = businessId,
            ownerId = ownerId
        )
    }

    fun isAuthenticatedFor(businessId: String, ownerId: String): Boolean {
        val current = activeSession ?: return false
        return current.businessId == businessId && current.ownerId == ownerId
    }

    fun getAuthenticatedSession(): AuthenticatedOwnerSession? = activeSession

    fun clear() {
        activeSession = null
    }
}
