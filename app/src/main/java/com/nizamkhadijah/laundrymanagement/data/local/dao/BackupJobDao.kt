package com.nizamkhadijah.laundrymanagement.data.local.dao

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import com.nizamkhadijah.laundrymanagement.data.local.entity.BackupJobEntity
import kotlinx.coroutines.flow.Flow

/**
 * DAO for G21 `backup_jobs` persistent ledger (Room schema v15).
 *
 * Write methods are guarded with [@RepositoryOnlyDomainGDaoWrite] and must only be executed
 * through `BackupJobLedgerStore` inside `DatabaseOperationCoordinator` leases.
 */
@Dao
abstract class BackupJobDao {

    @RepositoryOnlyDomainGDaoWrite
    @OptIn(RepositoryOnlyDomainGDaoWrite::class)
    internal fun insertSync(entity: BackupJobEntity) {
        internalInsertSync(entity)
    }

    @Insert(onConflict = OnConflictStrategy.ABORT)
    protected abstract fun internalInsertSync(entity: BackupJobEntity)

    @RepositoryOnlyDomainGDaoWrite
    @OptIn(RepositoryOnlyDomainGDaoWrite::class)
    internal fun markCompletedSync(
        jobId: String,
        finishedAtUtc: Long,
        attachmentCount: Int,
        archiveSizeBytes: Long,
        safVerificationStatus: String
    ): Int {
        return internalMarkCompletedSync(
            jobId = jobId,
            finishedAtUtc = finishedAtUtc,
            attachmentCount = attachmentCount,
            archiveSizeBytes = archiveSizeBytes,
            safVerificationStatus = safVerificationStatus
        )
    }

    @Query(
        """
        UPDATE backup_jobs
        SET status = 'COMPLETED',
            finished_at_utc = :finishedAtUtc,
            attachment_count = :attachmentCount,
            archive_size_bytes = :archiveSizeBytes,
            saf_verification_status = :safVerificationStatus,
            error_summary = NULL
        WHERE id = :jobId
          AND status = 'RUNNING'
        """
    )
    protected abstract fun internalMarkCompletedSync(
        jobId: String,
        finishedAtUtc: Long,
        attachmentCount: Int,
        archiveSizeBytes: Long,
        safVerificationStatus: String
    ): Int

    @RepositoryOnlyDomainGDaoWrite
    @OptIn(RepositoryOnlyDomainGDaoWrite::class)
    internal fun markTerminalFailureSync(
        jobId: String,
        status: String,
        finishedAtUtc: Long,
        attachmentCount: Int,
        errorSummary: String
    ): Int {
        return internalMarkTerminalFailureSync(
            jobId = jobId,
            status = status,
            finishedAtUtc = finishedAtUtc,
            attachmentCount = attachmentCount,
            errorSummary = errorSummary
        )
    }

    @Query(
        """
        UPDATE backup_jobs
        SET status = :status,
            finished_at_utc = :finishedAtUtc,
            attachment_count = :attachmentCount,
            archive_size_bytes = 0,
            saf_verification_status = NULL,
            error_summary = :errorSummary
        WHERE id = :jobId
          AND status = 'RUNNING'
        """
    )
    protected abstract fun internalMarkTerminalFailureSync(
        jobId: String,
        status: String,
        finishedAtUtc: Long,
        attachmentCount: Int,
        errorSummary: String
    ): Int

    @RepositoryOnlyDomainGDaoWrite
    @OptIn(RepositoryOnlyDomainGDaoWrite::class)
    internal fun reconcileAllRunningJobsSync(
        finishedAtUtc: Long,
        errorSummary: String
    ): Int {
        return internalReconcileAllRunningJobsSync(
            finishedAtUtc = finishedAtUtc,
            errorSummary = errorSummary
        )
    }

    @Query(
        """
        UPDATE backup_jobs
        SET status = 'FAILED',
            finished_at_utc = CASE
                WHEN :finishedAtUtc >= started_at_utc THEN :finishedAtUtc
                ELSE started_at_utc
            END,
            archive_size_bytes = 0,
            saf_verification_status = NULL,
            error_summary = :errorSummary
        WHERE status = 'RUNNING'
        """
    )
    protected abstract fun internalReconcileAllRunningJobsSync(
        finishedAtUtc: Long,
        errorSummary: String
    ): Int

    @Query("SELECT * FROM backup_jobs WHERE id = :jobId LIMIT 1")
    abstract fun getByIdSync(jobId: String): BackupJobEntity?

    @Query(
        """
        SELECT * FROM backup_jobs
        ORDER BY started_at_utc DESC, created_at DESC, rowid DESC
        LIMIT 1
        """
    )
    abstract fun getLatestSync(): BackupJobEntity?

    @Query(
        """
        SELECT * FROM backup_jobs
        ORDER BY started_at_utc DESC, created_at DESC, rowid DESC
        LIMIT 1
        """
    )
    abstract fun observeLatest(): Flow<BackupJobEntity?>

    @Query(
        """
        SELECT MAX(finished_at_utc) FROM backup_jobs
        WHERE status = 'COMPLETED'
          AND finished_at_utc IS NOT NULL
        """
    )
    abstract fun observeLatestCompletedAt(): Flow<Long?>

    @Query(
        """
        SELECT MAX(finished_at_utc) FROM backup_jobs
        WHERE status = 'COMPLETED'
          AND finished_at_utc IS NOT NULL
        """
    )
    abstract fun getLatestCompletedAtSync(): Long?

    @Query(
        """
        SELECT * FROM backup_jobs
        WHERE status = 'RUNNING'
        ORDER BY started_at_utc ASC, rowid ASC
        """
    )
    abstract fun listRunningSync(): List<BackupJobEntity>

    @Query(
        """
        SELECT * FROM backup_jobs
        ORDER BY started_at_utc DESC, created_at DESC, rowid DESC
        """
    )
    abstract fun listAllSync(): List<BackupJobEntity>
}
