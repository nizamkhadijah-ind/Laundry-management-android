package com.nizamkhadijah.laundrymanagement.backup

import android.content.Context
import android.database.MatrixCursor
import android.database.sqlite.SQLiteDatabase
import android.net.Uri
import android.os.Looper
import android.provider.DocumentsContract
import android.provider.OpenableColumns
import android.system.ErrnoException
import android.system.OsConstants
import android.view.View
import android.view.ViewGroup
import androidx.activity.ComponentActivity
import androidx.compose.ui.node.RootForTest
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.semantics.SemanticsNode
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.datastore.preferences.core.Preferences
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
import com.nizamkhadijah.laundrymanagement.data.local.entity.BusinessEntity
import com.nizamkhadijah.laundrymanagement.data.local.entity.RegisteredDeviceEntity
import com.nizamkhadijah.laundrymanagement.data.local.entity.UserEntity
import com.nizamkhadijah.laundrymanagement.data.local.entity.UserSessionEntity
import com.nizamkhadijah.laundrymanagement.data.repository.AttachmentRepositoryWriteAccess
import com.nizamkhadijah.laundrymanagement.domain.attachment.AttachmentOperationCoordinator
import com.nizamkhadijah.laundrymanagement.domain.attachment.AttachmentOperationPhase
import com.nizamkhadijah.laundrymanagement.domain.attachment.AttachmentStorageManager
import com.nizamkhadijah.laundrymanagement.domain.attachment.StagedAttachmentCopyOutcome
import com.nizamkhadijah.laundrymanagement.domain.backup.BackupExecutionResult
import com.nizamkhadijah.laundrymanagement.domain.backup.BackupFailureReason
import com.nizamkhadijah.laundrymanagement.domain.backup.BackupJobRecord
import com.nizamkhadijah.laundrymanagement.domain.backup.BackupJobStatus
import com.nizamkhadijah.laundrymanagement.domain.backup.BackupKdfParameters
import com.nizamkhadijah.laundrymanagement.domain.backup.BackupProgress
import com.nizamkhadijah.laundrymanagement.domain.backup.BackupStage
import com.nizamkhadijah.laundrymanagement.domain.backup.BackupVerificationSummary
import com.nizamkhadijah.laundrymanagement.domain.backup.EncryptedBackupArchiveCodec
import com.nizamkhadijah.laundrymanagement.domain.backup.FullBackupRepository
import com.nizamkhadijah.laundrymanagement.domain.backup.KdfBenchmarkSample
import com.nizamkhadijah.laundrymanagement.domain.backup.KdfCalibrationReport
import com.nizamkhadijah.laundrymanagement.domain.backup.SafVerificationStatus
import com.nizamkhadijah.laundrymanagement.domain.model.AttachmentStatus
import com.nizamkhadijah.laundrymanagement.domain.model.AttachmentType
import com.nizamkhadijah.laundrymanagement.domain.model.BusinessStatus
import com.nizamkhadijah.laundrymanagement.domain.model.DeviceStatus
import com.nizamkhadijah.laundrymanagement.domain.model.DeviceType
import com.nizamkhadijah.laundrymanagement.domain.model.RegistrationStatus
import com.nizamkhadijah.laundrymanagement.domain.model.User
import com.nizamkhadijah.laundrymanagement.domain.model.UserRole
import com.nizamkhadijah.laundrymanagement.domain.model.UserSessionStatus
import com.nizamkhadijah.laundrymanagement.domain.model.UserStatus
import com.nizamkhadijah.laundrymanagement.domain.security.ProcessAuthSessionStore
import com.nizamkhadijah.laundrymanagement.ui.navigation.LaundryAppShell
import com.nizamkhadijah.laundrymanagement.ui.navigation.MainDestination
import com.nizamkhadijah.laundrymanagement.ui.screens.BackupRestoreScreen
import com.nizamkhadijah.laundrymanagement.ui.theme.LaundryManagementTheme
import com.nizamkhadijah.laundrymanagement.ui.viewmodel.BackupSuccessFeedback
import com.nizamkhadijah.laundrymanagement.ui.viewmodel.BackupUiState
import com.nizamkhadijah.laundrymanagement.ui.viewmodel.BackupViewModel
import com.nizamkhadijah.laundrymanagement.ui.viewmodel.HomeUiState
import com.nizamkhadijah.laundrymanagement.ui.viewmodel.OrderFilter
import java.io.ByteArrayInputStream
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.io.IOException
import java.io.OutputStream
import java.util.UUID
import java.util.zip.ZipFile
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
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
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowChoreographer

@OptIn(ExperimentalCoroutinesApi::class, RepositoryOnlyDomainGDaoWrite::class)
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], qualifiers = "w411dp-h2400dp")
class SafExportAndBackupUiTest {

    private val testDispatcher = StandardTestDispatcher()
    private lateinit var context: Context
    private val tempDirs = mutableListOf<File>()
    private val openDatabases = mutableListOf<AppDatabase>()

