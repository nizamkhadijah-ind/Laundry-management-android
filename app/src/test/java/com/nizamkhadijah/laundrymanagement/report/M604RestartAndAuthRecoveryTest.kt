package com.nizamkhadijah.laundrymanagement.report

import android.content.Context
import android.os.Looper
import android.util.Log
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import androidx.work.Configuration
import androidx.work.Data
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
import com.nizamkhadijah.laundrymanagement.domain.repository.ExportResult
import com.nizamkhadijah.laundrymanagement.domain.security.ProcessAuthSessionStore
import java.io.File
import java.security.MessageDigest
import java.time.ZoneId
import java.time.ZonedDateTime
import java.util.UUID
import java.util.concurrent.ExecutorService
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.async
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
class M604RestartAndAuthRecoveryTest {

    private lateinit var context: Context
    private lateinit var db: AppDatabase
    private lateinit var coordinator: DatabaseOperationCoordinator
    private val createdDbNames = mutableListOf<String>()
    private val jakartaZone = ZoneId.of("Asia/Jakarta")
    private val fixedNow = ZonedDateTime.of(2026, 4, 15, 14, 0, 0, 0, jakartaZone).toInstant().toEpochMilli()
    private var lastCapturedInputData: Data? = null
    private var activeWorkerRepo: ExportRepositoryImpl? = null
    private var workManagerInitialized = false

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
        lastCapturedInputData = null
        activeWorkerRepo = null
        // Hold scheduled WorkManager tasks in ENQUEUED queue when activeWorkerRepo is null,
        // or execute real ExportWorker when activeWorkerRepo is provided.
        val testWorkerFactory = object : WorkerFactory() {
            override fun createWorker(
                appContext: Context,
                workerClassName: String,
                workerParameters: WorkerParameters
            ): ListenableWorker? {
                if (workerClassName == ExportWorker::class.java.name) {
                    lastCapturedInputData = workerParameters.inputData
                    val repoOverride = activeWorkerRepo
                    if (repoOverride == null) {
                        return object : Worker(appContext, workerParameters) {
                            override fun doWork(): Result = Result.retry()
                        }
                    }
                    return ExportWorker(appContext, workerParameters).apply {
                        exportRepositoryOverride = repoOverride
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
        workManagerInitialized = true

        val dbName = "m604_restart_${UUID.randomUUID()}.db".also { createdDbNames.add(it) }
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
        shutdownWorkManager()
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

    private fun shutdownWorkManager(customExecutor: ExecutorService? = null) {
        if (!workManagerInitialized) return
        try {
            WorkManager.getInstance(context).cancelAllWork().result.get()
            if (customExecutor != null) {
                customExecutor.shutdown()
                if (!customExecutor.awaitTermination(5, TimeUnit.SECONDS)) {
                    customExecutor.shutdownNow()
                    customExecutor.awaitTermination(5, TimeUnit.SECONDS)
                }
            }
            org.robolectric.Shadows.shadowOf(Looper.getMainLooper()).idle()
        } finally {
            WorkManagerTestInitHelper.closeWorkDatabase()
            workManagerInitialized = false
        }
    }

    @Test
    fun `1, 2, 3, 7, 8 - end to end process restart keeps QUEUED, retries before login, then resumes cleanly after login`() = runBlocking {
        val bizId = "biz-restart-e2e"
        val ownerId = "owner-restart-e2e"
        seedTenant(bizId, ownerId)

        // Process 1: user logs in and requests background export
        val process1SessionStore = ProcessAuthSessionStore().apply {
            markAuthenticated(bizId, ownerId, role = UserRole.OWNER)
        }
        val wmScheduler = WorkManagerExportWorkScheduler(context)
        val process1Repo = createRepo(process1SessionStore, wmScheduler)

        val queued = process1Repo.requestExport(
            session = process1SessionStore.getAuthenticatedSession()!!,
            targetBusinessId = bizId,
            exportType = ReportExportType.REPORT,
            format = ReportExportFormat.CSV,
            period = ReportPeriod.TODAY,
            customRange = null
        ) as ExportResult.Queued
        val originalSnapshot = queued.job.filterSnapshotJson

        // WorkManager input contains strictly businessId & jobId (no credentials/tokens)
        assertEquals(
            setOf(ExportWorker.KEY_BUSINESS_ID, ExportWorker.KEY_JOB_ID),
            lastCapturedInputData?.keyValueMap?.keys.orEmpty()
        )
        assertEquals("QUEUED", db.exportJobDao().getByIdSync(bizId, queued.job.id)!!.status)
        assertTrue(wmScheduler.hasActiveScheduledWork(queued.job.id))

        // Simulate OS process death & fresh cold-start process BEFORE user enters PIN again
        val process2SessionStore = ProcessAuthSessionStore()
        assertNull(process2SessionStore.getAuthenticatedSession())
        val process2Repo = createRepo(process2SessionStore, wmScheduler)

        // 1 & 7. Startup reconciliation MUST NOT mark QUEUED job FAILED and MUST NOT cancel active WorkManager work
        val reconciledBeforeLogin = process2Repo.reconcileStaleJobsOnStartup()
        assertEquals(0, reconciledBeforeLogin)
        val persistedAfterRestart = db.exportJobDao().getByIdSync(bizId, queued.job.id)!!
        assertEquals("QUEUED", persistedAfterRestart.status)
        assertNull(persistedAfterRestart.startedAtUtc)
        assertNull(persistedAfterRestart.completedAtUtc)
        assertTrue(wmScheduler.hasActiveScheduledWork(queued.job.id))
        val infosBeforeLogin = WorkManager.getInstance(context)
            .getWorkInfosForUniqueWork(WorkManagerExportWorkScheduler.uniqueWorkName(queued.job.id))
            .get()
        assertEquals(1, infosBeforeLogin.size)
        assertEquals(WorkInfo.State.ENQUEUED, infosBeforeLogin.single().state)

        // 2. Worker wakes up before login -> returns Result.retry() (AwaitingAuthentication), job stays QUEUED
        val preLoginWorker = buildExportWorker(bizId, queued.job.id, process2Repo)
        assertEquals(ListenableWorker.Result.retry(), preLoginWorker.doWork())
        val stillQueued = db.exportJobDao().getByIdSync(bizId, queued.job.id)!!
        assertEquals("QUEUED", stillQueued.status)
        assertNull(stillQueued.startedAtUtc)
        assertTrue(db.dataExportFileDao().listByBusinessSync(bizId).isEmpty())

        // 3 & 8. User logs back in -> resumeQueuedExportsForSession schedules via KEEP without creating duplicate jobs/work
        process2SessionStore.markAuthenticated(bizId, ownerId, role = UserRole.OWNER)
        val resumedFirst = process2Repo.resumeQueuedExportsForSession(process2SessionStore.getAuthenticatedSession()!!)
        val resumedSecond = process2Repo.resumeQueuedExportsForSession(process2SessionStore.getAuthenticatedSession()!!)
        assertEquals(1, resumedFirst)
        assertEquals(1, resumedSecond)
        assertEquals(1, db.exportJobDao().listByBusinessSync(bizId, 50, 0).size)

        val infosAfterResume = WorkManager.getInstance(context)
            .getWorkInfosForUniqueWork(WorkManagerExportWorkScheduler.uniqueWorkName(queued.job.id))
            .get()
        assertEquals(1, infosAfterResume.size)

        // Worker runs after authentication -> completes original job and preserves snapshot + writes verified G25
        val postLoginWorker = buildExportWorker(bizId, queued.job.id, process2Repo)
        assertEquals(ListenableWorker.Result.success(), postLoginWorker.doWork())

        val completedJob = db.exportJobDao().getByIdSync(bizId, queued.job.id)!!
        assertEquals("COMPLETED", completedJob.status)
        assertEquals(originalSnapshot, completedJob.filterSnapshot)
        val g25Files = db.dataExportFileDao().listByBusinessSync(bizId)
        assertEquals(1, g25Files.size)
        val file = File(context.filesDir, g25Files.single().filePath)
        assertTrue(file.exists())
        assertEquals(g25Files.single().fileSizeBytes, file.length())
        assertEquals(g25Files.single().checksumSha256, sha256Hex(file.readBytes()))
    }

    @Test
    fun `4 - worker fails queued job when creator user has been deactivated`() = runBlocking {
        val bizId = "biz-deact-user"
        val empId = "emp-deact"
        val ownerId = "owner-deact"
        seedTenant(bizId, ownerId)
        insertUser(empId, bizId, "Kasir Nonaktif", "0811223344", UserRole.EMPLOYEE.name)
        db.userPermissionDao().insertSync(
            UserPermissionEntity("perm-1", bizId, empId, PermissionCode.REPORT_VIEW.name, 1, fixedNow, fixedNow)
        )

        val sessionStore = ProcessAuthSessionStore().apply {
            markAuthenticated(bizId, empId, role = UserRole.EMPLOYEE)
        }
        val repo = createRepo(sessionStore, WorkManagerExportWorkScheduler(context))
        val queued = repo.requestExport(
            sessionStore.getAuthenticatedSession()!!,
            bizId,
            ReportExportType.REPORT,
            ReportExportFormat.CSV,
            ReportPeriod.TODAY,
            null
        ) as ExportResult.Queued

        // Deactivate employee in DB before worker executes
        db.openHelper.writableDatabase.execSQL(
            "UPDATE users SET status = ? WHERE id = ? AND business_id = ?",
            arrayOf<Any?>(UserStatus.INACTIVE.name, empId, bizId)
        )

        val worker = buildExportWorker(bizId, queued.job.id, repo)
        assertEquals(ListenableWorker.Result.failure(), worker.doWork())

        val failed = db.exportJobDao().getByIdSync(bizId, queued.job.id)!!
        assertEquals("FAILED", failed.status)
        assertTrue(db.dataExportFileDao().listByBusinessSync(bizId).isEmpty())
    }

    @Test
    fun `5 - worker fails queued job when employee REPORT_VIEW permission is revoked`() = runBlocking {
        val bizId = "biz-revoked-perm"
        val ownerId = "owner-perm"
        val empId = "emp-perm"
        seedTenant(bizId, ownerId)
        insertUser(empId, bizId, "Kasir Perm", "0811223355", UserRole.EMPLOYEE.name)
        db.userPermissionDao().insertSync(
            UserPermissionEntity("perm-emp-2", bizId, empId, PermissionCode.REPORT_VIEW.name, 1, fixedNow, fixedNow)
        )

        val sessionStore = ProcessAuthSessionStore().apply {
            markAuthenticated(bizId, empId, role = UserRole.EMPLOYEE)
        }
        val repo = createRepo(sessionStore, WorkManagerExportWorkScheduler(context))
        val queued = repo.requestExport(
            sessionStore.getAuthenticatedSession()!!,
            bizId,
            ReportExportType.REPORT,
            ReportExportFormat.CSV,
            ReportPeriod.TODAY,
            null
        ) as ExportResult.Queued

        // Revoke permission before worker executes
        db.userPermissionDao().upsertPermissionAtomicallySync(
            id = "perm-emp-2",
            businessId = bizId,
            userId = empId,
            permissionCode = PermissionCode.REPORT_VIEW.name,
            isAllowed = 0,
            nowUtcMillis = fixedNow + 100L
        )

        val worker = buildExportWorker(bizId, queued.job.id, repo)
        assertEquals(ListenableWorker.Result.failure(), worker.doWork())

        assertEquals("FAILED", db.exportJobDao().getByIdSync(bizId, queued.job.id)!!.status)
        assertTrue(db.dataExportFileDao().listByBusinessSync(bizId).isEmpty())
    }

    @Test
    fun `6 - different tenant cannot resume or execute another tenant queued job`() = runBlocking {
        val bizA = "biz-iso-a"
        val ownerA = "owner-iso-a"
        val bizB = "biz-iso-b"
        val ownerB = "owner-iso-b"
        seedTenant(bizA, ownerA)
        seedTenant(bizB, ownerB)

        val sessionStore = ProcessAuthSessionStore().apply {
            markAuthenticated(bizA, ownerA, role = UserRole.OWNER)
        }
        val trackingScheduler = TrackingScheduler()
        val repo = createRepo(sessionStore, trackingScheduler)

        val queuedA = repo.requestExport(
            sessionStore.getAuthenticatedSession()!!,
            bizA,
            ReportExportType.REPORT,
            ReportExportFormat.CSV,
            ReportPeriod.TODAY,
            null
        ) as ExportResult.Queued
        trackingScheduler.enqueued.clear()

        // Tenant B logs in after restart
        sessionStore.markAuthenticated(bizB, ownerB, role = UserRole.OWNER)
        val resumedForB = repo.resumeQueuedExportsForSession(sessionStore.getAuthenticatedSession()!!)
        assertEquals(0, resumedForB)
        assertTrue("Tenant B login must never enqueue Tenant A jobs", trackingScheduler.enqueued.isEmpty())

        // Tenant B also cannot execute Tenant A's job under bizB or bizA
        assertEquals(ExportExecutionOutcome.JobNotFound, repo.executeExportJob(queuedA.job.id, bizB))
        assertTrue(repo.executeExportJob(queuedA.job.id, bizA) is ExportExecutionOutcome.Failed)
        assertTrue(db.dataExportFileDao().listByBusinessSync(bizA).isEmpty())
        assertTrue(db.dataExportFileDao().listByBusinessSync(bizB).isEmpty())
    }

    @Test
    fun `7 and 8 - startup reconciliation preserves active WorkManager work and reschedules lost QUEUED work without duplicates`() = runBlocking {
        val bizId = "biz-wm-rec"
        val ownerId = "owner-wm-rec"
        seedTenant(bizId, ownerId)

        val activeJobId = "job-wm-active"
        val lostJobId = "job-wm-lost"
        db.exportJobDao().insertSync(
            ExportJobEntity(activeJobId, bizId, "REPORT", "CSV", """{"period":"TODAY"}""", "QUEUED", ownerId, null, null, fixedNow)
        )
        db.exportJobDao().insertSync(
            ExportJobEntity(lostJobId, bizId, "REPORT", "CSV", """{"period":"TODAY"}""", "QUEUED", ownerId, null, null, fixedNow)
        )

        val wmScheduler = WorkManagerExportWorkScheduler(context)
        // Schedule only activeJobId in WorkManager; simulate WorkManager losing lostJobId
        wmScheduler.enqueueExportJob(bizId, activeJobId)
        assertTrue(wmScheduler.hasActiveScheduledWork(activeJobId))
        assertFalse(wmScheduler.hasActiveScheduledWork(lostJobId))

        // Cold start without session
        val repo = createRepo(ProcessAuthSessionStore(), wmScheduler)
        val reconciled = repo.reconcileStaleJobsOnStartup()

        // Only lostJobId should have been rescheduled; activeJobId remains ENQUEUED untouched
        assertEquals(1, reconciled)
        assertEquals("QUEUED", db.exportJobDao().getByIdSync(bizId, activeJobId)!!.status)
        assertEquals("QUEUED", db.exportJobDao().getByIdSync(bizId, lostJobId)!!.status)
        assertTrue(wmScheduler.hasActiveScheduledWork(activeJobId))
        assertTrue(wmScheduler.hasActiveScheduledWork(lostJobId))

        // Calling reconciliation repeatedly never creates duplicate WorkInfos
        assertEquals(0, repo.reconcileStaleJobsOnStartup())
        val activeInfos = WorkManager.getInstance(context)
            .getWorkInfosForUniqueWork(WorkManagerExportWorkScheduler.uniqueWorkName(activeJobId))
            .get()
        val lostInfos = WorkManager.getInstance(context)
            .getWorkInfosForUniqueWork(WorkManagerExportWorkScheduler.uniqueWorkName(lostJobId))
            .get()
        assertEquals(1, activeInfos.size)
        assertEquals(1, lostInfos.size)
        assertEquals(WorkInfo.State.ENQUEUED, activeInfos.single().state)
        assertEquals(WorkInfo.State.ENQUEUED, lostInfos.single().state)
    }

    @Test
    fun `9 and 10 - abandoned RUNNING recovers to FAILED cleanly while live RUNNING and valid G25 files remain intact`() = runBlocking {
        val bizId = "biz-run-g25"
        val ownerId = "owner-run-g25"
        seedTenant(bizId, ownerId)

        val sessionStore = ProcessAuthSessionStore().apply {
            markAuthenticated(bizId, ownerId, role = UserRole.OWNER)
        }
        val wmScheduler = WorkManagerExportWorkScheduler(context)

        // First produce a real COMPLETED job with valid G25 file
        val prepRepo = createRepo(sessionStore, wmScheduler)
        val doneQueued = prepRepo.requestExport(
            sessionStore.getAuthenticatedSession()!!,
            bizId,
            ReportExportType.REPORT,
            ReportExportFormat.CSV,
            ReportPeriod.TODAY,
            null
        ) as ExportResult.Queued
        assertTrue(prepRepo.executeExportJob(doneQueued.job.id, bizId) is ExportExecutionOutcome.Completed)
        val validG25 = db.dataExportFileDao().getByJobIdSync(bizId, doneQueued.job.id)!!
        val validFile = File(context.filesDir, validG25.filePath)
        val originalBytes = validFile.readBytes()

        // Insert a crashed RUNNING job with leftover .tmp file
        val abandonedRunningId = "job-abandoned-run"
        db.exportJobDao().insertSync(
            ExportJobEntity(abandonedRunningId, bizId, "REPORT", "CSV", """{"period":"TODAY"}""", "RUNNING", ownerId, fixedNow, null, fixedNow)
        )
        val abandonedTmp = File(context.filesDir, "exports/$bizId/zamira_report_${fixedNow}_$abandonedRunningId.csv.tmp").apply {
            parentFile?.mkdirs()
            writeText("partial-crash")
        }

        // Also simulate an actively running job in THIS process whose lock is currently held
        val enteredHook = CompletableDeferred<Unit>()
        val releaseHook = CompletableDeferred<Unit>()
        var activeRepo: ExportRepositoryImpl? = null
        activeRepo = ExportRepositoryImpl(
            context = context,
            database = db,
            reportRepository = ReportRepositoryImpl(db, coordinator, utcTimeProvider = { fixedNow }),
            sessionProvider = { sessionStore.getAuthenticatedSession() },
            workScheduler = wmScheduler,
            databaseOperationCoordinator = coordinator,
            utcTimeProvider = { fixedNow + 10L },
            beforeWriteFinishHook = { _, _ ->
                enteredHook.complete(Unit)
                releaseHook.await()
            }
        )
        val liveQueued = activeRepo.requestExport(
            sessionStore.getAuthenticatedSession()!!,
            bizId,
            ReportExportType.REPORT,
            ReportExportFormat.CSV,
            ReportPeriod.TODAY,
            null
        ) as ExportResult.Queued

        val liveExecutionDeferred = async { activeRepo.executeExportJob(liveQueued.job.id, bizId) }
        enteredHook.await()

        // Run reconciliation while liveJob is actively RUNNING inside this process
        val reconciled = activeRepo.reconcileStaleJobsOnStartup()
        assertEquals(1, reconciled) // Only abandonedRunningId was reconciled; liveQueued was NOT touched
        assertEquals("FAILED", db.exportJobDao().getByIdSync(bizId, abandonedRunningId)!!.status)
        assertFalse(abandonedTmp.exists())
        assertEquals("RUNNING", db.exportJobDao().getByIdSync(bizId, liveQueued.job.id)!!.status)

        // Release live job so it finishes COMPLETED
        releaseHook.complete(Unit)
        assertTrue(liveExecutionDeferred.await() is ExportExecutionOutcome.Completed)
        assertEquals("COMPLETED", db.exportJobDao().getByIdSync(bizId, liveQueued.job.id)!!.status)

        // 10. Valid G25 metadata and physical file remained completely intact throughout reconciliation & cleanup
        prepRepo.cleanupOrphanExportFiles(bizId)
        assertEquals("COMPLETED", db.exportJobDao().getByIdSync(bizId, doneQueued.job.id)!!.status)
        assertTrue(validFile.exists())
        assertEquals(validG25.checksumSha256, sha256Hex(validFile.readBytes()))
        assertTrue(originalBytes.contentEquals(validFile.readBytes()))
    }

    @Test
    fun `11 - worker returns retry before login causing real WorkManager backoff, then login wakes up and completes immediately without waiting`() = runBlocking {
        val bizId = "biz-wakeup-real"
        val ownerId = "owner-wakeup-real"
        seedTenant(bizId, ownerId)

        val sessionStore = ProcessAuthSessionStore().apply {
            markAuthenticated(bizId, ownerId, role = UserRole.OWNER)
        }
        val wmScheduler = WorkManagerExportWorkScheduler(context)

        // Process 1 requests export while worker factory holds work in ENQUEUED (or runs before login after restart)
        activeWorkerRepo = null
        val process1Repo = createRepo(sessionStore, wmScheduler)
        val queued = process1Repo.requestExport(
            session = sessionStore.getAuthenticatedSession()!!,
            targetBusinessId = bizId,
            exportType = ReportExportType.REPORT,
            format = ReportExportFormat.CSV,
            period = ReportPeriod.TODAY,
            customRange = null
        ) as ExportResult.Queued
        val originalSnapshot = queued.job.filterSnapshotJson

        // Process restart: session cleared, real ExportWorker wired in WorkManager
        val restartedSessionStore = ProcessAuthSessionStore()
        assertNull(restartedSessionStore.getAuthenticatedSession())
        val process2Repo = createRepo(restartedSessionStore, wmScheduler)
        activeWorkerRepo = process2Repo

        // Trigger WorkManager execution while unauthenticated by replacing/enqueuing into a fresh worker attempt
        // that actually invokes ExportWorker.doWork() -> Result.retry() -> real WorkManager exponential backoff
        wmScheduler.cancelExportJob(queued.job.id)
        val beforeEnqueueMs = System.currentTimeMillis()
        wmScheduler.enqueueExportJob(bizId, queued.job.id)

        var backedOffInfo: WorkInfo? = null
        val retryDeadline = System.currentTimeMillis() + 5_000L
        while (System.currentTimeMillis() < retryDeadline) {
            org.robolectric.Shadows.shadowOf(Looper.getMainLooper()).idle()
            val candidate = WorkManager.getInstance(context)
                .getWorkInfosForUniqueWork(WorkManagerExportWorkScheduler.uniqueWorkName(queued.job.id))
                .get()
                .singleOrNull()
            if (candidate != null && candidate.state == WorkInfo.State.ENQUEUED && candidate.runAttemptCount >= 1) {
                backedOffInfo = candidate
                break
            }
            Thread.sleep(20)
        }
        assertNotNull("Expected WorkManager work to enter retry backoff before login", backedOffInfo)
        assertEquals(WorkInfo.State.ENQUEUED, backedOffInfo!!.state)
        assertTrue(
            "Expected runAttemptCount >= 1 after ExportWorker returned Result.retry()",
            backedOffInfo.runAttemptCount >= 1
        )
        assertTrue(
            "Expected WorkManager backoff delay (> 5s in future), actual=${backedOffInfo.nextScheduleTimeMillis - beforeEnqueueMs}",
            backedOffInfo.nextScheduleTimeMillis > beforeEnqueueMs + 5_000L
        )
        assertEquals("QUEUED", db.exportJobDao().getByIdSync(bizId, queued.job.id)!!.status)
        assertTrue(db.dataExportFileDao().listByBusinessSync(bizId).isEmpty())

        // User logs in -> resumeQueuedExportsForSession MUST wake up backed-off job immediately without waiting 30s backoff!
        restartedSessionStore.markAuthenticated(bizId, ownerId, role = UserRole.OWNER)
        val loginStartMs = System.currentTimeMillis()
        val resumed = process2Repo.resumeQueuedExportsForSession(restartedSessionStore.getAuthenticatedSession()!!)
        assertEquals(1, resumed)

        // Immediately (< 5s, nowhere near the 30s retry backoff) verify wake-up WorkInfo is SUCCEEDED and DB is COMPLETED,
        // while primary WorkInfo was NEVER cancelled or replaced.
        var wakeUpInfosAfterLogin: List<WorkInfo> = emptyList()
        val finishDeadline = System.currentTimeMillis() + 5_000L
        while (System.currentTimeMillis() < finishDeadline) {
            org.robolectric.Shadows.shadowOf(Looper.getMainLooper()).idle()
            wakeUpInfosAfterLogin = WorkManager.getInstance(context)
                .getWorkInfosForUniqueWork(WorkManagerExportWorkScheduler.wakeUpWorkName(queued.job.id))
                .get()
            val dbJob = db.exportJobDao().getByIdSync(bizId, queued.job.id)
            if (wakeUpInfosAfterLogin.singleOrNull()?.state == WorkInfo.State.SUCCEEDED && dbJob?.status == "COMPLETED") {
                break
            }
            Thread.sleep(20)
        }
        val elapsedAfterLoginMs = System.currentTimeMillis() - loginStartMs
        assertTrue("Expected immediate wake-up completion well before 30s backoff, took ${elapsedAfterLoginMs}ms", elapsedAfterLoginMs < 5_000L)
        assertEquals(1, wakeUpInfosAfterLogin.size)
        assertEquals(WorkInfo.State.SUCCEEDED, wakeUpInfosAfterLogin.single().state)

        val primaryInfoAfterWake = WorkManager.getInstance(context)
            .getWorkInfosForUniqueWork(WorkManagerExportWorkScheduler.uniqueWorkName(queued.job.id))
            .get()
            .single()
        assertEquals("Primary work UUID must remain intact (never REPLACEd)", backedOffInfo.id, primaryInfoAfterWake.id)
        assertTrue("Primary work must never be CANCELLED", primaryInfoAfterWake.state != WorkInfo.State.CANCELLED)

        // Simulate old primary worker eventually waking up from its backoff timer -> harmlessly exits Result.success()
        assertEquals(ListenableWorker.Result.success(), buildExportWorker(bizId, queued.job.id, process2Repo).doWork())

        val allJobs = db.exportJobDao().listByBusinessSync(bizId, 50, 0)
        assertEquals(1, allJobs.size)
        val completed = allJobs.single()
        assertEquals(queued.job.id, completed.id)
        assertEquals("COMPLETED", completed.status)
        assertEquals(originalSnapshot, completed.filterSnapshot)

        val g25Files = db.dataExportFileDao().listByBusinessSync(bizId)
        assertEquals(1, g25Files.size)
        val file = File(context.filesDir, g25Files.single().filePath)
        assertTrue(file.exists())
        assertEquals(g25Files.single().fileSizeBytes, file.length())
        assertEquals(g25Files.single().checksumSha256, sha256Hex(file.readBytes()))

        // Repeated login / repeated resume calls create zero duplicate jobs, zero duplicate files, zero duplicate G25
        val resumedAgain = process2Repo.resumeQueuedExportsForSession(restartedSessionStore.getAuthenticatedSession()!!)
        org.robolectric.Shadows.shadowOf(Looper.getMainLooper()).idle()
        assertEquals(0, resumedAgain)
        assertEquals(1, db.exportJobDao().listByBusinessSync(bizId, 50, 0).size)
        assertEquals(1, db.dataExportFileDao().listByBusinessSync(bizId).size)
        assertEquals(1, File(context.filesDir, "exports/$bizId").listFiles()?.size ?: 0)
    }

    @Test
    fun `12 - login wake-up does not cancel another validly RUNNING WorkManager job while waking backed-off job`() = runBlocking {
        val bizId = "biz-running-safe"
        val ownerId = "owner-running-safe"
        seedTenant(bizId, ownerId)

        val enteredRunning = CompletableDeferred<Unit>()
        val releaseRunning = CompletableDeferred<Unit>()

        val sessionStore = ProcessAuthSessionStore().apply {
            markAuthenticated(bizId, ownerId, role = UserRole.OWNER)
        }

        // Re-initialize WorkManager with a multi-threaded executor so jobRunning stays in REAL WorkInfo.State.RUNNING
        val executor = java.util.concurrent.Executors.newFixedThreadPool(4)
        lateinit var repo: ExportRepositoryImpl
        val multiThreadFactory = object : WorkerFactory() {
            override fun createWorker(
                appContext: Context,
                workerClassName: String,
                workerParameters: WorkerParameters
            ): ListenableWorker? {
                if (workerClassName == ExportWorker::class.java.name) {
                    return ExportWorker(appContext, workerParameters).apply {
                        exportRepositoryOverride = repo
                    }
                }
                return null
            }
        }
        shutdownWorkManager()
        WorkManagerTestInitHelper.initializeTestWorkManager(
            context,
            Configuration.Builder()
                .setMinimumLoggingLevel(Log.DEBUG)
                .setExecutor(executor)
                .setWorkerFactory(multiThreadFactory)
                .build()
        )
        workManagerInitialized = true

        try {
            val wmScheduler = WorkManagerExportWorkScheduler(context)
            repo = ExportRepositoryImpl(
                context = context,
                database = db,
                reportRepository = ReportRepositoryImpl(db, coordinator, utcTimeProvider = { fixedNow }),
                sessionProvider = { sessionStore.getAuthenticatedSession() },
                workScheduler = wmScheduler,
                databaseOperationCoordinator = coordinator,
                utcTimeProvider = { fixedNow },
                beforeWriteFinishHook = { hookJobId, _ ->
                    if (hookJobId == "job-running-concurrent") {
                        enteredRunning.complete(Unit)
                        releaseRunning.await()
                    }
                }
            )

            // Seed job-running-concurrent and let WorkManager actually enter WorkInfo.State.RUNNING
            db.exportJobDao().insertSync(
                ExportJobEntity(
                    "job-running-concurrent",
                    bizId,
                    "REPORT",
                    "CSV",
                    """{"version":1,"period":"TODAY","export_type":"REPORT","format":"CSV","timezone":"Asia/Jakarta","start_utc":${fixedNow - 3600_000},"end_utc":$fixedNow}""",
                    "QUEUED",
                    ownerId,
                    null,
                    null,
                    fixedNow
                )
            )
            wmScheduler.enqueueExportJob(bizId, "job-running-concurrent")
            enteredRunning.await()

            val runningWorkInfoBefore = WorkManager.getInstance(context)
                .getWorkInfosForUniqueWork(WorkManagerExportWorkScheduler.uniqueWorkName("job-running-concurrent"))
                .get()
                .single()
            assertEquals(WorkInfo.State.RUNNING, runningWorkInfoBefore.state)
            val originalRunningWorkerUuid = runningWorkInfoBefore.id

            // Now clear session temporarily, enqueue job-backed-off so it hits Result.retry() -> ENQUEUED backoff
            sessionStore.clear()
            db.exportJobDao().insertSync(
                ExportJobEntity(
                    "job-backed-off",
                    bizId,
                    "REPORT",
                    "CSV",
                    """{"version":1,"period":"TODAY","export_type":"REPORT","format":"CSV","timezone":"Asia/Jakarta","start_utc":${fixedNow - 3600_000},"end_utc":$fixedNow}""",
                    "QUEUED",
                    ownerId,
                    null,
                    null,
                    fixedNow + 1
                )
            )
            wmScheduler.enqueueExportJob(bizId, "job-backed-off")

            // Wait until job-backed-off completes its pre-login attempt and lands in ENQUEUED with runAttemptCount >= 1
            val backedOffDeadline = System.currentTimeMillis() + 5_000L
            var backedOffReady = false
            while (System.currentTimeMillis() < backedOffDeadline) {
                org.robolectric.Shadows.shadowOf(Looper.getMainLooper()).idle()
                val infos = WorkManager.getInstance(context)
                    .getWorkInfosForUniqueWork(WorkManagerExportWorkScheduler.uniqueWorkName("job-backed-off"))
                    .get()
                val info = infos.firstOrNull()
                if (info != null && info.state == WorkInfo.State.ENQUEUED && info.runAttemptCount >= 1) {
                    backedOffReady = true
                    break
                }
                Thread.sleep(25)
            }
            assertTrue("Expected job-backed-off to enter retry backoff before login", backedOffReady)

            // User logs in -> resumeQueuedExportsForSession wakes up job-backed-off AND wakeUpQueuedExportJob on running job does NOT cancel it!
            sessionStore.markAuthenticated(bizId, ownerId, role = UserRole.OWNER)
            wmScheduler.wakeUpQueuedExportJob(bizId, "job-running-concurrent")
            val resumed = repo.resumeQueuedExportsForSession(sessionStore.getAuthenticatedSession()!!)
            assertEquals(1, resumed)

            // Wait for job-backed-off to finish COMPLETED immediately via wakeUpWorkName while job-running-concurrent is STILL RUNNING
            val completeDeadline = System.currentTimeMillis() + 5_000L
            var backedOffCompleted = false
            while (System.currentTimeMillis() < completeDeadline) {
                org.robolectric.Shadows.shadowOf(Looper.getMainLooper()).idle()
                val jobRow = db.exportJobDao().getByIdSync(bizId, "job-backed-off")
                val info = WorkManager.getInstance(context)
                    .getWorkInfosForUniqueWork(WorkManagerExportWorkScheduler.wakeUpWorkName("job-backed-off"))
                    .get()
                    .firstOrNull()
                if (jobRow?.status == "COMPLETED" && info?.state == WorkInfo.State.SUCCEEDED) {
                    backedOffCompleted = true
                    break
                }
                Thread.sleep(25)
            }
            assertTrue("Expected job-backed-off to complete after login wake-up", backedOffCompleted)

            // Verify job-running-concurrent was NEVER cancelled and kept its exact WorkInfo UUID in RUNNING state
            val runningWorkInfoStill = WorkManager.getInstance(context)
                .getWorkInfosForUniqueWork(WorkManagerExportWorkScheduler.uniqueWorkName("job-running-concurrent"))
                .get()
                .single()
            assertEquals(WorkInfo.State.RUNNING, runningWorkInfoStill.state)
            assertEquals(originalRunningWorkerUuid, runningWorkInfoStill.id)
            assertEquals("RUNNING", db.exportJobDao().getByIdSync(bizId, "job-running-concurrent")!!.status)

            // Release job-running-concurrent and verify it finishes cleanly
            releaseRunning.complete(Unit)
            val runningDoneDeadline = System.currentTimeMillis() + 5_000L
            var runningCompleted = false
            while (System.currentTimeMillis() < runningDoneDeadline) {
                org.robolectric.Shadows.shadowOf(Looper.getMainLooper()).idle()
                val jobRow = db.exportJobDao().getByIdSync(bizId, "job-running-concurrent")
                val info = WorkManager.getInstance(context)
                    .getWorkInfosForUniqueWork(WorkManagerExportWorkScheduler.uniqueWorkName("job-running-concurrent"))
                    .get()
                    .firstOrNull()
                if (jobRow?.status == "COMPLETED" && info?.state == WorkInfo.State.SUCCEEDED) {
                    runningCompleted = true
                    break
                }
                Thread.sleep(25)
            }
            assertTrue("Expected running job to finish cleanly after release", runningCompleted)
            assertEquals(2, db.dataExportFileDao().listByBusinessSync(bizId).size)
        } finally {
            releaseRunning.complete(Unit)
            shutdownWorkManager(executor)
        }
    }

    @Test
    fun `13 - repeated logins while freshly ENQUEUED use KEEP without churning and dual workers claim atomically once`() = runBlocking {
        val bizId = "biz-dup-atomic"
        val ownerId = "owner-dup-atomic"
        seedTenant(bizId, ownerId)

        val sessionStore = ProcessAuthSessionStore().apply {
            markAuthenticated(bizId, ownerId, role = UserRole.OWNER)
        }

        // Part A: Verify WorkManagerExportWorkScheduler preserves WorkInfo UUID (KEEP) on fresh ENQUEUED work (runAttemptCount == 0)
        // when called repeatedly without backoff.
        val wmScheduler = WorkManagerExportWorkScheduler(context)
        val freshJobId = "job-fresh-keep"
        activeWorkerRepo = null
        val keepWorkName = WorkManagerExportWorkScheduler.uniqueWorkName(freshJobId)
        val freshRequest = androidx.work.OneTimeWorkRequestBuilder<ExportWorker>()
            .setInputData(
                Data.Builder()
                    .putString(ExportWorker.KEY_BUSINESS_ID, bizId)
                    .putString(ExportWorker.KEY_JOB_ID, freshJobId)
                    .build()
            )
            .setConstraints(
                androidx.work.Constraints.Builder()
                    .setRequiredNetworkType(androidx.work.NetworkType.CONNECTED)
                    .build()
            )
            .build()
        WorkManager.getInstance(context)
            .enqueueUniqueWork(keepWorkName, androidx.work.ExistingWorkPolicy.KEEP, freshRequest)
            .result.get()
        val initialFreshInfo = WorkManager.getInstance(context).getWorkInfosForUniqueWork(keepWorkName).get().single()
        assertEquals(WorkInfo.State.ENQUEUED, initialFreshInfo.state)
        assertEquals(0, initialFreshInfo.runAttemptCount)
        wmScheduler.wakeUpQueuedExportJob(bizId, freshJobId)
        val afterSecondWake = WorkManager.getInstance(context).getWorkInfosForUniqueWork(keepWorkName).get().single()
        assertEquals("Fresh ENQUEUED work with runAttemptCount == 0 must preserve UUID via KEEP", initialFreshInfo.id, afterSecondWake.id)
        wmScheduler.cancelExportJob(freshJobId)

        // Part B: Concurrent workers race to claim the same QUEUED job
        val trackingScheduler = TrackingScheduler()
        val repo = createRepo(sessionStore, trackingScheduler)

        val queued = repo.requestExport(
            session = sessionStore.getAuthenticatedSession()!!,
            targetBusinessId = bizId,
            exportType = ReportExportType.REPORT,
            format = ReportExportFormat.CSV,
            period = ReportPeriod.TODAY,
            customRange = null
        ) as ExportResult.Queued

        // Simulate two concurrent workers racing to claim the same QUEUED job
        val workerA = buildExportWorker(bizId, queued.job.id, repo)
        val workerB = buildExportWorker(bizId, queued.job.id, repo)
        val deferredA = async(kotlinx.coroutines.Dispatchers.IO) { workerA.doWork() }
        val deferredB = async(kotlinx.coroutines.Dispatchers.IO) { workerB.doWork() }
        val resA = deferredA.await()
        val resB = deferredB.await()
        assertEquals(androidx.work.ListenableWorker.Result.success(), resA)
        assertEquals(androidx.work.ListenableWorker.Result.success(), resB)

        // Exactly 1 final file and 1 G25 record exist
        val g25Files = db.dataExportFileDao().listByBusinessSync(bizId)
        assertEquals(1, g25Files.size)
        val filesOnDisk = File(context.filesDir, "exports/$bizId").listFiles()?.toList().orEmpty()
        assertEquals(1, filesOnDisk.size)
        assertEquals(g25Files.single().checksumSha256, sha256Hex(filesOnDisk.single().readBytes()))
        assertEquals("COMPLETED", db.exportJobDao().getByIdSync(bizId, queued.job.id)!!.status)

        // Also verify DB-level CAS prevents a second independent repo instance from claiming a RUNNING job
        val secondJobId = "job-cas-running"
        db.exportJobDao().insertSync(
            ExportJobEntity(
                secondJobId,
                bizId,
                "REPORT",
                "CSV",
                queued.job.filterSnapshotJson,
                "QUEUED",
                ownerId,
                null,
                null,
                fixedNow + 2
            )
        )
        assertEquals(1, db.exportJobDao().claimQueuedJobAsRunningSync(secondJobId, bizId, fixedNow + 5))
        assertEquals(0, db.exportJobDao().claimQueuedJobAsRunningSync(secondJobId, bizId, fixedNow + 6))
        val loserOutcome = repo.executeExportJob(secondJobId, bizId)
        assertEquals(ExportExecutionOutcome.AlreadyRunning, loserOutcome)
        assertNull(db.dataExportFileDao().getByJobIdSync(bizId, secondJobId))
        // Still only 1 file on disk from the first job; losing worker wrote zero files or G25 metadata
        assertEquals(1, File(context.filesDir, "exports/$bizId").listFiles()?.size ?: 0)
    }

    @Test
    fun `14 - TOCTOU race where primary worker transitions to RUNNING concurrently with wake-up NEVER cancels primary worker`() = runBlocking {
        val bizId = "biz-race-toctou"
        val ownerId = "owner-race-toctou"
        seedTenant(bizId, ownerId)

        val sessionStore = ProcessAuthSessionStore().apply {
            markAuthenticated(bizId, ownerId, role = UserRole.OWNER)
        }
        val executor = java.util.concurrent.Executors.newFixedThreadPool(4)
        val workerStartedGate = CompletableDeferred<Unit>()
        val releaseWorkerGate = CompletableDeferred<Unit>()
        lateinit var repo: ExportRepositoryImpl

        val raceFactory = object : WorkerFactory() {
            override fun createWorker(
                appContext: Context,
                workerClassName: String,
                workerParameters: WorkerParameters
            ): ListenableWorker? {
                if (workerClassName == ExportWorker::class.java.name) {
                    return ExportWorker(appContext, workerParameters).apply {
                        exportRepositoryOverride = repo
                    }
                }
                return null
            }
        }
        shutdownWorkManager()
        WorkManagerTestInitHelper.initializeTestWorkManager(
            context,
            Configuration.Builder()
                .setMinimumLoggingLevel(Log.DEBUG)
                .setExecutor(executor)
                .setWorkerFactory(raceFactory)
                .build()
        )
        workManagerInitialized = true

        try {
            val wmScheduler = WorkManagerExportWorkScheduler(context)
            repo = ExportRepositoryImpl(
                context = context,
                database = db,
                reportRepository = ReportRepositoryImpl(db, coordinator, utcTimeProvider = { fixedNow }),
                sessionProvider = { sessionStore.getAuthenticatedSession() },
                workScheduler = wmScheduler,
                databaseOperationCoordinator = coordinator,
                utcTimeProvider = { fixedNow },
                beforeWriteFinishHook = { hookJobId, _ ->
                    if (hookJobId == "job-race-same") {
                        workerStartedGate.complete(Unit)
                        releaseWorkerGate.await()
                    }
                }
            )

            val jobId = "job-race-same"
            db.exportJobDao().insertSync(
                ExportJobEntity(
                    jobId,
                    bizId,
                    "REPORT",
                    "CSV",
                    """{"version":1,"period":"TODAY","export_type":"REPORT","format":"CSV","timezone":"Asia/Jakarta","start_utc":${fixedNow - 3600_000},"end_utc":$fixedNow}""",
                    "QUEUED",
                    ownerId,
                    null,
                    null,
                    fixedNow
                )
            )

            // Primary worker starts and enters RUNNING (blocked inside beforeWriteFinishHook)
            wmScheduler.enqueueExportJob(bizId, jobId)
            workerStartedGate.await()

            val primaryRunningInfo = WorkManager.getInstance(context)
                .getWorkInfosForUniqueWork(WorkManagerExportWorkScheduler.uniqueWorkName(jobId))
                .get()
                .single()
            assertEquals(WorkInfo.State.RUNNING, primaryRunningInfo.state)
            val primaryUuid = primaryRunningInfo.id

            // Simulate worst-case TOCTOU race: even if wake-up enqueues wakeUpWorkName directly AFTER a stale
            // check while primary is RUNNING (AND via wakeUpQueuedExportJob), primary MUST NOT be cancelled!
            wmScheduler.wakeUpQueuedExportJob(bizId, jobId)
            val directWakeRequest = androidx.work.OneTimeWorkRequestBuilder<ExportWorker>()
                .setInputData(
                    Data.Builder()
                        .putString(ExportWorker.KEY_BUSINESS_ID, bizId)
                        .putString(ExportWorker.KEY_JOB_ID, jobId)
                        .build()
                )
                .addTag(WorkManagerExportWorkScheduler.TAG_EXPORT_JOB)
                .addTag(WorkManagerExportWorkScheduler.TAG_EXPORT_WAKEUP)
                .addTag(WorkManagerExportWorkScheduler.businessTag(bizId))
                .build()
            WorkManager.getInstance(context)
                .enqueueUniqueWork(
                    WorkManagerExportWorkScheduler.wakeUpWorkName(jobId),
                    androidx.work.ExistingWorkPolicy.KEEP,
                    directWakeRequest
                )
                .result.get()

            // Primary work is STILL RUNNING with its exact UUID (never cancelled!)
            val primaryStillRunning = WorkManager.getInstance(context)
                .getWorkInfosForUniqueWork(WorkManagerExportWorkScheduler.uniqueWorkName(jobId))
                .get()
                .single()
            assertEquals(WorkInfo.State.RUNNING, primaryStillRunning.state)
            assertEquals(primaryUuid, primaryStillRunning.id)

            // Release primary worker -> both primary and wake-up finish cleanly with exactly 1 file and 1 G25
            releaseWorkerGate.complete(Unit)
            val deadline = System.currentTimeMillis() + 5_000L
            while (System.currentTimeMillis() < deadline) {
                org.robolectric.Shadows.shadowOf(Looper.getMainLooper()).idle()
                val primaryState = WorkManager.getInstance(context)
                    .getWorkInfosForUniqueWork(WorkManagerExportWorkScheduler.uniqueWorkName(jobId))
                    .get()
                    .singleOrNull()?.state
                val wakeState = WorkManager.getInstance(context)
                    .getWorkInfosForUniqueWork(WorkManagerExportWorkScheduler.wakeUpWorkName(jobId))
                    .get()
                    .singleOrNull()?.state
                val dbStatus = db.exportJobDao().getByIdSync(bizId, jobId)?.status
                if (primaryState == WorkInfo.State.SUCCEEDED &&
                    wakeState == WorkInfo.State.SUCCEEDED &&
                    dbStatus == "COMPLETED"
                ) {
                    break
                }
                Thread.sleep(25)
            }

            val finalPrimary = WorkManager.getInstance(context)
                .getWorkInfosForUniqueWork(WorkManagerExportWorkScheduler.uniqueWorkName(jobId))
                .get()
                .single()
            assertEquals(WorkInfo.State.SUCCEEDED, finalPrimary.state)
            assertEquals(primaryUuid, finalPrimary.id)
            assertEquals("COMPLETED", db.exportJobDao().getByIdSync(bizId, jobId)!!.status)
            assertEquals(1, db.exportJobDao().listByBusinessSync(bizId, 50, 0).size)
            assertEquals(1, db.dataExportFileDao().listByBusinessSync(bizId).size)
            assertEquals(1, File(context.filesDir, "exports/$bizId").listFiles()?.size ?: 0)
        } finally {
            releaseWorkerGate.complete(Unit)
            shutdownWorkManager(executor)
        }
    }

    @Test
    fun `15 - concurrent wake-ups on backed-off job and logout-before-wakeup re-login complete with single file and G25`() = runBlocking {
        val bizId = "biz-concurrent-wake"
        val ownerId = "owner-concurrent-wake"
        seedTenant(bizId, ownerId)

        val sessionStore = ProcessAuthSessionStore()
        val executor = java.util.concurrent.Executors.newFixedThreadPool(4)
        lateinit var repo: ExportRepositoryImpl
        val multiFactory = object : WorkerFactory() {
            override fun createWorker(
                appContext: Context,
                workerClassName: String,
                workerParameters: WorkerParameters
            ): ListenableWorker? {
                if (workerClassName == ExportWorker::class.java.name) {
                    return ExportWorker(appContext, workerParameters).apply {
                        exportRepositoryOverride = repo
                    }
                }
                return null
            }
        }
        shutdownWorkManager()
        WorkManagerTestInitHelper.initializeTestWorkManager(
            context,
            Configuration.Builder()
                .setMinimumLoggingLevel(Log.DEBUG)
                .setExecutor(executor)
                .setWorkerFactory(multiFactory)
                .build()
        )
        workManagerInitialized = true

        try {
            val wmScheduler = WorkManagerExportWorkScheduler(context)
            repo = ExportRepositoryImpl(
                context = context,
                database = db,
                reportRepository = ReportRepositoryImpl(db, coordinator, utcTimeProvider = { fixedNow }),
                sessionProvider = { sessionStore.getAuthenticatedSession() },
                workScheduler = wmScheduler,
                databaseOperationCoordinator = coordinator,
                utcTimeProvider = { fixedNow }
            )

            val jobId = "job-concurrent-wake"
            db.exportJobDao().insertSync(
                ExportJobEntity(
                    jobId,
                    bizId,
                    "REPORT",
                    "CSV",
                    """{"version":1,"period":"TODAY","export_type":"REPORT","format":"CSV","timezone":"Asia/Jakarta","start_utc":${fixedNow - 3600_000},"end_utc":$fixedNow}""",
                    "QUEUED",
                    ownerId,
                    null,
                    null,
                    fixedNow
                )
            )

            // Primary runs unauthenticated -> enters WorkManager backoff (ENQUEUED, runAttemptCount >= 1)
            wmScheduler.enqueueExportJob(bizId, jobId)
            val retryDeadline = System.currentTimeMillis() + 5_000L
            while (System.currentTimeMillis() < retryDeadline) {
                org.robolectric.Shadows.shadowOf(Looper.getMainLooper()).idle()
                val info = WorkManager.getInstance(context)
                    .getWorkInfosForUniqueWork(WorkManagerExportWorkScheduler.uniqueWorkName(jobId))
                    .get()
                    .firstOrNull()
                if (info != null && info.state == WorkInfo.State.ENQUEUED && info.runAttemptCount >= 1) {
                    break
                }
                Thread.sleep(20)
            }

            // Verify wake-up worker dispatched through WorkManager while session is absent returns SUCCEEDED
            // (no backoff), leaving wakeUpWorkName reusable via KEEP on the next login while job stays QUEUED.
            wmScheduler.wakeUpQueuedExportJob(bizId, jobId)
            var firstWakeInfo: WorkInfo? = null
            val firstWakeDeadline = System.currentTimeMillis() + 5_000L
            while (System.currentTimeMillis() < firstWakeDeadline) {
                org.robolectric.Shadows.shadowOf(Looper.getMainLooper()).idle()
                val info = WorkManager.getInstance(context)
                    .getWorkInfosForUniqueWork(WorkManagerExportWorkScheduler.wakeUpWorkName(jobId))
                    .get()
                    .singleOrNull()
                if (info != null && info.state == WorkInfo.State.SUCCEEDED) {
                    firstWakeInfo = info
                    break
                }
                Thread.sleep(20)
            }
            assertNotNull("Expected wake-up worker to finish without entering backoff when unauthenticated", firstWakeInfo)
            val firstWakeUuid = firstWakeInfo!!.id
            assertEquals("QUEUED", db.exportJobDao().getByIdSync(bizId, jobId)!!.status)
            assertTrue(db.dataExportFileDao().listByBusinessSync(bizId).isEmpty())

            // Now user logs in and TWO concurrent resume/wake-up calls execute simultaneously
            sessionStore.markAuthenticated(bizId, ownerId, role = UserRole.OWNER)
            val session = sessionStore.getAuthenticatedSession()!!
            val call1 = async(kotlinx.coroutines.Dispatchers.IO) { repo.resumeQueuedExportsForSession(session) }
            val call2 = async(kotlinx.coroutines.Dispatchers.IO) { repo.resumeQueuedExportsForSession(session) }
            call1.await()
            call2.await()

            val doneDeadline = System.currentTimeMillis() + 5_000L
            while (System.currentTimeMillis() < doneDeadline) {
                org.robolectric.Shadows.shadowOf(Looper.getMainLooper()).idle()
                val jobStatus = db.exportJobDao().getByIdSync(bizId, jobId)?.status
                val wakeInfo = WorkManager.getInstance(context)
                    .getWorkInfosForUniqueWork(WorkManagerExportWorkScheduler.wakeUpWorkName(jobId))
                    .get()
                    .singleOrNull()
                if (jobStatus == "COMPLETED" && wakeInfo?.state == WorkInfo.State.SUCCEEDED && wakeInfo.id != firstWakeUuid) {
                    break
                }
                Thread.sleep(20)
            }

            assertEquals("COMPLETED", db.exportJobDao().getByIdSync(bizId, jobId)!!.status)
            assertEquals(1, db.exportJobDao().listByBusinessSync(bizId, 50, 0).size)
            val wakeInfos = WorkManager.getInstance(context)
                .getWorkInfosForUniqueWork(WorkManagerExportWorkScheduler.wakeUpWorkName(jobId))
                .get()
            assertEquals(1, wakeInfos.size)
            assertEquals(WorkInfo.State.SUCCEEDED, wakeInfos.single().state)

            val g25Files = db.dataExportFileDao().listByBusinessSync(bizId)
            assertEquals(1, g25Files.size)
            val files = File(context.filesDir, "exports/$bizId").listFiles()?.toList().orEmpty()
            assertEquals(1, files.size)
            assertEquals(g25Files.single().checksumSha256, sha256Hex(files.single().readBytes()))
        } finally {
            shutdownWorkManager(executor)
        }
    }

    private fun createRepo(
        sessionStore: ProcessAuthSessionStore,
        scheduler: ExportWorkScheduler
    ): ExportRepositoryImpl {
        return ExportRepositoryImpl(
            context = context,
            database = db,
            reportRepository = ReportRepositoryImpl(db, coordinator, utcTimeProvider = { fixedNow }),
            sessionProvider = { sessionStore.getAuthenticatedSession() },
            workScheduler = scheduler,
            databaseOperationCoordinator = coordinator,
            utcTimeProvider = { fixedNow }
        )
    }

    private fun buildExportWorker(
        bizId: String,
        jobId: String,
        repository: ExportRepositoryImpl
    ): ExportWorker {
        return TestListenableWorkerBuilder<ExportWorker>(context)
            .setInputData(
                Data.Builder()
                    .putString(ExportWorker.KEY_BUSINESS_ID, bizId)
                    .putString(ExportWorker.KEY_JOB_ID, jobId)
                    .build()
            )
            .build()
            .apply {
                exportRepositoryOverride = repository
            }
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

    private class TrackingScheduler : ExportWorkScheduler {
        val enqueued = mutableListOf<Pair<String, String>>()
        val wokenUp = mutableListOf<Pair<String, String>>()
        override fun enqueueExportJob(businessId: String, jobId: String) {
            enqueued.add(businessId to jobId)
        }
        override fun wakeUpQueuedExportJob(businessId: String, jobId: String) {
            wokenUp.add(businessId to jobId)
            if (enqueued.none { it.second == jobId }) {
                enqueued.add(businessId to jobId)
            }
        }
        override fun cancelExportJob(jobId: String) {}
        override fun hasActiveScheduledWork(jobId: String): Boolean = enqueued.any { it.second == jobId }
    }
}
