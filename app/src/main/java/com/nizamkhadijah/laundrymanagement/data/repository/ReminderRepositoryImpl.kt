package com.nizamkhadijah.laundrymanagement.data.repository

import android.database.sqlite.SQLiteConstraintException
import com.nizamkhadijah.laundrymanagement.data.local.database.AppDatabase
import com.nizamkhadijah.laundrymanagement.data.local.database.DatabaseOperationCoordinator
import com.nizamkhadijah.laundrymanagement.data.local.entity.AuditLogEntity
import com.nizamkhadijah.laundrymanagement.data.local.entity.ReminderDeliveryAttemptEntity
import com.nizamkhadijah.laundrymanagement.data.local.entity.ReminderInstanceEntity
import com.nizamkhadijah.laundrymanagement.data.local.entity.ReminderRuleEntity
import com.nizamkhadijah.laundrymanagement.data.reminder.ReminderEvaluationEngine
import com.nizamkhadijah.laundrymanagement.domain.model.AuditAction
import com.nizamkhadijah.laundrymanagement.domain.model.AuditActorType
import com.nizamkhadijah.laundrymanagement.domain.model.AuditEntityType
import com.nizamkhadijah.laundrymanagement.domain.model.ReminderDeliveryAttempt
import com.nizamkhadijah.laundrymanagement.domain.model.ReminderDeliveryAttemptStatus
import com.nizamkhadijah.laundrymanagement.domain.model.ReminderDeliveryChannel
import com.nizamkhadijah.laundrymanagement.domain.model.ReminderEvaluationSummary
import com.nizamkhadijah.laundrymanagement.domain.model.ReminderInstance
import com.nizamkhadijah.laundrymanagement.domain.model.ReminderInstanceActionResult
import com.nizamkhadijah.laundrymanagement.domain.model.ReminderInstanceItem
import com.nizamkhadijah.laundrymanagement.domain.model.ReminderInstanceStatus
import com.nizamkhadijah.laundrymanagement.domain.model.ReminderQueryResult
import com.nizamkhadijah.laundrymanagement.domain.model.ReminderRule
import com.nizamkhadijah.laundrymanagement.domain.model.ReminderRuleCompatibility
import com.nizamkhadijah.laundrymanagement.domain.model.ReminderRuleMutationResult
import com.nizamkhadijah.laundrymanagement.domain.model.ReminderTargetEntityTypes
import com.nizamkhadijah.laundrymanagement.domain.model.ReminderTargetType
import com.nizamkhadijah.laundrymanagement.domain.model.ReminderTriggerType
import com.nizamkhadijah.laundrymanagement.domain.reminder.ReminderRepository
import com.nizamkhadijah.laundrymanagement.domain.security.AuditPayloadSerializer
import com.nizamkhadijah.laundrymanagement.domain.security.LeaseExecutionResult
import com.nizamkhadijah.laundrymanagement.domain.security.ProcessAuthSessionStore
import com.nizamkhadijah.laundrymanagement.domain.security.SessionInvalidationReason
import java.util.Locale
import java.util.UUID
import java.util.concurrent.Callable
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

