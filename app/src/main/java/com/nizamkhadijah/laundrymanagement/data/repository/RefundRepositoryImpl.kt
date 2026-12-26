package com.nizamkhadijah.laundrymanagement.data.repository

import com.nizamkhadijah.laundrymanagement.data.local.dao.RepositoryOnlyFinanceDaoWrite
import com.nizamkhadijah.laundrymanagement.data.local.database.AppDatabase
import com.nizamkhadijah.laundrymanagement.data.local.database.DatabaseOperationCoordinator
import com.nizamkhadijah.laundrymanagement.data.local.entity.AccountTransactionEntity
import com.nizamkhadijah.laundrymanagement.data.local.entity.FinancialTransactionEntity
import com.nizamkhadijah.laundrymanagement.data.local.entity.RefundEntity
import com.nizamkhadijah.laundrymanagement.domain.finance.FinanceActor
import com.nizamkhadijah.laundrymanagement.domain.finance.FinanceMutationResult
import com.nizamkhadijah.laundrymanagement.domain.finance.FinanceReadResult
import com.nizamkhadijah.laundrymanagement.domain.finance.ProcessRefundDecisionInput
import com.nizamkhadijah.laundrymanagement.domain.finance.RefundRepository
import com.nizamkhadijah.laundrymanagement.domain.finance.RefundStatus
import com.nizamkhadijah.laundrymanagement.domain.finance.RefundSummary
import com.nizamkhadijah.laundrymanagement.domain.finance.RequestRefundInput
import com.nizamkhadijah.laundrymanagement.domain.model.AuditAction
import com.nizamkhadijah.laundrymanagement.domain.model.AuditEntityType
import com.nizamkhadijah.laundrymanagement.domain.model.DocumentType
import com.nizamkhadijah.laundrymanagement.domain.numbering.DocumentNumberSequenceAllocator
import com.nizamkhadijah.laundrymanagement.domain.security.ProcessAuthSessionStore
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers

/**
 * Room-backed D12 `refunds` repository enforcing M5 permission contract and exact trigger order:
 * - Request (`REQUESTED`): `PAYMENT_REFUND_REQUEST` or `OWNER`.
 * - Approve / Reject / Pay: ACTIVE `OWNER` only.
 * - Pay: insert D7 (`REFUND`, `OUT`, `POSTED`) -> insert D8 (`OUT`) -> update D12 -> `PAID` ->
 *   recalculate `orders.payment_status` & sync D13 receivable.
 */
