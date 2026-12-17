package com.nizamkhadijah.laundrymanagement.data.local.dao

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import com.nizamkhadijah.laundrymanagement.data.local.entity.PaymentSettlementEntity
import com.nizamkhadijah.laundrymanagement.data.repository.DomainDPaymentDaoWriteAccess
import com.nizamkhadijah.laundrymanagement.data.repository.PaymentRepositoryImpl

/**
 * Room DAO for D3A `payment_settlements`.
 *
 * Only guarded inserts (`OPEN`) and trigger-permitted transitions (`OPEN -> COMPLETED` or
 * `OPEN -> CANCELLED`) are exposed. Delete is omitted by design.
 */
@Dao
abstract class PaymentSettlementDao {

    @Insert(onConflict = OnConflictStrategy.ABORT)
    protected abstract fun insertRawSync(entity: PaymentSettlementEntity)

    @Query(
        """
        UPDATE payment_settlements
        SET settlement_status = 'COMPLETED',
            completed_by_user_id = :completedByUserId,
            completed_at = :completedAt
        WHERE business_id = :businessId
          AND id = :settlementId
          AND settlement_status = 'OPEN'
        """
    )
    protected abstract fun markCompletedRawSync(
        businessId: String,
        settlementId: String,
        completedByUserId: String,
        completedAt: Long
    ): Int

    @Query(
        """
        UPDATE payment_settlements
        SET settlement_status = 'CANCELLED',
            completed_by_user_id = NULL,
            completed_at = NULL
        WHERE business_id = :businessId
          AND id = :settlementId
          AND settlement_status = 'OPEN'
        """
    )
    protected abstract fun markCancelledRawSync(
        businessId: String,
        settlementId: String
    ): Int

    @RepositoryOnlyPaymentDaoWrite
    @OptIn(RepositoryOnlyPaymentDaoWrite::class)
    internal fun insertSync(
        access: DomainDPaymentDaoWriteAccess,
        entity: PaymentSettlementEntity
    ) {
        check(PaymentRepositoryImpl.isAuthorizedWriteAccess(access)) {
            "Unauthorized direct call to PaymentSettlementDao.insertSync."
        }
        insertRawSync(entity)
    }

    @RepositoryOnlyPaymentDaoWrite
    @OptIn(RepositoryOnlyPaymentDaoWrite::class)
    internal fun markCompletedSync(
        access: DomainDPaymentDaoWriteAccess,
        businessId: String,
        settlementId: String,
        completedByUserId: String,
        completedAt: Long
    ): Int {
        check(PaymentRepositoryImpl.isAuthorizedWriteAccess(access)) {
            "Unauthorized direct call to PaymentSettlementDao.markCompletedSync."
        }
        return markCompletedRawSync(
            businessId = businessId,
            settlementId = settlementId,
            completedByUserId = completedByUserId,
            completedAt = completedAt
        )
    }

    @RepositoryOnlyPaymentDaoWrite
    @OptIn(RepositoryOnlyPaymentDaoWrite::class)
    internal fun markCancelledSync(
        access: DomainDPaymentDaoWriteAccess,
        businessId: String,
        settlementId: String
    ): Int {
        check(PaymentRepositoryImpl.isAuthorizedWriteAccess(access)) {
            "Unauthorized direct call to PaymentSettlementDao.markCancelledSync."
        }
        return markCancelledRawSync(
            businessId = businessId,
            settlementId = settlementId
        )
    }

    @Query(
        """
        SELECT * FROM payment_settlements
        WHERE business_id = :businessId
          AND id = :settlementId
        LIMIT 1
        """
    )
    abstract fun getByIdInBusinessSync(
        businessId: String,
        settlementId: String
    ): PaymentSettlementEntity?

    @Query(
        """
        SELECT * FROM payment_settlements
        WHERE business_id = :businessId
          AND idempotency_key = :idempotencyKey
        LIMIT 1
        """
    )
    abstract fun getByIdempotencyKeySync(
        businessId: String,
        idempotencyKey: String
    ): PaymentSettlementEntity?

    @Query(
        """
        SELECT * FROM payment_settlements
        WHERE business_id = :businessId
          AND settlement_number = :settlementNumber
        LIMIT 1
        """
    )
    abstract fun getBySettlementNumberSync(
        businessId: String,
        settlementNumber: String
    ): PaymentSettlementEntity?

    @Query(
        """
        SELECT * FROM payment_settlements
        WHERE business_id = :businessId
        ORDER BY created_at DESC, id DESC
        LIMIT :limit OFFSET :offset
        """
    )
    abstract fun listPaginatedByBusinessSync(
        businessId: String,
        limit: Int,
        offset: Int
    ): List<PaymentSettlementEntity>

    @Query(
        """
        SELECT COUNT(*) FROM payment_settlements
        WHERE business_id = :businessId
        """
    )
    abstract fun countByBusinessSync(businessId: String): Int
}
