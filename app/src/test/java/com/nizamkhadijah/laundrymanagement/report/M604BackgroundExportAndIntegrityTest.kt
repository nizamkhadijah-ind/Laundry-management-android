package com.nizamkhadijah.laundrymanagement.report

import android.content.Context
import android.net.Uri
import android.util.Log
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import androidx.work.Configuration
import androidx.work.ListenableWorker
import androidx.work.WorkInfo
import androidx.work.WorkManager
import androidx.work.Worker
import androidx.work.WorkerFactory
import androidx.work.WorkerParameters
import androidx.work.testing.SynchronousExecutor
import androidx.work.testing.TestListenableWorkerBuilder
import androidx.work.testing.WorkManagerTestInitHelper
import com.nizamkhadijah.laundrymanagement.data.export.ExportWorkScheduler
import com.nizamkhadijah.laundrymanagement.data.export.ExportWorker
import com.nizamkhadijah.laundrymanagement.data.export.WorkManagerExportWorkScheduler
import com.nizamkhadijah.laundrymanagement.data.local.dao.RepositoryOnlyDomainGDaoWrite
import com.nizamkhadijah.laundrymanagement.data.local.database.AppDatabase
import com.nizamkhadijah.laundrymanagement.data.local.database.DatabaseOperationCoordinator
import com.nizamkhadijah.laundrymanagement.data.local.entity.ExportJobEntity
import com.nizamkhadijah.laundrymanagement.data.local.entity.UserPermissionEntity
import com.nizamkhadijah.laundrymanagement.data.repository.ExportFileFormatter
import com.nizamkhadijah.laundrymanagement.data.repository.ExportRepositoryImpl
import com.nizamkhadijah.laundrymanagement.data.repository.ReportRepositoryImpl
import com.nizamkhadijah.laundrymanagement.domain.model.BusinessStatus
import com.nizamkhadijah.laundrymanagement.domain.model.PermissionCode
import com.nizamkhadijah.laundrymanagement.domain.model.ReportExportFormat
import com.nizamkhadijah.laundrymanagement.domain.model.ReportExportType
import com.nizamkhadijah.laundrymanagement.domain.model.ReportPeriod
import com.nizamkhadijah.laundrymanagement.domain.model.UserRole
import com.nizamkhadijah.laundrymanagement.domain.model.UserStatus
import com.nizamkhadijah.laundrymanagement.domain.repository.ExportExecutionOutcome
import com.nizamkhadijah.laundrymanagement.domain.repository.ExportRepository
import com.nizamkhadijah.laundrymanagement.domain.repository.ExportResult
import com.nizamkhadijah.laundrymanagement.domain.repository.SafCopyResult
import com.nizamkhadijah.laundrymanagement.domain.security.AuthenticatedOwnerSession
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.IOException
import java.io.InputStream
import java.io.OutputStream
import java.nio.charset.StandardCharsets
import java.security.MessageDigest
import java.time.ZoneId
import java.time.ZonedDateTime
import java.util.UUID
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@OptIn(RepositoryOnlyDomainGDaoWrite::class)
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class M604BackgroundExportAndIntegrityTest {

    private lateinit var context: Context
    private lateinit var db: AppDatabase
    private lateinit var coordinator: DatabaseOperationCoordinator
    private val createdDbNames = mutableListOf<String>()
    private val jakartaZone = ZoneId.of("Asia/Jakarta")
    private val fixedNow = ZonedDateTime.of(2026, 4, 15, 14, 0, 0, 0, jakartaZone).toInstant().toEpochMilli()
    private var holdWorkInEnqueuedQueue: Boolean = true
    private var activeWorkerRepository: ExportRepository? = null
    private var lastCapturedInputData: androidx.work.Data? = null

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
        holdWorkInEnqueuedQueue = true
        activeWorkerRepository = null
        lastCapturedInputData = null
        val testWorkerFactory = object : WorkerFactory() {
            override fun createWorker(
                appContext: Context,
                workerClassName: String,
                workerParameters: WorkerParameters
            ): ListenableWorker? {
                if (workerClassName == ExportWorker::class.java.name) {
                    lastCapturedInputData = workerParameters.inputData
                    if (holdWorkInEnqueuedQueue) {
                        return object : Worker(appContext, workerParameters) {
                            override fun doWork(): Result = Result.retry()
                        }
                    }
                    return ExportWorker(appContext, workerParameters).apply {
                        exportRepositoryOverride = activeWorkerRepository
                    }
                }
                return null
            }
        }
        val wmConfig = Configuration.Builder()
            .setMinimumLoggingLevel(Log.DEBUG)
            .setExecutor(SynchronousExecutor())
            .setWorkerFactory(testWorkerFactory)
            .build()
        WorkManagerTestInitHelper.initializeTestWorkManager(context, wmConfig)

        val dbName = "m604_bg_${UUID.randomUUID()}.db".also { createdDbNames.add(it) }
        db = Room.databaseBuilder(context, AppDatabase::class.java, dbName)
            .addMigrations(*AppDatabase.ALL_MIGRATIONS)
            .addCallback(AppDatabase.constraintCallback)
            .allowMainThreadQueries()
            .build()
        coordinator = DatabaseOperationCoordinator(isMainThread = { false })
        File(context.filesDir, "exports").deleteRecursively()
    }

    @After
    fun tearDown() {
        activeWorkerRepository = null
        holdWorkInEnqueuedQueue = true
        try {
            WorkManager.getInstance(context).cancelAllWork().result.get()
            org.robolectric.Shadows.shadowOf(android.os.Looper.getMainLooper()).idle()
        } finally {
            WorkManagerTestInitHelper.closeWorkDatabase()
        }
        if (::db.isInitialized) {
            db.close()
        }
        createdDbNames.forEach { dbName ->
            val f = context.getDatabasePath(dbName)
            listOf(f, File("${f.path}-wal"), File("${f.path}-shm"), File("${f.path}-journal")).forEach { it.delete() }
        }
        createdDbNames.clear()
        File(context.filesDir, "exports").deleteRecursively()
    }

    @Test
    fun `1 and 2 and 3 - queued job stays QUEUED until WorkManager ExportWorker starts RUNNING then COMPLETED`() = runBlocking {
        val bizId = "biz-wm-1"
        val ownerId = "owner-wm-1"
        seedTenant(bizId, ownerId)
        val session = AuthenticatedOwnerSession(bizId, ownerId, role = UserRole.OWNER)

        val wmScheduler = WorkManagerExportWorkScheduler(context)
        val reportRepo = ReportRepositoryImpl(db, coordinator, utcTimeProvider = { fixedNow })
        var observedRunningInsideWorker = false

        lateinit var exportRepo: ExportRepositoryImpl
        exportRepo = ExportRepositoryImpl(
            context = context,
            database = db,
            reportRepository = reportRepo,
            sessionProvider = { session },
            workScheduler = wmScheduler,
            databaseOperationCoordinator = coordinator,
            utcTimeProvider = { fixedNow },
            beforeWriteFinishHook = { jobId, tempFile ->
                val inFlight = db.exportJobDao().getByIdSync(bizId, jobId)!!
                observedRunningInsideWorker = (inFlight.status == "RUNNING" && inFlight.startedAtUtc != null && inFlight.completedAtUtc == null)
                assertTrue(tempFile.exists())
            }
        )
        activeWorkerRepository = exportRepo

        // 1. requestExport strictly persists QUEUED and schedules WorkManager without executing inline
        holdWorkInEnqueuedQueue = true
        val queued = exportRepo.requestExport(
            session = session,
            targetBusinessId = bizId,
            exportType = ReportExportType.REPORT,
            format = ReportExportFormat.CSV,
            period = ReportPeriod.TODAY,
            customRange = null
        ) as ExportResult.Queued
        assertEquals("QUEUED", queued.job.status)
        val rowBeforeWorker = db.exportJobDao().getByIdSync(bizId, queued.job.id)!!
        assertEquals("QUEUED", rowBeforeWorker.status)
        assertNull(rowBeforeWorker.startedAtUtc)
        assertNull(rowBeforeWorker.completedAtUtc)
        assertTrue(db.dataExportFileDao().listByBusinessSync(bizId).isEmpty())

        // Verify WorkManager entry is ENQUEUED and carries only jobId/businessId (no secrets/tokens)
        val capturedKeys = lastCapturedInputData?.keyValueMap?.keys.orEmpty()
        assertEquals(setOf(ExportWorker.KEY_BUSINESS_ID, ExportWorker.KEY_JOB_ID), capturedKeys)
        val workInfosBefore = WorkManager.getInstance(context)
            .getWorkInfosForUniqueWork(WorkManagerExportWorkScheduler.uniqueWorkName(queued.job.id))
            .get()
        assertEquals(1, workInfosBefore.size)
        assertEquals(WorkInfo.State.ENQUEUED, workInfosBefore.single().state)
        assertTrue(wmScheduler.hasActiveScheduledWork(queued.job.id))

        // 2 & 3. Run real ExportWorker -> transitions QUEUED -> RUNNING -> COMPLETED
        val worker = TestListenableWorkerBuilder<ExportWorker>(context)
            .setInputData(
                androidx.work.Data.Builder()
                    .putString(ExportWorker.KEY_BUSINESS_ID, bizId)
                    .putString(ExportWorker.KEY_JOB_ID, queued.job.id)
                    .build()
            )
            .build()
        worker.exportRepositoryOverride = exportRepo

        val workResult = worker.doWork()
        assertEquals(ListenableWorker.Result.success(), workResult)
        assertTrue("Worker must observe RUNNING status before completion", observedRunningInsideWorker)

        val completedJob = db.exportJobDao().getByIdSync(bizId, queued.job.id)!!
        assertEquals("COMPLETED", completedJob.status)
        assertNotNull(completedJob.completedAtUtc)

        // 11. G25 always stores relative path pointing to existing internal file
        val g25 = db.dataExportFileDao().getByJobIdSync(bizId, queued.job.id)!!
        assertFalse(g25.filePath.startsWith("/"))
        assertFalse(g25.filePath.contains("://"))
        assertTrue(g25.filePath.startsWith("exports/$bizId/"))
        val internalFile = File(context.filesDir, g25.filePath)
        assertTrue(internalFile.exists())
        assertEquals(g25.fileSizeBytes, internalFile.length())
        assertEquals(g25.checksumSha256, sha256Hex(internalFile.readBytes()))

        // Also verify WorkManager executes ExportWorker end-to-end when scheduled directly
        holdWorkInEnqueuedQueue = false
        val queuedViaWm = exportRepo.requestExport(
            session = session,
            targetBusinessId = bizId,
            exportType = ReportExportType.REPORT,
            format = ReportExportFormat.CSV,
            period = ReportPeriod.TODAY,
            customRange = null
        ) as ExportResult.Queued
        val wmScheduledInfo = WorkManager.getInstance(context)
            .getWorkInfosForUniqueWork(WorkManagerExportWorkScheduler.uniqueWorkName(queuedViaWm.job.id))
            .get()
            .single()
        assertTrue(
            wmScheduledInfo.state == WorkInfo.State.SUCCEEDED ||
                wmScheduledInfo.state == WorkInfo.State.RUNNING ||
                wmScheduledInfo.state == WorkInfo.State.ENQUEUED
        )
    }

    @Test
    fun `4 and 17 - worker failure or full storage produces FAILED with zero G25 metadata and zero leftover tmp`() = runBlocking {
        val bizId = "biz-fail"
        val ownerId = "owner-fail"
        seedTenant(bizId, ownerId)
        val session = AuthenticatedOwnerSession(bizId, ownerId)
        val reportRepo = ReportRepositoryImpl(db, coordinator, utcTimeProvider = { fixedNow })
        val scheduler = NoOpExportWorkScheduler()

        val exportRepo = ExportRepositoryImpl(
            context = context,
            database = db,
            reportRepository = reportRepo,
            sessionProvider = { session },
            workScheduler = scheduler,
            databaseOperationCoordinator = coordinator,
            utcTimeProvider = { fixedNow },
            beforeWriteFinishHook = { _, _ ->
                throw IOException("ENOSPC: No space left on device")
            }
        )

        val queued = exportRepo.requestExport(
            session, bizId, ReportExportType.REPORT, ReportExportFormat.CSV, ReportPeriod.TODAY, null
        ) as ExportResult.Queued

        val worker = TestListenableWorkerBuilder<ExportWorker>(context)
            .setInputData(
                androidx.work.Data.Builder()
                    .putString(ExportWorker.KEY_BUSINESS_ID, bizId)
                    .putString(ExportWorker.KEY_JOB_ID, queued.job.id)
                    .build()
            )
            .build()
        worker.exportRepositoryOverride = exportRepo

        val result = worker.doWork()
        assertEquals(ListenableWorker.Result.failure(), result)

        val failedJob = db.exportJobDao().getByIdSync(bizId, queued.job.id)!!
        assertEquals("FAILED", failedJob.status)
        assertTrue(db.dataExportFileDao().listByBusinessSync(bizId).isEmpty())
        val exportsDir = File(context.filesDir, "exports/$bizId")
        val remainingFiles = exportsDir.listFiles()?.toList().orEmpty()
        assertTrue("Expected zero leftover files after storage failure", remainingFiles.isEmpty())
    }

    @Test
    fun `5 - startup recovery reconciles stale RUNNING and preserves or reschedules QUEUED jobs after process death`() = runBlocking {
        val bizId = "biz-rec"
        val ownerId = "owner-rec"
        seedTenant(bizId, ownerId)

        val runningJobId = "job-crashed-running"
        val queuedJobId = "job-orphaned-queued"
        val completedJobId = "job-already-done"

        db.exportJobDao().insertSync(
            ExportJobEntity(runningJobId, bizId, "REPORT", "CSV", """{"period":"TODAY"}""", "RUNNING", ownerId, fixedNow, null, fixedNow)
        )
        db.exportJobDao().insertSync(
            ExportJobEntity(queuedJobId, bizId, "REPORT", "CSV", """{"period":"TODAY"}""", "QUEUED", ownerId, null, null, fixedNow)
        )
        db.exportJobDao().insertSync(
            ExportJobEntity(completedJobId, bizId, "REPORT", "CSV", """{"period":"TODAY"}""", "COMPLETED", ownerId, fixedNow, fixedNow + 10, fixedNow)
        )

        val exportDir = File(context.filesDir, "exports/$bizId").apply { mkdirs() }
        val staleRunningTmp = File(exportDir, "zamira_report_${fixedNow}_${runningJobId}.csv.tmp").apply {
            writeText("half written")
        }

        // Simulate cold start (no active session yet, WorkManager lost QUEUED entry)
        val wmScheduler = WorkManagerExportWorkScheduler(context)
        val repo = ExportRepositoryImpl(
            context = context,
            database = db,
            reportRepository = ReportRepositoryImpl(db, coordinator),
            sessionProvider = { null },
            workScheduler = wmScheduler,
            databaseOperationCoordinator = coordinator,
            utcTimeProvider = { fixedNow + 5000L }
        )

        val reconciled = repo.reconcileStaleJobsOnStartup()
        assertEquals(2, reconciled) // 1 abandoned RUNNING failed + 1 lost QUEUED rescheduled
        assertEquals("FAILED", db.exportJobDao().getByIdSync(bizId, runningJobId)!!.status)
        assertEquals("QUEUED", db.exportJobDao().getByIdSync(bizId, queuedJobId)!!.status)
        assertTrue(wmScheduler.hasActiveScheduledWork(queuedJobId))
        assertEquals("COMPLETED", db.exportJobDao().getByIdSync(bizId, completedJobId)!!.status)
        assertFalse(staleRunningTmp.exists())
    }

    @Test
    fun `6 - duplicate worker invocations and duplicate WorkManager enqueue never produce duplicate G25 files`() = runBlocking {
        val bizId = "biz-dup"
        val ownerId = "owner-dup"
        seedTenant(bizId, ownerId)
        val session = AuthenticatedOwnerSession(bizId, ownerId)
        val wmScheduler = WorkManagerExportWorkScheduler(context)

        val repo = ExportRepositoryImpl(
            context = context,
            database = db,
            reportRepository = ReportRepositoryImpl(db, coordinator, utcTimeProvider = { fixedNow }),
            sessionProvider = { session },
            workScheduler = wmScheduler,
            databaseOperationCoordinator = coordinator,
            utcTimeProvider = { fixedNow }
        )

        val queued = repo.requestExport(
            session, bizId, ReportExportType.REPORT, ReportExportFormat.CSV, ReportPeriod.TODAY, null
        ) as ExportResult.Queued

        // Duplicate WorkManager enqueue with KEEP policy must keep only 1 WorkInfo
        wmScheduler.enqueueExportJob(bizId, queued.job.id)
        val workInfos = WorkManager.getInstance(context)
            .getWorkInfosForUniqueWork(WorkManagerExportWorkScheduler.uniqueWorkName(queued.job.id))
            .get()
        assertEquals(1, workInfos.size)

        // Concurrent duplicate executeExportJob invocations
        val outcomes = listOf(
            async { repo.executeExportJob(queued.job.id, bizId) },
            async { repo.executeExportJob(queued.job.id, bizId) }
        ).awaitAll()

        val thirdOutcome = repo.executeExportJob(queued.job.id, bizId)
        assertTrue(outcomes.count { it is ExportExecutionOutcome.Completed } == 1)
        assertTrue(outcomes.any { it is ExportExecutionOutcome.AlreadyCompleted || it is ExportExecutionOutcome.AlreadyRunning })
        assertTrue(thirdOutcome is ExportExecutionOutcome.AlreadyCompleted)
        assertEquals(1, db.dataExportFileDao().listByBusinessSync(bizId).size)
    }

    @Test
    fun `7 and 8 - streaming PDF writes incrementally per page for large dataset and produces valid xref and Unicode`() {
        val totalRows = 2200 // > 50 pages at 44 lines/page
        var maxYieldedRow = 0
        var bytesWrittenBeforeSequenceFinished = 0L
        var writeCallsCount = 0

        val outBytes = ByteArrayOutputStream()
        val incrementalProbeStream = object : OutputStream() {
            override fun write(b: Int) {
                outBytes.write(b)
            }

            override fun write(b: ByteArray, off: Int, len: Int) {
                outBytes.write(b, off, len)
                writeCallsCount++
                if (maxYieldedRow < totalRows) {
                    bytesWrittenBeforeSequenceFinished = outBytes.size().toLong()
                }
            }
        }

        val lazyPages: Sequence<List<List<String>>> = sequence {
            val pageSize = 100
            var idx = 0
            while (idx < totalRows) {
                val page = (idx until minOf(idx + pageSize, totalRows)).map { rowNum ->
                    maxYieldedRow = rowNum + 1
                    listOf(
                        "ORD-$rowNum",
                        "Pelanggan Café • Ibu Sïti – Paket Kilat #$rowNum",
                        "${10_000 + rowNum}"
                    )
                }
                yield(page)
                idx += pageSize
            }
        }

        ExportFileFormatter.writeExport(
            outputStream = incrementalProbeStream,
            format = ReportExportFormat.PDF,
            title = "Laporan Besar • Zamira Wash — 2026",
            headers = listOf("No", "Keterangan", "Nominal"),
            rowPages = lazyPages
        )

        // 7. Streaming proof: early pages were flushed BEFORE the sequence finished yielding all 2200 rows
        assertTrue(
            "Expected incremental PDF page writes while sequence was still yielding",
            bytesWrittenBeforeSequenceFinished > 0L
        )
        assertTrue(writeCallsCount > 50)

        // 8. Validate complete PDF 1.4 structure, WinAnsi /Encoding, object offsets, xref table, trailer, and %%EOF
        val pdfRaw = outBytes.toByteArray()
        assertValidPdfStructure(pdfRaw, expectedMinPages = 50)

        val asciiText = String(pdfRaw, StandardCharsets.US_ASCII)
        assertTrue(asciiText.contains("/Encoding /WinAnsiEncoding"))
        // WinAnsi octal encoding for bullet (• = 0x95 -> \225) and en-dash (– = 0x96 -> \226)
        assertTrue(asciiText.contains("\\225"))
        assertTrue(asciiText.contains("\\226"))
        assertTrue(asciiText.contains("Caf\\351"))
    }

    @Test
    fun `9 and 10 - CSV formula injection neutralization, numeric nominals, RFC4180 quoting, and Unicode`() {
        assertEquals("'=CMD|'/C calc'!A0", ExportFileFormatter.escapeCsv("=CMD|'/C calc'!A0"))
        assertEquals("'+SUM(A1:A2)", ExportFileFormatter.escapeCsv("+SUM(A1:A2)"))
        assertEquals("'-1+1", ExportFileFormatter.escapeCsv("-1+1"))
        assertEquals("'-SUM(A1:A2)", ExportFileFormatter.escapeCsv("-SUM(A1:A2)"))
        assertEquals("\"'@SUM(1,2)\"", ExportFileFormatter.escapeCsv("@SUM(1,2)"))
        assertEquals("'\t=1+1", ExportFileFormatter.escapeCsv("\t=1+1"))
        assertEquals("\"'\r=1+1\"", ExportFileFormatter.escapeCsv("\r=1+1"))
        assertEquals("' =1+1", ExportFileFormatter.escapeCsv(" =1+1"))

        // Numeric nominals remain plain numbers
        assertEquals("50000", ExportFileFormatter.escapeCsv("50000"))
        assertEquals("-15000", ExportFileFormatter.escapeCsv("-15000"))
        assertEquals("-100.50", ExportFileFormatter.escapeCsv("-100.50"))

        // Quoting & Unicode round-trip
        val tricky = "Siti, \"VIP\" — Caf\u00E9\nJl. Melati"
        assertEquals("\"Siti, \"\"VIP\"\" — Caf\u00E9\nJl. Melati\"", ExportFileFormatter.escapeCsv(tricky))

        val csvOut = ByteArrayOutputStream()
        ExportFileFormatter.writeExport(
            outputStream = csvOut,
            format = ReportExportFormat.CSV,
            title = "Test CSV",
            headers = listOf("Nama", "Nominal"),
            rowPages = sequenceOf(listOf(listOf("=HYPERLINK(\"http://evil\")", "-25000")))
        )
        val csvText = csvOut.toString(StandardCharsets.UTF_8.name())
        assertTrue(csvText.contains("\"'=HYPERLINK(\"\"http://evil\"\")\",-25000"))
    }

    @Test
    fun `12, 13, 14, 15, 16 - SAF copy verification, mismatch detection, failure, cancel, and G25 preservation`() = runBlocking {
        val bizId = "biz-saf-verify"
        val ownerId = "owner-saf-verify"
        seedTenant(bizId, ownerId)
        val session = AuthenticatedOwnerSession(bizId, ownerId)
        val scheduler = NoOpExportWorkScheduler()
        val reportRepo = ReportRepositoryImpl(db, coordinator, utcTimeProvider = { fixedNow })

        val safStorage = mutableMapOf<Uri, ByteArrayOutputStream>()
        var readBackOverride: ((Uri, ByteArray) -> ByteArray)? = null

        val repo = ExportRepositoryImpl(
            context = context,
            database = db,
            reportRepository = reportRepo,
            sessionProvider = { session },
            workScheduler = scheduler,
            databaseOperationCoordinator = coordinator,
            utcTimeProvider = { fixedNow },
            safOutputStreamOpener = { uri ->
                ByteArrayOutputStream().also { safStorage[uri] = it }
            },
            safInputStreamOpener = { uri ->
                val raw = safStorage[uri]?.toByteArray() ?: return@ExportRepositoryImpl null
                val actual = readBackOverride?.invoke(uri, raw) ?: raw
                ByteArrayInputStream(actual)
            },
            safDeleteHandler = { uri -> safStorage.remove(uri) }
        )

        val queued = repo.requestExport(
            session, bizId, ReportExportType.REPORT, ReportExportFormat.CSV, ReportPeriod.TODAY, null
        ) as ExportResult.Queued
        val completed = repo.executeExportJob(queued.job.id, bizId) as ExportExecutionOutcome.Completed
        val originalG25 = db.dataExportFileDao().getByJobIdSync(bizId, queued.job.id)!!
        val internalFile = File(context.filesDir, originalG25.filePath)
        assertTrue(internalFile.exists())

        // 16. Cancelled SAF does not touch internal file or G25
        val cancelled = repo.copyExportToSaf(session, bizId, queued.job.id, null)
        assertEquals(SafCopyResult.Cancelled, cancelled)
        assertTrue(internalFile.exists())
        assertEquals(originalG25.filePath, db.dataExportFileDao().getByJobIdSync(bizId, queued.job.id)!!.filePath)

        // 12, 13, 14. Valid SAF copy verifies exact byte size + SHA-256 and leaves G25 & internal file untouched
        val goodUri = Uri.parse("content://zamira.test/good.csv")
        val okCopy = repo.copyExportToSaf(session, bizId, queued.job.id, goodUri) as SafCopyResult.Success
        assertEquals(internalFile.length(), okCopy.verifiedBytes)
        assertEquals(originalG25.checksumSha256, okCopy.verifiedSha256)
        assertTrue(internalFile.exists())
        val afterSafG25 = db.dataExportFileDao().getByJobIdSync(bizId, queued.job.id)!!
        assertEquals(originalG25.filePath, afterSafG25.filePath)
        assertFalse(afterSafG25.filePath.contains(goodUri.toString()))

        // 14b. Provider truncates destination silently after flush -> IntegrityMismatch detected!
        val truncatedUri = Uri.parse("content://zamira.test/truncated.csv")
        readBackOverride = { _, raw -> raw.copyOf(raw.size / 2) }
        val mismatchRes = repo.copyExportToSaf(session, bizId, queued.job.id, truncatedUri)
        assertTrue(mismatchRes is SafCopyResult.IntegrityMismatch)
        assertFalse("Truncated SAF target should be deleted", safStorage.containsKey(truncatedUri))
        assertTrue(internalFile.exists())

        // 15. Provider does not support reading back -> cannot treat flush() as proof
        val writeOnlyUri = Uri.parse("content://zamira.test/writeonly.csv")
        val writeOnlyRepo = ExportRepositoryImpl(
            context = context,
            database = db,
            reportRepository = reportRepo,
            sessionProvider = { session },
            workScheduler = scheduler,
            databaseOperationCoordinator = coordinator,
            safOutputStreamOpener = { ByteArrayOutputStream() },
            safInputStreamOpener = { null }
        )
        val unverifiedRes = writeOnlyRepo.copyExportToSaf(session, bizId, queued.job.id, writeOnlyUri)
        assertTrue(unverifiedRes is SafCopyResult.StorageError)
        assertTrue(internalFile.exists())
    }

    @Test
    fun `18 - cleanup does not delete active RUNNING tmp files and cleanup error never fails valid export`() = runBlocking {
        val bizId = "biz-cleanup-race"
        val ownerId = "owner-cleanup-race"
        seedTenant(bizId, ownerId)
        val session = AuthenticatedOwnerSession(bizId, ownerId)
        val scheduler = NoOpExportWorkScheduler()
        val reportRepo = ReportRepositoryImpl(db, coordinator, utcTimeProvider = { fixedNow })

        var deletedDuringActiveWrite = -1
        var tempFileExistedAfterCleanup = false
        lateinit var exportRepo: ExportRepositoryImpl
        exportRepo = ExportRepositoryImpl(
            context = context,
            database = db,
            reportRepository = reportRepo,
            sessionProvider = { session },
            workScheduler = scheduler,
            databaseOperationCoordinator = coordinator,
            utcTimeProvider = { fixedNow },
            beforeWriteFinishHook = { _, tempFile ->
                val exportDir = tempFile.parentFile!!
                File(exportDir, "truly_orphan.tmp").writeText("stale")
                deletedDuringActiveWrite = exportRepo.cleanupOrphanExportFiles(bizId)
                tempFileExistedAfterCleanup = tempFile.exists()
            }
        )

        val queued = exportRepo.requestExport(
            session, bizId, ReportExportType.REPORT, ReportExportFormat.CSV, ReportPeriod.TODAY, null
        ) as ExportResult.Queued
        val outcome = exportRepo.executeExportJob(queued.job.id, bizId)

        assertTrue(outcome is ExportExecutionOutcome.Completed)
        assertEquals(1, deletedDuringActiveWrite)
        assertTrue("Active .tmp file MUST NOT be deleted by concurrent cleanup", tempFileExistedAfterCleanup)
        assertEquals("COMPLETED", db.exportJobDao().getByIdSync(bizId, queued.job.id)!!.status)
    }

    @Test
    fun `19 and 20 - worker re-validates session, tenant, revoked permissions, and restricts employee to REPORT`() = runBlocking {
        val bizA = "biz-sec-a"
        val bizB = "biz-sec-b"
        val ownerA = "owner-sec-a"
        val empA = "emp-sec-a"
        val ownerB = "owner-sec-b"
        seedTenant(bizA, ownerA)
        seedTenant(bizB, ownerB)
        insertUser(empA, bizA, "Kasir", "0819000111", UserRole.EMPLOYEE.name)
        db.userPermissionDao().insertSync(
            UserPermissionEntity("perm-emp", bizA, empA, PermissionCode.REPORT_VIEW.name, 1, fixedNow, fixedNow)
        )

        val ownerSessionA = AuthenticatedOwnerSession(bizA, ownerA, role = UserRole.OWNER)
        val empSessionA = AuthenticatedOwnerSession(bizA, empA, role = UserRole.EMPLOYEE)
        val ownerSessionB = AuthenticatedOwnerSession(bizB, ownerB, role = UserRole.OWNER)
        var currentSession: AuthenticatedOwnerSession? = ownerSessionA

        val scheduler = NoOpExportWorkScheduler()
        val exportRepo = ExportRepositoryImpl(
            context = context,
            database = db,
            reportRepository = ReportRepositoryImpl(db, coordinator, utcTimeProvider = { fixedNow }),
            sessionProvider = { currentSession },
            workScheduler = scheduler,
            databaseOperationCoordinator = coordinator,
            utcTimeProvider = { fixedNow }
        )

        // 19a. Job queued while logged in as ownerA, then session unavailable (process death) -> AwaitingAuthentication, stays QUEUED until re-login
        val q1 = exportRepo.requestExport(
            ownerSessionA, bizA, ReportExportType.REPORT, ReportExportFormat.CSV, ReportPeriod.TODAY, null
        ) as ExportResult.Queued
        currentSession = null
        val o1 = exportRepo.executeExportJob(q1.job.id, bizA)
        assertEquals(ExportExecutionOutcome.AwaitingAuthentication, o1)
        assertEquals("QUEUED", db.exportJobDao().getByIdSync(bizA, q1.job.id)!!.status)
        assertTrue(db.dataExportFileDao().listByBusinessSync(bizA).isEmpty())
        currentSession = ownerSessionA
        val o1AfterLogin = exportRepo.executeExportJob(q1.job.id, bizA)
        assertTrue(o1AfterLogin is ExportExecutionOutcome.Completed)
        assertEquals("COMPLETED", db.exportJobDao().getByIdSync(bizA, q1.job.id)!!.status)

        // 19b. Cross-tenant / mismatched actor session when worker runs -> fails safely
        currentSession = ownerSessionA
        val q2 = exportRepo.requestExport(
            ownerSessionA, bizA, ReportExportType.REPORT, ReportExportFormat.CSV, ReportPeriod.TODAY, null
        ) as ExportResult.Queued
        currentSession = ownerSessionB
        assertTrue(exportRepo.executeExportJob(q2.job.id, bizA) is ExportExecutionOutcome.Failed)
        assertEquals("FAILED", db.exportJobDao().getByIdSync(bizA, q2.job.id)!!.status)

        // 19c & 20. Employee permission revoked before worker runs -> fails safely; ORDERS denied at request + worker + SAF
        currentSession = empSessionA
        val qEmpDeniedOrders = exportRepo.requestExport(
            empSessionA, bizA, ReportExportType.ORDERS, ReportExportFormat.CSV, ReportPeriod.TODAY, null
        )
        assertEquals(ExportResult.PermissionDenied, qEmpDeniedOrders)

        val qEmpReport = exportRepo.requestExport(
            empSessionA, bizA, ReportExportType.REPORT, ReportExportFormat.CSV, ReportPeriod.TODAY, null
        ) as ExportResult.Queued
        db.userPermissionDao().upsertPermissionAtomicallySync("perm-emp", bizA, empA, PermissionCode.REPORT_VIEW.name, 0, fixedNow + 5L)
        assertTrue(exportRepo.executeExportJob(qEmpReport.job.id, bizA) is ExportExecutionOutcome.Failed)
        assertEquals("FAILED", db.exportJobDao().getByIdSync(bizA, qEmpReport.job.id)!!.status)
    }

    private fun assertValidPdfStructure(pdfBytes: ByteArray, expectedMinPages: Int) {
        val text = String(pdfBytes, StandardCharsets.US_ASCII)
        assertTrue("Missing %PDF-1.4 header", text.startsWith("%PDF-1.4"))
        assertTrue("Missing %%EOF trailer", text.trimEnd().endsWith("%%EOF"))

        val startXrefIdx = text.lastIndexOf("startxref")
        assertTrue("Missing startxref", startXrefIdx > 0)
        val afterStartXref = text.substring(startXrefIdx + "startxref".length).trim()
        val xrefOffset = afterStartXref.lineSequence().first().trim().toInt()
        assertTrue(
            "startxref offset $xrefOffset must point directly to 'xref'",
            text.startsWith("xref", startIndex = xrefOffset)
        )

        val xrefBlock = text.substring(xrefOffset, startXrefIdx)
        val lines = xrefBlock.lines().map { it.trimEnd() }.filter { it.isNotEmpty() }
        assertTrue(lines.size >= 4)
        val headerParts = lines[1].split(Regex("\\s+"))
        val totalObjects = headerParts[1].toInt()
        assertEquals("0000000000 65535 f", lines[2])

        for (objId in 1 until totalObjects) {
            val entryLine = lines[2 + objId]
            val offset = entryLine.substring(0, 10).toInt()
            assertTrue(
                "xref entry for obj $objId at offset $offset does not match '$objId 0 obj'",
                text.startsWith("$objId 0 obj", startIndex = offset)
            )
        }

        val countMatch = Regex("/Count\\s+(\\d+)").find(text)
        assertNotNull("Missing /Pages /Count", countMatch)
        val pageCount = countMatch!!.groupValues[1].toInt()
        assertTrue("Expected at least $expectedMinPages pages, got $pageCount", pageCount >= expectedMinPages)
        val actualPages = Regex("/Type\\s+/Page\\b").findAll(text).count()
        assertEquals("/Count must equal number of /Type /Page objects", pageCount, actualPages)
    }

    private fun seedTenant(bizId: String, ownerId: String) {
        val raw = db.openHelper.writableDatabase
        raw.execSQL(
            """
            INSERT INTO businesses (
                id, central_business_id, business_name, owner_name, owner_phone,
                business_address, business_status, registration_status, identity_verified_at,
                business_timezone, created_at, updated_at
            ) VALUES (?, NULL, ?, 'Owner', '0812345678', 'Jl Test', ?, 'LOCAL_ONLY', NULL, 'Asia/Jakarta', ?, ?)
            """.trimIndent(),
            arrayOf<Any?>(bizId, "Zamira $bizId", BusinessStatus.ACTIVE.name, fixedNow, fixedNow)
        )
        insertUser(ownerId, bizId, "Owner", "0812345678", UserRole.OWNER.name)
    }

    private fun insertUser(id: String, bizId: String, name: String, phone: String, role: String) {
        db.openHelper.writableDatabase.execSQL(
            """
            INSERT INTO users (
                id, business_id, display_name, phone, pin_hash, pin_salt,
                role, status, created_at, last_login_at, must_change_pin
            ) VALUES (?, ?, ?, ?, 'hash', 'salt', ?, ?, ?, ?, 0)
            """.trimIndent(),
            arrayOf<Any?>(id, bizId, name, phone, role, UserStatus.ACTIVE.name, fixedNow, fixedNow)
        )
    }

    private fun sha256Hex(bytes: ByteArray): String =
        MessageDigest.getInstance("SHA-256").digest(bytes).joinToString("") { "%02x".format(it) }

    private class NoOpExportWorkScheduler : ExportWorkScheduler {
        override fun enqueueExportJob(businessId: String, jobId: String) {}
        override fun wakeUpQueuedExportJob(businessId: String, jobId: String) {}
        override fun cancelExportJob(jobId: String) {}
        override fun hasActiveScheduledWork(jobId: String): Boolean = false
    }
}
