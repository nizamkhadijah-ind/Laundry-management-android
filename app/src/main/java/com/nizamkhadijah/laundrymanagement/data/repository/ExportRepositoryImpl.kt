package com.nizamkhadijah.laundrymanagement.data.repository

import android.content.Context
import android.database.sqlite.SQLiteException
import android.net.Uri
import com.nizamkhadijah.laundrymanagement.data.export.ExportWorkScheduler
import com.nizamkhadijah.laundrymanagement.data.export.WorkManagerExportWorkScheduler
import com.nizamkhadijah.laundrymanagement.data.local.dao.RepositoryOnlyDomainGDaoWrite
import com.nizamkhadijah.laundrymanagement.data.local.database.AppDatabase
import com.nizamkhadijah.laundrymanagement.data.local.database.DatabaseMaintenanceInProgressException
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
import com.nizamkhadijah.laundrymanagement.domain.repository.ExportExecutionOutcome
import com.nizamkhadijah.laundrymanagement.domain.repository.ExportJobRecord
import com.nizamkhadijah.laundrymanagement.domain.repository.ExportRepository
import com.nizamkhadijah.laundrymanagement.domain.repository.ExportResult
import com.nizamkhadijah.laundrymanagement.domain.repository.ReportRepository
import com.nizamkhadijah.laundrymanagement.domain.repository.SafCopyResult
import com.nizamkhadijah.laundrymanagement.domain.security.AuthenticatedOwnerSession
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.io.FilterOutputStream
import java.io.IOException
import java.io.InputStream
import java.io.OutputStream
import java.security.DigestOutputStream
import java.security.MessageDigest
import java.util.UUID
import java.util.concurrent.Callable
import java.util.concurrent.ConcurrentHashMap
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import org.json.JSONObject

