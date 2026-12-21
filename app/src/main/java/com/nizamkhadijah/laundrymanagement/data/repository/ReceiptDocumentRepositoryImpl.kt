package com.nizamkhadijah.laundrymanagement.data.repository

import com.nizamkhadijah.laundrymanagement.data.local.dao.RepositoryOnlyDomainGDaoWrite
import com.nizamkhadijah.laundrymanagement.data.local.database.AppDatabase
import com.nizamkhadijah.laundrymanagement.data.local.database.DatabaseOperationCoordinator
import com.nizamkhadijah.laundrymanagement.data.local.entity.AuditLogEntity
import com.nizamkhadijah.laundrymanagement.data.local.entity.BusinessEntity
import com.nizamkhadijah.laundrymanagement.data.local.entity.ReceiptDocumentEntity
import com.nizamkhadijah.laundrymanagement.domain.model.AttachmentStatus
import com.nizamkhadijah.laundrymanagement.domain.model.AuditAction
import com.nizamkhadijah.laundrymanagement.domain.model.AuditActorType
import com.nizamkhadijah.laundrymanagement.domain.model.AuditEntityType
import com.nizamkhadijah.laundrymanagement.domain.model.BusinessStatus
import com.nizamkhadijah.laundrymanagement.domain.model.DocumentNumberAllocationRequest
import com.nizamkhadijah.laundrymanagement.domain.model.DocumentType
import com.nizamkhadijah.laundrymanagement.domain.model.IssueReceiptResult
import com.nizamkhadijah.laundrymanagement.domain.model.PermissionCode
import com.nizamkhadijah.laundrymanagement.domain.model.ReceiptDocument
import com.nizamkhadijah.laundrymanagement.domain.model.ReceiptDocumentListResult
import com.nizamkhadijah.laundrymanagement.domain.model.ReceiptDocumentReadResult
import com.nizamkhadijah.laundrymanagement.domain.model.ReceiptDocumentType
import com.nizamkhadijah.laundrymanagement.domain.model.ReceiptSnapshot
import com.nizamkhadijah.laundrymanagement.domain.model.ReceiptTemplateStatus
import com.nizamkhadijah.laundrymanagement.domain.model.SequenceResetPolicy
import com.nizamkhadijah.laundrymanagement.domain.model.UserRole
import com.nizamkhadijah.laundrymanagement.domain.model.UserSessionStatus
import com.nizamkhadijah.laundrymanagement.domain.model.UserStatus
import com.nizamkhadijah.laundrymanagement.domain.numbering.DocumentNumberSequenceAllocator
import com.nizamkhadijah.laundrymanagement.domain.receipt.ReceiptSnapshotJsonCodec
import com.nizamkhadijah.laundrymanagement.domain.receipt.ReceiptSnapshotParseResult
import com.nizamkhadijah.laundrymanagement.domain.receipt.ReceiptTemplateConfigJsonCodec
import com.nizamkhadijah.laundrymanagement.domain.receipt.ReceiptTemplateConfigParseResult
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
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

