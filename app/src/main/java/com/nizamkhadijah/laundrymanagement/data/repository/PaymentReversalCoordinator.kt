package com.nizamkhadijah.laundrymanagement.data.repository

import com.nizamkhadijah.laundrymanagement.data.local.dao.CustomerCreditDao
import com.nizamkhadijah.laundrymanagement.data.local.dao.CustomerDepositDao
import com.nizamkhadijah.laundrymanagement.data.local.dao.FinancialTransactionDao
import com.nizamkhadijah.laundrymanagement.data.local.dao.PaymentCreditAllocationDao
import com.nizamkhadijah.laundrymanagement.data.local.dao.PaymentDao
import com.nizamkhadijah.laundrymanagement.data.local.dao.PaymentDepositAllocationDao
import com.nizamkhadijah.laundrymanagement.data.local.dao.PaymentOrderAllocationDao
import com.nizamkhadijah.laundrymanagement.data.local.dao.RefundDao
import com.nizamkhadijah.laundrymanagement.data.local.dao.RepositoryOnlyFinanceDaoWrite
import com.nizamkhadijah.laundrymanagement.data.local.dao.RepositoryOnlyPaymentDaoWrite
import com.nizamkhadijah.laundrymanagement.data.local.entity.CustomerCreditTransactionEntity
import com.nizamkhadijah.laundrymanagement.data.local.entity.CustomerDepositTransactionEntity
import com.nizamkhadijah.laundrymanagement.domain.payment.OrderAllocationStatus
import com.nizamkhadijah.laundrymanagement.domain.payment.PaymentAuthorizationActor
import com.nizamkhadijah.laundrymanagement.domain.payment.PaymentMutationResult

internal data class PaymentReversalOutcome(
    val affectedOrderIds: List<String>,
    val reversedDepositCount: Int,
    val reversedCreditCount: Int
)

/**
 * Coordinates strict trigger-compliant reversal of a CONFIRMED D3 payment inside ONE Room transaction:
 * 1. Guard: no PAID D12 refund exists for this payment (`trg_d3_reverse_requires_no_paid_refund`).
 * 2. Guard: deposit/credit balances remain >= top-up amounts being reversed.
 * 3. D7 `financial_transactions`: `POSTED -> REVERSED` FIRST.
 * 4. D4 `payment_order_allocations`: `PENDING/CONFIRMED -> REVERSED` (preserving approval fields).
 * 5. D16/D19 compensating `REVERSAL`/`OUT` rows (leaving D5/D6 immutable).
 * 6. D3 `payments`: `CONFIRMED -> REVERSED`.
 * 7. Recalculate affected orders' `payment_status` + sync D13 receivables.
 */
