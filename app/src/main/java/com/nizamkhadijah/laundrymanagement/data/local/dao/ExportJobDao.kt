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

    @Query("SELECT * FROM export_jobs WHERE business_id = :businessId AND id = :jobId LIMIT 1")
    abstract fun getByIdSync(businessId: String, jobId: String): ExportJobEntity?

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
