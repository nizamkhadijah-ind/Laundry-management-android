package com.nizamkhadijah.laundrymanagement.data.repository

import com.nizamkhadijah.laundrymanagement.data.local.dao.BusinessSettingVersionWithEffectiveUntil
import com.nizamkhadijah.laundrymanagement.data.local.dao.RepositoryOnlyDomainGDaoWrite
import com.nizamkhadijah.laundrymanagement.data.local.database.AppDatabase
import com.nizamkhadijah.laundrymanagement.data.local.database.DatabaseOperationCoordinator
import com.nizamkhadijah.laundrymanagement.data.local.entity.AuditLogEntity
import com.nizamkhadijah.laundrymanagement.data.local.entity.BusinessSettingEntity
import com.nizamkhadijah.laundrymanagement.data.local.entity.BusinessSettingVersionEntity
import com.nizamkhadijah.laundrymanagement.domain.model.AuditAction
import com.nizamkhadijah.laundrymanagement.domain.model.AuditActorType
import com.nizamkhadijah.laundrymanagement.domain.model.AuditEntityType
import com.nizamkhadijah.laundrymanagement.domain.model.BusinessSetting
import com.nizamkhadijah.laundrymanagement.domain.model.BusinessSettingConstants
import com.nizamkhadijah.laundrymanagement.domain.model.BusinessSettingHistoryResult
import com.nizamkhadijah.laundrymanagement.domain.model.BusinessSettingReadResult
import com.nizamkhadijah.laundrymanagement.domain.model.BusinessSettingUpdateResult
import com.nizamkhadijah.laundrymanagement.domain.model.BusinessSettingValueType
import com.nizamkhadijah.laundrymanagement.domain.model.BusinessSettingVersion
import com.nizamkhadijah.laundrymanagement.domain.model.BusinessSettingVersionAtResult
import com.nizamkhadijah.laundrymanagement.domain.model.BusinessStatus
import com.nizamkhadijah.laundrymanagement.domain.model.OperatingHoursSchedule
import com.nizamkhadijah.laundrymanagement.domain.model.UserRole
import com.nizamkhadijah.laundrymanagement.domain.model.UserSessionStatus
import com.nizamkhadijah.laundrymanagement.domain.model.UserStatus
import com.nizamkhadijah.laundrymanagement.domain.security.AuditPayloadSerializer
import com.nizamkhadijah.laundrymanagement.domain.security.AuthenticatedOwnerSession
import com.nizamkhadijah.laundrymanagement.domain.security.LeaseExecutionResult
import com.nizamkhadijah.laundrymanagement.domain.security.ProcessAuthSessionStore
import com.nizamkhadijah.laundrymanagement.domain.security.SessionInvalidationReason
import com.nizamkhadijah.laundrymanagement.domain.settings.OperatingHoursCanonicalResult
import com.nizamkhadijah.laundrymanagement.domain.settings.OperatingHoursJsonCodec
import java.util.UUID
import java.util.concurrent.Callable
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

/**
 * Implements [BusinessSettingsRepository] with mandatory [DatabaseOperationCoordinator]
 * admission control (M6-01B-06).
 *
 * All 5 public operations acquire a DB operation lease before touching Room:
 * - Reads: [getOperatingHours], [getOperatingHoursHistory], [getOperatingHoursEffectiveAt]
 *   Order: input validation -> session lease -> ioDispatcher -> cancellation/session check ->
 *   DB lease -> session verification -> Room transaction.
 * - Mutations: [updateOperatingHours], [updateOperatingHoursSchedule] (via [commitCanonicalOperatingHours])
 *   Order: input/JSON validation -> session lease -> ioDispatcher -> cancellation/session check ->
 *   DB lease -> writeMutex -> cancellation/session re-check -> session verification -> Room transaction.
 *
 * [withDatabaseOperation] sits outside Room `try/catch` blocks so
 * `DatabaseMaintenanceInProgressException` propagates to callers instead of being mapped to
 * `DatabaseError`.
 */
