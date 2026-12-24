package com.nizamkhadijah.laundrymanagement.backup

import android.content.Context
import android.net.Uri
import android.os.Looper
import android.view.View
import android.view.ViewGroup
import androidx.compose.ui.node.RootForTest
import androidx.compose.ui.semantics.SemanticsNode
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.room.Room
import androidx.sqlite.db.SupportSQLiteDatabase
import androidx.test.core.app.ApplicationProvider
import com.nizamkhadijah.laundrymanagement.ColdStartStartupGateState
import com.nizamkhadijah.laundrymanagement.MainActivity
import com.nizamkhadijah.laundrymanagement.ZamiraWashApplication
import com.nizamkhadijah.laundrymanagement.data.backup.ActiveDatabasePresence
import com.nizamkhadijah.laundrymanagement.data.backup.BackupJobLedgerStore
import com.nizamkhadijah.laundrymanagement.data.backup.ColdStartActivationOutcome
import com.nizamkhadijah.laundrymanagement.data.backup.ColdStartRestoreActivationManager
import com.nizamkhadijah.laundrymanagement.data.backup.DefaultJournalFileOps
import com.nizamkhadijah.laundrymanagement.data.backup.FullBackupCoordinator
import com.nizamkhadijah.laundrymanagement.data.backup.JournalFileOps
import com.nizamkhadijah.laundrymanagement.data.backup.PendingRestoreJournalStore
import com.nizamkhadijah.laundrymanagement.data.backup.RestoreCoordinator
import com.nizamkhadijah.laundrymanagement.data.backup.SafBackupExporter
import com.nizamkhadijah.laundrymanagement.data.backup.StartupHealthCheckResult
import com.nizamkhadijah.laundrymanagement.data.local.dao.RepositoryOnlyDomainGDaoWrite
import com.nizamkhadijah.laundrymanagement.data.local.database.AppDatabase
import com.nizamkhadijah.laundrymanagement.data.local.database.DatabaseOperationCoordinator
import com.nizamkhadijah.laundrymanagement.data.local.entity.AttachmentEntity
import com.nizamkhadijah.laundrymanagement.data.local.entity.BusinessEntity
import com.nizamkhadijah.laundrymanagement.data.local.entity.RegisteredDeviceEntity
import com.nizamkhadijah.laundrymanagement.data.local.entity.UserEntity
import com.nizamkhadijah.laundrymanagement.data.local.entity.UserSessionEntity
import com.nizamkhadijah.laundrymanagement.data.repository.AttachmentRepositoryWriteAccess
import com.nizamkhadijah.laundrymanagement.domain.attachment.AttachmentOperationCoordinator
import com.nizamkhadijah.laundrymanagement.domain.attachment.AttachmentStorageManager
import com.nizamkhadijah.laundrymanagement.domain.attachment.StagedAttachmentCopyOutcome
import com.nizamkhadijah.laundrymanagement.domain.backup.BackupExecutionResult
import com.nizamkhadijah.laundrymanagement.domain.backup.BackupKdfParameters
import com.nizamkhadijah.laundrymanagement.domain.backup.PostStartupRestoreOutcome
import com.nizamkhadijah.laundrymanagement.domain.backup.PostStartupRestoreOutcomeStatus
import com.nizamkhadijah.laundrymanagement.domain.backup.RestoreActivationJournal
import com.nizamkhadijah.laundrymanagement.domain.backup.RestoreActivationState
import com.nizamkhadijah.laundrymanagement.domain.backup.RestoreConfirmationResult
import com.nizamkhadijah.laundrymanagement.domain.backup.RestoreFailureReason
import com.nizamkhadijah.laundrymanagement.domain.backup.RestoreJournalReadResult
import com.nizamkhadijah.laundrymanagement.domain.backup.RestorePreparationResult
import com.nizamkhadijah.laundrymanagement.domain.model.AttachmentStatus
import com.nizamkhadijah.laundrymanagement.domain.model.AttachmentType
import com.nizamkhadijah.laundrymanagement.domain.model.BusinessStatus
import com.nizamkhadijah.laundrymanagement.domain.model.DeviceStatus
import com.nizamkhadijah.laundrymanagement.domain.model.DeviceType
import com.nizamkhadijah.laundrymanagement.domain.model.RegistrationStatus
import com.nizamkhadijah.laundrymanagement.domain.model.UserRole
import com.nizamkhadijah.laundrymanagement.domain.model.UserSessionStatus
import com.nizamkhadijah.laundrymanagement.domain.model.UserStatus
import com.nizamkhadijah.laundrymanagement.domain.security.PinHasher
import com.nizamkhadijah.laundrymanagement.domain.security.ProcessAuthSessionStore
import java.io.ByteArrayInputStream
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.io.IOException
import java.io.SyncFailedException
import java.nio.file.AtomicMoveNotSupportedException
import java.util.UUID
import java.util.concurrent.atomic.AtomicBoolean
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.resetMain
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
class ColdStartHardeningRecoveryTest {

    private val testDispatcher = StandardTestDispatcher()
    private lateinit var context: Context
    private val tempDirs = mutableListOf<File>()
    private val openDatabases = mutableListOf<AppDatabase>()
    private val fastKdf = BackupKdfParameters(iterations = BackupKdfParameters.MIN_PBKDF2_ITERATIONS)

