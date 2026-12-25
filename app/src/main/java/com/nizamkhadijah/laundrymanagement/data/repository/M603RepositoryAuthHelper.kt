package com.nizamkhadijah.laundrymanagement.data.repository

import com.nizamkhadijah.laundrymanagement.data.local.database.AppDatabase
import com.nizamkhadijah.laundrymanagement.domain.model.BusinessStatus
import com.nizamkhadijah.laundrymanagement.domain.model.UserRole
import com.nizamkhadijah.laundrymanagement.domain.model.UserSessionStatus
import com.nizamkhadijah.laundrymanagement.domain.model.UserStatus
import com.nizamkhadijah.laundrymanagement.domain.security.AuthenticatedOwnerSession

internal sealed interface M603AuthFailureReason {
    data object InvalidSession : M603AuthFailureReason
    data object ActorNotAuthorized : M603AuthFailureReason
    data object TenantMismatch : M603AuthFailureReason
}

internal sealed interface M603AuthSyncResult {
    data class Authorized(
        val businessId: String,
        val actorId: String,
        val actorRole: UserRole,
        val deviceId: String?
    ) : M603AuthSyncResult

    data class Denied(val reason: M603AuthFailureReason) : M603AuthSyncResult
}

/**
 * Shared fail-closed tenant/session/role verifier for M6-03 repositories, matching
 * ReceiptTemplateRepositoryImpl semantics.
 */
internal class M603RepositoryAuthHelper(database: AppDatabase) {
    private val businessDao = database.businessDao()
    private val userDao = database.userDao()
    private val userSessionDao = database.userSessionDao()
    private val registeredDeviceDao = database.registeredDeviceDao()

    fun authorizeActiveUserSync(
        session: AuthenticatedOwnerSession,
        targetBusinessId: String,
        requireOwner: Boolean
    ): M603AuthSyncResult {
        val sessionBusinessId = session.businessId.trim()
        val sessionActorId = session.ownerId.trim()
        if (sessionBusinessId.isEmpty() || sessionActorId.isEmpty()) {
            return M603AuthSyncResult.Denied(M603AuthFailureReason.InvalidSession)
        }

        val business = businessDao.getBusinessByIdSync(sessionBusinessId)
            ?: return M603AuthSyncResult.Denied(M603AuthFailureReason.InvalidSession)
        val businessStatus = runCatching {
            BusinessStatus.fromStorage(business.businessStatus)
        }.getOrNull()
        if (businessStatus != BusinessStatus.ACTIVE) {
            return M603AuthSyncResult.Denied(M603AuthFailureReason.InvalidSession)
        }
        if (business.id != targetBusinessId) {
            return M603AuthSyncResult.Denied(M603AuthFailureReason.TenantMismatch)
        }

        val actor = userDao.getUserByIdSync(sessionActorId)
            ?: return M603AuthSyncResult.Denied(M603AuthFailureReason.ActorNotAuthorized)
        if (actor.businessId != business.id) {
            return M603AuthSyncResult.Denied(M603AuthFailureReason.InvalidSession)
        }
        val role = runCatching { UserRole.fromStorage(actor.role) }.getOrNull()
        val status = runCatching { UserStatus.fromStorage(actor.status) }.getOrNull()
        val roleAllowed = if (requireOwner) {
            role == UserRole.OWNER
        } else {
            role == UserRole.OWNER || role == UserRole.EMPLOYEE
        }
        if (!roleAllowed || status != UserStatus.ACTIVE || role == null) {
            return M603AuthSyncResult.Denied(M603AuthFailureReason.ActorNotAuthorized)
        }

        var boundDeviceId: String? = null
        val boundSessionId = session.userSessionId?.trim()
        if (boundSessionId != null) {
            if (boundSessionId.isEmpty()) {
                return M603AuthSyncResult.Denied(M603AuthFailureReason.InvalidSession)
            }
            val dbSession = userSessionDao.getSessionByIdSync(boundSessionId)
                ?: return M603AuthSyncResult.Denied(M603AuthFailureReason.InvalidSession)
            val dbSessionStatus = runCatching {
                UserSessionStatus.fromStorage(dbSession.status)
            }.getOrNull()
            if (dbSession.businessId != business.id ||
                dbSession.userId != actor.id ||
                dbSessionStatus != UserSessionStatus.ACTIVE
            ) {
                return M603AuthSyncResult.Denied(M603AuthFailureReason.InvalidSession)
            }
            boundDeviceId = dbSession.deviceId
        }

        val candidateDeviceId = session.deviceId?.trim()?.takeIf { it.isNotEmpty() } ?: boundDeviceId
        val resolvedDeviceId = candidateDeviceId?.let { devId ->
            registeredDeviceDao.getDeviceByIdSync(devId)
                ?.takeIf { it.businessId == business.id }
                ?.id
        }

        return M603AuthSyncResult.Authorized(
            businessId = business.id,
            actorId = actor.id,
            actorRole = role,
            deviceId = resolvedDeviceId
        )
    }
}
