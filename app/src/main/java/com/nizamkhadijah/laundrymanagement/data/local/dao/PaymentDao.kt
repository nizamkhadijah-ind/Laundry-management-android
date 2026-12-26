package com.nizamkhadijah.laundrymanagement.data.local.dao

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import com.nizamkhadijah.laundrymanagement.data.local.entity.CustomerEntity
import com.nizamkhadijah.laundrymanagement.data.local.entity.OrderEntity
import com.nizamkhadijah.laundrymanagement.data.local.entity.PaymentEntity
import com.nizamkhadijah.laundrymanagement.data.repository.DomainDPaymentDaoWriteAccess
import com.nizamkhadijah.laundrymanagement.data.repository.PaymentRepositoryImpl

/**
 * Room DAO for D3 `payments` and tenant-scoped payer/order prerequisite lookups.
 *
 * Raw `@Insert` and narrow status transitions (`PENDING -> CONFIRMED` / `PENDING -> REJECTED`)
 * require both `@OptIn(RepositoryOnlyPaymentDaoWrite::class)` and [DomainDPaymentDaoWriteAccess].
 */
@Dao
abstract class PaymentDao {

    @Insert(onConflict = OnConflictStrategy.ABORT)
    protected abstract fun insertRawSync(entity: PaymentEntity)

    @Query(
        """
        UPDATE payments
        SET payment_status = 'CONFIRMED',
            confirmed_by_user_id = :confirmedByUserId,
            confirmed_at = :confirmedAt
        WHERE business_id = :businessId
          AND id = :paymentId
          AND payment_status = 'PENDING'
        """
    )
    protected abstract fun markConfirmedRawSync(
        businessId: String,
        paymentId: String,
        confirmedByUserId: String,
        confirmedAt: Long
    ): Int

    @Query(
        """
        UPDATE payments
        SET payment_status = 'REJECTED',
            confirmed_by_user_id = NULL,
            confirmed_at = NULL
        WHERE business_id = :businessId
          AND id = :paymentId
          AND payment_status = 'PENDING'
        """
    )
    protected abstract fun markRejectedRawSync(
        businessId: String,
        paymentId: String
    ): Int

    @Query(
        """
        UPDATE payments
        SET payment_status = 'REVERSED'
        WHERE business_id = :businessId
          AND id = :paymentId
          AND payment_status = 'CONFIRMED'
        """
    )
    protected abstract fun markReversedRawSync(
        businessId: String,
        paymentId: String
    ): Int

    @RepositoryOnlyPaymentDaoWrite
    @OptIn(RepositoryOnlyPaymentDaoWrite::class)
    internal fun insertSync(
        access: DomainDPaymentDaoWriteAccess,
        entity: PaymentEntity
    ) {
        check(PaymentRepositoryImpl.isAuthorizedWriteAccess(access)) {
            "Unauthorized direct call to PaymentDao.insertSync."
        }
        insertRawSync(entity)
    }

    @RepositoryOnlyPaymentDaoWrite
    @OptIn(RepositoryOnlyPaymentDaoWrite::class)
    internal fun markConfirmedSync(
        access: DomainDPaymentDaoWriteAccess,
        businessId: String,
        paymentId: String,
        confirmedByUserId: String,
        confirmedAt: Long
    ): Int {
        check(PaymentRepositoryImpl.isAuthorizedWriteAccess(access)) {
            "Unauthorized direct call to PaymentDao.markConfirmedSync."
        }
        return markConfirmedRawSync(
            businessId = businessId,
            paymentId = paymentId,
            confirmedByUserId = confirmedByUserId,
            confirmedAt = confirmedAt
        )
    }

    @RepositoryOnlyPaymentDaoWrite
    @OptIn(RepositoryOnlyPaymentDaoWrite::class)
    internal fun markRejectedSync(
        access: DomainDPaymentDaoWriteAccess,
        businessId: String,
        paymentId: String
    ): Int {
        check(PaymentRepositoryImpl.isAuthorizedWriteAccess(access)) {
            "Unauthorized direct call to PaymentDao.markRejectedSync."
        }
        return markRejectedRawSync(
            businessId = businessId,
            paymentId = paymentId
        )
    }

    @RepositoryOnlyPaymentDaoWrite
    @OptIn(RepositoryOnlyPaymentDaoWrite::class)
    internal fun markReversedSync(
        access: DomainDPaymentDaoWriteAccess,
        businessId: String,
        paymentId: String
    ): Int {
        check(PaymentRepositoryImpl.isAuthorizedWriteAccess(access)) {
            "Unauthorized direct call to PaymentDao.markReversedSync."
        }
        return markReversedRawSync(
            businessId = businessId,
            paymentId = paymentId
        )
    }

