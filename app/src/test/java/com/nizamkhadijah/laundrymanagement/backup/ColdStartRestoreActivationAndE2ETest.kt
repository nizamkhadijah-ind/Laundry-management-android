package com.nizamkhadijah.laundrymanagement.backup

import android.content.Context
import android.net.Uri
import android.os.Looper
import android.view.View
import android.view.ViewGroup
import androidx.activity.ComponentActivity
import androidx.compose.ui.node.RootForTest
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.semantics.SemanticsNode
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.room.Room
import androidx.sqlite.db.SupportSQLiteDatabase
import androidx.test.core.app.ApplicationProvider
import com.nizamkhadijah.laundrymanagement.ZamiraWashApplication
import com.nizamkhadijah.laundrymanagement.data.backup.BackupJobLedgerStore
import com.nizamkhadijah.laundrymanagement.data.backup.ColdStartActivationOutcome
import com.nizamkhadijah.laundrymanagement.data.backup.ColdStartRestoreActivationManager
import com.nizamkhadijah.laundrymanagement.data.backup.FullBackupCoordinator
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
import com.nizamkhadijah.laundrymanagement.domain.backup.BackupFailureReason
import com.nizamkhadijah.laundrymanagement.domain.backup.BackupKdfParameters
import com.nizamkhadijah.laundrymanagement.domain.backup.BusinessIdentityValidationMode
import com.nizamkhadijah.laundrymanagement.domain.backup.EncryptedBackupArchiveCodec
import com.nizamkhadijah.laundrymanagement.domain.backup.PostStartupRestoreOutcome
import com.nizamkhadijah.laundrymanagement.domain.backup.PostStartupRestoreOutcomeStatus
import com.nizamkhadijah.laundrymanagement.domain.backup.RestoreActivationJournal
import com.nizamkhadijah.laundrymanagement.domain.backup.RestoreActivationState
import com.nizamkhadijah.laundrymanagement.domain.backup.RestoreConfirmationResult
import com.nizamkhadijah.laundrymanagement.domain.backup.RestoreFailureReason
import com.nizamkhadijah.laundrymanagement.domain.backup.RestorePreparationResult
import com.nizamkhadijah.laundrymanagement.domain.backup.RestoreProgress
import com.nizamkhadijah.laundrymanagement.domain.backup.RestoreRepository
import com.nizamkhadijah.laundrymanagement.domain.backup.RestoreSummaryPreview
import com.nizamkhadijah.laundrymanagement.domain.model.AttachmentStatus
import com.nizamkhadijah.laundrymanagement.domain.model.AttachmentType
import com.nizamkhadijah.laundrymanagement.domain.model.Business
import com.nizamkhadijah.laundrymanagement.domain.model.BusinessStatus
import com.nizamkhadijah.laundrymanagement.domain.model.DeviceStatus
import com.nizamkhadijah.laundrymanagement.domain.model.DeviceType
import com.nizamkhadijah.laundrymanagement.domain.model.RegistrationStatus
import com.nizamkhadijah.laundrymanagement.data.repository.OnboardingRepository
import com.nizamkhadijah.laundrymanagement.domain.model.CompleteOwnerSetupInput
import com.nizamkhadijah.laundrymanagement.domain.model.InitialSetupInput
import com.nizamkhadijah.laundrymanagement.domain.model.InitialSetupResult
import com.nizamkhadijah.laundrymanagement.domain.model.OwnerPinAuthResult
import com.nizamkhadijah.laundrymanagement.domain.model.StartupSetupStatus
import com.nizamkhadijah.laundrymanagement.domain.model.User
import com.nizamkhadijah.laundrymanagement.domain.model.UserRole
import com.nizamkhadijah.laundrymanagement.domain.model.UserSessionStatus
import com.nizamkhadijah.laundrymanagement.domain.model.UserStatus
import com.nizamkhadijah.laundrymanagement.domain.order.OrderStatus
import com.nizamkhadijah.laundrymanagement.domain.security.PinHasher
import com.nizamkhadijah.laundrymanagement.domain.security.ProcessAuthSessionStore
import com.nizamkhadijah.laundrymanagement.ui.screens.BackupRestoreScreen
import com.nizamkhadijah.laundrymanagement.ui.screens.PendingRestoreRestartScreen
import com.nizamkhadijah.laundrymanagement.ui.theme.LaundryManagementTheme
import com.nizamkhadijah.laundrymanagement.ui.viewmodel.BackupUiState
import com.nizamkhadijah.laundrymanagement.ui.viewmodel.BackupViewModel
import com.nizamkhadijah.laundrymanagement.ui.viewmodel.OnboardingViewModel
import com.nizamkhadijah.laundrymanagement.ui.viewmodel.RestoreUiState
import com.nizamkhadijah.laundrymanagement.ui.viewmodel.StartupUiState
import java.io.ByteArrayInputStream
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.io.IOException
import java.util.UUID
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.async
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.StandardTestDispatcher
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
class ColdStartRestoreActivationAndE2ETest {

    private val testDispatcher = StandardTestDispatcher()
    private lateinit var context: Context
    private val tempDirs = mutableListOf<File>()
    private val openDatabases = mutableListOf<AppDatabase>()
    private val fastKdf = BackupKdfParameters(iterations = BackupKdfParameters.MIN_PBKDF2_ITERATIONS)

    private class SimulatedProcessKillException(val checkpoint: RestoreActivationState) :
        Error("Simulated OS process kill at $checkpoint")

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
    fun `20 activation failure AFTER database replacement rolls back BOTH DB and attachments consistently`() =
        runBlocking {
            withTimeout(25_000L) {
                val bundle = prepareScheduledPair("t20_fail_after_db_")
                val managerWithDbHook = ColdStartRestoreActivationManager(
                    context = context,
                    activeDbFileProvider = { bundle.activeDbFile },
                    activeAttachmentsDirProvider = { bundle.activeAttDir },
                    workspaceDirProvider = { bundle.workspaceDir },
                    onAfterDatabaseReplacedDuringActivation = {
                        throw IOException("Simulated failure after DB swap")
                    }
                )
                val outcome = managerWithDbHook.executeOnApplicationCreate()
                assertTrue("Expected RolledBack outcome, got $outcome", outcome is ColdStartActivationOutcome.RolledBack)
                assertEquals(
                    PostStartupRestoreOutcomeStatus.ROLLED_BACK,
                    (outcome as ColdStartActivationOutcome.RolledBack).outcome.status
                )
                assertNull(managerWithDbHook.journalStore.readJournalOrNull())
                assertOriginalDataIntact(bundle)
            }
        }

    @Test
    fun `21 activation failure AFTER attachment replacement rolls back BOTH DB and attachments consistently`() =
        runBlocking {
            withTimeout(25_000L) {
                val bundle = prepareScheduledPair("t21_fail_after_att_")
                val managerWithAttHook = ColdStartRestoreActivationManager(
                    context = context,
                    activeDbFileProvider = { bundle.activeDbFile },
                    activeAttachmentsDirProvider = { bundle.activeAttDir },
                    workspaceDirProvider = { bundle.workspaceDir },
                    onAfterAttachmentsReplacedDuringActivation = {
                        throw IOException("Simulated failure after attachment swap")
                    }
                )
                val outcome = managerWithAttHook.executeOnApplicationCreate()
                assertTrue("Expected RolledBack outcome, got $outcome", outcome is ColdStartActivationOutcome.RolledBack)
                assertNull(managerWithAttHook.journalStore.readJournalOrNull())
                assertOriginalDataIntact(bundle)
            }
        }