@OptIn(RepositoryOnlyDomainGDaoWrite::class)
class BusinessSettingsRepositoryImpl internal constructor(
    private val database: AppDatabase,
    private val sessionStore: ProcessAuthSessionStore,
    private val databaseOperationCoordinator: DatabaseOperationCoordinator,
    private val ioDispatcher: CoroutineDispatcher = Dispatchers.IO,
    private val utcTimeProvider: () -> Long = { System.currentTimeMillis() },
    private val uuidGenerator: () -> String = { UUID.randomUUID().toString() },
    private val insertVersionAction: (BusinessSettingVersionEntity) -> Unit = { entity ->
        database.businessSettingVersionDao().insertSync(BusinessSettingsRepositoryWriteAccess, entity)
    },
    private val updateSettingAction: (
        current: BusinessSettingEntity,
        settingValue: String,
        valueType: String,
        updatedByUserId: String,
        updatedAt: Long
    ) -> Int = { current, settingValue, valueType, updatedByUserId, updatedAt ->
        database.businessSettingDao().updateCurrentValueSync(
            access = BusinessSettingsRepositoryWriteAccess,
            businessId = current.businessId,
            id = current.id,
            settingKey = current.settingKey,
            settingValue = settingValue,
            valueType = valueType,
            updatedByUserId = updatedByUserId,
            updatedAt = updatedAt
        )
    },
    private val insertAuditLogAction: (AuditLogEntity) -> Unit = { entity ->
        database.auditLogDao().insertSync(entity)
    }
) : BusinessSettingsRepository {

    constructor(
        database: AppDatabase,
        sessionStore: ProcessAuthSessionStore,
        databaseOperationCoordinator: DatabaseOperationCoordinator,
        ioDispatcher: CoroutineDispatcher = Dispatchers.IO,
        utcTimeProvider: () -> Long = { System.currentTimeMillis() },
        uuidGenerator: () -> String = { UUID.randomUUID().toString() }
    ) : this(
        database = database,
        sessionStore = sessionStore,
        databaseOperationCoordinator = databaseOperationCoordinator,
        ioDispatcher = ioDispatcher,
        utcTimeProvider = utcTimeProvider,
        uuidGenerator = uuidGenerator,
        insertVersionAction = { entity ->
            database.businessSettingVersionDao().insertSync(BusinessSettingsRepositoryWriteAccess, entity)
        },
        updateSettingAction = { current, settingValue, valueType, updatedByUserId, updatedAt ->
            database.businessSettingDao().updateCurrentValueSync(
                access = BusinessSettingsRepositoryWriteAccess,
                businessId = current.businessId,
                id = current.id,
                settingKey = current.settingKey,
                settingValue = settingValue,
                valueType = valueType,
                updatedByUserId = updatedByUserId,
                updatedAt = updatedAt
            )
        },
        insertAuditLogAction = { entity -> database.auditLogDao().insertSync(entity) }
    )

    private val businessDao = database.businessDao()
    private val userDao = database.userDao()
    private val userSessionDao = database.userSessionDao()
    private val registeredDeviceDao = database.registeredDeviceDao()
    private val settingDao = database.businessSettingDao()
    private val versionDao = database.businessSettingVersionDao()
    private val writeMutex = Mutex()

    override suspend fun getOperatingHours(
        businessId: String,
        settingKey: String
    ): BusinessSettingReadResult {
        val trimmedBusinessId = businessId.trim()
        if (trimmedBusinessId.isEmpty()) {
            return BusinessSettingReadResult.InvalidInput
        }
        if (!OperatingHoursJsonCodec.isAllowedSettingKey(settingKey)) {
            return BusinessSettingReadResult.UnsupportedSettingKey
        }

        val lease = sessionStore.acquireMutationLease()
            ?: return BusinessSettingReadResult.UnauthenticatedSession

        return try {
            withContext(ioDispatcher) {
                coroutineContext.ensureActive()
                lease.invalidationReasonOrNull()?.let { reason ->
                    return@withContext when (reason) {
                        SessionInvalidationReason.CLEARED -> BusinessSettingReadResult.UnauthenticatedSession
                        SessionInvalidationReason.REPLACED -> BusinessSettingReadResult.InvalidSession
                    }
                }
                databaseOperationCoordinator.withDatabaseOperation {
                    try {
                        val execution = sessionStore.executeWithVerifiedLease(lease) {
                            database.runInTransaction(
                                Callable {
                                    when (val auth = authorizeActiveOwnerSync(lease.session, trimmedBusinessId)) {
                                        is OwnerAuthSyncResult.Authorized -> Unit
                                        is OwnerAuthSyncResult.Denied -> return@Callable when (auth.reason) {
                                            AuthFailureReason.INVALID_SESSION -> BusinessSettingReadResult.InvalidSession
                                            AuthFailureReason.ACTOR_NOT_ACTIVE_OWNER -> BusinessSettingReadResult.ActorNotActiveOwner
                                            AuthFailureReason.TENANT_MISMATCH -> BusinessSettingReadResult.TenantMismatch
                                        }
                                    }

                                    val entity = settingDao.getByBusinessAndKeySync(trimmedBusinessId, settingKey)
                                        ?: return@Callable BusinessSettingReadResult.SettingNotFound
                                    val scheduleResult = OperatingHoursJsonCodec.validateAndCanonicalize(entity.settingValue)
                                    val parsedSchedule = when (scheduleResult) {
                                        is OperatingHoursCanonicalResult.Valid -> scheduleResult.schedule
                                        is OperatingHoursCanonicalResult.Invalid -> {
                                            return@Callable BusinessSettingReadResult.DatabaseError(
                                                message = "Data jam operasional tersimpan korup atau tidak sesuai schema: ${scheduleResult.message}"
                                            )
                                        }
                                    }
                                    BusinessSettingReadResult.Success(
                                        setting = entity.toDomain(),
                                        parsedSchedule = parsedSchedule
                                    )
                                }
                            )
                        }
                        when (execution) {
                            is LeaseExecutionResult.Executed -> execution.value
                            is LeaseExecutionResult.Invalidated -> when (execution.reason) {
                                SessionInvalidationReason.CLEARED -> BusinessSettingReadResult.UnauthenticatedSession
                                SessionInvalidationReason.REPLACED -> BusinessSettingReadResult.InvalidSession
                            }
                        }
                    } catch (e: CancellationException) {
                        throw e
                    } catch (e: Exception) {
                        BusinessSettingReadResult.DatabaseError(
                            message = "Gagal membaca pengaturan jam operasional usaha",
                            cause = e
                        )
                    }
                }
            }
        } finally {
            lease.close()
        }
    }

    override suspend fun getOperatingHoursHistory(
        businessId: String,
        settingKey: String
    ): BusinessSettingHistoryResult {
        val trimmedBusinessId = businessId.trim()
        if (trimmedBusinessId.isEmpty()) {
            return BusinessSettingHistoryResult.InvalidInput
        }
        if (!OperatingHoursJsonCodec.isAllowedSettingKey(settingKey)) {
            return BusinessSettingHistoryResult.UnsupportedSettingKey
        }

        val lease = sessionStore.acquireMutationLease()
            ?: return BusinessSettingHistoryResult.UnauthenticatedSession

        return try {
            withContext(ioDispatcher) {
                coroutineContext.ensureActive()
                lease.invalidationReasonOrNull()?.let { reason ->
                    return@withContext when (reason) {
                        SessionInvalidationReason.CLEARED -> BusinessSettingHistoryResult.UnauthenticatedSession
                        SessionInvalidationReason.REPLACED -> BusinessSettingHistoryResult.InvalidSession
                    }
                }
                databaseOperationCoordinator.withDatabaseOperation {
                    try {
                        val execution = sessionStore.executeWithVerifiedLease(lease) {
                            database.runInTransaction(
                                Callable {
                                    when (val auth = authorizeActiveOwnerSync(lease.session, trimmedBusinessId)) {
                                        is OwnerAuthSyncResult.Authorized -> Unit
                                        is OwnerAuthSyncResult.Denied -> return@Callable when (auth.reason) {
                                            AuthFailureReason.INVALID_SESSION -> BusinessSettingHistoryResult.InvalidSession
                                            AuthFailureReason.ACTOR_NOT_ACTIVE_OWNER -> BusinessSettingHistoryResult.ActorNotActiveOwner
                                            AuthFailureReason.TENANT_MISMATCH -> BusinessSettingHistoryResult.TenantMismatch
                                        }
                                    }

                                    val rows = versionDao.listHistoryWithDerivedEffectiveUntilSync(
                                        businessId = trimmedBusinessId,
                                        settingKey = settingKey
                                    )
                                    BusinessSettingHistoryResult.Success(rows.map { it.toDomain() })
                                }
                            )
                        }
                        when (execution) {
                            is LeaseExecutionResult.Executed -> execution.value
                            is LeaseExecutionResult.Invalidated -> when (execution.reason) {
                                SessionInvalidationReason.CLEARED -> BusinessSettingHistoryResult.UnauthenticatedSession
                                SessionInvalidationReason.REPLACED -> BusinessSettingHistoryResult.InvalidSession
                            }
                        }
                    } catch (e: CancellationException) {
                        throw e
                    } catch (e: Exception) {
                        BusinessSettingHistoryResult.DatabaseError(
                            message = "Gagal membaca histori versi pengaturan usaha",
                            cause = e
                        )
                    }
                }
            }
        } finally {
            lease.close()
        }
    }

    override suspend fun getOperatingHoursEffectiveAt(
        businessId: String,
        atUtcMillis: Long,
        settingKey: String
    ): BusinessSettingVersionAtResult {
        val trimmedBusinessId = businessId.trim()
        if (trimmedBusinessId.isEmpty() || atUtcMillis < 0L) {
            return BusinessSettingVersionAtResult.InvalidInput
        }
        if (!OperatingHoursJsonCodec.isAllowedSettingKey(settingKey)) {
            return BusinessSettingVersionAtResult.UnsupportedSettingKey
        }

        val lease = sessionStore.acquireMutationLease()
            ?: return BusinessSettingVersionAtResult.UnauthenticatedSession

        return try {
            withContext(ioDispatcher) {
                coroutineContext.ensureActive()
                lease.invalidationReasonOrNull()?.let { reason ->
                    return@withContext when (reason) {
                        SessionInvalidationReason.CLEARED -> BusinessSettingVersionAtResult.UnauthenticatedSession
                        SessionInvalidationReason.REPLACED -> BusinessSettingVersionAtResult.InvalidSession
                    }
                }
                databaseOperationCoordinator.withDatabaseOperation {
                    try {
                        val execution = sessionStore.executeWithVerifiedLease(lease) {
                            database.runInTransaction(
                                Callable {
                                    when (val auth = authorizeActiveOwnerSync(lease.session, trimmedBusinessId)) {
                                        is OwnerAuthSyncResult.Authorized -> Unit
                                        is OwnerAuthSyncResult.Denied -> return@Callable when (auth.reason) {
                                            AuthFailureReason.INVALID_SESSION -> BusinessSettingVersionAtResult.InvalidSession
                                            AuthFailureReason.ACTOR_NOT_ACTIVE_OWNER -> BusinessSettingVersionAtResult.ActorNotActiveOwner
                                            AuthFailureReason.TENANT_MISMATCH -> BusinessSettingVersionAtResult.TenantMismatch
                                        }
                                    }

                                    val row = versionDao.getEffectiveAtTimestampSync(
                                        businessId = trimmedBusinessId,
                                        settingKey = settingKey,
                                        atUtcMillis = atUtcMillis
                                    ) ?: return@Callable BusinessSettingVersionAtResult.NotEffectiveAtTimestamp

                                    when (val parsed = OperatingHoursJsonCodec.validateAndCanonicalize(row.settingValueSnapshot)) {
                                        is OperatingHoursCanonicalResult.Valid -> BusinessSettingVersionAtResult.Found(
                                            version = row.toDomain(),
                                            parsedSchedule = parsed.schedule
                                        )
                                        is OperatingHoursCanonicalResult.Invalid -> BusinessSettingVersionAtResult.DatabaseError(
                                            message = "Snapshot versi pengaturan tidak valid: ${parsed.message}"
                                        )
                                    }
                                }
                            )
                        }
                        when (execution) {
                            is LeaseExecutionResult.Executed -> execution.value
                            is LeaseExecutionResult.Invalidated -> when (execution.reason) {
                                SessionInvalidationReason.CLEARED -> BusinessSettingVersionAtResult.UnauthenticatedSession
                                SessionInvalidationReason.REPLACED -> BusinessSettingVersionAtResult.InvalidSession
                            }
                        }
                    } catch (e: CancellationException) {
                        throw e
                    } catch (e: Exception) {
                        BusinessSettingVersionAtResult.DatabaseError(
                            message = "Gagal membaca versi pengaturan efektif pada waktu target",
                            cause = e
                        )
                    }
                }
            }
        } finally {
            lease.close()
        }
    }

    override suspend fun updateOperatingHours(
        businessId: String,
        settingKey: String,
        valueType: BusinessSettingValueType,
        rawSettingValueJson: String,
        changeReason: String?
    ): BusinessSettingUpdateResult {
        val trimmedBusinessId = businessId.trim()
        if (trimmedBusinessId.isEmpty()) {
            return BusinessSettingUpdateResult.ValidationError("ID usaha wajib diisi.")
        }
        if (!OperatingHoursJsonCodec.isAllowedSettingKey(settingKey)) {
            return BusinessSettingUpdateResult.UnsupportedSettingKey
        }
        if (valueType != BusinessSettingValueType.JSON) {
            return BusinessSettingUpdateResult.InvalidValueType
        }

        val canonicalResult = when (val parsed = OperatingHoursJsonCodec.validateAndCanonicalize(rawSettingValueJson)) {
            is OperatingHoursCanonicalResult.Valid -> parsed
            is OperatingHoursCanonicalResult.Invalid -> {
                return BusinessSettingUpdateResult.ValidationError(parsed.message)
            }
        }

        return commitCanonicalOperatingHours(
            trimmedBusinessId = trimmedBusinessId,
            settingKey = settingKey,
            canonical = canonicalResult,
            changeReason = changeReason
        )
    }

    override suspend fun updateOperatingHoursSchedule(
        businessId: String,
        schedule: OperatingHoursSchedule,
        changeReason: String?
    ): BusinessSettingUpdateResult {
        val trimmedBusinessId = businessId.trim()
        if (trimmedBusinessId.isEmpty()) {
            return BusinessSettingUpdateResult.ValidationError("ID usaha wajib diisi.")
        }

        val canonicalResult = when (val serialized = OperatingHoursJsonCodec.validateAndSerialize(schedule)) {
            is OperatingHoursCanonicalResult.Valid -> serialized
            is OperatingHoursCanonicalResult.Invalid -> {
                return BusinessSettingUpdateResult.ValidationError(serialized.message)
            }
        }

        return commitCanonicalOperatingHours(
            trimmedBusinessId = trimmedBusinessId,
            settingKey = BusinessSettingConstants.SETTING_KEY_OPERATING_HOURS,
            canonical = canonicalResult,
            changeReason = changeReason
        )
    }

    private suspend fun commitCanonicalOperatingHours(
        trimmedBusinessId: String,
        settingKey: String,
        canonical: OperatingHoursCanonicalResult.Valid,
        changeReason: String?
    ): BusinessSettingUpdateResult {
        val lease = sessionStore.acquireMutationLease()
            ?: return BusinessSettingUpdateResult.UnauthenticatedSession

        return try {
            withContext(ioDispatcher) {
                coroutineContext.ensureActive()
                lease.invalidationReasonOrNull()?.let { reason ->
                    return@withContext reason.toUpdateRejection()
                }
                databaseOperationCoordinator.withDatabaseOperation {
                    writeMutex.withLock {
                        coroutineContext.ensureActive()
                        lease.invalidationReasonOrNull()?.let { reason ->
                            return@withLock reason.toUpdateRejection()
                        }

                        try {
                            val execution = sessionStore.executeWithVerifiedLease(lease) {
                                database.runInTransaction(
                                    Callable {
                                        val auth = when (val res = authorizeActiveOwnerSync(lease.session, trimmedBusinessId)) {
                                            is OwnerAuthSyncResult.Authorized -> res
                                            is OwnerAuthSyncResult.Denied -> return@Callable when (res.reason) {
                                                AuthFailureReason.INVALID_SESSION -> BusinessSettingUpdateResult.InvalidSession
                                                AuthFailureReason.ACTOR_NOT_ACTIVE_OWNER -> BusinessSettingUpdateResult.ActorNotActiveOwner
                                                AuthFailureReason.TENANT_MISMATCH -> BusinessSettingUpdateResult.TenantMismatch
                                            }
                                        }

                                        val currentSetting = settingDao.getByBusinessAndKeySync(
                                            businessId = auth.businessId,
                                            settingKey = settingKey
                                        ) ?: return@Callable BusinessSettingUpdateResult.SettingNotFound

                                        val latestVersion = versionDao.getLatestByBusinessAndKeySync(
                                            businessId = auth.businessId,
                                            settingKey = settingKey
                                        ) ?: throw IllegalStateException(
                                            "Inconsistent Domain G state: row business_settings tanpa histori G2 untuk business=${auth.businessId}"
                                        )

                                        if (currentSetting.settingValue == canonical.canonicalJson) {
                                            return@Callable BusinessSettingUpdateResult.NoOp(
                                                setting = currentSetting.toDomain(),
                                                latestVersion = latestVersion.toDomain(effectiveUntil = null),
                                                parsedSchedule = canonical.schedule
                                            )
                                        }

                                        val nowUtcMillis = utcTimeProvider()
                                        if (nowUtcMillis < 0L || nowUtcMillis <= latestVersion.effectiveFrom) {
                                            return@Callable BusinessSettingUpdateResult.ClockRegression(
                                                currentEffectiveFrom = latestVersion.effectiveFrom,
                                                attemptedEffectiveFrom = nowUtcMillis,
                                                message = "Timestamp perubahan ($nowUtcMillis) tidak lebih besar dari effective_from versi sebelumnya (${latestVersion.effectiveFrom}). Periksa jam sistem sebelum mencoba ulang."
                                            )
                                        }

                                        check(latestVersion.versionNumber < Long.MAX_VALUE) {
                                            "Nomor versi G2 mencapai batas maksimum Long."
                                        }
                                        val nextVersionNumber = latestVersion.versionNumber + 1L
                                        val normalizedReason = changeReason?.trim()?.takeIf { it.isNotEmpty() }

                                        val newVersionEntity = BusinessSettingVersionEntity(
                                            id = uuidGenerator(),
                                            businessId = auth.businessId,
                                            settingKey = settingKey,
                                            versionNumber = nextVersionNumber,
                                            settingValueSnapshot = canonical.canonicalJson,
                                            effectiveFrom = nowUtcMillis,
                                            changedByUserId = auth.actorId,
                                            changeReason = normalizedReason,
                                            createdAt = nowUtcMillis
                                        )
                                        insertVersionAction(newVersionEntity)

                                        val updatedCount = updateSettingAction(
                                            currentSetting,
                                            canonical.canonicalJson,
                                            BusinessSettingConstants.VALUE_TYPE_JSON,
                                            auth.actorId,
                                            nowUtcMillis
                                        )
                                        check(updatedCount == 1) {
                                            "Gagal memperbarui row G1 business_settings untuk business=${auth.businessId}, key=$settingKey"
                                        }

                                        val updatedSettingEntity = currentSetting.copy(
                                            settingValue = canonical.canonicalJson,
                                            valueType = BusinessSettingConstants.VALUE_TYPE_JSON,
                                            updatedByUserId = auth.actorId,
                                            updatedAt = nowUtcMillis
                                        )

                                        val auditBefore = AuditPayloadSerializer.serializeForAction(
                                            action = AuditAction.BUSINESS_SETTING_CHANGED,
                                            fields = mapOf(
                                                "setting_key" to settingKey,
                                                "value_type" to currentSetting.valueType,
                                                "version_number" to latestVersion.versionNumber,
                                                "previous_value" to currentSetting.settingValue
                                            )
                                        )
                                        val auditAfter = AuditPayloadSerializer.serializeForAction(
                                            action = AuditAction.BUSINESS_SETTING_CHANGED,
                                            fields = mapOf(
                                                "setting_key" to settingKey,
                                                "value_type" to BusinessSettingConstants.VALUE_TYPE_JSON,
                                                "version_id" to newVersionEntity.id,
                                                "version_number" to nextVersionNumber,
                                                "new_value" to canonical.canonicalJson,
                                                "effective_from" to nowUtcMillis
                                            )
                                        )
                                        insertAuditLogAction(
                                            AuditLogEntity(
                                                id = uuidGenerator(),
                                                businessId = auth.businessId,
                                                actorUserId = auth.actorId,
                                                actorType = AuditActorType.USER.name,
                                                action = AuditAction.BUSINESS_SETTING_CHANGED,
                                                entityType = AuditEntityType.BUSINESS_SETTING,
                                                entityId = currentSetting.id,
                                                beforeData = auditBefore,
                                                afterData = auditAfter,
                                                reason = normalizedReason,
                                                deviceId = auth.deviceId,
                                                correlationId = null,
                                                createdAt = nowUtcMillis
                                            )
                                        )

                                        BusinessSettingUpdateResult.Updated(
                                            setting = updatedSettingEntity.toDomain(),
                                            version = newVersionEntity.toDomain(effectiveUntil = null),
                                            parsedSchedule = canonical.schedule
                                        )
                                    }
                                )
                            }
                            when (execution) {
                                is LeaseExecutionResult.Executed -> execution.value
                                is LeaseExecutionResult.Invalidated -> execution.reason.toUpdateRejection()
                            }
                        } catch (e: CancellationException) {
                            throw e
                        } catch (e: Exception) {
                            BusinessSettingUpdateResult.DatabaseError(
                                message = "Gagal menyimpan perubahan pengaturan jam operasional usaha",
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

    private fun authorizeActiveOwnerSync(
        session: AuthenticatedOwnerSession,
        targetBusinessId: String
    ): OwnerAuthSyncResult {
        val sessionBusinessId = session.businessId.trim()
        val sessionActorId = session.ownerId.trim()
        if (sessionBusinessId.isEmpty() || sessionActorId.isEmpty()) {
            return OwnerAuthSyncResult.Denied(AuthFailureReason.INVALID_SESSION)
        }

        val business = businessDao.getBusinessByIdSync(sessionBusinessId)
            ?: return OwnerAuthSyncResult.Denied(AuthFailureReason.INVALID_SESSION)
        val businessStatus = runCatching {
            BusinessStatus.fromStorage(business.businessStatus)
        }.getOrNull()
        if (businessStatus != BusinessStatus.ACTIVE) {
            return OwnerAuthSyncResult.Denied(AuthFailureReason.INVALID_SESSION)
        }
        if (business.id != targetBusinessId) {
            return OwnerAuthSyncResult.Denied(AuthFailureReason.TENANT_MISMATCH)
        }

        val actor = userDao.getUserByIdSync(sessionActorId)
            ?: return OwnerAuthSyncResult.Denied(AuthFailureReason.ACTOR_NOT_ACTIVE_OWNER)
        if (actor.businessId != business.id) {
            return OwnerAuthSyncResult.Denied(AuthFailureReason.INVALID_SESSION)
        }
        val role = runCatching { UserRole.fromStorage(actor.role) }.getOrNull()
        val status = runCatching { UserStatus.fromStorage(actor.status) }.getOrNull()
        if (role != UserRole.OWNER || status != UserStatus.ACTIVE) {
            return OwnerAuthSyncResult.Denied(AuthFailureReason.ACTOR_NOT_ACTIVE_OWNER)
        }

        var boundDeviceId: String? = null
        val boundSessionId = session.userSessionId?.trim()
        if (boundSessionId != null) {
            if (boundSessionId.isEmpty()) {
                return OwnerAuthSyncResult.Denied(AuthFailureReason.INVALID_SESSION)
            }
            val dbSession = userSessionDao.getSessionByIdSync(boundSessionId)
                ?: return OwnerAuthSyncResult.Denied(AuthFailureReason.INVALID_SESSION)
            val dbSessionStatus = runCatching {
                UserSessionStatus.fromStorage(dbSession.status)
            }.getOrNull()
            if (dbSession.businessId != business.id ||
                dbSession.userId != actor.id ||
                dbSessionStatus != UserSessionStatus.ACTIVE
            ) {
                return OwnerAuthSyncResult.Denied(AuthFailureReason.INVALID_SESSION)
            }
            boundDeviceId = dbSession.deviceId
        }

        val candidateDeviceId = session.deviceId?.trim()?.takeIf { it.isNotEmpty() } ?: boundDeviceId
        val resolvedDeviceId = candidateDeviceId?.let { devId ->
            registeredDeviceDao.getDeviceByIdSync(devId)
                ?.takeIf { it.businessId == business.id }
                ?.id
        }

        return OwnerAuthSyncResult.Authorized(
            businessId = business.id,
            actorId = actor.id,
            deviceId = resolvedDeviceId
        )
    }

    private fun BusinessSettingEntity.toDomain(): BusinessSetting {
        return BusinessSetting(
            id = id,
            businessId = businessId,
            settingKey = settingKey,
            settingValue = settingValue,
            valueType = BusinessSettingValueType.fromStorage(valueType),
            updatedByUserId = updatedByUserId,
            updatedAt = updatedAt
        )
    }

    private fun BusinessSettingVersionEntity.toDomain(effectiveUntil: Long?): BusinessSettingVersion {
        return BusinessSettingVersion(
            id = id,
            businessId = businessId,
            settingKey = settingKey,
            versionNumber = versionNumber,
            settingValueSnapshot = settingValueSnapshot,
            effectiveFrom = effectiveFrom,
            effectiveUntil = effectiveUntil,
            changedByUserId = changedByUserId,
            changeReason = changeReason,
            createdAt = createdAt
        )
    }

    private fun BusinessSettingVersionWithEffectiveUntil.toDomain(): BusinessSettingVersion {
        return BusinessSettingVersion(
            id = id,
            businessId = businessId,
            settingKey = settingKey,
            versionNumber = versionNumber,
            settingValueSnapshot = settingValueSnapshot,
            effectiveFrom = effectiveFrom,
            effectiveUntil = effectiveUntil,
            changedByUserId = changedByUserId,
            changeReason = changeReason,
            createdAt = createdAt
        )
    }

    private fun SessionInvalidationReason.toUpdateRejection(): BusinessSettingUpdateResult {
        return when (this) {
            SessionInvalidationReason.CLEARED -> BusinessSettingUpdateResult.UnauthenticatedSession
            SessionInvalidationReason.REPLACED -> BusinessSettingUpdateResult.InvalidSession
        }
    }

    private enum class AuthFailureReason {
        INVALID_SESSION,
        ACTOR_NOT_ACTIVE_OWNER,
        TENANT_MISMATCH
    }

    private sealed interface OwnerAuthSyncResult {
        data class Authorized(
            val businessId: String,
            val actorId: String,
            val deviceId: String?
        ) : OwnerAuthSyncResult

        data class Denied(val reason: AuthFailureReason) : OwnerAuthSyncResult
    }
}
