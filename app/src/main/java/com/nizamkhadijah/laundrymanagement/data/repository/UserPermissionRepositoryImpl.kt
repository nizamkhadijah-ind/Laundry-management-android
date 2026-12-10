package com.nizamkhadijah.laundrymanagement.data.repository

import androidx.room.withTransaction
import com.nizamkhadijah.laundrymanagement.data.local.database.AppDatabase
import com.nizamkhadijah.laundrymanagement.data.local.entity.UserPermissionEntity
import com.nizamkhadijah.laundrymanagement.domain.model.PermissionCheckResult
import com.nizamkhadijah.laundrymanagement.domain.model.PermissionCode
import com.nizamkhadijah.laundrymanagement.domain.model.PermissionDenyReason
import com.nizamkhadijah.laundrymanagement.domain.model.PermissionListResult
import com.nizamkhadijah.laundrymanagement.domain.model.PermissionMutationResult
import com.nizamkhadijah.laundrymanagement.domain.model.UserPermission
import com.nizamkhadijah.laundrymanagement.domain.model.UserRole
import com.nizamkhadijah.laundrymanagement.domain.model.UserStatus
import com.nizamkhadijah.laundrymanagement.domain.security.AuthenticatedOwnerSession
import com.nizamkhadijah.laundrymanagement.domain.security.ProcessAuthSessionStore
import java.util.UUID
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