@OptIn(RepositoryOnlyDomainGDaoWrite::class)
class ReceiptDocumentRepositoryImpl(
    private val database: AppDatabase,
    private val sessionStore: ProcessAuthSessionStore,
    private val documentNumberSequenceAllocator: DocumentNumberSequenceAllocator,
    private val databaseOperationCoordinator: DatabaseOperationCoordinator,
    private val ioDispatcher: CoroutineDispatcher = Dispatchers.IO,
    private val utcTimeProvider: () -> Long = { System.currentTimeMillis() },
    private val uuidGenerator: () -> String = { UUID.randomUUID().toString() }
) : ReceiptDocumentRepository {

    private val businessDao = database.businessDao()
    private val userDao = database.userDao()
    private val userPermissionDao = database.userPermissionDao()
    private val userSessionDao = database.userSessionDao()
    private val registeredDeviceDao = database.registeredDeviceDao()
    private val customerDao = database.customerDao()
    private val orderDao = database.orderDao()
    private val templateDao = database.receiptTemplateDao()
    private val templateVersionDao = database.receiptTemplateVersionDao()
    private val receiptDocumentDao = database.receiptDocumentDao()
    private val attachmentDao = database.attachmentDao()
    private val auditLogDao = database.auditLogDao()
    private val writeMutex = Mutex()

    override suspend fun issueOrderReceipt(
        businessId: String,
        orderId: String,
        templateId: String?,
        fileAttachmentId: String?
    ): IssueReceiptResult {
        val trimmedBusinessId = businessId.trim()
        val trimmedOrderId = orderId.trim()
        if (trimmedBusinessId.isEmpty() || trimmedOrderId.isEmpty()) {
            return IssueReceiptResult.ValidationError("ID usaha dan ID pesanan wajib diisi.")
        }

        return executeIssue(
            targetBusinessId = trimmedBusinessId,
            policy = ReceiptAccessPolicy.ISSUE_ORDER_RECEIPT
        ) { auth ->
            val order = orderDao.getByIdInBusinessSync(auth.business.id, trimmedOrderId)
                ?: return@executeIssue IssueReceiptResult.SourceNotFound
            val customer = customerDao.getByIdSync(auth.business.id, order.customerId)

            val issuedAt = utcTimeProvider()
            if (issuedAt < 0L) {
                return@executeIssue IssueReceiptResult.ValidationError("Timestamp penerbitan nota tidak valid.")
            }

            val resolvedTemplate = resolveTemplateAndVersionSync(
                businessId = auth.business.id,
                documentType = ReceiptDocumentType.ORDER_RECEIPT,
                requestedTemplateId = templateId,
                issuedAt = issuedAt
            ) ?: return@executeIssue IssueReceiptResult.ActiveTemplateNotFound

            val validatedAttachmentId = validateOptionalActiveAttachmentSync(
                businessId = auth.business.id,
                fileAttachmentId = fileAttachmentId
            )
            if (fileAttachmentId != null && validatedAttachmentId == null) {
                return@executeIssue IssueReceiptResult.AttachmentNotActiveOrNotFound
            }

            val allocatedNumber = documentNumberSequenceAllocator.allocateNext(
                DocumentNumberAllocationRequest(
                    businessId = auth.business.id,
                    documentType = DocumentType.RECEIPT,
                    documentCreatedAtUtcMillis = issuedAt,
                    prefix = RECEIPT_DEFAULT_PREFIX,
                    paddingLength = RECEIPT_DEFAULT_PADDING_LENGTH,
                    resetPolicy = SequenceResetPolicy.MONTHLY,
                    updatedAtUtcMillis = issuedAt
                )
            )

            val snapshot = ReceiptSnapshot(
                schemaVersion = ReceiptSnapshotJsonCodec.SCHEMA_VERSION,
                documentType = ReceiptDocumentType.ORDER_RECEIPT,
                documentNumber = allocatedNumber.formattedNumber,
                sourceId = order.id,
                sourceNumber = order.orderNumber,
                templateId = resolvedTemplate.templateId,
                templateVersionId = resolvedTemplate.templateVersionId,
                templateVersionNumber = resolvedTemplate.templateVersionNumber,
                businessId = auth.business.id,
                businessName = auth.business.businessName,
                businessAddress = auth.business.businessAddress,
                businessPhone = auth.business.ownerPhone,
                customerId = customer?.id ?: order.customerId,
                customerName = customer?.name,
                customerPhone = customer?.phone,
                subtotalAmount = order.subtotal,
                discountAmount = order.discountTotal,
                additionalFeeAmount = order.additionalFeeTotal,
                grandTotalAmount = order.grandTotal,
                receivedAmount = 0L,
                changeAmount = 0L,
                netReceivedAmount = 0L,
                paymentMethodName = null,
                cashierUserId = auth.actorId,
                cashierDisplayName = auth.actorDisplayName,
                issuedAtUtcMillis = issuedAt,
                templateConfig = resolvedTemplate.parsedConfig
            )

            persistReceiptDocumentSync(
                auth = auth,
                snapshot = snapshot,
                orderId = order.id,
                paymentId = null,
                fileAttachmentId = validatedAttachmentId,
                issuedAt = issuedAt
            )
        }
    }

    override suspend fun issuePaymentReceipt(
        businessId: String,
        paymentId: String,
        templateId: String?,
        fileAttachmentId: String?
    ): IssueReceiptResult {
        val trimmedBusinessId = businessId.trim()
        val trimmedPaymentId = paymentId.trim()
        if (trimmedBusinessId.isEmpty() || trimmedPaymentId.isEmpty()) {
            return IssueReceiptResult.ValidationError("ID usaha dan ID pembayaran wajib diisi.")
        }

        return executeIssue(
            targetBusinessId = trimmedBusinessId,
            policy = ReceiptAccessPolicy.ISSUE_PAYMENT_RECEIPT
        ) { auth ->
            val payment = receiptDocumentDao.getPaymentByBusinessAndIdSync(auth.business.id, trimmedPaymentId)
                ?: return@executeIssue IssueReceiptResult.SourceNotFound

            if (payment.paymentStatus != CONFIRMED_PAYMENT_STATUS) {
                return@executeIssue IssueReceiptResult.PaymentNotConfirmed
            }

            if (auth.actorRole == UserRole.EMPLOYEE &&
                receiptDocumentDao.listByPaymentSync(auth.business.id, payment.id).isNotEmpty()
            ) {
                return@executeIssue IssueReceiptResult.PermissionDenied
            }

            val paymentMethod = receiptDocumentDao.getPaymentMethodByBusinessAndIdSync(
                businessId = auth.business.id,
                paymentMethodId = payment.paymentMethodId
            )
            val customer = payment.payerCustomerId?.let { customerId ->
                customerDao.getByIdSync(auth.business.id, customerId)
            }

            val issuedAt = utcTimeProvider()
            if (issuedAt < 0L) {
                return@executeIssue IssueReceiptResult.ValidationError("Timestamp penerbitan nota tidak valid.")
            }

            val resolvedTemplate = resolveTemplateAndVersionSync(
                businessId = auth.business.id,
                documentType = ReceiptDocumentType.PAYMENT_RECEIPT,
                requestedTemplateId = templateId,
                issuedAt = issuedAt
            ) ?: return@executeIssue IssueReceiptResult.ActiveTemplateNotFound

            val validatedAttachmentId = validateOptionalActiveAttachmentSync(
                businessId = auth.business.id,
                fileAttachmentId = fileAttachmentId
            )
            if (fileAttachmentId != null && validatedAttachmentId == null) {
                return@executeIssue IssueReceiptResult.AttachmentNotActiveOrNotFound
            }

            val allocatedNumber = documentNumberSequenceAllocator.allocateNext(
                DocumentNumberAllocationRequest(
                    businessId = auth.business.id,
                    documentType = DocumentType.RECEIPT,
                    documentCreatedAtUtcMillis = issuedAt,
                    prefix = RECEIPT_DEFAULT_PREFIX,
                    paddingLength = RECEIPT_DEFAULT_PADDING_LENGTH,
                    resetPolicy = SequenceResetPolicy.MONTHLY,
                    updatedAtUtcMillis = issuedAt
                )
            )

            val snapshot = ReceiptSnapshot(
                schemaVersion = ReceiptSnapshotJsonCodec.SCHEMA_VERSION,
                documentType = ReceiptDocumentType.PAYMENT_RECEIPT,
                documentNumber = allocatedNumber.formattedNumber,
                sourceId = payment.id,
                sourceNumber = payment.paymentNumber,
                templateId = resolvedTemplate.templateId,
                templateVersionId = resolvedTemplate.templateVersionId,
                templateVersionNumber = resolvedTemplate.templateVersionNumber,
                businessId = auth.business.id,
                businessName = auth.business.businessName,
                businessAddress = auth.business.businessAddress,
                businessPhone = auth.business.ownerPhone,
                customerId = customer?.id ?: payment.payerCustomerId,
                customerName = customer?.name ?: payment.payerName,
                customerPhone = customer?.phone,
                subtotalAmount = 0L,
                discountAmount = 0L,
                additionalFeeAmount = 0L,
                grandTotalAmount = payment.netReceivedAmount,
                receivedAmount = payment.receivedAmount,
                changeAmount = payment.changeAmount,
                netReceivedAmount = payment.netReceivedAmount,
                paymentMethodName = paymentMethod?.methodName,
                cashierUserId = auth.actorId,
                cashierDisplayName = auth.actorDisplayName,
                issuedAtUtcMillis = issuedAt,
                templateConfig = resolvedTemplate.parsedConfig
            )

            persistReceiptDocumentSync(
                auth = auth,
                snapshot = snapshot,
                orderId = null,
                paymentId = payment.id,
                fileAttachmentId = validatedAttachmentId,
                issuedAt = issuedAt
            )
        }
    }

    override suspend fun getReceiptForReprint(
        businessId: String,
        documentId: String
    ): ReceiptDocumentReadResult {
        val trimmedBusinessId = businessId.trim()
        val trimmedDocumentId = documentId.trim()
        if (trimmedBusinessId.isEmpty() || trimmedDocumentId.isEmpty()) {
            return ReceiptDocumentReadResult.InvalidInput
        }

        val lease = sessionStore.acquireMutationLease()
            ?: return ReceiptDocumentReadResult.UnauthenticatedSession

        return try {
            val session = lease.session
            if (session.businessId.isBlank() || session.ownerId.isBlank()) {
                return ReceiptDocumentReadResult.InvalidSession
            }
            withContext(ioDispatcher) {
                coroutineContext.ensureActive()
                databaseOperationCoordinator.withDatabaseOperation {
                    coroutineContext.ensureActive()
                    val preCheckInvalidation = lease.invalidationReasonOrNull()
                    if (preCheckInvalidation != null) {
                        when (preCheckInvalidation) {
                            SessionInvalidationReason.CLEARED -> ReceiptDocumentReadResult.UnauthenticatedSession
                            SessionInvalidationReason.REPLACED -> ReceiptDocumentReadResult.InvalidSession
                        }
                    } else {
                        try {
                            val execution = sessionStore.executeWithVerifiedLease(lease) {
                                database.runInTransaction(
                                    Callable {
                                        val auth = when (
                                            val res = authorizeForPolicySync(
                                                session = session,
                                                targetBusinessId = trimmedBusinessId,
                                                policy = ReceiptAccessPolicy.OWNER_ONLY_RECEIPT_HISTORY
                                            )
                                        ) {
                                            is UserAuthSyncResult.Authorized -> res
                                            is UserAuthSyncResult.Denied -> return@Callable when (res.reason) {
                                                AuthFailureReason.INVALID_SESSION -> ReceiptDocumentReadResult.InvalidSession
                                                AuthFailureReason.ACTOR_NOT_AUTHORIZED -> ReceiptDocumentReadResult.ActorNotActiveUser
                                                AuthFailureReason.PERMISSION_DENIED -> ReceiptDocumentReadResult.PermissionDenied
                                                AuthFailureReason.TENANT_MISMATCH -> ReceiptDocumentReadResult.TenantMismatch
                                            }
                                        }

                                        val entity = receiptDocumentDao.getByBusinessAndIdSync(
                                            businessId = auth.business.id,
                                            id = trimmedDocumentId
                                        ) ?: return@Callable ReceiptDocumentReadResult.NotFound

                                        val domain = entity.toDomainOrNull()
                                            ?: return@Callable ReceiptDocumentReadResult.DatabaseError(
                                                message = "Snapshot dokumen nota '${entity.id}' korup."
                                            )
                                        ReceiptDocumentReadResult.Found(domain)
                                    }
                                )
                            }
                            when (execution) {
                                is LeaseExecutionResult.Executed -> execution.value
                                is LeaseExecutionResult.Invalidated -> when (execution.reason) {
                                    SessionInvalidationReason.CLEARED -> ReceiptDocumentReadResult.UnauthenticatedSession
                                    SessionInvalidationReason.REPLACED -> ReceiptDocumentReadResult.InvalidSession
                                }
                            }
                        } catch (e: CancellationException) {
                            throw e
                        } catch (e: Exception) {
                            ReceiptDocumentReadResult.DatabaseError(
                                message = "Gagal membaca dokumen nota untuk cetak ulang.",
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

    override suspend fun listOrderReceipts(
        businessId: String,
        orderId: String
    ): ReceiptDocumentListResult {
        return listReceiptsForSource(businessId = businessId, sourceId = orderId) { verifiedBizId, verifiedOrderId ->
            receiptDocumentDao.listByOrderSync(verifiedBizId, verifiedOrderId)
        }
    }

    override suspend fun listPaymentReceipts(
        businessId: String,
        paymentId: String
    ): ReceiptDocumentListResult {
        return listReceiptsForSource(businessId = businessId, sourceId = paymentId) { verifiedBizId, verifiedPaymentId ->
            receiptDocumentDao.listByPaymentSync(verifiedBizId, verifiedPaymentId)
        }
    }

    private suspend fun listReceiptsForSource(
        businessId: String,
        sourceId: String,
        queryBlock: (String, String) -> List<ReceiptDocumentEntity>
    ): ReceiptDocumentListResult {
        val trimmedBusinessId = businessId.trim()
        val trimmedSourceId = sourceId.trim()
        if (trimmedBusinessId.isEmpty() || trimmedSourceId.isEmpty()) {
            return ReceiptDocumentListResult.InvalidInput
        }

        val lease = sessionStore.acquireMutationLease()
            ?: return ReceiptDocumentListResult.UnauthenticatedSession

        return try {
            val session = lease.session
            if (session.businessId.isBlank() || session.ownerId.isBlank()) {
                return ReceiptDocumentListResult.InvalidSession
            }
            withContext(ioDispatcher) {
                coroutineContext.ensureActive()
                databaseOperationCoordinator.withDatabaseOperation {
                    coroutineContext.ensureActive()
                    val preCheckInvalidation = lease.invalidationReasonOrNull()
                    if (preCheckInvalidation != null) {
                        when (preCheckInvalidation) {
                            SessionInvalidationReason.CLEARED -> ReceiptDocumentListResult.UnauthenticatedSession
                            SessionInvalidationReason.REPLACED -> ReceiptDocumentListResult.InvalidSession
                        }
                    } else {
                        try {
                            val execution = sessionStore.executeWithVerifiedLease(lease) {
                                database.runInTransaction(
                                    Callable {
                                        val auth = when (
                                            val res = authorizeForPolicySync(
                                                session = session,
                                                targetBusinessId = trimmedBusinessId,
                                                policy = ReceiptAccessPolicy.OWNER_ONLY_RECEIPT_HISTORY
                                            )
                                        ) {
                                            is UserAuthSyncResult.Authorized -> res
                                            is UserAuthSyncResult.Denied -> return@Callable when (res.reason) {
                                                AuthFailureReason.INVALID_SESSION -> ReceiptDocumentListResult.InvalidSession
                                                AuthFailureReason.ACTOR_NOT_AUTHORIZED -> ReceiptDocumentListResult.ActorNotActiveUser
                                                AuthFailureReason.PERMISSION_DENIED -> ReceiptDocumentListResult.PermissionDenied
                                                AuthFailureReason.TENANT_MISMATCH -> ReceiptDocumentListResult.TenantMismatch
                                            }
                                        }

                                        val entities = queryBlock(auth.business.id, trimmedSourceId)
                                        val mapped = entities.map { entity ->
                                            entity.toDomainOrNull()
                                                ?: return@Callable ReceiptDocumentListResult.DatabaseError(
                                                    message = "Snapshot dokumen nota '${entity.id}' korup."
                                                )
                                        }
                                        ReceiptDocumentListResult.Success(mapped)
                                    }
                                )
                            }
                            when (execution) {
                                is LeaseExecutionResult.Executed -> execution.value
                                is LeaseExecutionResult.Invalidated -> when (execution.reason) {
                                    SessionInvalidationReason.CLEARED -> ReceiptDocumentListResult.UnauthenticatedSession
                                    SessionInvalidationReason.REPLACED -> ReceiptDocumentListResult.InvalidSession
                                }
                            }
                        } catch (e: CancellationException) {
                            throw e
                        } catch (e: Exception) {
                            ReceiptDocumentListResult.DatabaseError(
                                message = "Gagal memuat daftar dokumen nota.",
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

    private suspend fun executeIssue(
        targetBusinessId: String,
        policy: ReceiptAccessPolicy,
        block: (UserAuthSyncResult.Authorized) -> IssueReceiptResult
    ): IssueReceiptResult {
        val lease = sessionStore.acquireMutationLease()
            ?: return IssueReceiptResult.UnauthenticatedSession

        return try {
            val session = lease.session
            if (session.businessId.isBlank() || session.ownerId.isBlank()) {
                return IssueReceiptResult.InvalidSession
            }
            withContext(ioDispatcher) {
                coroutineContext.ensureActive()
                databaseOperationCoordinator.withDatabaseOperation {
                    coroutineContext.ensureActive()
                    writeMutex.withLock {
                        coroutineContext.ensureActive()
                        val preCheckInvalidation = lease.invalidationReasonOrNull()
                        if (preCheckInvalidation != null) {
                            preCheckInvalidation.toIssueRejection()
                        } else {
                            try {
                                val execution = sessionStore.executeWithVerifiedLease(lease) {
                                    database.runInTransaction(
                                        Callable {
                                            val auth = when (
                                                val res = authorizeForPolicySync(
                                                    session = session,
                                                    targetBusinessId = targetBusinessId,
                                                    policy = policy
                                                )
                                            ) {
                                                is UserAuthSyncResult.Authorized -> res
                                                is UserAuthSyncResult.Denied -> return@Callable res.reason.toIssueRejection()
                                            }
                                            block(auth)
                                        }
                                    )
                                }
                                when (execution) {
                                    is LeaseExecutionResult.Executed -> execution.value
                                    is LeaseExecutionResult.Invalidated -> execution.reason.toIssueRejection()
                                }
                            } catch (e: CancellationException) {
                                throw e
                            } catch (e: Exception) {
                                IssueReceiptResult.DatabaseError(
                                    message = "Gagal menerbitkan dokumen nota.",
                                    cause = e
                                )
                            }
                        }
                    }
                }
            }
        } finally {
            lease.close()
        }
    }

    private fun resolveTemplateAndVersionSync(
        businessId: String,
        documentType: ReceiptDocumentType,
        requestedTemplateId: String?,
        issuedAt: Long
    ): ResolvedTemplateAndVersion? {
        val template = if (requestedTemplateId != null) {
            val trimmedId = requestedTemplateId.trim()
            if (trimmedId.isEmpty()) return null
            templateDao.getByBusinessAndIdSync(businessId, trimmedId)
                ?.takeIf { it.documentType == documentType.name && it.status == ReceiptTemplateStatus.ACTIVE.name }
        } else {
            templateDao.getDefaultActiveByBusinessAndTypeSync(businessId, documentType.name)
                ?: templateDao.listByBusinessAndTypeSync(businessId, documentType.name)
                    .firstOrNull { it.status == ReceiptTemplateStatus.ACTIVE.name }
        } ?: return null

        val version = templateVersionDao.getEffectiveAtTimestampSync(
            businessId = businessId,
            templateId = template.id,
            atUtcMillis = issuedAt
        ) ?: return null

        val parsedConfig = when (
            val res = ReceiptTemplateConfigJsonCodec.validateAndCanonicalize(version.templateConfig)
        ) {
            is ReceiptTemplateConfigParseResult.Valid -> res.config
            is ReceiptTemplateConfigParseResult.Invalid -> return null
        }

        return ResolvedTemplateAndVersion(
            templateId = template.id,
            templateVersionId = version.id,
            templateVersionNumber = version.versionNumber,
            parsedConfig = parsedConfig
        )
    }

    private fun validateOptionalActiveAttachmentSync(
        businessId: String,
        fileAttachmentId: String?
    ): String? {
        if (fileAttachmentId == null) return null
        val trimmedId = fileAttachmentId.trim()
        if (trimmedId.isEmpty()) return null
        val attachment = attachmentDao.getByBusinessAndIdSync(businessId, trimmedId) ?: return null
        return if (attachment.status == AttachmentStatus.ACTIVE.name) attachment.id else null
    }

    private fun persistReceiptDocumentSync(
        auth: UserAuthSyncResult.Authorized,
        snapshot: ReceiptSnapshot,
        orderId: String?,
        paymentId: String?,
        fileAttachmentId: String?,
        issuedAt: Long
    ): IssueReceiptResult {
        val serializedSnapshot = when (val res = ReceiptSnapshotJsonCodec.serialize(snapshot)) {
            is ReceiptSnapshotParseResult.Valid -> res
            is ReceiptSnapshotParseResult.Invalid -> {
                return IssueReceiptResult.ValidationError(res.message)
            }
        }

        val entity = ReceiptDocumentEntity(
            id = uuidGenerator(),
            businessId = auth.business.id,
            documentNumber = serializedSnapshot.snapshot.documentNumber,
            documentType = serializedSnapshot.snapshot.documentType.name,
            templateVersionId = serializedSnapshot.snapshot.templateVersionId,
            orderId = orderId,
            paymentId = paymentId,
            documentSnapshot = serializedSnapshot.canonicalJson,
            fileAttachmentId = fileAttachmentId,
            issuedAt = issuedAt,
            createdByUserId = auth.actorId
        )
        receiptDocumentDao.insertSync(ReceiptDocumentRepositoryWriteAccess, entity)

        auditLogDao.insertSync(
            AuditLogEntity(
                id = uuidGenerator(),
                businessId = auth.business.id,
                actorUserId = auth.actorId,
                actorType = AuditActorType.USER.name,
                action = AuditAction.RECEIPT_DOCUMENT_ISSUED,
                entityType = AuditEntityType.RECEIPT_DOCUMENT,
                entityId = entity.id,
                beforeData = null,
                afterData = AuditPayloadSerializer.serializeForAction(
                    action = AuditAction.RECEIPT_DOCUMENT_ISSUED,
                    fields = mapOf(
                        "document_number" to entity.documentNumber,
                        "document_type" to entity.documentType,
                        "template_version_id" to entity.templateVersionId,
                        "order_id" to entity.orderId,
                        "payment_id" to entity.paymentId,
                        "file_attachment_id" to entity.fileAttachmentId,
                        "issued_at" to entity.issuedAt
                    )
                ),
                reason = null,
                deviceId = auth.deviceId,
                correlationId = null,
                createdAt = issuedAt
            )
        )

        return IssueReceiptResult.Success(
            ReceiptDocument(
                id = entity.id,
                businessId = entity.businessId,
                documentNumber = entity.documentNumber,
                documentType = serializedSnapshot.snapshot.documentType,
                templateVersionId = entity.templateVersionId,
                orderId = entity.orderId,
                paymentId = entity.paymentId,
                documentSnapshotJson = entity.documentSnapshot,
                parsedSnapshot = serializedSnapshot.snapshot,
                fileAttachmentId = entity.fileAttachmentId,
                issuedAt = entity.issuedAt,
                createdByUserId = entity.createdByUserId
            )
        )
    }

    private fun ReceiptDocumentEntity.toDomainOrNull(): ReceiptDocument? {
        val parsed = when (val res = ReceiptSnapshotJsonCodec.parse(documentSnapshot)) {
            is ReceiptSnapshotParseResult.Valid -> res.snapshot
            is ReceiptSnapshotParseResult.Invalid -> return null
        }
        return ReceiptDocument(
            id = id,
            businessId = businessId,
            documentNumber = documentNumber,
            documentType = ReceiptDocumentType.fromStorage(documentType),
            templateVersionId = templateVersionId,
            orderId = orderId,
            paymentId = paymentId,
            documentSnapshotJson = documentSnapshot,
            parsedSnapshot = parsed,
            fileAttachmentId = fileAttachmentId,
            issuedAt = issuedAt,
            createdByUserId = createdByUserId
        )
    }

    private fun authorizeForPolicySync(
        session: AuthenticatedOwnerSession,
        targetBusinessId: String,
        policy: ReceiptAccessPolicy
    ): UserAuthSyncResult {
        val sessionBusinessId = session.businessId.trim()
        val sessionActorId = session.ownerId.trim()
        if (sessionBusinessId.isEmpty() || sessionActorId.isEmpty()) {
            return UserAuthSyncResult.Denied(AuthFailureReason.INVALID_SESSION)
        }

        val business = businessDao.getBusinessByIdSync(sessionBusinessId)
            ?: return UserAuthSyncResult.Denied(AuthFailureReason.INVALID_SESSION)
        val businessStatus = runCatching {
            BusinessStatus.fromStorage(business.businessStatus)
        }.getOrNull()
        if (businessStatus != BusinessStatus.ACTIVE) {
            return UserAuthSyncResult.Denied(AuthFailureReason.INVALID_SESSION)
        }
        if (business.id != targetBusinessId) {
            return UserAuthSyncResult.Denied(AuthFailureReason.TENANT_MISMATCH)
        }

        val actor = userDao.getUserByIdSync(sessionActorId)
            ?: return UserAuthSyncResult.Denied(AuthFailureReason.ACTOR_NOT_AUTHORIZED)
        if (actor.businessId != business.id) {
            return UserAuthSyncResult.Denied(AuthFailureReason.INVALID_SESSION)
        }
        val role = runCatching { UserRole.fromStorage(actor.role) }.getOrNull()
        val status = runCatching { UserStatus.fromStorage(actor.status) }.getOrNull()
        if ((role != UserRole.OWNER && role != UserRole.EMPLOYEE) || status != UserStatus.ACTIVE) {
            return UserAuthSyncResult.Denied(AuthFailureReason.ACTOR_NOT_AUTHORIZED)
        }

        val boundSessionId = session.userSessionId?.trim()
        if (boundSessionId.isNullOrEmpty()) {
            return UserAuthSyncResult.Denied(AuthFailureReason.INVALID_SESSION)
        }
        val dbSession = userSessionDao.getSessionByIdSync(boundSessionId)
            ?: return UserAuthSyncResult.Denied(AuthFailureReason.INVALID_SESSION)
        val dbSessionStatus = runCatching {
            UserSessionStatus.fromStorage(dbSession.status)
        }.getOrNull()
        if (dbSession.businessId != business.id ||
            dbSession.userId != actor.id ||
            dbSessionStatus != UserSessionStatus.ACTIVE
        ) {
            return UserAuthSyncResult.Denied(AuthFailureReason.INVALID_SESSION)
        }
        val boundDeviceId = dbSession.deviceId

        if (role == UserRole.EMPLOYEE) {
            val requiredPermission = when (policy) {
                ReceiptAccessPolicy.ISSUE_ORDER_RECEIPT -> PermissionCode.ORDER_CREATE
                ReceiptAccessPolicy.ISSUE_PAYMENT_RECEIPT -> PermissionCode.PAYMENT_RECEIVE
                ReceiptAccessPolicy.OWNER_ONLY_RECEIPT_HISTORY -> {
                    return UserAuthSyncResult.Denied(AuthFailureReason.PERMISSION_DENIED)
                }
            }
            val permissionRow = userPermissionDao.getPermissionSync(
                businessId = business.id,
                userId = actor.id,
                permissionCode = requiredPermission.name
            )
            if (permissionRow?.isAllowed != 1) {
                return UserAuthSyncResult.Denied(AuthFailureReason.PERMISSION_DENIED)
            }
        }

        val candidateDeviceId = session.deviceId?.trim()?.takeIf { it.isNotEmpty() } ?: boundDeviceId
        val resolvedDeviceId = candidateDeviceId?.let { devId ->
            registeredDeviceDao.getDeviceByIdSync(devId)
                ?.takeIf { it.businessId == business.id }
                ?.id
        }

        return UserAuthSyncResult.Authorized(
            business = business,
            actorId = actor.id,
            actorRole = role,
            actorDisplayName = actor.displayName,
            deviceId = resolvedDeviceId
        )
    }

    private fun SessionInvalidationReason.toIssueRejection(): IssueReceiptResult {
        return when (this) {
            SessionInvalidationReason.CLEARED -> IssueReceiptResult.UnauthenticatedSession
            SessionInvalidationReason.REPLACED -> IssueReceiptResult.InvalidSession
        }
    }

    private fun AuthFailureReason.toIssueRejection(): IssueReceiptResult {
        return when (this) {
            AuthFailureReason.INVALID_SESSION -> IssueReceiptResult.InvalidSession
            AuthFailureReason.ACTOR_NOT_AUTHORIZED -> IssueReceiptResult.ActorNotActiveUser
            AuthFailureReason.PERMISSION_DENIED -> IssueReceiptResult.PermissionDenied
            AuthFailureReason.TENANT_MISMATCH -> IssueReceiptResult.TenantMismatch
        }
    }

    private data class ResolvedTemplateAndVersion(
        val templateId: String,
        val templateVersionId: String,
        val templateVersionNumber: Long,
        val parsedConfig: com.nizamkhadijah.laundrymanagement.domain.model.ReceiptTemplateConfig
    )

    private enum class ReceiptAccessPolicy {
        ISSUE_ORDER_RECEIPT,
        ISSUE_PAYMENT_RECEIPT,
        OWNER_ONLY_RECEIPT_HISTORY
    }

    private enum class AuthFailureReason {
        INVALID_SESSION,
        ACTOR_NOT_AUTHORIZED,
        PERMISSION_DENIED,
        TENANT_MISMATCH
    }

    private sealed interface UserAuthSyncResult {
        data class Authorized(
            val business: BusinessEntity,
            val actorId: String,
            val actorRole: UserRole,
            val actorDisplayName: String,
            val deviceId: String?
        ) : UserAuthSyncResult

        data class Denied(val reason: AuthFailureReason) : UserAuthSyncResult
    }

    companion object {
        private const val CONFIRMED_PAYMENT_STATUS = "CONFIRMED"
        private const val RECEIPT_DEFAULT_PREFIX = "RCP"
        private const val RECEIPT_DEFAULT_PADDING_LENGTH = 6
    }
}
