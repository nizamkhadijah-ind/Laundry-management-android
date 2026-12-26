package com.nizamkhadijah.laundrymanagement.data.local.dao

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import com.nizamkhadijah.laundrymanagement.data.local.entity.OwnerFundingTransactionEntity
import com.nizamkhadijah.laundrymanagement.data.repository.DomainDFinanceDaoWriteAccess
import com.nizamkhadijah.laundrymanagement.data.repository.FinanceDaoWriteGuard

/**
 * Room DAO for D22 `owner_funding_transactions`.
 */
@Dao
abstract class OwnerFundingDao {

    @Insert(onConflict = OnConflictStrategy.ABORT)
    protected abstract fun insertRawSync(entity: OwnerFundingTransactionEntity)

    @Query(
        """
        UPDATE owner_funding_transactions
        SET transaction_status = 'POSTED',
            approved_by_user_id = :approvedByUserId,
            approved_at = :approvedAt
        WHERE business_id = :businessId
          AND id = :transactionId
          AND transaction_status IN ('PENDING', 'APPROVED')
        """
    )
    protected abstract fun markPostedRawSync(
        businessId: String,
        transactionId: String,
        approvedByUserId: String,
        approvedAt: Long
    ): Int

    @Query(
        """
        UPDATE owner_funding_transactions
        SET transaction_status = 'REJECTED',
            approved_by_user_id = :approvedByUserId,
            approved_at = :approvedAt
        WHERE business_id = :businessId
          AND id = :transactionId
          AND transaction_status IN ('PENDING', 'APPROVED')
        """
    )
    protected abstract fun markRejectedRawSync(
        businessId: String,
        transactionId: String,
        approvedByUserId: String,
        approvedAt: Long
    ): Int

    @RepositoryOnlyFinanceDaoWrite
    @OptIn(RepositoryOnlyFinanceDaoWrite::class)
    internal fun insertSync(access: DomainDFinanceDaoWriteAccess, entity: OwnerFundingTransactionEntity) {
        check(FinanceDaoWriteGuard.isAuthorized(access)) { "Unauthorized call to OwnerFundingDao.insertSync." }
        insertRawSync(entity)
    }

    @RepositoryOnlyFinanceDaoWrite
    @OptIn(RepositoryOnlyFinanceDaoWrite::class)
    internal fun markPostedSync(
        access: DomainDFinanceDaoWriteAccess,
        businessId: String,
        transactionId: String,
        approvedByUserId: String,
        approvedAt: Long
    ): Int {
        check(FinanceDaoWriteGuard.isAuthorized(access)) { "Unauthorized call to OwnerFundingDao.markPostedSync." }
        return markPostedRawSync(businessId, transactionId, approvedByUserId, approvedAt)
    }

    @RepositoryOnlyFinanceDaoWrite
    @OptIn(RepositoryOnlyFinanceDaoWrite::class)
    internal fun markRejectedSync(
        access: DomainDFinanceDaoWriteAccess,
        businessId: String,
        transactionId: String,
        approvedByUserId: String,
        approvedAt: Long
    ): Int {
        check(FinanceDaoWriteGuard.isAuthorized(access)) { "Unauthorized call to OwnerFundingDao.markRejectedSync." }
        return markRejectedRawSync(businessId, transactionId, approvedByUserId, approvedAt)
    }

    @Query("SELECT * FROM owner_funding_transactions WHERE business_id = :businessId AND id = :transactionId LIMIT 1")
    abstract fun getByIdSync(businessId: String, transactionId: String): OwnerFundingTransactionEntity?

    @Query(
        """
        SELECT * FROM owner_funding_transactions
        WHERE business_id = :businessId
          AND idempotency_key = :idempotencyKey
        LIMIT 1
        """
    )
    abstract fun getByIdempotencyKeySync(
        businessId: String,
        idempotencyKey: String
    ): OwnerFundingTransactionEntity?

    @Query(
        """
        SELECT COALESCE(SUM(amount), 0)
        FROM owner_funding_transactions
        WHERE business_id = :businessId
          AND owner_user_id = :ownerUserId
          AND owner_transaction_type = :type
          AND transaction_status = 'POSTED'
        """
    )
    abstract fun sumPostedByOwnerAndTypeSync(
        businessId: String,
        ownerUserId: String,
        type: String
    ): Long

    @Query(
        """
        SELECT * FROM owner_funding_transactions
        WHERE business_id = :businessId
        ORDER BY transaction_date DESC, created_at DESC, id DESC
        LIMIT :limit OFFSET :offset
        """
    )
    abstract fun listByBusinessSync(
        businessId: String,
        limit: Int = 100,
        offset: Int = 0
    ): List<OwnerFundingTransactionEntity>
}
