package com.nizamkhadijah.laundrymanagement.data.repository

import android.database.sqlite.SQLiteConstraintException
import com.nizamkhadijah.laundrymanagement.data.local.database.AppDatabase
import com.nizamkhadijah.laundrymanagement.data.local.database.DatabaseOperationCoordinator
import com.nizamkhadijah.laundrymanagement.data.local.entity.AuditLogEntity
import com.nizamkhadijah.laundrymanagement.data.local.entity.CommunicationLogEntity
import com.nizamkhadijah.laundrymanagement.data.local.entity.ReminderDeliveryAttemptEntity
import com.nizamkhadijah.laundrymanagement.data.reminder.ReminderEvaluationEngine
import com.nizamkhadijah.laundrymanagement.domain.model.AuditAction
import com.nizamkhadijah.laundrymanagement.domain.model.AuditActorType
import com.nizamkhadijah.laundrymanagement.domain.model.AuditEntityType
import com.nizamkhadijah.laundrymanagement.domain.model.CommunicationChannel
import com.nizamkhadijah.laundrymanagement.domain.model.CommunicationLog
import com.nizamkhadijah.laundrymanagement.domain.model.CommunicationLogItem
import com.nizamkhadijah.laundrymanagement.domain.model.CommunicationLogStatus
import com.nizamkhadijah.laundrymanagement.domain.model.CommunicationMutationResult
import com.nizamkhadijah.laundrymanagement.domain.model.CommunicationQueryResult
import com.nizamkhadijah.laundrymanagement.domain.model.MessageCategory
import com.nizamkhadijah.laundrymanagement.domain.model.MessageTemplateVariables
import com.nizamkhadijah.laundrymanagement.domain.model.ReminderDeliveryAttemptStatus
import com.nizamkhadijah.laundrymanagement.domain.model.ReminderDeliveryChannel
import com.nizamkhadijah.laundrymanagement.domain.reminder.CommunicationRepository
import com.nizamkhadijah.laundrymanagement.domain.security.AuditPayloadSerializer
import com.nizamkhadijah.laundrymanagement.domain.security.LeaseExecutionResult
import com.nizamkhadijah.laundrymanagement.domain.security.ProcessAuthSessionStore
import com.nizamkhadijah.laundrymanagement.domain.security.SessionInvalidationReason
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.TimeZone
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
 * Manages M6-03 G13 `communication_logs` with strict manual WhatsApp confirmation semantics:
 * PREPARED -> OPENED (intent launched) -> CONFIRMED_SENT (ONLY via explicit staff confirmation),
 * or CANCELLED from PREPARED/OPENED.
 *
 * PROMOTIONAL messages fail closed until B5 `customer_consents` exists.
 */
