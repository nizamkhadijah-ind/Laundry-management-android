package com.nizamkhadijah.laundrymanagement.data.repository

import com.nizamkhadijah.laundrymanagement.data.local.database.AppDatabase
import com.nizamkhadijah.laundrymanagement.data.local.database.DatabaseOperationCoordinator
import com.nizamkhadijah.laundrymanagement.data.local.entity.AuditLogEntity
import com.nizamkhadijah.laundrymanagement.data.local.entity.BusinessSecuritySettingsEntity
import com.nizamkhadijah.laundrymanagement.domain.model.AuditAction
import com.nizamkhadijah.laundrymanagement.domain.model.AuditActorType
import com.nizamkhadijah.laundrymanagement.domain.model.AuditEntityType
import com.nizamkhadijah.laundrymanagement.domain.model.AutoLockDurationOption
import com.nizamkhadijah.laundrymanagement.domain.model.AutoLockSettings
import com.nizamkhadijah.laundrymanagement.domain.model.AutoLockSettingsResult
import com.nizamkhadijah.laundrymanagement.domain.model.BusinessStatus
import com.nizamkhadijah.laundrymanagement.domain.model.UserRole
import com.nizamkhadijah.laundrymanagement.domain.model.UserSessionStatus
import com.nizamkhadijah.laundrymanagement.domain.model.UserStatus
import com.nizamkhadijah.laundrymanagement.domain.security.AuditPayloadSerializer
import com.nizamkhadijah.laundrymanagement.domain.security.AuthenticatedOwnerSession
import com.nizamkhadijah.laundrymanagement.domain.security.LeaseExecutionResult
import com.nizamkhadijah.laundrymanagement.domain.security.ProcessAuthSessionStore
import com.nizamkhadijah.laundrymanagement.domain.security.SessionInvalidationReason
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
 * Implements [SecuritySettingsRepository] with mandatory [DatabaseOperationCoordinator]
 * admission control for suspending database operations (M6-01B-07).
 *
 * Protected operations:
 * - [getAutoLockSettings]: input validation -> ioDispatcher -> cancellation check ->
 *   DB operation lease -> Room DAO read.
 * - [updateIdleAutoLock], [updateBackgroundAutoLock] (via [updateSetting]):
 *   input validation -> session mutation lease -> in-memory session check -> ioDispatcher ->
 *   cancellation/invalidation check -> DB operation lease -> writeMutex ->
 *   cancellation/invalidation re-check -> executeWithVerifiedLease -> Room transaction.
 *
 * [withDatabaseOperation] sits outside the `try/catch` block that maps exceptions to
 * [AutoLockSettingsResult.StorageError] so `DatabaseMaintenanceInProgressException` propagates
 * directly to callers.
 *
 * NOTE: [observeAutoLockSettings] returns a reactive Room `Flow` and is intentionally NOT
 * wrapped with [DatabaseOperationCoordinator] in M6-01B-07; Room Flow maintenance gating is
 * deferred to a dedicated centralized Flow maintenance strategy milestone.
 */
