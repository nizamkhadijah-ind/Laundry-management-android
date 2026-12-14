package com.nizamkhadijah.laundrymanagement.data.local.dao

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import com.nizamkhadijah.laundrymanagement.data.local.entity.ReworkJobEntity
import com.nizamkhadijah.laundrymanagement.data.repository.DomainCDaoWriteAccess

@Dao
abstract class ReworkJobDao {
    @Query("SELECT * FROM rework_jobs WHERE business_id = :businessId AND idempotency_key = :idempotencyKey LIMIT 1")
    abstract fun getByIdempotencyKeySync(businessId: String, idempotencyKey: String): ReworkJobEntity?

    @Query("SELECT * FROM rework_jobs WHERE business_id = :businessId AND id = :reworkId LIMIT 1")
    abstract fun getByIdSync(businessId: String, reworkId: String): ReworkJobEntity?

    @Query("SELECT * FROM rework_jobs WHERE business_id = :businessId AND order_id = :orderId ORDER BY created_at DESC")
    abstract fun listByOrderSync(businessId: String, orderId: String): List<ReworkJobEntity>

    @Query("SELECT COUNT(*) FROM rework_jobs WHERE business_id = :businessId AND source_quality_check_id = :qualityCheckId AND status = 'COMPLETED'")
    abstract fun countCompletedByQualityCheckSync(businessId: String, qualityCheckId: String): Int

    @Query("SELECT COUNT(*) FROM rework_jobs WHERE business_id = :businessId AND order_id = :orderId AND status IN ('PENDING', 'IN_PROGRESS')")
    abstract fun countActiveByOrderSync(businessId: String, orderId: String): Int

    @RepositoryOnlyDomainCDaoWrite
    @OptIn(RepositoryOnlyDomainCDaoWrite::class)
    internal fun insertSync(
        @Suppress("UNUSED_PARAMETER") access: DomainCDaoWriteAccess,
        rework: ReworkJobEntity
    ) {
        internalInsertSync(rework)
    }

    @Insert(onConflict = OnConflictStrategy.ABORT)
    protected abstract fun internalInsertSync(rework: ReworkJobEntity)

    @RepositoryOnlyDomainCDaoWrite
    @OptIn(RepositoryOnlyDomainCDaoWrite::class)
    internal fun updateReworkSync(
        @Suppress("UNUSED_PARAMETER") access: DomainCDaoWriteAccess,
        businessId: String,
        reworkId: String,
        description: String,
        status: String,
        assignedToUserId: String?,
        completedAt: Long?
    ): Int {
        return internalUpdateReworkSync(businessId, reworkId, description, status, assignedToUserId, completedAt)
    }

    @Query(
        """
        UPDATE rework_jobs
        SET description = :description, status = :status, assigned_to_user_id = :assignedToUserId,
            completed_at = :completedAt
        WHERE business_id = :businessId AND id = :reworkId
        """
    )
    protected abstract fun internalUpdateReworkSync(
        businessId: String,
        reworkId: String,
        description: String,
        status: String,
        assignedToUserId: String?,
        completedAt: Long?
    ): Int
}