    @Test
    fun `22 process kill simulation at EVERY journal checkpoint never leaves mixed DB and attachment state`() =
        runBlocking {
            withTimeout(45_000L) {
                val killCheckpoints = listOf(
                    RestoreActivationState.MOVING_ACTIVE_TO_ROLLBACK,
                    RestoreActivationState.ACTIVE_BACKED_UP,
                    RestoreActivationState.ACTIVATING_STAGED_DATA,
                    RestoreActivationState.AWAITING_STARTUP_HEALTH_CHECK,
                    RestoreActivationState.ROLLING_BACK
                )

                for (checkpoint in killCheckpoints) {
                    val bundle = prepareScheduledPair("t22_kill_${checkpoint.name}_")
                    if (checkpoint == RestoreActivationState.ROLLING_BACK) {
                        // First force into AWAITING_STARTUP_HEALTH_CHECK and simulate startup DB failure so
                        // ROLLING_BACK transition runs and gets killed cleanly right as ROLLING_BACK starts.
                        val step1 = ColdStartRestoreActivationManager(
                            context = context,
                            activeDbFileProvider = { bundle.activeDbFile },
                            activeAttachmentsDirProvider = { bundle.activeAttDir },
                            workspaceDirProvider = { bundle.workspaceDir }
                        )
                        val firstOutcome = step1.executeOnApplicationCreate()
                        assertTrue(firstOutcome is ColdStartActivationOutcome.ActivatedAwaitingHealthCheck)
                        step1.scheduleRollbackIfAwaitingHealthCheck("startup db crash")

                        val recoveryManager = ColdStartRestoreActivationManager(
                            context = context,
                            activeDbFileProvider = { bundle.activeDbFile },
                            activeAttachmentsDirProvider = { bundle.activeAttDir },
                            workspaceDirProvider = { bundle.workspaceDir },
                            onBeforeRollbackDeletesBackup = {
                                throw SimulatedProcessKillException(checkpoint)
                            }
                        )
                        val crashed = try {
                            recoveryManager.executeOnApplicationCreate()
                            false
                        } catch (_: SimulatedProcessKillException) {
                            true
                        }
                        assertTrue("Expected kill before deleting rollback backup", crashed)
                    } else {
                        val crashManager = ColdStartRestoreActivationManager(
                            context = context,
                            activeDbFileProvider = { bundle.activeDbFile },
                            activeAttachmentsDirProvider = { bundle.activeAttDir },
                            workspaceDirProvider = { bundle.workspaceDir },
                            onAfterJournalTransition = { state ->
                                if (state == checkpoint) {
                                    throw SimulatedProcessKillException(state)
                                }
                            }
                        )
                        val killed = try {
                            crashManager.executeOnApplicationCreate()
                            false
                        } catch (_: SimulatedProcessKillException) {
                            true
                        }
                        assertTrue("Expected kill at $checkpoint", killed)
                    }

                    // Next cold start recovers deterministically into exact original state
                    val nextColdStart = ColdStartRestoreActivationManager(
                        context = context,
                        activeDbFileProvider = { bundle.activeDbFile },
                        activeAttachmentsDirProvider = { bundle.activeAttDir },
                        workspaceDirProvider = { bundle.workspaceDir }
                    )
                    val recovered = nextColdStart.executeOnApplicationCreate()
                    assertTrue(
                        "Checkpoint $checkpoint recovery must produce RolledBack, got $recovered",
                        recovered is ColdStartActivationOutcome.RolledBack
                    )
                    assertNull(nextColdStart.journalStore.readJournalOrNull())
                    assertOriginalDataIntact(bundle)
                }
            }
        }

    @Test
    fun `23 startup health check failure or interrupted activation triggers consistent rollback on next restart`() =
        runBlocking {
            withTimeout(25_000L) {
                val bundle = prepareScheduledPair("t23_health_fail_")
                val manager = ColdStartRestoreActivationManager(
                    context = context,
                    activeDbFileProvider = { bundle.activeDbFile },
                    activeAttachmentsDirProvider = { bundle.activeAttDir },
                    workspaceDirProvider = { bundle.workspaceDir }
                )
                val first = manager.executeOnApplicationCreate()
                assertTrue(first is ColdStartActivationOutcome.ActivatedAwaitingHealthCheck)

                // Delete restored active attachment before health check runs to simulate startup verification failure
                File(bundle.activeAttDir, bundle.restoredAttPath).delete()

                val db = openReadOnlyOrWritableRoom(bundle.activeDbFile)
                val health = manager.verifyStartupHealthCheckAndComplete(db)
                db.close()
                openDatabases.remove(db)

                assertTrue("Expected FailedRollbackScheduled, got $health", health is StartupHealthCheckResult.FailedRollbackScheduled)
                assertEquals(RestoreActivationState.ROLLING_BACK, manager.journalStore.readJournalOrNull()?.state)

                // Cold start reboot completes rollback
                val secondBoot = manager.executeOnApplicationCreate()
                assertTrue(secondBoot is ColdStartActivationOutcome.RolledBack)
                assertOriginalDataIntact(bundle)
                assertEquals(
                    PostStartupRestoreOutcomeStatus.ROLLED_BACK,
                    manager.journalStore.readLastResultOrNull()?.status
                )
            }
        }

    @Test
    fun `24 startup recovery completes valid STAGED_AWAITING_COLD_START activation and startup health check`() =
        runBlocking {
            withTimeout(25_000L) {
                val bundle = prepareScheduledPair("t24_valid_cold_start_")
                val manager = ColdStartRestoreActivationManager(
                    context = context,
                    activeDbFileProvider = { bundle.activeDbFile },
                    activeAttachmentsDirProvider = { bundle.activeAttDir },
                    workspaceDirProvider = { bundle.workspaceDir }
                )

                val bootOutcome = manager.executeOnApplicationCreate()
                assertTrue(bootOutcome is ColdStartActivationOutcome.ActivatedAwaitingHealthCheck)

                val openedDb = openReadOnlyOrWritableRoom(bundle.activeDbFile)
                val health = manager.verifyStartupHealthCheckAndComplete(openedDb)
                assertTrue("Expected Committed, got $health", health is StartupHealthCheckResult.Committed)
                assertEquals("Zamira Restored Source", openedDb.businessDao().getBusinessByIdSync(bundle.businessId)?.businessName)
                val restoredAttFile = File(bundle.activeAttDir, bundle.restoredAttPath)
                assertTrue(restoredAttFile.isFile)
                assertEquals("RESTORED-PROOF-BYTES", restoredAttFile.readText())
                // Old live-only attachment must no longer remain active
                assertFalse(File(bundle.activeAttDir, bundle.originalAttPath).exists())
            }
        }

    @Test
    fun `25 rollback directory and journal are preserved across AWAITING_STARTUP_HEALTH_CHECK until Room health check succeeds`() =
        runBlocking {
            withTimeout(25_000L) {
                val bundle = prepareScheduledPair("t25_rollback_preserved_")
                val manager = ColdStartRestoreActivationManager(
                    context = context,
                    activeDbFileProvider = { bundle.activeDbFile },
                    activeAttachmentsDirProvider = { bundle.activeAttDir },
                    workspaceDirProvider = { bundle.workspaceDir }
                )
                val activated = manager.executeOnApplicationCreate()
                    as ColdStartActivationOutcome.ActivatedAwaitingHealthCheck
                val journal = activated.journal
                assertEquals(RestoreActivationState.AWAITING_STARTUP_HEALTH_CHECK, journal.state)

                val rollbackDir = manager.journalStore.resolveInsideWorkspaceOrNull(journal.rollbackRelativePath)!!
                assertTrue("Rollback dir MUST still exist while AWAITING_STARTUP_HEALTH_CHECK", rollbackDir.exists())
                assertTrue(File(rollbackDir, "db/${AppDatabase.DATABASE_NAME}").isFile)
                assertNotNull(manager.journalStore.readJournalOrNull())

                val openedDb = openReadOnlyOrWritableRoom(bundle.activeDbFile)
                val health = manager.verifyStartupHealthCheckAndComplete(openedDb)
                assertTrue(health is StartupHealthCheckResult.Committed)
                assertFalse("Rollback dir must be deleted only AFTER Committed health check", rollbackDir.exists())
                assertNull(manager.journalStore.readJournalOrNull())
                assertEquals(
                    PostStartupRestoreOutcomeStatus.SUCCEEDED,
                    manager.journalStore.readLastResultOrNull()?.status
                )
            }
        }

