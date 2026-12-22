package com.nizamkhadijah.laundrymanagement.data.repository

import androidx.room.withTransaction
import com.nizamkhadijah.laundrymanagement.data.local.database.AppDatabase
import com.nizamkhadijah.laundrymanagement.data.local.database.DatabaseOperationCoordinator
import com.nizamkhadijah.laundrymanagement.data.local.entity.AuditLogEntity
import com.nizamkhadijah.laundrymanagement.data.local.entity.UserPermissionEntity
import com.nizamkhadijah.laundrymanagement.domain.model.AuditAction
import com.nizamkhadijah.laundrymanagement.domain.model.AuditActorType
import com.nizamkhadijah.laundrymanagement.domain.model.AuditEntityType
import com.nizamkhadijah.laundrymanagement.domain.model.PermissionCheckResult
import com.nizamkhadijah.laundrymanagement.domain.model.PermissionCode
import com.nizamkhadijah.laundrymanagement.domain.model.PermissionDenyReason
import com.nizamkhadijah.laundrymanagement.domain.model.PermissionListResult
import com.nizamkhadijah.laundrymanagement.domain.model.PermissionMutationResult
import com.nizamkhadijah.laundrymanagement.domain.model.UserPermission
import com.nizamkhadijah.laundrymanagement.domain.model.UserRole
import com.nizamkhadijah.laundrymanagement.domain.model.UserStatus
import com.nizamkhadijah.laundrymanagement.domain.security.AuditPayloadSerializer
import com.nizamkhadijah.laundrymanagement.domain.security.AuthenticatedOwnerSession
import com.nizamkhadijah.laundrymanagement.domain.security.LeaseExecutionResult
import com.nizamkhadijah.laundrymanagement.domain.security.ProcessAuthSessionStore
import com.nizamkhadijah.laundrymanagement.domain.security.SessionInvalidationReason
import com.nizamkhadijah.laundrymanagement.domain.security.SessionMutationLease
import java.util.UUID
import java.util.concurrent.Callable
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

/**
 * Implements [UserPermissionRepository] with mandatory [DatabaseOperationCoordinator]
 * admission control for suspending database operations (M6-01B-08).
 *
 * Protected operations (enum overloads delegate to raw code without acquiring duplicate leases):
 * - [checkPermission]: input validation -> ioDispatcher -> cancellation check -> DB lease ->
 *   try/catch Room transaction.
 * - [setPermission], [revokePermission]: input validation -> session mutation lease ->
 *   in-memory session shape check -> ioDispatcher -> cancellation/invalidation check -> DB lease ->
 *   writeMutex -> cancellation/invalidation re-check -> try/catch (pre-check Room tx ->
 *   executeWithVerifiedLease -> Room tx).
 * - [getPermissionsForUser]: input validation -> session mutation lease -> in-memory session shape
 *   check -> ioDispatcher -> cancellation/invalidation check -> DB lease -> try/catch
 *   (executeWithVerifiedLease -> Room tx).
 *
 * [withDatabaseOperation] sits outside the `try/catch` blocks so
 * `DatabaseMaintenanceInProgressException` propagates to callers instead of being mapped to domain
 * `DatabaseError`.
 *
 * Protected reactive Flow (M6-01B-27): [observePermissionsForUser] is wrapped in
 * [DatabaseOperationCoordinator.observeDatabaseFlow] for maintenance-aware draining and
 * automatic resubscription.
 */
