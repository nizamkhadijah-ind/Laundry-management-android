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
import com.nizamkhadijah.laundrymanagement.domain.model.NotificationChannel
import com.nizamkhadijah.laundrymanagement.domain.model.NotificationDeliveryStatus
import com.nizamkhadijah.laundrymanagement.domain.model.NotificationPriority
import com.nizamkhadijah.laundrymanagement.domain.model.NotificationReferenceTypes
import com.nizamkhadijah.laundrymanagement.domain.model.NotificationType
import com.nizamkhadijah.laundrymanagement.domain.model.ReminderDeliveryAttemptStatus
import com.nizamkhadijah.laundrymanagement.domain.model.ReminderDeliveryChannel
import com.nizamkhadijah.laundrymanagement.domain.model.ReminderEvaluationSummary
import com.nizamkhadijah.laundrymanagement.domain.model.ReminderInstanceStatus
import com.nizamkhadijah.laundrymanagement.domain.model.ReminderTargetEntityTypes
import com.nizamkhadijah.laundrymanagement.domain.model.ReminderTargetType
import com.nizamkhadijah.laundrymanagement.domain.model.ReminderTriggerType
import com.nizamkhadijah.laundrymanagement.domain.reminder.LocalNotificationDispatcher
import java.text.NumberFormat
import java.util.Locale
import java.util.UUID
import java.util.concurrent.Callable

/**
 * Evaluates M6-03 G7 reminder rules against real tenant-scoped Room records (orders, payments,
 * receivables, and customer follow-ups).
 *
 * Phase A runs inside a coordinated Room transaction (creates/cancels G8 instances, marks due
 * instances SHOWN, writes G10 notifications, G11 IN_APP logs, and G9 attempts).
 * Phase B dispatches Android local notifications outside any SQLite lock and logs the honest
 * G11 ANDROID_LOCAL outcome in a short follow-up transaction.
 */