class UserPermissionRepositoryImpl(
    private val database: AppDatabase,
    private val sessionStore: ProcessAuthSessionStore,
    private val ioDispatcher: CoroutineDispatcher = Dispatchers.IO,
    private val utcTimeProvider: () -> Long = { System.currentTimeMillis() },
    private val uuidGenerator: () -> String = { UUID.randomUUID().toString() }
) : UserPermissionRepository {

    private val userDao = database.userDao()
    private val userPermissionDao = database.userPermissionDao()
    private val writeMutex = Mutex()

    override suspend fun checkPermission(
        businessId: String,
        userId: String,
        permissionCode: PermissionCode
    ): PermissionCheckResult {
        return checkPermission(
            businessId = businessId,
            userId = userId,
            rawPermissionCode = permissionCode.name
        )
    }

    override suspend fun checkPermission(
        businessId: String,
        userId: String,
        rawPermissionCode: String
    ): PermissionCheckResult {
        val validPermission = PermissionCode.fromCodeOrNull(rawPermissionCode)
            ?: return PermissionCheckResult.Denied(PermissionDenyReason.UNKNOWN_PERMISSION_CODE)

        val trimmedBusinessId = businessId.trim()
        val trimmedUserId = userId.trim()
        if (trimmedBusinessId.isEmpty() || trimmedUserId.isEmpty()) {
            return PermissionCheckResult.Denied(PermissionDenyReason.INVALID_TENANT_OR_USER_ID)
        }

        return withContext(ioDispatcher) {
            try {
                database.withTransaction {
                    val business = userPermissionDao.getBusinessById(trimmedBusinessId)
                        ?: return@withTransaction PermissionCheckResult.Denied(
                            PermissionDenyReason.BUSINESS_MISMATCH
                        )

                    val user = userDao.getUserById(trimmedUserId)
                        ?: return@withTransaction PermissionCheckResult.Denied(
                            PermissionDenyReason.USER_NOT_FOUND
                        )

                    if (user.businessId != business.id) {
                        return@withTransaction PermissionCheckResult.Denied(
                            PermissionDenyReason.BUSINESS_MISMATCH
                        )
                    }

                    val userStatus = runCatching { UserStatus.fromStorage(user.status) }.getOrNull()
                        ?: return@withTransaction PermissionCheckResult.Denied(
                            PermissionDenyReason.UNRECOGNIZED_STORAGE_STATE
                        )

                    val userRole = runCatching { UserRole.fromStorage(user.role) }.getOrNull()
                        ?: return@withTransaction PermissionCheckResult.Denied(
                            PermissionDenyReason.UNRECOGNIZED_STORAGE_STATE
                        )

                    if (userStatus != UserStatus.ACTIVE) {
                        return@withTransaction PermissionCheckResult.Denied(
                            PermissionDenyReason.USER_INACTIVE
                        )
                    }

                    if (userRole == UserRole.OWNER) {
                        return@withTransaction PermissionCheckResult.Allowed(
                            permissionCode = validPermission,
                            grantedByRole = UserRole.OWNER
                        )
                    }

                    val permissionEntity = userPermissionDao.getPermission(
                        businessId = trimmedBusinessId,
                        userId = trimmedUserId,
                        permissionCode = validPermission.name
                    ) ?: return@withTransaction PermissionCheckResult.Denied(
                        PermissionDenyReason.PERMISSION_NOT_GRANTED
                    )

                    when (permissionEntity.isAllowed) {
                        1 -> PermissionCheckResult.Allowed(
                            permissionCode = validPermission,
                            grantedByRole = UserRole.EMPLOYEE
                        )
                        0 -> PermissionCheckResult.Denied(
                            PermissionDenyReason.PERMISSION_EXPLICITLY_DENIED
                        )
                        else -> PermissionCheckResult.Denied(
                            PermissionDenyReason.UNRECOGNIZED_STORAGE_STATE
                        )
                    }
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                PermissionCheckResult.DatabaseError(
                    message = "Gagal memeriksa izin pengguna di database lokal",
                    cause = e
                )
            }
        }
    }

    override suspend fun setPermission(
        businessId: String,
        targetUserId: String,
        permissionCode: PermissionCode,
        isAllowed: Boolean
    ): PermissionMutationResult {
        return setPermission(
            businessId = businessId,
            targetUserId = targetUserId,
            rawPermissionCode = permissionCode.name,
            isAllowed = isAllowed
        )
    }

    override suspend fun setPermission(
        businessId: String,
        targetUserId: String,
        rawPermissionCode: String,
        isAllowed: Boolean
    ): PermissionMutationResult {
        val validPermission = PermissionCode.fromCodeOrNull(rawPermissionCode)
            ?: return PermissionMutationResult.UnknownPermissionCode

        val trimmedBusinessId = businessId.trim()
        val trimmedTargetId = targetUserId.trim()
        if (trimmedBusinessId.isEmpty() || trimmedTargetId.isEmpty()) {
            return PermissionMutationResult.InvalidInput
        }

        return writeMutex.withLock {
            withContext(ioDispatcher) {
                val session = sessionStore.getAuthenticatedSession()
                    ?: return@withContext PermissionMutationResult.UnauthenticatedSession

                val sessionValidationError = validateSessionShape(session)
                if (sessionValidationError != null) {
                    return@withContext sessionValidationError
                }

                try {
                    database.withTransaction {
                        validateAuthorizedSessionAndTarget(
                            session = session,
                            requestedBusinessId = trimmedBusinessId,
                            targetUserId = trimmedTargetId
                        )?.let { rejection ->
                            return@withTransaction rejection
                        }

                        if (!sessionStore.isAuthenticatedFor(session.businessId, session.ownerId)) {
                            return@withTransaction PermissionMutationResult.UnauthenticatedSession
                        }

                        val savedEntity = userPermissionDao.upsertPermissionAtomically(
                            id = uuidGenerator(),
                            businessId = session.businessId.trim(),
                            userId = trimmedTargetId,
                            permissionCode = validPermission.name,
                            isAllowed = if (isAllowed) 1 else 0,
                            nowUtcMillis = utcTimeProvider()
                        )
                        PermissionMutationResult.Updated(savedEntity.toDomain())
                    }
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    PermissionMutationResult.DatabaseError(
                        message = "Gagal memperbarui izin pengguna lokal",
                        cause = e
                    )
                }
            }
        }
    }

    override suspend fun revokePermission(
        businessId: String,
        targetUserId: String,
        permissionCode: PermissionCode
    ): PermissionMutationResult {
        return revokePermission(
            businessId = businessId,
            targetUserId = targetUserId,
            rawPermissionCode = permissionCode.name
        )
    }

    override suspend fun revokePermission(
        businessId: String,
        targetUserId: String,
        rawPermissionCode: String
    ): PermissionMutationResult {
        val validPermission = PermissionCode.fromCodeOrNull(rawPermissionCode)
            ?: return PermissionMutationResult.UnknownPermissionCode

        val trimmedBusinessId = businessId.trim()
        val trimmedTargetId = targetUserId.trim()
        if (trimmedBusinessId.isEmpty() || trimmedTargetId.isEmpty()) {
            return PermissionMutationResult.InvalidInput
        }

        return writeMutex.withLock {
            withContext(ioDispatcher) {
                val session = sessionStore.getAuthenticatedSession()
                    ?: return@withContext PermissionMutationResult.UnauthenticatedSession

                val sessionValidationError = validateSessionShape(session)
                if (sessionValidationError != null) {
                    return@withContext sessionValidationError
                }

                try {
                    database.withTransaction {
                        validateAuthorizedSessionAndTarget(
                            session = session,
                            requestedBusinessId = trimmedBusinessId,
                            targetUserId = trimmedTargetId
                        )?.let { rejection ->
                            return@withTransaction rejection
                        }

                        if (!sessionStore.isAuthenticatedFor(session.businessId, session.ownerId)) {
                            return@withTransaction PermissionMutationResult.UnauthenticatedSession
                        }

                        val sessionBusinessId = session.businessId.trim()
                        val existing = userPermissionDao.getPermission(
                            businessId = sessionBusinessId,
                            userId = trimmedTargetId,
                            permissionCode = validPermission.name
                        ) ?: return@withTransaction PermissionMutationResult.Revoked(null)

                        val updatedEntity = userPermissionDao.upsertPermissionAtomically(
                            id = existing.id,
                            businessId = sessionBusinessId,
                            userId = trimmedTargetId,
                            permissionCode = validPermission.name,
                            isAllowed = 0,
                            nowUtcMillis = utcTimeProvider()
                        )
                        PermissionMutationResult.Revoked(updatedEntity.toDomain())
                    }
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    PermissionMutationResult.DatabaseError(
                        message = "Gagal mencabut izin pengguna lokal",
                        cause = e
                    )
                }
            }
        }
    }

    override suspend fun getPermissionsForUser(
        businessId: String,
        userId: String
    ): PermissionListResult {
        val trimmedBusinessId = businessId.trim()
        val trimmedUserId = userId.trim()
        if (trimmedBusinessId.isEmpty() || trimmedUserId.isEmpty()) {
            return PermissionListResult.InvalidInput
        }

        return withContext(ioDispatcher) {
            try {
                database.withTransaction {
                    val user = userDao.getUserById(trimmedUserId)
                        ?: return@withTransaction PermissionListResult.UserNotFound

                    if (user.businessId != trimmedBusinessId) {
                        return@withTransaction PermissionListResult.TenantMismatch
                    }

                    val permissions = userPermissionDao.getPermissionsForUser(
                        businessId = trimmedBusinessId,
                        userId = trimmedUserId
                    ).map { it.toDomain() }

                    PermissionListResult.Success(permissions)
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                PermissionListResult.DatabaseError(
                    message = "Gagal membaca daftar izin pengguna lokal",
                    cause = e
                )
            }
        }
    }

    override fun observePermissionsForUser(
        businessId: String,
        userId: String
    ): Flow<List<UserPermission>> {
        val trimmedBusinessId = businessId.trim()
        val trimmedUserId = userId.trim()
        if (trimmedBusinessId.isEmpty() || trimmedUserId.isEmpty()) {
            return flowOf(emptyList())
        }

        return userPermissionDao.observePermissionsForUser(
            businessId = trimmedBusinessId,
            userId = trimmedUserId
        )
            .map { entities -> entities.mapNotNull { it.toDomainOrNull() } }
            .flowOn(ioDispatcher)
    }

    private fun validateSessionShape(
        session: AuthenticatedOwnerSession
    ): PermissionMutationResult? {
        val sessionBusinessId = session.businessId.trim()
        val sessionOwnerId = session.ownerId.trim()
        if (sessionBusinessId.isEmpty() || sessionOwnerId.isEmpty()) {
            return PermissionMutationResult.InvalidSession
        }
        return null
    }

    private suspend fun validateAuthorizedSessionAndTarget(
        session: AuthenticatedOwnerSession,
        requestedBusinessId: String,
        targetUserId: String
    ): PermissionMutationResult? {
        val sessionBusinessId = session.businessId.trim()
        val sessionActorId = session.ownerId.trim()

        val sessionBusiness = userPermissionDao.getBusinessById(sessionBusinessId)
            ?: return PermissionMutationResult.InvalidSession

        val actor = userDao.getUserById(sessionActorId)
            ?: return PermissionMutationResult.ActorNotFound

        if (actor.businessId != sessionBusiness.id) {
            return PermissionMutationResult.InvalidSession
        }

        if (sessionBusiness.id != requestedBusinessId) {
            return PermissionMutationResult.TenantMismatch
        }

        val actorRole = runCatching { UserRole.fromStorage(actor.role) }.getOrNull()
        val actorStatus = runCatching { UserStatus.fromStorage(actor.status) }.getOrNull()
        if (actorRole != UserRole.OWNER || actorStatus != UserStatus.ACTIVE) {
            return PermissionMutationResult.ActorNotActiveOwner
        }

        if (actor.id == targetUserId) {
            return PermissionMutationResult.SelfGrantForbidden
        }

        val target = userDao.getUserById(targetUserId)
            ?: return PermissionMutationResult.TargetUserNotFound

        if (target.businessId != sessionBusiness.id) {
            return PermissionMutationResult.TenantMismatch
        }

        val targetRole = runCatching { UserRole.fromStorage(target.role) }.getOrNull()
        if (targetRole != UserRole.EMPLOYEE) {
            return PermissionMutationResult.TargetNotEmployee
        }

        val targetStatus = runCatching { UserStatus.fromStorage(target.status) }.getOrNull()
        if (targetStatus != UserStatus.ACTIVE) {
            return PermissionMutationResult.TargetUserInactive
        }

        return null
    }

    private fun UserPermissionEntity.toDomain(): UserPermission {
        val allowed = when (isAllowed) {
            1 -> true
            0 -> false
            else -> throw IllegalStateException("Nilai is_allowed tidak valid: $isAllowed")
        }
        return UserPermission(
            id = id,
            businessId = businessId,
            userId = userId,
            permissionCode = PermissionCode.fromStorage(permissionCode),
            isAllowed = allowed,
            createdAt = createdAt,
            updatedAt = updatedAt
        )
    }

    private fun UserPermissionEntity.toDomainOrNull(): UserPermission? {
        val code = PermissionCode.fromCodeOrNull(permissionCode) ?: return null
        val allowed = when (isAllowed) {
            1 -> true
            0 -> false
            else -> return null
        }
        return UserPermission(
            id = id,
            businessId = businessId,
            userId = userId,
            permissionCode = code,
            isAllowed = allowed,
            createdAt = createdAt,
            updatedAt = updatedAt
        )
    }
}
