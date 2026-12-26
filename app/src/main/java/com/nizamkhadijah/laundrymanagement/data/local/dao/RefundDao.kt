package com.nizamkhadijah.laundrymanagement.data.local.dao

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import com.nizamkhadijah.laundrymanagement.data.local.entity.RefundEntity
import com.nizamkhadijah.laundrymanagement.data.repository.DomainDFinanceDaoWriteAccess
import com.nizamkhadijah.laundrymanagement.data.repository.FinanceDaoWriteGuard

/**
 * Room DAO for D12 `refunds` with strict state transition guards:
 * `REQUESTED -> APPROVED/REJECTED`, `APPROVED -> PAID/REJECTED`.
 */
@Dao
abstract class RefundDao {

    @Insert(onConflict = OnConflictStrategy.ABORT)
    protected abstract fun insertRawSync(entity: RefundEntity)

    @Query(
        """
        UPDATE refunds
        SET refund_status = 'APPROVED',
            approved_by_user_id = :approvedByUserId
        WHERE business_id = :businessId
          AND id = :refundId
          AND refund_status = 'REQUESTED'
        """
    )
    protected abstract fun markApprovedRawSync(
        businessId: String,
        refundId: String,
        approvedByUserId: String
    ): Int

    @Query(
        """
        UPDATE refunds
        SET refund_status = 'REJECTED',
            approved_by_user_id = :approvedByUserId
        WHERE business_id = :businessId
          AND id = :refundId
          AND refund_status IN ('REQUESTED', 'APPROVED')
        """
    )
    protected abstract fun markRejectedRawSync(
        businessId: String,
        refundId: String,
        approvedByUserId: String
    ): Int

    @Query(
        """
        UPDATE refunds
        SET refund_status = 'PAID',
            approved_by_user_id = :approvedByUserId,
            paid_at = :paidAt
        WHERE business_id = :businessId
          AND id = :refundId
          AND refund_status = 'APPROVED'
        """
    )
    protected abstract fun markPaidRawSync(
        businessId: String,
        refundId: String,
        approvedByUserId: String,
        paidAt: Long
    ): Int

    @RepositoryOnlyFinanceDaoWrite
    @OptIn(RepositoryOnlyFinanceDaoWrite::class)
    internal fun insertSync(access: DomainDFinanceDaoWriteAccess, entity: RefundEntity) {
        check(FinanceDaoWriteGuard.isAuthorized(access)) { "Unauthorized call to RefundDao.insertSync." }
        insertRawSync(entity)
    }

    @RepositoryOnlyFinanceDaoWrite
    @OptIn(RepositoryOnlyFinanceDaoWrite::class)
    internal fun markApprovedSync(
        access: DomainDFinanceDaoWriteAccess,
        businessId: String,
        refundId: String,
        approvedByUserId: String
    ): Int {
        check(FinanceDaoWriteGuard.isAuthorized(access)) { "Unauthorized call to RefundDao.markApprovedSync." }
        return markApprovedRawSync(businessId, refundId, approvedByUserId)
    }

    @RepositoryOnlyFinanceDaoWrite
    @OptIn(RepositoryOnlyFinanceDaoWrite::class)
    internal fun markRejectedSync(
        access: DomainDFinanceDaoWriteAccess,
        businessId: String,
        refundId: String,
        approvedByUserId: String
    ): Int {
        check(FinanceDaoWriteGuard.isAuthorized(access)) { "Unauthorized call to RefundDao.markRejectedSync." }
        return markRejectedRawSync(businessId, refundId, approvedByUserId)
    }

    @RepositoryOnlyFinanceDaoWrite
    @OptIn(RepositoryOnlyFinanceDaoWrite::class)
    internal fun markPaidSync(
        access: DomainDFinanceDaoWriteAccess,
        businessId: String,
        refundId: String,
        approvedByUserId: String,
        paidAt: Long
    ): Int {
        check(FinanceDaoWriteGuard.isAuthorized(access)) { "Unauthorized call to RefundDao.markPaidSync." }
        return markPaidRawSync(businessId, refundId, approvedByUserId, paidAt)
    }

    @Query("SELECT * FROM refunds WHERE business_id = :businessId AND id = :refundId LIMIT 1")
    abstract fun getByIdInBusinessSync(businessId: String, refundId: String): RefundEntity?

    @Query(
        """
        SELECT * FROM refunds
        WHERE business_id = :businessId
          AND (:statusFilter IS NULL OR refund_status = :statusFilter)
        ORDER BY created_at DESC, id DESC
        LIMIT :limit OFFSET :offset
        """
    )
    abstract fun listByBusinessSync(
        businessId: String,
        statusFilter: String? = null,
        limit: Int = 100,
        offset: Int = 0
    ): List<RefundEntity>

    @Query(
        """
        SELECT * FROM refunds
        WHERE business_id = :businessId
          AND order_id = :orderId
        ORDER BY created_at DESC, id DESC
        """
    )
    abstract fun listByOrderSync(businessId: String, orderId: String): List<RefundEntity>

    @Query(
        """
        SELECT * FROM refunds
        WHERE business_id = :businessId
          AND payment_id = :paymentId
        ORDER BY created_at DESC, id DESC
        """
    )
    abstract fun listByPaymentSync(businessId: String, paymentId: String): List<RefundEntity>

    @Query(
        """
        SELECT COALESCE(SUM(refund_amount), 0) FROM refunds
        WHERE business_id = :businessId
          AND payment_id = :paymentId
          AND refund_status = 'PAID'
        """
    )
    abstract fun sumPaidByPaymentSync(businessId: String, paymentId: String): Long

    @Query(
        """
        SELECT COALESCE(SUM(refund_amount), 0) FROM refunds
        WHERE business_id = :businessId
          AND payment_id = :paymentId
          AND refund_status IN ('REQUESTED', 'APPROVED', 'PAID')
        """
    )
    abstract fun sumCommittedByPaymentSync(businessId: String, paymentId: String): Long

    @Query(
        """
        SELECT COALESCE(SUM(refund_amount), 0) FROM refunds
        WHERE business_id = :businessId
          AND payment_id = :paymentId
          AND order_id = :orderId
          AND refund_status IN ('REQUESTED', 'APPROVED', 'PAID')
        """
    )
    abstract fun sumCommittedByPaymentAndOrderSync(
        businessId: String,
        paymentId: String,
        orderId: String
    ): Long

    @Query(
        """
        SELECT COUNT(*) FROM refunds
        WHERE business_id = :businessId
          AND payment_id = :paymentId
          AND refund_status = 'PAID'
        """
    )
    abstract fun countPaidByPaymentSync(businessId: String, paymentId: String): Int

    @Query(
        """
        SELECT COUNT(*) FROM refunds
        WHERE business_id = :businessId
          AND refund_status IN ('REQUESTED', 'APPROVED')
        """
    )
    abstract fun countOpenByBusinessSync(businessId: String): Int
}