    @Test
    fun `26 end-to-end backup and restore preserves UUIDs, orders, items, payments, ledgers, sequences, audit logs, production stages, and attachments`() =
        runBlocking {
            withTimeout(35_000L) {
                val workDir = createWorkDir("t26_e2e_completeness_")
                val sourceDbFile = File(workDir, "source_live.db")
                val sourceAttDir = File(workDir, "source_att").apply { mkdirs() }
                val sourceDb = openReadOnlyOrWritableRoom(sourceDbFile)
                val dbCoord = DatabaseOperationCoordinator(isMainThread = { false })
                val attCoord = AttachmentOperationCoordinator()
                val sessionStore = ProcessAuthSessionStore()
                val storageManager = AttachmentStorageManager(
                    managedRootDir = sourceAttDir,
                    stagingRootDir = File(workDir, "source_att_stg")
                )
                val now = 1_767_225_600_000L
                val validSha = "0123456789abcdef0123456789abcdef0123456789abcdef0123456789abcdef"

                val bizId = "biz-e2e-uuid"
                val ownerId = "usr-owner-uuid"
                val devId = "dev-uuid-1"
                val sessId = "sess-uuid-1"
                val custId = "cust-uuid-1"
                val catId = "cat-uuid-1"
                val svcId = "svc-uuid-1"
                val wfId = "wf-uuid-1"
                val stageId = "stg-uuid-1"
                val orderId = "ord-uuid-1"
                val orderItemId = "oi-uuid-1"
                val oipsId = "oips-uuid-1"
                val accId = "acc-uuid-1"
                val pmId = "pm-uuid-1"
                val stlId = "stl-uuid-1"
                val payId = "pay-uuid-1"
                val ftId = "ft-uuid-1"
                val atId = "at-uuid-1"
                val seqId = "seq-uuid-1"
                val auditId = "aud-uuid-1"
                val attId = "att-uuid-1"

                seedRichBusinessGraph(
                    db = sourceDb,
                    sessionStore = sessionStore,
                    storageManager = storageManager,
                    now = now,
                    validSha = validSha,
                    bizId = bizId,
                    ownerId = ownerId,
                    devId = devId,
                    sessId = sessId,
                    custId = custId,
                    catId = catId,
                    svcId = svcId,
                    wfId = wfId,
                    stageId = stageId,
                    orderId = orderId,
                    orderItemId = orderItemId,
                    oipsId = oipsId,
                    accId = accId,
                    pmId = pmId,
                    stlId = stlId,
                    payId = payId,
                    ftId = ftId,
                    atId = atId,
                    seqId = seqId,
                    auditId = auditId,
                    attId = attId
                )

                val exportedArchive = File(workDir, "full_e2e.zmbk")
                val dataStore = PreferenceDataStoreFactory.create(produceFile = { File(workDir, "bkp_prefs.preferences_pb") })
                val ledger = BackupJobLedgerStore(sourceDb, dbCoord, dataStore)
                val exporter = SafBackupExporter(
                    contentResolver = context.contentResolver,
                    appContext = context,
                    openOutputStream = { _, _ -> FileOutputStream(exportedArchive) },
                    openInputStream = { _, _ -> FileInputStream(exportedArchive) }
                )
                val backupCoordinator = FullBackupCoordinator(
                    context = context,
                    database = sourceDb,
                    sessionStore = sessionStore,
                    databaseOperationCoordinator = dbCoord,
                    attachmentOperationCoordinator = attCoord,
                    attachmentStorageManager = storageManager,
                    jobLedgerStore = ledger,
                    safBackupExporter = exporter,
                    stagingParentDir = File(workDir, "bkp_staging"),
                    clock = { now + 500L }
                )
                val backupRes = backupCoordinator.createAndExportFullBackup(
                    passwordChars = TEST_PASSWORD.toCharArray(),
                    targetUri = Uri.parse("content://e2e/backup.zmbk"),
                    kdfParameters = fastKdf,
                    destinationCreatedForThisExport = true
                )
                assertTrue("Backup failed: $backupRes", backupRes is BackupExecutionResult.Success)
                sourceDb.close()
                openDatabases.remove(sourceDb)

                // Now target device has older state for the SAME businessId, runs restore -> cold start -> health check
                val targetWorkDir = createWorkDir("t26_target_")
                val targetDbFile = File(targetWorkDir, AppDatabase.DATABASE_NAME)
                val targetAttDir = File(targetWorkDir, "zamira_attachments").apply { mkdirs() }
                val targetWorkspace = File(targetWorkDir, PendingRestoreJournalStore.DEFAULT_WORKSPACE_DIR_NAME)
                val targetDb = openReadOnlyOrWritableRoom(targetDbFile)
                val targetSessionStore = ProcessAuthSessionStore()
                seedBaseOwner(targetDb, targetSessionStore, bizId, ownerId, "Zamira Before Restore", now + 1000L)
                val targetDbCoord = DatabaseOperationCoordinator(isMainThread = { false })
                val targetAttCoord = AttachmentOperationCoordinator()
                val activationManager = ColdStartRestoreActivationManager(
                    context = context,
                    activeDbFileProvider = { targetDbFile },
                    activeAttachmentsDirProvider = { targetAttDir },
                    workspaceDirProvider = { targetWorkspace }
                )
                val restoreCoord = RestoreCoordinator(
                    context = context,
                    database = targetDb,
                    sessionStore = targetSessionStore,
                    databaseOperationCoordinator = targetDbCoord,
                    attachmentOperationCoordinator = targetAttCoord,
                    activationManager = activationManager
                )

                val prep = restoreCoord.prepareRestoreFromUri(
                    archiveUri = Uri.fromFile(exportedArchive),
                    passwordChars = TEST_PASSWORD.toCharArray()
                ) as RestorePreparationResult.ReadyForConfirmation
                assertEquals(1, prep.summary.attachmentCount)

                val sched = restoreCoord.confirmAndScheduleRestore(prep.summary.restoreId)
                assertTrue(sched is RestoreConfirmationResult.ScheduledAwaitingRestart)
                targetDb.close()
                openDatabases.remove(targetDb)

                // Cold start activates restored DB + attachments
                val coldStart = ColdStartRestoreActivationManager(
                    context = context,
                    activeDbFileProvider = { targetDbFile },
                    activeAttachmentsDirProvider = { targetAttDir },
                    workspaceDirProvider = { targetWorkspace }
                )
                val actOutcome = coldStart.executeOnApplicationCreate()
                assertTrue(actOutcome is ColdStartActivationOutcome.ActivatedAwaitingHealthCheck)

                val restoredDb = openReadOnlyOrWritableRoom(targetDbFile)
                val health = coldStart.verifyStartupHealthCheckAndComplete(restoredDb)
                assertTrue(health is StartupHealthCheckResult.Committed)

                val sqlite = restoredDb.openHelper.writableDatabase
                assertEquals("Customer E2E", querySingleString(sqlite, "SELECT name FROM customers WHERE id = ?", custId))
                assertEquals("ORD-2026-001", querySingleString(sqlite, "SELECT order_number FROM orders WHERE id = ?", orderId))
                assertEquals("Cuci Komplit", querySingleString(sqlite, "SELECT service_name_snapshot FROM order_items WHERE id = ?", orderItemId))
                assertEquals("CONFIRMED", querySingleString(sqlite, "SELECT payment_status FROM payments WHERE id = ?", payId))
                assertEquals(50_000L, querySingleLong(sqlite, "SELECT opening_balance FROM financial_accounts WHERE id = ?", accId))
                assertEquals(45_000L, querySingleLong(sqlite, "SELECT amount FROM account_transactions WHERE id = ?", atId))
                assertEquals(42L, querySingleLong(sqlite, "SELECT next_number FROM document_number_sequences WHERE id = ?", seqId))
                assertEquals("ORDER_CREATED", querySingleString(sqlite, "SELECT action FROM audit_logs WHERE id = ?", auditId))
                assertEquals("COMPLETED", querySingleString(sqlite, "SELECT status FROM order_item_production_stages WHERE id = ?", oipsId))

                val restoredAttRel = querySingleString(sqlite, "SELECT storage_path FROM attachments WHERE id = ?", attId)
                assertEquals("E2E-ATTACHMENT-CONTENT", File(targetAttDir, restoredAttRel).readText())
            }
        }

