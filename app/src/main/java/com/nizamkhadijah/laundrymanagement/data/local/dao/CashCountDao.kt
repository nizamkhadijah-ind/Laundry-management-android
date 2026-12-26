package com.nizamkhadijah.laundrymanagement.data.local.dao

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import com.nizamkhadijah.laundrymanagement.data.local.entity.CashCountEntity
import com.nizamkhadijah.laundrymanagement.data.repository.DomainDFinanceDaoWriteAccess
import com.nizamkhadijah.laundrymanagement.data.repository.FinanceDaoWriteGuard

/**
 * Room DAO for D23 `cash_counts` (PETTY_CASH only per triggers).
 */
@Dao
abstract class CashCountDao {

    @Insert(onConflict = OnConflictStrategy.ABORT)
    protected abstract fun insertRawSync(entity: CashCountEntity)

    @Query(
        """
        UPDATE cash_counts
        SET count_status = 'ADJUSTED',
            approved_by_user_id = :approvedByUserId,
            approved_at = :approvedAt,
            account_adjustment_id = :accountAdjustmentId
        WHERE business_id = :businessId
          AND id = :cashCountId
          AND count_status = 'PENDING_APPROVAL'
        """
    )
    protected abstract fun markAdjustedRawSync(
        businessId: String,
        cashCountId: String,
        approvedByUserId: String,
        approvedAt: Long,
        accountAdjustmentId: String
    ): Int

    @Query(
        """
        UPDATE cash_counts
        SET count_status = 'REJECTED',
            approved_by_user_id = :approvedByUserId,
            approved_at = :approvedAt,
            account_adjustment_id = NULL
        WHERE business_id = :businessId
          AND id = :cashCountId
          AND count_status = 'PENDING_APPROVAL'
        """
    )
    protected abstract fun markRejectedRawSync(
        businessId: String,
        cashCountId: String,
        approvedByUserId: String,
        approvedAt: Long
    ): Int

    @RepositoryOnlyFinanceDaoWrite
    @OptIn(RepositoryOnlyFinanceDaoWrite::class)
    internal fun insertSync(access: DomainDFinanceDaoWriteAccess, entity: CashCountEntity) {
        check(FinanceDaoWriteGuard.isAuthorized(access)) { "Unauthorized call to CashCountDao.insertSync." }
        insertRawSync(entity)
    }

    @RepositoryOnlyFinanceDaoWrite
    @OptIn(RepositoryOnlyFinanceDaoWrite::class)
    internal fun markAdjustedSync(
        access: DomainDFinanceDaoWriteAccess,
        businessId: String,
        cashCountId: String,
        approvedByUserId: String,
        approvedAt: Long,
        accountAdjustmentId: String
    ): Int {
        check(FinanceDaoWriteGuard.isAuthorized(access)) { "Unauthorized call to CashCountDao.markAdjustedSync." }
        return markAdjustedRawSync(businessId, cashCountId, approvedByUserId, approvedAt, accountAdjustmentId)
    }

    @RepositoryOnlyFinanceDaoWrite
    @OptIn(RepositoryOnlyFinanceDaoWrite::class)
    internal fun markRejectedSync(
        access: DomainDFinanceDaoWriteAccess,
        businessId: String,
        cashCountId: String,
        approvedByUserId: String,
        approvedAt: Long
    ): Int {
        check(FinanceDaoWriteGuard.isAuthorized(access)) { "Unauthorized call to CashCountDao.markRejectedSync." }
        return markRejectedRawSync(businessId, cashCountId, approvedByUserId, approvedAt)
    }

    @Query("SELECT * FROM cash_counts WHERE business_id = :businessId AND id = :cashCountId LIMIT 1")
    abstract fun getByIdSync(businessId: String, cashCountId: String): CashCountEntity?

    @Query(
        """
        SELECT * FROM cash_counts
        WHERE business_id = :businessId
        ORDER BY counted_at DESC, created_at DESC, id DESC
        LIMIT :limit OFFSET :offset
        """
    )
    abstract fun listByBusinessSync(
        businessId: String,
        limit: Int = 100,
        offset: Int = 0
    ): List<CashCountEntity>
}