    private class SimulatedProcessKillException(val checkpoint: RestoreActivationState) :
        Error("Simulated process death at $checkpoint")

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
        app.resetStartupGateForTesting(manager = null)
        if (app.isAppContainerInitialized()) {
            app.appContainer.processAuthSessionStore.clear()
        }
        openDatabases.forEach { if (it.isOpen) it.close() }
        openDatabases.clear()
        tempDirs.forEach { it.deleteRecursively() }
        tempDirs.clear()
        Shadows.shadowOf(Looper.getMainLooper()).idle()
        ShadowChoreographer.reset()
        Dispatchers.resetMain()
    }

    // 1. Crash setelah COMMITTED dipersist sebelum cleanup rollback
    @Test
    fun `01 crash after COMMITTED persisted before rollback cleanup resumes cleanup idempotently without rollback`(): Unit =
        runBlocking {
            withTimeout(25_000L) {
                val bundle = prepareScheduledPair("h01_committed_before_cleanup_")
                val managerWithCrash = ColdStartRestoreActivationManager(
                    context = context,
                    activeDbFileProvider = { bundle.activeDbFile },
                    activeAttachmentsDirProvider = { bundle.activeAttDir },
                    workspaceDirProvider = { bundle.workspaceDir },
                    onAfterJournalTransition = { state ->
                        if (state == RestoreActivationState.COMMITTED) {
                            throw SimulatedProcessKillException(state)
                        }
                    }
                )
                assertTrue(managerWithCrash.executeOnApplicationCreate() is ColdStartActivationOutcome.ActivatedAwaitingHealthCheck)

                val db = openRoom(bundle.activeDbFile)
                val killed = try {
                    managerWithCrash.verifyStartupHealthCheckAndComplete(db)
                    false
                } catch (_: SimulatedProcessKillException) {
                    true
                }
                db.close()
                openDatabases.remove(db)

                assertTrue("Expected crash right after COMMITTED journal persisted", killed)
                val midRead = managerWithCrash.journalStore.readJournalClassified() as RestoreJournalReadResult.Valid
                assertEquals(RestoreActivationState.COMMITTED, midRead.journal.state)
                assertEquals(PostStartupRestoreOutcomeStatus.SUCCEEDED, managerWithCrash.journalStore.readLastResultOrNull()?.status)
                val rollbackDir = File(bundle.workspaceDir, "${PendingRestoreJournalStore.ROLLBACK_DIR_NAME}/${midRead.journal.restoreId}")
                assertTrue("Rollback dir must still exist when crash happens right after COMMITTED", rollbackDir.exists())

                // Next cold start resumes COMMITTED cleanup without rolling back restored data
                val nextManager = ColdStartRestoreActivationManager(
                    context = context,
                    activeDbFileProvider = { bundle.activeDbFile },
                    activeAttachmentsDirProvider = { bundle.activeAttDir },
                    workspaceDirProvider = { bundle.workspaceDir }
                )
                val outcome = nextManager.executeOnApplicationCreate()
                assertTrue("Expected TerminalCleanupCompleted, got $outcome", outcome is ColdStartActivationOutcome.TerminalCleanupCompleted)
                assertEquals(
                    PostStartupRestoreOutcomeStatus.SUCCEEDED,
                    (outcome as ColdStartActivationOutcome.TerminalCleanupCompleted).outcome.status
                )
                assertTrue(nextManager.journalStore.readJournalClassified() is RestoreJournalReadResult.Absent)
                assertFalse(rollbackDir.exists())
                assertRestoredDataIntact(bundle)
            }
        }

    // 2. Crash di tengah cleanup rollback
    @Test
    fun `02 crash during rollback cleanup resumes cleanup idempotently on next cold start`(): Unit =
        runBlocking {
            withTimeout(25_000L) {
                val bundle = prepareScheduledPair("h02_crash_mid_cleanup_")
                val prepManager = ColdStartRestoreActivationManager(
                    context = context,
                    activeDbFileProvider = { bundle.activeDbFile },
                    activeAttachmentsDirProvider = { bundle.activeAttDir },
                    workspaceDirProvider = { bundle.workspaceDir }
                )
                assertTrue(prepManager.executeOnApplicationCreate() is ColdStartActivationOutcome.ActivatedAwaitingHealthCheck)
                prepManager.scheduleRollbackIfAwaitingHealthCheck("forced rollback test")

                val crashManager = ColdStartRestoreActivationManager(
                    context = context,
                    activeDbFileProvider = { bundle.activeDbFile },
                    activeAttachmentsDirProvider = { bundle.activeAttDir },
                    workspaceDirProvider = { bundle.workspaceDir },
                    onDuringTerminalCleanup = { state ->
                        if (state == RestoreActivationState.ROLLED_BACK) {
                            throw SimulatedProcessKillException(state)
                        }
                    }
                )
                val crashed = try {
                    crashManager.executeOnApplicationCreate()
                    false
                } catch (_: SimulatedProcessKillException) {
                    true
                }
                assertTrue(crashed)

                val validJournal = crashManager.journalStore.readJournalClassified() as RestoreJournalReadResult.Valid
                assertEquals(RestoreActivationState.ROLLED_BACK, validJournal.journal.state)
                val candidateDir = File(bundle.workspaceDir, "${PendingRestoreJournalStore.CANDIDATES_DIR_NAME}/${validJournal.journal.restoreId}")
                val rollbackDir = File(bundle.workspaceDir, "${PendingRestoreJournalStore.ROLLBACK_DIR_NAME}/${validJournal.journal.restoreId}")
                assertFalse("Candidate dir deleted before crash hook", candidateDir.exists())
                assertTrue("Rollback dir remained halfway through cleanup", rollbackDir.exists())

                // Next cold start finishes remaining cleanup cleanly and preserves original data
                val recoveryManager = ColdStartRestoreActivationManager(
                    context = context,
                    activeDbFileProvider = { bundle.activeDbFile },
                    activeAttachmentsDirProvider = { bundle.activeAttDir },
                    workspaceDirProvider = { bundle.workspaceDir }
                )
                val finishOutcome = recoveryManager.executeOnApplicationCreate()
                assertTrue(finishOutcome is ColdStartActivationOutcome.TerminalCleanupCompleted)
                assertEquals(
                    PostStartupRestoreOutcomeStatus.ROLLED_BACK,
                    (finishOutcome as ColdStartActivationOutcome.TerminalCleanupCompleted).outcome.status
                )
                assertTrue(recoveryManager.journalStore.readJournalClassified() is RestoreJournalReadResult.Absent)
                assertFalse(rollbackDir.exists())
                assertOriginalDataIntact(bundle)
            }
        }

    // 3. Crash setelah ROLLED_BACK dipersist sebelum cleanup
    @Test
    fun `03 crash after ROLLED_BACK persisted before cleanup completes cleanup without re-running rollback`(): Unit =
        runBlocking {
            withTimeout(25_000L) {
                val bundle = prepareScheduledPair("h03_rolled_back_before_cleanup_")
                val prepManager = ColdStartRestoreActivationManager(
                    context = context,
                    activeDbFileProvider = { bundle.activeDbFile },
                    activeAttachmentsDirProvider = { bundle.activeAttDir },
                    workspaceDirProvider = { bundle.workspaceDir }
                )
                assertTrue(prepManager.executeOnApplicationCreate() is ColdStartActivationOutcome.ActivatedAwaitingHealthCheck)
                prepManager.scheduleRollbackIfAwaitingHealthCheck("startup failure")

                val crashManager = ColdStartRestoreActivationManager(
                    context = context,
                    activeDbFileProvider = { bundle.activeDbFile },
                    activeAttachmentsDirProvider = { bundle.activeAttDir },
                    workspaceDirProvider = { bundle.workspaceDir },
                    onAfterJournalTransition = { state ->
                        if (state == RestoreActivationState.ROLLED_BACK) {
                            throw SimulatedProcessKillException(state)
                        }
                    }
                )
                val crashed = try {
                    crashManager.executeOnApplicationCreate()
                    false
                } catch (_: SimulatedProcessKillException) {
                    true
                }
                assertTrue(crashed)

                val validJournal = crashManager.journalStore.readJournalClassified() as RestoreJournalReadResult.Valid
                assertEquals(RestoreActivationState.ROLLED_BACK, validJournal.journal.state)
                val rollbackDir = File(bundle.workspaceDir, "${PendingRestoreJournalStore.ROLLBACK_DIR_NAME}/${validJournal.journal.restoreId}")
                assertTrue("Rollback dir preserved before cleanup started", rollbackDir.exists())
                assertOriginalDataIntact(bundle)

                val nextManager = ColdStartRestoreActivationManager(
                    context = context,
                    activeDbFileProvider = { bundle.activeDbFile },
                    activeAttachmentsDirProvider = { bundle.activeAttDir },
                    workspaceDirProvider = { bundle.workspaceDir }
                )
                val finished = nextManager.executeOnApplicationCreate()
                assertTrue(finished is ColdStartActivationOutcome.TerminalCleanupCompleted)
                assertEquals(
                    PostStartupRestoreOutcomeStatus.ROLLED_BACK,
                    (finished as ColdStartActivationOutcome.TerminalCleanupCompleted).outcome.status
                )
                assertTrue(nextManager.journalStore.readJournalClassified() is RestoreJournalReadResult.Absent)
                assertFalse(rollbackDir.exists())
                assertOriginalDataIntact(bundle)
            }
        }

    // 4. Crash setelah cleanup selesai tetapi sebelum jurnal dihapus
    @Test
    fun `04 crash after cleanup finished before journal deleted clears journal idempotently and preserves last result`(): Unit =
        runBlocking {
            withTimeout(25_000L) {
                val bundle = prepareScheduledPair("h04_after_cleanup_before_clear_")
                val crashManager = ColdStartRestoreActivationManager(
                    context = context,
                    activeDbFileProvider = { bundle.activeDbFile },
                    activeAttachmentsDirProvider = { bundle.activeAttDir },
                    workspaceDirProvider = { bundle.workspaceDir },
                    onBeforeJournalDeleteInTerminalState = { state ->
                        if (state == RestoreActivationState.COMMITTED) {
                            throw SimulatedProcessKillException(state)
                        }
                    }
                )
                assertTrue(crashManager.executeOnApplicationCreate() is ColdStartActivationOutcome.ActivatedAwaitingHealthCheck)
                val db = openRoom(bundle.activeDbFile)
                val crashed = try {
                    crashManager.verifyStartupHealthCheckAndComplete(db)
                    false
                } catch (_: SimulatedProcessKillException) {
                    true
                }
                db.close()
                openDatabases.remove(db)
                assertTrue(crashed)

                val validJournal = crashManager.journalStore.readJournalClassified() as RestoreJournalReadResult.Valid
                assertEquals(RestoreActivationState.COMMITTED, validJournal.journal.state)
                val rollbackDir = File(bundle.workspaceDir, "${PendingRestoreJournalStore.ROLLBACK_DIR_NAME}/${validJournal.journal.restoreId}")
                assertFalse("Rollback dir was already cleaned", rollbackDir.exists())

                val nextManager = ColdStartRestoreActivationManager(
                    context = context,
                    activeDbFileProvider = { bundle.activeDbFile },
                    activeAttachmentsDirProvider = { bundle.activeAttDir },
                    workspaceDirProvider = { bundle.workspaceDir }
                )
                val outcome = nextManager.executeOnApplicationCreate()
                assertTrue(outcome is ColdStartActivationOutcome.TerminalCleanupCompleted)
                assertTrue(nextManager.journalStore.readJournalClassified() is RestoreJournalReadResult.Absent)
                assertEquals(PostStartupRestoreOutcomeStatus.SUCCEEDED, nextManager.journalStore.readLastResultOrNull()?.status)
                assertRestoredDataIntact(bundle)
            }
        }

    // 5. Jurnal malformed sementara direktori rollback masih ada
    @Test
    fun `05 malformed journal while rollback directory exists classifies CORRUPT and preserves rollback`(): Unit =
        runBlocking {
            withTimeout(25_000L) {
                val bundle = prepareScheduledPair("h05_malformed_journal_")
                val manager = ColdStartRestoreActivationManager(
                    context = context,
                    activeDbFileProvider = { bundle.activeDbFile },
                    activeAttachmentsDirProvider = { bundle.activeAttDir },
                    workspaceDirProvider = { bundle.workspaceDir }
                )
                val act = manager.executeOnApplicationCreate() as ColdStartActivationOutcome.ActivatedAwaitingHealthCheck
                val rollbackDir = File(bundle.workspaceDir, act.journal.rollbackRelativePath)
                assertTrue(rollbackDir.isDirectory)

                manager.journalStore.journalFile.writeText("{ malformed_json ::: broken !!!", Charsets.UTF_8)
                val read = manager.journalStore.readJournalClassified()
                assertTrue("Expected Corrupt journal, got $read", read is RestoreJournalReadResult.Corrupt)

                val coldStart = manager.executeOnApplicationCreate()
                assertTrue("Expected BlockedCorruptJournal, got $coldStart", coldStart is ColdStartActivationOutcome.BlockedCorruptJournal)
                assertTrue("Rollback dir must NEVER be deleted when journal is CORRUPT", rollbackDir.exists())
                assertTrue("Corrupt journal file must be preserved for forensics/recovery", manager.journalStore.journalFile.exists())
            }
        }

    // 6. Jurnal terpotong setelah process death
    @Test
    fun `06 truncated journal after process death is classified CORRUPT and blocks new restore`(): Unit =
        runBlocking {
            withTimeout(25_000L) {
                val bundle = prepareScheduledPair("h06_truncated_journal_")
                val manager = ColdStartRestoreActivationManager(
                    context = context,
                    activeDbFileProvider = { bundle.activeDbFile },
                    activeAttachmentsDirProvider = { bundle.activeAttDir },
                    workspaceDirProvider = { bundle.workspaceDir }
                )
                val raw = manager.journalStore.journalFile.readText(Charsets.UTF_8)
                assertTrue(raw.length > 40)
                manager.journalStore.journalFile.writeText(raw.substring(0, raw.length / 2), Charsets.UTF_8)

                val classified = manager.journalStore.readJournalClassified()
                assertTrue("Truncated journal must be Corrupt, got $classified", classified is RestoreJournalReadResult.Corrupt)

                val prepWhileCorrupt = bundle.coordinator.prepareRestoreFromUri(
                    archiveUri = Uri.fromFile(bundle.archiveFile),
                    passwordChars = TEST_PASSWORD.toCharArray()
                )
                assertTrue(prepWhileCorrupt is RestorePreparationResult.Failure)
                assertEquals(
                    RestoreFailureReason.CORRUPT_RESTORE_JOURNAL,
                    (prepWhileCorrupt as RestorePreparationResult.Failure).reason
                )
            }
        }

    // 7. Startup dengan jurnal CORRUPT tidak menghapus rollback atau candidates
    @Test
    fun `07 cold start with CORRUPT journal never cleans rollback or candidate directories`(): Unit =
        runBlocking {
            withTimeout(25_000L) {
                val bundle = prepareScheduledPair("h07_corrupt_no_cleanup_")
                val manager = ColdStartRestoreActivationManager(
                    context = context,
                    activeDbFileProvider = { bundle.activeDbFile },
                    activeAttachmentsDirProvider = { bundle.activeAttDir },
                    workspaceDirProvider = { bundle.workspaceDir }
                )
                val act = manager.executeOnApplicationCreate() as ColdStartActivationOutcome.ActivatedAwaitingHealthCheck
                val rollbackDir = File(bundle.workspaceDir, act.journal.rollbackRelativePath)
                val candidateDir = File(bundle.workspaceDir, "${PendingRestoreJournalStore.CANDIDATES_DIR_NAME}/${act.journal.restoreId}")
                assertTrue(rollbackDir.exists() && candidateDir.exists())

                // Flip checksum in envelope
                val originalText = manager.journalStore.journalFile.readText(Charsets.UTF_8)
                manager.journalStore.journalFile.writeText(originalText.replace("checksumSha256", "checksumSha256_BAD"))

                val outcome = manager.executeOnApplicationCreate()
                assertTrue(outcome is ColdStartActivationOutcome.BlockedCorruptJournal)
                assertTrue("Rollback must remain on disk", rollbackDir.exists())
                assertTrue("Candidates must remain on disk", candidateDir.exists())
                assertFalse("New backup must be blocked while journal is CORRUPT", !manager.hasPendingJournal())
            }
        }

    // 8. Rollback gagal tidak menginisialisasi AppContainer atau membuka Room
    @Test
    fun `08 failed rollback blocks startup gate without initializing AppContainer or opening Room`(): Unit =
        runBlocking {
            withTimeout(25_000L) {
                val bundle = prepareScheduledPair("h08_app_gate_failed_rollback_")
                val prep = ColdStartRestoreActivationManager(
                    context = context,
                    activeDbFileProvider = { bundle.activeDbFile },
                    activeAttachmentsDirProvider = { bundle.activeAttDir },
                    workspaceDirProvider = { bundle.workspaceDir }
                )
                val act = prep.executeOnApplicationCreate() as ColdStartActivationOutcome.ActivatedAwaitingHealthCheck
                prep.scheduleRollbackIfAwaitingHealthCheck("corrupt post-restore")
                // Remove rollback main DB file so rollback deterministically fails with FailedRollbackError
                val rollbackMainDb = File(bundle.workspaceDir, "${act.journal.rollbackRelativePath}/db/${bundle.activeDbFile.name}")
                assertTrue(rollbackMainDb.delete())

                val app = context as ZamiraWashApplication
                app.resetStartupGateForTesting(prep)

                assertTrue(app.startupGateState.value is ColdStartStartupGateState.Blocked)
                assertFalse("AppContainer MUST NOT initialize when rollback failed", app.isAppContainerInitialized())

                val activityController = Robolectric.buildActivity(MainActivity::class.java).setup()
                pumpFrames()
                assertFalse("AppContainer MUST NOT initialize during MainActivity launch while blocked", app.isAppContainerInitialized())

                val activity = activityController.get()
                val tags = collectTags(activity.window.decorView.rootView)
                assertTrue("Expected startup_recovery_blocked_screen, got $tags", tags.contains("startup_recovery_blocked_screen"))
                assertTrue(tags.contains("startup_recovery_retry_button"))

                val threwOnAccess = try {
                    app.appContainer
                    false
                } catch (_: IllegalStateException) {
                    true
                }
                assertTrue("Direct access to appContainer while Blocked must throw", threwOnAccess)
                activityController.pause().stop().destroy()
            }
        }

    // 9. Retry recovery pada startup berhasil sebelum Room dibuat
    @Test
    fun `09 startup recovery retry succeeds before Room is created and only then initializes AppContainer`(): Unit =
        runBlocking {
            withTimeout(25_000L) {
                val bundle = prepareScheduledPair("h09_retry_before_room_")
                val shouldFailSync = AtomicBoolean(true)
                val manager = ColdStartRestoreActivationManager(
                    context = context,
                    activeDbFileProvider = { bundle.activeDbFile },
                    activeAttachmentsDirProvider = { bundle.activeAttDir },
                    workspaceDirProvider = { bundle.workspaceDir },
                    fileSyncAction = { out ->
                        if (shouldFailSync.get()) {
                            throw SyncFailedException("Transient storage sync failure")
                        }
                        out.fd.sync()
                    }
                )
                // Put into AWAITING_STARTUP_HEALTH_CHECK first using clean manager, then schedule rollback
                val bootstrap = ColdStartRestoreActivationManager(
                    context = context,
                    activeDbFileProvider = { bundle.activeDbFile },
                    activeAttachmentsDirProvider = { bundle.activeAttDir },
                    workspaceDirProvider = { bundle.workspaceDir }
                )
                assertTrue(bootstrap.executeOnApplicationCreate() is ColdStartActivationOutcome.ActivatedAwaitingHealthCheck)
                bootstrap.scheduleRollbackIfAwaitingHealthCheck("need rollback")

                val app = context as ZamiraWashApplication
                app.resetStartupGateForTesting(manager)
                assertTrue(app.startupGateState.value is ColdStartStartupGateState.Blocked)
                assertFalse(app.isAppContainerInitialized())

                val activityController = Robolectric.buildActivity(MainActivity::class.java).setup()
                pumpFrames()
                assertTrue(collectTags(activityController.get().window.decorView.rootView).contains("startup_recovery_blocked_screen"))
                assertFalse(app.isAppContainerInitialized())

                // Fix transient fault and retry BEFORE AppContainer / Room was ever created
                shouldFailSync.set(false)
                val retryGate = app.retryColdStartRecoveryBlocking()
                assertTrue("Expected Ready after retry, got $retryGate", retryGate is ColdStartStartupGateState.Ready)
                assertTrue((retryGate as ColdStartStartupGateState.Ready).outcome is ColdStartActivationOutcome.RolledBack)
                assertTrue("AppContainer should initialize cleanly ONLY after recovery succeeded", app.isAppContainerInitialized())
                pumpFrames()
                assertFalse(collectTags(activityController.get().window.decorView.rootView).contains("startup_recovery_blocked_screen"))
                activityController.pause().stop().destroy()
                assertOriginalDataIntact(bundle)
            }
        }

    // 10. Retry recovery setelah kegagalan transien
    @Test
    fun `10 transient rollback failure preserves backup copy and succeeds completely on retry`(): Unit =
        runBlocking {
            withTimeout(25_000L) {
                val bundle = prepareScheduledPair("h10_transient_retry_")
                val bootstrap = ColdStartRestoreActivationManager(
                    context = context,
                    activeDbFileProvider = { bundle.activeDbFile },
                    activeAttachmentsDirProvider = { bundle.activeAttDir },
                    workspaceDirProvider = { bundle.workspaceDir }
                )
                assertTrue(bootstrap.executeOnApplicationCreate() is ColdStartActivationOutcome.ActivatedAwaitingHealthCheck)
                bootstrap.scheduleRollbackIfAwaitingHealthCheck("transient test")

                val failOnce = AtomicBoolean(true)
                val manager = ColdStartRestoreActivationManager(
                    context = context,
                    activeDbFileProvider = { bundle.activeDbFile },
                    activeAttachmentsDirProvider = { bundle.activeAttDir },
                    workspaceDirProvider = { bundle.workspaceDir },
                    fileSyncAction = { out ->
                        if (failOnce.compareAndSet(true, false)) {
                            throw IOException("Transient disk IO interruption during rollback")
                        }
                        out.fd.sync()
                    }
                )

                val firstAttempt = manager.executeOnApplicationCreate()
                assertTrue("Expected FailedRollbackError on transient error", firstAttempt is ColdStartActivationOutcome.FailedRollbackError)
                assertTrue(
                    "ROLLING_BACK journal must stay persisted for retry",
                    manager.journalStore.readJournalClassified() is RestoreJournalReadResult.Valid
                )

                val retryOutcome = manager.executeOnApplicationCreate()
                assertTrue("Expected RolledBack on retry, got $retryOutcome", retryOutcome is ColdStartActivationOutcome.RolledBack)
                assertTrue(manager.journalStore.readJournalClassified() is RestoreJournalReadResult.Absent)
                assertOriginalDataIntact(bundle)
            }
        }

    // 11. Database utama hilang sementara sidecar ada (+ uji 3 kondisi primary vs sidecar vs absent)
    @Test
    fun `11 primary DB vs sidecars distinguishes all 3 conditions and aborts when sidecar exists without primary DB`(): Unit =
        runBlocking {
            withTimeout(25_000L) {
                // Case 2: Sidecar exists WITHOUT primary DB -> halt safely before any data modification
                val bundleSidecarOnly = prepareScheduledPair("h11_sidecar_only_")
                assertTrue(bundleSidecarOnly.activeDbFile.delete())
                val walFile = File("${bundleSidecarOnly.activeDbFile.path}-wal")
                val shmFile = File("${bundleSidecarOnly.activeDbFile.path}-shm")
                walFile.writeText("orphan-wal-bytes")
                shmFile.writeText("orphan-shm-bytes")

                val sidecarManager = ColdStartRestoreActivationManager(
                    context = context,
                    activeDbFileProvider = { bundleSidecarOnly.activeDbFile },
                    activeAttachmentsDirProvider = { bundleSidecarOnly.activeAttDir },
                    workspaceDirProvider = { bundleSidecarOnly.workspaceDir }
                )
                assertEquals(ActiveDatabasePresence.SIDECAR_WITHOUT_PRIMARY, sidecarManager.inspectActiveDatabase().presence)

                val blockedOutcome = sidecarManager.executeOnApplicationCreate()
                assertTrue("Expected BlockedSidecarWithoutPrimary, got $blockedOutcome", blockedOutcome is ColdStartActivationOutcome.BlockedSidecarWithoutPrimary)
                assertFalse("Primary DB must still be absent (staged DB must NOT replace active)", bundleSidecarOnly.activeDbFile.exists())
                assertTrue("Sidecar -wal must be preserved", walFile.exists())
                assertTrue("Sidecar -shm must be preserved", shmFile.exists())
                assertTrue("Journal must remain preserved for safe recovery", sidecarManager.journalStore.readJournalClassified() is RestoreJournalReadResult.Valid)
                assertEquals(PostStartupRestoreOutcomeStatus.ROLLBACK_FAILED, sidecarManager.journalStore.readLastResultOrNull()?.status)

                // Case 1: Primary DB + sidecars both exist -> activation backs up and succeeds
                val bundleWithSidecars = prepareScheduledPair("h11_primary_with_sidecar_")
                File("${bundleWithSidecars.activeDbFile.path}-wal").writeText("active-wal")
                val primaryManager = ColdStartRestoreActivationManager(
                    context = context,
                    activeDbFileProvider = { bundleWithSidecars.activeDbFile },
                    activeAttachmentsDirProvider = { bundleWithSidecars.activeAttDir },
                    workspaceDirProvider = { bundleWithSidecars.workspaceDir }
                )
                assertEquals(ActiveDatabasePresence.PRIMARY_AND_OPTIONAL_SIDECARS, primaryManager.inspectActiveDatabase().presence)
                assertTrue(primaryManager.executeOnApplicationCreate() is ColdStartActivationOutcome.ActivatedAwaitingHealthCheck)

                // Case 3: Neither primary DB nor sidecars exist -> ABSENT, activation proceeds with hadOriginalDatabase=false
                val bundleAbsent = prepareScheduledPair("h11_absent_")
                bundleAbsent.activeDbFile.delete()
                File("${bundleAbsent.activeDbFile.path}-wal").delete()
                File("${bundleAbsent.activeDbFile.path}-shm").delete()
                File("${bundleAbsent.activeDbFile.path}-journal").delete()
                val absentManager = ColdStartRestoreActivationManager(
                    context = context,
                    activeDbFileProvider = { bundleAbsent.activeDbFile },
                    activeAttachmentsDirProvider = { bundleAbsent.activeAttDir },
                    workspaceDirProvider = { bundleAbsent.workspaceDir }
                )
                assertEquals(ActiveDatabasePresence.ABSENT, absentManager.inspectActiveDatabase().presence)
                val absentAct = absentManager.executeOnApplicationCreate()
                assertTrue(absentAct is ColdStartActivationOutcome.ActivatedAwaitingHealthCheck)
                assertFalse((absentAct as ColdStartActivationOutcome.ActivatedAwaitingHealthCheck).journal.hadOriginalDatabase)
            }
        }

    // 12. ATOMIC_MOVE unavailable fallback tetap aman dengan backup journal terverifikasi
    @Test
    fun `12 ATOMIC_MOVE unsupported fallback uses verified backup journal safely and recovers on mid-promotion failure`(): Unit =
        runBlocking {
            withTimeout(15_000L) {
                val ws = createWorkDir("h12_non_atomic_")
                val failPrimaryOverwrite = AtomicBoolean(false)
                val nonAtomicOps = object : JournalFileOps {
                    private val delegate = DefaultJournalFileOps()
                    override fun syncOutput(out: FileOutputStream) = delegate.syncOutput(out)
                    override fun atomicMove(source: File, target: File) {
                        throw AtomicMoveNotSupportedException(source.path, target.path, "Simulated FS without atomic rename")
                    }
                    override fun copyFileSynced(source: File, target: File) {
                        if (failPrimaryOverwrite.get() && target.name == PendingRestoreJournalStore.JOURNAL_FILE_NAME) {
                            target.writeText("{ truncated_mid_overwrite", Charsets.UTF_8)
                            throw IOException("Simulated crash mid non-atomic target write")
                        }
                        delegate.copyFileSynced(source, target)
                    }
                }
                val store = PendingRestoreJournalStore(ws, fileOps = nonAtomicOps)
                val j1 = sampleJournal("rst-12", RestoreActivationState.STAGED_AWAITING_COLD_START, 100L)
                store.writeJournalAtomically(j1)
                val r1 = store.readJournalClassified()
                assertTrue(r1 is RestoreJournalReadResult.Valid)
                assertEquals(j1, (r1 as RestoreJournalReadResult.Valid).journal)
                assertFalse("Backup journal cleaned once new primary verified", store.backupJournalFile.exists())

                // Simulate failure mid non-atomic overwrite to journal2: journal.bak.json preserves journal1 cleanly!
                failPrimaryOverwrite.set(true)
                val j2 = j1.copy(state = RestoreActivationState.MOVING_ACTIVE_TO_ROLLBACK, updatedAtUtcMillis = 200L)
                val threw = try {
                    store.writeJournalAtomically(j2)
                    false
                } catch (_: IOException) {
                    true
                }
                assertTrue(threw)
                assertTrue("Verified generation backup journal.bak.json must exist after failed overwrite", store.backupJournalFile.exists())

                val recovered = store.readJournalClassified() as RestoreJournalReadResult.Valid
                assertTrue(recovered.recoveredFromBackup)
                assertEquals(j1, recovered.journal)
            }
        }

    // 13. Kegagalan fd.sync menghentikan proses dengan aman tanpa merusak atau menghapus rollback
    @Test
    fun `13 fd_sync IOException halts cleanly without swallowing error or deleting rollback`(): Unit =
        runBlocking {
            withTimeout(25_000L) {
                val bundle = prepareScheduledPair("h13_fdsync_fail_")
                val failCopySyncManager = ColdStartRestoreActivationManager(
                    context = context,
                    activeDbFileProvider = { bundle.activeDbFile },
                    activeAttachmentsDirProvider = { bundle.activeAttDir },
                    workspaceDirProvider = { bundle.workspaceDir },
                    fileSyncAction = {
                        throw SyncFailedException("Hardware fd.sync() error")
                    }
                )
                val outcome = failCopySyncManager.executeOnApplicationCreate()
                assertTrue("Expected FailedRollbackError when fd.sync() fails during activation", outcome is ColdStartActivationOutcome.FailedRollbackError)
                assertTrue(
                    "Journal must remain intact so data recovery isn't lost",
                    failCopySyncManager.journalStore.readJournalClassified() is RestoreJournalReadResult.Valid
                )
                assertOriginalDataIntact(bundle)

                // Verify PendingRestoreJournalStore also refuses to swallow fd.sync() failures
                val syncFailOps = object : JournalFileOps {
                    private val delegate = DefaultJournalFileOps()
                    override fun syncOutput(out: FileOutputStream) {
                        throw SyncFailedException("Journal fd.sync() failure")
                    }
                    override fun atomicMove(source: File, target: File) = delegate.atomicMove(source, target)
                    override fun copyFileSynced(source: File, target: File) = delegate.copyFileSynced(source, target)
                }
                val failingStore = PendingRestoreJournalStore(createWorkDir("h13_j_fdsync_"), fileOps = syncFailOps)
                val threw = try {
                    failingStore.writeJournalAtomically(sampleJournal("rst-13", RestoreActivationState.STAGED_AWAITING_COLD_START, 100L))
                    false
                } catch (_: SyncFailedException) {
                    true
                }
                assertTrue("PendingRestoreJournalStore MUST NOT swallow SyncFailedException from fd.sync()", threw)
            }
        }

    // 14. Kegagalan penulisan jurnal baru tetap mempertahankan jurnal valid sebelumnya
    @Test
    fun `14 failed write of new journal leaves previous valid journal intact`(): Unit =
        runBlocking {
            withTimeout(15_000L) {
                val ws = createWorkDir("h14_keep_previous_journal_")
                val shouldFailNextSync = AtomicBoolean(false)
                val store = PendingRestoreJournalStore(
                    workspaceDir = ws,
                    fileOps = object : JournalFileOps {
                        private val delegate = DefaultJournalFileOps()
                        override fun syncOutput(out: FileOutputStream) {
                            if (shouldFailNextSync.get()) {
                                throw SyncFailedException("Simulated write failure on new journal")
                            }
                            delegate.syncOutput(out)
                        }
                        override fun atomicMove(source: File, target: File) = delegate.atomicMove(source, target)
                        override fun copyFileSynced(source: File, target: File) = delegate.copyFileSynced(source, target)
                    }
                )

                val previousJournal = sampleJournal("rst-14", RestoreActivationState.STAGED_AWAITING_COLD_START, 100L)
                store.writeJournalAtomically(previousJournal)

                shouldFailNextSync.set(true)
                val nextJournal = previousJournal.copy(state = RestoreActivationState.ACTIVATING_STAGED_DATA, updatedAtUtcMillis = 200L)
                val threw = try {
                    store.writeJournalAtomically(nextJournal)
                    false
                } catch (_: IOException) {
                    true
                }
                assertTrue(threw)

                val afterRead = store.readJournalClassified()
                assertTrue("Previous valid journal must remain intact, got $afterRead", afterRead is RestoreJournalReadResult.Valid)
                assertEquals(previousJournal, (afterRead as RestoreJournalReadResult.Valid).journal)
            }
        }

    // 15. Terminal state COMMITTED / ROLLED_BACK tidak memicu rollback atau aktivasi ulang
    @Test
    fun `15 terminal states COMMITTED and ROLLED_BACK never re-trigger rollback or activation`(): Unit =
        runBlocking {
            withTimeout(25_000L) {
                // Case A: COMMITTED terminal state with restored active DB -> cleanup only, NO rollback!
                val bundleCommitted = prepareScheduledPair("h15_committed_")
                val prepCommitted = ColdStartRestoreActivationManager(
                    context = context,
                    activeDbFileProvider = { bundleCommitted.activeDbFile },
                    activeAttachmentsDirProvider = { bundleCommitted.activeAttDir },
                    workspaceDirProvider = { bundleCommitted.workspaceDir }
                )
                val act = prepCommitted.executeOnApplicationCreate() as ColdStartActivationOutcome.ActivatedAwaitingHealthCheck
                // Manually simulate crash-persisted COMMITTED journal + SUCCEEDED outcome while rollback dir exists
                prepCommitted.journalStore.writeLastResultAtomically(
                    PostStartupRestoreOutcome(
                        restoreId = act.journal.restoreId,
                        backupId = act.journal.backupId,
                        status = PostStartupRestoreOutcomeStatus.SUCCEEDED,
                        businessName = "Zamira Restored Clean",
                        sourceSchemaVersion = 15,
                        targetSchemaVersion = 15,
                        attachmentCount = 1,
                        backupCreatedAtUtcMillis = 1000L,
                        completedAtUtcMillis = 2000L,
                        message = "Committed"
                    )
                )
                prepCommitted.journalStore.writeJournalAtomically(
                    act.journal.copy(state = RestoreActivationState.COMMITTED)
                )
                val committedRestart = prepCommitted.executeOnApplicationCreate()
                assertTrue(committedRestart is ColdStartActivationOutcome.TerminalCleanupCompleted)
                assertEquals(
                    PostStartupRestoreOutcomeStatus.SUCCEEDED,
                    (committedRestart as ColdStartActivationOutcome.TerminalCleanupCompleted).outcome.status
                )
                assertRestoredDataIntact(bundleCommitted)
                assertTrue(prepCommitted.executeOnApplicationCreate() is ColdStartActivationOutcome.NoPendingActivation)

                // Case B: ROLLED_BACK terminal state with original active DB -> cleanup only, NO activation!
                val bundleRolledBack = prepareScheduledPair("h15_rolled_back_")
                val prepRolledBack = ColdStartRestoreActivationManager(
                    context = context,
                    activeDbFileProvider = { bundleRolledBack.activeDbFile },
                    activeAttachmentsDirProvider = { bundleRolledBack.activeAttDir },
                    workspaceDirProvider = { bundleRolledBack.workspaceDir }
                )
                val initialJournal = (prepRolledBack.journalStore.readJournalClassified() as RestoreJournalReadResult.Valid).journal
                // Create non-empty rollback dir and persist ROLLED_BACK terminal state directly
                File(bundleRolledBack.workspaceDir, initialJournal.rollbackRelativePath).mkdirs()
                prepRolledBack.journalStore.writeLastResultAtomically(
                    PostStartupRestoreOutcome(
                        restoreId = initialJournal.restoreId,
                        backupId = initialJournal.backupId,
                        status = PostStartupRestoreOutcomeStatus.ROLLED_BACK,
                        businessName = initialJournal.businessName,
                        sourceSchemaVersion = 15,
                        targetSchemaVersion = 15,
                        attachmentCount = 1,
                        backupCreatedAtUtcMillis = 1000L,
                        completedAtUtcMillis = 2000L,
                        message = "Already rolled back"
                    )
                )
                prepRolledBack.journalStore.writeJournalAtomically(
                    initialJournal.copy(state = RestoreActivationState.ROLLED_BACK, failureMessage = "Already rolled back")
                )
                val rolledBackRestart = prepRolledBack.executeOnApplicationCreate()
                assertTrue(rolledBackRestart is ColdStartActivationOutcome.TerminalCleanupCompleted)
                assertEquals(
                    PostStartupRestoreOutcomeStatus.ROLLED_BACK,
                    (rolledBackRestart as ColdStartActivationOutcome.TerminalCleanupCompleted).outcome.status
                )
                assertOriginalDataIntact(bundleRolledBack)
                assertTrue(prepRolledBack.executeOnApplicationCreate() is ColdStartActivationOutcome.NoPendingActivation)
            }
        }

    // 16. Kegagalan cleanup setelah COMMITTED tersimpan tidak boleh mengembalikan jurnal ke ROLLING_BACK
    @Test
    fun `16 cleanup failure after COMMITTED deletes candidates then keeps COMMITTED and resumes cleanup without rollback on restart`(): Unit =
        runBlocking {
            withTimeout(25_000L) {
                val bundle = prepareScheduledPair("h16_committed_cleanup_fail_")
                val failRollbackDelete = AtomicBoolean(true)
                val firstManager = ColdStartRestoreActivationManager(
                    context = context,
                    activeDbFileProvider = { bundle.activeDbFile },
                    activeAttachmentsDirProvider = { bundle.activeAttDir },
                    workspaceDirProvider = { bundle.workspaceDir },
                    directoryDeleteAction = { target ->
                        if (failRollbackDelete.get() && target.parentFile?.name == PendingRestoreJournalStore.ROLLBACK_DIR_NAME) {
                            false
                        } else {
                            target.deleteRecursively()
                        }
                    }
                )

                val activated = firstManager.executeOnApplicationCreate() as ColdStartActivationOutcome.ActivatedAwaitingHealthCheck
                val restoreId = activated.journal.restoreId
                val candidateDir = File(bundle.workspaceDir, "${PendingRestoreJournalStore.CANDIDATES_DIR_NAME}/$restoreId")
                val rollbackDir = File(bundle.workspaceDir, activated.journal.rollbackRelativePath)
                assertTrue(candidateDir.isDirectory)
                assertTrue(rollbackDir.isDirectory)

                val db = openRoom(bundle.activeDbFile)
                val healthResult = firstManager.verifyStartupHealthCheckAndComplete(db)
                db.close()
                openDatabases.remove(db)

                // Health check & COMMITTED succeeded; cleanup failed AFTER candidate deletion while deleting rollback
                assertTrue("Expected Committed, got $healthResult", healthResult is StartupHealthCheckResult.Committed)
                assertFalse("Candidate directory should have been deleted before rollback deletion failed", candidateDir.exists())
                assertTrue("Rollback directory remained after cleanup failure", rollbackDir.exists())

                val midRead = firstManager.journalStore.readJournalClassified()
                assertTrue("Journal MUST remain preserved when cleanup did not finish, got $midRead", midRead is RestoreJournalReadResult.Valid)
                assertEquals(
                    "COMMITTED MUST NEVER revert to ROLLING_BACK on cleanup failure",
                    RestoreActivationState.COMMITTED,
                    (midRead as RestoreJournalReadResult.Valid).journal.state
                )
                assertEquals(
                    PostStartupRestoreOutcomeStatus.SUCCEEDED,
                    firstManager.journalStore.readLastResultOrNull()?.status
                )
                assertRestoredDataIntact(bundle)

                // Restart app: COMMITTED journal resumes cleanup only, does NOT roll back, and clears journal only after cleanup succeeds
                failRollbackDelete.set(false)
                var syncCopiesOnRestart = 0
                val restartManager = ColdStartRestoreActivationManager(
                    context = context,
                    activeDbFileProvider = { bundle.activeDbFile },
                    activeAttachmentsDirProvider = { bundle.activeAttDir },
                    workspaceDirProvider = { bundle.workspaceDir },
                    fileSyncAction = { out ->
                        syncCopiesOnRestart++
                        out.fd.sync()
                    }
                )
                val restartOutcome = restartManager.executeOnApplicationCreate()
                assertTrue("Expected TerminalCleanupCompleted, got $restartOutcome", restartOutcome is ColdStartActivationOutcome.TerminalCleanupCompleted)
                assertEquals(
                    PostStartupRestoreOutcomeStatus.SUCCEEDED,
                    (restartOutcome as ColdStartActivationOutcome.TerminalCleanupCompleted).outcome.status
                )
                assertEquals("Restart MUST NOT re-run rollback or replace active files", 0, syncCopiesOnRestart)
                assertFalse("Rollback dir must now be cleaned up", rollbackDir.exists())
                assertTrue("Journal may be deleted ONLY after cleanup succeeded", restartManager.journalStore.readJournalClassified() is RestoreJournalReadResult.Absent)
                assertRestoredDataIntact(bundle)
            }
        }

    // 17. Kegagalan cleanup setelah ROLLED_BACK tersimpan mempertahankan ROLLED_BACK dan tidak mengulang rollback
    @Test
    fun `17 cleanup failure after ROLLED_BACK keeps ROLLED_BACK terminal state and resumes cleanup without re-running rollback`(): Unit =
        runBlocking {
            withTimeout(25_000L) {
                val bundle = prepareScheduledPair("h17_rolled_back_cleanup_fail_")
                val prepManager = ColdStartRestoreActivationManager(
                    context = context,
                    activeDbFileProvider = { bundle.activeDbFile },
                    activeAttachmentsDirProvider = { bundle.activeAttDir },
                    workspaceDirProvider = { bundle.workspaceDir }
                )
                val activated = prepManager.executeOnApplicationCreate() as ColdStartActivationOutcome.ActivatedAwaitingHealthCheck
                prepManager.scheduleRollbackIfAwaitingHealthCheck("forced rollback test")

                val restoreId = activated.journal.restoreId
                val candidateDir = File(bundle.workspaceDir, "${PendingRestoreJournalStore.CANDIDATES_DIR_NAME}/$restoreId")
                val rollbackDir = File(bundle.workspaceDir, activated.journal.rollbackRelativePath)

                val rollbackCleanupFailManager = ColdStartRestoreActivationManager(
                    context = context,
                    activeDbFileProvider = { bundle.activeDbFile },
                    activeAttachmentsDirProvider = { bundle.activeAttDir },
                    workspaceDirProvider = { bundle.workspaceDir },
                    directoryDeleteAction = { target ->
                        if (target.parentFile?.name == PendingRestoreJournalStore.ROLLBACK_DIR_NAME) {
                            false
                        } else {
                            target.deleteRecursively()
                        }
                    }
                )
                val rollbackOutcome = rollbackCleanupFailManager.executeOnApplicationCreate()
                assertTrue("Expected RolledBack even when cleanup failed afterwards, got $rollbackOutcome", rollbackOutcome is ColdStartActivationOutcome.RolledBack)
                assertFalse("Candidate dir deleted before rollback dir failed", candidateDir.exists())
                assertTrue("Rollback dir still exists after partial cleanup failure", rollbackDir.exists())

                val midRead = rollbackCleanupFailManager.journalStore.readJournalClassified()
                assertTrue("Journal MUST stay persisted as ROLLED_BACK", midRead is RestoreJournalReadResult.Valid)
                assertEquals(RestoreActivationState.ROLLED_BACK, (midRead as RestoreJournalReadResult.Valid).journal.state)
                assertEquals(
                    PostStartupRestoreOutcomeStatus.ROLLED_BACK,
                    rollbackCleanupFailManager.journalStore.readLastResultOrNull()?.status
                )
                assertOriginalDataIntact(bundle)

                // Restart app: resumes cleanup only, does NOT re-execute rollback copy/replacement
                var syncCopiesOnRestart = 0
                val restartManager = ColdStartRestoreActivationManager(
                    context = context,
                    activeDbFileProvider = { bundle.activeDbFile },
                    activeAttachmentsDirProvider = { bundle.activeAttDir },
                    workspaceDirProvider = { bundle.workspaceDir },
                    fileSyncAction = { out ->
                        syncCopiesOnRestart++
                        out.fd.sync()
                    }
                )
                val restartOutcome = restartManager.executeOnApplicationCreate()
                assertTrue("Expected TerminalCleanupCompleted, got $restartOutcome", restartOutcome is ColdStartActivationOutcome.TerminalCleanupCompleted)
                assertEquals(
                    PostStartupRestoreOutcomeStatus.ROLLED_BACK,
                    (restartOutcome as ColdStartActivationOutcome.TerminalCleanupCompleted).outcome.status
                )
                assertEquals("Restart MUST NOT re-execute rollback file replacement", 0, syncCopiesOnRestart)
                assertFalse(rollbackDir.exists())
                assertTrue(restartManager.journalStore.readJournalClassified() is RestoreJournalReadResult.Absent)
                assertOriginalDataIntact(bundle)
            }
        }

    // 18. Kegagalan menulis hasil SUCCEEDED atau jurnal COMMITTED tidak dianggap commit berhasil
    @Test
    fun `18 failure persisting SUCCEEDED outcome or COMMITTED journal schedules ROLLING_BACK and never claims commit`(): Unit =
        runBlocking {
            withTimeout(25_000L) {
                // Case A: Writing COMMITTED journal fails after SUCCEEDED outcome write
                val bundle = prepareScheduledPair("h18_commit_journal_write_fail_")
                val failCommitJournalWrite = AtomicBoolean(true)
                val delegateOps = DefaultJournalFileOps()
                val flakyJournalOps = object : JournalFileOps {
                    override fun syncOutput(out: FileOutputStream) = delegateOps.syncOutput(out)
                    override fun atomicMove(source: File, target: File) {
                        if (failCommitJournalWrite.get() &&
                            target.name == PendingRestoreJournalStore.JOURNAL_FILE_NAME
                        ) {
                            val payloadStr = org.json.JSONObject(source.readText(Charsets.UTF_8)).optString("payloadJson", "")
                            val parsed = if (payloadStr.isNotEmpty()) RestoreActivationJournal.fromJsonString(payloadStr) else null
                            if (parsed?.state == RestoreActivationState.COMMITTED) {
                                throw SyncFailedException("Simulated disk failure writing terminal commit journal")
                            }
                        }
                        delegateOps.atomicMove(source, target)
                    }
                    override fun copyFileSynced(source: File, target: File) = delegateOps.copyFileSynced(source, target)
                }

                val manager = ColdStartRestoreActivationManager(
                    context = context,
                    activeDbFileProvider = { bundle.activeDbFile },
                    activeAttachmentsDirProvider = { bundle.activeAttDir },
                    workspaceDirProvider = { bundle.workspaceDir },
                    journalFileOps = flakyJournalOps
                )
                val activated = manager.executeOnApplicationCreate() as ColdStartActivationOutcome.ActivatedAwaitingHealthCheck
                val rollbackDir = File(bundle.workspaceDir, activated.journal.rollbackRelativePath)

                val db = openRoom(bundle.activeDbFile)
                val healthResult = manager.verifyStartupHealthCheckAndComplete(db)
                db.close()
                openDatabases.remove(db)

                assertTrue(
                    "Commit MUST NOT succeed if writing COMMITTED journal fails; got $healthResult",
                    healthResult is StartupHealthCheckResult.FailedRollbackScheduled
                )
                val postFailRead = manager.journalStore.readJournalClassified() as RestoreJournalReadResult.Valid
                assertEquals(RestoreActivationState.ROLLING_BACK, postFailRead.journal.state)
                assertEquals(
                    "last_result must not falsely remain SUCCEEDED when COMMITTED write failed",
                    PostStartupRestoreOutcomeStatus.ROLLBACK_FAILED,
                    manager.journalStore.readLastResultOrNull()?.status
                )
                assertTrue("Rollback dir must stay preserved when commit fails", rollbackDir.exists())

                // Next cold start rolls back cleanly to original data
                failCommitJournalWrite.set(false)
                val rollbackOutcome = manager.executeOnApplicationCreate()
                assertTrue(rollbackOutcome is ColdStartActivationOutcome.RolledBack)
                assertOriginalDataIntact(bundle)

                // Case B: Writing SUCCEEDED last_result.json fails before COMMITTED journal is written
                val bundleOutcomeFail = prepareScheduledPair("h18_succeeded_write_fail_")
                val failOutcomeWrite = AtomicBoolean(true)
                val flakyOutcomeOps = object : JournalFileOps {
                    override fun syncOutput(out: FileOutputStream) = delegateOps.syncOutput(out)
                    override fun atomicMove(source: File, target: File) {
                        if (failOutcomeWrite.get() &&
                            target.name == PendingRestoreJournalStore.LAST_RESULT_FILE_NAME &&
                            source.readText(Charsets.UTF_8).contains("SUCCEEDED")
                        ) {
                            throw SyncFailedException("Simulated disk failure writing SUCCEEDED outcome")
                        }
                        delegateOps.atomicMove(source, target)
                    }
                    override fun copyFileSynced(source: File, target: File) = delegateOps.copyFileSynced(source, target)
                }
                val managerB = ColdStartRestoreActivationManager(
                    context = context,
                    activeDbFileProvider = { bundleOutcomeFail.activeDbFile },
                    activeAttachmentsDirProvider = { bundleOutcomeFail.activeAttDir },
                    workspaceDirProvider = { bundleOutcomeFail.workspaceDir },
                    journalFileOps = flakyOutcomeOps
                )
                assertTrue(managerB.executeOnApplicationCreate() is ColdStartActivationOutcome.ActivatedAwaitingHealthCheck)
                val dbB = openRoom(bundleOutcomeFail.activeDbFile)
                val healthResultB = managerB.verifyStartupHealthCheckAndComplete(dbB)
                dbB.close()
                openDatabases.remove(dbB)

                assertTrue(
                    "Commit MUST NOT succeed if writing SUCCEEDED outcome fails; got $healthResultB",
                    healthResultB is StartupHealthCheckResult.FailedRollbackScheduled
                )
                val postFailB = managerB.journalStore.readJournalClassified() as RestoreJournalReadResult.Valid
                assertEquals(RestoreActivationState.ROLLING_BACK, postFailB.journal.state)
                assertNull(managerB.journalStore.readLastResultOrNull())
            }
        }

    // -------------------------------------------------------------------------
    // M6-02 Final Fix: Prevent Stale Journal Backup Resurrection (Tests 19-26)
    // -------------------------------------------------------------------------

    // 19. Primary COMMITTED valid + backup stale AWAITING_STARTUP_HEALTH_CHECK
    @Test
    fun `19 valid COMMITTED primary beats stale AWAITING_STARTUP_HEALTH_CHECK backup without rollback`(): Unit =
        runBlocking {
            withTimeout(25_000L) {
                val bundle = prepareScheduledPair("h19_committed_stale_bak_")
                val prep = ColdStartRestoreActivationManager(
                    context = context,
                    activeDbFileProvider = { bundle.activeDbFile },
                    activeAttachmentsDirProvider = { bundle.activeAttDir },
                    workspaceDirProvider = { bundle.workspaceDir }
                )
                val act = prep.executeOnApplicationCreate() as ColdStartActivationOutcome.ActivatedAwaitingHealthCheck
                val rollbackDir = File(bundle.workspaceDir, act.journal.rollbackRelativePath)
                assertTrue(rollbackDir.isDirectory)

                // Simulate terminal primary COMMITTED + stale non-terminal backup AWAITING_STARTUP_HEALTH_CHECK
                val committedJournal = act.journal.copy(
                    state = RestoreActivationState.COMMITTED,
                    updatedAtUtcMillis = act.journal.updatedAtUtcMillis + 5_000L
                )
                prep.journalStore.writeLastResultAtomically(
                    PostStartupRestoreOutcome(
                        restoreId = act.journal.restoreId,
                        backupId = act.journal.backupId,
                        status = PostStartupRestoreOutcomeStatus.SUCCEEDED,
                        businessName = "Zamira Restored Clean",
                        sourceSchemaVersion = 15,
                        targetSchemaVersion = 15,
                        attachmentCount = 1,
                        backupCreatedAtUtcMillis = act.journal.backupCreatedAtUtcMillis,
                        completedAtUtcMillis = committedJournal.updatedAtUtcMillis,
                        message = "Committed"
                    )
                )
                writeRawJournalEnvelope(prep.journalStore.journalFile, committedJournal)
                writeRawJournalEnvelope(prep.journalStore.backupJournalFile, act.journal)

                val read = prep.journalStore.readJournalClassified()
                assertTrue("Expected Valid(COMMITTED), got $read", read is RestoreJournalReadResult.Valid)
                val valid = read as RestoreJournalReadResult.Valid
                assertFalse("Must NOT fall back to stale backup", valid.recoveredFromBackup)
                assertEquals(RestoreActivationState.COMMITTED, valid.journal.state)

                val deleteOrder = mutableListOf<String>()
                var fileCopies = 0
                val delegateOps = DefaultJournalFileOps()
                val restartManager = ColdStartRestoreActivationManager(
                    context = context,
                    activeDbFileProvider = { bundle.activeDbFile },
                    activeAttachmentsDirProvider = { bundle.activeAttDir },
                    workspaceDirProvider = { bundle.workspaceDir },
                    fileSyncAction = { out ->
                        fileCopies++
                        out.fd.sync()
                    },
                    journalFileOps = object : JournalFileOps {
                        override fun syncOutput(out: FileOutputStream) = delegateOps.syncOutput(out)
                        override fun atomicMove(source: File, target: File) = delegateOps.atomicMove(source, target)
                        override fun copyFileSynced(source: File, target: File) = delegateOps.copyFileSynced(source, target)
                        override fun deleteFile(file: File): Boolean {
                            deleteOrder.add(file.name)
                            return file.delete()
                        }
                    }
                )
                val outcome = restartManager.executeOnApplicationCreate()
                assertTrue("Expected TerminalCleanupCompleted, got $outcome", outcome is ColdStartActivationOutcome.TerminalCleanupCompleted)
                assertEquals(
                    PostStartupRestoreOutcomeStatus.SUCCEEDED,
                    (outcome as ColdStartActivationOutcome.TerminalCleanupCompleted).outcome.status
                )
                assertEquals("Must NOT re-run rollback copies", 0, fileCopies)
                assertEquals(
                    listOf(
                        PendingRestoreJournalStore.JOURNAL_BACKUP_FILE_NAME,
                        PendingRestoreJournalStore.JOURNAL_FILE_NAME
                    ),
                    deleteOrder.take(2)
                )
                assertFalse(restartManager.journalStore.backupJournalFile.exists())
                assertFalse(restartManager.journalStore.journalFile.exists())
                assertFalse(rollbackDir.exists())
                assertTrue(restartManager.journalStore.readJournalClassified() is RestoreJournalReadResult.Absent)
                assertRestoredDataIntact(bundle)
            }
        }

    // 20. Primary ROLLED_BACK valid + backup stale ROLLING_BACK
    @Test
    fun `20 valid ROLLED_BACK primary beats stale ROLLING_BACK backup without re-running rollback`(): Unit =
        runBlocking {
            withTimeout(25_000L) {
                val bundle = prepareScheduledPair("h20_rolled_back_stale_bak_")
                val prep = ColdStartRestoreActivationManager(
                    context = context,
                    activeDbFileProvider = { bundle.activeDbFile },
                    activeAttachmentsDirProvider = { bundle.activeAttDir },
                    workspaceDirProvider = { bundle.workspaceDir }
                )
                val initial = (prep.journalStore.readJournalClassified() as RestoreJournalReadResult.Valid).journal
                val rollbackDir = File(bundle.workspaceDir, initial.rollbackRelativePath).apply { mkdirs() }
                val staleRollingBack = initial.copy(
                    state = RestoreActivationState.ROLLING_BACK,
                    updatedAtUtcMillis = initial.updatedAtUtcMillis + 1_000L,
                    failureMessage = "Stale rollback attempt"
                )
                val terminalRolledBack = initial.copy(
                    state = RestoreActivationState.ROLLED_BACK,
                    updatedAtUtcMillis = initial.updatedAtUtcMillis + 5_000L,
                    failureMessage = "Already rolled back"
                )
                prep.journalStore.writeLastResultAtomically(
                    PostStartupRestoreOutcome(
                        restoreId = initial.restoreId,
                        backupId = initial.backupId,
                        status = PostStartupRestoreOutcomeStatus.ROLLED_BACK,
                        businessName = initial.businessName,
                        sourceSchemaVersion = 15,
                        targetSchemaVersion = 15,
                        attachmentCount = 1,
                        backupCreatedAtUtcMillis = initial.backupCreatedAtUtcMillis,
                        completedAtUtcMillis = terminalRolledBack.updatedAtUtcMillis,
                        message = "Already rolled back"
                    )
                )
                writeRawJournalEnvelope(prep.journalStore.journalFile, terminalRolledBack)
                writeRawJournalEnvelope(prep.journalStore.backupJournalFile, staleRollingBack)

                val read = prep.journalStore.readJournalClassified() as RestoreJournalReadResult.Valid
                assertFalse(read.recoveredFromBackup)
                assertEquals(RestoreActivationState.ROLLED_BACK, read.journal.state)

                val deleteOrder = mutableListOf<String>()
                var fileCopies = 0
                val delegateOps = DefaultJournalFileOps()
                val restartManager = ColdStartRestoreActivationManager(
                    context = context,
                    activeDbFileProvider = { bundle.activeDbFile },
                    activeAttachmentsDirProvider = { bundle.activeAttDir },
                    workspaceDirProvider = { bundle.workspaceDir },
                    fileSyncAction = { out ->
                        fileCopies++
                        out.fd.sync()
                    },
                    journalFileOps = object : JournalFileOps {
                        override fun syncOutput(out: FileOutputStream) = delegateOps.syncOutput(out)
                        override fun atomicMove(source: File, target: File) = delegateOps.atomicMove(source, target)
                        override fun copyFileSynced(source: File, target: File) = delegateOps.copyFileSynced(source, target)
                        override fun deleteFile(file: File): Boolean {
                            deleteOrder.add(file.name)
                            return file.delete()
                        }
                    }
                )
                val outcome = restartManager.executeOnApplicationCreate()
                assertTrue(outcome is ColdStartActivationOutcome.TerminalCleanupCompleted)
                assertEquals(
                    PostStartupRestoreOutcomeStatus.ROLLED_BACK,
                    (outcome as ColdStartActivationOutcome.TerminalCleanupCompleted).outcome.status
                )
                assertEquals("Must NOT re-run rollback copies", 0, fileCopies)
                assertEquals(
                    listOf(
                        PendingRestoreJournalStore.JOURNAL_BACKUP_FILE_NAME,
                        PendingRestoreJournalStore.JOURNAL_FILE_NAME
                    ),
                    deleteOrder.take(2)
                )
                assertFalse(restartManager.journalStore.backupJournalFile.exists())
                assertFalse(restartManager.journalStore.journalFile.exists())
                assertFalse(rollbackDir.exists())
                assertOriginalDataIntact(bundle)
            }
        }

    // 21. Penghapusan backup gagal: primary harus tetap tersedia (return false dan lying return true)
    @Test
    fun `21 clearJournal aborts and keeps primary when backup deletion fails or lies about return value`(): Unit =
        runBlocking {
            withTimeout(15_000L) {
                val ws = createWorkDir("h21_bak_delete_fail_")
                val delegateOps = DefaultJournalFileOps()
                val primaryDeleteAttempts = mutableListOf<String>()
                var lieReturnTrue = false
                val store = PendingRestoreJournalStore(
                    workspaceDir = ws,
                    fileOps = object : JournalFileOps {
                        override fun syncOutput(out: FileOutputStream) = delegateOps.syncOutput(out)
                        override fun atomicMove(source: File, target: File) = delegateOps.atomicMove(source, target)
                        override fun copyFileSynced(source: File, target: File) = delegateOps.copyFileSynced(source, target)
                        override fun deleteFile(file: File): Boolean {
                            if (file.name == PendingRestoreJournalStore.JOURNAL_BACKUP_FILE_NAME) {
                                return lieReturnTrue // never actually deletes!
                            }
                            primaryDeleteAttempts.add(file.name)
                            return file.delete()
                        }
                    }
                )

                val committed = sampleJournal("rst-21", RestoreActivationState.COMMITTED, 200L)
                val staleBackup = committed.copy(state = RestoreActivationState.AWAITING_STARTUP_HEALTH_CHECK, updatedAtUtcMillis = 100L)
                writeRawJournalEnvelope(store.journalFile, committed)
                writeRawJournalEnvelope(store.backupJournalFile, staleBackup)

                // Subcase A: deleteFile returns false
                val threwFalse = try {
                    store.clearJournal()
                    false
                } catch (_: IOException) {
                    true
                }
                assertTrue("clearJournal() must throw IOException when backup deletion returns false", threwFalse)
                assertTrue("Backup file must still exist", store.backupJournalFile.exists())
                assertTrue("Primary file MUST remain intact when backup deletion failed", store.journalFile.exists())
                assertTrue("Primary delete MUST NOT be attempted before backup is gone", primaryDeleteAttempts.isEmpty())
                assertEquals(committed, (store.readJournalClassified() as RestoreJournalReadResult.Valid).journal)

                // Subcase B: deleteFile lies and returns true without removing file from disk
                lieReturnTrue = true
                val threwLyingTrue = try {
                    store.clearJournal()
                    false
                } catch (_: IOException) {
                    true
                }
                assertTrue("clearJournal() must verify filesystem absence even if deleteFile returns true", threwLyingTrue)
                assertTrue("Backup still exists on filesystem", store.backupJournalFile.exists())
                assertTrue("Primary MUST stay intact when backup still exists", store.journalFile.exists())
                assertTrue("Primary delete MUST NOT be attempted", primaryDeleteAttempts.isEmpty())
            }
        }

    // 22. Penghapusan primary gagal: kegagalan harus dilaporkan, bukan dianggap sukses
    @Test
    fun `22 clearJournal throws explicitly when primary deletion fails or lies about return value`(): Unit =
        runBlocking {
            withTimeout(15_000L) {
                val ws = createWorkDir("h22_primary_delete_fail_")
                val delegateOps = DefaultJournalFileOps()
                var lieReturnTrue = false
                val store = PendingRestoreJournalStore(
                    workspaceDir = ws,
                    fileOps = object : JournalFileOps {
                        override fun syncOutput(out: FileOutputStream) = delegateOps.syncOutput(out)
                        override fun atomicMove(source: File, target: File) = delegateOps.atomicMove(source, target)
                        override fun copyFileSynced(source: File, target: File) = delegateOps.copyFileSynced(source, target)
                        override fun deleteFile(file: File): Boolean {
                            if (file.name == PendingRestoreJournalStore.JOURNAL_FILE_NAME) {
                                return lieReturnTrue // never removes file
                            }
                            return file.delete()
                        }
                    }
                )

                val committed = sampleJournal("rst-22", RestoreActivationState.COMMITTED, 200L)
                val staleBackup = committed.copy(state = RestoreActivationState.AWAITING_STARTUP_HEALTH_CHECK, updatedAtUtcMillis = 100L)
                writeRawJournalEnvelope(store.journalFile, committed)
                writeRawJournalEnvelope(store.backupJournalFile, staleBackup)

                // Subcase A: returns false
                val threwFalse = try {
                    store.clearJournal()
                    false
                } catch (_: IOException) {
                    true
                }
                assertTrue("clearJournal() must throw IOException when primary deletion returns false", threwFalse)
                assertFalse("Backup was deleted first and verified absent", store.backupJournalFile.exists())
                assertTrue("Primary remains present on disk", store.journalFile.exists())
                assertEquals(committed, (store.readJournalClassified() as RestoreJournalReadResult.Valid).journal)

                // Subcase B: lies returning true while file remains on disk
                lieReturnTrue = true
                val threwLyingTrue = try {
                    store.clearJournal()
                    false
                } catch (_: IOException) {
                    true
                }
                assertTrue("clearJournal() must verify filesystem absence for primary", threwLyingTrue)
                assertTrue("Primary file still present on disk", store.journalFile.exists())
            }
        }

    // 23. Simulasi restart setelah kegagalan cleanup stale backup saat commit + resume setelah pulih
    @Test
    fun `23 restart after stale backup delete failure keeps COMMITTED intact and finishes cleanup after transient failure clears`(): Unit =
        runBlocking {
            withTimeout(25_000L) {
                val bundle = prepareScheduledPair("h23_restart_after_bak_fail_")
                val blockBackupDelete = AtomicBoolean(false)
                val delegateOps = DefaultJournalFileOps()
                val flakyOps = object : JournalFileOps {
                    override fun syncOutput(out: FileOutputStream) = delegateOps.syncOutput(out)
                    override fun atomicMove(source: File, target: File) {
                        throw AtomicMoveNotSupportedException(source.path, target.path, "Force backup fallback")
                    }
                    override fun copyFileSynced(source: File, target: File) = delegateOps.copyFileSynced(source, target)
                    override fun deleteFile(file: File): Boolean {
                        if (blockBackupDelete.get() && file.name == PendingRestoreJournalStore.JOURNAL_BACKUP_FILE_NAME) {
                            return false
                        }
                        return file.delete()
                    }
                }

                val manager = ColdStartRestoreActivationManager(
                    context = context,
                    activeDbFileProvider = { bundle.activeDbFile },
                    activeAttachmentsDirProvider = { bundle.activeAttDir },
                    workspaceDirProvider = { bundle.workspaceDir },
                    journalFileOps = flakyOps
                )
                assertTrue(manager.executeOnApplicationCreate() is ColdStartActivationOutcome.ActivatedAwaitingHealthCheck)

                // Health check commits COMMITTED into journal.json, then deleting stale journal.bak.json fails!
                blockBackupDelete.set(true)
                val db = openRoom(bundle.activeDbFile)
                val health = manager.verifyStartupHealthCheckAndComplete(db)
                db.close()
                openDatabases.remove(db)

                assertTrue("Expected Committed even though stale backup deletion failed, got $health", health is StartupHealthCheckResult.Committed)
                assertTrue("journal.json must stay COMMITTED", manager.journalStore.journalFile.exists())
                assertTrue("Stale journal.bak.json remained due to FS failure", manager.journalStore.backupJournalFile.exists())
                val midRead = manager.journalStore.readJournalClassified() as RestoreJournalReadResult.Valid
                assertEquals(RestoreActivationState.COMMITTED, midRead.journal.state)
                assertEquals(PostStartupRestoreOutcomeStatus.SUCCEEDED, manager.journalStore.readLastResultOrNull()?.status)
                assertRestoredDataIntact(bundle)

                // Restart 1: FS failure STILL active -> cleanup fails, COMMITTED and backup stay preserved, no rollback!
                val restart1 = manager.executeOnApplicationCreate()
                assertTrue(restart1 is ColdStartActivationOutcome.TerminalCleanupCompleted)
                assertTrue(manager.journalStore.journalFile.exists())
                assertTrue(manager.journalStore.backupJournalFile.exists())
                assertEquals(RestoreActivationState.COMMITTED, (manager.journalStore.readJournalClassified() as RestoreJournalReadResult.Valid).journal.state)
                assertRestoredDataIntact(bundle)

                // Restart 2: transient FS failure resolved -> deletes backup, guard, primary, and completes cleanly!
                blockBackupDelete.set(false)
                val restart2 = manager.executeOnApplicationCreate()
                assertTrue(restart2 is ColdStartActivationOutcome.TerminalCleanupCompleted)
                assertEquals(PostStartupRestoreOutcomeStatus.SUCCEEDED, (restart2 as ColdStartActivationOutcome.TerminalCleanupCompleted).outcome.status)
                assertFalse(manager.journalStore.backupJournalFile.exists())
                assertFalse(manager.journalStore.journalFile.exists())
                assertFalse(manager.journalStore.promoteGuardFile.exists())
                assertTrue(manager.journalStore.readJournalClassified() is RestoreJournalReadResult.Absent)
                assertRestoredDataIntact(bundle)
            }
        }

    // 24. Kombinasi state ambigu atau konflik terminal fail-closed & memblokir startup
    @Test
    fun `24 ambiguous or conflicting primary and backup journal combinations fail closed and block startup`(): Unit =
        runBlocking {
            withTimeout(25_000L) {
                val cases = listOf(
                    "nonterminal_primary_with_terminal_backup" to (
                        sampleJournal("rst-24a", RestoreActivationState.AWAITING_STARTUP_HEALTH_CHECK, 200L) to
                            sampleJournal("rst-24a", RestoreActivationState.COMMITTED, 150L)
                        ),
                    "conflicting_terminals_same_restore" to (
                        sampleJournal("rst-24b", RestoreActivationState.COMMITTED, 200L) to
                            sampleJournal("rst-24b", RestoreActivationState.ROLLED_BACK, 190L)
                        ),
                    "different_restore_ids_nonterminal" to (
                        sampleJournal("rst-24c-1", RestoreActivationState.AWAITING_STARTUP_HEALTH_CHECK, 200L) to
                            sampleJournal("rst-24c-2", RestoreActivationState.ROLLING_BACK, 100L)
                        ),
                    "regressed_nonterminal_primary" to (
                        sampleJournal("rst-24d", RestoreActivationState.MOVING_ACTIVE_TO_ROLLBACK, 200L) to
                            sampleJournal("rst-24d", RestoreActivationState.ROLLING_BACK, 250L)
                        )
                )

                for ((label, pair) in cases) {
                    val ws = createWorkDir("h24_${label}_")
                    val store = PendingRestoreJournalStore(ws)
                    writeRawJournalEnvelope(store.journalFile, pair.first)
                    writeRawJournalEnvelope(store.backupJournalFile, pair.second)

                    val classified = store.readJournalClassified()
                    assertTrue("Case '$label' must fail closed as Corrupt, got $classified", classified is RestoreJournalReadResult.Corrupt)

                    val app = context as ZamiraWashApplication
                    val manager = ColdStartRestoreActivationManager(
                        context = context,
                        activeDbFileProvider = { File(ws, "active.db") },
                        activeAttachmentsDirProvider = { File(ws, "att") },
                        workspaceDirProvider = { ws }
                    )
                    app.resetStartupGateForTesting(manager)
                    assertTrue("Case '$label' must block startup gate", app.startupGateState.value is ColdStartStartupGateState.Blocked)
                    assertFalse("AppContainer must stay uninitialized for case '$label'", app.isAppContainerInitialized())
                    assertTrue("Primary file must be preserved for forensics ($label)", store.journalFile.exists())
                    assertTrue("Backup file must be preserved for forensics ($label)", store.backupJournalFile.exists())
                    app.resetStartupGateForTesting(null)
                }
            }
        }

    // 25. Pemulihan tetap dapat dilanjutkan setelah kegagalan filesystem sementara pada writeJournalAtomically()
    @Test
    fun `25 writeJournalAtomically backup-delete failure keeps newer primary valid and never leaves stale backup alone`(): Unit =
        runBlocking {
            withTimeout(15_000L) {
                val ws = createWorkDir("h25_write_bak_del_fail_")
                val failBackupDelete = AtomicBoolean(true)
                val delegateOps = DefaultJournalFileOps()
                val store = PendingRestoreJournalStore(
                    workspaceDir = ws,
                    fileOps = object : JournalFileOps {
                        override fun syncOutput(out: FileOutputStream) = delegateOps.syncOutput(out)
                        override fun atomicMove(source: File, target: File) {
                            throw AtomicMoveNotSupportedException(source.path, target.path, "Non-atomic FS")
                        }
                        override fun copyFileSynced(source: File, target: File) = delegateOps.copyFileSynced(source, target)
                        override fun deleteFile(file: File): Boolean {
                            if (failBackupDelete.get() && file.name == PendingRestoreJournalStore.JOURNAL_BACKUP_FILE_NAME) {
                                return false
                            }
                            return file.delete()
                        }
                    }
                )

                val j1 = sampleJournal("rst-25", RestoreActivationState.AWAITING_STARTUP_HEALTH_CHECK, 100L)
                store.writeJournalAtomically(j1)
                assertEquals(j1, (store.readJournalClassified() as RestoreJournalReadResult.Valid).journal)

                val j2 = j1.copy(state = RestoreActivationState.COMMITTED, updatedAtUtcMillis = 200L)
                val threw = try {
                    store.writeJournalAtomically(j2)
                    false
                } catch (_: IOException) {
                    true
                }
                assertTrue("Deletion failure of stale backup MUST propagate explicitly", threw)
                assertTrue("Newer COMMITTED primary MUST remain on disk", store.journalFile.exists())
                assertTrue("Stale backup remains on disk awaiting cleanup", store.backupJournalFile.exists())

                val readAfterFailure = store.readJournalClassified() as RestoreJournalReadResult.Valid
                assertFalse(readAfterFailure.recoveredFromBackup)
                assertEquals("Terminal COMMITTED primary MUST win over stale backup", RestoreActivationState.COMMITTED, readAfterFailure.journal.state)

                // Once transient FS issue resolves, clearJournal removes backup first then primary cleanly
                failBackupDelete.set(false)
                store.clearJournal()
                assertFalse(store.backupJournalFile.exists())
                assertFalse(store.journalFile.exists())
                assertFalse(store.promoteGuardFile.exists())
                assertTrue(store.readJournalClassified() is RestoreJournalReadResult.Absent)
            }
        }

    // 26. Primary corrupt dengan backup valid mengikuti kebijakan recovery aman (guard & last_result)
    @Test
    fun `26 corrupt primary with valid backup recovers only with matching promote guard and never contradicts terminal result`(): Unit =
        runBlocking {
            withTimeout(15_000L) {
                val delegateOps = DefaultJournalFileOps()

                // Subcase A: Corrupt primary + valid backup WITHOUT matching promote guard -> FAIL CLOSED (Corrupt)
                val wsA = createWorkDir("h26_unguarded_bak_")
                val storeA = PendingRestoreJournalStore(wsA)
                val staleBackup = sampleJournal("rst-26a", RestoreActivationState.AWAITING_STARTUP_HEALTH_CHECK, 100L)
                storeA.journalFile.writeText("{ corrupted_primary", Charsets.UTF_8)
                writeRawJournalEnvelope(storeA.backupJournalFile, staleBackup)
                val readA = storeA.readJournalClassified()
                assertTrue("Unguarded backup MUST fail closed as Corrupt, got $readA", readA is RestoreJournalReadResult.Corrupt)
                assertTrue(storeA.journalFile.exists())
                assertTrue(storeA.backupJournalFile.exists())

                // Subcase B: Corrupt primary + valid backup WITH matching guard BUT contradicting SUCCEEDED last_result -> FAIL CLOSED
                val wsB = createWorkDir("h26_contradicting_result_")
                val failMidWriteB = AtomicBoolean(false)
                val storeB = PendingRestoreJournalStore(
                    workspaceDir = wsB,
                    fileOps = object : JournalFileOps {
                        override fun syncOutput(out: FileOutputStream) = delegateOps.syncOutput(out)
                        override fun atomicMove(source: File, target: File) {
                            throw AtomicMoveNotSupportedException(source.path, target.path, "Non-atomic FS")
                        }
                        override fun copyFileSynced(source: File, target: File) {
                            if (failMidWriteB.get() && target.name == PendingRestoreJournalStore.JOURNAL_FILE_NAME) {
                                target.writeText("{ truncated_mid_write", Charsets.UTF_8)
                                throw IOException("Simulated crash mid overwrite")
                            }
                            delegateOps.copyFileSynced(source, target)
                        }
                    }
                )
                val jB1 = sampleJournal("rst-26b", RestoreActivationState.AWAITING_STARTUP_HEALTH_CHECK, 100L)
                storeB.writeJournalAtomically(jB1)
                failMidWriteB.set(true)
                try {
                    storeB.writeJournalAtomically(jB1.copy(state = RestoreActivationState.COMMITTED, updatedAtUtcMillis = 200L))
                } catch (_: IOException) {
                }
                assertTrue(storeB.promoteGuardFile.exists())
                storeB.writeLastResultAtomically(
                    PostStartupRestoreOutcome(
                        restoreId = jB1.restoreId,
                        backupId = jB1.backupId,
                        status = PostStartupRestoreOutcomeStatus.SUCCEEDED,
                        businessName = jB1.businessName,
                        sourceSchemaVersion = 15,
                        targetSchemaVersion = 15,
                        attachmentCount = 0,
                        backupCreatedAtUtcMillis = jB1.backupCreatedAtUtcMillis,
                        completedAtUtcMillis = 200L,
                        message = "Succeeded"
                    )
                )
                val readB = storeB.readJournalClassified()
                assertTrue("Backup contradicting SUCCEEDED outcome MUST fail closed as Corrupt, got $readB", readB is RestoreJournalReadResult.Corrupt)

                // Subcase C: Corrupt primary + valid backup WITH matching guard and NO contradicting terminal outcome -> safe recovery + self-heal
                val wsC = createWorkDir("h26_verified_guard_recovery_")
                val failMidWriteC = AtomicBoolean(false)
                val storeC = PendingRestoreJournalStore(
                    workspaceDir = wsC,
                    fileOps = object : JournalFileOps {
                        override fun syncOutput(out: FileOutputStream) = delegateOps.syncOutput(out)
                        override fun atomicMove(source: File, target: File) {
                            throw AtomicMoveNotSupportedException(source.path, target.path, "Non-atomic FS")
                        }
                        override fun copyFileSynced(source: File, target: File) {
                            if (failMidWriteC.get() && target.name == PendingRestoreJournalStore.JOURNAL_FILE_NAME) {
                                target.writeText("{ truncated_mid_write", Charsets.UTF_8)
                                throw IOException("Simulated crash mid overwrite")
                            }
                            delegateOps.copyFileSynced(source, target)
                        }
                    }
                )
                val jC1 = sampleJournal("rst-26c", RestoreActivationState.STAGED_AWAITING_COLD_START, 100L)
                storeC.writeJournalAtomically(jC1)
                failMidWriteC.set(true)
                try {
                    storeC.writeJournalAtomically(jC1.copy(state = RestoreActivationState.MOVING_ACTIVE_TO_ROLLBACK, updatedAtUtcMillis = 200L))
                } catch (_: IOException) {
                }
                val readC = storeC.readJournalClassified() as RestoreJournalReadResult.Valid
                assertTrue(readC.recoveredFromBackup)
                assertEquals(jC1, readC.journal)

                // Self-heal once filesystem write recovers
                failMidWriteC.set(false)
                storeC.writeJournalAtomically(readC.journal)
                assertFalse(storeC.backupJournalFile.exists())
                assertFalse(storeC.promoteGuardFile.exists())
                val healed = storeC.readJournalClassified() as RestoreJournalReadResult.Valid
                assertFalse(healed.recoveredFromBackup)
                assertEquals(jC1, healed.journal)
            }
        }

    // -------------------------------------------------------------------------
    // Helpers
    // -------------------------------------------------------------------------

    private fun writeRawJournalEnvelope(file: File, journal: RestoreActivationJournal) {
        file.parentFile?.mkdirs()
        val payloadJson = journal.toJsonString()
        val sha = java.security.MessageDigest.getInstance("SHA-256")
            .digest(payloadJson.toByteArray(Charsets.UTF_8))
            .joinToString("") { "%02x".format(it) }
        val envelope = org.json.JSONObject().apply {
            put("envelopeVersion", 2)
            put("checksumSha256", sha)
            put("payloadJson", payloadJson)
        }.toString(2)
        file.writeText(envelope, Charsets.UTF_8)
    }

    private fun sampleJournal(
        restoreId: String,
        state: RestoreActivationState,
        updatedAt: Long
    ) = RestoreActivationJournal(
        restoreId = restoreId,
        backupId = "bkp-$restoreId",
        state = state,
        businessId = "biz-test",
        businessName = "Zamira Test",
        backupCreatedAtUtcMillis = 1_000_000L,
        appVersionName = "1.0.0",
        sourceSchemaVersion = 15,
        targetSchemaVersion = 15,
        attachmentCount = 0,
        stagedDatabaseRelativePath = "candidates/$restoreId/staged_database.sqlite",
        stagedAttachmentsRelativePath = "candidates/$restoreId/staged_attachments",
        rollbackRelativePath = "rollback/$restoreId",
        hadOriginalDatabase = true,
        hadOriginalAttachments = false,
        scheduledAtUtcMillis = 900_000L,
        updatedAtUtcMillis = updatedAt
    )

    private data class ScheduledPairBundle(
        val workDir: File,
        val activeDbFile: File,
        val activeAttDir: File,
        val workspaceDir: File,
        val activationManager: ColdStartRestoreActivationManager,
        val coordinator: RestoreCoordinator,
        val archiveFile: File,
        val businessId: String,
        val originalAttPath: String,
        val restoredAttPath: String
    )

    private suspend fun prepareScheduledPair(prefix: String): ScheduledPairBundle {
        val workDir = createWorkDir(prefix)
        val activeDbFile = File(workDir, AppDatabase.DATABASE_NAME)
        val activeAttDir = File(workDir, "zamira_attachments").apply { mkdirs() }
        val workspaceDir = File(workDir, PendingRestoreJournalStore.DEFAULT_WORKSPACE_DIR_NAME)
        val now = 1_767_225_600_000L

        val bizId = "biz-${UUID.randomUUID().toString().take(8)}"
        val ownerId = "owner-${UUID.randomUUID().toString().take(8)}"
        val devId = "dev-${UUID.randomUUID().toString().take(8)}"
        val sessId = "sess-${UUID.randomUUID().toString().take(8)}"

        // 1. Source DB -> export real .zmbk backup
        val srcDir = File(workDir, "src_backup").apply { mkdirs() }
        val srcDbFile = File(srcDir, "source.db")
        val srcAttDir = File(srcDir, "src_att")
        val srcStorage = AttachmentStorageManager(managedRootDir = srcAttDir, stagingRootDir = File(srcDir, "src_att_stg"))
        val srcDb = openRoom(srcDbFile)
        val srcSessionStore = ProcessAuthSessionStore()
        val restoredAttId = "att-rst-${UUID.randomUUID().toString().take(6)}"
        val restoredCopied = srcStorage.copyFromStream(
            businessId = bizId,
            attachmentId = restoredAttId,
            rawFileName = "restored.jpg",
            openInputStream = { ByteArrayInputStream("RESTORED-PROOF-BYTES".toByteArray()) }
        ) as StagedAttachmentCopyOutcome.Success

        seedMinimalBusinessDb(
            db = srcDb,
            sessionStore = srcSessionStore,
            businessId = bizId,
            businessName = "Zamira Restored Clean",
            ownerId = ownerId,
            deviceId = devId,
            sessionId = sessId,
            now = now,
            attachmentId = restoredAttId,
            attachmentStoragePath = restoredCopied.normalizedStoragePath,
            attachmentChecksum = restoredCopied.checksumSha256,
            attachmentSize = restoredCopied.fileSizeBytes
        )

        val srcDbCoord = DatabaseOperationCoordinator(isMainThread = { false })
        val srcAttCoord = AttachmentOperationCoordinator()
        val srcLedger = BackupJobLedgerStore(
            database = srcDb,
            databaseOperationCoordinator = srcDbCoord,
            dataStore = PreferenceDataStoreFactory.create(produceFile = { File(srcDir, "src_bkp.preferences_pb") })
        )
        val archiveFile = File(srcDir, "restored.zmbk")
        val srcExporter = SafBackupExporter(
            contentResolver = context.contentResolver,
            appContext = context,
            openOutputStream = { _, _ -> FileOutputStream(archiveFile) },
            openInputStream = { _, _ -> FileInputStream(archiveFile) }
        )
        val exportResult = FullBackupCoordinator(
            context = context,
            database = srcDb,
            sessionStore = srcSessionStore,
            databaseOperationCoordinator = srcDbCoord,
            attachmentOperationCoordinator = srcAttCoord,
            attachmentStorageManager = srcStorage,
            jobLedgerStore = srcLedger,
            safBackupExporter = srcExporter,
            stagingParentDir = File(srcDir, "bkp_stg"),
            clock = { now + 50L }
        ).createAndExportFullBackup(
            passwordChars = TEST_PASSWORD.toCharArray(),
            targetUri = Uri.parse("content://src/bkp.zmbk"),
            kdfParameters = fastKdf,
            destinationCreatedForThisExport = true
        )
        assertTrue(exportResult is BackupExecutionResult.Success)
        srcDb.close()
        openDatabases.remove(srcDb)

        // 2. Live original DB + attachment -> prepare & schedule restore
        val liveDb = openRoom(activeDbFile)
        val sessionStore = ProcessAuthSessionStore()
        val liveStorageManager = AttachmentStorageManager(managedRootDir = activeAttDir, stagingRootDir = File(workDir, "live_att_stg"))
        val originalAttId = "att-orig-${UUID.randomUUID().toString().take(6)}"
        val originalCopied = liveStorageManager.copyFromStream(
            businessId = bizId,
            attachmentId = originalAttId,
            rawFileName = "orig.jpg",
            openInputStream = { ByteArrayInputStream("ORIGINAL-PROOF-BYTES".toByteArray()) }
        ) as StagedAttachmentCopyOutcome.Success

        seedMinimalBusinessDb(
            db = liveDb,
            sessionStore = sessionStore,
            businessId = bizId,
            businessName = "Zamira Original Data",
            ownerId = ownerId,
            deviceId = devId,
            sessionId = sessId,
            now = now + 200L,
            attachmentId = originalAttId,
            attachmentStoragePath = originalCopied.normalizedStoragePath,
            attachmentChecksum = originalCopied.checksumSha256,
            attachmentSize = originalCopied.fileSizeBytes
        )

        val dbCoord = DatabaseOperationCoordinator(isMainThread = { false })
        val attCoord = AttachmentOperationCoordinator()
        val activationManager = ColdStartRestoreActivationManager(
            context = context,
            activeDbFileProvider = { activeDbFile },
            activeAttachmentsDirProvider = { activeAttDir },
            workspaceDirProvider = { workspaceDir }
        )
        val coordinator = RestoreCoordinator(
            context = context,
            database = liveDb,
            sessionStore = sessionStore,
            databaseOperationCoordinator = dbCoord,
            attachmentOperationCoordinator = attCoord,
            activationManager = activationManager
        )
        val prep = coordinator.prepareRestoreFromUri(
            archiveUri = Uri.fromFile(archiveFile),
            passwordChars = TEST_PASSWORD.toCharArray()
        ) as RestorePreparationResult.ReadyForConfirmation
        val conf = coordinator.confirmAndScheduleRestore(prep.summary.restoreId)
        assertTrue(conf is RestoreConfirmationResult.ScheduledAwaitingRestart)
        liveDb.close()
        openDatabases.remove(liveDb)

        return ScheduledPairBundle(
            workDir = workDir,
            activeDbFile = activeDbFile,
            activeAttDir = activeAttDir,
            workspaceDir = workspaceDir,
            activationManager = activationManager,
            coordinator = coordinator,
            archiveFile = archiveFile,
            businessId = bizId,
            originalAttPath = originalCopied.normalizedStoragePath,
            restoredAttPath = restoredCopied.normalizedStoragePath
        )
    }

    private fun openRoom(dbFile: File): AppDatabase {
        return Room.databaseBuilder(context, AppDatabase::class.java, dbFile.path)
            .addMigrations(*AppDatabase.ALL_MIGRATIONS)
            .allowMainThreadQueries()
            .setJournalMode(androidx.room.RoomDatabase.JournalMode.TRUNCATE)
            .build()
            .also { openDatabases.add(it) }
    }

    private suspend fun seedMinimalBusinessDb(
        db: AppDatabase,
        sessionStore: ProcessAuthSessionStore,
        businessId: String,
        businessName: String,
        ownerId: String,
        deviceId: String,
        sessionId: String,
        now: Long,
        attachmentId: String,
        attachmentStoragePath: String,
        attachmentChecksum: String,
        attachmentSize: Long
    ) {
        val hash = PinHasher.createForTesting(defaultIterations = 10_000, minAllowedIterations = 10_000).hashPin("135790")
        db.businessDao().insert(
            BusinessEntity(
                id = businessId,
                centralBusinessId = null,
                businessName = businessName,
                ownerName = "Ibu Owner",
                ownerPhone = "081234567890",
                businessAddress = "Jl. Zamira 1",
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
                businessId = businessId,
                displayName = "Ibu Owner",
                phone = "081234567890",
                role = UserRole.OWNER.name,
                pinHash = hash.pinHash,
                pinSalt = hash.pinSalt,
                status = UserStatus.ACTIVE.name,
                createdAt = now,
                lastLoginAt = now,
                mustChangePin = 0
            )
        )
        db.registeredDeviceDao().insertSync(
            RegisteredDeviceEntity(
                id = deviceId,
                businessId = businessId,
                deviceName = "Pixel Test",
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
                id = sessionId,
                businessId = businessId,
                userId = ownerId,
                deviceId = deviceId,
                startedAt = now,
                lastActivityAt = now,
                lockedAt = null,
                endedAt = null,
                status = UserSessionStatus.ACTIVE.name
            )
        )
        db.attachmentDao().insertSync(
            AttachmentRepositoryWriteAccess,
            AttachmentEntity(
                id = attachmentId,
                businessId = businessId,
                fileName = "photo.jpg",
                mimeType = "image/jpeg",
                fileSizeBytes = attachmentSize,
                storagePath = attachmentStoragePath,
                checksumSha256 = attachmentChecksum,
                attachmentType = AttachmentType.PAYMENT_PROOF.name,
                status = AttachmentStatus.ACTIVE.name,
                createdByUserId = ownerId,
                createdAt = now
            )
        )
        sessionStore.markAuthenticated(businessId, ownerId, UserRole.OWNER, sessionId, deviceId)
    }

    private suspend fun assertOriginalDataIntact(bundle: ScheduledPairBundle) {
        val db = openRoom(bundle.activeDbFile)
        try {
            assertEquals("Zamira Original Data", db.businessDao().getBusinessByIdSync(bundle.businessId)?.businessName)
            assertTrue(File(bundle.activeAttDir, bundle.originalAttPath).isFile)
            assertFalse(File(bundle.activeAttDir, bundle.restoredAttPath).exists())
        } finally {
            db.close()
            openDatabases.remove(db)
        }
    }

    private suspend fun assertRestoredDataIntact(bundle: ScheduledPairBundle) {
        val db = openRoom(bundle.activeDbFile)
        try {
            assertEquals("Zamira Restored Clean", db.businessDao().getBusinessByIdSync(bundle.businessId)?.businessName)
            assertTrue(File(bundle.activeAttDir, bundle.restoredAttPath).isFile)
            assertFalse(File(bundle.activeAttDir, bundle.originalAttPath).exists())
        } finally {
            db.close()
            openDatabases.remove(db)
        }
    }

    private fun createWorkDir(prefix: String): File {
        return File(context.cacheDir, "$prefix${UUID.randomUUID().toString().take(8)}").also {
            it.mkdirs()
            tempDirs.add(it)
        }
    }

    private fun pumpFrames(count: Int = 6) {
        repeat(count) {
            testDispatcher.scheduler.advanceUntilIdle()
            androidx.compose.runtime.snapshots.Snapshot.sendApplyNotifications()
            Shadows.shadowOf(Looper.getMainLooper()).idle()
            Shadows.shadowOf(Looper.getMainLooper()).idleFor(java.time.Duration.ofMillis(16))
            Shadows.shadowOf(Looper.getMainLooper()).idle()
            testDispatcher.scheduler.advanceUntilIdle()
        }
    }

    private fun collectTags(root: View): Set<String> {
        val tags = mutableSetOf<String>()
        fun walkView(view: View) {
            if (view is RootForTest) {
                val rootNode = view.semanticsOwner.unmergedRootSemanticsNode
                fun walkNode(node: SemanticsNode) {
                    node.config.getOrNull(SemanticsProperties.TestTag)?.let { tags.add(it) }
                    node.children.forEach(::walkNode)
                }
                walkNode(rootNode)
            }
            if (view is ViewGroup) {
                for (i in 0 until view.childCount) {
                    walkView(view.getChildAt(i))
                }
            }
        }
        walkView(root)
        return tags
    }

    companion object {
        private const val TEST_PASSWORD = "HardeningPassword123!"
    }
}
