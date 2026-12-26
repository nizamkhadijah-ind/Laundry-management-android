package com.nizamkhadijah.laundrymanagement.report

import android.content.Context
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

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
        lastCapturedInputData = null
        // Hold scheduled WorkManager tasks in ENQUEUED queue so we can drive worker attempts deterministically
        val testWorkerFactory = object : WorkerFactory() {
            override fun createWorker(
                appContext: Context,
                workerClassName: String,
                workerParameters: WorkerParameters
            ): ListenableWorker? {
                if (workerClassName == ExportWorker::class.java.name) {
                    lastCapturedInputData = workerParameters.inputData
                    return object : Worker(appContext, workerParameters) {
                        override fun doWork(): Result = Result.retry()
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
        runCatching {
            WorkManager.getInstance(context).cancelAllWork().result.get()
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
        override fun enqueueExportJob(businessId: String, jobId: String) {
            enqueued.add(businessId to jobId)
        }
        override fun cancelExportJob(jobId: String) {}
        override fun hasActiveScheduledWork(jobId: String): Boolean = enqueued.any { it.second == jobId }
    }
}