class CommunicationRepositoryImpl(
    private val database: AppDatabase,
    private val sessionStore: ProcessAuthSessionStore,
    private val databaseOperationCoordinator: DatabaseOperationCoordinator,
    private val ioDispatcher: CoroutineDispatcher = Dispatchers.IO,
    private val utcTimeProvider: () -> Long = { System.currentTimeMillis() },
    private val uuidGenerator: () -> String = { UUID.randomUUID().toString() }
) : CommunicationRepository {

    private val authHelper = M603RepositoryAuthHelper(database)
    private val commLogDao = database.communicationLogDao()
    private val templateDao = database.messageTemplateDao()
    private val customerDao = database.customerDao()
    private val orderDao = database.orderDao()
    private val paymentDao = database.paymentDao()
    private val businessDao = database.businessDao()
    private val userDao = database.userDao()
    private val reminderInstanceDao = database.reminderInstanceDao()
    private val attemptDao = database.reminderDeliveryAttemptDao()
    private val auditLogDao = database.auditLogDao()
    private val writeMutex = Mutex()

    override suspend fun prepareCommunication(
        businessId: String,
        customerId: String?,
        messageTemplateId: String?,
        category: MessageCategory,
        renderedMessage: String,
        channel: CommunicationChannel
    ): CommunicationMutationResult {
        val targetBusinessId = businessId.trim()
        val trimmedMessage = renderedMessage.trim()
        if (targetBusinessId.isEmpty()) {
            return CommunicationMutationResult.TenantMismatch
        }
        if (category == MessageCategory.PROMOTIONAL) {
            // B5 customer_consents is deferred; fail closed per spec and SQLite trigger trg_g13_promotional_consent.
            return CommunicationMutationResult.MarketingConsentRequired(
                "Pesan promosi tidak dapat disiapkan karena pencatatan persetujuan pemasaran (consent) belum tersedia."
            )
        }
        if (trimmedMessage.isEmpty()) {
            return CommunicationMutationResult.InvalidInput("Isi pesan tidak boleh kosong.")
        }
        if (trimmedMessage.length > 4000) {
            return CommunicationMutationResult.InvalidInput("Isi pesan melebihi batas 4000 karakter.")
        }
        val unresolved = MessageTemplateVariables.extractPlaceholders(trimmedMessage)
        if (unresolved.isNotEmpty()) {
            return CommunicationMutationResult.InvalidInput(
                "Masih ada variabel template yang belum terisi: ${unresolved.joinToString(", ") { "{$it}" }}"
            )
        }

        return executeMutation(targetBusinessId) { auth ->
            val resolvedCustomerId = customerId?.trim()?.takeIf { it.isNotEmpty() }
            if (resolvedCustomerId != null) {
                customerDao.getByIdSync(auth.businessId, resolvedCustomerId)
                    ?: return@executeMutation CommunicationMutationResult.InvalidInput("Pelanggan tidak ditemukan pada usaha ini.")
            }
            val resolvedTemplateId = messageTemplateId?.trim()?.takeIf { it.isNotEmpty() }
            if (resolvedTemplateId != null) {
                val template = templateDao.getByIdSync(auth.businessId, resolvedTemplateId)
                    ?: return@executeMutation CommunicationMutationResult.InvalidInput("Template pesan tidak ditemukan.")
                if (template.messageCategory == MessageCategory.PROMOTIONAL.name) {
                    return@executeMutation CommunicationMutationResult.MarketingConsentRequired(
                        "Template kategori PROMOTIONAL memerlukan persetujuan pemasaran aktif."
                    )
                }
            }

            val now = utcTimeProvider()
            val entity = CommunicationLogEntity(
                id = uuidGenerator(),
                businessId = auth.businessId,
                customerId = resolvedCustomerId,
                messageTemplateId = resolvedTemplateId,
                promotionCommunicationId = null, // Reserved until E26 exists.
                channel = channel.name,
                messageCategory = category.name,
                messageSnapshot = trimmedMessage,
                status = CommunicationLogStatus.PREPARED.name,
                preparedByUserId = auth.actorId,
                preparedAt = now,
                openedAt = null,
                confirmedSentAt = null
            )
            commLogDao.insertSync(entity)
            auditLogDao.insertSync(
                AuditLogEntity(
                    id = uuidGenerator(),
                    businessId = auth.businessId,
                    actorUserId = auth.actorId,
                    actorType = AuditActorType.USER.name,
                    action = AuditAction.COMMUNICATION_PREPARED,
                    entityType = AuditEntityType.COMMUNICATION_LOG,
                    entityId = entity.id,
                    beforeData = null,
                    afterData = AuditPayloadSerializer.serializeForAction(
                        action = AuditAction.COMMUNICATION_PREPARED,
                        fields = mapOf(
                            "channel" to entity.channel,
                            "message_category" to entity.messageCategory,
                            "status" to entity.status
                        )
                    ),
                    reason = null,
                    deviceId = auth.deviceId,
                    correlationId = null,
                    createdAt = now
                )
            )
            CommunicationMutationResult.Success(entity.toDomain())
        }
    }

    override suspend fun markOpened(
        businessId: String,
        communicationLogId: String,
        reminderInstanceId: String?
    ): CommunicationMutationResult {
        val targetBusinessId = businessId.trim()
        val trimmedId = communicationLogId.trim()
        if (targetBusinessId.isEmpty() || trimmedId.isEmpty()) {
            return CommunicationMutationResult.NotFound
        }
        return executeMutation(targetBusinessId) { auth ->
            val current = commLogDao.getByIdSync(auth.businessId, trimmedId)
                ?: return@executeMutation CommunicationMutationResult.NotFound
            if (current.status != CommunicationLogStatus.PREPARED.name) {
                return@executeMutation CommunicationMutationResult.InvalidStateTransition(
                    "Status komunikasi saat ini (${current.status}) tidak dapat ditandai sebagai OPENED."
                )
            }
            val now = maxOf(utcTimeProvider(), current.preparedAt)
            val rows = commLogDao.markOpenedSync(auth.businessId, current.id, now)
            if (rows != 1) {
                return@executeMutation CommunicationMutationResult.InvalidStateTransition("Gagal memperbarui status ke OPENED.")
            }

            val trimmedReminderId = reminderInstanceId?.trim()?.takeIf { it.isNotEmpty() }
            if (trimmedReminderId != null) {
                val reminder = reminderInstanceDao.getByIdSync(auth.businessId, trimmedReminderId)
                if (reminder != null) {
                    attemptDao.insertSync(
                        ReminderDeliveryAttemptEntity(
                            id = uuidGenerator(),
                            businessId = auth.businessId,
                            reminderInstanceId = reminder.id,
                            deliveryChannel = ReminderDeliveryChannel.WHATSAPP_INTENT.name,
                            attemptStatus = ReminderDeliveryAttemptStatus.OPENED.name,
                            attemptedAt = now,
                            errorCode = null,
                            errorMessage = null
                        )
                    )
                }
            }

            auditLogDao.insertSync(
                AuditLogEntity(
                    id = uuidGenerator(),
                    businessId = auth.businessId,
                    actorUserId = auth.actorId,
                    actorType = AuditActorType.USER.name,
                    action = AuditAction.COMMUNICATION_OPENED,
                    entityType = AuditEntityType.COMMUNICATION_LOG,
                    entityId = current.id,
                    beforeData = AuditPayloadSerializer.serializeForAction(
                        action = AuditAction.COMMUNICATION_OPENED,
                        fields = mapOf("status" to current.status)
                    ),
                    afterData = AuditPayloadSerializer.serializeForAction(
                        action = AuditAction.COMMUNICATION_OPENED,
                        fields = mapOf("status" to CommunicationLogStatus.OPENED.name)
                    ),
                    reason = null,
                    deviceId = auth.deviceId,
                    correlationId = null,
                    createdAt = now
                )
            )
            CommunicationMutationResult.Success(
                current.copy(status = CommunicationLogStatus.OPENED.name, openedAt = now).toDomain()
            )
        }
    }

    override suspend fun confirmSent(
        businessId: String,
        communicationLogId: String
    ): CommunicationMutationResult {
        val targetBusinessId = businessId.trim()
        val trimmedId = communicationLogId.trim()
        if (targetBusinessId.isEmpty() || trimmedId.isEmpty()) {
            return CommunicationMutationResult.NotFound
        }
        return executeMutation(targetBusinessId) { auth ->
            val current = commLogDao.getByIdSync(auth.businessId, trimmedId)
                ?: return@executeMutation CommunicationMutationResult.NotFound
            if (current.messageCategory == MessageCategory.PROMOTIONAL.name) {
                return@executeMutation CommunicationMutationResult.MarketingConsentRequired(
                    "Konfirmasi kirim pesan promosi membutuhkan persetujuan pemasaran aktif."
                )
            }
            if (current.status != CommunicationLogStatus.OPENED.name) {
                return@executeMutation CommunicationMutationResult.InvalidStateTransition(
                    "Hanya pesan berstatus OPENED yang dapat dikonfirmasi terkirim."
                )
            }
            val now = maxOf(utcTimeProvider(), current.openedAt ?: current.preparedAt)
            val rows = commLogDao.markConfirmedSentSync(auth.businessId, current.id, now)
            if (rows != 1) {
                return@executeMutation CommunicationMutationResult.InvalidStateTransition("Gagal mengonfirmasi pengiriman.")
            }
            auditLogDao.insertSync(
                AuditLogEntity(
                    id = uuidGenerator(),
                    businessId = auth.businessId,
                    actorUserId = auth.actorId,
                    actorType = AuditActorType.USER.name,
                    action = AuditAction.COMMUNICATION_CONFIRMED_SENT,
                    entityType = AuditEntityType.COMMUNICATION_LOG,
                    entityId = current.id,
                    beforeData = AuditPayloadSerializer.serializeForAction(
                        action = AuditAction.COMMUNICATION_CONFIRMED_SENT,
                        fields = mapOf("status" to current.status)
                    ),
                    afterData = AuditPayloadSerializer.serializeForAction(
                        action = AuditAction.COMMUNICATION_CONFIRMED_SENT,
                        fields = mapOf("status" to CommunicationLogStatus.CONFIRMED_SENT.name)
                    ),
                    reason = null,
                    deviceId = auth.deviceId,
                    correlationId = null,
                    createdAt = now
                )
            )
            CommunicationMutationResult.Success(
                current.copy(
                    status = CommunicationLogStatus.CONFIRMED_SENT.name,
                    confirmedSentAt = now
                ).toDomain()
            )
        }
    }

    override suspend fun cancelCommunication(
        businessId: String,
        communicationLogId: String
    ): CommunicationMutationResult {
        val targetBusinessId = businessId.trim()
        val trimmedId = communicationLogId.trim()
        if (targetBusinessId.isEmpty() || trimmedId.isEmpty()) {
            return CommunicationMutationResult.NotFound
        }
        return executeMutation(targetBusinessId) { auth ->
            val current = commLogDao.getByIdSync(auth.businessId, trimmedId)
                ?: return@executeMutation CommunicationMutationResult.NotFound
            val currentStatus = CommunicationLogStatus.fromStorage(current.status)
            if (currentStatus.isTerminal) {
                return@executeMutation CommunicationMutationResult.InvalidStateTransition(
                    "Komunikasi berstatus ${current.status} tidak dapat dibatalkan."
                )
            }
            val rows = commLogDao.cancelSync(auth.businessId, current.id)
            if (rows != 1) {
                return@executeMutation CommunicationMutationResult.InvalidStateTransition("Gagal membatalkan komunikasi.")
            }
            val now = maxOf(utcTimeProvider(), current.preparedAt)
            auditLogDao.insertSync(
                AuditLogEntity(
                    id = uuidGenerator(),
                    businessId = auth.businessId,
                    actorUserId = auth.actorId,
                    actorType = AuditActorType.USER.name,
                    action = AuditAction.COMMUNICATION_CANCELLED,
                    entityType = AuditEntityType.COMMUNICATION_LOG,
                    entityId = current.id,
                    beforeData = AuditPayloadSerializer.serializeForAction(
                        action = AuditAction.COMMUNICATION_CANCELLED,
                        fields = mapOf("status" to current.status)
                    ),
                    afterData = AuditPayloadSerializer.serializeForAction(
                        action = AuditAction.COMMUNICATION_CANCELLED,
                        fields = mapOf("status" to CommunicationLogStatus.CANCELLED.name)
                    ),
                    reason = null,
                    deviceId = auth.deviceId,
                    correlationId = null,
                    createdAt = now
                )
            )
            CommunicationMutationResult.Success(
                current.copy(status = CommunicationLogStatus.CANCELLED.name).toDomain()
            )
        }
    }

    override suspend fun listHistory(
        businessId: String,
        customerId: String?,
        status: CommunicationLogStatus?,
        limit: Int,
        offset: Int
    ): CommunicationQueryResult<List<CommunicationLogItem>> {
        val safeLimit = limit.coerceIn(1, 100)
        val safeOffset = offset.coerceAtLeast(0)
        return executeQuery(businessId) { auth ->
            val logs = commLogDao.listPagedSync(
                businessId = auth.businessId,
                customerId = customerId?.trim()?.takeIf { it.isNotEmpty() },
                status = status?.name,
                limit = safeLimit,
                offset = safeOffset
            )
            val customerCache = mutableMapOf<String, Pair<String, String?>?>()
            val templateCache = mutableMapOf<String, String?>()
            val userCache = mutableMapOf<String, String?>()

            val items = logs.map { entity ->
                val customerInfo = entity.customerId?.let { cid ->
                    customerCache.getOrPut(cid) {
                        customerDao.getByIdSync(auth.businessId, cid)?.let { it.name to it.phone }
                    }
                }
                val templateName = entity.messageTemplateId?.let { tid ->
                    templateCache.getOrPut(tid) {
                        templateDao.getByIdSync(auth.businessId, tid)?.templateName
                    }
                }
                val actorName = entity.preparedByUserId?.let { uid ->
                    userCache.getOrPut(uid) {
                        userDao.getUserByIdSync(uid)?.takeIf { it.businessId == auth.businessId }?.displayName
                    }
                }
                CommunicationLogItem(
                    log = entity.toDomain(),
                    customerName = customerInfo?.first,
                    customerPhone = customerInfo?.second,
                    templateName = templateName,
                    preparedByName = actorName
                )
            }
            CommunicationQueryResult.Success(items)
        }
    }

    override suspend fun buildTemplateValuesForOrderOrCustomer(
        businessId: String,
        customerId: String?,
        orderId: String?,
        paymentId: String?
    ): CommunicationQueryResult<Map<String, String>> {
        return executeQuery(businessId) { auth ->
            val biz = businessDao.getBusinessByIdSync(auth.businessId)
            val order = orderId?.trim()?.takeIf { it.isNotEmpty() }?.let {
                orderDao.getByIdInBusinessSync(auth.businessId, it)
            }
            val payment = paymentId?.trim()?.takeIf { it.isNotEmpty() }?.let {
                paymentDao.getByIdInBusinessSync(auth.businessId, it)
            }
            val resolvedCustomerId = customerId?.trim()?.takeIf { it.isNotEmpty() }
                ?: order?.customerId
                ?: payment?.payerCustomerId
            val customer = resolvedCustomerId?.let { customerDao.getByIdSync(auth.businessId, it) }

            val values = mutableMapOf<String, String>()
            biz?.businessName?.takeIf { it.isNotBlank() }?.let {
                values[MessageTemplateVariables.BUSINESS_NAME] = it
            }
            (customer?.name ?: payment?.payerName)?.takeIf { it.isNotBlank() }?.let {
                values[MessageTemplateVariables.CUSTOMER_NAME] = it
            }
            if (order != null) {
                values[MessageTemplateVariables.ORDER_NUMBER] = order.orderNumber
                values[MessageTemplateVariables.ORDER_STATUS] = mapOrderStatusLabel(order.orderStatus)
                values[MessageTemplateVariables.TOTAL_AMOUNT] = ReminderEvaluationEngine.formatRupiah(order.grandTotal)
                val remaining = if (order.paymentStatus == "PAID") 0L else order.grandTotal
                values[MessageTemplateVariables.REMAINING_AMOUNT] = ReminderEvaluationEngine.formatRupiah(remaining)
                val tzId = biz?.businessTimezone?.takeIf { it.isNotBlank() } ?: "Asia/Jakarta"
                order.estimatedCompletionAt?.let { est ->
                    values[MessageTemplateVariables.ESTIMATED_COMPLETION] = formatDateTime(est, tzId)
                }
            }
            if (payment != null) {
                values[MessageTemplateVariables.PAYMENT_NUMBER] = payment.paymentNumber
                values.putIfAbsent(
                    MessageTemplateVariables.TOTAL_AMOUNT,
                    ReminderEvaluationEngine.formatRupiah(payment.netReceivedAmount)
                )
            }
            CommunicationQueryResult.Success(values)
        }
    }

    private suspend fun executeMutation(
        targetBusinessId: String,
        block: (M603AuthSyncResult.Authorized) -> CommunicationMutationResult
    ): CommunicationMutationResult {
        val lease = sessionStore.acquireMutationLease()
            ?: return CommunicationMutationResult.UnauthenticatedSession
        return try {
            withContext(ioDispatcher) {
                coroutineContext.ensureActive()
                lease.invalidationReasonOrNull()?.let { reason ->
                    return@withContext when (reason) {
                        SessionInvalidationReason.CLEARED -> CommunicationMutationResult.UnauthenticatedSession
                        SessionInvalidationReason.REPLACED -> CommunicationMutationResult.InvalidSession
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
                                                M603AuthFailureReason.InvalidSession -> CommunicationMutationResult.InvalidSession
                                                M603AuthFailureReason.ActorNotAuthorized -> CommunicationMutationResult.ActorNotAuthorized
                                                M603AuthFailureReason.TenantMismatch -> CommunicationMutationResult.TenantMismatch
                                            }
                                        }
                                        block(auth)
                                    }
                                )
                            }
                            when (execution) {
                                is LeaseExecutionResult.Executed -> execution.value
                                is LeaseExecutionResult.Invalidated -> when (execution.reason) {
                                    SessionInvalidationReason.CLEARED -> CommunicationMutationResult.UnauthenticatedSession
                                    SessionInvalidationReason.REPLACED -> CommunicationMutationResult.InvalidSession
                                }
                            }
                        } catch (e: CancellationException) {
                            throw e
                        } catch (e: SQLiteConstraintException) {
                            if (e.message?.contains("MARKETING consent", ignoreCase = true) == true) {
                                CommunicationMutationResult.MarketingConsentRequired(
                                    "Pesan promosi memerlukan persetujuan pemasaran aktif."
                                )
                            } else {
                                CommunicationMutationResult.DatabaseError("Gagal menyimpan log komunikasi.", e)
                            }
                        } catch (e: Exception) {
                            CommunicationMutationResult.DatabaseError("Gagal menyimpan log komunikasi.", e)
                        }
                    }
                }
            }
        } finally {
            lease.close()
        }
    }

    private suspend fun <T> executeQuery(
        businessId: String,
        block: (M603AuthSyncResult.Authorized) -> CommunicationQueryResult<T>
    ): CommunicationQueryResult<T> {
        val targetBusinessId = businessId.trim()
        if (targetBusinessId.isEmpty()) return CommunicationQueryResult.TenantMismatch
        val lease = sessionStore.acquireMutationLease()
            ?: return CommunicationQueryResult.UnauthenticatedSession
        return try {
            withContext(ioDispatcher) {
                coroutineContext.ensureActive()
                lease.invalidationReasonOrNull()?.let { reason ->
                    return@withContext when (reason) {
                        SessionInvalidationReason.CLEARED -> CommunicationQueryResult.UnauthenticatedSession
                        SessionInvalidationReason.REPLACED -> CommunicationQueryResult.InvalidSession
                    }
                }
                databaseOperationCoordinator.withDatabaseOperation {
                    try {
                        val execution = sessionStore.executeWithVerifiedLease(lease) {
                            database.runInTransaction(
                                Callable {
                                    val auth = when (
                                        val res = authHelper.authorizeActiveUserSync(lease.session, targetBusinessId, requireOwner = false)
                                    ) {
                                        is M603AuthSyncResult.Authorized -> res
                                        is M603AuthSyncResult.Denied -> return@Callable when (res.reason) {
                                            M603AuthFailureReason.InvalidSession -> CommunicationQueryResult.InvalidSession
                                            M603AuthFailureReason.ActorNotAuthorized -> CommunicationQueryResult.ActorNotAuthorized
                                            M603AuthFailureReason.TenantMismatch -> CommunicationQueryResult.TenantMismatch
                                        }
                                    }
                                    block(auth)
                                }
                            )
                        }
                        when (execution) {
                            is LeaseExecutionResult.Executed -> execution.value
                            is LeaseExecutionResult.Invalidated -> when (execution.reason) {
                                SessionInvalidationReason.CLEARED -> CommunicationQueryResult.UnauthenticatedSession
                                SessionInvalidationReason.REPLACED -> CommunicationQueryResult.InvalidSession
                            }
                        }
                    } catch (e: CancellationException) {
                        throw e
                    } catch (e: Exception) {
                        CommunicationQueryResult.DatabaseError("Gagal memuat riwayat komunikasi.", e)
                    }
                }
            }
        } finally {
            lease.close()
        }
    }

    private fun CommunicationLogEntity.toDomain() = CommunicationLog(
        id = id,
        businessId = businessId,
        customerId = customerId,
        messageTemplateId = messageTemplateId,
        promotionCommunicationId = promotionCommunicationId,
        channel = CommunicationChannel.fromStorage(channel),
        messageCategory = MessageCategory.fromStorage(messageCategory),
        messageSnapshot = messageSnapshot,
        status = CommunicationLogStatus.fromStorage(status),
        preparedByUserId = preparedByUserId,
        preparedAt = preparedAt,
        openedAt = openedAt,
        confirmedSentAt = confirmedSentAt
    )

    private fun mapOrderStatusLabel(status: String): String = when (status) {
        "RECEIVED" -> "Diterima"
        "IN_PROGRESS" -> "Sedang Diproses"
        "READY_FOR_HANDOVER" -> "Siap Diambil"
        "PARTIALLY_HANDED_OVER" -> "Sebagian Diserahkan"
        "HANDED_OVER" -> "Sudah Diserahkan"
        "CANCELLED" -> "Dibatalkan"
        else -> status
    }

    private fun formatDateTime(epochMillis: Long, timeZoneId: String): String {
        val formatter = SimpleDateFormat("dd MMM yyyy, HH:mm", Locale.forLanguageTag("id-ID"))
        formatter.timeZone = runCatching { TimeZone.getTimeZone(timeZoneId) }.getOrDefault(TimeZone.getDefault())
        return formatter.format(Date(epochMillis))
    }
}
