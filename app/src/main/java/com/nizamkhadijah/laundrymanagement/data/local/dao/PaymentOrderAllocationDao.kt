package com.nizamkhadijah.laundrymanagement.data.local.dao

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import com.nizamkhadijah.laundrymanagement.data.local.entity.PaymentOrderAllocationEntity
import com.nizamkhadijah.laundrymanagement.data.repository.DomainDPaymentDaoWriteAccess
import com.nizamkhadijah.laundrymanagement.data.repository.PaymentRepositoryImpl

/**
 * Room DAO for D4 `payment_order_allocations` and net-paid aggregation queries.
 */
@Dao
abstract class PaymentOrderAllocationDao {

    @Insert(onConflict = OnConflictStrategy.ABORT)
    protected abstract fun insertRawSync(entity: PaymentOrderAllocationEntity)

    @Query(
        """
        UPDATE payment_order_allocations
        SET allocation_status = :newStatus,
            approved_by_user_id = :approvedByUserId,
            approved_at = :approvedAt,
            approval_reason = :approvalReason
        WHERE business_id = :businessId
          AND id = :allocationId
          AND allocation_status = 'PENDING'
        """
    )
    protected abstract fun updatePendingApprovalRawSync(
        businessId: String,
        allocationId: String,
        newStatus: String,
        approvedByUserId: String,
        approvedAt: Long,
        approvalReason: String
    ): Int

    @Query(
        """
        UPDATE payment_order_allocations
        SET allocation_status = 'REVERSED',
            reversal_reason = :reversalReason
        WHERE business_id = :businessId
          AND id = :allocationId
          AND allocation_status IN ('PENDING', 'CONFIRMED')
        """
    )
    protected abstract fun markReversedRawSync(
        businessId: String,
        allocationId: String,
        reversalReason: String
    ): Int

    @RepositoryOnlyPaymentDaoWrite
    @OptIn(RepositoryOnlyPaymentDaoWrite::class)
    internal fun insertSync(
        access: DomainDPaymentDaoWriteAccess,
        entity: PaymentOrderAllocationEntity
    ) {
        check(PaymentRepositoryImpl.isAuthorizedWriteAccess(access)) {
            "Unauthorized direct call to PaymentOrderAllocationDao.insertSync."
        }
        insertRawSync(entity)
    }

    @RepositoryOnlyPaymentDaoWrite
    @OptIn(RepositoryOnlyPaymentDaoWrite::class)
    internal fun approveOrRejectPendingSync(
        access: DomainDPaymentDaoWriteAccess,
        businessId: String,
        allocationId: String,
        newStatus: String,
        approvedByUserId: String,
        approvedAt: Long,
        approvalReason: String
    ): Int {
        check(PaymentRepositoryImpl.isAuthorizedWriteAccess(access)) {
            "Unauthorized direct call to PaymentOrderAllocationDao.approveOrRejectPendingSync."
        }
        require(newStatus == "CONFIRMED" || newStatus == "REJECTED") {
            "Invalid D4 pending transition target: $newStatus"
        }
        return updatePendingApprovalRawSync(
            businessId = businessId,
            allocationId = allocationId,
            newStatus = newStatus,
            approvedByUserId = approvedByUserId,
            approvedAt = approvedAt,
            approvalReason = approvalReason
        )
    }

    @RepositoryOnlyPaymentDaoWrite
    @OptIn(RepositoryOnlyPaymentDaoWrite::class)
    internal fun markReversedSync(
        access: DomainDPaymentDaoWriteAccess,
        businessId: String,
        allocationId: String,
        reversalReason: String
    ): Int {
        check(PaymentRepositoryImpl.isAuthorizedWriteAccess(access)) {
            "Unauthorized direct call to PaymentOrderAllocationDao.markReversedSync."
        }
        require(reversalReason.isNotBlank()) {
            "Reversal reason must not be blank"
        }
        return markReversedRawSync(
            businessId = businessId,
            allocationId = allocationId,
            reversalReason = reversalReason.trim()
        )
    }

    @Query(
        """
        SELECT * FROM payment_order_allocations
        WHERE business_id = :businessId
          AND allocation_status = 'PENDING'
          AND approval_required = 1
        ORDER BY created_at DESC, id DESC
        LIMIT :limit
        """
    )
    abstract fun listPendingApprovalByBusinessSync(
        businessId: String,
        limit: Int = 100
    ): List<PaymentOrderAllocationEntity>

