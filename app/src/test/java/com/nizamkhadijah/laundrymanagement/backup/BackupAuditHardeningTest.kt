package com.nizamkhadijah.laundrymanagement.backup

import android.content.ContentProvider
import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.content.pm.ProviderInfo
import android.content.pm.ResolveInfo
import android.database.Cursor
import android.database.MatrixCursor
import android.net.Uri
import android.os.Looper
import android.provider.DocumentsContract
import android.provider.OpenableColumns
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.emptyPreferences
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.nizamkhadijah.laundrymanagement.ZamiraWashApplication
import com.nizamkhadijah.laundrymanagement.data.backup.BackupJobLedgerStore
import com.nizamkhadijah.laundrymanagement.data.backup.FullBackupCoordinator
import com.nizamkhadijah.laundrymanagement.data.backup.SafBackupExporter
import com.nizamkhadijah.laundrymanagement.data.local.dao.RepositoryOnlyDomainGDaoWrite
import com.nizamkhadijah.laundrymanagement.data.local.database.AppDatabase
import com.nizamkhadijah.laundrymanagement.data.local.database.DatabaseMaintenancePhase
import com.nizamkhadijah.laundrymanagement.data.local.database.DatabaseOperationCoordinator
import com.nizamkhadijah.laundrymanagement.data.local.entity.AttachmentEntity
import com.nizamkhadijah.laundrymanagement.data.local.entity.BackupJobEntity
import com.nizamkhadijah.laundrymanagement.data.local.entity.BusinessEntity
import com.nizamkhadijah.laundrymanagement.data.local.entity.RegisteredDeviceEntity
import com.nizamkhadijah.laundrymanagement.data.local.entity.UserEntity
import com.nizamkhadijah.laundrymanagement.data.local.entity.UserSessionEntity
import com.nizamkhadijah.laundrymanagement.data.repository.AttachmentRepositoryImpl
import com.nizamkhadijah.laundrymanagement.data.repository.AttachmentRepositoryWriteAccess
import com.nizamkhadijah.laundrymanagement.domain.attachment.AttachmentOperationCoordinator
import com.nizamkhadijah.laundrymanagement.domain.attachment.AttachmentOperationPhase
import com.nizamkhadijah.laundrymanagement.domain.attachment.AttachmentSnapshotInProgressException
import com.nizamkhadijah.laundrymanagement.domain.attachment.AttachmentStorageManager
import com.nizamkhadijah.laundrymanagement.domain.attachment.StagedAttachmentCopyOutcome
import com.nizamkhadijah.laundrymanagement.domain.backup.BackupExecutionResult
import com.nizamkhadijah.laundrymanagement.domain.backup.BackupJobStatus
import com.nizamkhadijah.laundrymanagement.domain.backup.BackupKdfParameters
import com.nizamkhadijah.laundrymanagement.domain.backup.SafVerificationStatus
import com.nizamkhadijah.laundrymanagement.domain.model.AttachmentStatus
import com.nizamkhadijah.laundrymanagement.domain.model.AttachmentType
import com.nizamkhadijah.laundrymanagement.domain.model.BusinessStatus
import com.nizamkhadijah.laundrymanagement.domain.model.DeviceStatus
import com.nizamkhadijah.laundrymanagement.domain.model.DeviceType
import com.nizamkhadijah.laundrymanagement.domain.model.RegistrationStatus
import com.nizamkhadijah.laundrymanagement.domain.model.UserRole
import com.nizamkhadijah.laundrymanagement.domain.model.UserSessionStatus
import com.nizamkhadijah.laundrymanagement.domain.model.UserStatus
import com.nizamkhadijah.laundrymanagement.domain.security.ProcessAuthSessionStore
import java.io.ByteArrayInputStream
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.io.IOException
import java.util.UUID
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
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
import org.robolectric.Shadows
import org.robolectric.annotation.Config

