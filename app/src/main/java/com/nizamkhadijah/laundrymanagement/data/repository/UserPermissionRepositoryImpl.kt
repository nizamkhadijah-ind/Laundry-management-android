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
        actorUserId: String,
        businessId: String,
        targetUserId: String,
        permissionCode: PermissionCode,
        isAllowed: Boolean
    ): PermissionMutationResult {
        return setPermission(
            actorUserId = actorUserId,
            businessId = businessId,
            targetUserId = targetUserId,
            rawPermissionCode = permissionCode.name,
            isAllowed = isAllowed
        )
    }

    override suspend fun setPermission(
        actorUserId: String,
        businessId: String,
        targetUserId: String,
        rawPermissionCode: String,
        isAllowed: Boolean
    ): PermissionMutationResult {
        val validPermission = PermissionCode.fromCodeOrNull(rawPermissionCode)
            ?: return PermissionMutationResult.UnknownPermissionCode

        val trimmedActorId = actorUserId.trim()
        val trimmedBusinessId = businessId.trim()
        val trimmedTargetId = targetUserId.trim()
        if (trimmedActorId.isEmpty() || trimmedBusinessId.isEmpty() || trimmedTargetId.isEmpty()) {
            return PermissionMutationResult.InvalidInput
        }

        return writeMutex.withLock {
            withContext(ioDispatcher) {
                try {
                    database.withTransaction {
                        validateActorAndTarget(
                            actorUserId = trimmedActorId,
                            businessId = trimmedBusinessId,
                            targetUserId = trimmedTargetId
                        )?.let { rejection ->
                            return@withTransaction rejection
                        }

                        val savedEntity = userPermissionDao.upsertPermissionAtomically(
                            id = uuidGenerator(),
                            businessId = trimmedBusinessId,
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
        actorUserId: String,
        businessId: String,
        targetUserId: String,
        permissionCode: PermissionCode
    ): PermissionMutationResult {
        return revokePermission(
            actorUserId = actorUserId,
            businessId = businessId,
            targetUserId = targetUserId,
            rawPermissionCode = permissionCode.name
        )
    }

    override suspend fun revokePermission(
        actorUserId: String,
        businessId: String,
        targetUserId: String,
        rawPermissionCode: String
    ): PermissionMutationResult {
        val validPermission = PermissionCode.fromCodeOrNull(rawPermissionCode)
            ?: return PermissionMutationResult.UnknownPermissionCode

        val trimmedActorId = actorUserId.trim()
        val trimmedBusinessId = businessId.trim()
        val trimmedTargetId = targetUserId.trim()
        if (trimmedActorId.isEmpty() || trimmedBusinessId.isEmpty() || trimmedTargetId.isEmpty()) {
            return PermissionMutationResult.InvalidInput
        }

        return writeMutex.withLock {
            withContext(ioDispatcher) {
                try {
                    database.withTransaction {
                        validateActorAndTarget(
                            actorUserId = trimmedActorId,
                            businessId = trimmedBusinessId,
                            targetUserId = trimmedTargetId
                        )?.let { rejection ->
                            return@withTransaction rejection
                        }

                        val existing = userPermissionDao.getPermission(
                            businessId = trimmedBusinessId,
                            userId = trimmedTargetId,
                            permissionCode = validPermission.name
                        ) ?: return@withTransaction PermissionMutationResult.Revoked(null)

                        val updatedEntity = userPermissionDao.upsertPermissionAtomically(
                            id = existing.id,
                            businessId = trimmedBusinessId,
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

    private suspend fun validateActorAndTarget(
        actorUserId: String,
        businessId: String,
        targetUserId: String
    ): PermissionMutationResult? {
        val business = userPermissionDao.getBusinessById(businessId)
            ?: return PermissionMutationResult.TenantMismatch

        val actor = userDao.getUserById(actorUserId)
            ?: return PermissionMutationResult.ActorNotFound

        if (actor.businessId != business.id) {
            return PermissionMutationResult.TenantMismatch
        }

        if (actorUserId == targetUserId) {
            return PermissionMutationResult.SelfGrantForbidden
        }

        val actorRole = runCatching { UserRole.fromStorage(actor.role) }.getOrNull()
        val actorStatus = runCatching { UserStatus.fromStorage(actor.status) }.getOrNull()
        if (actorRole != UserRole.OWNER || actorStatus != UserStatus.ACTIVE) {
            return PermissionMutationResult.ActorNotActiveOwner
        }

        val target = userDao.getUserById(targetUserId)
            ?: return PermissionMutationResult.TargetUserNotFound

        if (target.businessId != business.id) {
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