@OptIn(RepositoryOnlyPaymentDaoWrite::class, RepositoryOnlyFinanceDaoWrite::class)
internal class PaymentReversalCoordinator(
    private val paymentWriteAccess: DomainDPaymentDaoWriteAccess,
    private val paymentDao: PaymentDao,
    private val paymentOrderAllocationDao: PaymentOrderAllocationDao,
    private val paymentDepositAllocationDao: PaymentDepositAllocationDao,
    private val paymentCreditAllocationDao: PaymentCreditAllocationDao,
    private val financialTransactionDao: FinancialTransactionDao,
    private val refundDao: RefundDao,
    private val customerDepositDao: CustomerDepositDao,
    private val customerCreditDao: CustomerCreditDao,
    private val postingCoordinator: PaymentPostingCoordinator,
    private val onOrderReceivableSync: (businessId: String, orderId: String, nowUtc: Long) -> Unit,
    private val uuidGenerator: () -> String
) {
    fun reverseConfirmedPaymentSync(
        actor: PaymentAuthorizationActor.Owner,
        paymentId: String,
        reversalReason: String,
        nowUtcMillis: Long
    ): PaymentReversalOutcome {
        val businessId = actor.businessId
        val payment = paymentDao.getByIdInBusinessSync(businessId, paymentId)
            ?: throw PaymentPostingAbortException(
                PaymentMutationResult.NotFound("payment", paymentId, "Pembayaran tidak ditemukan.")
            )
        if (payment.paymentStatus != STATUS_CONFIRMED) {
            throw PaymentPostingAbortException(
                PaymentMutationResult.NotEligible(
                    "PAYMENT_STATUS_${payment.paymentStatus}",
                    "Hanya pembayaran berstatus CONFIRMED yang dapat dibatalkan (reversal)."
                )
            )
        }
        val paidRefundCount = refundDao.countPaidByPaymentSync(businessId, payment.id)
        if (paidRefundCount > 0) {
            throw PaymentPostingAbortException(
                PaymentMutationResult.NotEligible(
                    "HAS_PAID_REFUND",
                    "Pembayaran tidak dapat di-reversal karena sudah memiliki refund berstatus PAID."
                )
            )
        }

        val depositTopUps = paymentDepositAllocationDao.listTopUpTransactionsByPaymentSync(businessId, payment.id)
            .filter { it.transactionType == TX_TOP_UP && it.direction == DIR_IN }
        val creditTopUps = paymentCreditAllocationDao.listTopUpTransactionsByPaymentSync(businessId, payment.id)
            .filter { it.transactionType == TX_TOP_UP && it.direction == DIR_IN }

        // Pre-validate compensating reversal balances so we fail cleanly before mutating ledger rows.
        val depositDeductions = depositTopUps.groupBy { it.depositId }.mapValues { (_, list) -> list.sumOf { it.amount } }
        depositDeductions.forEach { (depositId, totalToReverse) ->
            val currentBalance = customerDepositDao.computeBalanceSync(businessId, depositId)
            if (currentBalance < totalToReverse) {
                throw PaymentPostingAbortException(
                    PaymentMutationResult.NotEligible(
                        "INSUFFICIENT_DEPOSIT_BALANCE",
                        "Saldo deposit pelanggan tidak mencukupi untuk reversal top-up (tersedia: $currentBalance, dibutuhkan: $totalToReverse)."
                    )
                )
            }
        }
        val creditDeductions = creditTopUps.groupBy { it.creditId }.mapValues { (_, list) -> list.sumOf { it.amount } }
        creditDeductions.forEach { (creditId, totalToReverse) ->
            val currentBalance = customerCreditDao.computeBalanceSync(businessId, creditId)
            if (currentBalance < totalToReverse) {
                throw PaymentPostingAbortException(
                    PaymentMutationResult.NotEligible(
                        "INSUFFICIENT_CREDIT_BALANCE",
                        "Saldo kredit pelanggan tidak mencukupi untuk reversal top-up (tersedia: $currentBalance, dibutuhkan: $totalToReverse)."
                    )
                )
            }
        }

        // Step 1: Reverse D7 financial transaction FIRST.
        val ft = financialTransactionDao.getByPaymentIdSync(businessId, payment.id)
            ?: throw PaymentPostingAbortException(
                PaymentMutationResult.LifecycleRejected("Transaksi buku besar (D7) untuk pembayaran ini tidak ditemukan.")
            )
        if (ft.status == STATUS_POSTED) {
            val updatedFt = financialTransactionDao.markReversedSync(paymentWriteAccess, businessId, ft.id)
            if (updatedFt != 1) {
                throw PaymentPostingAbortException(
                    PaymentMutationResult.LifecycleRejected("Gagal mengubah status transaksi buku besar ke REVERSED.")
                )
            }
        }

        // Step 2: Reverse D4 order allocations (preserving approval fields).
        val affectedOrderIds = linkedSetOf<String>()
        paymentOrderAllocationDao.listByPaymentSync(businessId, payment.id).forEach { alloc ->
            if (alloc.allocationStatus == OrderAllocationStatus.PENDING.name ||
                alloc.allocationStatus == OrderAllocationStatus.CONFIRMED.name
            ) {
                val updatedAlloc = paymentOrderAllocationDao.markReversedSync(
                    access = paymentWriteAccess,
                    businessId = businessId,
                    allocationId = alloc.id,
                    reversalReason = reversalReason
                )
                if (updatedAlloc != 1) {
                    throw PaymentPostingAbortException(
                        PaymentMutationResult.LifecycleRejected("Gagal melakukan reversal alokasi pesanan ${alloc.id}.")
                    )
                }
                affectedOrderIds += alloc.orderId
            }
        }

        // Step 3: Insert compensating D16/D19 REVERSAL/OUT ledger rows (D5/D6 remain immutable).
        val financeAccess = FinanceDaoWriteGuard.access
        var reversedDepositCount = 0
        depositTopUps.forEach { topUp ->
            if (customerDepositDao.countReversalForTransactionSync(businessId, topUp.id) == 0) {
                customerDepositDao.insertTransactionSync(
                    access = financeAccess,
                    entity = CustomerDepositTransactionEntity(
                        id = uuidGenerator(),
                        businessId = businessId,
                        depositId = topUp.depositId,
                        transactionType = TX_REVERSAL,
                        direction = DIR_OUT,
                        amount = topUp.amount,
                        sourcePaymentId = null,
                        sourceOrderId = null,
                        referenceTransactionId = topUp.id,
                        settlementId = null,
                        depositTransferId = null,
                        reason = reversalReason,
                        createdByUserId = actor.userId,
                        createdAt = nowUtcMillis
                    )
                )
                reversedDepositCount++
            }
        }

        var reversedCreditCount = 0
        creditTopUps.forEach { topUp ->
            if (customerCreditDao.countReversalForTransactionSync(businessId, topUp.id) == 0) {
                customerCreditDao.insertTransactionSync(
                    access = financeAccess,
                    entity = CustomerCreditTransactionEntity(
                        id = uuidGenerator(),
                        businessId = businessId,
                        creditId = topUp.creditId,
                        transactionType = TX_REVERSAL,
                        direction = DIR_OUT,
                        amount = topUp.amount,
                        sourcePaymentId = null,
                        sourceOrderId = null,
                        referenceTransactionId = topUp.id,
                        settlementId = null,
                        creditTransferId = null,
                        reason = reversalReason,
                        createdByUserId = actor.userId,
                        createdAt = nowUtcMillis
                    )
                )
                reversedCreditCount++
            }
        }

        // Step 4: Mark D3 payment CONFIRMED -> REVERSED.
        val updatedPayment = paymentDao.markReversedSync(paymentWriteAccess, businessId, payment.id)
        if (updatedPayment != 1) {
            throw PaymentPostingAbortException(
                PaymentMutationResult.LifecycleRejected("Gagal mengubah status pembayaran menjadi REVERSED.")
            )
        }

        // Step 5: Recalculate affected orders' payment_status and sync existing D13 receivables.
        affectedOrderIds.forEach { orderId ->
            postingCoordinator.recalculateOrderPaymentStatusSync(businessId, orderId, nowUtcMillis)
            onOrderReceivableSync(businessId, orderId, nowUtcMillis)
        }

        return PaymentReversalOutcome(
            affectedOrderIds = affectedOrderIds.toList(),
            reversedDepositCount = reversedDepositCount,
            reversedCreditCount = reversedCreditCount
        )
    }

    companion object {
        private const val STATUS_CONFIRMED = "CONFIRMED"
        private const val STATUS_POSTED = "POSTED"
        private const val TX_TOP_UP = "TOP_UP"
        private const val TX_REVERSAL = "REVERSAL"
        private const val DIR_IN = "IN"
        private const val DIR_OUT = "OUT"
    }
}