    @Query(
        """
        SELECT * FROM payment_order_allocations
        WHERE business_id = :businessId
          AND id = :allocationId
        LIMIT 1
        """
    )
    abstract fun getByIdInBusinessSync(
        businessId: String,
        allocationId: String
    ): PaymentOrderAllocationEntity?

    @Query(
        """
        SELECT * FROM payment_order_allocations
        WHERE business_id = :businessId
          AND payment_id = :paymentId
          AND order_id = :orderId
        LIMIT 1
        """
    )
    abstract fun getByPaymentAndOrderSync(
        businessId: String,
        paymentId: String,
        orderId: String
    ): PaymentOrderAllocationEntity?

    @Query(
        """
        SELECT * FROM payment_order_allocations
        WHERE business_id = :businessId
          AND payment_id = :paymentId
        ORDER BY created_at ASC, id ASC
        """
    )
    abstract fun listByPaymentSync(
        businessId: String,
        paymentId: String
    ): List<PaymentOrderAllocationEntity>

    @Query(
        """
        SELECT * FROM payment_order_allocations
        WHERE business_id = :businessId
          AND order_id = :orderId
        ORDER BY created_at ASC, id ASC
        """
    )
    abstract fun listByOrderSync(
        businessId: String,
        orderId: String
    ): List<PaymentOrderAllocationEntity>

    @Query(
        """
        SELECT COUNT(*) FROM payment_order_allocations a
        INNER JOIN payments p
            ON p.business_id = a.business_id
           AND p.id = a.payment_id
        WHERE p.business_id = :businessId
          AND p.settlement_id = :settlementId
          AND p.payment_status = 'CONFIRMED'
          AND a.allocation_status = 'PENDING'
        """
    )
    abstract fun countPendingOnConfirmedPaymentsInSettlementSync(
        businessId: String,
        settlementId: String
    ): Int

    @Query(
        """
        SELECT COALESCE(SUM(allocated_amount), 0)
        FROM payment_order_allocations
        WHERE business_id = :businessId
          AND payment_id = :paymentId
          AND allocation_status IN ('PENDING', 'CONFIRMED')
        """
    )
    abstract fun sumActiveAllocatedForPaymentSync(
        businessId: String,
        paymentId: String
    ): Long

    @Query(
        """
        SELECT COALESCE(SUM(a.allocated_amount), 0)
        FROM payment_order_allocations a
        INNER JOIN payments p
            ON p.business_id = a.business_id
           AND p.id = a.payment_id
        WHERE a.business_id = :businessId
          AND a.order_id = :orderId
          AND a.allocation_status IN ('PENDING', 'CONFIRMED')
          AND p.payment_status IN ('PENDING', 'CONFIRMED')
        """
    )
    abstract fun sumActiveReservedForOrderSync(
        businessId: String,
        orderId: String
    ): Long

    @Query(
        """
        SELECT COALESCE(SUM(refund_amount), 0)
        FROM refunds
        WHERE business_id = :businessId
          AND order_id = :orderId
          AND refund_status = 'PAID'
        """
    )
    abstract fun sumPaidRefundsForOrderSync(
        businessId: String,
        orderId: String
    ): Long

    /**
     * Authoritative DEC-149 net-paid amount for [orderId]:
     * SUM(CONFIRMED D4 allocations whose D3 payment is CONFIRMED)
     * minus SUM(PAID D12 refunds attributed to the order/payment).
     */
    @Query(
        """
        SELECT
            COALESCE((
                SELECT SUM(a.allocated_amount)
                FROM payment_order_allocations a
                INNER JOIN payments p
                    ON p.business_id = a.business_id
                   AND p.id = a.payment_id
                WHERE a.business_id = :businessId
                  AND a.order_id = :orderId
                  AND a.allocation_status = 'CONFIRMED'
                  AND p.payment_status = 'CONFIRMED'
            ), 0)
            - COALESCE((
                SELECT SUM(r.refund_amount)
                FROM refunds r
                INNER JOIN payment_order_allocations a2
                    ON a2.business_id = r.business_id
                   AND a2.payment_id = r.payment_id
                   AND a2.order_id = r.order_id
                WHERE r.business_id = :businessId
                  AND r.order_id = :orderId
                  AND r.refund_status = 'PAID'
            ), 0)
        """
    )
    abstract fun computeNetPaidForOrderSync(
        businessId: String,
        orderId: String
    ): Long
}
