package com.nizamkhadijah.laundrymanagement.data.repository

import com.nizamkhadijah.laundrymanagement.data.local.dao.AccountTransactionDao
import com.nizamkhadijah.laundrymanagement.data.local.dao.FinancialAccountDao
import com.nizamkhadijah.laundrymanagement.data.local.dao.FinancialTransactionDao
import com.nizamkhadijah.laundrymanagement.data.local.dao.OrderDao
import com.nizamkhadijah.laundrymanagement.data.local.dao.PaymentCreditAllocationDao
import com.nizamkhadijah.laundrymanagement.data.local.dao.PaymentDao
import com.nizamkhadijah.laundrymanagement.data.local.dao.PaymentDepositAllocationDao
import com.nizamkhadijah.laundrymanagement.data.local.dao.PaymentOrderAllocationDao
import com.nizamkhadijah.laundrymanagement.data.local.dao.PaymentSettlementDao
import com.nizamkhadijah.laundrymanagement.data.local.dao.RepositoryOnlyDomainDOrderPaymentStatusWrite
import com.nizamkhadijah.laundrymanagement.data.local.dao.RepositoryOnlyPaymentDaoWrite
import com.nizamkhadijah.laundrymanagement.data.local.entity.AccountTransactionEntity
import com.nizamkhadijah.laundrymanagement.data.local.entity.CustomerCreditTransactionEntity
import com.nizamkhadijah.laundrymanagement.data.local.entity.CustomerDepositTransactionEntity
import com.nizamkhadijah.laundrymanagement.data.local.entity.FinancialTransactionEntity
import com.nizamkhadijah.laundrymanagement.data.local.entity.PaymentCreditAllocationEntity
import com.nizamkhadijah.laundrymanagement.data.local.entity.PaymentDepositAllocationEntity
import com.nizamkhadijah.laundrymanagement.data.local.entity.PaymentEntity
import com.nizamkhadijah.laundrymanagement.data.local.entity.PaymentOrderAllocationEntity
import com.nizamkhadijah.laundrymanagement.domain.order.OrderStatus
import com.nizamkhadijah.laundrymanagement.domain.order.PaymentStatus
import com.nizamkhadijah.laundrymanagement.domain.payment.PaymentAuthFailureReason
import com.nizamkhadijah.laundrymanagement.domain.payment.PaymentAuthorizationActor
import com.nizamkhadijah.laundrymanagement.domain.payment.PaymentMutationResult
import com.nizamkhadijah.laundrymanagement.domain.payment.PaymentPayerType

internal class PaymentPostingAbortException(
    val failureResult: PaymentMutationResult<Nothing>
) : RuntimeException("Payment transaction aborted")

/**
 * Coordinates the strict trigger-compliant write order inside a single Room transaction:
 * D7 (`financial_transactions` POSTED) -> D8 (`account_transactions` IN) ->
 * Allocations (D4 / D16+D5 / D19+D6) -> D3 `PENDING -> CONFIRMED` ->
 * DEC-149 `orders.payment_status` recalculation -> D3A `OPEN -> COMPLETED` when eligible.
 */