    @Test
    fun `27 non-OWNER EMPLOYEE and invalid sessions are rejected from prepare and confirm restore`() = runBlocking {
        withTimeout(20_000L) {
            val bundle = prepareScheduledPair("t27_emp_reject_", scheduleAfterPrepare = false)

            // Switch session to EMPLOYEE
            bundle.sessionStore.markAuthenticated(
                businessId = bundle.businessId,
                userId = bundle.empId,
                role = UserRole.EMPLOYEE,
                userSessionId = bundle.empSessId,
                deviceId = bundle.empDevId
            )

            val empPrep = bundle.coordinator.prepareRestoreFromUri(
                archiveUri = Uri.fromFile(bundle.archiveFile),
                passwordChars = TEST_PASSWORD.toCharArray()
            )
            assertTrue("Expected UNAUTHORIZED_ROLE, got $empPrep", empPrep is RestorePreparationResult.Failure)
            assertEquals(RestoreFailureReason.UNAUTHORIZED_ROLE, (empPrep as RestorePreparationResult.Failure).reason)

            // Prepare as Owner, then degrade session before confirm -> confirm rejected
            bundle.sessionStore.markAuthenticated(
                businessId = bundle.businessId,
                userId = bundle.ownerId,
                role = UserRole.OWNER,
                userSessionId = bundle.ownerSessId,
                deviceId = bundle.devId
            )
            val okPrep = bundle.coordinator.prepareRestoreFromUri(
                archiveUri = Uri.fromFile(bundle.archiveFile),
                passwordChars = TEST_PASSWORD.toCharArray()
            ) as RestorePreparationResult.ReadyForConfirmation

            bundle.sessionStore.clear()
            val blockedConfirm = bundle.coordinator.confirmAndScheduleRestore(okPrep.summary.restoreId)
            assertTrue(blockedConfirm is RestoreConfirmationResult.Failure)
            assertEquals(RestoreFailureReason.UNAUTHORIZED_ROLE, (blockedConfirm as RestoreConfirmationResult.Failure).reason)
            assertNull(bundle.activationManager.journalStore.readJournalOrNull())
        }
    }

    @Test
    fun `28 double restore, concurrent backup-restore conflict, UI state, PendingRestoreRestart gate, and post-startup outcome work cleanly`() =
        runBlocking {
            withTimeout(30_000L) {
                // Part A: Double restore & concurrent backup guard
                val hookEntered = CompletableDeferred<Unit>()
                val allowResume = CompletableDeferred<Unit>()
                val bundle = prepareScheduledPair(
                    prefix = "t28_concurrency_",
                    scheduleAfterPrepare = false,
                    afterStreamCopyHook = {
                        hookEntered.complete(Unit)
                        allowResume.await()
                    }
                )

                val firstJob = async(Dispatchers.IO) {
                    bundle.coordinator.prepareRestoreFromUri(Uri.fromFile(bundle.archiveFile), TEST_PASSWORD.toCharArray())
                }
                hookEntered.await()

                // Second concurrent restore is rejected immediately
                val secondRestore = bundle.coordinator.prepareRestoreFromUri(Uri.fromFile(bundle.archiveFile), TEST_PASSWORD.toCharArray())
                assertTrue(secondRestore is RestorePreparationResult.Failure)
                assertEquals(RestoreFailureReason.RESTORE_ALREADY_IN_PROGRESS, (secondRestore as RestorePreparationResult.Failure).reason)

                // Concurrent backup while restore prepare is active is rejected
                val backupCoordinator = FullBackupCoordinator(
                    context = context,
                    database = bundle.liveDb,
                    sessionStore = bundle.sessionStore,
                    databaseOperationCoordinator = bundle.dbCoord,
                    attachmentOperationCoordinator = bundle.attCoord,
                    attachmentStorageManager = bundle.liveStorageManager,
                    jobLedgerStore = BackupJobLedgerStore(
                        bundle.liveDb,
                        bundle.dbCoord,
                        PreferenceDataStoreFactory.create(produceFile = { File(bundle.workDir, "bkp_guard.preferences_pb") })
                    ),
                    isRestoreBlockingProvider = {
                        bundle.coordinator.progress.value.isInProgress || bundle.activationManager.hasPendingJournal()
                    }
                )
                val concurrentBackup = backupCoordinator.createAndExportFullBackup(
                    passwordChars = TEST_PASSWORD.toCharArray(),
                    targetUri = Uri.parse("content://guard/backup.zmbk"),
                    kdfParameters = fastKdf
                )
                assertTrue(concurrentBackup is BackupExecutionResult.Failure)
                assertEquals(BackupFailureReason.DATABASE_MAINTENANCE_BUSY, (concurrentBackup as BackupExecutionResult.Failure).reason)

                allowResume.complete(Unit)
                val ready = firstJob.await() as RestorePreparationResult.ReadyForConfirmation
                val confirmed = bundle.coordinator.confirmAndScheduleRestore(ready.summary.restoreId)
                assertTrue(confirmed is RestoreConfirmationResult.ScheduledAwaitingRestart)

                // Second prepare while journal is already pending is rejected
                val duplicateSchedulePrep = bundle.coordinator.prepareRestoreFromUri(Uri.fromFile(bundle.archiveFile), TEST_PASSWORD.toCharArray())
                assertTrue(duplicateSchedulePrep is RestorePreparationResult.Failure)
                assertEquals(
                    RestoreFailureReason.RESTORE_ALREADY_IN_PROGRESS,
                    (duplicateSchedulePrep as RestorePreparationResult.Failure).reason
                )

                // Part B: OnboardingViewModel warm relaunch PendingRestoreRestart gate blocks DB open
                var checkStartupCalls = 0
                val fakeOnboardingRepo = object : OnboardingRepository {
                    override suspend fun checkStartupStatus(): StartupSetupStatus {
                        checkStartupCalls++
                        return StartupSetupStatus.NeedsFullSetup
                    }
                    override suspend fun submitInitialSetup(input: InitialSetupInput): InitialSetupResult =
                        error("unused")
                    override suspend fun completeOwnerSetupForExistingBusiness(
                        input: CompleteOwnerSetupInput
                    ): InitialSetupResult = error("unused")
                    override suspend fun verifyActiveOwnerPin(pin: String): OwnerPinAuthResult =
                        error("unused")
                }
                val onboardingVm = OnboardingViewModel(
                    onboardingRepository = fakeOnboardingRepo,
                    autoLoad = false,
                    pendingRestoreJournalProvider = { bundle.activationManager.journalStore.readJournalOrNull() },
                    cancelScheduledRestoreProvider = { bundle.coordinator.cancelScheduledActivationBeforeRestart() }
                )
                runBlockingOnMainAndIdle(onboardingVm)
                assertEquals(0, checkStartupCalls)
                assertTrue(onboardingVm.startupState.value is StartupUiState.PendingRestoreRestart)

                // Part C: UI & ViewModel test for summary-only-after-auth, destructive confirmation, awaiting restart, and outcome banner
                verifyRestoreUiAndViewModel()
            }
        }

