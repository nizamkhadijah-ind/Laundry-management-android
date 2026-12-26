package com.nizamkhadijah.laundrymanagement.data.repository

import android.content.Context
import android.database.sqlite.SQLiteException
import android.net.Uri
import com.nizamkhadijah.laundrymanagement.data.local.dao.RepositoryOnlyDomainGDaoWrite
import com.nizamkhadijah.laundrymanagement.data.local.database.AppDatabase
import com.nizamkhadijah.laundrymanagement.data.local.database.DatabaseOperationCoordinator
import com.nizamkhadijah.laundrymanagement.data.local.entity.DataExportFileEntity
import com.nizamkhadijah.laundrymanagement.data.local.entity.ExportJobEntity
import com.nizamkhadijah.laundrymanagement.domain.model.DateRange
import com.nizamkhadijah.laundrymanagement.domain.model.PermissionCode
import com.nizamkhadijah.laundrymanagement.domain.model.ReportDateRangeCalculator
import com.nizamkhadijah.laundrymanagement.domain.model.ReportExportFormat
import com.nizamkhadijah.laundrymanagement.domain.model.ReportExportType
import com.nizamkhadijah.laundrymanagement.domain.model.ReportPeriod
import com.nizamkhadijah.laundrymanagement.domain.model.UserRole
import com.nizamkhadijah.laundrymanagement.domain.repository.BusinessReportResult
import com.nizamkhadijah.laundrymanagement.domain.repository.DataFileRecord
import com.nizamkhadijah.laundrymanagement.domain.repository.ExportJobRecord
import com.nizamkhadijah.laundrymanagement.domain.repository.ExportRepository
import com.nizamkhadijah.laundrymanagement.domain.repository.ExportResult
import com.nizamkhadijah.laundrymanagement.domain.repository.ReportRepository
import com.nizamkhadijah.laundrymanagement.domain.security.AuthenticatedOwnerSession
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.io.FilterOutputStream
import java.io.IOException
import java.io.OutputStream
import java.security.DigestOutputStream
import java.security.MessageDigest
import java.util.UUID
import java.util.concurrent.Callable
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import org.json.JSONObject

