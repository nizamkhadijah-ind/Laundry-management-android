package com.nizamkhadijah.laundrymanagement.data.reminder

import com.nizamkhadijah.laundrymanagement.data.local.database.AppDatabase
import com.nizamkhadijah.laundrymanagement.data.local.database.DatabaseOperationCoordinator
import com.nizamkhadijah.laundrymanagement.data.local.entity.CustomerFollowUpEntity
import com.nizamkhadijah.laundrymanagement.data.local.entity.NotificationDeliveryLogEntity
import com.nizamkhadijah.laundrymanagement.data.local.entity.NotificationEntity
import com.nizamkhadijah.laundrymanagement.data.local.entity.OrderEntity
import com.nizamkhadijah.laundrymanagement.data.local.entity.PaymentEntity
import com.nizamkhadijah.laundrymanagement.data.local.entity.ReceivableEntity
import com.nizamkhadijah.laundrymanagement.data.local.entity.ReminderDeliveryAttemptEntity
import com.nizamkhadijah.laundrymanagement.data.local.entity.ReminderInstanceEntity
import com.nizamkhadijah.laundrymanagement.data.local.entity.ReminderRuleEntity
import com.nizamkhadijah.laundrymanagement.domain.model.CustomerFollowUpType
import com.nizamkhadijah.laundrymanagement.domain.model.NotificationChannel
import com.nizamkhadijah.laundrymanagement.domain.model.NotificationDeliveryStatus
import com.nizamkhadijah.laundrymanagement.domain.model.NotificationPriority
import com.nizamkhadijah.laundrymanagement.domain.model.NotificationReferenceTypes
import com.nizamkhadijah.laundrymanagement.domain.model.NotificationType
import com.nizamkhadijah.laundrymanagement.domain.model.ReminderDeliveryAttemptStatus
import com.nizamkhadijah.laundrymanagement.domain.model.ReminderDeliveryChannel
import com.nizamkhadijah.laundrymanagement.domain.model.ReminderEvaluationSummary
import com.nizamkhadijah.laundrymanagement.domain.model.ReminderInstanceStatus
import com.nizamkhadijah.laundrymanagement.domain.model.ReminderRuleCompatibility
import com.nizamkhadijah.laundrymanagement.domain.model.ReminderTargetEntityTypes
import com.nizamkhadijah.laundrymanagement.domain.model.ReminderTargetType
import com.nizamkhadijah.laundrymanagement.domain.model.ReminderTriggerType
import com.nizamkhadijah.laundrymanagement.domain.reminder.LocalNotificationDispatcher
import java.text.NumberFormat
import java.util.Locale
import java.util.UUID
import java.util.concurrent.Callable
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive

/**
 * Evaluates M6-03 G7 reminder rules against real tenant-scoped Room records (orders, payments,
 * receivables, and customer follow-ups).
 *
 * Processing uses deterministic ID-cursor (keyset) pagination with bounded batches and short
 * per-batch coordinated transactions so:
 * - sources beyond the first batch are always evaluated without skipping or duplicating rows;
 * - memory stays bounded on 4 GB RAM devices;
 * - `DatabaseOperationCoordinator` can yield to M6-01/M6-02 maintenance gates between batches;
 * - OS notification dispatch runs strictly outside SQLite write locks.
 */