@OptIn(RepositoryOnlyFinanceDaoWrite::class)
class RefundRepositoryImpl(
    private val database: AppDatabase,
    sessionStore: ProcessAuthSessionStore,
    documentNumberSequenceAllocator: DocumentNumberSequenceAllocator,
    databaseOperationCoordinator: DatabaseOperationCoordinator,
    ioDispatcher: CoroutineDispatcher = Dispatchers.IO,
    utcTimeProvider: () -> Long = { System.currentTimeMillis() }
) : RefundRepository {

    private val refundDao = database.refundDao()
    private val paymentDao = database.paymentDao()
    private val paymentOrderAllocationDao = database.paymentOrderAllocationDao()
    private val paymentMethodDao = database.paymentMethodDao()
    private val financialAccountDao = database.financialAccountDao()
    private val financeLedgerDao = database.financeLedgerDao()
    private val access = FinanceDaoWriteGuard.access

    private val exec = FinanceExecutionHelper(
        database = database,
        sessionStore = sessionStore,
        coordinator = databaseOperationCoordinator,
        authSupport = FinanceAuthorizationSupport(
            businessDao = database.businessDao(),
            userDao = database.userDao(),
            userPermissionDao = database.userPermissionDao(),
            userSessionDao = database.userSessionDao()
        ),
        auditLogDao = database.auditLogDao(),
        allocator = documentNumberSequenceAllocator,
        ioDispatcher = ioDispatcher,
        clock = utcTimeProvider
    )

    override suspend fun listRefunds(
        statusFilter: RefundStatus?,
        requestedBusinessId: String?,
        limit: Int,
        offset: Int
    ): FinanceReadResult<List<RefundSummary>> = exec.executeRead(
        requestedBusinessId = requestedBusinessId,
        policy = FinanceAccessPolicy.AUTHENTICATED_MEMBER
    ) { actor ->
        val rows = refundDao.listByBusinessSync(actor.businessId, statusFilter?.name, limit.coerceIn(1, 200), offset.coerceAtLeast(0))
        FinanceReadResult.Success(rows.map { it.toSummarySync(actor.businessId) })
    }

    override suspend fun listRefundsForOrder(
        orderId: String,
        requestedBusinessId: String?
    ): FinanceReadResult<List<RefundSummary>> = exec.executeRead(
        requestedBusinessId = requestedBusinessId,
        policy = FinanceAccessPolicy.AUTHENTICATED_MEMBER
    ) { actor ->
        val trimmedOrderId = orderId.trim()
        if (trimmedOrderId.isEmpty()) {
            return@executeRead FinanceReadResult.ValidationFailure("order_id", "ID pesanan wajib diisi.")
        }
        val rows = refundDao.listByOrderSync(actor.businessId, trimmedOrderId)
        FinanceReadResult.Success(rows.map { it.toSummarySync(actor.businessId) })
    }

    override suspend fun requestRefund(input: RequestRefundInput): FinanceMutationResult<RefundSummary> {
        val paymentId = input.paymentId.trim()
        val orderId = input.orderId?.trim()?.takeIf { it.isNotEmpty() }
        val methodId = input.refundMethodId.trim()
        val accountId = input.refundAccountId.trim()
        val reason = input.reason.trim()
        if (paymentId.isEmpty()) return FinanceMutationResult.ValidationFailure("payment_id", "ID pembayaran wajib diisi.")
        if (input.refundAmount <= 0L) return FinanceMutationResult.ValidationFailure("refund_amount", "Nominal refund harus lebih dari nol.")
        if (methodId.isEmpty()) return FinanceMutationResult.ValidationFailure("refund_method_id", "Metode refund wajib dipilih.")
        if (accountId.isEmpty()) return FinanceMutationResult.ValidationFailure("refund_account_id", "Akun refund wajib dipilih.")
        if (reason.isEmpty()) return FinanceMutationResult.ValidationFailure("reason", "Alasan refund wajib diisi.")

        return exec.executeMutation(
            requestedBusinessId = input.businessId,
            policy = FinanceAccessPolicy.REFUND_REQUEST_OR_OWNER
        ) { actor, nowUtc, _ ->
            val payment = paymentDao.getByIdInBusinessSync(actor.businessId, paymentId)
                ?: return@executeMutation FinanceMutationResult.NotFound("payment", paymentId, "Pembayaran tidak ditemukan.")
            if (payment.paymentStatus != STATUS_CONFIRMED) {
                return@executeMutation FinanceMutationResult.NotEligible(
                    "PAYMENT_NOT_CONFIRMED",
                    "Hanya pembayaran berstatus CONFIRMED yang dapat diajukan refund."
                )
            }
            val method = paymentMethodDao.getByIdInBusinessSync(actor.businessId, methodId)
                ?: return@executeMutation FinanceMutationResult.NotFound("payment_method", methodId, "Metode refund tidak ditemukan.")
            if (method.status != STATUS_ACTIVE) {
                return@executeMutation FinanceMutationResult.NotEligible("METHOD_INACTIVE", "Metode refund tidak aktif.")
            }
            val account = financialAccountDao.getByIdInBusinessSync(actor.businessId, accountId)
                ?: return@executeMutation FinanceMutationResult.NotFound("financial_account", accountId, "Akun refund tidak ditemukan.")
            if (account.status != STATUS_ACTIVE) {
                return@executeMutation FinanceMutationResult.NotEligible("ACCOUNT_INACTIVE", "Akun refund tidak aktif.")
            }

            // Trigger rule: if payment has D4 order allocations, order_id is REQUIRED and must match D4.
            val paymentAllocations = paymentOrderAllocationDao.listByPaymentSync(actor.businessId, paymentId)
            if (paymentAllocations.isNotEmpty()) {
                if (orderId == null) {
                    return@executeMutation FinanceMutationResult.ValidationFailure(
                        "order_id",
                        "Pesanan wajib dipilih untuk refund pembayaran yang dialokasikan ke pesanan."
                    )
                }
                val matchingAlloc = paymentAllocations.firstOrNull { it.orderId == orderId }
                    ?: return@executeMutation FinanceMutationResult.NotEligible(
                        "ORDER_NOT_ALLOCATED",
                        "Pesanan yang dipilih tidak termasuk dalam alokasi pembayaran ini."
                    )
                val committedForOrder = refundDao.sumCommittedByPaymentAndOrderSync(actor.businessId, paymentId, orderId)
                if (committedForOrder + input.refundAmount > matchingAlloc.allocatedAmount) {
                    return@executeMutation FinanceMutationResult.ValidationFailure(
                        "refund_amount",
                        "Nominal refund melebihi sisa alokasi pesanan (sisa: ${matchingAlloc.allocatedAmount - committedForOrder})."
                    )
                }
            } else if (orderId != null) {
                return@executeMutation FinanceMutationResult.NotEligible(
                    "NO_ORDER_ALLOCATION",
                    "Pembayaran ini tidak memiliki alokasi pesanan."
                )
            }

            val committedTotal = refundDao.sumCommittedByPaymentSync(actor.businessId, paymentId)
            if (committedTotal + input.refundAmount > payment.netReceivedAmount) {
                return@executeMutation FinanceMutationResult.ValidationFailure(
                    "refund_amount",
                    "Nominal refund melebihi sisa pembayaran bersih (sisa: ${payment.netReceivedAmount - committedTotal})."
                )
            }

            val refundNumber = exec.allocateDocNumberSync(actor.businessId, DocumentType.REFUND, "RFD", nowUtc)
            val entity = RefundEntity(
                id = exec.nextId(),
                businessId = actor.businessId,
                refundNumber = refundNumber,
                paymentId = paymentId,
                orderId = orderId,
                refundAmount = input.refundAmount,
                refundMethodId = methodId,
                refundAccountId = accountId,
                reason = reason,
                refundStatus = RefundStatus.REQUESTED.name,
                requestedByUserId = actor.userId,
                approvedByUserId = null,
                paidAt = null,
                createdAt = nowUtc
            )
            refundDao.insertSync(access, entity)
            exec.writeAuditSync(
                actor = actor,
                action = AuditAction.REFUND_REQUESTED,
                entityType = AuditEntityType.REFUND,
                entityId = entity.id,
                afterFields = mapOf(
                    "refund_number" to entity.refundNumber,
                    "payment_id" to entity.paymentId,
                    "order_id" to entity.orderId,
                    "refund_amount" to entity.refundAmount,
                    "refund_method_id" to entity.refundMethodId,
                    "refund_account_id" to entity.refundAccountId,
                    "refund_status" to entity.refundStatus
                ),
                reason = reason,
                nowUtc = nowUtc
            )
            FinanceMutationResult.Success(entity.toSummarySync(actor.businessId))
        }
    }

    override suspend fun approveRefund(input: ProcessRefundDecisionInput): FinanceMutationResult<RefundSummary> =
        exec.executeMutation(input.businessId, FinanceAccessPolicy.OWNER_ONLY) { actor, nowUtc, _ ->
            val refundId = input.refundId.trim()
            val existing = refundDao.getByIdInBusinessSync(actor.businessId, refundId)
                ?: return@executeMutation FinanceMutationResult.NotFound("refund", refundId, "Refund tidak ditemukan.")
            if (existing.refundStatus == RefundStatus.APPROVED.name) {
                return@executeMutation FinanceMutationResult.Success(existing.toSummarySync(actor.businessId), replayed = true)
            }
            if (existing.refundStatus != RefundStatus.REQUESTED.name) {
                return@executeMutation FinanceMutationResult.NotEligible(
                    "INVALID_STATUS",
                    "Hanya refund REQUESTED yang dapat disetujui."
                )
            }
            val updated = refundDao.markApprovedSync(access, actor.businessId, existing.id, actor.userId)
            if (updated != 1) return@executeMutation FinanceMutationResult.LifecycleRejected("Gagal menyetujui refund.")
            val reloaded = refundDao.getByIdInBusinessSync(actor.businessId, existing.id)!!
            exec.writeAuditSync(
                actor = actor,
                action = AuditAction.REFUND_APPROVED,
                entityType = AuditEntityType.REFUND,
                entityId = reloaded.id,
                afterFields = mapOf(
                    "refund_number" to reloaded.refundNumber,
                    "refund_status" to reloaded.refundStatus,
                    "refund_amount" to reloaded.refundAmount
                ),
                reason = input.reason,
                nowUtc = nowUtc
            )
            FinanceMutationResult.Success(reloaded.toSummarySync(actor.businessId))
        }

    override suspend fun rejectRefund(input: ProcessRefundDecisionInput): FinanceMutationResult<RefundSummary> =
        exec.executeMutation(input.businessId, FinanceAccessPolicy.OWNER_ONLY) { actor, nowUtc, _ ->
            val refundId = input.refundId.trim()
            val existing = refundDao.getByIdInBusinessSync(actor.businessId, refundId)
                ?: return@executeMutation FinanceMutationResult.NotFound("refund", refundId, "Refund tidak ditemukan.")
            if (existing.refundStatus == RefundStatus.REJECTED.name) {
                return@executeMutation FinanceMutationResult.Success(existing.toSummarySync(actor.businessId), replayed = true)
            }
            if (existing.refundStatus != RefundStatus.REQUESTED.name && existing.refundStatus != RefundStatus.APPROVED.name) {
                return@executeMutation FinanceMutationResult.NotEligible(
                    "INVALID_STATUS",
                    "Refund berstatus ${existing.refundStatus} tidak dapat ditolak."
                )
            }
            val updated = refundDao.markRejectedSync(access, actor.businessId, existing.id, actor.userId)
            if (updated != 1) return@executeMutation FinanceMutationResult.LifecycleRejected("Gagal menolak refund.")
            val reloaded = refundDao.getByIdInBusinessSync(actor.businessId, existing.id)!!
            exec.writeAuditSync(
                actor = actor,
                action = AuditAction.REFUND_REJECTED,
                entityType = AuditEntityType.REFUND,
                entityId = reloaded.id,
                afterFields = mapOf(
                    "refund_number" to reloaded.refundNumber,
                    "refund_status" to reloaded.refundStatus,
                    "refund_amount" to reloaded.refundAmount
                ),
                reason = input.reason,
                nowUtc = nowUtc
            )
            FinanceMutationResult.Success(reloaded.toSummarySync(actor.businessId))
        }

    override suspend fun payRefund(input: ProcessRefundDecisionInput): FinanceMutationResult<RefundSummary> =
        exec.executeMutation(input.businessId, FinanceAccessPolicy.OWNER_ONLY) { actor, nowUtc, _ ->
            val refundId = input.refundId.trim()
            val existing = refundDao.getByIdInBusinessSync(actor.businessId, refundId)
                ?: return@executeMutation FinanceMutationResult.NotFound("refund", refundId, "Refund tidak ditemukan.")
            if (existing.refundStatus == RefundStatus.PAID.name) {
                return@executeMutation FinanceMutationResult.Success(existing.toSummarySync(actor.businessId), replayed = true)
            }
            if (existing.refundStatus != RefundStatus.APPROVED.name) {
                return@executeMutation FinanceMutationResult.NotEligible(
                    "INVALID_STATUS",
                    "Hanya refund berstatus APPROVED yang dapat dibayarkan."
                )
            }
            val account = financialAccountDao.getByIdInBusinessSync(actor.businessId, existing.refundAccountId)
                ?: return@executeMutation FinanceMutationResult.NotFound("financial_account", existing.refundAccountId, "Akun refund tidak ditemukan.")

            // Step 1: Insert D7 financial_transactions (REFUND, OUT, POSTED)
            val ftId = exec.nextId()
            financeLedgerDao.insertFinancialTransactionSync(
                access = access,
                entity = FinancialTransactionEntity(
                    id = ftId,
                    businessId = actor.businessId,
                    transactionType = "REFUND",
                    refundId = existing.id,
                    amount = existing.refundAmount,
                    direction = "OUT",
                    status = "POSTED",
                    idempotencyKey = "ft-refund:${existing.id}",
                    createdAt = nowUtc
                )
            )
            // Step 2: Insert D8 account_transactions (OUT)
            val deltaBefore = financeLedgerDao.computePostedDeltaForAccountSync(actor.businessId, account.id)
            financeLedgerDao.insertAccountTransactionSync(
                access = access,
                entity = AccountTransactionEntity(
                    id = exec.nextId(),
                    businessId = actor.businessId,
                    financialTransactionId = ftId,
                    financialAccountId = account.id,
                    direction = "OUT",
                    amount = existing.refundAmount,
                    balanceAfter = account.openingBalance + deltaBefore - existing.refundAmount,
                    createdAt = nowUtc
                )
            )
            // Step 3: Transition D12 APPROVED -> PAID
            val updated = refundDao.markPaidSync(access, actor.businessId, existing.id, actor.userId, nowUtc)
            if (updated != 1) {
                throw FinanceMutationAbortException(FinanceMutationResult.LifecycleRejected("Gagal menandai refund sebagai PAID."))
            }
            // Step 4: Recalculate order payment_status & sync D13 receivable if linked to an order
            existing.orderId?.let { linkedOrderId ->
                PaymentRepositoryImpl.recalculateOrderPaymentStatusAndReceivableSync(
                    database = database,
                    businessId = actor.businessId,
                    orderId = linkedOrderId,
                    updatedAtUtc = nowUtc
                )
            }
            val reloaded = refundDao.getByIdInBusinessSync(actor.businessId, existing.id)!!
            exec.writeAuditSync(
                actor = actor,
                action = AuditAction.REFUND_PAID,
                entityType = AuditEntityType.REFUND,
                entityId = reloaded.id,
                afterFields = mapOf(
                    "refund_number" to reloaded.refundNumber,
                    "payment_id" to reloaded.paymentId,
                    "order_id" to reloaded.orderId,
                    "refund_amount" to reloaded.refundAmount,
                    "refund_account_id" to reloaded.refundAccountId,
                    "refund_status" to reloaded.refundStatus,
                    "financial_transaction_id" to ftId
                ),
                reason = input.reason,
                correlationId = ftId,
                nowUtc = nowUtc
            )
            FinanceMutationResult.Success(reloaded.toSummarySync(actor.businessId))
        }

    private fun RefundEntity.toSummarySync(businessId: String): RefundSummary {
        val paymentNumber = paymentDao.getByIdInBusinessSync(businessId, paymentId)?.paymentNumber
        val orderNumber = orderId?.let { paymentDao.getOrderByIdInBusinessSync(businessId, it)?.orderNumber }
        val methodName = paymentMethodDao.getByIdInBusinessSync(businessId, refundMethodId)?.methodName.orEmpty()
        val accountName = financialAccountDao.getByIdInBusinessSync(businessId, refundAccountId)?.accountName.orEmpty()
        return RefundSummary(
            id = id,
            businessId = businessId,
            refundNumber = refundNumber,
            paymentId = paymentId,
            paymentNumber = paymentNumber,
            orderId = orderId,
            orderNumber = orderNumber,
            refundAmount = refundAmount,
            refundMethodId = refundMethodId,
            refundMethodName = methodName,
            refundAccountId = refundAccountId,
            refundAccountName = accountName,
            reason = reason,
            refundStatus = RefundStatus.fromStorage(refundStatus),
            requestedByUserId = requestedByUserId,
            approvedByUserId = approvedByUserId,
            paidAt = paidAt,
            createdAt = createdAt
        )
    }

    companion object {
        private const val STATUS_CONFIRMED = "CONFIRMED"
        private const val STATUS_ACTIVE = "ACTIVE"
    }
}