class SecuritySettingsRepositoryImpl(
    private val database: AppDatabase,
    private val sessionStore: ProcessAuthSessionStore,
    private val databaseOperationCoordinator: DatabaseOperationCoordinator,
    private val ioDispatcher: CoroutineDispatcher = Dispatchers.IO,
    private val utcTimeProvider: () -> Long = { System.currentTimeMillis() },
    private val uuidGenerator: () -> String = { UUID.randomUUID().toString() }
) : SecuritySettingsRepository {

    private val businessDao = database.businessDao()
    private val userDao = database.userDao()
    private val userSessionDao = database.userSessionDao()
    private val registeredDeviceDao = database.registeredDeviceDao()
    private val settingsDao = database.businessSecuritySettingsDao()
    private val auditLogDao = database.auditLogDao()
    private val writeMutex = Mutex()

    override suspend fun getAutoLockSettings(businessId: String): AutoLockSettings {
        val trimmed = businessId.trim()
        if (trimmed.isEmpty()) return AutoLockSettings()
        return withContext(ioDispatcher) {
            coroutineContext.ensureActive()
            databaseOperationCoordinator.withDatabaseOperation {
                settingsDao.getByBusinessId(trimmed)?.toDomain() ?: AutoLockSettings()
            }
        }
    }

    override fun observeAutoLockSettings(businessId: String): Flow<AutoLockSettings> {
        val trimmed = businessId.trim()
        if (trimmed.isEmpty()) return flowOf(AutoLockSettings())
        return settingsDao.observeByBusinessId(trimmed)
            .map { entity -> entity?.toDomain() ?: AutoLockSettings() }
            .flowOn(ioDispatcher)
    }

    override suspend fun updateIdleAutoLock(
        businessId: String,
        option: AutoLockDurationOption
    ): AutoLockSettingsResult {
        return updateSetting(businessId) { existing, validBusinessId, nowUtcMillis ->
            BusinessSecuritySettingsEntity(
                businessId = validBusinessId,
                idleTimeout = option.name,
                backgroundTimeout = existing?.backgroundTimeout
                    ?: AutoLockDurationOption.FIVE_MINUTES.name,
                updatedAt = nowUtcMillis
            )
        }
    }

    override suspend fun updateBackgroundAutoLock(
        businessId: String,
        option: AutoLockDurationOption
    ): AutoLockSettingsResult {
        return updateSetting(businessId) { existing, validBusinessId, nowUtcMillis ->
            BusinessSecuritySettingsEntity(
                businessId = validBusinessId,
                idleTimeout = existing?.idleTimeout
                    ?: AutoLockDurationOption.FIVE_MINUTES.name,
                backgroundTimeout = option.name,
                updatedAt = nowUtcMillis
            )
        }
    }

    private suspend fun updateSetting(
        businessId: String,
        buildUpdatedEntity: (
            existing: BusinessSecuritySettingsEntity?,
            validBusinessId: String,
            nowUtcMillis: Long
        ) -> BusinessSecuritySettingsEntity
    ): AutoLockSettingsResult {
        val trimmedBusinessId = businessId.trim()
        if (trimmedBusinessId.isEmpty()) {
            return AutoLockSettingsResult.InvalidInput
        }

        val lease = sessionStore.acquireMutationLease()
            ?: return AutoLockSettingsResult.UnauthenticatedSession

        return try {
            val session = lease.session
            val sessionBusinessId = session.businessId.trim()
            val sessionActorId = session.ownerId.trim()
            if (sessionBusinessId.isEmpty() || sessionActorId.isEmpty()) {
                return AutoLockSettingsResult.InvalidSession
            }

            withContext(ioDispatcher) {
                coroutineContext.ensureActive()
                lease.invalidationReasonOrNull()?.let { reason ->
                    return@withContext reason.toRejection()
                }
                databaseOperationCoordinator.withDatabaseOperation {
                    writeMutex.withLock {
                        coroutineContext.ensureActive()
                        lease.invalidationReasonOrNull()?.let { reason ->
                            return@withLock reason.toRejection()
                        }

                        try {
                            val nowUtcMillis = utcTimeProvider()
                            coroutineContext.ensureActive()

                            val execution = sessionStore.executeWithVerifiedLease(lease) {
                                database.runInTransaction(
                                    Callable {
                                        val business = businessDao.getBusinessByIdSync(sessionBusinessId)
                                            ?: return@Callable AutoLockSettingsResult.InvalidSession
                                        val businessStatus = runCatching {
                                            BusinessStatus.fromStorage(business.businessStatus)
                                        }.getOrNull()
                                        if (businessStatus != BusinessStatus.ACTIVE) {
                                            return@Callable AutoLockSettingsResult.InvalidSession
                                        }
                                        if (business.id != trimmedBusinessId) {
                                            return@Callable AutoLockSettingsResult.TenantMismatch
                                        }

                                        val actor = userDao.getUserByIdSync(sessionActorId)
                                            ?: return@Callable AutoLockSettingsResult.ActorNotActiveOwner
                                        if (actor.businessId != business.id) {
                                            return@Callable AutoLockSettingsResult.InvalidSession
                                        }
                                        val role = runCatching { UserRole.fromStorage(actor.role) }.getOrNull()
                                        val status = runCatching { UserStatus.fromStorage(actor.status) }.getOrNull()
                                        if (role != UserRole.OWNER || status != UserStatus.ACTIVE) {
                                            return@Callable AutoLockSettingsResult.ActorNotActiveOwner
                                        }

                                        var resolvedDeviceId: String? = null
                                        val boundUserSessionId = session.userSessionId?.trim()
                                        if (boundUserSessionId != null) {
                                            if (boundUserSessionId.isEmpty()) {
                                                return@Callable AutoLockSettingsResult.InvalidSession
                                            }
                                            val dbSession = userSessionDao.getSessionByIdSync(boundUserSessionId)
                                                ?: return@Callable AutoLockSettingsResult.InvalidSession
                                            val dbSessionStatus = runCatching {
                                                UserSessionStatus.fromStorage(dbSession.status)
                                            }.getOrNull()
                                            if (dbSession.businessId != business.id ||
                                                dbSession.userId != actor.id ||
                                                dbSessionStatus != UserSessionStatus.ACTIVE
                                            ) {
                                                return@Callable AutoLockSettingsResult.InvalidSession
                                            }
                                            resolvedDeviceId = dbSession.deviceId
                                        }

                                        val existing = settingsDao.getByBusinessIdSync(business.id)
                                        val updatedEntity = buildUpdatedEntity(existing, business.id, nowUtcMillis)
                                        if (existing == null) {
                                            settingsDao.insertSync(updatedEntity)
                                        } else {
                                            settingsDao.updateSync(updatedEntity)
                                        }
                                        val settingsChanged = existing == null ||
                                            existing.idleTimeout != updatedEntity.idleTimeout ||
                                            existing.backgroundTimeout != updatedEntity.backgroundTimeout
                                        if (settingsChanged) {
                                            auditLogDao.insertSync(
                                                AuditLogEntity(
                                                    id = uuidGenerator(),
                                                    businessId = business.id,
                                                    actorUserId = actor.id,
                                                    actorType = AuditActorType.USER.name,
                                                    action = AuditAction.BUSINESS_SECURITY_SETTINGS_UPDATED,
                                                    entityType = AuditEntityType.BUSINESS_SECURITY_SETTINGS,
                                                    entityId = business.id,
                                                    beforeData = existing?.let { prev ->
                                                        AuditPayloadSerializer.serializeForAction(
                                                            action = AuditAction.BUSINESS_SECURITY_SETTINGS_UPDATED,
                                                            fields = mapOf(
                                                                "idle_timeout" to prev.idleTimeout,
                                                                "background_timeout" to prev.backgroundTimeout
                                                            )
                                                        )
                                                    },
                                                    afterData = AuditPayloadSerializer.serializeForAction(
                                                        action = AuditAction.BUSINESS_SECURITY_SETTINGS_UPDATED,
                                                        fields = mapOf(
                                                            "idle_timeout" to updatedEntity.idleTimeout,
                                                            "background_timeout" to updatedEntity.backgroundTimeout
                                                        )
                                                    ),
                                                    reason = null,
                                                    deviceId = resolveValidatedDeviceIdSync(
                                                        businessId = business.id,
                                                        session = session,
                                                        boundSessionDeviceId = resolvedDeviceId
                                                    ),
                                                    correlationId = null,
                                                    createdAt = nowUtcMillis
                                                )
                                            )
                                        }
                                        AutoLockSettingsResult.Success(updatedEntity.toDomain())
                                    }
                                )
                            }
                            when (execution) {
                                is LeaseExecutionResult.Executed -> execution.value
                                is LeaseExecutionResult.Invalidated -> execution.reason.toRejection()
                            }
                        } catch (e: CancellationException) {
                            throw e
                        } catch (e: Exception) {
                            AutoLockSettingsResult.StorageError(
                                message = "Gagal menyimpan pengaturan auto-lock",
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

    private fun resolveValidatedDeviceIdSync(
        businessId: String,
        session: AuthenticatedOwnerSession,
        boundSessionDeviceId: String?
    ): String? {
        val candidateId = session.deviceId?.trim()?.takeIf { it.isNotEmpty() }
            ?: boundSessionDeviceId
            ?: return null
        val device = registeredDeviceDao.getDeviceByIdSync(candidateId) ?: return null
        return if (device.businessId == businessId) device.id else null
    }

    private fun BusinessSecuritySettingsEntity.toDomain(): AutoLockSettings {
        return AutoLockSettings(
            idleTimeout = AutoLockDurationOption.fromStorage(idleTimeout),
            backgroundTimeout = AutoLockDurationOption.fromStorage(backgroundTimeout)
        )
    }

    private fun SessionInvalidationReason.toRejection(): AutoLockSettingsResult {
        return when (this) {
            SessionInvalidationReason.CLEARED -> AutoLockSettingsResult.UnauthenticatedSession
            SessionInvalidationReason.REPLACED -> AutoLockSettingsResult.InvalidSession
        }
    }
}
