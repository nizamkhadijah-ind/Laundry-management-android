package com.nizamkhadijah.laundrymanagement.domain.repository

import android.net.Uri
import com.nizamkhadijah.laundrymanagement.domain.model.DateRange
import com.nizamkhadijah.laundrymanagement.domain.model.ReportExportFormat
import com.nizamkhadijah.laundrymanagement.domain.model.ReportExportType
import com.nizamkhadijah.laundrymanagement.domain.model.ReportPeriod
import com.nizamkhadijah.laundrymanagement.domain.security.AuthenticatedOwnerSession

data class ExportJobRecord(
    val id: String,
    val businessId: String,
    val exportType: ReportExportType,
    val fileFormat: ReportExportFormat,
    val filterSnapshotJson: String = "",
    val status: String,
    val createdAt: Long,
    val completedAtUtc: Long?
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

interface ExportRepository {
    suspend fun requestExport(
        session: AuthenticatedOwnerSession,
        targetBusinessId: String,
        exportType: ReportExportType,
        format: ReportExportFormat,
        period: ReportPeriod,
        customRange: DateRange?,
        safDestinationUri: Uri? = null
    ): ExportResult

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