    @Before
    fun setUp() {
        Dispatchers.setMain(testDispatcher)
        ShadowChoreographer.setPaused(true)
        ShadowChoreographer.setFrameDelay(java.time.Duration.ofMillis(16))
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
        ShadowChoreographer.reset()
        Dispatchers.resetMain()
    }

    @Test
    fun `B34 end-to-end owner full backup exports valid encrypted archive via SAF and releases gates before encryption`() =
        runBlocking {
            withTimeout(20_000L) {
                val workDir = createWorkDir("e2e_backup_")
                val dbFile = File(workDir, "zamira.db")
                val db = createFileBackedDb(dbFile)
                val dbCoord = DatabaseOperationCoordinator(isMainThread = { false })
                val attCoord = AttachmentOperationCoordinator()
                val sessionStore = ProcessAuthSessionStore()
                val storageManager = AttachmentStorageManager(
                    managedRootDir = File(workDir, "zamira_attachments"),
                    stagingRootDir = File(workDir, "zamira_attachment_staging")
                )
                val dataStore = createTestDataStore(File(workDir, "backup_prefs.preferences_pb"))
                val ledger = BackupJobLedgerStore(
                    database = db,
                    databaseOperationCoordinator = dbCoord,
                    dataStore = dataStore
                )
                val now = 1_767_225_600_000L
                val seeded = seedOwnerSession(db, sessionStore, now)

                val attBytes = "Bukti lunas order ZMR-001".toByteArray()
                val copied = storageManager.copyFromStream(
                    businessId = seeded.businessId,
                    attachmentId = "att-e2e-1",
                    rawFileName = "lunas_001.jpg",
                    openInputStream = { ByteArrayInputStream(attBytes) }
                ) as StagedAttachmentCopyOutcome.Success
                db.attachmentDao().insertSync(
                    AttachmentRepositoryWriteAccess,
                    AttachmentEntity(
                        id = "att-e2e-1",
                        businessId = seeded.businessId,
                        fileName = "lunas_001.jpg",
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

                val exportedArchiveFile = File(workDir, "exported_user_file.zmbk")
                val safExporter = SafBackupExporter(
                    contentResolver = context.contentResolver,
                    appContext = context,
                    openOutputStream = { _, _ -> FileOutputStream(exportedArchiveFile) },
                    openInputStream = { _, _ -> FileInputStream(exportedArchiveFile) }
                )
                val stagingParentDir = File(workDir, "zamira_backup_staging")
                var gatesReleasedBeforeEncrypt = false

                val coordinator = FullBackupCoordinator(
                    context = context,
                    database = db,
                    sessionStore = sessionStore,
                    databaseOperationCoordinator = dbCoord,
                    attachmentOperationCoordinator = attCoord,
                    attachmentStorageManager = storageManager,
                    jobLedgerStore = ledger,
                    safBackupExporter = safExporter,
                    clock = { now + 500L },
                    stagingParentDir = stagingParentDir,
                    postPayloadStagedHook = {
                        gatesReleasedBeforeEncrypt =
                            dbCoord.maintenanceState.value.phase == DatabaseMaintenancePhase.IDLE &&
                                attCoord.operationState.value.phase == AttachmentOperationPhase.IDLE
                    }
                )

                val pwd = "PasswordZamira#2026".toCharArray()
                val result = coordinator.createAndExportFullBackup(
                    passwordChars = pwd,
                    targetUri = Uri.parse("content://com.android.externalstorage.documents/document/zamira.zmbk"),
                    kdfParameters = BackupKdfParameters(iterations = 100_000)
                )

                assertTrue("Expected Success, got $result", result is BackupExecutionResult.Success)
                val success = result as BackupExecutionResult.Success
                assertTrue(pwd.all { it == '\u0000' })
                assertTrue(gatesReleasedBeforeEncrypt)
                assertEquals(1, success.manifest.attachments.size)
                assertEquals(BackupJobStatus.COMPLETED, success.job.status)
                assertEquals(SafVerificationStatus.VERIFIED_RE_READ, success.safVerificationStatus)
                assertEquals(SafVerificationStatus.VERIFIED_RE_READ, success.job.safVerificationStatus)
                assertEquals(now + 500L, ledger.lastCompletedAtUtcMillis.first())
                assertTrue(exportedArchiveFile.isFile)
                assertEquals(exportedArchiveFile.length(), success.archiveSizeBytes)

                // Live Room DB row must be COMPLETED with VERIFIED_RE_READ
                val liveRow = db.backupJobDao().getByIdSync(success.job.jobId)
                assertNotNull(liveRow)
                assertEquals(BackupJobStatus.COMPLETED.name, liveRow!!.status)
                assertEquals(SafVerificationStatus.VERIFIED_RE_READ.name, liveRow.safVerificationStatus)
                assertNotNull(liveRow.finishedAtUtc)

                // Verify staging folder was completely deleted
                assertEquals(0, stagingParentDir.listFiles()?.size ?: 0)

                // Independently verify exported archive through codec + inspect snapshotted SQLite DB
                val verifySummary = EncryptedBackupArchiveCodec().verifyEncryptedArchive(
                    archiveFile = exportedArchiveFile,
                    passwordChars = "PasswordZamira#2026".toCharArray(),
                    tempVerifyDir = File(workDir, "independent_verify")
                )
                assertEquals(1, verifySummary.verifiedAttachmentCount)
                assertEquals(seeded.businessId, verifySummary.manifest.attachments.single().businessId)
                assertEquals(success.job.jobId, verifySummary.manifest.backupId)

                // Category A: Inside the snapshotted database.sqlite, backup_jobs row MUST still be RUNNING
                val decryptedZip = File(workDir, "decrypted_payload.zip")
                val header = EncryptedBackupArchiveCodec().readAndValidateHeader(exportedArchiveFile)
                val derivedKey = javax.crypto.SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256")
                    .generateSecret(
                        javax.crypto.spec.PBEKeySpec(
                            "PasswordZamira#2026".toCharArray(),
                            header.salt,
                            header.kdfIterations,
                            256
                        )
                    ).encoded
                val cipher = javax.crypto.Cipher.getInstance("AES/GCM/NoPadding").apply {
                    init(
                        javax.crypto.Cipher.DECRYPT_MODE,
                        javax.crypto.spec.SecretKeySpec(derivedKey, "AES"),
                        javax.crypto.spec.GCMParameterSpec(BackupKdfParameters.GCM_TAG_LENGTH_BITS, header.nonce)
                    )
                    updateAAD(header.rawHeaderBytes)
                }
                val archiveBytes = exportedArchiveFile.readBytes()
                val plainZipBytes = cipher.doFinal(
                    archiveBytes,
                    header.rawHeaderBytes.size,
                    archiveBytes.size - header.rawHeaderBytes.size
                )
                decryptedZip.writeBytes(plainZipBytes)
                val snapDbFile = File(workDir, "snapshot_inspect.sqlite")
                ZipFile(decryptedZip).use { zip ->
                    val entry = zip.getEntry(EncryptedBackupArchiveCodec.DATABASE_ENTRY_NAME)
                    assertNotNull(entry)
                    zip.getInputStream(entry).use { input ->
                        FileOutputStream(snapDbFile).use { output -> input.copyTo(output) }
                    }
                }
                val roSnap = SQLiteDatabase.openDatabase(snapDbFile.path, null, SQLiteDatabase.OPEN_READONLY)
                try {
                    roSnap.rawQuery(
                        "SELECT status, finished_at_utc FROM backup_jobs WHERE id = ?",
                        arrayOf(success.manifest.backupId)
                    ).use { cursor ->
                        assertTrue("Snapshot must contain backup_jobs row for manifest.backupId", cursor.moveToFirst())
                        assertEquals(BackupJobStatus.RUNNING.name, cursor.getString(0))
                        assertTrue("finished_at_utc must be NULL inside snapshot", cursor.isNull(1))
                    }
                } finally {
                    roSnap.close()
                }
            }
        }

    @Test
    fun `B34 handles SAF open failure, IO write failure, and ENOSPC storage-full cleanly without partial success`() =
        runBlocking {
            withTimeout(15_000L) {
                val workDir = createWorkDir("saf_failures_")
                val db = createFileBackedDb(File(workDir, "zamira.db"))
                val dbCoord = DatabaseOperationCoordinator(isMainThread = { false })
                val attCoord = AttachmentOperationCoordinator()
                val sessionStore = ProcessAuthSessionStore()
                val storageManager = AttachmentStorageManager(
                    managedRootDir = File(workDir, "zamira_attachments"),
                    stagingRootDir = File(workDir, "zamira_attachment_staging")
                )
                val dataStore = createTestDataStore(File(workDir, "backup_prefs.preferences_pb"))
                val ledger = BackupJobLedgerStore(
                    database = db,
                    databaseOperationCoordinator = dbCoord,
                    dataStore = dataStore
                )
                seedOwnerSession(db, sessionStore, 1_767_225_600_000L)

                val dummyUri = Uri.parse("content://com.android.externalstorage.documents/document/fail.zmbk")
                val stagingDir = File(workDir, "zamira_backup_staging")

                // Case 1: ContentResolver returns null stream
                val nullOpenCoord = FullBackupCoordinator(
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
                        openOutputStream = { _, _ -> null }
                    ),
                    stagingParentDir = stagingDir
                )
                val openFailResult = nullOpenCoord.createAndExportFullBackup(
                    passwordChars = "PasswordKu123".toCharArray(),
                    targetUri = dummyUri,
                    kdfParameters = BackupKdfParameters(iterations = 100_000)
                )
                assertTrue(openFailResult is BackupExecutionResult.Failure)
                assertEquals(BackupFailureReason.SAF_OPEN_FAILED, (openFailResult as BackupExecutionResult.Failure).reason)
                assertEquals(BackupJobStatus.FAILED, openFailResult.job?.status)
                assertNull(ledger.lastCompletedAtUtcMillis.first())

                // Case 2: Storage full (ENOSPC) triggers INSUFFICIENT_STORAGE + deleteDocument cleanup
                // ONLY when the destination was created for this export AND proven new empty doc.
                var deleteCalled = false
                val fullStream = object : OutputStream() {
                    private var written = 0
                    override fun write(b: Int) {
                        written++
                        if (written > 32) throw IOException("Write error", ErrnoException("write", OsConstants.ENOSPC))
                    }
                }
                val enospcCoord = FullBackupCoordinator(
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
                        openOutputStream = { _, _ -> fullStream },
                        provenNewEmptyDocumentChecker = { _, _ -> true },
                        deleteDocumentOnFailure = { _, _ -> deleteCalled = true }
                    ),
                    stagingParentDir = stagingDir
                )
                val enospcResult = enospcCoord.createAndExportFullBackup(
                    passwordChars = "PasswordKu123".toCharArray(),
                    targetUri = dummyUri,
                    kdfParameters = BackupKdfParameters(iterations = 100_000),
                    destinationCreatedForThisExport = true
                )
                assertTrue(enospcResult is BackupExecutionResult.Failure)
                assertEquals(BackupFailureReason.INSUFFICIENT_STORAGE, (enospcResult as BackupExecutionResult.Failure).reason)
                assertTrue(deleteCalled)
                assertEquals(0, stagingDir.listFiles()?.size ?: 0)

                // Case 2b: Same ENOSPC failure on unowned URI (destinationCreatedForThisExport = false)
                // or non-empty document MUST NEVER auto-delete the destination file.
                var unownedDeleteCalled = false
                val fullStream2 = object : OutputStream() {
                    private var written = 0
                    override fun write(b: Int) {
                        written++
                        if (written > 32) throw IOException("Write error", ErrnoException("write", OsConstants.ENOSPC))
                    }
                }
                val unownedEnospcCoord = FullBackupCoordinator(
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
                        openOutputStream = { _, _ -> fullStream2 },
                        provenNewEmptyDocumentChecker = { _, _ -> true },
                        deleteDocumentOnFailure = { _, _ -> unownedDeleteCalled = true }
                    ),
                    stagingParentDir = stagingDir
                )
                val unownedEnospcResult = unownedEnospcCoord.createAndExportFullBackup(
                    passwordChars = "PasswordKu123".toCharArray(),
                    targetUri = dummyUri,
                    kdfParameters = BackupKdfParameters(iterations = 100_000),
                    destinationCreatedForThisExport = false
                )
                assertTrue(unownedEnospcResult is BackupExecutionResult.Failure)
                assertFalse("Unowned URI must never be auto-deleted on failure", unownedDeleteCalled)

                // Case 3: Post-write re-read returns corrupted/truncated bytes -> SAF_VERIFICATION_FAILED + delete + ledger FAILED
                val corruptExportFile = File(workDir, "corrupt_re_read.zmbk")
                var corruptDeleteCalled = false
                val corruptCoord = FullBackupCoordinator(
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
                        openOutputStream = { _, _ -> FileOutputStream(corruptExportFile) },
                        openInputStream = { _, _ -> ByteArrayInputStream(byteArrayOf(0x01, 0x02, 0x03)) },
                        provenNewEmptyDocumentChecker = { _, _ -> true },
                        deleteDocumentOnFailure = { _, _ -> corruptDeleteCalled = true }
                    ),
                    stagingParentDir = stagingDir
                )
                val corruptResult = corruptCoord.createAndExportFullBackup(
                    passwordChars = "PasswordKu123".toCharArray(),
                    targetUri = dummyUri,
                    kdfParameters = BackupKdfParameters(iterations = 100_000),
                    destinationCreatedForThisExport = true
                )
                assertTrue("Expected Failure on corrupted re-read, got $corruptResult", corruptResult is BackupExecutionResult.Failure)
                assertEquals(
                    BackupFailureReason.SAF_VERIFICATION_FAILED,
                    (corruptResult as BackupExecutionResult.Failure).reason
                )
                assertTrue(corruptDeleteCalled)
                assertEquals(BackupJobStatus.FAILED, corruptResult.job?.status)
                assertNull(ledger.lastCompletedAtUtcMillis.first())
                assertEquals(0, stagingDir.listFiles()?.size ?: 0)