class ReminderEvaluationEngine(
    private val database: AppDatabase,
    private val databaseOperationCoordinator: DatabaseOperationCoordinator,
    private val localNotificationDispatcher: LocalNotificationDispatcher,
    private val utcTimeProvider: () -> Long = { System.currentTimeMillis() },
    private val uuidGenerator: () -> String = { UUID.randomUUID().toString() },
    private val sourceBatchSize: Int = SOURCE_LIMIT,
    private val dueBatchSize: Int = DUE_BATCH_LIMIT
) {
    init {
        require(sourceBatchSize > 0) { "sourceBatchSize harus > 0" }
        require(dueBatchSize > 0) { "dueBatchSize harus > 0" }
    }

    private val ruleDao = database.reminderRuleDao()
    private val instanceDao = database.reminderInstanceDao()
    private val attemptDao = database.reminderDeliveryAttemptDao()
    private val notificationDao = database.notificationDao()
    private val notificationLogDao = database.notificationDeliveryLogDao()
    private val orderDao = database.orderDao()
    private val paymentDao = database.paymentDao()
    private val receivableReadDao = database.receivableReadDao()
    private val followUpDao = database.customerFollowUpDao()
    private val customerDao = database.customerDao()

    private data class PendingOsNotification(
        val notificationId: String,
        val title: String,
        val message: String,
        val priority: NotificationPriority
    )

    private data class ParsedRule(
        val entity: ReminderRuleEntity,
        val targetType: ReminderTargetType,
        val triggerType: ReminderTriggerType
    )

    private data class PageCursor(
        val lastId: String,
        val hasMore: Boolean
    )

    private data class DueBatchOutcome(
        val cursor: PageCursor?,
        val shownCount: Int,
        val cancelledCount: Int,
        val notificationsCreated: Int,
        val pendingOsNotifications: List<PendingOsNotification>
    )

    suspend fun evaluateBusiness(
        businessId: String,
        dispatchLocalNotifications: Boolean = true,
        nowUtcMillis: Long = utcTimeProvider()
    ): ReminderEvaluationSummary {
        val allRules = databaseOperationCoordinator.withDatabaseOperation {
            database.runInTransaction(Callable { ruleDao.listByBusinessSync(businessId) })
        }
        val rulesById = allRules.associateBy { it.id }

        val supportedEnabledRules = allRules.mapNotNull { rule ->
            if (rule.isEnabled == 0) return@mapNotNull null
            val targetType = runCatching { ReminderTargetType.fromStorage(rule.targetType) }.getOrNull()
                ?: return@mapNotNull null
            val triggerType = runCatching { ReminderTriggerType.fromStorage(rule.triggerType) }.getOrNull()
                ?: return@mapNotNull null
            if (!ReminderRuleCompatibility.isSupported(targetType, triggerType)) return@mapNotNull null
            ParsedRule(rule, targetType, triggerType)
        }

        val orderRules = supportedEnabledRules.filter { it.targetType == ReminderTargetType.ORDER }
        val pickupRules = supportedEnabledRules.filter { it.targetType == ReminderTargetType.PICKUP }
        val paymentRules = supportedEnabledRules.filter { it.targetType == ReminderTargetType.PAYMENT }
        val deliveryRules = supportedEnabledRules.filter { it.targetType == ReminderTargetType.DELIVERY }
        val otherRules = supportedEnabledRules.filter { it.targetType == ReminderTargetType.OTHER }

        var cancelledCount = 0
        var createdCount = 0
        var shownCount = 0
        var notificationsCreated = 0
        var localDelivered = 0
        var localFailed = 0

        // 1. Auto-cancel active instances whose rule was disabled, is unsupported, or whose source is terminal/ineligible.
        processKeysetPages(
            batchSize = sourceBatchSize,
            fetchPageSync = { afterId, limit -> instanceDao.listActiveAfterIdSync(businessId, afterId, limit) },
            onBatchSync = { batch ->
                for (instance in batch) {
                    val rule = rulesById[instance.reminderRuleId]
                    val shouldCancel = rule == null ||
                        rule.isEnabled == 0 ||
                        isTargetTerminalOrIneligibleSync(businessId, rule, instance)
                    if (shouldCancel) {
                        cancelledCount += instanceDao.cancelIfActiveSync(businessId, instance.id)
                    }
                }
            }
        )

        // 2a. Evaluate active orders for ORDER and PICKUP rules in bounded keyset batches.
        if (orderRules.isNotEmpty() || pickupRules.isNotEmpty()) {
            processKeysetPages(
                batchSize = sourceBatchSize,
                fetchPageSync = { afterId, limit -> orderDao.listActiveForRemindersAfterIdSync(businessId, afterId, limit) },
                onBatchSync = { orders ->
                    for (rule in orderRules) {
                        for (order in orders) {
                            val scheduledAt = computeOrderScheduledAt(order, rule.triggerType, rule.entity.delayMinutes)
                                ?: continue
                            val existing = instanceDao.listByRuleAndOrderSync(businessId, rule.entity.id, order.id)
                            if (maybeInsertInstance(rule.entity, order.id, null, null, null, scheduledAt, nowUtcMillis, existing)) {
                                createdCount++
                            }
                        }
                    }
                    for (rule in pickupRules) {
                        for (order in orders) {
                            val scheduledAt = computePickupScheduledAt(order, rule.triggerType, rule.entity.delayMinutes)
                                ?: continue
                            val existing = instanceDao.listByRuleAndEntitySync(
                                businessId,
                                rule.entity.id,
                                ReminderTargetEntityTypes.ORDER_PICKUP,
                                order.id
                            )
                            if (maybeInsertInstance(
                                    rule.entity,
                                    null,
                                    null,
                                    ReminderTargetEntityTypes.ORDER_PICKUP,
                                    order.id,
                                    scheduledAt,
                                    nowUtcMillis,
                                    existing
                                )
                            ) {
                                createdCount++
                            }
                        }
                    }
                }
            )
        }

        // 2b. Evaluate pending payments for PAYMENT rules in bounded keyset batches.
        if (paymentRules.isNotEmpty()) {
            processKeysetPages(
                batchSize = sourceBatchSize,
                fetchPageSync = { afterId, limit -> paymentDao.listPendingAfterIdSync(businessId, afterId, limit) },
                onBatchSync = { payments ->
                    for (rule in paymentRules) {
                        for (payment in payments) {
                            val scheduledAt = computePaymentScheduledAt(payment, rule.triggerType, rule.entity.delayMinutes)
                                ?: continue
                            val existing = instanceDao.listByRuleAndPaymentSync(businessId, rule.entity.id, payment.id)
                            if (maybeInsertInstance(rule.entity, null, payment.id, null, null, scheduledAt, nowUtcMillis, existing)) {
                                createdCount++
                            }
                        }
                    }
                }
            )
        }

        // 2c. Evaluate open receivables for OTHER rules in bounded keyset batches.
        if (otherRules.isNotEmpty()) {
            processKeysetPages(
                batchSize = sourceBatchSize,
                fetchPageSync = { afterId, limit -> receivableReadDao.listOpenAfterIdSync(businessId, afterId, limit) },
                onBatchSync = { receivables ->
                    for (rule in otherRules) {
                        for (receivable in receivables) {
                            val scheduledAt = computeReceivableScheduledAt(receivable, rule.triggerType, rule.entity.delayMinutes)
                                ?: continue
                            val existing = instanceDao.listByRuleAndEntitySync(
                                businessId,
                                rule.entity.id,
                                ReminderTargetEntityTypes.RECEIVABLE,
                                receivable.id
                            )
                            if (maybeInsertInstance(
                                    rule.entity,
                                    null,
                                    null,
                                    ReminderTargetEntityTypes.RECEIVABLE,
                                    receivable.id,
                                    scheduledAt,
                                    nowUtcMillis,
                                    existing
                                )
                            ) {
                                createdCount++
                            }
                        }
                    }
                }
            )
        }

        // 2d. Evaluate pending customer follow-ups for DELIVERY and OTHER rules in bounded keyset batches.
        if (deliveryRules.isNotEmpty() || otherRules.isNotEmpty()) {
            processKeysetPages(
                batchSize = sourceBatchSize,
                fetchPageSync = { afterId, limit -> followUpDao.listPendingAfterIdSync(businessId, afterId, limit) },
                onBatchSync = { followUps ->
                    for (rule in deliveryRules) {
                        for (followUp in followUps) {
                            if (!isDeliveryFollowUp(followUp)) continue
                            val scheduledAt = computeDeliveryFollowUpScheduledAt(followUp, rule.triggerType, rule.entity.delayMinutes)
                                ?: continue
                            val existing = instanceDao.listByRuleAndEntitySync(
                                businessId,
                                rule.entity.id,
                                ReminderTargetEntityTypes.ORDER_DELIVERY,
                                followUp.id
                            )
                            if (maybeInsertInstance(
                                    rule.entity,
                                    null,
                                    null,
                                    ReminderTargetEntityTypes.ORDER_DELIVERY,
                                    followUp.id,
                                    scheduledAt,
                                    nowUtcMillis,
                                    existing
                                )
                            ) {
                                createdCount++
                            }
                        }
                    }
                    for (rule in otherRules) {
                        for (followUp in followUps) {
                            if (!isOtherFollowUp(followUp)) continue
                            val scheduledAt = computeOtherFollowUpScheduledAt(followUp, rule.triggerType, rule.entity.delayMinutes)
                                ?: continue
                            val existing = instanceDao.listByRuleAndEntitySync(
                                businessId,
                                rule.entity.id,
                                ReminderTargetEntityTypes.CUSTOMER_FOLLOW_UP,
                                followUp.id
                            )
                            if (maybeInsertInstance(
                                    rule.entity,
                                    null,
                                    null,
                                    ReminderTargetEntityTypes.CUSTOMER_FOLLOW_UP,
                                    followUp.id,
                                    scheduledAt,
                                    nowUtcMillis,
                                    existing
                                )
                            ) {
                                createdCount++
                            }
                        }
                    }
                }
            )
        }

        // 3. Process due PENDING instances in bounded keyset batches; dispatch OS notifications outside DB locks per batch.
        var dueAfterId = ""
        while (true) {
            currentCoroutineContext().ensureActive()
            val batchOutcome = databaseOperationCoordinator.withDatabaseOperation {
                database.runInTransaction(
                    Callable {
                        processDueBatchSync(
                            businessId = businessId,
                            rulesById = rulesById,
                            nowUtcMillis = nowUtcMillis,
                            afterId = dueAfterId,
                            batchSize = dueBatchSize
                        )
                    }
                )
            }
            shownCount += batchOutcome.shownCount
            cancelledCount += batchOutcome.cancelledCount
            notificationsCreated += batchOutcome.notificationsCreated

            if (dispatchLocalNotifications && batchOutcome.pendingOsNotifications.isNotEmpty()) {
                val (delivered, failed) = dispatchAndLogLocalNotifications(
                    businessId = businessId,
                    pendingOsNotifications = batchOutcome.pendingOsNotifications,
                    nowUtcMillis = nowUtcMillis
                )
                localDelivered += delivered
                localFailed += failed
            }

            val cursor = batchOutcome.cursor ?: break
            if (!cursor.hasMore) break
            dueAfterId = cursor.lastId
        }

        return ReminderEvaluationSummary(
            rulesEvaluated = supportedEnabledRules.size,
            createdCount = createdCount,
            shownCount = shownCount,
            cancelledCount = cancelledCount,
            notificationsCreated = notificationsCreated,
            localNotificationsDelivered = localDelivered,
            localNotificationsFailed = localFailed
        )
    }

    private suspend fun <T> processKeysetPages(
        batchSize: Int,
        fetchPageSync: (afterId: String, limit: Int) -> List<T>,
        onBatchSync: (List<T>) -> Unit
    ) where T : Any {
        var afterId = ""
        while (true) {
            currentCoroutineContext().ensureActive()
            val cursor = databaseOperationCoordinator.withDatabaseOperation {
                database.runInTransaction(
                    Callable {
                        val batch = fetchPageSync(afterId, batchSize)
                        if (batch.isEmpty()) return@Callable null
                        onBatchSync(batch)
                        PageCursor(
                            lastId = extractEntityId(batch.last()),
                            hasMore = batch.size >= batchSize
                        )
                    }
                )
            } ?: break
            if (!cursor.hasMore) break
            afterId = cursor.lastId
        }
    }

    private fun extractEntityId(entity: Any): String = when (entity) {
        is ReminderInstanceEntity -> entity.id
        is OrderEntity -> entity.id
        is PaymentEntity -> entity.id
        is ReceivableEntity -> entity.id
        is CustomerFollowUpEntity -> entity.id
        else -> error("Unsupported keyset entity type: ${entity::class.java.name}")
    }

    private fun processDueBatchSync(
        businessId: String,
        rulesById: Map<String, ReminderRuleEntity>,
        nowUtcMillis: Long,
        afterId: String,
        batchSize: Int
    ): DueBatchOutcome {
        val dueInstances = instanceDao.listDuePendingAfterIdSync(
            businessId = businessId,
            nowUtc = nowUtcMillis,
            afterId = afterId,
            limit = batchSize
        )
        if (dueInstances.isEmpty()) {
            return DueBatchOutcome(
                cursor = null,
                shownCount = 0,
                cancelledCount = 0,
                notificationsCreated = 0,
                pendingOsNotifications = emptyList()
            )
        }

        var shownCount = 0
        var cancelledCount = 0
        var notificationsCreated = 0
        val pendingOs = mutableListOf<PendingOsNotification>()

        for (instance in dueInstances) {
            val rule = rulesById[instance.reminderRuleId] ?: continue
            if (rule.isEnabled == 0 || isTargetTerminalOrIneligibleSync(businessId, rule, instance)) {
                cancelledCount += instanceDao.cancelIfActiveSync(businessId, instance.id)
                continue
            }
            val transitioned = instanceDao.updateStatusIfMatchesSync(
                businessId = businessId,
                instanceId = instance.id,
                expectedCurrentStatus = ReminderInstanceStatus.PENDING.name,
                newStatus = ReminderInstanceStatus.SHOWN.name
            )
            if (transitioned != 1) continue
            shownCount++

            attemptDao.insertSync(
                ReminderDeliveryAttemptEntity(
                    id = uuidGenerator(),
                    businessId = businessId,
                    reminderInstanceId = instance.id,
                    deliveryChannel = ReminderDeliveryChannel.IN_APP.name,
                    attemptStatus = ReminderDeliveryAttemptStatus.SUCCESS.name,
                    attemptedAt = nowUtcMillis,
                    errorCode = null,
                    errorMessage = null
                )
            )

            val alreadyHasNotif = notificationDao.countByReferenceSync(
                businessId = businessId,
                referenceType = NotificationReferenceTypes.REMINDER_INSTANCE,
                referenceId = instance.id
            ) > 0
            if (!alreadyHasNotif) {
                val (notifType, priority, title, message) = buildNotificationCopySync(businessId, rule, instance)
                val notifId = uuidGenerator()
                notificationDao.insertSync(
                    NotificationEntity(
                        id = notifId,
                        businessId = businessId,
                        userId = null, // Visible to active staff in the same business tenant.
                        notificationType = notifType.name,
                        title = title,
                        message = message,
                        referenceType = NotificationReferenceTypes.REMINDER_INSTANCE,
                        referenceId = instance.id,
                        priority = priority.name,
                        isRead = 0,
                        createdAt = nowUtcMillis,
                        readAt = null
                    )
                )
                notificationLogDao.insertSync(
                    NotificationDeliveryLogEntity(
                        id = uuidGenerator(),
                        businessId = businessId,
                        notificationId = notifId,
                        channel = NotificationChannel.IN_APP.name,
                        deliveryStatus = NotificationDeliveryStatus.DELIVERED.name,
                        attemptedAt = nowUtcMillis,
                        deliveredAt = nowUtcMillis,
                        errorCode = null
                    )
                )
                notificationsCreated++
                pendingOs += PendingOsNotification(
                    notificationId = notifId,
                    title = title,
                    message = message,
                    priority = priority
                )
            }
        }

        return DueBatchOutcome(
            cursor = PageCursor(
                lastId = dueInstances.last().id,
                hasMore = dueInstances.size >= batchSize
            ),
            shownCount = shownCount,
            cancelledCount = cancelledCount,
            notificationsCreated = notificationsCreated,
            pendingOsNotifications = pendingOs
        )
    }

    private suspend fun dispatchAndLogLocalNotifications(
        businessId: String,
        pendingOsNotifications: List<PendingOsNotification>,
        nowUtcMillis: Long
    ): Pair<Int, Int> {
        var delivered = 0
        var failed = 0
        val outcomes = pendingOsNotifications.map { pending ->
            val dispatchTs = maxOf(utcTimeProvider(), nowUtcMillis)
            val outcome = localNotificationDispatcher.dispatch(
                notificationId = pending.notificationId,
                title = pending.title,
                message = pending.message,
                priority = pending.priority,
                nowUtcMillis = dispatchTs
            )
            if (outcome.status == NotificationDeliveryStatus.DELIVERED) {
                delivered++
            } else {
                failed++
            }
            Triple(pending.notificationId, dispatchTs, outcome)
        }

        databaseOperationCoordinator.withDatabaseOperation {
            database.runInTransaction(
                Callable {
                    for ((notificationId, attemptedAt, outcome) in outcomes) {
                        notificationLogDao.insertSync(
                            NotificationDeliveryLogEntity(
                                id = uuidGenerator(),
                                businessId = businessId,
                                notificationId = notificationId,
                                channel = NotificationChannel.ANDROID_LOCAL.name,
                                deliveryStatus = outcome.status.name,
                                attemptedAt = attemptedAt,
                                deliveredAt = outcome.deliveredAtUtc,
                                errorCode = outcome.errorCode
                            )
                        )
                    }
                }
            )
        }
        return delivered to failed
    }

    private fun maybeInsertInstance(
        rule: ReminderRuleEntity,
        targetOrderId: String?,
        targetPaymentId: String?,
        targetEntityType: String?,
        targetEntityId: String?,
        initialScheduledAt: Long,
        nowUtcMillis: Long,
        existingDesc: List<ReminderInstanceEntity>
    ): Boolean {
        if (existingDesc.isEmpty()) {
            instanceDao.insertSync(
                ReminderInstanceEntity(
                    id = uuidGenerator(),
                    businessId = rule.businessId,
                    reminderRuleId = rule.id,
                    targetOrderId = targetOrderId,
                    targetPaymentId = targetPaymentId,
                    targetEntityType = targetEntityType,
                    targetEntityId = targetEntityId,
                    scheduledAt = maxOf(0L, initialScheduledAt),
                    status = ReminderInstanceStatus.PENDING.name,
                    repeatNumber = 0,
                    createdAt = nowUtcMillis
                )
            )
            return true
        }

        // Never recreate a reminder that was already completed or dismissed.
        if (existingDesc.any {
                it.status == ReminderInstanceStatus.COMPLETED.name ||
                    it.status == ReminderInstanceStatus.DISMISSED.name
            }
        ) {
            return false
        }

        // Do not duplicate while a PENDING instance already exists.
        if (existingDesc.any { it.status == ReminderInstanceStatus.PENDING.name }) {
            return false
        }

        val latest = existingDesc.first()
        if (latest.status != ReminderInstanceStatus.SHOWN.name) {
            return false
        }

        val repeatIntervalMinutes = rule.repeatIntervalMinutes ?: return false
        val maxRepeats = rule.maximumRepeats ?: return false
        if (repeatIntervalMinutes <= 0L || maxRepeats <= 0) return false

        val nextRepeat = latest.repeatNumber + 1
        if (nextRepeat > maxRepeats) return false

        val intervalMillis = repeatIntervalMinutes * 60_000L
        val nextScheduledAt = maxOf(latest.scheduledAt, latest.createdAt) + intervalMillis
        if (nowUtcMillis < nextScheduledAt) return false

        instanceDao.insertSync(
            ReminderInstanceEntity(
                id = uuidGenerator(),
                businessId = rule.businessId,
                reminderRuleId = rule.id,
                targetOrderId = targetOrderId,
                targetPaymentId = targetPaymentId,
                targetEntityType = targetEntityType,
                targetEntityId = targetEntityId,
                scheduledAt = nextScheduledAt,
                status = ReminderInstanceStatus.PENDING.name,
                repeatNumber = nextRepeat,
                createdAt = nowUtcMillis
            )
        )
        return true
    }

    private fun isTargetTerminalOrIneligibleSync(
        businessId: String,
        rule: ReminderRuleEntity,
        instance: ReminderInstanceEntity
    ): Boolean {
        val targetType = runCatching { ReminderTargetType.fromStorage(rule.targetType) }.getOrNull() ?: return true
        val triggerType = runCatching { ReminderTriggerType.fromStorage(rule.triggerType) }.getOrNull() ?: return true
        if (!ReminderRuleCompatibility.isSupported(targetType, triggerType)) return true

        return when (targetType) {
            ReminderTargetType.ORDER -> {
                val orderId = instance.targetOrderId ?: return true
                val order = orderDao.getByIdInBusinessSync(businessId, orderId) ?: return true
                if (order.orderStatus in TERMINAL_ORDER_STATUSES) return true
                if (triggerType == ReminderTriggerType.STATUS_BASED && order.orderStatus !in READY_ORDER_STATUSES) {
                    return true
                }
                false
            }
            ReminderTargetType.PAYMENT -> {
                val paymentId = instance.targetPaymentId ?: return true
                val payment = paymentDao.getByIdInBusinessSync(businessId, paymentId) ?: return true
                payment.paymentStatus != "PENDING"
            }
            ReminderTargetType.PICKUP -> {
                val orderId = instance.targetEntityId ?: return true
                val order = orderDao.getByIdInBusinessSync(businessId, orderId) ?: return true
                order.orderStatus !in READY_ORDER_STATUSES
            }
            ReminderTargetType.DELIVERY -> {
                val followUpId = instance.targetEntityId ?: return true
                val followUp = followUpDao.getByIdSync(businessId, followUpId) ?: return true
                followUp.status != "PENDING" || !isDeliveryFollowUp(followUp)
            }
            ReminderTargetType.OTHER -> {
                val entityType = instance.targetEntityType ?: return true
                val entityId = instance.targetEntityId ?: return true
                when (entityType) {
                    ReminderTargetEntityTypes.RECEIVABLE -> {
                        val rec = receivableReadDao.getByIdSync(businessId, entityId) ?: return true
                        rec.status !in OPEN_RECEIVABLE_STATUSES || rec.outstandingAmount <= 0L
                    }
                    ReminderTargetEntityTypes.CUSTOMER_FOLLOW_UP -> {
                        val followUp = followUpDao.getByIdSync(businessId, entityId) ?: return true
                        followUp.status != "PENDING" || !isOtherFollowUp(followUp)
                    }
                    else -> true
                }
            }
        }
    }

    private fun computeOrderScheduledAt(
        order: OrderEntity,
        triggerType: ReminderTriggerType,
        delayMinutes: Long
    ): Long? {
        return when (triggerType) {
            ReminderTriggerType.BEFORE_DUE -> {
                if (order.orderStatus !in IN_PROGRESS_ORDER_STATUSES) return null
                val due = order.estimatedCompletionAt ?: return null
                applyDelay(due, triggerType, delayMinutes)
            }
            ReminderTriggerType.AFTER_DUE -> {
                if (order.orderStatus !in IN_PROGRESS_ORDER_STATUSES) return null
                val due = order.estimatedCompletionAt ?: return null
                applyDelay(due, triggerType, delayMinutes)
            }
            ReminderTriggerType.STATUS_BASED -> {
                if (order.orderStatus !in READY_ORDER_STATUSES) return null
                val base = order.actualCompletedAt ?: order.updatedAt
                applyDelay(base, triggerType, delayMinutes)
            }
            ReminderTriggerType.SCHEDULED -> {
                val base = order.estimatedCompletionAt ?: order.createdAt
                applyDelay(base, triggerType, delayMinutes)
            }
        }
    }

    private fun computePickupScheduledAt(
        order: OrderEntity,
        triggerType: ReminderTriggerType,
        delayMinutes: Long
    ): Long? {
        if (triggerType != ReminderTriggerType.STATUS_BASED) return null
        if (order.orderStatus !in READY_ORDER_STATUSES) return null
        val base = order.actualCompletedAt ?: order.updatedAt
        return applyDelay(base, triggerType, delayMinutes)
    }

    private fun computePaymentScheduledAt(
        payment: PaymentEntity,
        triggerType: ReminderTriggerType,
        delayMinutes: Long
    ): Long? {
        if (payment.paymentStatus != "PENDING") return null
        // Payments do not have a due_date column; only elapsed-from-receivedAt triggers apply.
        return when (triggerType) {
            ReminderTriggerType.STATUS_BASED,
            ReminderTriggerType.AFTER_DUE -> applyDelay(payment.receivedAt, triggerType, delayMinutes)
            ReminderTriggerType.BEFORE_DUE,
            ReminderTriggerType.SCHEDULED -> null
        }
    }

    private fun computeReceivableScheduledAt(
        receivable: ReceivableEntity,
        triggerType: ReminderTriggerType,
        delayMinutes: Long
    ): Long? {
        if (receivable.status !in OPEN_RECEIVABLE_STATUSES || receivable.outstandingAmount <= 0L) return null
        val base = when (triggerType) {
            ReminderTriggerType.BEFORE_DUE, ReminderTriggerType.AFTER_DUE -> receivable.dueDate ?: return null
            ReminderTriggerType.STATUS_BASED, ReminderTriggerType.SCHEDULED -> receivable.dueDate ?: receivable.createdAt
        }
        return applyDelay(base, triggerType, delayMinutes)
    }

    private fun computeDeliveryFollowUpScheduledAt(
        followUp: CustomerFollowUpEntity,
        triggerType: ReminderTriggerType,
        delayMinutes: Long
    ): Long? {
        if (followUp.status != "PENDING") return null
        val dueAt = followUp.dueAt ?: return null
        return when (triggerType) {
            ReminderTriggerType.BEFORE_DUE,
            ReminderTriggerType.AFTER_DUE,
            ReminderTriggerType.SCHEDULED -> applyDelay(dueAt, triggerType, delayMinutes)
            ReminderTriggerType.STATUS_BASED -> null
        }
    }

    private fun computeOtherFollowUpScheduledAt(
        followUp: CustomerFollowUpEntity,
        triggerType: ReminderTriggerType,
        delayMinutes: Long
    ): Long? {
        if (followUp.status != "PENDING") return null
        val base = when (triggerType) {
            ReminderTriggerType.BEFORE_DUE,
            ReminderTriggerType.AFTER_DUE,
            ReminderTriggerType.SCHEDULED -> followUp.dueAt ?: return null
            ReminderTriggerType.STATUS_BASED -> followUp.dueAt ?: followUp.createdAt
        }
        return applyDelay(base, triggerType, delayMinutes)
    }

    private fun applyDelay(baseMillis: Long, triggerType: ReminderTriggerType, delayMinutes: Long): Long {
        val deltaMillis = delayMinutes.coerceAtLeast(0L) * 60_000L
        return if (triggerType == ReminderTriggerType.BEFORE_DUE) {
            (baseMillis - deltaMillis).coerceAtLeast(0L)
        } else {
            baseMillis + deltaMillis
        }
    }

    private data class NotificationCopy(
        val type: NotificationType,
        val priority: NotificationPriority,
        val title: String,
        val message: String
    )

    private fun buildNotificationCopySync(
        businessId: String,
        rule: ReminderRuleEntity,
        instance: ReminderInstanceEntity
    ): NotificationCopy {
        val repeatSuffix = if (instance.repeatNumber > 0) " (Pengingat ke-${instance.repeatNumber + 1})" else ""
        return when (ReminderTargetType.fromStorage(rule.targetType)) {
            ReminderTargetType.ORDER -> {
                val order = instance.targetOrderId?.let { orderDao.getByIdInBusinessSync(businessId, it) }
                val customer = order?.let { customerDao.getByIdSync(businessId, it.customerId) }
                val orderNum = order?.orderNumber ?: "Pesanan"
                val custName = customer?.name ?: "Pelanggan"
                NotificationCopy(
                    type = NotificationType.ORDER,
                    priority = if (rule.triggerType == ReminderTriggerType.AFTER_DUE.name) {
                        NotificationPriority.HIGH
                    } else {
                        NotificationPriority.NORMAL
                    },
                    title = "${rule.ruleName}$repeatSuffix",
                    message = "Pesanan $orderNum atas nama $custName memerlukan tindak lanjut."
                )
            }
            ReminderTargetType.PAYMENT -> {
                val payment = instance.targetPaymentId?.let { paymentDao.getByIdInBusinessSync(businessId, it) }
                val num = payment?.paymentNumber ?: "Pembayaran"
                val amount = payment?.let { formatRupiah(it.netReceivedAmount) }.orEmpty()
                NotificationCopy(
                    type = NotificationType.PAYMENT,
                    priority = NotificationPriority.HIGH,
                    title = "${rule.ruleName}$repeatSuffix",
                    message = "Pembayaran $num ($amount) masih menunggu konfirmasi."
                )
            }
            ReminderTargetType.PICKUP -> {
                val order = instance.targetEntityId?.let { orderDao.getByIdInBusinessSync(businessId, it) }
                val customer = order?.let { customerDao.getByIdSync(businessId, it.customerId) }
                NotificationCopy(
                    type = NotificationType.REMINDER,
                    priority = NotificationPriority.NORMAL,
                    title = "${rule.ruleName}$repeatSuffix",
                    message = "Pesanan ${order?.orderNumber ?: "-"} milik ${customer?.name ?: "Pelanggan"} siap diambil."
                )
            }
            ReminderTargetType.DELIVERY -> {
                val followUp = instance.targetEntityId?.let { followUpDao.getByIdSync(businessId, it) }
                val customer = followUp?.let { customerDao.getByIdSync(businessId, it.customerId) }
                NotificationCopy(
                    type = NotificationType.REMINDER,
                    priority = NotificationPriority.NORMAL,
                    title = "${rule.ruleName}$repeatSuffix",
                    message = "Jadwal pengantaran untuk ${customer?.name ?: "Pelanggan"}: ${followUp?.description ?: "-"}."
                )
            }
            ReminderTargetType.OTHER -> {
                when (instance.targetEntityType) {
                    ReminderTargetEntityTypes.RECEIVABLE -> {
                        val rec = instance.targetEntityId?.let { receivableReadDao.getByIdSync(businessId, it) }
                        val customer = rec?.let { customerDao.getByIdSync(businessId, it.customerId) }
                        NotificationCopy(
                            type = NotificationType.PAYMENT,
                            priority = NotificationPriority.HIGH,
                            title = "${rule.ruleName}$repeatSuffix",
                            message = "Piutang ${rec?.receivableNumber ?: "-"} (${customer?.name ?: "Pelanggan"}) tersisa ${rec?.let { formatRupiah(it.outstandingAmount) } ?: "-"}."
                        )
                    }
                    else -> {
                        val followUp = instance.targetEntityId?.let { followUpDao.getByIdSync(businessId, it) }
                        val customer = followUp?.let { customerDao.getByIdSync(businessId, it.customerId) }
                        NotificationCopy(
                            type = NotificationType.REMINDER,
                            priority = NotificationPriority.NORMAL,
                            title = "${rule.ruleName}$repeatSuffix",
                            message = "Tindak lanjut untuk ${customer?.name ?: "Pelanggan"}: ${followUp?.description ?: "-"}."
                        )
                    }
                }
            }
        }
    }

    companion object {
        internal const val SOURCE_LIMIT = 200
        internal const val DUE_BATCH_LIMIT = 50
        internal const val DELIVERY_FOLLOW_UP_TYPE = "DELIVERY"
        private val TERMINAL_ORDER_STATUSES = setOf("HANDED_OVER", "CANCELLED")
        private val IN_PROGRESS_ORDER_STATUSES = setOf("RECEIVED", "IN_PROGRESS")
        private val READY_ORDER_STATUSES = setOf("READY_FOR_HANDOVER", "PARTIALLY_HANDED_OVER")
        private val OPEN_RECEIVABLE_STATUSES = setOf("OPEN", "PARTIAL")

        /**
         * Classifies delivery follow-ups strictly via the structured `follow_up_type` column.
         * Free-text `description` is NEVER inspected for classification.
         *
         * Note: Room schema v16 trigger `trg_b_customer_follow_ups_insert_guard` currently restricts
         * `follow_up_type` to ('SERVICE','COMPLAINT','PAYMENT','OTHER'); therefore no canonical
         * `SERVICE`/`COMPLAINT`/`PAYMENT`/`OTHER` row is ever misclassified as DELIVERY.
         */
        internal fun isDeliveryFollowUp(followUp: CustomerFollowUpEntity): Boolean =
            followUp.followUpType == DELIVERY_FOLLOW_UP_TYPE

        /**
         * Matches only canonical non-delivery `CustomerFollowUpType` values (`SERVICE`,
         * `COMPLAINT`, `PAYMENT`, `OTHER`). Returns false for `DELIVERY` and for unknown/legacy
         * values so they are never misclassified.
         */
        internal fun isOtherFollowUp(followUp: CustomerFollowUpEntity): Boolean =
            CustomerFollowUpType.fromStorageOrNull(followUp.followUpType) != null

        internal fun formatRupiah(amount: Long): String {
            val nf = NumberFormat.getCurrencyInstance(Locale.forLanguageTag("id-ID"))
            nf.maximumFractionDigits = 0
            return nf.format(amount)
        }
    }
}