class ReminderEvaluationEngine(
    private val database: AppDatabase,
    private val databaseOperationCoordinator: DatabaseOperationCoordinator,
    private val localNotificationDispatcher: LocalNotificationDispatcher,
    private val utcTimeProvider: () -> Long = { System.currentTimeMillis() },
    private val uuidGenerator: () -> String = { UUID.randomUUID().toString() }
) {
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

    private data class PhaseAResult(
        val rulesEvaluated: Int,
        val createdCount: Int,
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
        val phaseA = databaseOperationCoordinator.withDatabaseOperation {
            database.runInTransaction(
                Callable {
                    runPhaseASync(businessId = businessId, nowUtcMillis = nowUtcMillis)
                }
            )
        }

        var localDelivered = 0
        var localFailed = 0
        if (dispatchLocalNotifications && phaseA.pendingOsNotifications.isNotEmpty()) {
            val outcomes = phaseA.pendingOsNotifications.map { pending ->
                val dispatchTs = maxOf(utcTimeProvider(), nowUtcMillis)
                val outcome = localNotificationDispatcher.dispatch(
                    notificationId = pending.notificationId,
                    title = pending.title,
                    message = pending.message,
                    priority = pending.priority,
                    nowUtcMillis = dispatchTs
                )
                if (outcome.status == NotificationDeliveryStatus.DELIVERED) {
                    localDelivered++
                } else {
                    localFailed++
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
        }

        return ReminderEvaluationSummary(
            rulesEvaluated = phaseA.rulesEvaluated,
            createdCount = phaseA.createdCount,
            shownCount = phaseA.shownCount,
            cancelledCount = phaseA.cancelledCount,
            notificationsCreated = phaseA.notificationsCreated,
            localNotificationsDelivered = localDelivered,
            localNotificationsFailed = localFailed
        )
    }

    private fun runPhaseASync(businessId: String, nowUtcMillis: Long): PhaseAResult {
        val allRules = ruleDao.listByBusinessSync(businessId)
        val rulesById = allRules.associateBy { it.id }

        var cancelledCount = 0
        var createdCount = 0
        var shownCount = 0
        var notificationsCreated = 0
        val pendingOs = mutableListOf<PendingOsNotification>()

        // 1. Auto-cancel active instances whose rule was disabled or whose source is terminal.
        val activeInstances = instanceDao.listActiveSync(businessId)
        for (instance in activeInstances) {
            val rule = rulesById[instance.reminderRuleId]
            val shouldCancel = rule == null ||
                rule.isEnabled == 0 ||
                isTargetTerminalOrIneligibleSync(businessId, rule, instance)
            if (shouldCancel) {
                cancelledCount += instanceDao.cancelIfActiveSync(businessId, instance.id)
            }
        }

        // 2. Load real DB candidates (bounded for 4 GB RAM devices).
        val enabledRules = allRules.filter { it.isEnabled == 1 }
        val activeOrders = orderDao.listActiveForRemindersSync(businessId, limit = SOURCE_LIMIT)
        val pendingPayments = paymentDao.listPaginatedHistoryByStatusSync(
            businessId = businessId,
            paymentStatus = "PENDING",
            limit = SOURCE_LIMIT,
            offset = 0
        )
        val openReceivables = receivableReadDao.listOpenByBusinessSync(businessId, limit = SOURCE_LIMIT)
        val pendingFollowUps = followUpDao.listPendingByBusinessSync(businessId, limit = SOURCE_LIMIT, offset = 0)

        for (rule in enabledRules) {
            val targetType = runCatching { ReminderTargetType.fromStorage(rule.targetType) }.getOrNull() ?: continue
            val triggerType = runCatching { ReminderTriggerType.fromStorage(rule.triggerType) }.getOrNull() ?: continue
            when (targetType) {
                ReminderTargetType.ORDER -> {
                    for (order in activeOrders) {
                        val scheduledAt = computeOrderScheduledAt(order, triggerType, rule.delayMinutes) ?: continue
                        val existing = instanceDao.listByRuleAndOrderSync(businessId, rule.id, order.id)
                        if (maybeInsertInstance(rule, order.id, null, null, null, scheduledAt, nowUtcMillis, existing)) {
                            createdCount++
                        }
                    }
                }
                ReminderTargetType.PAYMENT -> {
                    for (payment in pendingPayments) {
                        val scheduledAt = computePaymentScheduledAt(payment, triggerType, rule.delayMinutes) ?: continue
                        val existing = instanceDao.listByRuleAndPaymentSync(businessId, rule.id, payment.id)
                        if (maybeInsertInstance(rule, null, payment.id, null, null, scheduledAt, nowUtcMillis, existing)) {
                            createdCount++
                        }
                    }
                }
                ReminderTargetType.PICKUP -> {
                    for (order in activeOrders) {
                        if (order.orderStatus !in READY_ORDER_STATUSES) continue
                        val base = if (triggerType == ReminderTriggerType.BEFORE_DUE) {
                            order.estimatedCompletionAt ?: order.actualCompletedAt ?: order.updatedAt
                        } else {
                            order.actualCompletedAt ?: order.updatedAt
                        }
                        val scheduledAt = applyDelay(base, triggerType, rule.delayMinutes)
                        val existing = instanceDao.listByRuleAndEntitySync(
                            businessId,
                            rule.id,
                            ReminderTargetEntityTypes.ORDER_PICKUP,
                            order.id
                        )
                        if (maybeInsertInstance(
                                rule,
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
                ReminderTargetType.DELIVERY -> {
                    for (followUp in pendingFollowUps) {
                        if (!isDeliveryFollowUp(followUp)) continue
                        val scheduledAt = computeFollowUpScheduledAt(followUp, triggerType, rule.delayMinutes) ?: continue
                        val existing = instanceDao.listByRuleAndEntitySync(
                            businessId,
                            rule.id,
                            ReminderTargetEntityTypes.ORDER_DELIVERY,
                            followUp.id
                        )
                        if (maybeInsertInstance(
                                rule,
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
                ReminderTargetType.OTHER -> {
                    for (receivable in openReceivables) {
                        val scheduledAt = computeReceivableScheduledAt(receivable, triggerType, rule.delayMinutes) ?: continue
                        val existing = instanceDao.listByRuleAndEntitySync(
                            businessId,
                            rule.id,
                            ReminderTargetEntityTypes.RECEIVABLE,
                            receivable.id
                        )
                        if (maybeInsertInstance(
                                rule,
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
                    for (followUp in pendingFollowUps) {
                        if (isDeliveryFollowUp(followUp)) continue
                        val scheduledAt = computeFollowUpScheduledAt(followUp, triggerType, rule.delayMinutes) ?: continue
                        val existing = instanceDao.listByRuleAndEntitySync(
                            businessId,
                            rule.id,
                            ReminderTargetEntityTypes.CUSTOMER_FOLLOW_UP,
                            followUp.id
                        )
                        if (maybeInsertInstance(
                                rule,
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
        }

        // 3. Process due PENDING instances -> SHOWN + G10 notification + G11 IN_APP log + G9 attempt.
        val dueInstances = instanceDao.listDuePendingSync(businessId, nowUtcMillis, limit = DUE_BATCH_LIMIT)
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

        return PhaseAResult(
            rulesEvaluated = enabledRules.size,
            createdCount = createdCount,
            shownCount = shownCount,
            cancelledCount = cancelledCount,
            notificationsCreated = notificationsCreated,
            pendingOsNotifications = pendingOs
        )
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
                followUp.status != "PENDING"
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
                        followUp.status != "PENDING"
                    }
                    else -> false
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

    private fun computePaymentScheduledAt(
        payment: PaymentEntity,
        triggerType: ReminderTriggerType,
        delayMinutes: Long
    ): Long? {
        if (payment.paymentStatus != "PENDING") return null
        return applyDelay(payment.receivedAt, triggerType, delayMinutes)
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

    private fun computeFollowUpScheduledAt(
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

    private fun isDeliveryFollowUp(followUp: CustomerFollowUpEntity): Boolean {
        val desc = followUp.description.lowercase(Locale.ROOT)
        return desc.contains("antar") || desc.contains("kirim") || desc.contains("pengiriman") || desc.contains("delivery")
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
        private const val SOURCE_LIMIT = 200
        private const val DUE_BATCH_LIMIT = 50
        private val TERMINAL_ORDER_STATUSES = setOf("HANDED_OVER", "CANCELLED")
        private val IN_PROGRESS_ORDER_STATUSES = setOf("RECEIVED", "IN_PROGRESS")
        private val READY_ORDER_STATUSES = setOf("READY_FOR_HANDOVER", "PARTIALLY_HANDED_OVER")
        private val OPEN_RECEIVABLE_STATUSES = setOf("OPEN", "PARTIAL")

        internal fun formatRupiah(amount: Long): String {
            val nf = NumberFormat.getCurrencyInstance(Locale.forLanguageTag("id-ID"))
            nf.maximumFractionDigits = 0
            return nf.format(amount)
        }
    }
}