class UserPermissionRepositoryImpl(
    private val database: AppDatabase,
    private val sessionStore: ProcessAuthSessionStore,
    private val databaseOperationCoordinator: DatabaseOperationCoordinator,
    private val ioDispatcher: CoroutineDispatcher = Dispatchers.IO,
    private val utcTimeProvider: () -> Long = { System.currentTimeMillis() },
    private val uuidGenerator: () -> String = { UUID.randomUUID().toString() }
) : UserPermissionRepository {

    private val userDao = database.userDao()
    private val userPermissionDao = database.userPermissionDao()
    private val registeredDeviceDao = database.registeredDeviceDao()
    private val userSessionDao = database.userSessionDao()
    private val auditLogDao = database.auditLogDao()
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
            coroutineContext.ensureActive()
            databaseOperationCoordinator.withDatabaseOperation {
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

        val lease = sessionStore.acquireMutationLease()
            ?: return PermissionMutationResult.UnauthenticatedSession

        return try {
            val session = lease.session
            val sessionValidationError = validateSessionShape(session)
            if (sessionValidationError != null) {
                return sessionValidationError
            }

            withContext(ioDispatcher) {
                coroutineContext.ensureActive()
                lease.invalidationReasonOrNull()?.let { reason ->
                    return@withContext reason.toRejectionResult()
                }
                databaseOperationCoordinator.withDatabaseOperation {
                    writeMutex.withLock {
                        coroutineContext.ensureActive()
                        lease.invalidationReasonOrNull()?.let { reason ->
                            return@withLock reason.toRejectionResult()
                        }

                        try {
                            val preCheckRejection = database.runInTransaction(
                                Callable {
                                    validateAuthorizedSessionAndTargetSync(
                                        session = session,
                                        requestedBusinessId = trimmedBusinessId,
                                        targetUserId = trimmedTargetId
                                    )
                                }
                            )
                            lease.invalidationReasonOrNull()?.let { reason ->
                                return@withLock reason.toRejectionResult()
                            }
                            if (preCheckRejection != null) {
                                return@withLock preCheckRejection
                            }

                            val nowUtcMillis = utcTimeProvider()
                            val permissionId = uuidGenerator()
                            coroutineContext.ensureActive()

                            when (
                                val execution = sessionStore.executeWithVerifiedLease(lease) {
                                    database.runInTransaction(
                                        Callable {
                                            validateAuthorizedSessionAndTargetSync(
                                                session = session,
                                                requestedBusinessId = trimmedBusinessId,
                                                targetUserId = trimmedTargetId
                                            )?.let { rejection ->
                                                return@Callable rejection
                                            }

                                            val sessionBusinessId = session.businessId.trim()
                                            val prior = userPermissionDao.getPermissionSync(
                                                businessId = sessionBusinessId,
                                                userId = trimmedTargetId,
                                                permissionCode = validPermission.name
                                            )
                                            val savedEntity = userPermissionDao.upsertPermissionAtomicallySync(
                                                id = permissionId,
                                                businessId = sessionBusinessId,
                                                userId = trimmedTargetId,
                                                permissionCode = validPermission.name,
                                                isAllowed = if (isAllowed) 1 else 0,
                                                nowUtcMillis = nowUtcMillis
                                            )
                                            val priorAllowed = prior?.let { it.isAllowed == 1 }
                                            if (priorAllowed != isAllowed) {
                                                val action = if (isAllowed) {
                                                    AuditAction.USER_PERMISSION_GRANTED
                                                } else {
                                                    AuditAction.USER_PERMISSION_REVOKED
                                                }
                                                auditLogDao.insertSync(
                                                    AuditLogEntity(
                                                        id = uuidGenerator(),
                                                        businessId = sessionBusinessId,
                                                        actorUserId = session.ownerId.trim(),
                                                        actorType = AuditActorType.USER.name,
                                                        action = action,
                                                        entityType = AuditEntityType.USER_PERMISSION,
                                                        entityId = savedEntity.id,
                                                        beforeData = priorAllowed?.let { wasAllowed ->
                                                            AuditPayloadSerializer.serializeForAction(
                                                                action = action,
                                                                fields = mapOf(
                                                                    "permission_code" to validPermission.name,
                                                                    "is_allowed" to wasAllowed
                                                                )
                                                            )
                                                        },
                                                        afterData = AuditPayloadSerializer.serializeForAction(
                                                            action = action,
                                                            fields = mapOf(
                                                                "permission_code" to validPermission.name,
                                                                "is_allowed" to isAllowed
                                                            )
                                                        ),
                                                        reason = null,
                                                        deviceId = resolveValidatedDeviceIdSync(sessionBusinessId, session),
                                                        correlationId = null,
                                                        createdAt = nowUtcMillis
                                                    )
                                                )
                                            }
                                            PermissionMutationResult.Updated(savedEntity.toDomain())
                                        }
                                    )
                                }
                            ) {
                                is LeaseExecutionResult.Executed -> execution.value
                                is LeaseExecutionResult.Invalidated -> execution.reason.toRejectionResult()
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
        } finally {
            lease.close()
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

        val lease = sessionStore.acquireMutationLease()
            ?: return PermissionMutationResult.UnauthenticatedSession

        return try {
            val session = lease.session
            val sessionValidationError = validateSessionShape(session)
            if (sessionValidationError != null) {
                return sessionValidationError
            }

            withContext(ioDispatcher) {
                coroutineContext.ensureActive()
                lease.invalidationReasonOrNull()?.let { reason ->
                    return@withContext reason.toRejectionResult()
                }
                databaseOperationCoordinator.withDatabaseOperation {
                    writeMutex.withLock {
                        coroutineContext.ensureActive()
                        lease.invalidationReasonOrNull()?.let { reason ->
                            return@withLock reason.toRejectionResult()
                        }

                        try {
                            val preCheckRejection = database.runInTransaction(
                                Callable {
                                    validateAuthorizedSessionAndTargetSync(
                                        session = session,
                                        requestedBusinessId = trimmedBusinessId,
                                        targetUserId = trimmedTargetId
                                    )
                                }
                            )
                            lease.invalidationReasonOrNull()?.let { reason ->
                                return@withLock reason.toRejectionResult()
                            }
                            if (preCheckRejection != null) {
                                return@withLock preCheckRejection
                            }

                            val nowUtcMillis = utcTimeProvider()
                            coroutineContext.ensureActive()

                            when (
                                val execution = sessionStore.executeWithVerifiedLease(lease) {
                                    database.runInTransaction(
                                        Callable {
                                            validateAuthorizedSessionAndTargetSync(
                                                session = session,
                                                requestedBusinessId = trimmedBusinessId,
                                                targetUserId = trimmedTargetId
                                            )?.let { rejection ->
                                                return@Callable rejection
                                            }

                                            val sessionBusinessId = session.businessId.trim()
                                            val existing = userPermissionDao.getPermissionSync(
                                                businessId = sessionBusinessId,
                                                userId = trimmedTargetId,
                                                permissionCode = validPermission.name
                                            ) ?: return@Callable PermissionMutationResult.Revoked(null)

                                            val wasAllowed = existing.isAllowed == 1
                                            val updatedEntity = userPermissionDao.upsertPermissionAtomicallySync(
                                                id = existing.id,
                                                businessId = sessionBusinessId,
                                                userId = trimmedTargetId,
                                                permissionCode = validPermission.name,
                                                isAllowed = 0,
                                                nowUtcMillis = nowUtcMillis
                                            )
                                            if (wasAllowed) {
                                                auditLogDao.insertSync(
                                                    AuditLogEntity(
                                                        id = uuidGenerator(),
                                                        businessId = sessionBusinessId,
                                                        actorUserId = session.ownerId.trim(),
                                                        actorType = AuditActorType.USER.name,
                                                        action = AuditAction.USER_PERMISSION_REVOKED,
                                                        entityType = AuditEntityType.USER_PERMISSION,
                                                        entityId = updatedEntity.id,
                                                        beforeData = AuditPayloadSerializer.serializeForAction(
                                                            action = AuditAction.USER_PERMISSION_REVOKED,
                                                            fields = mapOf(
                                                                "permission_code" to validPermission.name,
                                                                "is_allowed" to true
                                                            )
                                                        ),
                                                        afterData = AuditPayloadSerializer.serializeForAction(
                                                            action = AuditAction.USER_PERMISSION_REVOKED,
                                                            fields = mapOf(
                                                                "permission_code" to validPermission.name,
                                                                "is_allowed" to false
                                                            )
                                                        ),
                                                        reason = null,
                                                        deviceId = resolveValidatedDeviceIdSync(sessionBusinessId, session),
                                                        correlationId = null,
                                                        createdAt = nowUtcMillis
                                                    )
                                                )
                                            }
                                            PermissionMutationResult.Revoked(updatedEntity.toDomain())
                                        }
                                    )
                                }
                            ) {
                                is LeaseExecutionResult.Executed -> execution.value
                                is LeaseExecutionResult.Invalidated -> execution.reason.toRejectionResult()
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
        } finally {
            lease.close()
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

        val lease = sessionStore.acquireMutationLease()
            ?: return PermissionListResult.UnauthenticatedSession

        return try {
            val session = lease.session
            if (validateSessionShape(session) != null) {
                return PermissionListResult.InvalidSession
            }

            withContext(ioDispatcher) {
                coroutineContext.ensureActive()
                lease.invalidationReasonOrNull()?.let { reason ->
                    return@withContext when (reason) {
                        SessionInvalidationReason.CLEARED -> PermissionListResult.UnauthenticatedSession
                        SessionInvalidationReason.REPLACED -> PermissionListResult.InvalidSession
                    }
                }
                databaseOperationCoordinator.withDatabaseOperation {
                    try {
                        when (
                            val execution = sessionStore.executeWithVerifiedLease(lease) {
                                database.runInTransaction(
                                    Callable {
                                        val sessionBusinessId = session.businessId.trim()
                                        val sessionActorId = session.ownerId.trim()

                                        val sessionBusiness = userPermissionDao.getBusinessByIdSync(sessionBusinessId)
                                            ?: return@Callable PermissionListResult.InvalidSession

                                        val actor = userDao.getUserByIdSync(sessionActorId)
                                            ?: return@Callable PermissionListResult.InvalidSession

                                        if (actor.businessId != sessionBusiness.id) {
                                            return@Callable PermissionListResult.InvalidSession
                                        }

                                        if (sessionBusiness.id != trimmedBusinessId) {
                                            return@Callable PermissionListResult.TenantMismatch
                                        }

                                        val actorRole = runCatching { UserRole.fromStorage(actor.role) }.getOrNull()
                                        val actorStatus = runCatching { UserStatus.fromStorage(actor.status) }.getOrNull()
                                        if (actorRole != UserRole.OWNER || actorStatus != UserStatus.ACTIVE) {
                                            return@Callable PermissionListResult.ActorNotActiveOwner
                                        }

                                        val targetUser = userDao.getUserByIdSync(trimmedUserId)
                                            ?: return@Callable PermissionListResult.UserNotFound

                                        if (targetUser.businessId != trimmedBusinessId) {
                                            return@Callable PermissionListResult.TenantMismatch
                                        }

                                        val permissions = userPermissionDao.getPermissionsForUserSync(
                                            businessId = trimmedBusinessId,
                                            userId = trimmedUserId
                                        ).map { it.toDomain() }

                                        PermissionListResult.Success(permissions)
                                    }
                                )
                            }
                        ) {
                            is LeaseExecutionResult.Executed -> execution.value
                            is LeaseExecutionResult.Invalidated -> when (execution.reason) {
                                SessionInvalidationReason.CLEARED -> PermissionListResult.UnauthenticatedSession
                                SessionInvalidationReason.REPLACED -> PermissionListResult.InvalidSession
                            }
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
        } finally {
            lease.close()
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

        return databaseOperationCoordinator.observeDatabaseFlow {
            userPermissionDao.observePermissionsForUser(
                businessId = trimmedBusinessId,
                userId = trimmedUserId
            )
                .map { entities ->
                    val session = sessionStore.getAuthenticatedSession() ?: return@map emptyList()
                    if (session.businessId.trim() != trimmedBusinessId) return@map emptyList()
                    val actor = userDao.getUserByIdSync(session.ownerId.trim()) ?: return@map emptyList()
                    val actorRole = runCatching { UserRole.fromStorage(actor.role) }.getOrNull()
                    val actorStatus = runCatching { UserStatus.fromStorage(actor.status) }.getOrNull()
                    if (actor.businessId != trimmedBusinessId ||
                        actorRole != UserRole.OWNER ||
                        actorStatus != UserStatus.ACTIVE
                    ) {
                        return@map emptyList()
                    }
                    entities.mapNotNull { it.toDomainOrNull() }
                }
        }.flowOn(ioDispatcher)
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

    private fun validateAuthorizedSessionAndTargetSync(
        session: AuthenticatedOwnerSession,
        requestedBusinessId: String,
        targetUserId: String
    ): PermissionMutationResult? {
        val sessionBusinessId = session.businessId.trim()
        val sessionActorId = session.ownerId.trim()

        val sessionBusiness = userPermissionDao.getBusinessByIdSync(sessionBusinessId)
            ?: return PermissionMutationResult.InvalidSession

        val actor = userDao.getUserByIdSync(sessionActorId)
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

        val target = userDao.getUserByIdSync(targetUserId)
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

    private fun resolveValidatedDeviceIdSync(
        businessId: String,
        session: AuthenticatedOwnerSession
    ): String? {
        val boundSessionDeviceId = session.userSessionId?.trim()?.takeIf { it.isNotEmpty() }
            ?.let { sessionId -> userSessionDao.getSessionByIdSync(sessionId)?.deviceId }
        val candidateId = session.deviceId?.trim()?.takeIf { it.isNotEmpty() }
            ?: boundSessionDeviceId
            ?: return null
        val device = registeredDeviceDao.getDeviceByIdSync(candidateId) ?: return null
        return if (device.businessId == businessId) device.id else null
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

    private fun SessionInvalidationReason.toRejectionResult(): PermissionMutationResult {
        return when (this) {
            SessionInvalidationReason.CLEARED -> PermissionMutationResult.UnauthenticatedSession
            SessionInvalidationReason.REPLACED -> PermissionMutationResult.InvalidSession
        }
    }
}