                // Case 3b: Real ContentResolver metadata probe protects pre-existing non-empty SAF document
                val safAuthority = "com.test.saf.provider"
                val existingDocUri = DocumentsContract.buildDocumentUri(safAuthority, "existing-user-doc")
                val existingCursorProvider = object : android.content.ContentProvider() {
                    override fun onCreate() = true
                    override fun query(
                        uri: Uri,
                        projection: Array<out String>?,
                        selection: String?,
                        selectionArgs: Array<out String>?,
                        sortOrder: String?
                    ): android.database.Cursor {
                        return MatrixCursor(arrayOf(OpenableColumns.SIZE, DocumentsContract.Document.COLUMN_FLAGS)).apply {
                            addRow(arrayOf<Any>(512L, DocumentsContract.Document.FLAG_SUPPORTS_DELETE))
                        }
                    }
                    override fun getType(uri: Uri) = "application/octet-stream"
                    override fun insert(uri: Uri, values: android.content.ContentValues?) = null
                    override fun delete(uri: Uri, selection: String?, selectionArgs: Array<out String>?) = 0
                    override fun update(uri: Uri, values: android.content.ContentValues?, selection: String?, selectionArgs: Array<out String>?) = 0
                }
                Shadows.shadowOf(context.contentResolver).apply {
                    org.robolectric.shadows.ShadowContentResolver.registerProviderInternal(
                        safAuthority,
                        existingCursorProvider
                    )
                }
                var existingDocDeleteCalled = false
                val preExistingCoord = FullBackupCoordinator(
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
                        openOutputStream = { _, _ -> FileOutputStream(corruptExportFile) },
                        openInputStream = { _, _ -> ByteArrayInputStream(byteArrayOf(0x01, 0x02)) },
                        deleteDocumentOnFailure = { _, _ -> existingDocDeleteCalled = true }
                    ),
                    stagingParentDir = stagingDir
                )
                val preExistingResult = preExistingCoord.createAndExportFullBackup(
                    passwordChars = "PasswordKu123".toCharArray(),
                    targetUri = existingDocUri,
                    kdfParameters = BackupKdfParameters(iterations = 100_000),
                    destinationCreatedForThisExport = true
                )
                assertTrue(preExistingResult is BackupExecutionResult.Failure)
                assertFalse(
                    "Pre-existing non-empty SAF document (SIZE=512) must NEVER be deleted on failure",
                    existingDocDeleteCalled
                )

                // Case 4: Provider refuses read-back (returns null / throws UnsupportedOperationException)
                // -> Success with honest UNVERIFIABLE_PROVIDER_NO_READ status and file preserved
                val noReadExportFile = File(workDir, "no_read_provider.zmbk")
                var noReadDeleteCalled = false
                val noReadCoord = FullBackupCoordinator(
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
                        openOutputStream = { _, _ -> FileOutputStream(noReadExportFile) },
                        openInputStream = { _, _ -> throw UnsupportedOperationException("No read-back") },
                        deleteDocumentOnFailure = { _, _ -> noReadDeleteCalled = true }
                    ),
                    stagingParentDir = stagingDir
                )
                val noReadResult = noReadCoord.createAndExportFullBackup(
                    passwordChars = "PasswordKu123".toCharArray(),
                    targetUri = dummyUri,
                    kdfParameters = BackupKdfParameters(iterations = 100_000)
                )
                assertTrue("Expected Success with UNVERIFIABLE_PROVIDER_NO_READ, got $noReadResult", noReadResult is BackupExecutionResult.Success)
                val noReadSuccess = noReadResult as BackupExecutionResult.Success
                assertEquals(SafVerificationStatus.UNVERIFIABLE_PROVIDER_NO_READ, noReadSuccess.safVerificationStatus)
                assertFalse("Provider no-read must not delete the written export", noReadDeleteCalled)
                val noReadDbRow = db.backupJobDao().getByIdSync(noReadSuccess.job.jobId)
                assertNotNull(noReadDbRow)
                assertEquals(BackupJobStatus.COMPLETED.name, noReadDbRow!!.status)
                assertEquals(
                    SafVerificationStatus.UNVERIFIABLE_PROVIDER_NO_READ.name,
                    noReadDbRow.safVerificationStatus
                )
            }
        }

    @Test
    fun `B34 enforces OWNER-only backup authorization and reconciles stale RUNNING job`() = runBlocking {
        withTimeout(10_000L) {
            val workDir = createWorkDir("owner_only_")
            val db = createFileBackedDb(File(workDir, "zamira.db"))
            val dbCoord = DatabaseOperationCoordinator(isMainThread = { false })
            val attCoord = AttachmentOperationCoordinator()
            val sessionStore = ProcessAuthSessionStore()
            val storageManager = AttachmentStorageManager(File(workDir, "att"), stagingRootDir = File(workDir, "att_stg"))
            val dataStore = createTestDataStore(File(workDir, "prefs.preferences_pb"))
            val ledger = BackupJobLedgerStore(
                database = db,
                databaseOperationCoordinator = dbCoord,
                dataStore = dataStore
            )
            val now = 1_767_225_600_000L

            // Seed business + EMPLOYEE first (backup_jobs enforces FK to businesses & users)
            db.businessDao().insert(
                BusinessEntity(
                    id = "biz-emp",
                    centralBusinessId = null,
                    businessName = "Zamira Emp",
                    ownerName = "Owner",
                    ownerPhone = "0812345",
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
                    id = "emp-1",
                    businessId = "biz-emp",
                    displayName = "Kasir",
                    phone = "081200",
                    role = UserRole.EMPLOYEE.name,
                    pinHash = "h",
                    pinSalt = "s",
                    status = UserStatus.ACTIVE.name,
                    createdAt = now,
                    lastLoginAt = now,
                    mustChangePin = 0
                )
            )

            // Simulate process crash leaving RUNNING state in authoritative Room ledger
            ledger.markRunning(
                jobId = "crashed-job",
                businessId = "biz-emp",
                initiatedByUserId = "emp-1",
                startedAtUtcMillis = now - 5000L
            )
            val reconciled = ledger.reconcileStaleRunningJob(now)
            assertEquals(BackupJobStatus.FAILED, reconciled?.status)
            assertEquals(BackupJobLedgerStore.STALE_RUNNING_ERROR_MESSAGE, reconciled?.errorSummary)

            sessionStore.markAuthenticated(
                businessId = "biz-emp",
                userId = "emp-1",
                role = UserRole.EMPLOYEE
            )

            val coordinator = FullBackupCoordinator(
                context = context,
                database = db,
                sessionStore = sessionStore,
                databaseOperationCoordinator = dbCoord,
                attachmentOperationCoordinator = attCoord,
                attachmentStorageManager = storageManager,
                jobLedgerStore = ledger
            )
            val result = coordinator.createAndExportFullBackup(
                passwordChars = "PasswordKu123".toCharArray(),
                targetUri = Uri.parse("content://doc/1")
            )
            assertTrue(result is BackupExecutionResult.Failure)
            assertEquals(BackupFailureReason.UNAUTHORIZED_ROLE, (result as BackupExecutionResult.Failure).reason)
        }
    }

    @Test
    fun `B34 MoreScreen hides backup entry for EMPLOYEE and shows it for OWNER, and BackupViewModel + BackupRestoreScreen handle validation, cancel, error, and success`() =
        runTest {
            val ownerUser = User(
                id = "owner-1",
                businessId = "biz-1",
                displayName = "Ibu Zamira",
                phone = "0812345",
                role = UserRole.OWNER,
                status = UserStatus.ACTIVE,
                createdAt = 1000L,
                lastLoginAt = 1000L,
                mustChangePin = false
            )
            val employeeUser = ownerUser.copy(id = "emp-1", role = UserRole.EMPLOYEE, displayName = "Kasir")

            // Shell renders MoreScreen entry ONLY for Owner
            val ownerTags = renderShellTags(ownerUser)
            assertTrue(ownerTags.contains("more_backup_restore_button"))
            val empTags = renderShellTags(employeeUser)
            assertFalse(empTags.contains("more_backup_restore_button"))

            // ViewModel guards non-owner open, validates passwords, handles SAF cancel, clears passwords,
            // and never automatically applies diagnostic benchmark iterations to actual backups.
            val fakeReport = KdfCalibrationReport(
                samples = listOf(
                    KdfBenchmarkSample(iterations = 100_000, durationMillis = 120L),
                    KdfBenchmarkSample(iterations = 350_000, durationMillis = 410L)
                ),
                recommendedIterations = 350_000,
                targetMinDurationMillis = 150L,
                targetMaxDurationMillis = 600L,
                hardwareCalibrationOnMinSdk26Pending = true,
                totalElapsedMillis = 530L,
                budgetExhausted = false,
                deviceSummary = "Test Device (API 36)",
                availableHeapBytes = 64L * 1024L * 1024L
            )
            var capturedKdfParameters: BackupKdfParameters? = null
            var capturedDestinationCreated = false
            val recordingFakeRepo = object : FullBackupRepository {
                override val progress = kotlinx.coroutines.flow.MutableStateFlow(BackupProgress())
                override val lastJobRecord = kotlinx.coroutines.flow.MutableStateFlow<BackupJobRecord?>(null)
                override val lastCompletedAtUtcMillis = kotlinx.coroutines.flow.MutableStateFlow<Long?>(null)
                override suspend fun createAndExportFullBackup(
                    passwordChars: CharArray,
                    targetUri: Uri,
                    kdfParameters: BackupKdfParameters,
                    destinationCreatedForThisExport: Boolean
                ): BackupExecutionResult {
                    capturedKdfParameters = kdfParameters
                    capturedDestinationCreated = destinationCreatedForThisExport
                    return BackupExecutionResult.Cancelled(job = null, message = "Dibatalkan")
                }

                override suspend fun verifyEncryptedArchive(
                    archiveUri: Uri,
                    passwordChars: CharArray
                ): BackupVerificationSummary {
                    error("Unused in test")
                }
            }
            val vm = BackupViewModel(
                fullBackupRepositoryProvider = { recordingFakeRepo },
                kdfBenchmarkRunner = { fakeReport },
                benchmarkDispatcher = testDispatcher
            )
            vm.openScreen(employeeUser)
            assertFalse(vm.uiState.value.isOpen)

            // Non-owner cannot trigger KDF benchmark
            vm.runKdfBenchmark(employeeUser)
            advanceUntilIdle()
            assertNull(vm.uiState.value.kdfBenchmarkReport)
            assertNotNull(vm.uiState.value.kdfBenchmarkError)

            vm.openScreen(ownerUser)
            assertTrue(vm.uiState.value.isOpen)

            // Owner triggers KDF benchmark cleanly — activeKdfIterations MUST remain 210_000
            vm.runKdfBenchmark(ownerUser)
            advanceUntilIdle()
            assertEquals(fakeReport, vm.uiState.value.kdfBenchmarkReport)
            assertEquals(BackupKdfParameters.DEFAULT_PBKDF2_ITERATIONS, vm.uiState.value.activeKdfIterations)
            assertNull(vm.uiState.value.kdfBenchmarkError)

            vm.onPasswordChanged("short")
            vm.onConfirmPasswordChanged("short")
            assertFalse(vm.validateReadyForSafPicker(ownerUser))
            assertNotNull(vm.uiState.value.validationError)

            vm.onPasswordChanged("ZamiraPass123")
            vm.onConfirmPasswordChanged("MismatchPass123")
            assertFalse(vm.validateReadyForSafPicker(ownerUser))

            vm.onConfirmPasswordChanged("ZamiraPass123")
            assertTrue(vm.validateReadyForSafPicker(ownerUser))

            // User cancels SAF picker (null URI)
            vm.onSafExportUriResult(null, ownerUser)
            assertTrue(vm.uiState.value.wasSafPickerCancelled)

            // Even after KDF benchmark recommended 350_000, SAF export passes DEFAULT 210_000 + destinationCreated=true
            vm.onSafExportUriResult(Uri.parse("content://com.android.externalstorage.documents/document/out.zmbk"), ownerUser)
            advanceUntilIdle()
            assertEquals(BackupKdfParameters.DEFAULT_PBKDF2_ITERATIONS, capturedKdfParameters?.iterations)
            assertTrue(capturedDestinationCreated)

            // Before benchmark runs, UI still displays active KDF param, minSdk 26 PENDING status, and non-auto-apply notice
            val initialKdfTree = renderBackupScreen(
                ownerUser,
                BackupUiState(isOpen = true)
            )
            assertTrue(initialKdfTree.tags.contains("backup_kdf_active_param_row"))
            assertTrue(initialKdfTree.tags.contains("backup_kdf_hardware_status_row"))
            assertTrue(initialKdfTree.tags.contains("backup_kdf_pending_notice"))
            assertTrue(initialKdfTree.texts.any { it.contains("210000") && it.contains("bawaan") })
            assertTrue(initialKdfTree.texts.any { it.contains("PENDING") })

            // Confirm screen renders maintenance banner, irrecoverable warning, retention notice, KDF diagnostic card for Owner
            val activeTree = renderBackupScreen(
                ownerUser,
                BackupUiState(
                    isOpen = true,
                    isRunning = true,
                    progress = BackupProgress(stage = BackupStage.DRAINING_AND_SNAPSHOT, statusDetail = "Menjeda transaksi..."),
                    validationError = null,
                    kdfBenchmarkReport = fakeReport
                )
            )
            assertTrue(activeTree.tags.contains("backup_maintenance_banner"))
            assertTrue(activeTree.tags.contains("backup_irrecoverable_warning_banner"))
            assertTrue(activeTree.tags.contains("backup_retention_notice_card"))
            assertTrue(activeTree.tags.contains("backup_kdf_diagnostic_card"))
            assertTrue(activeTree.tags.contains("backup_kdf_active_param_row"))
            assertTrue(activeTree.tags.contains("backup_kdf_hardware_status_row"))
            assertTrue(activeTree.tags.contains("backup_kdf_pending_notice"))
            assertTrue(activeTree.texts.any { it.contains("tidak diterapkan otomatis") })
            assertTrue(activeTree.texts.any { it.contains("210000") && it.contains("bawaan") })

            // Employee must not see KDF diagnostic card even if report exists
            val empScreenTree = renderBackupScreen(
                employeeUser,
                BackupUiState(
                    isOpen = true,
                    kdfBenchmarkReport = fakeReport
                )
            )
            assertFalse(empScreenTree.tags.contains("backup_kdf_diagnostic_card"))

            val errTree = renderBackupScreen(
                ownerUser,
                BackupUiState(
                    isOpen = true,
                    isRunning = false,
                    feedbackError = "Penyimpanan tujuan penuh."
                )
            )
            assertTrue(errTree.tags.contains("backup_error_banner"))
            assertTrue(errTree.tags.contains("backup_retry_button"))

            val successTree = renderBackupScreen(
                ownerUser,
                BackupUiState(
                    isOpen = true,
                    isRunning = false,
                    feedbackSuccess = BackupSuccessFeedback(
                        archiveSizeBytes = 2048L,
                        attachmentCount = 3,
                        completedAtUtcMillis = 1_767_225_600_000L,
                        safVerificationStatus = SafVerificationStatus.VERIFIED_RE_READ
                    )
                )
            )
            assertTrue(successTree.tags.contains("backup_success_banner"))

            val unverifiedSuccessTree = renderBackupScreen(
                ownerUser,
                BackupUiState(
                    isOpen = true,
                    isRunning = false,
                    feedbackSuccess = BackupSuccessFeedback(
                        archiveSizeBytes = 2048L,
                        attachmentCount = 3,
                        completedAtUtcMillis = 1_767_225_600_000L,
                        safVerificationStatus = SafVerificationStatus.UNVERIFIABLE_PROVIDER_NO_READ,
                        safVerificationDetail = "Provider tidak mendukung baca-ulang."
                    )
                )
            )
            assertTrue(unverifiedSuccessTree.tags.contains("backup_success_unverified_banner"))

            vm.resetForSessionChange()
            assertFalse(vm.uiState.value.isOpen)
            assertEquals("", vm.uiState.value.passwordInput)
            assertEquals("", vm.uiState.value.confirmPasswordInput)
            assertNull(vm.uiState.value.kdfBenchmarkReport)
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
                businessName = "Zamira Backup E2E",
                ownerName = "Pemilik",
                ownerPhone = "081234567890",
                businessAddress = "Jl. Backup",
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
                deviceName = "HP Kasir",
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

    private fun createTestDataStore(file: File): DataStore<Preferences> {
        return PreferenceDataStoreFactory.create(produceFile = { file })
    }

    private fun createWorkDir(prefix: String): File =
        File(context.cacheDir, "$prefix${UUID.randomUUID()}").apply { mkdirs() }.also { tempDirs.add(it) }

    private data class RenderedTree(
        val tags: Set<String>,
        val texts: Set<String>
    )

    private fun renderShellTags(activeUser: User): Set<String> {
        val controller = Robolectric.buildActivity(ComponentActivity::class.java).setup()
        var composeView: ComposeView? = null
        try {
            val activity = controller.get()
            val view = ComposeView(activity)
            composeView = view
            view.setContent {
                LaundryManagementTheme {
                    LaundryAppShell(
                        selectedDestination = MainDestination.LAINNYA,
                        onSelectDestination = {},
                        homeUiState = HomeUiState(configuredBusinessName = "Zamira Wash"),
                        selectedOrderFilter = OrderFilter.ALL,
                        onSelectOrderFilter = {},
                        onOpenOrdersWithFilter = {},
                        customerSearchQuery = "",
                        onCustomerSearchQueryChange = {},
                        activeUser = activeUser
                    )
                }
            }
            activity.setContentView(view)
            pumpFrames()
            val root = findRootForTest(view)!!.semanticsOwner.unmergedRootSemanticsNode
            val tags = mutableSetOf<String>()
            val texts = mutableSetOf<String>()
            collectTagsAndTexts(root, tags, texts)
            return tags
        } finally {
            composeView?.disposeComposition()
            controller.pause().stop().destroy()
            Shadows.shadowOf(Looper.getMainLooper()).idle()
        }
    }

    private fun renderBackupScreen(
        activeUser: User,
        uiState: BackupUiState
    ): RenderedTree {
        val controller = Robolectric.buildActivity(ComponentActivity::class.java).setup()
        var composeView: ComposeView? = null
        try {
            val activity = controller.get()
            val view = ComposeView(activity)
            composeView = view
            view.setContent {
                LaundryManagementTheme {
                    BackupRestoreScreen(
                        activeUser = activeUser,
                        uiState = uiState,
                        onPasswordChange = {},
                        onConfirmPasswordChange = {},
                        onValidateBeforeSaf = { true },
                        suggestBackupFileName = { "zamira-backup.zmbk" },
                        onSafExportUriSelected = {},
                        onDismissFeedback = {},
                        onClose = {}
                    )
                }
            }
            activity.setContentView(view)
            pumpFrames()
            val root = findRootForTest(view)!!.semanticsOwner.unmergedRootSemanticsNode
            val tags = mutableSetOf<String>()
            val texts = mutableSetOf<String>()
            collectTagsAndTexts(root, tags, texts)
            return RenderedTree(tags, texts)
        } finally {
            composeView?.disposeComposition()
            controller.pause().stop().destroy()
            Shadows.shadowOf(Looper.getMainLooper()).idle()
        }
    }

    private fun pumpFrames(count: Int = 4) {
        repeat(count) {
            androidx.compose.runtime.snapshots.Snapshot.sendApplyNotifications()
            Shadows.shadowOf(Looper.getMainLooper()).idle()
            Shadows.shadowOf(Looper.getMainLooper()).idleFor(java.time.Duration.ofMillis(16))
            Shadows.shadowOf(Looper.getMainLooper()).idle()
        }
    }

    private fun findRootForTest(view: View): RootForTest? {
        if (view is RootForTest) return view
        if (view is ViewGroup) {
            for (index in 0 until view.childCount) {
                val found = findRootForTest(view.getChildAt(index))
                if (found != null) return found
            }
        }
        return null
    }

    private fun collectTagsAndTexts(
        node: SemanticsNode,
        tagsOut: MutableSet<String>,
        textsOut: MutableSet<String>
    ) {
        node.config.getOrNull(SemanticsProperties.TestTag)?.let { tagsOut.add(it) }
        node.config.getOrNull(SemanticsProperties.Text)?.forEach { annotated ->
            textsOut.add(annotated.text)
        }
        node.children.forEach { child -> collectTagsAndTexts(child, tagsOut, textsOut) }
    }
}