@OptIn(RepositoryOnlyDomainGDaoWrite::class)
class ExportRepositoryImpl(
    private val context: Context,
    private val database: AppDatabase,
    private val reportRepository: ReportRepository,
    private val sessionProvider: () -> AuthenticatedOwnerSession? = { null },
    private val workScheduler: ExportWorkScheduler = WorkManagerExportWorkScheduler(context),
    private val databaseOperationCoordinator: DatabaseOperationCoordinator? = null,
    private val ioDispatcher: CoroutineDispatcher = Dispatchers.IO,
    private val utcTimeProvider: () -> Long = { System.currentTimeMillis() },
    private val uuidGenerator: () -> String = { UUID.randomUUID().toString() },
    private val safOutputStreamOpener: (Uri) -> OutputStream? = { uri ->
        context.contentResolver.openOutputStream(uri, "w")
    },
    private val safInputStreamOpener: (Uri) -> InputStream? = { uri ->
        context.contentResolver.openInputStream(uri)
    },
    private val safDeleteHandler: (Uri) -> Unit = { uri ->
        runCatching { context.contentResolver.delete(uri, null, null) }
    },
    private val beforeWriteFinishHook: (suspend (jobId: String, tempFile: File) -> Unit)? = null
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
        customRange: DateRange?
    ): ExportResult = withContext(ioDispatcher) {
        coroutineContext.ensureActive()

        val trimmedBusinessId = targetBusinessId.trim()
        if (trimmedBusinessId.isEmpty()) {
            return@withContext ExportResult.InvalidSession
        }
        if (period == ReportPeriod.CUSTOM && (customRange == null || !customRange.isValid())) {
            return@withContext ExportResult.InvalidInput("Rentang tanggal kustom tidak valid.")
        }

        val queuedJob = withDbLock {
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
                                return@Callable QueueResult.Denied(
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
                                return@Callable QueueResult.Denied(ExportResult.PermissionDenied)
                            }
                        }

                        val business = businessDao.getBusinessByIdSync(auth.businessId)
                            ?: return@Callable QueueResult.Denied(ExportResult.InvalidSession)
                        val zoneId = ReportDateRangeCalculator.resolveZoneIdOrNull(business.businessTimezone)
                            ?: return@Callable QueueResult.Denied(
                                ExportResult.DatabaseError("Zona waktu bisnis tidak valid.")
                            )
                        val now = utcTimeProvider()
                        val resolvedRange = ReportDateRangeCalculator.computeDateRange(
                            period = period,
                            customRange = customRange,
                            zoneId = zoneId,
                            nowMillis = now
                        ) ?: return@Callable QueueResult.Denied(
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
                        }.toString()

                        val entity = ExportJobEntity(
                            id = jobId,
                            businessId = auth.businessId,
                            exportType = exportType.name,
                            fileFormat = format.name,
                            filterSnapshot = filterSnapshotJson,
                            status = ExportJobEntity.STATUS_QUEUED,
                            requestedByUserId = auth.actorId,
                            startedAtUtc = null,
                            completedAtUtc = null,
                            createdAt = now
                        )
                        exportJobDao.insertSync(entity)

                        QueueResult.Created(
                            jobRecord = entity.toDomainRecord(file = null)
                        )
                    }
                )
            } catch (e: CancellationException) {
                throw e
            } catch (e: SQLiteException) {
                QueueResult.Denied(ExportResult.DatabaseError("Gagal menjadwalkan pekerjaan ekspor.", e))
            } catch (e: Exception) {
                QueueResult.Denied(ExportResult.DatabaseError("Gagal menjadwalkan pekerjaan ekspor.", e))
            }
        }

        when (queuedJob) {
            is QueueResult.Denied -> return@withContext queuedJob.result
            is QueueResult.Created -> {
                try {
                    workScheduler.enqueueExportJob(
                        businessId = queuedJob.jobRecord.businessId,
                        jobId = queuedJob.jobRecord.id
                    )
                    ExportResult.Queued(queuedJob.jobRecord)
                } catch (e: CancellationException) {
                    markJobFailed(queuedJob.jobRecord.businessId, queuedJob.jobRecord.id)
                    throw e
                } catch (e: Exception) {
                    markJobFailed(queuedJob.jobRecord.businessId, queuedJob.jobRecord.id)
                    ExportResult.DatabaseError("Gagal mendaftarkan ekspor latar belakang.", e)
                }
            }
        }
    }

    override suspend fun executeExportJob(
        jobId: String,
        targetBusinessId: String
    ): ExportExecutionOutcome = withContext(ioDispatcher) {
        coroutineContext.ensureActive()

        val trimmedJobId = jobId.trim()
        val trimmedBusinessId = targetBusinessId.trim()
        if (trimmedJobId.isEmpty() || trimmedBusinessId.isEmpty()) {
            return@withContext ExportExecutionOutcome.JobNotFound
        }

        val jobMutex = jobExecutionMutex(trimmedJobId)
        jobMutex.withLock {
            coroutineContext.ensureActive()

            val claimResult = try {
                withDbLock {
                    database.runInTransaction(
                        Callable {
                            val existingJob = exportJobDao.getByIdSync(trimmedBusinessId, trimmedJobId)
                                ?: return@Callable ClaimOutcome.NotFound
                            val existingFile = dataExportFileDao.getByJobIdSync(trimmedBusinessId, trimmedJobId)

                            when (existingJob.status) {
                                ExportJobEntity.STATUS_COMPLETED -> {
                                    if (existingFile != null) {
                                        return@Callable ClaimOutcome.AlreadyCompleted(
                                            existingJob.toDomainRecord(existingFile.toDomainRecord()),
                                            existingFile.toDomainRecord()
                                        )
                                    }
                                    return@Callable ClaimOutcome.Failed("Metadata berkas ekspor tidak ditemukan.")
                                }
                                ExportJobEntity.STATUS_FAILED -> return@Callable ClaimOutcome.AlreadyFailed
                                ExportJobEntity.STATUS_RUNNING -> return@Callable ClaimOutcome.AlreadyRunning
                                ExportJobEntity.STATUS_QUEUED -> {
                                    val authCheck = revalidateWorkerAuthorizationSync(existingJob)
                                    when (authCheck) {
                                        WorkerAuthCheck.AwaitingAuthentication -> {
                                            return@Callable ClaimOutcome.AwaitingAuthentication
                                        }
                                        is WorkerAuthCheck.Denied -> {
                                            exportJobDao.markActiveJobFailedSync(
                                                jobId = trimmedJobId,
                                                businessId = trimmedBusinessId,
                                                completedAtUtc = utcTimeProvider()
                                            )
                                            return@Callable ClaimOutcome.Failed(authCheck.reason)
                                        }
                                        is WorkerAuthCheck.Authorized -> {
                                            val parsedSpec = parseSnapshotSpec(existingJob)
                                            if (parsedSpec == null) {
                                                exportJobDao.markActiveJobFailedSync(
                                                    jobId = trimmedJobId,
                                                    businessId = trimmedBusinessId,
                                                    completedAtUtc = utcTimeProvider()
                                                )
                                                return@Callable ClaimOutcome.Failed(
                                                    "Snapshot filter pekerjaan ekspor tidak valid."
                                                )
                                            }
                                            if (authCheck.actorRole == UserRole.EMPLOYEE &&
                                                parsedSpec.exportType != ReportExportType.REPORT
                                            ) {
                                                exportJobDao.markActiveJobFailedSync(
                                                    jobId = trimmedJobId,
                                                    businessId = trimmedBusinessId,
                                                    completedAtUtc = utcTimeProvider()
                                                )
                                                return@Callable ClaimOutcome.Failed(
                                                    "Izin karyawan hanya memperbolehkan ekspor ringkasan laporan."
                                                )
                                            }

                                            val claimed = exportJobDao.claimQueuedJobAsRunningSync(
                                                jobId = trimmedJobId,
                                                businessId = trimmedBusinessId,
                                                startedAtUtc = utcTimeProvider()
                                            )
                                            if (claimed == 0) {
                                                return@Callable ClaimOutcome.AlreadyRunning
                                            }
                                            ClaimOutcome.Claimed(
                                                job = existingJob,
                                                activeContext = authCheck,
                                                spec = parsedSpec
                                            )
                                        }
                                    }
                                }
                                else -> return@Callable ClaimOutcome.Failed("Status pekerjaan ekspor tidak dikenal.")
                            }
                        }
                    )
                }
            } catch (_: DatabaseMaintenanceInProgressException) {
                return@withLock ExportExecutionOutcome.RetryLater
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                return@withLock ExportExecutionOutcome.Failed("Gagal memulai worker ekspor.", e)
            }

            val claimedOutcome = when (claimResult) {
                is ClaimOutcome.NotFound -> return@withLock ExportExecutionOutcome.JobNotFound
                is ClaimOutcome.AlreadyCompleted -> {
                    return@withLock ExportExecutionOutcome.AlreadyCompleted(claimResult.job, claimResult.file)
                }
                ClaimOutcome.AlreadyRunning -> return@withLock ExportExecutionOutcome.AlreadyRunning
                ClaimOutcome.AlreadyFailed -> return@withLock ExportExecutionOutcome.AlreadyFailed
                ClaimOutcome.AwaitingAuthentication -> {
                    return@withLock ExportExecutionOutcome.AwaitingAuthentication
                }
                is ClaimOutcome.Failed -> return@withLock ExportExecutionOutcome.Failed(claimResult.message)
                is ClaimOutcome.Claimed -> claimResult
            }

            val claimedJob = claimedOutcome.job
            val activeContext = claimedOutcome.activeContext
            val parsedSpec = claimedOutcome.spec

            var registeredTempPath: String? = null
            var registeredFinalPath: String? = null
            var tempFileRef: File? = null
            var finalFileRef: File? = null
            var committed = false

            try {

                val exportsDir = File(context.filesDir, "exports/$trimmedBusinessId")
                if (!exportsDir.exists() && !exportsDir.mkdirs()) {
                    markJobFailed(trimmedBusinessId, trimmedJobId)
                    return@withLock ExportExecutionOutcome.Failed("Gagal membuat direktori penyimpanan ekspor.")
                }

                val fileName = buildInternalFileName(
                    exportType = parsedSpec.exportType,
                    createdAt = claimedJob.createdAt,
                    jobId = trimmedJobId,
                    format = parsedSpec.format
                )
                val relativePath = "exports/$trimmedBusinessId/$fileName"
                val tempFile = File(exportsDir, "$fileName.tmp")
                val finalFile = File(exportsDir, fileName)
                tempFileRef = tempFile
                finalFileRef = finalFile

                cleanupCoordinationLock(trimmedBusinessId).withLock {
                    val tmpCanon = tempFile.canonicalPath
                    val finalCanon = finalFile.canonicalPath
                    activeWritingPaths.add(tmpCanon)
                    activeWritingPaths.add(finalCanon)
                    registeredTempPath = tmpCanon
                    registeredFinalPath = finalCanon
                }

                coroutineContext.ensureActive()

                val (title, headers, rowPages) = preparePaginatedExportData(
                    session = activeContext.session,
                    businessId = trimmedBusinessId,
                    businessName = activeContext.businessName,
                    exportType = parsedSpec.exportType,
                    period = parsedSpec.period,
                    dateRange = parsedSpec.dateRange
                )

                val digest = MessageDigest.getInstance("SHA-256")
                val countingWriter = CountingPassThroughOutputStream(
                    FileOutputStream(tempFile)
                )
                countingWriter.use { rawCountedFos ->
                    val fos = rawCountedFos.underlyingFos
                    val dos = DigestOutputStream(rawCountedFos, digest)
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
                        format = parsedSpec.format,
                        title = title,
                        headers = headers,
                        rowPages = rowPages
                    )
                    dos.flush()
                    rawCountedFos.flush()
                    fos.fd.sync()
                }
                val expectedBytes = countingWriter.bytesWritten
                val expectedSha256 = digest.digest().joinToString("") { "%02x".format(it) }

                beforeWriteFinishHook?.invoke(trimmedJobId, tempFile)
                coroutineContext.ensureActive()

                if (finalFile.exists() && !finalFile.delete()) {
                    throw IOException("Gagal mengganti berkas ekspor yang sudah ada.")
                }
                if (!tempFile.renameTo(finalFile)) {
                    throw IOException("Gagal memindahkan berkas sementara ke berkas ekspor final.")
                }

                // Verify written internal file size & SHA-256 directly from disk via streaming read
                val (verifiedSize, verifiedSha256) = computeStreamingFileDigestAndSize(finalFile)
                if (verifiedSize != expectedBytes || !verifiedSha256.equals(expectedSha256, ignoreCase = false)) {
                    throw IOException("Verifikasi integritas berkas ekspor internal gagal.")
                }

                val completedAt = utcTimeProvider()
                val fileId = uuidGenerator()
                val fileEntity = DataExportFileEntity(
                    id = fileId,
                    businessId = trimmedBusinessId,
                    exportJobId = trimmedJobId,
                    fileName = fileName,
                    filePath = relativePath,
                    fileSizeBytes = verifiedSize,
                    checksumSha256 = verifiedSha256,
                    createdAt = completedAt
                )

                val committedOutcome = cleanupCoordinationLock(trimmedBusinessId).withLock {
                    withDbLock {
                        database.runInTransaction(
                            Callable {
                                val dupFile = dataExportFileDao.getByJobIdSync(trimmedBusinessId, trimmedJobId)
                                val currentJob = exportJobDao.getByIdSync(trimmedBusinessId, trimmedJobId)
                                if (dupFile != null && currentJob?.status == ExportJobEntity.STATUS_COMPLETED) {
                                    return@Callable CommitOutcome.AlreadyDone(
                                        currentJob.toDomainRecord(dupFile.toDomainRecord()),
                                        dupFile.toDomainRecord()
                                    )
                                }
                                dataExportFileDao.insertSync(fileEntity)
                                val updated = exportJobDao.markRunningJobCompletedSync(
                                    jobId = trimmedJobId,
                                    businessId = trimmedBusinessId,
                                    completedAtUtc = completedAt
                                )
                                if (updated == 0) {
                                    throw IllegalStateException("Status pekerjaan ekspor tidak lagi RUNNING saat penyelesaian.")
                                }
                                val refreshedJob = exportJobDao.getByIdSync(trimmedBusinessId, trimmedJobId)
                                    ?: claimedJob.copy(
                                        status = ExportJobEntity.STATUS_COMPLETED,
                                        completedAtUtc = completedAt
                                    )
                                val fileRecord = fileEntity.toDomainRecord()
                                CommitOutcome.Committed(
                                    refreshedJob.toDomainRecord(fileRecord),
                                    fileRecord
                                )
                            }
                        )
                    }
                }

                committed = true
                when (committedOutcome) {
                    is CommitOutcome.AlreadyDone ->
                        ExportExecutionOutcome.AlreadyCompleted(committedOutcome.job, committedOutcome.file)
                    is CommitOutcome.Committed ->
                        ExportExecutionOutcome.Completed(committedOutcome.job, committedOutcome.file)
                }
            } catch (e: CancellationException) {
                withContext(NonCancellable) {
                    tempFileRef?.delete()
                    if (!committed) {
                        finalFileRef?.delete()
                    }
                    markJobFailed(trimmedBusinessId, trimmedJobId)
                }
                throw e
            } catch (e: Exception) {
                tempFileRef?.delete()
                if (!committed) {
                    finalFileRef?.delete()
                }
                markJobFailed(trimmedBusinessId, trimmedJobId)
                ExportExecutionOutcome.Failed(
                    message = "Gagal memproses ekspor: ${e.message ?: "kesalahan penyimpanan"}",
                    cause = e
                )
            } finally {
                withContext(NonCancellable) {
                    cleanupCoordinationLock(trimmedBusinessId).withLock {
                        registeredTempPath?.let { activeWritingPaths.remove(it) }
                        registeredFinalPath?.let { activeWritingPaths.remove(it) }
                    }
                }
            }
        }
    }

    override suspend fun copyExportToSaf(
        session: AuthenticatedOwnerSession,
        targetBusinessId: String,
        jobId: String,
        safDestinationUri: Uri?
    ): SafCopyResult = withContext(ioDispatcher) {
        coroutineContext.ensureActive()

        if (safDestinationUri == null) {
            return@withContext SafCopyResult.Cancelled
        }
        val trimmedBusinessId = targetBusinessId.trim()
        val trimmedJobId = jobId.trim()
        if (trimmedBusinessId.isEmpty() || trimmedJobId.isEmpty()) {
            return@withContext SafCopyResult.InvalidSession
        }

        val lookup = withDbLock {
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
                            return@Callable SafLookupResult.Denied(
                                when (authResult.reason) {
                                    M603AuthFailureReason.InvalidSession -> SafCopyResult.InvalidSession
                                    M603AuthFailureReason.TenantMismatch -> SafCopyResult.TenantMismatch
                                    M603AuthFailureReason.ActorNotAuthorized -> SafCopyResult.PermissionDenied
                                }
                            )
                        }
                    }

                    val job = exportJobDao.getByIdSync(auth.businessId, trimmedJobId)
                        ?: return@Callable SafLookupResult.Denied(SafCopyResult.FileNotFound)
                    val exportType = runCatching { ReportExportType.valueOf(job.exportType) }
                        .getOrElse { ReportExportType.REPORT }

                    if (auth.actorRole == UserRole.EMPLOYEE) {
                        val perm = userPermissionDao.getPermissionSync(
                            businessId = auth.businessId,
                            userId = auth.actorId,
                            permissionCode = PermissionCode.REPORT_VIEW.name
                        )
                        if (perm == null || perm.isAllowed != 1 || exportType != ReportExportType.REPORT) {
                            return@Callable SafLookupResult.Denied(SafCopyResult.PermissionDenied)
                        }
                    }

                    if (job.status != ExportJobEntity.STATUS_COMPLETED) {
                        return@Callable SafLookupResult.Denied(SafCopyResult.FileNotFound)
                    }
                    val fileEntity = dataExportFileDao.getByJobIdSync(auth.businessId, trimmedJobId)
                        ?: return@Callable SafLookupResult.Denied(SafCopyResult.FileNotFound)

                    SafLookupResult.Found(auth.businessId, fileEntity.toDomainRecord())
                }
            )
        }

        val found = when (lookup) {
            is SafLookupResult.Denied -> return@withContext lookup.result
            is SafLookupResult.Found -> lookup
        }

        val sourceFile = resolveSafeInternalExportFile(found.businessId, found.file.filePath)
            ?: return@withContext SafCopyResult.StorageError("Path berkas internal tidak valid.")
        if (!sourceFile.exists() || !sourceFile.isFile) {
            return@withContext SafCopyResult.FileNotFound
        }

        val (sourceBytes, sourceSha256) = try {
            computeStreamingFileDigestAndSize(sourceFile)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            return@withContext SafCopyResult.StorageError("Gagal membaca berkas sumber internal.", e)
        }

        if (sourceBytes != found.file.fileSizeBytes || !sourceSha256.equals(found.file.checksumSha256, ignoreCase = false)) {
            return@withContext SafCopyResult.IntegrityMismatch(
                "Berkas sumber internal tidak cocok dengan checksum G25."
            )
        }

        // 1. Stream-copy internal file to SAF destination (buffered, never loading full file into RAM)
        try {
            val outStream = safOutputStreamOpener(safDestinationUri)
                ?: return@withContext SafCopyResult.StorageError("Penyedia SAF tidak dapat membuka berkas tujuan.")
            outStream.use { out ->
                FileInputStream(sourceFile).use { input ->
                    val buffer = ByteArray(STREAM_BUFFER_SIZE)
                    while (true) {
                        coroutineContext.ensureActive()
                        val read = input.read(buffer)
                        if (read <= 0) break
                        out.write(buffer, 0, read)
                    }
                }
                out.flush()
                if (out is FileOutputStream) {
                    runCatching { out.fd.sync() }
                }
            }
        } catch (e: CancellationException) {
            withContext(NonCancellable) {
                safDeleteHandler(safDestinationUri)
            }
            throw e
        } catch (e: Exception) {
            safDeleteHandler(safDestinationUri)
            return@withContext SafCopyResult.StorageError(
                "Gagal menyalin berkas ke lokasi SAF: ${e.message ?: "kesalahan penulisan"}",
                e
            )
        }

        // 2. Independently re-read and stream-hash the SAF destination (flush() alone is NOT proof!)
        val verifiedPair = try {
            val verifyInStream = safInputStreamOpener(safDestinationUri)
                ?: run {
                    safDeleteHandler(safDestinationUri)
                    return@withContext SafCopyResult.StorageError(
                        "Penyedia SAF tidak mendukung pembacaan ulang untuk verifikasi integritas."
                    )
                }
            verifyInStream.use { input ->
                computeStreamingDigestAndSize(input) {
                    coroutineContext.ensureActive()
                }
            }
        } catch (e: CancellationException) {
            withContext(NonCancellable) {
                safDeleteHandler(safDestinationUri)
            }
            throw e
        } catch (e: Exception) {
            safDeleteHandler(safDestinationUri)
            return@withContext SafCopyResult.StorageError(
                "Gagal memverifikasi hasil salinan SAF: ${e.message ?: "kesalahan pembacaan"}",
                e
            )
        }

        val (copiedBytes, copiedSha256) = verifiedPair
        if (copiedBytes != sourceBytes || !copiedSha256.equals(sourceSha256, ignoreCase = false)) {
            safDeleteHandler(safDestinationUri)
            return@withContext SafCopyResult.IntegrityMismatch(
                "Verifikasi hasil salinan SAF gagal: ukuran atau SHA-256 tidak cocok dengan file sumber."
            )
        }

        SafCopyResult.Success(
            file = found.file,
            destinationUri = safDestinationUri,
            verifiedBytes = copiedBytes,
            verifiedSha256 = copiedSha256
        )
    }

    override suspend fun reconcileStaleJobsOnStartup(): Int = withContext(ioDispatcher) {
        val activeJobs = try {
            withDbLock {
                database.runInTransaction(
                    Callable {
                        exportJobDao.listAllActiveJobsSync()
                    }
                )
            }
        } catch (e: CancellationException) {
            throw e
        } catch (_: DatabaseMaintenanceInProgressException) {
            return@withContext 0
        } catch (_: Exception) {
            return@withContext 0
        }

        val currentSession = sessionProvider()
        var reconciledCount = 0

        for (job in activeJobs) {
            val inProcessMutex = activeJobExecutionLocks[job.id]
            if (inProcessMutex != null && inProcessMutex.isLocked) {
                continue
            }

            when (job.status) {
                ExportJobEntity.STATUS_RUNNING -> {
                    val updated = runCatching {
                        cleanupCoordinationLock(job.businessId).withLock {
                            val rows = withDbLock {
                                database.runInTransaction(
                                    Callable {
                                        val existingG25 = dataExportFileDao.getByJobIdSync(job.businessId, job.id)
                                        if (existingG25 != null) {
                                            exportJobDao.markRunningJobCompletedSync(
                                                jobId = job.id,
                                                businessId = job.businessId,
                                                completedAtUtc = existingG25.createdAt
                                            )
                                        } else {
                                            exportJobDao.markActiveJobFailedSync(
                                                jobId = job.id,
                                                businessId = job.businessId,
                                                completedAtUtc = utcTimeProvider()
                                            )
                                        }
                                    }
                                )
                            }
                            workScheduler.cancelExportJob(job.id)
                            deleteLeftoverTempFilesForJob(job.businessId, job.id)
                            rows
                        }
                    }.getOrDefault(0)
                    if (updated > 0) {
                        reconciledCount++
                    }
                }

                ExportJobEntity.STATUS_QUEUED -> {
                    // Never mark QUEUED jobs FAILED merely because process auth session is not restored yet.
                    // Never touch or re-schedule jobs belonging to a different active tenant or user.
                    if (currentSession != null) {
                        if (currentSession.businessId.trim() != job.businessId ||
                            currentSession.ownerId.trim() != job.requestedByUserId
                        ) {
                            continue
                        }
                    }

                    if (!workScheduler.hasActiveScheduledWork(job.id)) {
                        val rescheduled = runCatching {
                            workScheduler.enqueueExportJob(
                                businessId = job.businessId,
                                jobId = job.id
                            )
                            true
                        }.getOrDefault(false)
                        if (rescheduled) {
                            reconciledCount++
                        }
                    }
                }
            }
        }

        reconciledCount
    }

    override suspend fun resumeQueuedExportsForSession(
        session: AuthenticatedOwnerSession
    ): Int = withContext(ioDispatcher) {
        coroutineContext.ensureActive()

        val trimmedBusinessId = session.businessId.trim()
        val trimmedUserId = session.ownerId.trim()
        if (trimmedBusinessId.isEmpty() || trimmedUserId.isEmpty()) {
            return@withContext 0
        }

        val liveSession = sessionProvider()
        if (liveSession == null ||
            liveSession.businessId.trim() != trimmedBusinessId ||
            liveSession.ownerId.trim() != trimmedUserId
        ) {
            return@withContext 0
        }

        val queuedJobs = try {
            withDbLock {
                database.runInTransaction(
                    Callable {
                        val authResult = authHelper.authorizeActiveUserSync(
                            session = liveSession,
                            targetBusinessId = trimmedBusinessId,
                            requireOwner = false
                        )
                        val auth = (authResult as? M603AuthSyncResult.Authorized)
                            ?: return@Callable emptyList()
                        exportJobDao.listQueuedByBusinessAndUserSync(
                            businessId = auth.businessId,
                            userId = auth.actorId
                        )
                    }
                )
            }
        } catch (e: CancellationException) {
            throw e
        } catch (_: DatabaseMaintenanceInProgressException) {
            return@withContext 0
        } catch (_: Exception) {
            return@withContext 0
        }

        var resumedCount = 0
        for (job in queuedJobs) {
            if (activeJobExecutionLocks[job.id]?.isLocked == true) {
                continue
            }
            val stillQueued = runCatching {
                withDbLock {
                    database.runInTransaction(
                        Callable {
                            exportJobDao.getByIdSync(job.businessId, job.id)?.status == ExportJobEntity.STATUS_QUEUED
                        }
                    )
                }
            }.getOrDefault(false)
            if (!stillQueued) {
                continue
            }
            val woken = runCatching {
                workScheduler.wakeUpQueuedExportJob(
                    businessId = job.businessId,
                    jobId = job.id
                )
                true
            }.getOrDefault(false)
            if (woken) {
                resumedCount++
            }
        }
        resumedCount
    }

    override fun observeExportJobs(
        session: AuthenticatedOwnerSession,
        targetBusinessId: String,
        limit: Int
    ): Flow<List<ExportJobRecord>> {
        val trimmedBusinessId = targetBusinessId.trim()
        val effectiveLimit = limit.coerceIn(1, 200)
        return combine(
            exportJobDao.observeByBusiness(trimmedBusinessId),
            dataExportFileDao.observeByBusiness(trimmedBusinessId)
        ) { jobs, files ->
            if (trimmedBusinessId.isEmpty() || session.businessId.trim() != trimmedBusinessId) {
                return@combine emptyList()
            }
            val authResult = runCatching {
                database.runInTransaction(
                    Callable {
                        val auth = authHelper.authorizeActiveUserSync(
                            session = session,
                            targetBusinessId = trimmedBusinessId,
                            requireOwner = false
                        ) as? M603AuthSyncResult.Authorized ?: return@Callable null
                        if (auth.actorRole == UserRole.EMPLOYEE) {
                            val perm = userPermissionDao.getPermissionSync(
                                businessId = auth.businessId,
                                userId = auth.actorId,
                                permissionCode = PermissionCode.REPORT_VIEW.name
                            )
                            if (perm == null || perm.isAllowed != 1) return@Callable null
                        }
                        auth.actorRole
                    }
                )
            }.getOrNull() ?: return@combine emptyList()

            val fileByJobId = files.associateBy { it.exportJobId }
            jobs.asSequence()
                .filter { authResult == UserRole.OWNER || it.exportType == ReportExportType.REPORT.name }
                .take(effectiveLimit)
                .map { entity ->
                    entity.toDomainRecord(file = fileByJobId[entity.id]?.toDomainRecord())
                }
                .toList()
        }.flowOn(ioDispatcher)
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

                    val filesByJobId = dataExportFileDao.listByBusinessSync(auth.businessId)
                        .associateBy { it.exportJobId }

                    exportJobDao.listByBusinessSync(
                        businessId = auth.businessId,
                        limit = limit.coerceIn(1, 200),
                        offset = offset.coerceAtLeast(0)
                    ).filter {
                        auth.actorRole == UserRole.OWNER || it.exportType == ReportExportType.REPORT.name
                    }.map { job ->
                        job.toDomainRecord(file = filesByJobId[job.id]?.toDomainRecord())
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
                            file.toDomainRecord()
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

        runCatching {
            cleanupCoordinationLock(trimmedBusinessId).withLock {
                val (trackedFileNames, activeJobs) = withDbLock {
                    database.runInTransaction(
                        Callable {
                            val tracked = dataExportFileDao.listByBusinessSync(trimmedBusinessId)
                                .map { it.fileName }
                                .toSet()
                            val active = exportJobDao.listActiveByBusinessSync(trimmedBusinessId)
                            tracked to active
                        }
                    )
                }

                val protectedInProcess = activeWritingPaths.toSet()
                val activeJobTokens = activeJobs.map { sanitizeJobToken(it.id) }

                var deletedCount = 0
                exportsDir.listFiles()?.forEach { file ->
                    if (!file.isFile) return@forEach

                    val canonical = runCatching { file.canonicalPath }.getOrNull()
                    if (canonical != null && canonical in protectedInProcess) {
                        return@forEach
                    }
                    if (file.name in trackedFileNames) {
                        return@forEach
                    }
                    val belongsToActiveDbJob = activeJobTokens.any { token ->
                        file.name.contains("_$token.")
                    }
                    if (belongsToActiveDbJob) {
                        return@forEach
                    }

                    if (runCatching { file.delete() }.getOrDefault(false)) {
                        deletedCount++
                    }
                }
                deletedCount
            }
        }.getOrDefault(0)
    }

    private fun revalidateWorkerAuthorizationSync(job: ExportJobEntity): WorkerAuthCheck {
        val currentSession = sessionProvider()
            ?: return WorkerAuthCheck.AwaitingAuthentication
        if (currentSession.businessId.trim() != job.businessId ||
            currentSession.ownerId.trim() != job.requestedByUserId
        ) {
            return WorkerAuthCheck.Denied("Sesi atau tenant aktif tidak lagi cocok dengan pembuat ekspor.")
        }

        val authResult = authHelper.authorizeActiveUserSync(
            session = currentSession,
            targetBusinessId = job.businessId,
            requireOwner = false
        )
        val auth = when (authResult) {
            is M603AuthSyncResult.Authorized -> authResult
            is M603AuthSyncResult.Denied -> {
                return WorkerAuthCheck.Denied("Validasi ulang sesi/pengguna di worker gagal.")
            }
        }

        val exportType = runCatching { ReportExportType.valueOf(job.exportType) }.getOrNull()
        if (auth.actorRole == UserRole.EMPLOYEE) {
            val perm = userPermissionDao.getPermissionSync(
                businessId = auth.businessId,
                userId = auth.actorId,
                permissionCode = PermissionCode.REPORT_VIEW.name
            )
            if (perm == null || perm.isAllowed != 1 || exportType != ReportExportType.REPORT) {
                return WorkerAuthCheck.Denied("Izin ekspor karyawan telah dicabut atau tidak valid.")
            }
        }

        val business = businessDao.getBusinessByIdSync(auth.businessId)
            ?: return WorkerAuthCheck.Denied("Bisnis tidak ditemukan.")

        return WorkerAuthCheck.Authorized(
            session = currentSession,
            businessName = business.businessName,
            actorRole = auth.actorRole
        )
    }

    private fun parseSnapshotSpec(job: ExportJobEntity): ParsedSnapshotSpec? {
        return runCatching {
            val json = JSONObject(job.filterSnapshot)
            val exportType = ReportExportType.valueOf(job.exportType)
            val format = ReportExportFormat.valueOf(job.fileFormat)
            val period = ReportPeriod.valueOf(json.getString("period"))
            val startUtc = json.getLong("start_utc")
            val endUtc = json.getLong("end_utc")
            val dateRange = DateRange(startUtcMillis = startUtc, endUtcMillis = endUtc)
            if (!dateRange.isValid()) return null
            ParsedSnapshotSpec(
                exportType = exportType,
                format = format,
                period = period,
                dateRange = dateRange
            )
        }.getOrNull()
    }

    private fun buildInternalFileName(
        exportType: ReportExportType,
        createdAt: Long,
        jobId: String,
        format: ReportExportFormat
    ): String {
        val token = sanitizeJobToken(jobId)
        return "zamira_${exportType.name.lowercase()}_${createdAt}_$token.${format.extension}"
    }

    private fun sanitizeJobToken(jobId: String): String =
        jobId.replace(Regex("[^a-zA-Z0-9_-]"), "_")

    private fun resolveSafeInternalExportFile(businessId: String, relativePath: String): File? {
        val trimmed = relativePath.trim()
        if (trimmed.isEmpty() || trimmed.startsWith("/") || trimmed.contains("..") || trimmed.contains("://")) {
            return null
        }
        val expectedDir = File(context.filesDir, "exports/$businessId").canonicalFile
        val target = File(context.filesDir, trimmed).canonicalFile
        val expectedPrefix = expectedDir.path.trimEnd(File.separatorChar) + File.separatorChar
        return if (target.path.startsWith(expectedPrefix)) target else null
    }

    private fun deleteLeftoverTempFilesForJob(businessId: String, jobId: String) {
        val exportsDir = File(context.filesDir, "exports/$businessId")
        if (!exportsDir.exists() || !exportsDir.isDirectory) return
        val token = sanitizeJobToken(jobId)
        val trackedFileNames = runCatching {
            database.runInTransaction(
                Callable {
                    dataExportFileDao.listByBusinessSync(businessId).map { it.fileName }.toSet()
                }
            )
        }.getOrDefault(emptySet())

        exportsDir.listFiles()?.forEach { file ->
            if (file.isFile &&
                file.name.endsWith(".tmp") &&
                file.name.contains("_$token.") &&
                file.name !in trackedFileNames
            ) {
                runCatching { file.delete() }
            }
        }
    }

    private fun computeStreamingFileDigestAndSize(file: File): Pair<Long, String> {
        FileInputStream(file).use { input ->
            return computeStreamingDigestAndSize(input)
        }
    }

    private inline fun computeStreamingDigestAndSize(
        input: InputStream,
        onChunk: () -> Unit = {}
    ): Pair<Long, String> {
        val digest = MessageDigest.getInstance("SHA-256")
        val buffer = ByteArray(STREAM_BUFFER_SIZE)
        var totalBytes = 0L
        while (true) {
            onChunk()
            val read = input.read(buffer)
            if (read <= 0) break
            digest.update(buffer, 0, read)
            totalBytes += read
        }
        val hex = digest.digest().joinToString("") { "%02x".format(it) }
        return totalBytes to hex
    }

    private suspend fun preparePaginatedExportData(
        session: AuthenticatedOwnerSession,
        businessId: String,
        businessName: String,
        exportType: ReportExportType,
        period: ReportPeriod,
        dateRange: DateRange
    ): Triple<String, List<String>, Sequence<List<List<String>>>> {
        val start = dateRange.startUtcMillis
        val end = dateRange.endUtcMillis

        return when (exportType) {
            ReportExportType.REPORT -> {
                val reportRes = reportRepository.getBusinessReport(
                    session = session,
                    targetBusinessId = businessId,
                    period = period,
                    customRange = dateRange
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
                    "Laporan Bisnis $businessName (${period.name})",
                    listOf("Kategori", "Metrik", "Nilai"),
                    sequenceOf(rows)
                )
            }

            ReportExportType.ORDERS -> {
                val pages = paginatedSequence { limit, offset ->
                    reportReadDao.listOrdersInRangePagedSync(businessId, start, end, limit, offset)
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
                    "Ekspor Pesanan $businessName",
                    listOf("No. Pesanan", "ID Pelanggan", "Status Pesanan", "Status Pembayaran", "Subtotal", "Diskon", "Biaya Tambahan", "Grand Total", "Dibuat (UTC)"),
                    pages
                )
            }

            ReportExportType.PAYMENTS -> {
                val pages = paginatedSequence { limit, offset ->
                    reportReadDao.listPaymentsInRangePagedSync(businessId, start, end, limit, offset)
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
                    "Ekspor Pembayaran $businessName",
                    listOf("No. Pembayaran", "Status", "Tipe Pembayar", "Diterima", "Kembalian", "Diterima Bersih", "Waktu Terima (UTC)", "Waktu Konfirmasi (UTC)"),
                    pages
                )
            }

            ReportExportType.CUSTOMERS -> {
                val pages = paginatedSequence { limit, offset ->
                    reportReadDao.listCustomersInRangePagedSync(businessId, start, end, limit, offset)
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
                    "Ekspor Pelanggan $businessName",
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
                    exportJobDao.markActiveJobFailedSync(
                        jobId = jobId,
                        businessId = businessId,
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

    private fun ExportJobEntity.toDomainRecord(file: DataFileRecord?): ExportJobRecord {
        return ExportJobRecord(
            id = id,
            businessId = businessId,
            exportType = runCatching { ReportExportType.valueOf(exportType) }
                .getOrElse { ReportExportType.REPORT },
            fileFormat = runCatching { ReportExportFormat.valueOf(fileFormat) }
                .getOrElse { ReportExportFormat.CSV },
            filterSnapshotJson = filterSnapshot,
            status = status,
            createdAt = createdAt,
            completedAtUtc = completedAtUtc,
            file = file
        )
    }

    private fun DataExportFileEntity.toDomainRecord(): DataFileRecord {
        return DataFileRecord(
            id = id,
            jobId = exportJobId,
            fileName = fileName,
            filePath = filePath,
            fileSizeBytes = fileSizeBytes,
            checksumSha256 = checksumSha256,
            createdAt = createdAt
        )
    }

    private class CountingPassThroughOutputStream(
        val underlyingFos: FileOutputStream
    ) : FilterOutputStream(underlyingFos) {
        var bytesWritten: Long = 0L
            private set

        override fun write(b: Int) {
            out.write(b)
            bytesWritten++
        }

        override fun write(b: ByteArray, off: Int, len: Int) {
            out.write(b, off, len)
            bytesWritten += len
        }
    }

    private sealed interface QueueResult {
        data class Denied(val result: ExportResult) : QueueResult
        data class Created(val jobRecord: ExportJobRecord) : QueueResult
    }

    private sealed interface ClaimOutcome {
        data object NotFound : ClaimOutcome
        data object AlreadyRunning : ClaimOutcome
        data object AlreadyFailed : ClaimOutcome
        data object AwaitingAuthentication : ClaimOutcome
        data class AlreadyCompleted(val job: ExportJobRecord, val file: DataFileRecord) : ClaimOutcome
        data class Failed(val message: String) : ClaimOutcome
        data class Claimed(
            val job: ExportJobEntity,
            val activeContext: WorkerAuthCheck.Authorized,
            val spec: ParsedSnapshotSpec
        ) : ClaimOutcome
    }

    private sealed interface CommitOutcome {
        data class AlreadyDone(val job: ExportJobRecord, val file: DataFileRecord) : CommitOutcome
        data class Committed(val job: ExportJobRecord, val file: DataFileRecord) : CommitOutcome
    }

    private sealed interface WorkerAuthCheck {
        data object AwaitingAuthentication : WorkerAuthCheck
        data class Authorized(
            val session: AuthenticatedOwnerSession,
            val businessName: String,
            val actorRole: UserRole
        ) : WorkerAuthCheck

        data class Denied(val reason: String) : WorkerAuthCheck
    }

    private data class ParsedSnapshotSpec(
        val exportType: ReportExportType,
        val format: ReportExportFormat,
        val period: ReportPeriod,
        val dateRange: DateRange
    )

    private sealed interface SafLookupResult {
        data class Denied(val result: SafCopyResult) : SafLookupResult
        data class Found(val businessId: String, val file: DataFileRecord) : SafLookupResult
    }

    companion object {
        private const val EXPORT_PAGE_SIZE = 200
        private const val STREAM_BUFFER_SIZE = 64 * 1024

        private val activeJobExecutionLocks = ConcurrentHashMap<String, Mutex>()
        private val businessCleanupLocks = ConcurrentHashMap<String, Mutex>()
        private val activeWritingPaths = ConcurrentHashMap.newKeySet<String>()

        private fun jobExecutionMutex(jobId: String): Mutex =
            activeJobExecutionLocks.computeIfAbsent(jobId) { Mutex() }

        private fun cleanupCoordinationLock(businessId: String): Mutex =
            businessCleanupLocks.computeIfAbsent(businessId) { Mutex() }
    }
}