class ReminderRepositoryImpl(
    private val database: AppDatabase,
    private val sessionStore: ProcessAuthSessionStore,
    private val databaseOperationCoordinator: DatabaseOperationCoordinator,
    private val evaluationEngine: ReminderEvaluationEngine,
    private val ioDispatcher: CoroutineDispatcher = Dispatchers.IO,
    private val utcTimeProvider: () -> Long = { System.currentTimeMillis() },
    private val uuidGenerator: () -> String = { UUID.randomUUID().toString() }
) : ReminderRepository {

    private val authHelper = M603RepositoryAuthHelper(database)
    private val ruleDao = database.reminderRuleDao()
    private val instanceDao = database.reminderInstanceDao()
    private val attemptDao = database.reminderDeliveryAttemptDao()
    private val orderDao = database.orderDao()
    private val paymentDao = database.paymentDao()
    private val receivableReadDao = database.receivableReadDao()
    private val followUpDao = database.customerFollowUpDao()
    private val customerDao = database.customerDao()
    private val auditLogDao = database.auditLogDao()
    private val writeMutex = Mutex()

    override suspend fun listRules(businessId: String): ReminderQueryResult<List<ReminderRule>> {
        val targetBusinessId = businessId.trim()
        if (targetBusinessId.isEmpty()) return ReminderQueryResult.TenantMismatch

        return executeAuthorizedQuery(targetBusinessId, requireOwner = false) { auth ->
            ReminderQueryResult.Success(ruleDao.listByBusinessSync(auth.businessId).map { it.toDomain() })
        }
    }

    override suspend fun createRule(
        businessId: String,
        ruleCode: String,
        ruleName: String,
        targetType: ReminderTargetType,
        triggerType: ReminderTriggerType,
        delayMinutes: Long,
        repeatIntervalMinutes: Long?,
        maximumRepeats: Int?,
        isEnabled: Boolean
    ): ReminderRuleMutationResult {
        val targetBusinessId = businessId.trim()
        val normalizedCode = ruleCode.trim().uppercase(Locale.ROOT).replace(Regex("[^A-Z0-9_]+"), "_")
        val trimmedName = ruleName.trim()
        validateRuleInput(targetBusinessId, normalizedCode, trimmedName, delayMinutes, repeatIntervalMinutes, maximumRepeats)
            ?.let { return ReminderRuleMutationResult.InvalidInput(it) }
        ReminderRuleCompatibility.validationError(targetType, triggerType)
            ?.let { return ReminderRuleMutationResult.InvalidInput(it) }

        return executeOwnerRuleMutation(targetBusinessId) { auth ->
            if (ruleDao.countByCodeSync(auth.businessId, normalizedCode) > 0) {
                return@executeOwnerRuleMutation ReminderRuleMutationResult.DuplicateRuleCode
            }
            val now = utcTimeProvider()
            val entity = ReminderRuleEntity(
                id = uuidGenerator(),
                businessId = auth.businessId,
                ruleCode = normalizedCode,
                ruleName = trimmedName,
                targetType = targetType.name,
                triggerType = triggerType.name,
                delayMinutes = delayMinutes,
                repeatIntervalMinutes = repeatIntervalMinutes,
                maximumRepeats = maximumRepeats,
                isEnabled = if (isEnabled) 1 else 0,
                createdAt = now,
                updatedAt = now
            )
            ruleDao.insertSync(entity)
            auditLogDao.insertSync(
                AuditLogEntity(
                    id = uuidGenerator(),
                    businessId = auth.businessId,
                    actorUserId = auth.actorId,
                    actorType = AuditActorType.USER.name,
                    action = AuditAction.REMINDER_RULE_CREATED,
                    entityType = AuditEntityType.REMINDER_RULE,
                    entityId = entity.id,
                    beforeData = null,
                    afterData = AuditPayloadSerializer.serializeForAction(
                        action = AuditAction.REMINDER_RULE_CREATED,
                        fields = mapOf(
                            "rule_code" to entity.ruleCode,
                            "target_type" to entity.targetType,
                            "trigger_type" to entity.triggerType,
                            "delay_minutes" to entity.delayMinutes,
                            "is_enabled" to (entity.isEnabled == 1)
                        )
                    ),
                    reason = null,
                    deviceId = auth.deviceId,
                    correlationId = null,
                    createdAt = now
                )
            )
            ReminderRuleMutationResult.Success(entity.toDomain())
        }
    }

    override suspend fun updateRule(
        businessId: String,
        ruleId: String,
        ruleName: String,
        triggerType: ReminderTriggerType,
        delayMinutes: Long,
        repeatIntervalMinutes: Long?,
        maximumRepeats: Int?,
        isEnabled: Boolean
    ): ReminderRuleMutationResult {
        val targetBusinessId = businessId.trim()
        val trimmedRuleId = ruleId.trim()
        val trimmedName = ruleName.trim()
        if (targetBusinessId.isEmpty() || trimmedRuleId.isEmpty()) {
            return ReminderRuleMutationResult.InvalidInput("ID usaha dan aturan wajib diisi.")
        }
        validateRuleInput(targetBusinessId, "VALID", trimmedName, delayMinutes, repeatIntervalMinutes, maximumRepeats)
            ?.let { return ReminderRuleMutationResult.InvalidInput(it) }

        return executeOwnerRuleMutation(targetBusinessId) { auth ->
            val existing = ruleDao.getByIdSync(auth.businessId, trimmedRuleId)
                ?: return@executeOwnerRuleMutation ReminderRuleMutationResult.NotFound
            val existingTargetType = runCatching { ReminderTargetType.fromStorage(existing.targetType) }.getOrNull()
                ?: return@executeOwnerRuleMutation ReminderRuleMutationResult.InvalidInput("Target aturan tidak dikenali.")
            ReminderRuleCompatibility.validationError(existingTargetType, triggerType)
                ?.let { return@executeOwnerRuleMutation ReminderRuleMutationResult.InvalidInput(it) }
            val now = maxOf(utcTimeProvider(), existing.createdAt)
            val updated = existing.copy(
                ruleName = trimmedName,
                triggerType = triggerType.name,
                delayMinutes = delayMinutes,
                repeatIntervalMinutes = repeatIntervalMinutes,
                maximumRepeats = maximumRepeats,
                isEnabled = if (isEnabled) 1 else 0,
                updatedAt = now
            )
            ruleDao.updateSync(updated)
            auditLogDao.insertSync(
                AuditLogEntity(
                    id = uuidGenerator(),
                    businessId = auth.businessId,
                    actorUserId = auth.actorId,
                    actorType = AuditActorType.USER.name,
                    action = AuditAction.REMINDER_RULE_UPDATED,
                    entityType = AuditEntityType.REMINDER_RULE,
                    entityId = updated.id,
                    beforeData = AuditPayloadSerializer.serializeForAction(
                        action = AuditAction.REMINDER_RULE_UPDATED,
                        fields = mapOf(
                            "rule_name" to existing.ruleName,
                            "trigger_type" to existing.triggerType,
                            "delay_minutes" to existing.delayMinutes,
                            "is_enabled" to (existing.isEnabled == 1)
                        )
                    ),
                    afterData = AuditPayloadSerializer.serializeForAction(
                        action = AuditAction.REMINDER_RULE_UPDATED,
                        fields = mapOf(
                            "rule_name" to updated.ruleName,
                            "trigger_type" to updated.triggerType,
                            "delay_minutes" to updated.delayMinutes,
                            "is_enabled" to (updated.isEnabled == 1)
                        )
                    ),
                    reason = null,
                    deviceId = auth.deviceId,
                    correlationId = null,
                    createdAt = now
                )
            )
            ReminderRuleMutationResult.Success(updated.toDomain())
        }
    }

    override suspend fun setRuleEnabled(
        businessId: String,
        ruleId: String,
        isEnabled: Boolean
    ): ReminderRuleMutationResult {
        val targetBusinessId = businessId.trim()
        val trimmedRuleId = ruleId.trim()
        if (targetBusinessId.isEmpty() || trimmedRuleId.isEmpty()) {
            return ReminderRuleMutationResult.InvalidInput("ID usaha dan aturan wajib diisi.")
        }
        return executeOwnerRuleMutation(targetBusinessId) { auth ->
            val existing = ruleDao.getByIdSync(auth.businessId, trimmedRuleId)
                ?: return@executeOwnerRuleMutation ReminderRuleMutationResult.NotFound
            val enabledInt = if (isEnabled) 1 else 0
            if (existing.isEnabled == enabledInt) {
                return@executeOwnerRuleMutation ReminderRuleMutationResult.Success(existing.toDomain())
            }
            val now = maxOf(utcTimeProvider(), existing.createdAt)
            val updated = existing.copy(isEnabled = enabledInt, updatedAt = now)
            ruleDao.updateSync(updated)
            auditLogDao.insertSync(
                AuditLogEntity(
                    id = uuidGenerator(),
                    businessId = auth.businessId,
                    actorUserId = auth.actorId,
                    actorType = AuditActorType.USER.name,
                    action = AuditAction.REMINDER_RULE_STATUS_CHANGED,
                    entityType = AuditEntityType.REMINDER_RULE,
                    entityId = updated.id,
                    beforeData = AuditPayloadSerializer.serializeForAction(
                        action = AuditAction.REMINDER_RULE_STATUS_CHANGED,
                        fields = mapOf("is_enabled" to (existing.isEnabled == 1))
                    ),
                    afterData = AuditPayloadSerializer.serializeForAction(
                        action = AuditAction.REMINDER_RULE_STATUS_CHANGED,
                        fields = mapOf("is_enabled" to isEnabled)
                    ),
                    reason = null,
                    deviceId = auth.deviceId,
                    correlationId = null,
                    createdAt = now
                )
            )
            ReminderRuleMutationResult.Success(updated.toDomain())
        }
    }

    override suspend fun listReminderItems(
        businessId: String,
        status: ReminderInstanceStatus?,
        targetType: ReminderTargetType?,
        limit: Int,
        offset: Int
    ): ReminderQueryResult<List<ReminderInstanceItem>> {
        val targetBusinessId = businessId.trim()
        if (targetBusinessId.isEmpty()) return ReminderQueryResult.TenantMismatch
        val safeLimit = limit.coerceIn(1, 100)
        val safeOffset = offset.coerceAtLeast(0)

        return executeAuthorizedQuery(targetBusinessId, requireOwner = false) { auth ->
            val rulesById = ruleDao.listByBusinessSync(auth.businessId).associateBy { it.id }
            val instances = instanceDao.listFilteredPagedSync(
                businessId = auth.businessId,
                status = status?.name,
                targetType = targetType?.name,
                limit = safeLimit,
                offset = safeOffset
            )
            val attemptsByInstance = if (instances.isEmpty()) {
                emptyMap()
            } else {
                attemptDao.listByInstancesSync(auth.businessId, instances.map { it.id })
                    .groupBy { it.reminderInstanceId }
            }
            val items = instances.mapNotNull { entity ->
                val ruleEntity = rulesById[entity.reminderRuleId] ?: return@mapNotNull null
                buildItemSync(
                    businessId = auth.businessId,
                    entity = entity,
                    rule = ruleEntity.toDomain(),
                    attempts = attemptsByInstance[entity.id].orEmpty().map { it.toDomain() }
                )
            }
            ReminderQueryResult.Success(items)
        }
    }

    override suspend fun dismissReminder(
        businessId: String,
        instanceId: String
    ): ReminderInstanceActionResult = transitionReminderStatus(
        businessId = businessId,
        instanceId = instanceId,
        targetStatus = ReminderInstanceStatus.DISMISSED
    )

    override suspend fun completeReminder(
        businessId: String,
        instanceId: String
    ): ReminderInstanceActionResult = transitionReminderStatus(
        businessId = businessId,
        instanceId = instanceId,
        targetStatus = ReminderInstanceStatus.COMPLETED
    )

    override suspend fun evaluateNow(
        businessId: String,
        dispatchLocalNotifications: Boolean
    ): ReminderQueryResult<ReminderEvaluationSummary> {
        val targetBusinessId = businessId.trim()
        if (targetBusinessId.isEmpty()) return ReminderQueryResult.TenantMismatch

        val authCheck = executeAuthorizedQuery(targetBusinessId, requireOwner = false) { auth ->
            ReminderQueryResult.Success(auth.businessId)
        }
        val verifiedBusinessId = when (authCheck) {
            is ReminderQueryResult.Success -> authCheck.data
            is ReminderQueryResult.UnauthenticatedSession -> return ReminderQueryResult.UnauthenticatedSession
            is ReminderQueryResult.InvalidSession -> return ReminderQueryResult.InvalidSession
            is ReminderQueryResult.ActorNotAuthorized -> return ReminderQueryResult.ActorNotAuthorized
            is ReminderQueryResult.TenantMismatch -> return ReminderQueryResult.TenantMismatch
            is ReminderQueryResult.DatabaseError -> return ReminderQueryResult.DatabaseError(authCheck.message, authCheck.cause)
        }

        return withContext(ioDispatcher) {
            coroutineContext.ensureActive()
            try {
                val summary = evaluationEngine.evaluateBusiness(
                    businessId = verifiedBusinessId,
                    dispatchLocalNotifications = dispatchLocalNotifications
                )
                ReminderQueryResult.Success(summary)
            } catch (e: CancellationException) {
                throw e
            } catch (e: com.nizamkhadijah.laundrymanagement.data.local.database.DatabaseMaintenanceInProgressException) {
                throw e
            } catch (e: Exception) {
                ReminderQueryResult.DatabaseError("Gagal mengevaluasi pengingat.", e)
            }
        }
    }

    private suspend fun transitionReminderStatus(
        businessId: String,
        instanceId: String,
        targetStatus: ReminderInstanceStatus
    ): ReminderInstanceActionResult {
        val targetBusinessId = businessId.trim()
        val trimmedId = instanceId.trim()
        if (targetBusinessId.isEmpty() || trimmedId.isEmpty()) {
            return ReminderInstanceActionResult.NotFound
        }
        val lease = sessionStore.acquireMutationLease()
            ?: return ReminderInstanceActionResult.UnauthenticatedSession
        return try {
            withContext(ioDispatcher) {
                coroutineContext.ensureActive()
                lease.invalidationReasonOrNull()?.let { reason ->
                    return@withContext when (reason) {
                        SessionInvalidationReason.CLEARED -> ReminderInstanceActionResult.UnauthenticatedSession
                        SessionInvalidationReason.REPLACED -> ReminderInstanceActionResult.InvalidSession
                    }
                }
                databaseOperationCoordinator.withDatabaseOperation {
                    writeMutex.withLock {
                        coroutineContext.ensureActive()
                        try {
                            val execution = sessionStore.executeWithVerifiedLease(lease) {
                                database.runInTransaction(
                                    Callable {
                                        val auth = when (
                                            val res = authHelper.authorizeActiveUserSync(lease.session, targetBusinessId, requireOwner = false)
                                        ) {
                                            is M603AuthSyncResult.Authorized -> res
                                            is M603AuthSyncResult.Denied -> return@Callable when (res.reason) {
                                                M603AuthFailureReason.InvalidSession -> ReminderInstanceActionResult.InvalidSession
                                                M603AuthFailureReason.ActorNotAuthorized -> ReminderInstanceActionResult.ActorNotAuthorized
                                                M603AuthFailureReason.TenantMismatch -> ReminderInstanceActionResult.TenantMismatch
                                            }
                                        }
                                        val current = instanceDao.getByIdSync(auth.businessId, trimmedId)
                                            ?: return@Callable ReminderInstanceActionResult.NotFound
                                        val currentStatus = ReminderInstanceStatus.fromStorage(current.status)
                                        if (currentStatus.isTerminal) {
                                            return@Callable ReminderInstanceActionResult.InvalidStateTransition
                                        }
                                        val updatedRows = instanceDao.updateStatusIfMatchesSync(
                                            businessId = auth.businessId,
                                            instanceId = current.id,
                                            expectedCurrentStatus = current.status,
                                            newStatus = targetStatus.name
                                        )
                                        if (updatedRows != 1) {
                                            return@Callable ReminderInstanceActionResult.InvalidStateTransition
                                        }
                                        val now = utcTimeProvider()
                                        auditLogDao.insertSync(
                                            AuditLogEntity(
                                                id = uuidGenerator(),
                                                businessId = auth.businessId,
                                                actorUserId = auth.actorId,
                                                actorType = AuditActorType.USER.name,
                                                action = AuditAction.REMINDER_INSTANCE_STATUS_CHANGED,
                                                entityType = AuditEntityType.REMINDER_INSTANCE,
                                                entityId = current.id,
                                                beforeData = AuditPayloadSerializer.serializeForAction(
                                                    action = AuditAction.REMINDER_INSTANCE_STATUS_CHANGED,
                                                    fields = mapOf("status" to current.status)
                                                ),
                                                afterData = AuditPayloadSerializer.serializeForAction(
                                                    action = AuditAction.REMINDER_INSTANCE_STATUS_CHANGED,
                                                    fields = mapOf("status" to targetStatus.name)
                                                ),
                                                reason = null,
                                                deviceId = auth.deviceId,
                                                correlationId = null,
                                                createdAt = now
                                            )
                                        )
                                        ReminderInstanceActionResult.Success(
                                            current.copy(status = targetStatus.name).toDomain()
                                        )
                                    }
                                )
                            }
                            when (execution) {
                                is LeaseExecutionResult.Executed -> execution.value
                                is LeaseExecutionResult.Invalidated -> when (execution.reason) {
                                    SessionInvalidationReason.CLEARED -> ReminderInstanceActionResult.UnauthenticatedSession
                                    SessionInvalidationReason.REPLACED -> ReminderInstanceActionResult.InvalidSession
                                }
                            }
                        } catch (e: CancellationException) {
                            throw e
                        } catch (e: Exception) {
                            ReminderInstanceActionResult.DatabaseError("Gagal memperbarui status pengingat.", e)
                        }
                    }
                }
            }
        } finally {
            lease.close()
        }
    }

    private suspend fun <T> executeAuthorizedQuery(
        targetBusinessId: String,
        requireOwner: Boolean,
        block: (M603AuthSyncResult.Authorized) -> ReminderQueryResult<T>
    ): ReminderQueryResult<T> {
        val lease = sessionStore.acquireMutationLease()
            ?: return ReminderQueryResult.UnauthenticatedSession
        return try {
            withContext(ioDispatcher) {
                coroutineContext.ensureActive()
                lease.invalidationReasonOrNull()?.let { reason ->
                    return@withContext when (reason) {
                        SessionInvalidationReason.CLEARED -> ReminderQueryResult.UnauthenticatedSession
                        SessionInvalidationReason.REPLACED -> ReminderQueryResult.InvalidSession
                    }
                }
                databaseOperationCoordinator.withDatabaseOperation {
                    try {
                        val execution = sessionStore.executeWithVerifiedLease(lease) {
                            database.runInTransaction(
                                Callable {
                                    val auth = when (
                                        val res = authHelper.authorizeActiveUserSync(lease.session, targetBusinessId, requireOwner)
                                    ) {
                                        is M603AuthSyncResult.Authorized -> res
                                        is M603AuthSyncResult.Denied -> return@Callable when (res.reason) {
                                            M603AuthFailureReason.InvalidSession -> ReminderQueryResult.InvalidSession
                                            M603AuthFailureReason.ActorNotAuthorized -> ReminderQueryResult.ActorNotAuthorized
                                            M603AuthFailureReason.TenantMismatch -> ReminderQueryResult.TenantMismatch
                                        }
                                    }
                                    block(auth)
                                }
                            )
                        }
                        when (execution) {
                            is LeaseExecutionResult.Executed -> execution.value
                            is LeaseExecutionResult.Invalidated -> when (execution.reason) {
                                SessionInvalidationReason.CLEARED -> ReminderQueryResult.UnauthenticatedSession
                                SessionInvalidationReason.REPLACED -> ReminderQueryResult.InvalidSession
                            }
                        }
                    } catch (e: CancellationException) {
                        throw e
                    } catch (e: Exception) {
                        ReminderQueryResult.DatabaseError("Gagal memuat data pengingat.", e)
                    }
                }
            }
        } finally {
            lease.close()
        }
    }

    private suspend fun executeOwnerRuleMutation(
        targetBusinessId: String,
        block: (M603AuthSyncResult.Authorized) -> ReminderRuleMutationResult
    ): ReminderRuleMutationResult {
        val lease = sessionStore.acquireMutationLease()
            ?: return ReminderRuleMutationResult.UnauthenticatedSession
        return try {
            withContext(ioDispatcher) {
                coroutineContext.ensureActive()
                lease.invalidationReasonOrNull()?.let { reason ->
                    return@withContext when (reason) {
                        SessionInvalidationReason.CLEARED -> ReminderRuleMutationResult.UnauthenticatedSession
                        SessionInvalidationReason.REPLACED -> ReminderRuleMutationResult.InvalidSession
                    }
                }
                databaseOperationCoordinator.withDatabaseOperation {
                    writeMutex.withLock {
                        coroutineContext.ensureActive()
                        try {
                            val execution = sessionStore.executeWithVerifiedLease(lease) {
                                database.runInTransaction(
                                    Callable {
                                        val auth = when (
                                            val res = authHelper.authorizeActiveUserSync(lease.session, targetBusinessId, requireOwner = true)
                                        ) {
                                            is M603AuthSyncResult.Authorized -> res
                                            is M603AuthSyncResult.Denied -> return@Callable when (res.reason) {
                                                M603AuthFailureReason.InvalidSession -> ReminderRuleMutationResult.InvalidSession
                                                M603AuthFailureReason.ActorNotAuthorized -> ReminderRuleMutationResult.ActorNotActiveOwner
                                                M603AuthFailureReason.TenantMismatch -> ReminderRuleMutationResult.TenantMismatch
                                            }
                                        }
                                        block(auth)
                                    }
                                )
                            }
                            when (execution) {
                                is LeaseExecutionResult.Executed -> execution.value
                                is LeaseExecutionResult.Invalidated -> when (execution.reason) {
                                    SessionInvalidationReason.CLEARED -> ReminderRuleMutationResult.UnauthenticatedSession
                                    SessionInvalidationReason.REPLACED -> ReminderRuleMutationResult.InvalidSession
                                }
                            }
                        } catch (e: CancellationException) {
                            throw e
                        } catch (_: SQLiteConstraintException) {
                            ReminderRuleMutationResult.DuplicateRuleCode
                        } catch (e: Exception) {
                            ReminderRuleMutationResult.DatabaseError("Gagal menyimpan aturan pengingat.", e)
                        }
                    }
                }
            }
        } finally {
            lease.close()
        }
    }

    private fun validateRuleInput(
        businessId: String,
        ruleCode: String,
        ruleName: String,
        delayMinutes: Long,
        repeatIntervalMinutes: Long?,
        maximumRepeats: Int?
    ): String? {
        if (businessId.isEmpty()) return "ID usaha wajib diisi."
        if (ruleCode.isEmpty()) return "Kode aturan wajib diisi."
        if (ruleName.isEmpty()) return "Nama aturan pengingat wajib diisi."
        if (delayMinutes < 0L) return "Jeda waktu pengingat tidak boleh negatif."
        if (repeatIntervalMinutes != null && repeatIntervalMinutes <= 0L) {
            return "Interval pengulangan harus lebih dari 0 menit."
        }
        if (maximumRepeats != null && maximumRepeats <= 0) {
            return "Batas pengulangan harus lebih dari 0."
        }
        if ((repeatIntervalMinutes == null) != (maximumRepeats == null)) {
            return "Interval pengulangan dan batas pengulangan harus diisi keduanya atau dikosongkan."
        }
        return null
    }

    private fun buildItemSync(
        businessId: String,
        entity: ReminderInstanceEntity,
        rule: ReminderRule,
        attempts: List<ReminderDeliveryAttempt>
    ): ReminderInstanceItem {
        val domain = entity.toDomain()
        return when (rule.targetType) {
            ReminderTargetType.ORDER -> {
                val order = entity.targetOrderId?.let { orderDao.getByIdInBusinessSync(businessId, it) }
                val customer = order?.let { customerDao.getByIdSync(businessId, it.customerId) }
                ReminderInstanceItem(
                    instance = domain,
                    rule = rule,
                    title = order?.let { "Pesanan ${it.orderNumber}" } ?: rule.ruleName,
                    subtitle = buildString {
                        append(rule.ruleName)
                        if (customer != null) append(" • ${customer.name}")
                    },
                    customerId = customer?.id,
                    customerName = customer?.name,
                    customerPhone = customer?.phone,
                    orderId = order?.id,
                    orderNumber = order?.orderNumber,
                    orderStatus = order?.orderStatus,
                    paymentId = null,
                    paymentNumber = null,
                    amountText = order?.let { ReminderEvaluationEngine.formatRupiah(it.grandTotal) },
                    dueAtUtc = order?.estimatedCompletionAt,
                    deliveryAttempts = attempts
                )
            }
            ReminderTargetType.PAYMENT -> {
                val payment = entity.targetPaymentId?.let { paymentDao.getByIdInBusinessSync(businessId, it) }
                val customer = payment?.payerCustomerId?.let { customerDao.getByIdSync(businessId, it) }
                ReminderInstanceItem(
                    instance = domain,
                    rule = rule,
                    title = payment?.let { "Pembayaran ${it.paymentNumber}" } ?: rule.ruleName,
                    subtitle = buildString {
                        append(rule.ruleName)
                        val payer = customer?.name ?: payment?.payerName
                        if (!payer.isNullOrBlank()) append(" • $payer")
                    },
                    customerId = customer?.id,
                    customerName = customer?.name ?: payment?.payerName,
                    customerPhone = customer?.phone,
                    orderId = null,
                    orderNumber = null,
                    orderStatus = null,
                    paymentId = payment?.id,
                    paymentNumber = payment?.paymentNumber,
                    amountText = payment?.let { ReminderEvaluationEngine.formatRupiah(it.netReceivedAmount) },
                    dueAtUtc = null,
                    deliveryAttempts = attempts
                )
            }
            ReminderTargetType.PICKUP -> {
                val order = entity.targetEntityId?.let { orderDao.getByIdInBusinessSync(businessId, it) }
                val customer = order?.let { customerDao.getByIdSync(businessId, it.customerId) }
                ReminderInstanceItem(
                    instance = domain,
                    rule = rule,
                    title = order?.let { "Siap Diambil: ${it.orderNumber}" } ?: rule.ruleName,
                    subtitle = customer?.name ?: rule.ruleName,
                    customerId = customer?.id,
                    customerName = customer?.name,
                    customerPhone = customer?.phone,
                    orderId = order?.id,
                    orderNumber = order?.orderNumber,
                    orderStatus = order?.orderStatus,
                    paymentId = null,
                    paymentNumber = null,
                    amountText = order?.let { ReminderEvaluationEngine.formatRupiah(it.grandTotal) },
                    dueAtUtc = order?.estimatedCompletionAt,
                    deliveryAttempts = attempts
                )
            }
            ReminderTargetType.DELIVERY -> {
                val followUp = entity.targetEntityId?.let { followUpDao.getByIdSync(businessId, it) }
                val customer = followUp?.let { customerDao.getByIdSync(businessId, it.customerId) }
                ReminderInstanceItem(
                    instance = domain,
                    rule = rule,
                    title = "Pengantaran • ${customer?.name ?: "Pelanggan"}",
                    subtitle = followUp?.description ?: rule.ruleName,
                    customerId = customer?.id,
                    customerName = customer?.name,
                    customerPhone = customer?.phone,
                    orderId = null,
                    orderNumber = null,
                    orderStatus = null,
                    paymentId = null,
                    paymentNumber = null,
                    amountText = null,
                    dueAtUtc = followUp?.dueAt,
                    deliveryAttempts = attempts
                )
            }
            ReminderTargetType.OTHER -> {
                if (entity.targetEntityType == ReminderTargetEntityTypes.RECEIVABLE) {
                    val rec = entity.targetEntityId?.let { receivableReadDao.getByIdSync(businessId, it) }
                    val customer = rec?.let { customerDao.getByIdSync(businessId, it.customerId) }
                    ReminderInstanceItem(
                        instance = domain,
                        rule = rule,
                        title = rec?.let { "Piutang ${it.receivableNumber}" } ?: rule.ruleName,
                        subtitle = customer?.name ?: rule.ruleName,
                        customerId = customer?.id,
                        customerName = customer?.name,
                        customerPhone = customer?.phone,
                        orderId = rec?.orderId,
                        orderNumber = null,
                        orderStatus = rec?.status,
                        paymentId = null,
                        paymentNumber = null,
                        amountText = rec?.let { ReminderEvaluationEngine.formatRupiah(it.outstandingAmount) },
                        dueAtUtc = rec?.dueDate,
                        deliveryAttempts = attempts
                    )
                } else {
                    val followUp = entity.targetEntityId?.let { followUpDao.getByIdSync(businessId, it) }
                    val customer = followUp?.let { customerDao.getByIdSync(businessId, it.customerId) }
                    ReminderInstanceItem(
                        instance = domain,
                        rule = rule,
                        title = "Tindak Lanjut • ${customer?.name ?: "Pelanggan"}",
                        subtitle = followUp?.description ?: rule.ruleName,
                        customerId = customer?.id,
                        customerName = customer?.name,
                        customerPhone = customer?.phone,
                        orderId = null,
                        orderNumber = null,
                        orderStatus = null,
                        paymentId = null,
                        paymentNumber = null,
                        amountText = null,
                        dueAtUtc = followUp?.dueAt,
                        deliveryAttempts = attempts
                    )
                }
            }
        }
    }

    private fun ReminderRuleEntity.toDomain() = ReminderRule(
        id = id,
        businessId = businessId,
        ruleCode = ruleCode,
        ruleName = ruleName,
        targetType = ReminderTargetType.fromStorage(targetType),
        triggerType = ReminderTriggerType.fromStorage(triggerType),
        delayMinutes = delayMinutes,
        repeatIntervalMinutes = repeatIntervalMinutes,
        maximumRepeats = maximumRepeats,
        isEnabled = isEnabled == 1,
        createdAt = createdAt,
        updatedAt = updatedAt
    )

    private fun ReminderInstanceEntity.toDomain() = ReminderInstance(
        id = id,
        businessId = businessId,
        reminderRuleId = reminderRuleId,
        targetOrderId = targetOrderId,
        targetPaymentId = targetPaymentId,
        targetEntityType = targetEntityType,
        targetEntityId = targetEntityId,
        scheduledAt = scheduledAt,
        status = ReminderInstanceStatus.fromStorage(status),
        repeatNumber = repeatNumber,
        createdAt = createdAt
    )

    private fun ReminderDeliveryAttemptEntity.toDomain() = ReminderDeliveryAttempt(
        id = id,
        businessId = businessId,
        reminderInstanceId = reminderInstanceId,
        deliveryChannel = ReminderDeliveryChannel.fromStorage(deliveryChannel),
        attemptStatus = ReminderDeliveryAttemptStatus.fromStorage(attemptStatus),
        attemptedAt = attemptedAt,
        errorCode = errorCode,
        errorMessage = errorMessage
    )
}
