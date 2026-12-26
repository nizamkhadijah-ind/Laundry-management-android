package com.nizamkhadijah.laundrymanagement.data.local.dao

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import com.nizamkhadijah.laundrymanagement.data.local.entity.AccountTransferEntity
import com.nizamkhadijah.laundrymanagement.data.repository.DomainDFinanceDaoWriteAccess
import com.nizamkhadijah.laundrymanagement.data.repository.FinanceDaoWriteGuard

/**
 * Room DAO for D21 `account_transfers`.
 */
@Dao
abstract class AccountTransferDao {

    @Insert(onConflict = OnConflictStrategy.ABORT)
    protected abstract fun insertRawSync(entity: AccountTransferEntity)

    @Query(
        """
        UPDATE account_transfers
        SET transfer_status = 'COMPLETED',
            completed_at = :completedAt
        WHERE business_id = :businessId
          AND id = :transferId
          AND transfer_status = 'PENDING'
        """
    )
    protected abstract fun markCompletedRawSync(
        businessId: String,
        transferId: String,
        completedAt: Long
    ): Int

    @Query(
        """
        UPDATE account_transfers
        SET transfer_status = 'CANCELLED'
        WHERE business_id = :businessId
          AND id = :transferId
          AND transfer_status = 'PENDING'
        """
    )
    protected abstract fun markCancelledRawSync(businessId: String, transferId: String): Int

    @RepositoryOnlyFinanceDaoWrite
    @OptIn(RepositoryOnlyFinanceDaoWrite::class)
    internal fun insertSync(access: DomainDFinanceDaoWriteAccess, entity: AccountTransferEntity) {
        check(FinanceDaoWriteGuard.isAuthorized(access)) { "Unauthorized call to AccountTransferDao.insertSync." }
        insertRawSync(entity)
    }

    @RepositoryOnlyFinanceDaoWrite
    @OptIn(RepositoryOnlyFinanceDaoWrite::class)
    internal fun markCompletedSync(
        access: DomainDFinanceDaoWriteAccess,
        businessId: String,
        transferId: String,
        completedAt: Long
    ): Int {
        check(FinanceDaoWriteGuard.isAuthorized(access)) { "Unauthorized call to AccountTransferDao.markCompletedSync." }
        return markCompletedRawSync(businessId, transferId, completedAt)
    }

    @RepositoryOnlyFinanceDaoWrite
    @OptIn(RepositoryOnlyFinanceDaoWrite::class)
    internal fun markCancelledSync(
        access: DomainDFinanceDaoWriteAccess,
        businessId: String,
        transferId: String
    ): Int {
        check(FinanceDaoWriteGuard.isAuthorized(access)) { "Unauthorized call to AccountTransferDao.markCancelledSync." }
        return markCancelledRawSync(businessId, transferId)
    }

    @Query("SELECT * FROM account_transfers WHERE business_id = :businessId AND id = :transferId LIMIT 1")
    abstract fun getByIdSync(businessId: String, transferId: String): AccountTransferEntity?

    @Query(
        """
        SELECT * FROM account_transfers
        WHERE business_id = :businessId
          AND idempotency_key = :idempotencyKey
        LIMIT 1
        """
    )
    abstract fun getByIdempotencyKeySync(businessId: String, idempotencyKey: String): AccountTransferEntity?

    @Query(
        """
        SELECT * FROM account_transfers
        WHERE business_id = :businessId
        ORDER BY created_at DESC, id DESC
        LIMIT :limit OFFSET :offset
        """
    )
    abstract fun listByBusinessSync(
        businessId: String,
        limit: Int = 100,
        offset: Int = 0
    ): List<AccountTransferEntity>
}