@OptIn(RepositoryOnlyDomainGDaoWrite::class)
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class BackupAuditHardeningTest {

    private lateinit var context: Context
    private val tempDirs = mutableListOf<File>()
    private val openDatabases = mutableListOf<AppDatabase>()

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
    }

    @After
    fun tearDown() {
        val app = context as ZamiraWashApplication
        app.appContainer.processAuthSessionStore.clear()
        openDatabases.forEach { if (it.isOpen) it.close() }
        openDatabases.clear()
        tempDirs.forEach { it.deleteRecursively() }
        tempDirs.clear()
        Shadows.shadowOf(Looper.getMainLooper()).idle()
    }

    @Test
    fun `Phase A releases DB maintenance before Phase B attachment packaging while Attachment gate blocks mutations`() =
        runBlocking {
            withTimeout(20_000L) {
                val workDir = createWorkDir("phase_abc_")
                val db = createFileBackedDb(File(workDir, "zamira.db"))
                val dbCoord = DatabaseOperationCoordinator(isMainThread = { false })
                val attCoord = AttachmentOperationCoordinator()
                val sessionStore = ProcessAuthSessionStore()
                val storageManager = AttachmentStorageManager(
                    managedRootDir = File(workDir, "att"),
                    stagingRootDir = File(workDir, "att_stg")
                )
                val dataStore = PreferenceDataStoreFactory.create(
                    produceFile = { File(workDir, "backup.preferences_pb") }
                )
                val ledger = BackupJobLedgerStore(db, dbCoord, dataStore)
                val now = 1_767_225_600_000L
                val seeded = seedOwnerSession(db, sessionStore, now)

                val copied = storageManager.copyFromStream(
                    businessId = seeded.businessId,
                    attachmentId = "att-phase-1",
                    rawFileName = "nota.jpg",
                    openInputStream = { ByteArrayInputStream("nota-bytes".toByteArray()) }
                ) as StagedAttachmentCopyOutcome.Success
                db.attachmentDao().insertSync(
                    AttachmentRepositoryWriteAccess,
                    AttachmentEntity(
                        id = "att-phase-1",
                        businessId = seeded.businessId,
                        fileName = "nota.jpg",
                        mimeType = "image/jpeg",
                        fileSizeBytes = copied.fileSizeBytes,
                        storagePath = copied.normalizedStoragePath,
                        checksumSha256 = copied.checksumSha256,
                        attachmentType = AttachmentType.PAYMENT_PROOF.name,
                        status = AttachmentStatus.ACTIVE.name,
                        createdByUserId = seeded.ownerId,
                        createdAt = now
                    )
                )

                val attachmentRepo = AttachmentRepositoryImpl(
                    database = db,
                    sessionStore = sessionStore,
                    storageManager = storageManager,
                    contentResolver = context.contentResolver,
                    databaseOperationCoordinator = dbCoord,
                    attachmentOperationCoordinator = attCoord
                )

                var dbPhaseDuringPhaseB: DatabaseMaintenancePhase? = null
                var attPhaseDuringPhaseB: AttachmentOperationPhase? = null
                var normalDbOperationSucceededDuringPhaseB = false
                var attachmentDeleteBlockedDuringPhaseB = false
                var dbPhaseDuringPhaseC: DatabaseMaintenancePhase? = null
                var attPhaseDuringPhaseC: AttachmentOperationPhase? = null

                val exportedArchive = File(workDir, "out.zmbk")
                val coordinator = FullBackupCoordinator(
                    context = context,
                    database = db,
                    sessionStore = sessionStore,
                    databaseOperationCoordinator = dbCoord,
                    attachmentOperationCoordinator = attCoord,
                    attachmentStorageManager = storageManager,
                    jobLedgerStore = ledger,
                    safBackupExporter = SafBackupExporter(
                        contentResolver = context.contentResolver,
                        appContext = context,
                        openOutputStream = { _, _ -> FileOutputStream(exportedArchive) },
                        openInputStream = { _, _ -> FileInputStream(exportedArchive) }
                    ),
                    stagingParentDir = File(workDir, "stg"),
                    postDatabaseMaintenanceReleasedHook = {
                        dbPhaseDuringPhaseB = dbCoord.maintenanceState.value.phase
                        attPhaseDuringPhaseB = attCoord.operationState.value.phase

                        // Run from a truly independent concurrent coroutine (not inheriting backup's lease context):
                        // 1) DB maintenance is already IDLE -> normal Room DB read/write MUST succeed immediately!
                        val concurrentScope = kotlinx.coroutines.CoroutineScope(Dispatchers.IO)
                        normalDbOperationSucceededDuringPhaseB = concurrentScope.async {
                            dbCoord.withDatabaseOperation {
                                db.userDao().getUserByIdSync(seeded.ownerId) != null
                            }
                        }.await()

                        // 2) Attachment gate is still SNAPSHOT_ACTIVE -> concurrent attachment mutation MUST be rejected!
                        attachmentDeleteBlockedDuringPhaseB = try {
                            concurrentScope.async {
                                attachmentRepo.markAttachmentDeleted(seeded.businessId, "att-phase-1")
                            }.await()
                            false
                        } catch (_: AttachmentSnapshotInProgressException) {
                            true
                        }
                    },
                    postPayloadStagedHook = {
                        dbPhaseDuringPhaseC = dbCoord.maintenanceState.value.phase
                        attPhaseDuringPhaseC = attCoord.operationState.value.phase
                    }
                )

                val result = coordinator.createAndExportFullBackup(
                    passwordChars = "ZamiraPass#2026".toCharArray(),
                    targetUri = Uri.parse("content://com.android.externalstorage.documents/document/phase.zmbk"),
                    kdfParameters = BackupKdfParameters(iterations = 100_000)
                )

                assertTrue("Expected Success, got $result", result is BackupExecutionResult.Success)
                assertEquals(DatabaseMaintenancePhase.IDLE, dbPhaseDuringPhaseB)
                assertEquals(AttachmentOperationPhase.SNAPSHOT_ACTIVE, attPhaseDuringPhaseB)
                assertTrue("Normal DB operations must not wait on Phase B attachment hashing", normalDbOperationSucceededDuringPhaseB)
                assertTrue("Attachment mutations must be blocked by AttachmentOperationCoordinator during Phase B", attachmentDeleteBlockedDuringPhaseB)
                assertEquals(DatabaseMaintenancePhase.IDLE, dbPhaseDuringPhaseC)
                assertEquals(AttachmentOperationPhase.IDLE, attPhaseDuringPhaseC)
                assertEquals(DatabaseMaintenancePhase.IDLE, dbCoord.maintenanceState.value.phase)
                assertEquals(AttachmentOperationPhase.IDLE, attCoord.operationState.value.phase)
            }
        }

    @Test
    fun `Phase A and Phase B failures and cancellations release DB and Attachment gates reliably`() =
        runBlocking {
            withTimeout(15_000L) {
                val workDir = createWorkDir("gate_cleanup_")
                val db = createFileBackedDb(File(workDir, "zamira.db"))
                val dbCoord = DatabaseOperationCoordinator(isMainThread = { false })
                val attCoord = AttachmentOperationCoordinator()
                val sessionStore = ProcessAuthSessionStore()
                val storageManager = AttachmentStorageManager(
                    managedRootDir = File(workDir, "att"),
                    stagingRootDir = File(workDir, "att_stg")
                )
                val dataStore = PreferenceDataStoreFactory.create(
                    produceFile = { File(workDir, "backup.preferences_pb") }
                )
                val ledger = BackupJobLedgerStore(db, dbCoord, dataStore)
                val seeded = seedOwnerSession(db, sessionStore, 1_767_225_600_000L)
                val stgDir = File(workDir, "stg")

                // Case 1: Failure during Phase B releases Attachment gate cleanly
                val phaseBFailCoord = FullBackupCoordinator(
                    context = context,
                    database = db,
                    sessionStore = sessionStore,
                    databaseOperationCoordinator = dbCoord,
                    attachmentOperationCoordinator = attCoord,
                    attachmentStorageManager = storageManager,
                    jobLedgerStore = ledger,
                    stagingParentDir = stgDir,
                    postDatabaseMaintenanceReleasedHook = {
                        throw IOException("Simulated Phase B disk failure")
                    }
                )
                val failResult = phaseBFailCoord.createAndExportFullBackup(
                    passwordChars = "ZamiraPass#2026".toCharArray(),
                    targetUri = Uri.parse("content://doc/fail"),
                    kdfParameters = BackupKdfParameters(iterations = 100_000)
                )
                assertTrue(failResult is BackupExecutionResult.Failure)
                assertEquals(DatabaseMaintenancePhase.IDLE, dbCoord.maintenanceState.value.phase)
                assertEquals(AttachmentOperationPhase.IDLE, attCoord.operationState.value.phase)
                assertEquals(0, stgDir.listFiles()?.size ?: 0)

                // Case 2: Cancellation during Phase B releases both gates and marks job CANCELLED
                val enteredPhaseB = CompletableDeferred<Unit>()
                val phaseBCancelCoord = FullBackupCoordinator(
                    context = context,
                    database = db,
                    sessionStore = sessionStore,
                    databaseOperationCoordinator = dbCoord,
                    attachmentOperationCoordinator = attCoord,
                    attachmentStorageManager = storageManager,
                    jobLedgerStore = ledger,
                    stagingParentDir = stgDir,
                    postDatabaseMaintenanceReleasedHook = {
                        enteredPhaseB.complete(Unit)
                        kotlinx.coroutines.delay(5_000L)
                    }
                )
                val job = async(Dispatchers.IO) {
                    phaseBCancelCoord.createAndExportFullBackup(
                        passwordChars = "ZamiraPass#2026".toCharArray(),
                        targetUri = Uri.parse("content://doc/cancel"),
                        kdfParameters = BackupKdfParameters(iterations = 100_000)
                    )
                }
                enteredPhaseB.await()
                job.cancel(CancellationException("User cancelled backup"))
                runCatching { job.await() }

                assertEquals(DatabaseMaintenancePhase.IDLE, dbCoord.maintenanceState.value.phase)
                assertEquals(AttachmentOperationPhase.IDLE, attCoord.operationState.value.phase)
                val latest = db.backupJobDao().getLatestSync()
                assertNotNull(latest)
                assertEquals(BackupJobStatus.CANCELLED.name, latest!!.status)
                assertEquals(0, stgDir.listFiles()?.size ?: 0)
            }
        }

    @Test
    fun `BackupJobLedgerStore rethrows CancellationException from DataStore and tolerates DataStore IOException without rolling back Room`() =
        runBlocking {
            withTimeout(10_000L) {
                val workDir = createWorkDir("ledger_cache_")
                val db = createFileBackedDb(File(workDir, "zamira.db"))
                val dbCoord = DatabaseOperationCoordinator(isMainThread = { false })
                val sessionStore = ProcessAuthSessionStore()
                val seeded = seedOwnerSession(db, sessionStore, 1_767_225_600_000L)

                var throwMode: String = "CANCEL"
                val faultInjectedDataStore = object : DataStore<Preferences> {
                    private val flow = MutableStateFlow(emptyPreferences())
                    override val data: Flow<Preferences> = flow
                    override suspend fun updateData(transform: suspend (t: Preferences) -> Preferences): Preferences {
                        when (throwMode) {
                            "CANCEL" -> throw CancellationException("Simulated DataStore cancellation")
                            "IO" -> throw IOException("Simulated DataStore disk IO failure")
                            else -> {
                                val updated = transform(flow.value)
                                flow.value = updated
                                return updated
                            }
                        }
                    }
                }
                val ledger = BackupJobLedgerStore(db, dbCoord, faultInjectedDataStore)

                // 1) CancellationException from DataStore MUST NOT be swallowed, while Room row stays persisted
                val cancelledDuringSync = try {
                    ledger.markRunning(
                        jobId = "job-cancel-ds",
                        businessId = seeded.businessId,
                        initiatedByUserId = seeded.ownerId,
                        startedAtUtcMillis = 1_767_225_600_000L
                    )
                    false
                } catch (_: CancellationException) {
                    true
                }
                assertTrue("CancellationException from DataStore cache sync must propagate", cancelledDuringSync)
                val persistedAfterCancel = db.backupJobDao().getByIdSync("job-cancel-ds")
                assertNotNull("Authoritative Room row must already be committed", persistedAfterCancel)
                assertEquals(BackupJobStatus.RUNNING.name, persistedAfterCancel!!.status)

                // 2) IOException from DataStore cache sync is swallowed best-effort without rolling back Room
                throwMode = "IO"
                val completedRecord = ledger.markCompleted(
                    jobId = "job-cancel-ds",
                    finishedAtUtcMillis = 1_767_225_700_000L,
                    attachmentCount = 2,
                    archiveSizeBytes = 4096L,
                    safVerificationStatus = SafVerificationStatus.VERIFIED_RE_READ
                )
                assertEquals(BackupJobStatus.COMPLETED, completedRecord.status)
                val authoritativeRow = db.backupJobDao().getByIdSync("job-cancel-ds")
                assertNotNull(authoritativeRow)
                assertEquals(BackupJobStatus.COMPLETED.name, authoritativeRow!!.status)
                assertEquals(2, authoritativeRow.attachmentCount)
                assertEquals(4096L, authoritativeRow.archiveSizeBytes)
            }
        }

    @Test
    fun `Startup ledger reconciliation marks stale RUNNING jobs FAILED, preserves terminal rows, and skips active backup`() =
        runBlocking {
            withTimeout(15_000L) {
                val workDir = createWorkDir("startup_reconcile_")
                val db = createFileBackedDb(File(workDir, "zamira.db"))
                val dbCoord = DatabaseOperationCoordinator(isMainThread = { false })
                val attCoord = AttachmentOperationCoordinator()
                val sessionStore = ProcessAuthSessionStore()
                val storageManager = AttachmentStorageManager(
                    managedRootDir = File(workDir, "att"),
                    stagingRootDir = File(workDir, "att_stg")
                )
                val dataStore = PreferenceDataStoreFactory.create(
                    produceFile = { File(workDir, "backup.preferences_pb") }
                )
                val ledger = BackupJobLedgerStore(db, dbCoord, dataStore)
                val now = 1_767_225_600_000L
                val seeded = seedOwnerSession(db, sessionStore, now)

                // Seed terminal + stale RUNNING rows directly in Room respecting G21 state-machine triggers:
                // direct INSERT of COMPLETED/CANCELLED is blocked by trigger, so insert RUNNING then transition.
                db.backupJobDao().insertSync(
                    BackupJobEntity(
                        id = "job-done",
                        businessId = seeded.businessId,
                        createdByUserId = seeded.ownerId,
                        status = BackupJobStatus.RUNNING.name,
                        startedAtUtc = now - 50_000L,
                        finishedAtUtc = null,
                        attachmentCount = 0,
                        archiveSizeBytes = 0L,
                        schemaVersion = AppDatabase.DATABASE_VERSION,
                        safVerificationStatus = null,
                        errorSummary = null,
                        createdAt = now - 50_000L
                    )
                )
                assertEquals(
                    1,
                    db.backupJobDao().markCompletedSync(
                        jobId = "job-done",
                        finishedAtUtc = now - 40_000L,
                        attachmentCount = 3,
                        archiveSizeBytes = 1024L,
                        safVerificationStatus = SafVerificationStatus.VERIFIED_RE_READ.name
                    )
                )
                db.backupJobDao().insertSync(
                    BackupJobEntity(
                        id = "job-cancelled",
                        businessId = seeded.businessId,
                        createdByUserId = seeded.ownerId,
                        status = BackupJobStatus.RUNNING.name,
                        startedAtUtc = now - 30_000L,
                        finishedAtUtc = null,
                        attachmentCount = 0,
                        archiveSizeBytes = 0L,
                        schemaVersion = AppDatabase.DATABASE_VERSION,
                        safVerificationStatus = null,
                        errorSummary = null,
                        createdAt = now - 30_000L
                    )
                )
                assertEquals(
                    1,
                    db.backupJobDao().markTerminalFailureSync(
                        jobId = "job-cancelled",
                        status = BackupJobStatus.CANCELLED.name,
                        finishedAtUtc = now - 25_000L,
                        attachmentCount = 0,
                        errorSummary = "Dibatalkan"
                    )
                )
                db.backupJobDao().insertSync(
                    BackupJobEntity(
                        id = "job-stale-running",
                        businessId = seeded.businessId,
                        createdByUserId = seeded.ownerId,
                        status = BackupJobStatus.RUNNING.name,
                        startedAtUtc = now - 10_000L,
                        finishedAtUtc = null,
                        attachmentCount = 0,
                        archiveSizeBytes = 0L,
                        schemaVersion = AppDatabase.DATABASE_VERSION,
                        safVerificationStatus = null,
                        errorSummary = null,
                        createdAt = now - 10_000L
                    )
                )

                val pausedInSnapshot = CountDownLatch(1)
                val resumeSnapshot = CountDownLatch(1)
                val exportedArchive = File(workDir, "active_out.zmbk")
                val coordinator = FullBackupCoordinator(
                    context = context,
                    database = db,
                    sessionStore = sessionStore,
                    databaseOperationCoordinator = dbCoord,
                    attachmentOperationCoordinator = attCoord,
                    attachmentStorageManager = storageManager,
                    jobLedgerStore = ledger,
                    safBackupExporter = SafBackupExporter(
                        contentResolver = context.contentResolver,
                        appContext = context,
                        openOutputStream = { _, _ -> FileOutputStream(exportedArchive) },
                        openInputStream = { _, _ -> FileInputStream(exportedArchive) }
                    ),
                    stagingParentDir = File(workDir, "stg"),
                    clock = { now },
                    beforeSnapshotHook = {
                        pausedInSnapshot.countDown()
                        assertTrue(resumeSnapshot.await(10, TimeUnit.SECONDS))
                    }
                )

                // 1) Startup reconcile transitions ONLY job-stale-running -> FAILED, never touches COMPLETED/CANCELLED
                val settled = coordinator.reconcileStaleRunningJobsOnStartup()
                assertNotNull(settled)
                assertEquals("job-stale-running", settled!!.jobId)
                assertEquals(BackupJobStatus.FAILED, settled.status)
                assertEquals(BackupJobStatus.COMPLETED.name, db.backupJobDao().getByIdSync("job-done")!!.status)
                assertEquals(now - 40_000L, db.backupJobDao().getByIdSync("job-done")!!.finishedAtUtc)
                assertEquals(BackupJobStatus.CANCELLED.name, db.backupJobDao().getByIdSync("job-cancelled")!!.status)
                assertEquals(now - 25_000L, db.backupJobDao().getByIdSync("job-cancelled")!!.finishedAtUtc)

                // 2) Active backup protects its own RUNNING row from startup reconciliation
                val activeBackup = async(Dispatchers.IO) {
                    coordinator.createAndExportFullBackup(
                        passwordChars = "ZamiraPass#2026".toCharArray(),
                        targetUri = Uri.parse("content://doc/active"),
                        kdfParameters = BackupKdfParameters(iterations = 100_000)
                    )
                }
                assertTrue(pausedInSnapshot.await(10, TimeUnit.SECONDS))
                val duringActiveReconcile = coordinator.reconcileStaleRunningJobsOnStartup()
                assertNull("Startup reconciliation must skip while an active backup owns backupMutex", duringActiveReconcile)
                resumeSnapshot.countDown()
                val backupRes = activeBackup.await()
                assertTrue(backupRes is BackupExecutionResult.Success)
                assertEquals(BackupJobStatus.COMPLETED.name, db.backupJobDao().getByIdSync((backupRes as BackupExecutionResult.Success).job.jobId)!!.status)

                // 3) AppContainer scheduler is idempotent (only schedules once per process)
                val appContainer = (context as ZamiraWashApplication).appContainer
                val firstJob = appContainer.scheduleStartupBackupLedgerReconciliation(Dispatchers.IO)
                firstJob?.join()
                val secondJob = appContainer.scheduleStartupBackupLedgerReconciliation(Dispatchers.IO)
                assertNull("Second startup reconciliation call in same process must be no-op", secondJob)
            }
        }

    @Test
    fun `SafBackupExporter deletes on failure ONLY when proven new empty SAF document with delete flag`() {
        val workDir = createWorkDir("saf_provenance_")
        val archiveFile = File(workDir, "sample.zmbk").apply { writeBytes(byteArrayOf(1, 2, 3, 4)) }
        val authority = "com.example.test.docs"

        // Register real DocumentsProvider metadata in Robolectric PackageManager so DocumentsContract.isDocumentUri == true
        val providerInfo = ProviderInfo().apply {
            this.authority = authority
            packageName = context.packageName
            name = "TestDocsProvider"
            exported = true
        }
        val resolveInfo = ResolveInfo().apply {
            this.providerInfo = providerInfo
        }
        @Suppress("DEPRECATION")
        Shadows.shadowOf(context.packageManager).addResolveInfoForIntent(
            Intent(DocumentsContract.PROVIDER_INTERFACE),
            resolveInfo
        )

        var currentSize: Long? = 0L
        var currentFlags: Int? = DocumentsContract.Document.FLAG_SUPPORTS_DELETE
        val docProvider = object : ContentProvider() {
            override fun onCreate() = true
            override fun query(
                uri: Uri,
                projection: Array<out String>?,
                selection: String?,
                selectionArgs: Array<out String>?,
                sortOrder: String?
            ): Cursor {
                return MatrixCursor(arrayOf(OpenableColumns.SIZE, DocumentsContract.Document.COLUMN_FLAGS)).apply {
                    addRow(arrayOf<Any?>(currentSize, currentFlags))
                }
            }
            override fun getType(uri: Uri) = "application/octet-stream"
            override fun insert(uri: Uri, values: ContentValues?) = null
            override fun delete(uri: Uri, selection: String?, selectionArgs: Array<out String>?) = 0
            override fun update(uri: Uri, values: ContentValues?, selection: String?, selectionArgs: Array<out String>?) = 0
        }
        org.robolectric.shadows.ShadowContentResolver.registerProviderInternal(authority, docProvider)

        val docUri = DocumentsContract.buildDocumentUri(authority, "doc-1")
        assertTrue(DocumentsContract.isDocumentUri(context, docUri))

        fun runFailingExport(createdForThisExport: Boolean): Boolean {
            var deleted = false
            val exporter = SafBackupExporter(
                contentResolver = context.contentResolver,
                appContext = context,
                openOutputStream = { _, _ ->
                    object : java.io.OutputStream() {
                        override fun write(b: Int) {
                            throw IOException("Simulated write failure")
                        }
                    }
                },
                deleteDocumentOnFailure = { _, _ -> deleted = true }
            )
            runCatching {
                exporter.exportToUri(
                    encryptedArchiveFile = archiveFile,
                    targetUri = docUri,
                    destinationCreatedForThisExport = createdForThisExport
                )
            }
            return deleted
        }

        // 1) Pre-existing non-empty file (SIZE = 512) must NEVER be deleted even if flag says created
        currentSize = 512L
        currentFlags = DocumentsContract.Document.FLAG_SUPPORTS_DELETE
        assertFalse(runFailingExport(createdForThisExport = true))

        // 2) Unknown size (null) must NEVER be deleted
        currentSize = null
        currentFlags = DocumentsContract.Document.FLAG_SUPPORTS_DELETE
        assertFalse(runFailingExport(createdForThisExport = true))

        // 3) Empty file missing FLAG_SUPPORTS_DELETE must NEVER be auto-deleted
        currentSize = 0L
        currentFlags = 0
        assertFalse(runFailingExport(createdForThisExport = true))

        // 4) Unowned export (destinationCreatedForThisExport = false) must NEVER be auto-deleted even if size == 0
        currentSize = 0L
        currentFlags = DocumentsContract.Document.FLAG_SUPPORTS_DELETE
        assertFalse(runFailingExport(createdForThisExport = false))

        // 5) Proven new empty SAF document (created=true, isDocumentUri=true, SIZE=0, FLAG_SUPPORTS_DELETE) IS deleted
        assertTrue(runFailingExport(createdForThisExport = true))
    }

    private data class OwnerFixture(
        val businessId: String,
        val ownerId: String
    )

    private suspend fun seedOwnerSession(
        db: AppDatabase,
        sessionStore: ProcessAuthSessionStore,
        now: Long
    ): OwnerFixture {
        val bizId = "biz-${UUID.randomUUID()}"
        val ownerId = "owner-${UUID.randomUUID()}"
        val devId = "dev-${UUID.randomUUID()}"
        val sessId = "sess-${UUID.randomUUID()}"
        db.businessDao().insert(
            BusinessEntity(
                id = bizId,
                centralBusinessId = null,
                businessName = "Zamira Audit Test",
                ownerName = "Pemilik",
                ownerPhone = "081234567890",
                businessAddress = "Jl. Test",
                businessStatus = BusinessStatus.ACTIVE.name,
                registrationStatus = RegistrationStatus.LOCAL_ONLY.name,
                identityVerifiedAt = null,
                businessTimezone = "Asia/Jakarta",
                createdAt = now,
                updatedAt = now
            )
        )
        db.userDao().insert(
            UserEntity(
                id = ownerId,
                businessId = bizId,
                displayName = "Pemilik",
                phone = "081234567890",
                role = UserRole.OWNER.name,
                pinHash = "hash",
                pinSalt = "salt",
                status = UserStatus.ACTIVE.name,
                createdAt = now,
                lastLoginAt = now,
                mustChangePin = 0
            )
        )
        db.registeredDeviceDao().insertSync(
            RegisteredDeviceEntity(
                id = devId,
                businessId = bizId,
                deviceName = "HP Owner",
                deviceType = DeviceType.PHONE.name,
                appInstallationId = UUID.randomUUID().toString(),
                centralDeviceId = null,
                isPrimary = 1,
                status = DeviceStatus.ACTIVE.name,
                registeredAt = now,
                lastSeenAt = now
            )
        )
        db.userSessionDao().insertSync(
            UserSessionEntity(
                id = sessId,
                businessId = bizId,
                userId = ownerId,
                deviceId = devId,
                startedAt = now,
                lastActivityAt = now,
                lockedAt = null,
                endedAt = null,
                status = UserSessionStatus.ACTIVE.name
            )
        )
        sessionStore.markAuthenticated(
            businessId = bizId,
            userId = ownerId,
            role = UserRole.OWNER,
            userSessionId = sessId,
            deviceId = devId
        )
        return OwnerFixture(bizId, ownerId)
    }

    private fun createFileBackedDb(dbFile: File): AppDatabase {
        return Room.databaseBuilder(context, AppDatabase::class.java, dbFile.absolutePath)
            .addCallback(AppDatabase.constraintCallback)
            .allowMainThreadQueries()
            .build()
            .also {
                openDatabases.add(it)
                it.openHelper.writableDatabase
            }
    }

    private fun createWorkDir(prefix: String): File =
        File(context.cacheDir, "$prefix${UUID.randomUUID()}").apply { mkdirs() }.also { tempDirs.add(it) }
}