@OptIn(RepositoryOnlyDomainGDaoWrite::class)
class ExportRepositoryImpl(
    private val context: Context,
    private val database: AppDatabase,
    private val reportRepository: ReportRepository,
    private val databaseOperationCoordinator: DatabaseOperationCoordinator? = null,
    private val ioDispatcher: CoroutineDispatcher = Dispatchers.IO,
    private val utcTimeProvider: () -> Long = { System.currentTimeMillis() },
    private val uuidGenerator: () -> String = { UUID.randomUUID().toString() },
    private val safOutputStreamOpener: (Uri) -> OutputStream? = { uri ->
        context.contentResolver.openOutputStream(uri, "w")
    }
) : ExportRepository {

    private val authHelper = M603RepositoryAuthHelper(database)
    private val businessDao = database.businessDao()
    private val userPermissionDao = database.userPermissionDao()
    private val exportJobDao = database.exportJobDao()
    private val dataExportFileDao = database.dataExportFileDao()
    private val reportReadDao = database.reportReadDao()

    override suspend fun requestExport(
        session: AuthenticatedOwnerSession,
        targetBusinessId: String,
        exportType: ReportExportType,
        format: ReportExportFormat,
        period: ReportPeriod,
        customRange: DateRange?,
        safDestinationUri: Uri?
    ): ExportResult = withContext(ioDispatcher) {
        coroutineContext.ensureActive()

        val trimmedBusinessId = targetBusinessId.trim()
        if (trimmedBusinessId.isEmpty()) {
            return@withContext ExportResult.InvalidSession
        }
        if (period == ReportPeriod.CUSTOM && (customRange == null || !customRange.isValid())) {
            return@withContext ExportResult.InvalidInput("Rentang tanggal kustom tidak valid.")
        }

        val preflight = withDbLock {
            try {
                database.runInTransaction(
                    Callable {
                        val authResult = authHelper.authorizeActiveUserSync(
                            session = session,
                            targetBusinessId = trimmedBusinessId,
                            requireOwner = false
                        )
                        val auth = when (authResult) {
                            is M603AuthSyncResult.Authorized -> authResult
                            is M603AuthSyncResult.Denied -> {
                                return@Callable PreflightResult.Denied(
                                    when (authResult.reason) {
                                        M603AuthFailureReason.InvalidSession -> ExportResult.InvalidSession
                                        M603AuthFailureReason.TenantMismatch -> ExportResult.TenantMismatch
                                        M603AuthFailureReason.ActorNotAuthorized -> ExportResult.PermissionDenied
                                    }
                                )
                            }
                        }

                        if (auth.actorRole == UserRole.EMPLOYEE) {
                            val perm = userPermissionDao.getPermissionSync(
                                businessId = auth.businessId,
                                userId = auth.actorId,
                                permissionCode = PermissionCode.REPORT_VIEW.name
                            )
                            val allowed = perm != null && perm.isAllowed == 1
                            if (!allowed || exportType != ReportExportType.REPORT) {
                                return@Callable PreflightResult.Denied(ExportResult.PermissionDenied)
                            }
                        }

                        val business = businessDao.getBusinessByIdSync(auth.businessId)
                            ?: return@Callable PreflightResult.Denied(ExportResult.InvalidSession)
                        val zoneId = ReportDateRangeCalculator.resolveZoneIdOrNull(business.businessTimezone)
                            ?: return@Callable PreflightResult.Denied(
                                ExportResult.DatabaseError("Zona waktu bisnis tidak valid.")
                            )
                        val now = utcTimeProvider()
                        val resolvedRange = ReportDateRangeCalculator.computeDateRange(
                            period = period,
                            customRange = customRange,
                            zoneId = zoneId,
                            nowMillis = now
                        ) ?: return@Callable PreflightResult.Denied(
                            ExportResult.InvalidInput("Rentang tanggal ekspor tidak valid.")
                        )

                        val jobId = uuidGenerator()
                        val filterSnapshotJson = JSONObject().apply {
                            put("version", 1)
                            put("period", period.name)
                            put("export_type", exportType.name)
                            put("format", format.name)
                            put("timezone", zoneId.id)
                            put("start_utc", resolvedRange.startUtcMillis)
                            put("end_utc", resolvedRange.endUtcMillis)
                            put("saf_requested", safDestinationUri != null)
                        }.toString()

                        val queuedJob = ExportJobEntity(
                            id = jobId,
                            businessId = auth.businessId,
                            exportType = exportType.name,
                            fileFormat = format.name,
                            filterSnapshot = filterSnapshotJson,
                            status = ExportJobEntity.STATUS_QUEUED,
                            requestedByUserId = auth.actorId,
                            createdAt = now
                        )
                        exportJobDao.insertSync(queuedJob)
                        exportJobDao.updateStatusSync(
                            jobId = jobId,
                            businessId = auth.businessId,
                            status = ExportJobEntity.STATUS_RUNNING,
                            startedAtUtc = now,
                            completedAtUtc = null
                        )

                        PreflightResult.Ready(
                            businessId = auth.businessId,
                            businessName = business.businessName,
                            jobId = jobId,
                            filterSnapshotJson = filterSnapshotJson,
                            dateRange = resolvedRange,
                            createdAt = now
                        )
                    }
                )
            } catch (e: CancellationException) {
                throw e
            } catch (e: SQLiteException) {
                PreflightResult.Denied(ExportResult.DatabaseError("Gagal memulai pekerjaan ekspor.", e))
            } catch (e: Exception) {
                PreflightResult.Denied(ExportResult.DatabaseError("Gagal memulai pekerjaan ekspor.", e))
            }
        }

        val ready = when (preflight) {
            is PreflightResult.Denied -> return@withContext preflight.result
            is PreflightResult.Ready -> preflight
        }

        val exportsDir = File(context.filesDir, "exports/${ready.businessId}")
        if (!exportsDir.exists() && !exportsDir.mkdirs()) {
            markJobFailed(ready.businessId, ready.jobId)
            return@withContext ExportResult.StorageError("Gagal membuat direktori penyimpanan ekspor.")
        }

        val fileName = "zamira_${exportType.name.lowercase()}_${ready.createdAt}_${ready.jobId.take(8)}.${format.extension}"
        val tempFile = File(exportsDir, "$fileName.tmp")
        val finalFile = File(exportsDir, fileName)

        try {
            val (title, headers, rowPages) = preparePaginatedExportData(
                session = session,
                ready = ready,
                exportType = exportType,
                period = period
            )

            val digest = MessageDigest.getInstance("SHA-256")
            FileOutputStream(tempFile).use { fos ->
                val dos = DigestOutputStream(fos, digest)
                val nonClosingStream = object : FilterOutputStream(dos) {
                    override fun write(b: ByteArray, off: Int, len: Int) {
                        out.write(b, off, len)
                    }

                    override fun close() {
                        flush()
                    }
                }
                ExportFileFormatter.writeExport(
                    outputStream = nonClosingStream,
                    format = format,
                    title = title,
                    headers = headers,
                    rowPages = rowPages
                )
                dos.flush()
                fos.flush()
                fos.fd.sync()
            }

            if (!tempFile.renameTo(finalFile)) {
                throw IOException("Gagal memindahkan file sementara ke file ekspor final.")
            }

            if (safDestinationUri != null) {
                val safStream = safOutputStreamOpener(safDestinationUri)
                    ?: throw IOException("Tidak dapat membuka berkas tujuan SAF.")
                safStream.use { out ->
                    FileInputStream(finalFile).use { input ->
                        input.copyTo(out)
                    }
                    out.flush()
                }
            }

            val fileSizeBytes = finalFile.length()
            val checksumSha256 = digest.digest().joinToString("") { "%02x".format(it) }
            val completedAt = utcTimeProvider()
            val fileId = uuidGenerator()
            val relativePath = "exports/${ready.businessId}/$fileName"
            val recordedPath = safDestinationUri?.toString() ?: relativePath

            val fileEntity = DataExportFileEntity(
                id = fileId,
                businessId = ready.businessId,
                exportJobId = ready.jobId,
                fileName = fileName,
                filePath = recordedPath,
                fileSizeBytes = fileSizeBytes,
                checksumSha256 = checksumSha256,
                createdAt = completedAt
            )

            withDbLock {
                database.runInTransaction {
                    dataExportFileDao.insertSync(fileEntity)
                    exportJobDao.updateStatusSync(
                        jobId = ready.jobId,
                        businessId = ready.businessId,
                        status = ExportJobEntity.STATUS_COMPLETED,
                        startedAtUtc = null,
                        completedAtUtc = completedAt
                    )
                }
            }

            if (safDestinationUri != null) {
                finalFile.delete()
            }

            ExportResult.Success(
                job = ExportJobRecord(
                    id = ready.jobId,
                    businessId = ready.businessId,
                    exportType = exportType,
                    fileFormat = format,
                    filterSnapshotJson = ready.filterSnapshotJson,
                    status = ExportJobEntity.STATUS_COMPLETED,
                    createdAt = ready.createdAt,
                    completedAtUtc = completedAt
                ),
                file = DataFileRecord(
                    id = fileId,
                    jobId = ready.jobId,
                    fileName = fileName,
                    filePath = recordedPath,
                    fileSizeBytes = fileSizeBytes,
                    checksumSha256 = checksumSha256,
                    createdAt = completedAt
                )
            )
        } catch (e: CancellationException) {
            tempFile.delete()
            finalFile.delete()
            markJobFailed(ready.businessId, ready.jobId)
            throw e
        } catch (e: Exception) {
            tempFile.delete()
            finalFile.delete()
            markJobFailed(ready.businessId, ready.jobId)
            ExportResult.StorageError("Gagal menulis file ekspor: ${e.message ?: "kesalahan penyimpanan"}", e)
        }
    }

    override suspend fun getExportJobs(
        session: AuthenticatedOwnerSession,
        targetBusinessId: String,
        limit: Int,
        offset: Int
    ): List<ExportJobRecord> = withContext(ioDispatcher) {
        val trimmedBusinessId = targetBusinessId.trim()
        if (trimmedBusinessId.isEmpty()) return@withContext emptyList()

        withDbLock {
            database.runInTransaction(
                Callable {
                    val authResult = authHelper.authorizeActiveUserSync(
                        session = session,
                        targetBusinessId = trimmedBusinessId,
                        requireOwner = false
                    )
                    val auth = (authResult as? M603AuthSyncResult.Authorized) ?: return@Callable emptyList()
                    if (auth.actorRole == UserRole.EMPLOYEE) {
                        val perm = userPermissionDao.getPermissionSync(
                            businessId = auth.businessId,
                            userId = auth.actorId,
                            permissionCode = PermissionCode.REPORT_VIEW.name
                        )
                        if (perm == null || perm.isAllowed != 1) {
                            return@Callable emptyList()
                        }
                    }

                    exportJobDao.listByBusinessSync(
                        businessId = auth.businessId,
                        limit = limit.coerceIn(1, 200),
                        offset = offset.coerceAtLeast(0)
                    ).filter {
                        auth.actorRole == UserRole.OWNER || it.exportType == ReportExportType.REPORT.name
                    }.map {
                        ExportJobRecord(
                            id = it.id,
                            businessId = it.businessId,
                            exportType = runCatching { ReportExportType.valueOf(it.exportType) }
                                .getOrElse { ReportExportType.REPORT },
                            fileFormat = runCatching { ReportExportFormat.valueOf(it.fileFormat) }
                                .getOrElse { ReportExportFormat.CSV },
                            filterSnapshotJson = it.filterSnapshot,
                            status = it.status,
                            createdAt = it.createdAt,
                            completedAtUtc = it.completedAtUtc
                        )
                    }
                }
            )
        }
    }

    override suspend fun getExportFiles(
        session: AuthenticatedOwnerSession,
        targetBusinessId: String
    ): List<DataFileRecord> = withContext(ioDispatcher) {
        val trimmedBusinessId = targetBusinessId.trim()
        if (trimmedBusinessId.isEmpty()) return@withContext emptyList()

        withDbLock {
            database.runInTransaction(
                Callable {
                    val authResult = authHelper.authorizeActiveUserSync(
                        session = session,
                        targetBusinessId = trimmedBusinessId,
                        requireOwner = false
                    )
                    val auth = (authResult as? M603AuthSyncResult.Authorized) ?: return@Callable emptyList()
                    if (auth.actorRole == UserRole.EMPLOYEE) {
                        val perm = userPermissionDao.getPermissionSync(
                            businessId = auth.businessId,
                            userId = auth.actorId,
                            permissionCode = PermissionCode.REPORT_VIEW.name
                        )
                        if (perm == null || perm.isAllowed != 1) {
                            return@Callable emptyList()
                        }
                    }

                    dataExportFileDao.listByBusinessSync(auth.businessId).mapNotNull { file ->
                        val job = exportJobDao.getByIdSync(auth.businessId, file.exportJobId)
                        if (auth.actorRole == UserRole.EMPLOYEE && job?.exportType != ReportExportType.REPORT.name) {
                            null
                        } else {
                            DataFileRecord(
                                id = file.id,
                                jobId = file.exportJobId,
                                fileName = file.fileName,
                                filePath = file.filePath,
                                fileSizeBytes = file.fileSizeBytes,
                                checksumSha256 = file.checksumSha256,
                                createdAt = file.createdAt
                            )
                        }
                    }
                }
            )
        }
    }

    override suspend fun cleanupOrphanExportFiles(businessId: String): Int = withContext(ioDispatcher) {
        val trimmedBusinessId = businessId.trim()
        if (trimmedBusinessId.isEmpty()) return@withContext 0
        val exportsDir = File(context.filesDir, "exports/$trimmedBusinessId")
        if (!exportsDir.exists() || !exportsDir.isDirectory) return@withContext 0

        val trackedFileNames = withDbLock {
            database.runInTransaction(
                Callable {
                    dataExportFileDao.listByBusinessSync(trimmedBusinessId).map { it.fileName }.toSet()
                }
            )
        }

        var deletedCount = 0
        exportsDir.listFiles()?.forEach { file ->
            if (file.isFile && (file.name.endsWith(".tmp") || file.name !in trackedFileNames)) {
                if (file.delete()) {
                    deletedCount++
                }
            }
        }
        deletedCount
    }

    private suspend fun preparePaginatedExportData(
        session: AuthenticatedOwnerSession,
        ready: PreflightResult.Ready,
        exportType: ReportExportType,
        period: ReportPeriod
    ): Triple<String, List<String>, Sequence<List<List<String>>>> {
        val start = ready.dateRange.startUtcMillis
        val end = ready.dateRange.endUtcMillis

        return when (exportType) {
            ReportExportType.REPORT -> {
                val reportRes = reportRepository.getBusinessReport(
                    session = session,
                    targetBusinessId = ready.businessId,
                    period = period,
                    customRange = ready.dateRange
                )
                if (reportRes !is BusinessReportResult.Success) {
                    throw IllegalStateException("Laporan tidak tersedia untuk diekspor: $reportRes")
                }
                val s = reportRes.summary
                val rows = listOf(
                    listOf("Operasional", "Total Pesanan", s.operational.totalOrdersCount.toString()),
                    listOf("Operasional", "Total Nilai Pesanan (Non-Batal)", s.operational.totalOrderValue.toString()),
                    listOf("Operasional", "Distribusi Status Pesanan", s.operational.orderStatusDistribution.toString()),
                    listOf("Operasional", "Ringkasan Tahap Produksi", s.operational.productionSummary.toString()),
                    listOf("Operasional", "Ringkasan Serah Terima", s.operational.handoverSummary.toString()),
                    listOf("Keuangan", "Nilai Pesanan", s.financial.orderValue.toString()),
                    listOf("Keuangan", "Penerimaan Terkonfirmasi (Nyata)", s.financial.actualReceiptsConfirmed.toString()),
                    listOf("Keuangan", "Pembayaran Pending (Info)", s.financial.pendingPayments.toString()),
                    listOf("Keuangan", "Penggunaan Deposit", s.financial.depositUsage.toString()),
                    listOf("Keuangan", "Penggunaan Kredit", s.financial.creditUsage.toString()),
                    listOf("Keuangan", "Piutang Terbuka", s.financial.openReceivables.toString()),
                    listOf("Keuangan", "Refund Terealisasi (PAID)", s.financial.realizedRefunds.toString()),
                    listOf("Keuangan", "Saldo Kas Aktif Snapshot", s.financial.activeCashBalance.toString()),
                    listOf("Pelanggan", "Pelanggan Baru", s.customer.newCustomersCount.toString()),
                    listOf("Pelanggan", "Pelanggan Dengan Pesanan", s.customer.customersWithOrdersCount.toString()),
                    listOf("Pelanggan", "Pelanggan Transaksi Berulang", s.customer.repeatTransactionCustomersCount.toString()),
                    listOf("Pelanggan", "Total Pelanggan Aktif", s.customer.activeCustomersCount.toString())
                )
                Triple(
                    "Laporan Bisnis ${ready.businessName} (${period.name})",
                    listOf("Kategori", "Metrik", "Nilai"),
                    sequenceOf(rows)
                )
            }

            ReportExportType.ORDERS -> {
                val pages = paginatedSequence { limit, offset ->
                    reportReadDao.listOrdersInRangePagedSync(ready.businessId, start, end, limit, offset)
                        .map {
                            listOf(
                                it.orderNumber,
                                it.customerId,
                                it.orderStatus,
                                it.paymentStatus,
                                it.subtotal.toString(),
                                it.discountTotal.toString(),
                                it.additionalFeeTotal.toString(),
                                it.grandTotal.toString(),
                                it.createdAt.toString()
                            )
                        }
                }
                Triple(
                    "Ekspor Pesanan ${ready.businessName}",
                    listOf("No. Pesanan", "ID Pelanggan", "Status Pesanan", "Status Pembayaran", "Subtotal", "Diskon", "Biaya Tambahan", "Grand Total", "Dibuat (UTC)"),
                    pages
                )
            }

            ReportExportType.PAYMENTS -> {
                val pages = paginatedSequence { limit, offset ->
                    reportReadDao.listPaymentsInRangePagedSync(ready.businessId, start, end, limit, offset)
                        .map {
                            listOf(
                                it.paymentNumber,
                                it.paymentStatus,
                                it.payerType,
                                it.receivedAmount.toString(),
                                it.changeAmount.toString(),
                                it.netReceivedAmount.toString(),
                                it.receivedAt.toString(),
                                it.confirmedAt?.toString() ?: ""
                            )
                        }
                }
                Triple(
                    "Ekspor Pembayaran ${ready.businessName}",
                    listOf("No. Pembayaran", "Status", "Tipe Pembayar", "Diterima", "Kembalian", "Diterima Bersih", "Waktu Terima (UTC)", "Waktu Konfirmasi (UTC)"),
                    pages
                )
            }

            ReportExportType.CUSTOMERS -> {
                val pages = paginatedSequence { limit, offset ->
                    reportReadDao.listCustomersInRangePagedSync(ready.businessId, start, end, limit, offset)
                        .map {
                            listOf(
                                it.customerNumber,
                                it.name,
                                it.phone ?: "",
                                it.status,
                                it.creditLimitAmount.toString(),
                                it.createdAt.toString()
                            )
                        }
                }
                Triple(
                    "Ekspor Pelanggan ${ready.businessName}",
                    listOf("No. Pelanggan", "Nama", "Telepon", "Status", "Batas Kredit", "Dibuat (UTC)"),
                    pages
                )
            }
        }
    }

    private fun paginatedSequence(
        pageSize: Int = EXPORT_PAGE_SIZE,
        fetchPage: (limit: Int, offset: Int) -> List<List<String>>
    ): Sequence<List<List<String>>> = sequence {
        var offset = 0
        while (true) {
            val page = fetchPage(pageSize, offset)
            if (page.isEmpty()) break
            yield(page)
            if (page.size < pageSize) break
            offset += page.size
        }
    }

    private suspend fun markJobFailed(businessId: String, jobId: String) {
        runCatching {
            withDbLock {
                database.runInTransaction {
                    exportJobDao.updateStatusSync(
                        jobId = jobId,
                        businessId = businessId,
                        status = ExportJobEntity.STATUS_FAILED,
                        startedAtUtc = null,
                        completedAtUtc = utcTimeProvider()
                    )
                }
            }
        }
    }

    private suspend fun <T> withDbLock(block: suspend () -> T): T {
        return if (databaseOperationCoordinator != null) {
            databaseOperationCoordinator.withDatabaseOperation { block() }
        } else {
            block()
        }
    }

    private sealed interface PreflightResult {
        data class Denied(val result: ExportResult) : PreflightResult
        data class Ready(
            val businessId: String,
            val businessName: String,
            val jobId: String,
            val filterSnapshotJson: String,
            val dateRange: DateRange,
            val createdAt: Long
        ) : PreflightResult
    }

    companion object {
        private const val EXPORT_PAGE_SIZE = 200
    }
}
