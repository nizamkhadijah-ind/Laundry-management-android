package com.nizamkhadijah.laundrymanagement.data.local.dao

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import com.nizamkhadijah.laundrymanagement.data.local.entity.ExportJobEntity
import kotlinx.coroutines.flow.Flow

/**
 * DAO for G24 `export_jobs` ledger (M6-04).
 */
@Dao
abstract class ExportJobDao {

    @RepositoryOnlyDomainGDaoWrite
    @OptIn(RepositoryOnlyDomainGDaoWrite::class)
    internal fun insertSync(entity: ExportJobEntity) {
        internalInsertSync(entity)
    }

    @Insert(onConflict = OnConflictStrategy.ABORT)
    protected abstract fun internalInsertSync(entity: ExportJobEntity)

    @RepositoryOnlyDomainGDaoWrite
    @OptIn(RepositoryOnlyDomainGDaoWrite::class)
    internal fun updateStatusSync(
        jobId: String,
        businessId: String,
        status: String,
        startedAtUtc: Long?,
        completedAtUtc: Long?
    ): Int {
        return internalUpdateStatusSync(
            jobId = jobId,
            businessId = businessId,
            status = status,
            startedAtUtc = startedAtUtc,
            completedAtUtc = completedAtUtc
        )
    }

    @Query(
        """
        UPDATE export_jobs
        SET status = :status,
            started_at_utc = COALESCE(:startedAtUtc, started_at_utc),
            completed_at_utc = :completedAtUtc
        WHERE id = :jobId AND business_id = :businessId
        """
    )
    protected abstract fun internalUpdateStatusSync(
        jobId: String,
        businessId: String,
        status: String,
        startedAtUtc: Long?,
        completedAtUtc: Long?
    ): Int

    @RepositoryOnlyDomainGDaoWrite
    @OptIn(RepositoryOnlyDomainGDaoWrite::class)
    internal fun claimQueuedJobAsRunningSync(
        jobId: String,
        businessId: String,
        startedAtUtc: Long
    ): Int {
        return internalClaimQueuedJobAsRunningSync(
            jobId = jobId,
            businessId = businessId,
            startedAtUtc = startedAtUtc
        )
    }

    @Query(
        """
        UPDATE export_jobs
        SET status = 'RUNNING',
            started_at_utc = :startedAtUtc,
            completed_at_utc = NULL
        WHERE id = :jobId AND business_id = :businessId AND status = 'QUEUED'
        """
    )
    protected abstract fun internalClaimQueuedJobAsRunningSync(
        jobId: String,
        businessId: String,
        startedAtUtc: Long
    ): Int

    @RepositoryOnlyDomainGDaoWrite
    @OptIn(RepositoryOnlyDomainGDaoWrite::class)
    internal fun markRunningJobCompletedSync(
        jobId: String,
        businessId: String,
        completedAtUtc: Long
    ): Int {
        return internalMarkRunningJobCompletedSync(
            jobId = jobId,
            businessId = businessId,
            completedAtUtc = completedAtUtc
        )
    }

    @Query(
        """
        UPDATE export_jobs
        SET status = 'COMPLETED',
            completed_at_utc = :completedAtUtc
        WHERE id = :jobId AND business_id = :businessId AND status = 'RUNNING'
        """
    )
    protected abstract fun internalMarkRunningJobCompletedSync(
        jobId: String,
        businessId: String,
        completedAtUtc: Long
    ): Int

    @RepositoryOnlyDomainGDaoWrite
    @OptIn(RepositoryOnlyDomainGDaoWrite::class)
    internal fun markActiveJobFailedSync(
        jobId: String,
        businessId: String,
        completedAtUtc: Long
    ): Int {
        return internalMarkActiveJobFailedSync(
            jobId = jobId,
            businessId = businessId,
            completedAtUtc = completedAtUtc
        )
    }

    @Query(
        """
        UPDATE export_jobs
        SET status = 'FAILED',
            completed_at_utc = :completedAtUtc
        WHERE id = :jobId
          AND business_id = :businessId
          AND status IN ('QUEUED', 'RUNNING')
        """
    )
    protected abstract fun internalMarkActiveJobFailedSync(
        jobId: String,
        businessId: String,
        completedAtUtc: Long
    ): Int

    @Query("SELECT * FROM export_jobs WHERE business_id = :businessId AND id = :jobId LIMIT 1")
    abstract fun getByIdSync(businessId: String, jobId: String): ExportJobEntity?

    @Query(
        """
        SELECT * FROM export_jobs
        WHERE business_id = :businessId
          AND status IN ('QUEUED', 'RUNNING')
        ORDER BY created_at DESC, rowid DESC
        """
    )
    abstract fun listActiveByBusinessSync(businessId: String): List<ExportJobEntity>

    @Query(
        """
        SELECT * FROM export_jobs
        WHERE business_id = :businessId
          AND requested_by_user_id = :userId
          AND status = 'QUEUED'
        ORDER BY created_at ASC, rowid ASC
        """
    )
    abstract fun listQueuedByBusinessAndUserSync(businessId: String, userId: String): List<ExportJobEntity>

    @Query(
        """
        SELECT * FROM export_jobs
        WHERE status IN ('QUEUED', 'RUNNING')
        ORDER BY created_at ASC, rowid ASC
        """
    )
    abstract fun listAllActiveJobsSync(): List<ExportJobEntity>

    @Query(
        """
        SELECT * FROM export_jobs
        WHERE business_id = :businessId
        ORDER BY created_at DESC, rowid DESC
        LIMIT :limit OFFSET :offset
        """
    )
    abstract fun listByBusinessSync(businessId: String, limit: Int, offset: Int): List<ExportJobEntity>

    @Query(
        """
        SELECT * FROM export_jobs
        WHERE business_id = :businessId
        ORDER BY created_at DESC, rowid DESC
        """
    )
    abstract fun observeByBusiness(businessId: String): Flow<List<ExportJobEntity>>
}