@OptIn(RepositoryOnlyPaymentDaoWrite::class, RepositoryOnlyDomainDOrderPaymentStatusWrite::class)
internal class PaymentPostingCoordinator(
    private val writeAccess: DomainDPaymentDaoWriteAccess,
    private val orderPaymentStatusWriteAccess: DomainDOrderPaymentStatusWriteAccess,
    private val orderDao: OrderDao,
    private val financialAccountDao: FinancialAccountDao,
    private val paymentSettlementDao: PaymentSettlementDao,
    private val paymentDao: PaymentDao,
    private val paymentOrderAllocationDao: PaymentOrderAllocationDao,
    private val paymentDepositAllocationDao: PaymentDepositAllocationDao,
    private val paymentCreditAllocationDao: PaymentCreditAllocationDao,
    private val financialTransactionDao: FinancialTransactionDao,
    private val accountTransactionDao: AccountTransactionDao,
    private val uuidGenerator: () -> String,
    private val failureInjectionHook: PaymentWriteFailureInjectionHook,
    private val additionalOrderPaidAmount: (businessId: String, orderId: String) -> Long = { _, _ -> 0L },
    private val onOrderReceivableSync: (businessId: String, orderId: String, nowUtc: Long) -> Unit = { _, _, _ -> }
) {
    fun validateAllocationTargetsSync(
        businessId: String,
        allocations: ValidatedAllocations
    ): PaymentMutationResult<Nothing>? {
        allocations.orderAllocations.forEach { item ->
            val order = paymentDao.getOrderByIdInBusinessSync(businessId, item.orderId)
                ?: return PaymentMutationResult.NotFound(
                    entityType = "order",
                    entityId = item.orderId,
                    message = "Pesanan tidak ditemukan pada bisnis ini."
                )
            if (order.orderStatus == OrderStatus.CANCELLED.name) {
                return PaymentMutationResult.NotEligible(
                    reason = "ORDER_CANCELLED",
                    message = "Pesanan yang sudah dibatalkan tidak dapat menerima alokasi pembayaran."
                )
            }
            val activeReserved = paymentOrderAllocationDao.sumActiveReservedForOrderSync(businessId, order.id)
            val paidRefunds = paymentOrderAllocationDao.sumPaidRefundsForOrderSync(businessId, order.id)
            val collectibleCeiling = order.grandTotal + paidRefunds
            if (activeReserved + item.allocatedAmount > collectibleCeiling) {
                return PaymentMutationResult.ValidationFailure(
                    field = "allocations.order_allocations",
                    message = "Total alokasi melebihi nilai tagihan pesanan yang dapat ditagih."
                )
            }
        }

        allocations.depositAllocations.forEach { item ->
            val deposit = paymentDepositAllocationDao.getDepositByIdInBusinessSync(businessId, item.depositId)
                ?: return PaymentMutationResult.NotFound(
                    entityType = "customer_deposit",
                    entityId = item.depositId,
                    message = "Akun deposit pelanggan tidak ditemukan pada bisnis ini."
                )
            if (deposit.status != ACTIVE_STATUS) {
                return PaymentMutationResult.NotEligible(
                    reason = "DEPOSIT_INACTIVE",
                    message = "Akun deposit pelanggan tidak berstatus ACTIVE."
                )
            }
        }

        allocations.creditAllocations.forEach { item ->
            val credit = paymentCreditAllocationDao.getCreditByIdInBusinessSync(businessId, item.creditId)
                ?: return PaymentMutationResult.NotFound(
                    entityType = "customer_credit",
                    entityId = item.creditId,
                    message = "Akun kredit pelanggan tidak ditemukan pada bisnis ini."
                )
            if (credit.status != ACTIVE_STATUS) {
                return PaymentMutationResult.NotEligible(
                    reason = "CREDIT_INACTIVE",
                    message = "Akun kredit pelanggan tidak berstatus ACTIVE."
                )
            }
        }

        return null
    }

    fun postAndConfirmPaymentSync(
        actor: PaymentAuthorizationActor,
        payment: PaymentEntity,
        allocations: ValidatedAllocations,
        financialTransactionIdempotencyKey: String,
        ownerApprovalReasonForCrossPayer: String?,
        nowUtcMillis: Long
    ) {
        if (allocations.isEmpty) {
            throw PaymentPostingAbortException(
                PaymentMutationResult.ValidationFailure(
                    field = "allocations",
                    message = "Pembayaran yang dikonfirmasi wajib memiliki minimal satu alokasi."
                )
            )
        }
        if (allocations.totalAmount != payment.netReceivedAmount) {
            throw PaymentPostingAbortException(
                PaymentMutationResult.ValidationFailure(
                    field = "allocations",
                    message = "Total nominal alokasi harus sama dengan nominal bersih pembayaran."
                )
            )
        }

        val targetFailure = validateAllocationTargetsSync(payment.businessId, allocations)
        if (targetFailure != null) {
            throw PaymentPostingAbortException(targetFailure)
        }

        // Cross-payer approval reason requires ACTIVE OWNER
        val trimmedApprovalReason = ownerApprovalReasonForCrossPayer?.trim()?.takeIf { it.isNotEmpty() }
        if (trimmedApprovalReason != null && actor !is PaymentAuthorizationActor.Owner) {
            throw PaymentPostingAbortException(
                PaymentMutationResult.AuthorizationFailure(
                    reason = PaymentAuthFailureReason.OWNER_ONLY_REQUIRED,
                    message = "Persetujuan alokasi lintas pembayar hanya boleh dilakukan oleh Owner aktif."
                )
            )
        }

        val ftId = requireUuid("financial_transaction")
        val ftEntity = FinancialTransactionEntity(
            id = ftId,
            businessId = payment.businessId,
            transactionType = TX_TYPE_PAYMENT,
            paymentId = payment.id,
            amount = payment.netReceivedAmount,
            direction = DIRECTION_IN,
            status = FT_STATUS_POSTED,
            idempotencyKey = financialTransactionIdempotencyKey,
            createdAt = nowUtcMillis
        )
        financialTransactionDao.insertSync(writeAccess, ftEntity)
        failureInjectionHook.onCheckpoint(PaymentWriteCheckpoint.AFTER_D7_INSERT)

        val account = financialAccountDao.getByIdInBusinessSync(payment.businessId, payment.financialAccountId)
            ?: throw PaymentPostingAbortException(
                PaymentMutationResult.NotFound(
                    entityType = "financial_account",
                    entityId = payment.financialAccountId,
                    message = "Akun keuangan tidak ditemukan."
                )
            )
        val deltaBefore = financialAccountDao.computePostedLedgerDeltaSync(payment.businessId, account.id)
        val computedBalanceAfter = account.openingBalance + deltaBefore + payment.netReceivedAmount

        val atEntity = AccountTransactionEntity(
            id = requireUuid("account_transaction"),
            businessId = payment.businessId,
            financialTransactionId = ftId,
            financialAccountId = payment.financialAccountId,
            direction = DIRECTION_IN,
            amount = payment.netReceivedAmount,
            balanceAfter = computedBalanceAfter,
            createdAt = nowUtcMillis
        )
        accountTransactionDao.insertSync(writeAccess, atEntity)
        failureInjectionHook.onCheckpoint(PaymentWriteCheckpoint.AFTER_D8_INSERT)

        val confirmedOrderIds = linkedSetOf<String>()

        allocations.orderAllocations.forEach { orderAllocInput ->
            val order = paymentDao.getOrderByIdInBusinessSync(payment.businessId, orderAllocInput.orderId)
                ?: throw PaymentPostingAbortException(
                    PaymentMutationResult.NotFound(
                        entityType = "order",
                        entityId = orderAllocInput.orderId,
                        message = "Pesanan tidak ditemukan."
                    )
                )
            val isSameCustomer = payment.payerType == PaymentPayerType.CUSTOMER.name &&
                payment.payerCustomerId != null &&
                payment.payerCustomerId == order.customerId

            val allocId = requireUuid("payment_order_allocation")
            val entity = PaymentOrderAllocationEntity(
                id = allocId,
                businessId = payment.businessId,
                paymentId = payment.id,
                orderId = order.id,
                allocatedAmount = orderAllocInput.allocatedAmount,
                allocationStatus = if (isSameCustomer) ALLOC_CONFIRMED else ALLOC_PENDING,
                approvalRequired = if (isSameCustomer) 0 else 1,
                requestedByUserId = actor.userId,
                approvedByUserId = null,
                approvedAt = null,
                approvalReason = null,
                reversalReason = null,
                createdAt = nowUtcMillis
            )
            paymentOrderAllocationDao.insertSync(writeAccess, entity)

            if (isSameCustomer) {
                confirmedOrderIds += order.id
            } else if (actor is PaymentAuthorizationActor.Owner && trimmedApprovalReason != null) {
                val updatedRows = paymentOrderAllocationDao.approveOrRejectPendingSync(
                    access = writeAccess,
                    businessId = payment.businessId,
                    allocationId = allocId,
                    newStatus = ALLOC_CONFIRMED,
                    approvedByUserId = actor.userId,
                    approvedAt = nowUtcMillis,
                    approvalReason = trimmedApprovalReason
                )
                if (updatedRows != 1) {
                    throw PaymentPostingAbortException(
                        PaymentMutationResult.LifecycleRejected("Gagal menyetujui alokasi lintas pembayar.")
                    )
                }
                confirmedOrderIds += order.id
            }
        }

        allocations.depositAllocations.forEach { depAllocInput ->
            val txId = requireUuid("customer_deposit_transaction")
            val txEntity = CustomerDepositTransactionEntity(
                id = txId,
                businessId = payment.businessId,
                depositId = depAllocInput.depositId,
                transactionType = TOP_UP_TYPE,
                direction = DIRECTION_IN,
                amount = depAllocInput.allocatedAmount,
                sourcePaymentId = payment.id,
                settlementId = payment.settlementId,
                createdByUserId = actor.userId,
                createdAt = nowUtcMillis
            )
            paymentDepositAllocationDao.insertDepositTransactionSync(writeAccess, txEntity)

            val allocEntity = PaymentDepositAllocationEntity(
                id = requireUuid("payment_deposit_allocation"),
                businessId = payment.businessId,
                paymentId = payment.id,
                depositTransactionId = txId,
                allocatedAmount = depAllocInput.allocatedAmount,
                createdAt = nowUtcMillis
            )
            paymentDepositAllocationDao.insertAllocationSync(writeAccess, allocEntity)
        }

        allocations.creditAllocations.forEach { credAllocInput ->
            val txId = requireUuid("customer_credit_transaction")
            val txEntity = CustomerCreditTransactionEntity(
                id = txId,
                businessId = payment.businessId,
                creditId = credAllocInput.creditId,
                transactionType = TOP_UP_TYPE,
                direction = DIRECTION_IN,
                amount = credAllocInput.allocatedAmount,
                sourcePaymentId = payment.id,
                settlementId = payment.settlementId,
                createdByUserId = actor.userId,
                createdAt = nowUtcMillis
            )
            paymentCreditAllocationDao.insertCreditTransactionSync(writeAccess, txEntity)

            val allocEntity = PaymentCreditAllocationEntity(
                id = requireUuid("payment_credit_allocation"),
                businessId = payment.businessId,
                paymentId = payment.id,
                creditTransactionId = txId,
                allocatedAmount = credAllocInput.allocatedAmount,
                createdAt = nowUtcMillis
            )
            paymentCreditAllocationDao.insertAllocationSync(writeAccess, allocEntity)
        }

        failureInjectionHook.onCheckpoint(PaymentWriteCheckpoint.AFTER_ALLOCATION_INSERT)

        val confirmedRows = paymentDao.markConfirmedSync(
            access = writeAccess,
            businessId = payment.businessId,
            paymentId = payment.id,
            confirmedByUserId = actor.userId,
            confirmedAt = nowUtcMillis
        )
        if (confirmedRows != 1) {
            throw PaymentPostingAbortException(
                PaymentMutationResult.LifecycleRejected("Gagal mengonfirmasi status pembayaran.")
            )
        }
        failureInjectionHook.onCheckpoint(PaymentWriteCheckpoint.AFTER_PAYMENT_CONFIRM)

        confirmedOrderIds.forEach { orderId ->
            recalculateOrderPaymentStatusSync(
                businessId = payment.businessId,
                orderId = orderId,
                updatedAtUtcMillis = nowUtcMillis
            )
        }
    }

    fun recalculateOrderPaymentStatusSync(
        businessId: String,
        orderId: String,
        updatedAtUtcMillis: Long
    ) {
        val order = paymentDao.getOrderByIdInBusinessSync(businessId, orderId) ?: return
        val netPaid = paymentOrderAllocationDao.computeNetPaidForOrderSync(businessId, orderId) +
            additionalOrderPaidAmount(businessId, orderId)
        val newStatus = when {
            netPaid <= 0L -> PaymentStatus.UNPAID
            netPaid >= order.grandTotal -> PaymentStatus.PAID
            else -> PaymentStatus.PARTIAL
        }
        if (order.paymentStatus != newStatus.name || order.updatedAt < updatedAtUtcMillis) {
            val effectiveUpdatedAt = maxOf(order.updatedAt, updatedAtUtcMillis)
            orderDao.updateOrderPaymentStatusSync(
                access = orderPaymentStatusWriteAccess,
                businessId = businessId,
                orderId = orderId,
                paymentStatus = newStatus,
                updatedAt = effectiveUpdatedAt
            )
        }
        onOrderReceivableSync(businessId, orderId, updatedAtUtcMillis)
    }

    fun tryCompleteSettlementIfEligibleSync(
        businessId: String,
        settlementId: String,
        completedByUserId: String,
        completedAtUtcMillis: Long
    ): Boolean {
        val settlement = paymentSettlementDao.getByIdInBusinessSync(businessId, settlementId) ?: return false
        if (settlement.settlementStatus != SETTLEMENT_OPEN) return false

        val pendingPayments = paymentDao.countPendingInSettlementSync(businessId, settlementId)
        if (pendingPayments > 0) return false

        val confirmedPaymentsCount = paymentDao.countConfirmedInSettlementSync(businessId, settlementId)
        val hasPostedDepositUsage = paymentDepositAllocationDao.countPaymentOutInSettlementSync(businessId, settlementId) > 0
        val hasPostedCreditUsage = paymentCreditAllocationDao.countPaymentOutInSettlementSync(businessId, settlementId) > 0
        if (confirmedPaymentsCount == 0 && !hasPostedDepositUsage && !hasPostedCreditUsage) {
            return false
        }

        val pendingD4Count = paymentOrderAllocationDao.countPendingOnConfirmedPaymentsInSettlementSync(businessId, settlementId)
        if (pendingD4Count > 0) return false

        val allPayments = paymentDao.listBySettlementSync(businessId, settlementId)
        val allConfirmedFullyAllocated = allPayments
            .filter { it.paymentStatus == PAYMENT_CONFIRMED }
            .all { p ->
                val d4Sum = paymentOrderAllocationDao.sumActiveAllocatedForPaymentSync(businessId, p.id)
                val d5Sum = paymentDepositAllocationDao.sumAllocatedForPaymentSync(businessId, p.id)
                val d6Sum = paymentCreditAllocationDao.sumAllocatedForPaymentSync(businessId, p.id)
                p.netReceivedAmount == (d4Sum + d5Sum + d6Sum)
            }
        if (!allConfirmedFullyAllocated) return false

        failureInjectionHook.onCheckpoint(PaymentWriteCheckpoint.BEFORE_SETTLEMENT_COMPLETE)
        val updated = paymentSettlementDao.markCompletedSync(
            access = writeAccess,
            businessId = businessId,
            settlementId = settlementId,
            completedByUserId = completedByUserId,
            completedAt = completedAtUtcMillis
        )
        return updated == 1
    }

    private fun requireUuid(label: String): String {
        val id = uuidGenerator()
        if (id.isBlank()) {
            throw PaymentPostingAbortException(
                PaymentMutationResult.DatabaseFailure("Gagal menghasilkan identitas unik untuk $label.")
            )
        }
        return id
    }

    companion object {
        private const val ACTIVE_STATUS = "ACTIVE"
        private const val TX_TYPE_PAYMENT = "PAYMENT"
        private const val TOP_UP_TYPE = "TOP_UP"
        private const val DIRECTION_IN = "IN"
        private const val FT_STATUS_POSTED = "POSTED"
        private const val ALLOC_PENDING = "PENDING"
        private const val ALLOC_CONFIRMED = "CONFIRMED"
        private const val SETTLEMENT_OPEN = "OPEN"
        private const val PAYMENT_CONFIRMED = "CONFIRMED"
    }
}