    private fun runBlockingOnMainAndIdle(vm: OnboardingViewModel) = runTest(testDispatcher) {
        vm.loadStartupStatus()
        advanceUntilIdle()
    }

    private fun verifyRestoreUiAndViewModel() {
        val ownerUser = User(
            id = "owner-ui",
            businessId = "biz-ui",
            displayName = "Ibu Zamira",
            phone = "08123",
            role = UserRole.OWNER,
            status = UserStatus.ACTIVE,
            createdAt = 1000L,
            lastLoginAt = 1000L,
            mustChangePin = false
        )
        val employeeUser = ownerUser.copy(id = "emp-ui", role = UserRole.EMPLOYEE, displayName = "Kasir")
        val preview = RestoreSummaryPreview(
            restoreId = "rst-ui-1",
            backupId = "bkp-ui-1",
            createdAtUtcMillis = 1_767_225_600_000L,
            appVersionName = "1.0.0",
            sourceSchemaVersion = 14,
            targetSchemaVersion = 15,
            attachmentCount = 3,
            totalAttachmentBytes = 4096L,
            databaseSizeBytes = 65536L,
            businessId = "biz-ui",
            businessName = "Zamira Preview"
        )
        val fakeOutcome = PostStartupRestoreOutcome(
            restoreId = "rst-ui-0",
            backupId = "bkp-ui-0",
            status = PostStartupRestoreOutcomeStatus.SUCCEEDED,
            businessName = "Zamira Preview",
            sourceSchemaVersion = 14,
            targetSchemaVersion = 15,
            attachmentCount = 3,
            backupCreatedAtUtcMillis = 1_767_225_600_000L,
            completedAtUtcMillis = 1_767_226_000_000L,
            message = "Pemulihan berhasil."
        )

        var dismissedOutcome = false
        val fakeRestoreRepo = object : RestoreRepository {
            override val progress = MutableStateFlow(RestoreProgress())
            override val preparedSummary = MutableStateFlow<RestoreSummaryPreview?>(null)
            override val hasPendingActivation = MutableStateFlow(false)
            override val postStartupOutcome = MutableStateFlow<PostStartupRestoreOutcome?>(fakeOutcome)
            override suspend fun prepareRestoreFromUri(
                archiveUri: Uri,
                passwordChars: CharArray,
                businessIdentityValidationMode: BusinessIdentityValidationMode
            ): RestorePreparationResult {
                preparedSummary.value = preview
                return RestorePreparationResult.ReadyForConfirmation(preview)
            }
            override suspend fun confirmAndScheduleRestore(restoreId: String): RestoreConfirmationResult {
                preparedSummary.value = null
                hasPendingActivation.value = true
                return RestoreConfirmationResult.ScheduledAwaitingRestart(restoreId, preview.backupId, preview)
            }
            override suspend fun cancelPreparedRestore() {
                preparedSummary.value = null
            }
            override suspend fun cancelScheduledActivationBeforeRestart(): Boolean {
                hasPendingActivation.value = false
                return true
            }
            override fun refreshStateFromWorkspace() {}
            override fun dismissPostStartupOutcome() {
                dismissedOutcome = true
                postStartupOutcome.value = null
            }
        }

        val vm = BackupViewModel(
            fullBackupRepositoryProvider = { null },
            restoreRepositoryProvider = { fakeRestoreRepo }
        )
        vm.openScreen(ownerUser)
        vm.onRestorePasswordChanged("PassRestore123")
        assertTrue(vm.validateReadyForRestoreSafPicker(ownerUser))
        vm.onSafRestoreUriResult(Uri.parse("content://doc/restore.zmbk"), ownerUser)
        Shadows.shadowOf(Looper.getMainLooper()).idle()
        testDispatcher.scheduler.advanceUntilIdle()
        assertEquals("", vm.uiState.value.restoreState.passwordInput)
        assertEquals(preview, vm.uiState.value.restoreState.preparedSummary)

        // Employee cannot see restore section
        val empTree = renderBackupScreen(employeeUser, BackupUiState(isOpen = true))
        assertFalse(empTree.tags.contains("restore_section_card"))

        // Summary preview + destructive confirmation warning shown ONLY when preparedSummary != null
        val previewTree = renderBackupScreen(
            ownerUser,
            BackupUiState(
                isOpen = true,
                restoreState = RestoreUiState(
                    preparedSummary = preview,
                    postStartupOutcome = fakeOutcome
                )
            )
        )
        assertTrue(previewTree.tags.contains("restore_summary_card"))
        assertTrue(previewTree.tags.contains("restore_destructive_warning_banner"))
        assertTrue(previewTree.tags.contains("restore_confirm_replace_button"))
        assertTrue(previewTree.tags.contains("restore_post_startup_banner"))
        assertTrue(previewTree.texts.any { it.contains("Zamira Preview") })

        // Confirm schedules restart card
        vm.confirmScheduledRestore(ownerUser)
        Shadows.shadowOf(Looper.getMainLooper()).idle()
        testDispatcher.scheduler.advanceUntilIdle()
        assertTrue(vm.uiState.value.restoreState.hasPendingActivation)

        val restartTree = renderBackupScreen(
            ownerUser,
            BackupUiState(isOpen = true, restoreState = RestoreUiState(hasPendingActivation = true))
        )
        assertTrue(restartTree.tags.contains("restore_awaiting_restart_card"))
        assertTrue(restartTree.tags.contains("restore_close_app_button"))

        // Standalone PendingRestoreRestartScreen renders blocking close & cancel controls
        val pendingJournal = RestoreActivationJournal(
            restoreId = "rst-ui-1",
            backupId = "bkp-ui-1",
            state = RestoreActivationState.STAGED_AWAITING_COLD_START,
            businessId = "biz-ui",
            businessName = "Zamira Preview",
            backupCreatedAtUtcMillis = 1_767_225_600_000L,
            appVersionName = "1.0.0",
            sourceSchemaVersion = 14,
            targetSchemaVersion = 15,
            attachmentCount = 3,
            stagedDatabaseRelativePath = "candidates/rst-ui-1/staged_database.sqlite",
            stagedAttachmentsRelativePath = "candidates/rst-ui-1/staged_attachments",
            rollbackRelativePath = "rollback/rst-ui-1",
            scheduledAtUtcMillis = 1000L,
            updatedAtUtcMillis = 1000L
        )
        val blockingTree = renderPendingRestartScreen(pendingJournal)
        assertTrue(blockingTree.tags.contains("pending_restore_restart_screen"))
        assertTrue(blockingTree.tags.contains("pending_restore_close_app_button"))
        assertTrue(blockingTree.tags.contains("pending_restore_cancel_button"))

        vm.dismissPostStartupRestoreOutcome()
        assertTrue(dismissedOutcome)
    }

