package com.nizamkhadijah.laundrymanagement.data.local.dao

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import com.nizamkhadijah.laundrymanagement.data.local.entity.AccountAdjustmentEntity
import com.nizamkhadijah.laundrymanagement.data.repository.DomainDFinanceDaoWriteAccess
import com.nizamkhadijah.laundrymanagement.data.repository.FinanceDaoWriteGuard

/**
 * Room DAO for D8A `account_adjustments`.
 */
@Dao
abstract class AccountAdjustmentDao {

    @Insert(onConflict = OnConflictStrategy.ABORT)
    protected abstract fun insertRawSync(entity: AccountAdjustmentEntity)

    @Query(
        """
        UPDATE account_adjustments
        SET adjustment_status = 'POSTED',
            approved_by_user_id = :approvedByUserId,
            approved_at = :approvedAt
        WHERE business_id = :businessId
          AND id = :adjustmentId
          AND adjustment_status IN ('PENDING', 'APPROVED')
        """
    )
    protected abstract fun markPostedRawSync(
        businessId: String,
        adjustmentId: String,
        approvedByUserId: String,
        approvedAt: Long
    ): Int

    @Query(
        """
        UPDATE account_adjustments
        SET adjustment_status = 'REJECTED',
            approved_by_user_id = :approvedByUserId,
            approved_at = :approvedAt
        WHERE business_id = :businessId
          AND id = :adjustmentId
          AND adjustment_status IN ('PENDING', 'APPROVED')
        """
    )
    protected abstract fun markRejectedRawSync(
        businessId: String,
        adjustmentId: String,
        approvedByUserId: String,
        approvedAt: Long
    ): Int

    @RepositoryOnlyFinanceDaoWrite
    @OptIn(RepositoryOnlyFinanceDaoWrite::class)
    internal fun insertSync(access: DomainDFinanceDaoWriteAccess, entity: AccountAdjustmentEntity) {
        check(FinanceDaoWriteGuard.isAuthorized(access)) { "Unauthorized call to AccountAdjustmentDao.insertSync." }
        insertRawSync(entity)
    }

    @RepositoryOnlyFinanceDaoWrite
    @OptIn(RepositoryOnlyFinanceDaoWrite::class)
    internal fun markPostedSync(
        access: DomainDFinanceDaoWriteAccess,
        businessId: String,
        adjustmentId: String,
        approvedByUserId: String,
        approvedAt: Long
    ): Int {
        check(FinanceDaoWriteGuard.isAuthorized(access)) { "Unauthorized call to AccountAdjustmentDao.markPostedSync." }
        return markPostedRawSync(businessId, adjustmentId, approvedByUserId, approvedAt)
    }

    @RepositoryOnlyFinanceDaoWrite
    @OptIn(RepositoryOnlyFinanceDaoWrite::class)
    internal fun markRejectedSync(
        access: DomainDFinanceDaoWriteAccess,
        businessId: String,
        adjustmentId: String,
        approvedByUserId: String,
        approvedAt: Long
    ): Int {
        check(FinanceDaoWriteGuard.isAuthorized(access)) { "Unauthorized call to AccountAdjustmentDao.markRejectedSync." }
        return markRejectedRawSync(businessId, adjustmentId, approvedByUserId, approvedAt)
    }

    @Query("SELECT * FROM account_adjustments WHERE business_id = :businessId AND id = :adjustmentId LIMIT 1")
    abstract fun getByIdSync(businessId: String, adjustmentId: String): AccountAdjustmentEntity?

    @Query(
        """
        SELECT * FROM account_adjustments
        WHERE business_id = :businessId
        ORDER BY created_at DESC, id DESC
        LIMIT :limit OFFSET :offset
        """
    )
    abstract fun listByBusinessSync(
        businessId: String,
        limit: Int = 100,
        offset: Int = 0
    ): List<AccountAdjustmentEntity>
}