    @Query(
        """
        SELECT * FROM payments
        WHERE business_id = :businessId
          AND id = :paymentId
        LIMIT 1
        """
    )
    abstract fun getByIdInBusinessSync(
        businessId: String,
        paymentId: String
    ): PaymentEntity?

    @Query(
        """
        SELECT * FROM payments
        WHERE business_id = :businessId
          AND idempotency_key = :idempotencyKey
        LIMIT 1
        """
    )
    abstract fun getByIdempotencyKeySync(
        businessId: String,
        idempotencyKey: String
    ): PaymentEntity?

    @Query(
        """
        SELECT * FROM payments
        WHERE business_id = :businessId
          AND payment_number = :paymentNumber
        LIMIT 1
        """
    )
    abstract fun getByPaymentNumberSync(
        businessId: String,
        paymentNumber: String
    ): PaymentEntity?

    @Query(
        """
        SELECT * FROM payments
        WHERE business_id = :businessId
          AND settlement_id = :settlementId
        ORDER BY received_at ASC, payment_number ASC, id ASC
        """
    )
    abstract fun listBySettlementSync(
        businessId: String,
        settlementId: String
    ): List<PaymentEntity>

    @Query(
        """
        SELECT COUNT(*) FROM payments
        WHERE business_id = :businessId
          AND settlement_id = :settlementId
          AND payment_status = 'PENDING'
        """
    )
    abstract fun countPendingInSettlementSync(
        businessId: String,
        settlementId: String
    ): Int

    @Query(
        """
        SELECT COUNT(*) FROM payments
        WHERE business_id = :businessId
          AND settlement_id = :settlementId
          AND payment_status = 'CONFIRMED'
        """
    )
    abstract fun countConfirmedInSettlementSync(
        businessId: String,
        settlementId: String
    ): Int

    @Query(
        """
        SELECT * FROM payments
        WHERE business_id = :businessId
        ORDER BY received_at DESC, id DESC
        LIMIT :limit OFFSET :offset
        """
    )
    abstract fun listPaginatedHistorySync(
        businessId: String,
        limit: Int,
        offset: Int
    ): List<PaymentEntity>

    @Query(
        """
        SELECT * FROM payments
        WHERE business_id = :businessId
          AND payment_status = :paymentStatus
        ORDER BY received_at DESC, id DESC
        LIMIT :limit OFFSET :offset
        """
    )
    abstract fun listPaginatedHistoryByStatusSync(
        businessId: String,
        paymentStatus: String,
        limit: Int,
        offset: Int
    ): List<PaymentEntity>

    @Query(
        """
        SELECT * FROM payments
        WHERE business_id = :businessId
          AND payment_status = 'PENDING'
          AND (:afterId = '' OR id > :afterId)
        ORDER BY id ASC
        LIMIT :limit
        """
    )
    abstract fun listPendingAfterIdSync(
        businessId: String,
        afterId: String,
        limit: Int
    ): List<PaymentEntity>

    @Query(
        """
        SELECT COUNT(*) FROM payments
        WHERE business_id = :businessId
        """
    )
    abstract fun countByBusinessSync(businessId: String): Int

    @Query(
        """
        SELECT COUNT(*) FROM payments
        WHERE business_id = :businessId
          AND payment_status = :paymentStatus
        """
    )
    abstract fun countByBusinessAndStatusSync(
        businessId: String,
        paymentStatus: String
    ): Int

    @Query(
        """
        SELECT COALESCE(SUM(net_received_amount), 0) FROM payments
        WHERE business_id = :businessId
          AND payment_status = 'CONFIRMED'
          AND confirmed_at IS NOT NULL
          AND confirmed_at >= :startUtcMillis
          AND confirmed_at < :endUtcMillis
        """
    )
    abstract fun sumConfirmedNetReceivedInRangeSync(
        businessId: String,
        startUtcMillis: Long,
        endUtcMillis: Long
    ): Long

    @Query(
        """
        SELECT * FROM customers
        WHERE business_id = :businessId
          AND id = :customerId
        LIMIT 1
        """
    )
    abstract fun getCustomerByIdInBusinessSync(
        businessId: String,
        customerId: String
    ): CustomerEntity?

    @Query(
        """
        SELECT * FROM orders
        WHERE business_id = :businessId
          AND id = :orderId
        LIMIT 1
        """
    )
    abstract fun getOrderByIdInBusinessSync(
        businessId: String,
        orderId: String
    ): OrderEntity?
}
