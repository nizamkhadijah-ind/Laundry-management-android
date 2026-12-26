package com.nizamkhadijah.laundrymanagement.domain.repository

import android.net.Uri
import com.nizamkhadijah.laundrymanagement.domain.model.DateRange
import com.nizamkhadijah.laundrymanagement.domain.model.ReportExportFormat
import com.nizamkhadijah.laundrymanagement.domain.model.ReportExportType
import com.nizamkhadijah.laundrymanagement.domain.model.ReportPeriod
import com.nizamkhadijah.laundrymanagement.domain.security.AuthenticatedOwnerSession
import kotlinx.coroutines.flow.Flow

data class ExportJobRecord(
    val id: String,
    val businessId: String,
    val exportType: ReportExportType,
    val fileFormat: ReportExportFormat,
    val filterSnapshotJson: String = "",
    val status: String,
    val createdAt: Long,
    val completedAtUtc: Long?,
    val file: DataFileRecord? = null
)

data class DataFileRecord(
    val id: String,
    val jobId: String,
    val fileName: String,
    val filePath: String,
    val fileSizeBytes: Long,
    val checksumSha256: String,
    val createdAt: Long
)

sealed interface ExportResult {
    data class Queued(val job: ExportJobRecord) : ExportResult
    data class Success(val job: ExportJobRecord, val file: DataFileRecord) : ExportResult
    data object Cancelled : ExportResult
    data object UnauthenticatedSession : ExportResult
    data object InvalidSession : ExportResult
    data object PermissionDenied : ExportResult
    data object TenantMismatch : ExportResult
    data class InvalidInput(val message: String) : ExportResult
    data class StorageError(val message: String, val cause: Throwable? = null) : ExportResult
    data class DatabaseError(val message: String, val cause: Throwable? = null) : ExportResult
}

sealed interface ExportExecutionOutcome {
    data class Completed(val job: ExportJobRecord, val file: DataFileRecord) : ExportExecutionOutcome
    data class AlreadyCompleted(val job: ExportJobRecord, val file: DataFileRecord) : ExportExecutionOutcome
    data object AlreadyRunning : ExportExecutionOutcome
    data object AlreadyFailed : ExportExecutionOutcome
    data object JobNotFound : ExportExecutionOutcome
    data object AwaitingAuthentication : ExportExecutionOutcome
    data object RetryLater : ExportExecutionOutcome
    data class Failed(val message: String, val cause: Throwable? = null) : ExportExecutionOutcome
}

sealed interface SafCopyResult {
    data class Success(
        val file: DataFileRecord,
        val destinationUri: Uri,
        val verifiedBytes: Long,
        val verifiedSha256: String
    ) : SafCopyResult

    data object Cancelled : SafCopyResult
    data object UnauthenticatedSession : SafCopyResult
    data object InvalidSession : SafCopyResult
    data object PermissionDenied : SafCopyResult
    data object TenantMismatch : SafCopyResult
    data object FileNotFound : SafCopyResult
    data class IntegrityMismatch(val message: String) : SafCopyResult
    data class StorageError(val message: String, val cause: Throwable? = null) : SafCopyResult
}

interface ExportRepository {
    /**
     * Validates session/permissions, persists a QUEUED export_jobs row, and schedules
     * persistent background execution via WorkManager without running file generation inline.
     */
    suspend fun requestExport(
        session: AuthenticatedOwnerSession,
        targetBusinessId: String,
        exportType: ReportExportType,
        format: ReportExportFormat,
        period: ReportPeriod,
        customRange: DateRange?
    ): ExportResult

    /**
     * Executes a queued export job inside the persistent background worker, claiming QUEUED -> RUNNING,
     * re-validating session/tenant/user/permission, streaming and verifying the app-private file,
     * and atomically committing G25 metadata + G24 COMPLETED status.
     */
    suspend fun executeExportJob(
        jobId: String,
        targetBusinessId: String
    ): ExportExecutionOutcome

    /**
     * Copies an already-verified internal G25 export file to an external SAF URI, then re-reads
     * the destination via ContentResolver to verify byte size and SHA-256 without loading the
     * whole file into RAM. Never modifies G25 file_path or deletes the internal file.
     */
    suspend fun copyExportToSaf(
        session: AuthenticatedOwnerSession,
        targetBusinessId: String,
        jobId: String,
        safDestinationUri: Uri?
    ): SafCopyResult

    /**
     * Reconciles export_jobs on startup without marking QUEUED jobs FAILED merely because
     * process auth session has not been restored yet:
     * - Abandoned RUNNING jobs (with no active in-process execution lock) are marked FAILED and
     *   their temporary files cleaned up, preserving any valid G25 files.
     * - QUEUED jobs remain QUEUED; active WorkManager work is preserved and lost WorkManager work
     *   is safely re-scheduled using ExistingWorkPolicy.KEEP (never crossing tenants).
     */
    suspend fun reconcileStaleJobsOnStartup(): Int

    /**
     * Resumes existing QUEUED export jobs created by the newly authenticated user in their
     * tenant via WorkManager unique work (ExistingWorkPolicy.KEEP), without creating new jobs,
     * modifying filter snapshots, or touching other tenants.
     */
    suspend fun resumeQueuedExportsForSession(session: AuthenticatedOwnerSession): Int

    fun observeExportJobs(
        session: AuthenticatedOwnerSession,
        targetBusinessId: String,
        limit: Int = 50
    ): Flow<List<ExportJobRecord>>

    suspend fun getExportJobs(
        session: AuthenticatedOwnerSession,
        targetBusinessId: String,
        limit: Int = 50,
        offset: Int = 0
    ): List<ExportJobRecord>

    suspend fun getExportFiles(
        session: AuthenticatedOwnerSession,
        targetBusinessId: String
    ): List<DataFileRecord>

    suspend fun cleanupOrphanExportFiles(businessId: String): Int
}