    // -------------------------------------------------------------------------
    // Helpers
    // -------------------------------------------------------------------------

    private data class ScheduledPairBundle(
        val workDir: File,
        val activeDbFile: File,
        val liveDb: AppDatabase,
        val activeAttDir: File,
        val liveStorageManager: AttachmentStorageManager,
        val workspaceDir: File,
        val dbCoord: DatabaseOperationCoordinator,
        val attCoord: AttachmentOperationCoordinator,
        val sessionStore: ProcessAuthSessionStore,
        val activationManager: ColdStartRestoreActivationManager,
        val coordinator: RestoreCoordinator,
        val archiveFile: File,
        val businessId: String,
        val ownerId: String,
        val empId: String,
        val devId: String,
        val empDevId: String,
        val ownerSessId: String,
        val empSessId: String,
        val originalAttPath: String,
        val restoredAttPath: String
    )

    private suspend fun prepareScheduledPair(
        prefix: String,
        scheduleAfterPrepare: Boolean = true,
        afterStreamCopyHook: (suspend () -> Unit)? = null
    ): ScheduledPairBundle {
        val workDir = createWorkDir(prefix)
        val activeDbFile = File(workDir, AppDatabase.DATABASE_NAME)
        val activeAttDir = File(workDir, "zamira_attachments").apply { mkdirs() }
        val workspaceDir = File(workDir, PendingRestoreJournalStore.DEFAULT_WORKSPACE_DIR_NAME)
        val now = 1_767_225_600_000L

        val bizId = "biz-pair-1"
        val ownerId = "owner-pair-1"
        val empId = "emp-pair-1"
        val devId = "dev-pair-1"
        val empDevId = "dev-emp-pair-1"
        val ownerSessId = "sess-owner-1"
        val empSessId = "sess-emp-1"

        // 1. Seed source business data and export real archive with 1 attachment
        val srcDir = File(workDir, "src").apply { mkdirs() }
        val srcDbFile = File(srcDir, "source.db")
        val srcDb = openReadOnlyOrWritableRoom(srcDbFile)
        val srcAttDir = File(srcDir, "src_att")
        val srcStorage = AttachmentStorageManager(managedRootDir = srcAttDir, stagingRootDir = File(srcDir, "src_att_stg"))
        val srcSessionStore = ProcessAuthSessionStore()
        seedBaseOwner(srcDb, srcSessionStore, bizId, ownerId, "Zamira Restored Source", now)
        val restoredCopied = srcStorage.copyFromStream(
            businessId = bizId,
            attachmentId = "att-restored-1",
            rawFileName = "restored.jpg",
            openInputStream = { ByteArrayInputStream("RESTORED-PROOF-BYTES".toByteArray()) }
        ) as StagedAttachmentCopyOutcome.Success
        srcDb.attachmentDao().insertSync(
            AttachmentRepositoryWriteAccess,
            AttachmentEntity(
                id = "att-restored-1",
                businessId = bizId,
                fileName = "restored.jpg",
                mimeType = "image/jpeg",
                fileSizeBytes = restoredCopied.fileSizeBytes,
                storagePath = restoredCopied.normalizedStoragePath,
                checksumSha256 = restoredCopied.checksumSha256,
                attachmentType = AttachmentType.PAYMENT_PROOF.name,
                status = AttachmentStatus.ACTIVE.name,
                createdByUserId = ownerId,
                createdAt = now
            )
        )
        val archiveFile = File(srcDir, "backup_source.zmbk")
        val srcDbCoord = DatabaseOperationCoordinator(isMainThread = { false })
        val srcAttCoord = AttachmentOperationCoordinator()
        val srcLedger = BackupJobLedgerStore(
            srcDb,
            srcDbCoord,
            PreferenceDataStoreFactory.create(produceFile = { File(srcDir, "src_bkp.preferences_pb") })
        )
        val srcExporter = SafBackupExporter(
            contentResolver = context.contentResolver,
            appContext = context,
            openOutputStream = { _, _ -> FileOutputStream(archiveFile) },
            openInputStream = { _, _ -> FileInputStream(archiveFile) }
        )
        val bkpRes = FullBackupCoordinator(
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
        assertTrue(bkpRes is BackupExecutionResult.Success)
        srcDb.close()
        openDatabases.remove(srcDb)

        // 2. Seed live original DB + original attachment
        val liveDb = openReadOnlyOrWritableRoom(activeDbFile)
        val sessionStore = ProcessAuthSessionStore()
        seedBaseOwner(liveDb, sessionStore, bizId, ownerId, "Zamira Original Active", now + 200L, devId, ownerSessId)
        liveDb.userDao().insert(
            UserEntity(
                id = empId,
                businessId = bizId,
                displayName = "Kasir",
                phone = "0811",
                role = UserRole.EMPLOYEE.name,
                pinHash = "h",
                pinSalt = "s",
                status = UserStatus.ACTIVE.name,
                createdAt = now,
                lastLoginAt = now,
                mustChangePin = 0
            )
        )
        liveDb.registeredDeviceDao().insertSync(
            RegisteredDeviceEntity(
                id = empDevId,
                businessId = bizId,
                deviceName = "HP Kasir",
                deviceType = DeviceType.PHONE.name,
                appInstallationId = UUID.randomUUID().toString(),
                centralDeviceId = null,
                isPrimary = 0,
                status = DeviceStatus.ACTIVE.name,
                registeredAt = now,
                lastSeenAt = now
            )
        )
        liveDb.userSessionDao().insertSync(
            UserSessionEntity(
                id = empSessId,
                businessId = bizId,
                userId = empId,
                deviceId = empDevId,
                startedAt = now,
                lastActivityAt = now,
                lockedAt = null,
                endedAt = null,
                status = UserSessionStatus.ACTIVE.name
            )
        )
        val liveStorageManager = AttachmentStorageManager(managedRootDir = activeAttDir, stagingRootDir = File(workDir, "live_att_stg"))
        val origCopied = liveStorageManager.copyFromStream(
            businessId = bizId,
            attachmentId = "att-orig-1",
            rawFileName = "orig.jpg",
            openInputStream = { ByteArrayInputStream("ORIGINAL-PROOF-BYTES".toByteArray()) }
        ) as StagedAttachmentCopyOutcome.Success
        liveDb.attachmentDao().insertSync(
            AttachmentRepositoryWriteAccess,
            AttachmentEntity(
                id = "att-orig-1",
                businessId = bizId,
                fileName = "orig.jpg",
                mimeType = "image/jpeg",
                fileSizeBytes = origCopied.fileSizeBytes,
                storagePath = origCopied.normalizedStoragePath,
                checksumSha256 = origCopied.checksumSha256,
                attachmentType = AttachmentType.PAYMENT_PROOF.name,
                status = AttachmentStatus.ACTIVE.name,
                createdByUserId = ownerId,
                createdAt = now
            )
        )

        val dbCoord = DatabaseOperationCoordinator(isMainThread = { false })
        val attCoord = AttachmentOperationCoordinator()
        val activationManager = ColdStartRestoreActivationManager(
            context = context,
            activeDbFileProvider = { activeDbFile },
            activeAttachmentsDirProvider = { activeAttDir },
            workspaceDirProvider = { workspaceDir }
        )
        val restoreCoord = RestoreCoordinator(
            context = context,
            database = liveDb,
            sessionStore = sessionStore,
            databaseOperationCoordinator = dbCoord,
            attachmentOperationCoordinator = attCoord,
            activationManager = activationManager,
            afterStreamCopyHook = afterStreamCopyHook
        )

        if (scheduleAfterPrepare) {
            val prep = restoreCoord.prepareRestoreFromUri(
                archiveUri = Uri.fromFile(archiveFile),
                passwordChars = TEST_PASSWORD.toCharArray()
            ) as RestorePreparationResult.ReadyForConfirmation
            val confirm = restoreCoord.confirmAndScheduleRestore(prep.summary.restoreId)
            assertTrue(confirm is RestoreConfirmationResult.ScheduledAwaitingRestart)
            liveDb.close()
            openDatabases.remove(liveDb)
        }

        return ScheduledPairBundle(
            workDir = workDir,
            activeDbFile = activeDbFile,
            liveDb = liveDb,
            activeAttDir = activeAttDir,
            liveStorageManager = liveStorageManager,
            workspaceDir = workspaceDir,
            dbCoord = dbCoord,
            attCoord = attCoord,
            sessionStore = sessionStore,
            activationManager = activationManager,
            coordinator = restoreCoord,
            archiveFile = archiveFile,
            businessId = bizId,
            ownerId = ownerId,
            empId = empId,
            devId = devId,
            empDevId = empDevId,
            ownerSessId = ownerSessId,
            empSessId = empSessId,
            originalAttPath = origCopied.normalizedStoragePath,
            restoredAttPath = restoredCopied.normalizedStoragePath
        )
    }

    private suspend fun assertOriginalDataIntact(bundle: ScheduledPairBundle) {
        val db = openReadOnlyOrWritableRoom(bundle.activeDbFile)
        assertEquals("Zamira Original Active", db.businessDao().getBusinessByIdSync(bundle.businessId)?.businessName)
        val origFile = File(bundle.activeAttDir, bundle.originalAttPath)
        assertTrue("Original attachment file must be restored", origFile.isFile)
        assertEquals("ORIGINAL-PROOF-BYTES", origFile.readText())
        assertFalse(
            "Restored-only attachment must not remain active after rollback",
            File(bundle.activeAttDir, bundle.restoredAttPath).exists()
        )
        db.close()
        openDatabases.remove(db)
    }

    private suspend fun seedBaseOwner(
        db: AppDatabase,
        sessionStore: ProcessAuthSessionStore,
        bizId: String,
        ownerId: String,
        businessName: String,
        now: Long,
        devId: String = "dev-${UUID.randomUUID()}",
        sessId: String = "sess-${UUID.randomUUID()}"
    ) {
        val hash = PinHasher.createForTesting(defaultIterations = 10_000, minAllowedIterations = 10_000).hashPin("123456")
        db.businessDao().insert(
            BusinessEntity(
                id = bizId,
                centralBusinessId = null,
                businessName = businessName,
                ownerName = "Pemilik",
                ownerPhone = "0812345",
                businessAddress = "Jl. Zamira",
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
                phone = "0812345",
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
                id = devId,
                businessId = bizId,
                deviceName = "HP Utama",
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
        sessionStore.markAuthenticated(bizId, ownerId, UserRole.OWNER, sessId, devId)
    }

    private suspend fun seedRichBusinessGraph(
        db: AppDatabase,
        sessionStore: ProcessAuthSessionStore,
        storageManager: AttachmentStorageManager,
        now: Long,
        validSha: String,
        bizId: String,
        ownerId: String,
        devId: String,
        sessId: String,
        custId: String,
        catId: String,
        svcId: String,
        wfId: String,
        stageId: String,
        orderId: String,
        orderItemId: String,
        oipsId: String,
        accId: String,
        pmId: String,
        stlId: String,
        payId: String,
        ftId: String,
        atId: String,
        seqId: String,
        auditId: String,
        attId: String
    ) {
        seedBaseOwner(db, sessionStore, bizId, ownerId, "Zamira Rich E2E", now, devId, sessId)
        val sqlite = db.openHelper.writableDatabase
        sqlite.execSQL(
            """
            INSERT INTO customers (
                id, business_id, customer_number, name, normalized_name, phone, normalized_phone,
                address, notes, status, credit_limit_amount, created_at, updated_at
            ) VALUES (?, ?, 'PEL-001', 'Customer E2E', 'customer e2e', '08123', '08123', NULL, NULL, 'ACTIVE', 0, ?, ?)
            """.trimIndent(),
            arrayOf<Any?>(custId, bizId, now, now)
        )
        sqlite.execSQL(
            """
            INSERT INTO service_categories (
                id, business_id, name, code, description, sort_order, status, created_at, updated_at
            ) VALUES (?, ?, 'Kiloan', 'KILOAN', NULL, 1, 'ACTIVE', ?, ?)
            """.trimIndent(),
            arrayOf<Any?>(catId, bizId, now, now)
        )
        sqlite.execSQL(
            """
            INSERT INTO services (
                id, business_id, category_id, service_code, name, unit_code, pricing_mode,
                base_price, estimated_duration_minutes, description, status, created_at, updated_at
            ) VALUES (?, ?, ?, 'CK', 'Cuci Komplit', 'KG', 'PER_WEIGHT', 15000, 1440, NULL, 'ACTIVE', ?, ?)
            """.trimIndent(),
            arrayOf<Any?>(svcId, bizId, catId, now, now)
        )
        sqlite.execSQL(
            """
            INSERT INTO production_workflows (
                id, business_id, name, workflow_type, description, is_default, status, version_number, created_at, updated_at
            ) VALUES (?, ?, 'Standar Laundry', 'SIMPLE', NULL, 1, 'ACTIVE', 1, ?, ?)
            """.trimIndent(),
            arrayOf<Any?>(wfId, bizId, now, now)
        )
        sqlite.execSQL(
            """
            INSERT INTO production_stages (
                id, business_id, workflow_id, stage_code, stage_name, sequence_number, is_required, is_active, created_at
            ) VALUES (?, ?, ?, 'WASH', 'Cuci', 1, 1, 1, ?)
            """.trimIndent(),
            arrayOf<Any?>(stageId, bizId, wfId, now)
        )
        sqlite.execSQL(
            """
            INSERT INTO orders (
                id, business_id, customer_id, order_number, idempotency_key, payload_hash,
                order_status, payment_status, subtotal, discount_total, additional_fee_total, grand_total,
                estimated_completion_at, actual_completed_at, handed_over_at, notes,
                created_by_user_id, created_at, updated_at
            ) VALUES (?, ?, ?, 'ORD-2026-001', 'idem-ord-1', ?, ?, 'PAID', 45000, 0, 0, 45000, NULL, NULL, NULL, NULL, ?, ?, ?)
            """.trimIndent(),
            arrayOf<Any?>(orderId, bizId, custId, validSha, OrderStatus.RECEIVED.name, ownerId, now, now)
        )
        sqlite.execSQL(
            """
            INSERT INTO order_items (
                id, business_id, order_id, service_id, service_name_snapshot, service_code_snapshot, unit_code_snapshot,
                variant_id, variant_name_snapshot, quantity, actual_weight_grams, billable_weight_grams,
                unit_price, base_price_snapshot, pricing_formula_snapshot, line_subtotal, line_discount,
                line_additional_fee, line_total, created_at
            ) VALUES (?, ?, ?, ?, 'Cuci Komplit', 'CK', 'KG', NULL, NULL, 3, 3000, 3000, 15000, 15000, '3kg*15000', 45000, 0, 0, 45000, ?)
            """.trimIndent(),
            arrayOf<Any?>(orderItemId, bizId, orderId, svcId, now)
        )
        sqlite.execSQL(
            """
            INSERT INTO order_item_production_stages (
                id, business_id, order_id, order_item_id, production_stage_id, workflow_id, workflow_version,
                stage_code_snapshot, stage_name_snapshot, sequence_number, is_required_snapshot,
                status, started_at, completed_at, updated_at
            ) VALUES (?, ?, ?, ?, ?, ?, 1, 'WASH', 'Cuci', 1, 1, 'COMPLETED', ?, ?, ?)
            """.trimIndent(),
            arrayOf<Any?>(oipsId, bizId, orderId, orderItemId, stageId, wfId, now, now + 100L, now + 100L)
        )
        sqlite.execSQL(
            """
            INSERT INTO financial_accounts (
                id, business_id, account_code, account_name, account_type, provider_name,
                account_number_masked, opening_balance, is_default, status, created_at, updated_at
            ) VALUES (?, ?, 'CASH', 'Kas Utama', 'CASH', NULL, NULL, 50000, 1, 'ACTIVE', ?, ?)
            """.trimIndent(),
            arrayOf<Any?>(accId, bizId, now, now)
        )
        sqlite.execSQL(
            """
            INSERT INTO payment_methods (
                id, business_id, method_code, method_name, method_type, requires_manual_confirmation,
                default_account_id, status, created_at, updated_at
            ) VALUES (?, ?, 'CASH', 'Tunai', 'CASH', 0, ?, 'ACTIVE', ?, ?)
            """.trimIndent(),
            arrayOf<Any?>(pmId, bizId, accId, now, now)
        )
        sqlite.execSQL(
            """
            INSERT INTO payment_settlements (
                id, business_id, settlement_number, idempotency_key, payload_hash,
                settlement_status, created_by_user_id, completed_by_user_id, completed_at, notes, created_at
            ) VALUES (?, ?, 'STL-001', 'idem-stl-1', ?, 'OPEN', ?, NULL, NULL, NULL, ?)
            """.trimIndent(),
            arrayOf<Any?>(stlId, bizId, validSha, ownerId, now)
        )
        sqlite.execSQL(
            """
            INSERT INTO payments (
                id, business_id, payment_number, idempotency_key, payload_hash, settlement_id,
                payer_customer_id, payment_method_id, financial_account_id, payer_name, payer_type,
                received_amount, change_amount, net_received_amount, payment_status, reference_number,
                confirmed_by_user_id, confirmed_at, received_by_user_id, received_at, notes
            ) VALUES (?, ?, 'PAY-001', 'idem-pay-1', ?, ?, ?, ?, ?, 'Customer E2E', 'CUSTOMER', 45000, 0, 45000, 'PENDING', NULL, NULL, NULL, ?, ?, NULL)
            """.trimIndent(),
            arrayOf<Any?>(payId, bizId, validSha, stlId, custId, pmId, accId, ownerId, now)
        )
        sqlite.execSQL(
            """
            INSERT INTO financial_transactions (
                id, business_id, transaction_type, payment_id, expense_payment_allocation_id,
                refund_id, supplier_payment_id, account_transfer_id, account_adjustment_id,
                owner_funding_transaction_id, amount, direction, status, idempotency_key, created_at
            ) VALUES (?, ?, 'PAYMENT', ?, NULL, NULL, NULL, NULL, NULL, NULL, 45000, 'IN', 'POSTED', 'idem-ft-1', ?)
            """.trimIndent(),
            arrayOf<Any?>(ftId, bizId, payId, now)
        )
        sqlite.execSQL(
            """
            INSERT INTO account_transactions (
                id, business_id, financial_transaction_id, financial_account_id,
                direction, amount, balance_after, created_at
            ) VALUES (?, ?, ?, ?, 'IN', 45000, 95000, ?)
            """.trimIndent(),
            arrayOf<Any?>(atId, bizId, ftId, accId, now)
        )
        sqlite.execSQL(
            """
            UPDATE payments SET payment_status = 'CONFIRMED', confirmed_by_user_id = ?, confirmed_at = ? WHERE id = ?
            """.trimIndent(),
            arrayOf<Any?>(ownerId, now, payId)
        )
        sqlite.execSQL(
            """
            INSERT INTO document_number_sequences (
                id, business_id, document_type, period_key, prefix, next_number, padding_length, reset_policy, updated_at
            ) VALUES (?, ?, 'ORDER', '2026-01', 'ORD', 42, 3, 'MONTHLY', ?)
            """.trimIndent(),
            arrayOf<Any?>(seqId, bizId, now)
        )
        sqlite.execSQL(
            """
            INSERT INTO audit_logs (
                id, business_id, actor_user_id, actor_type, action, entity_type, entity_id,
                before_data, after_data, reason, device_id, correlation_id, created_at
            ) VALUES (?, ?, ?, 'USER', 'ORDER_CREATED', 'ORDER', ?, NULL, '{"orderNumber":"ORD-2026-001"}', NULL, ?, 'corr-1', ?)
            """.trimIndent(),
            arrayOf<Any?>(auditId, bizId, ownerId, orderId, devId, now)
        )

        val copied = storageManager.copyFromStream(
            businessId = bizId,
            attachmentId = attId,
            rawFileName = "nota_e2e.jpg",
            openInputStream = { ByteArrayInputStream("E2E-ATTACHMENT-CONTENT".toByteArray()) }
        ) as StagedAttachmentCopyOutcome.Success
        db.attachmentDao().insertSync(
            AttachmentRepositoryWriteAccess,
            AttachmentEntity(
                id = attId,
                businessId = bizId,
                fileName = "nota_e2e.jpg",
                mimeType = "image/jpeg",
                fileSizeBytes = copied.fileSizeBytes,
                storagePath = copied.normalizedStoragePath,
                checksumSha256 = copied.checksumSha256,
                attachmentType = AttachmentType.PAYMENT_PROOF.name,
                status = AttachmentStatus.ACTIVE.name,
                createdByUserId = ownerId,
                createdAt = now
            )
        )
    }

    private fun querySingleString(db: SupportSQLiteDatabase, sql: String, arg: String): String =
        db.query(sql, arrayOf(arg)).use { c ->
            assertTrue(c.moveToFirst())
            c.getString(0)
        }

    private fun querySingleLong(db: SupportSQLiteDatabase, sql: String, arg: String): Long =
        db.query(sql, arrayOf(arg)).use { c ->
            assertTrue(c.moveToFirst())
            c.getLong(0)
        }

    private fun openReadOnlyOrWritableRoom(dbFile: File): AppDatabase {
        return Room.databaseBuilder(context, AppDatabase::class.java, dbFile.absolutePath)
            .addMigrations(*AppDatabase.ALL_MIGRATIONS)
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

    private data class RenderedTree(
        val tags: Set<String>,
        val texts: Set<String>
    )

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

    private fun renderPendingRestartScreen(journal: RestoreActivationJournal): RenderedTree {
        val controller = Robolectric.buildActivity(ComponentActivity::class.java).setup()
        var composeView: ComposeView? = null
        try {
            val activity = controller.get()
            val view = ComposeView(activity)
            composeView = view
            view.setContent {
                LaundryManagementTheme {
                    PendingRestoreRestartScreen(
                        journal = journal,
                        isCancelling = false,
                        errorMessage = null,
                        onCloseAppForRestart = {},
                        onCancelScheduledRestore = {}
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

    companion object {
        private const val TEST_PASSWORD = "ZamiraRestorePassword123!"
    }
}
