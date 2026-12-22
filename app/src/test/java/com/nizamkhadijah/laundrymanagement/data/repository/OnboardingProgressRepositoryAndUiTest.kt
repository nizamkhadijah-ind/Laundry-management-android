package com.nizamkhadijah.laundrymanagement.data.repository

import android.content.Context
import android.database.sqlite.SQLiteException
import android.os.Looper
import android.view.View
import android.view.ViewGroup
import androidx.activity.ComponentActivity
import androidx.compose.ui.node.RootForTest
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.semantics.SemanticsNode
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.nizamkhadijah.laundrymanagement.data.local.database.AppDatabase
import com.nizamkhadijah.laundrymanagement.data.local.database.DatabaseOperationCoordinator
import com.nizamkhadijah.laundrymanagement.data.local.entity.BusinessEntity
import com.nizamkhadijah.laundrymanagement.data.local.entity.OnboardingProgressEntity
import com.nizamkhadijah.laundrymanagement.data.local.entity.UserEntity
import com.nizamkhadijah.laundrymanagement.domain.model.AuditAction
import com.nizamkhadijah.laundrymanagement.domain.model.AuditEntityType
import com.nizamkhadijah.laundrymanagement.domain.model.DeviceRegistrationResult
import com.nizamkhadijah.laundrymanagement.domain.model.DeviceType
import com.nizamkhadijah.laundrymanagement.domain.model.EmployeeCreationResult
import com.nizamkhadijah.laundrymanagement.domain.model.InitialSetupInput
import com.nizamkhadijah.laundrymanagement.domain.model.InitialSetupResult
import com.nizamkhadijah.laundrymanagement.domain.model.OnboardingProgressListResult
import com.nizamkhadijah.laundrymanagement.domain.model.OnboardingProgressSummary
import com.nizamkhadijah.laundrymanagement.domain.model.OnboardingStepCode
import com.nizamkhadijah.laundrymanagement.domain.model.OnboardingStepMutationResult
import com.nizamkhadijah.laundrymanagement.domain.model.OnboardingStepStatus
import com.nizamkhadijah.laundrymanagement.domain.model.SessionActionResult
import com.nizamkhadijah.laundrymanagement.domain.model.User
import com.nizamkhadijah.laundrymanagement.domain.model.UserRole
import com.nizamkhadijah.laundrymanagement.domain.model.UserStatus
import com.nizamkhadijah.laundrymanagement.domain.security.InMemoryInstallationIdentityStore
import com.nizamkhadijah.laundrymanagement.domain.security.PinHasher
import com.nizamkhadijah.laundrymanagement.domain.security.ProcessAuthSessionStore
import com.nizamkhadijah.laundrymanagement.ui.navigation.LaundryAppShell
import com.nizamkhadijah.laundrymanagement.ui.navigation.MainDestination
import com.nizamkhadijah.laundrymanagement.ui.screens.OnboardingProgressScreen
import com.nizamkhadijah.laundrymanagement.ui.theme.LaundryManagementTheme
import com.nizamkhadijah.laundrymanagement.ui.viewmodel.HomeUiState
import com.nizamkhadijah.laundrymanagement.ui.viewmodel.OnboardingProgressUiState
import com.nizamkhadijah.laundrymanagement.ui.viewmodel.OnboardingProgressViewModel
import com.nizamkhadijah.laundrymanagement.ui.viewmodel.OrderFilter
import java.io.File
import java.util.UUID
import java.util.concurrent.atomic.AtomicLong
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
import kotlinx.coroutines.withContext
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowChoreographer
import org.robolectric.shadows.ShadowDialog
import org.robolectric.shadows.ShadowLog

@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], qualifiers = "w411dp-h2400dp")
class OnboardingProgressRepositoryAndUiTest {

    private val testDispatcher = StandardTestDispatcher()
    private lateinit var context: Context

    @Before
    fun setUp() {
        Dispatchers.setMain(testDispatcher)
        ShadowChoreographer.setPaused(true)
        ShadowChoreographer.setFrameDelay(java.time.Duration.ofMillis(16))
        context = ApplicationProvider.getApplicationContext()
        ShadowLog.clear()
    }

    @After
    fun tearDown() {
        Shadows.shadowOf(Looper.getMainLooper()).idle()
        ShadowChoreographer.reset()
        Dispatchers.resetMain()
    }

    private data class TestEnv(
        val dbFile: File,
        var db: AppDatabase,
        val hasher: PinHasher,
        val sessionStore: ProcessAuthSessionStore,
        val utcClock: AtomicLong,
        var onboardingRepo: OnboardingRepositoryImpl,
        var deviceRepo: DeviceRepositoryImpl,
        var sessionRepo: UserSessionRepositoryImpl,
        var userRepo: UserRepositoryImpl,
        var progressRepo: OnboardingProgressRepositoryImpl
    ) {
        fun reopenDatabase(context: Context) {
            db.close()
            db = Room.databaseBuilder(context, AppDatabase::class.java, dbFile.absolutePath)
                .addMigrations(
                    AppDatabase.MIGRATION_1_2,
                    AppDatabase.MIGRATION_2_3,
                    AppDatabase.MIGRATION_3_4,
                    AppDatabase.MIGRATION_4_5,
                    AppDatabase.MIGRATION_5_6
                )
                .addCallback(AppDatabase.constraintCallback)
                .build()
            val installStore = InMemoryInstallationIdentityStore { "dddddddd-dddd-4ddd-8ddd-dddddddddddd" }
            val timeProvider = { utcClock.getAndIncrement() }
            onboardingRepo = OnboardingRepositoryImpl(db, hasher, Dispatchers.IO, timeProvider, databaseOperationCoordinator = DatabaseOperationCoordinator(isMainThread = { false }))
            deviceRepo = DeviceRepositoryImpl(
                database = db,
                installationIdentityStore = installStore,
                ioDispatcher = Dispatchers.IO,
                utcTimeProvider = timeProvider,
                databaseOperationCoordinator = DatabaseOperationCoordinator(isMainThread = { false })
            )
            sessionRepo = UserSessionRepositoryImpl(db, sessionStore, DatabaseOperationCoordinator(isMainThread = { false }), hasher, Dispatchers.IO, timeProvider)
            userRepo = UserRepositoryImpl(
                userDao = db.userDao(),
                databaseOperationCoordinator = DatabaseOperationCoordinator(isMainThread = { false }),
                pinHasher = hasher,
                ioDispatcher = Dispatchers.IO,
                utcTimeProvider = timeProvider,
                database = db,
                sessionStore = sessionStore
            )
            progressRepo = OnboardingProgressRepositoryImpl(
                database = db,
                sessionStore = sessionStore,
                ioDispatcher = Dispatchers.IO,
                utcTimeProvider = timeProvider,
                databaseOperationCoordinator = DatabaseOperationCoordinator(isMainThread = { false })
            )
        }

        fun closeAndDelete() {
            db.close()
            dbFile.delete()
            File("${dbFile.absolutePath}-wal").delete()
            File("${dbFile.absolutePath}-shm").delete()
        }
    }

    private fun createEnv(): TestEnv {
        val dbFile = File(context.cacheDir, "m1_06_progress_${UUID.randomUUID()}.db")
        val db = Room.databaseBuilder(context, AppDatabase::class.java, dbFile.absolutePath)
            .addMigrations(
                AppDatabase.MIGRATION_1_2,
                AppDatabase.MIGRATION_2_3,
                AppDatabase.MIGRATION_3_4,
                AppDatabase.MIGRATION_4_5,
                AppDatabase.MIGRATION_5_6
            )
            .addCallback(AppDatabase.constraintCallback)
            .build()
        val utcClock = AtomicLong(1_735_689_600_000L)
        val timeProvider = { utcClock.getAndIncrement() }
        val hasher = PinHasher.createForTesting(defaultIterations = 10_000, minAllowedIterations = 10_000)
        val sessionStore = ProcessAuthSessionStore()
        val installStore = InMemoryInstallationIdentityStore { "dddddddd-dddd-4ddd-8ddd-dddddddddddd" }
        val onboardingRepo = OnboardingRepositoryImpl(db, hasher, Dispatchers.IO, timeProvider, databaseOperationCoordinator = DatabaseOperationCoordinator(isMainThread = { false }))
        val deviceRepo = DeviceRepositoryImpl(
            database = db,
            installationIdentityStore = installStore,
            ioDispatcher = Dispatchers.IO,
            utcTimeProvider = timeProvider,
            databaseOperationCoordinator = DatabaseOperationCoordinator(isMainThread = { false })
        )
        val sessionRepo = UserSessionRepositoryImpl(db, sessionStore, DatabaseOperationCoordinator(isMainThread = { false }), hasher, Dispatchers.IO, timeProvider)
        val userRepo = UserRepositoryImpl(
            userDao = db.userDao(),
            databaseOperationCoordinator = DatabaseOperationCoordinator(isMainThread = { false }),
            pinHasher = hasher,
            ioDispatcher = Dispatchers.IO,
            utcTimeProvider = timeProvider,
            database = db,
            sessionStore = sessionStore
        )
        val progressRepo = OnboardingProgressRepositoryImpl(
            database = db,
            sessionStore = sessionStore,
            ioDispatcher = Dispatchers.IO,
            utcTimeProvider = timeProvider,
            databaseOperationCoordinator = DatabaseOperationCoordinator(isMainThread = { false })
        )
        return TestEnv(
            dbFile = dbFile,
            db = db,
            hasher = hasher,
            sessionStore = sessionStore,
            utcClock = utcClock,
            onboardingRepo = onboardingRepo,
            deviceRepo = deviceRepo,
            sessionRepo = sessionRepo,
            userRepo = userRepo,
            progressRepo = progressRepo
        )
    }

    private suspend fun setupActiveOwnerSession(env: TestEnv): Pair<BusinessEntity, UserEntity> {
        val setup = env.onboardingRepo.submitInitialSetup(
            InitialSetupInput(
                businessName = "Zamira Wash",
                ownerName = "Ibu Zamira",
                ownerPhone = "081234567890",
                businessAddress = "Jl. Melati No. 5",
                businessTimezone = "Asia/Jakarta",
                pin = "135790",
                confirmPin = "135790"
            )
        ) as InitialSetupResult.Success

        val deviceResult = env.deviceRepo.ensureCurrentDeviceRegistered(
            businessId = setup.outcome.business.id,
            deviceName = "Tablet Kasir",
            deviceType = DeviceType.TABLET
        ) as DeviceRegistrationResult.Success

        val active = env.sessionRepo.authenticateAndStartSession(
            businessId = setup.outcome.business.id,
            userId = setup.outcome.owner.id,
            deviceId = deviceResult.device.id,
            pin = "135790"
        ) as SessionActionResult.Active

        env.sessionStore.markAuthenticated(
            businessId = setup.outcome.business.id,
            userId = setup.outcome.owner.id,
            role = UserRole.OWNER,
            userSessionId = active.session.id,
            deviceId = deviceResult.device.id
        )

        return withContext(Dispatchers.IO) {
            val businessEntity = env.db.businessDao().getBusinessByIdSync(setup.outcome.business.id)!!
            val ownerEntity = env.db.userDao().getUserByIdSync(setup.outcome.owner.id)!!
            businessEntity to ownerEntity
        }
    }

    @Test
    fun `M1_06_seed idempotency cold start persistence and DEC_121 counts`() = runBlocking {
        val env = createEnv()
        try {
            val (business, owner) = setupActiveOwnerSession(env)

            val firstSeed = env.progressRepo.ensureStepsInitialized() as OnboardingProgressListResult.Success
            assertEquals(7, firstSeed.summary.totalCount)
            assertEquals(0, firstSeed.summary.completedCount)
            assertEquals(0, firstSeed.summary.skippedCount)
            assertEquals(7, firstSeed.summary.notStartedCount)
            assertTrue(firstSeed.summary.steps.all { it.completedAt == null })

            val businessStep = firstSeed.summary.steps.first { it.stepCode == OnboardingStepCode.BUSINESS_PROFILE }
            assertFalse(businessStep.isOptional)
            assertTrue(businessStep.isModuleAvailable)
            assertTrue(businessStep.isConfigurationSatisfied)

            val started = env.progressRepo.startStep(OnboardingStepCode.BUSINESS_PROFILE)
                as OnboardingStepMutationResult.Updated
            assertEquals(OnboardingStepStatus.IN_PROGRESS, started.step.status)
            assertNull(started.step.completedAt)

            val completed = env.progressRepo.completeStep(OnboardingStepCode.BUSINESS_PROFILE)
                as OnboardingStepMutationResult.Updated
            assertEquals(OnboardingStepStatus.COMPLETED, completed.step.status)
            assertNotNull(completed.step.completedAt)

            val skipped = env.progressRepo.skipStep(OnboardingStepCode.SERVICE_SETUP)
                as OnboardingStepMutationResult.Updated
            assertEquals(OnboardingStepStatus.SKIPPED, skipped.step.status)
            assertNotNull(skipped.step.completedAt)

            // Re-seed must be idempotent and NOT overwrite existing progress
            val secondSeed = env.progressRepo.ensureStepsInitialized() as OnboardingProgressListResult.Success
            assertEquals(1, secondSeed.summary.completedCount) // DEC-121: SKIPPED NOT counted as COMPLETED
            assertEquals(1, secondSeed.summary.skippedCount)
            assertEquals(5, secondSeed.summary.notStartedCount)

            // Simulate app restart / cold start by closing and reopening SQLite DB
            env.reopenDatabase(context)
            env.sessionStore.markAuthenticated(businessId = business.id, ownerId = owner.id)

            val afterRestart = env.progressRepo.ensureStepsInitialized() as OnboardingProgressListResult.Success
            assertEquals(1, afterRestart.summary.completedCount)
            assertEquals(1, afterRestart.summary.skippedCount)
            assertEquals(
                OnboardingStepStatus.COMPLETED,
                afterRestart.summary.steps.first { it.stepCode == OnboardingStepCode.BUSINESS_PROFILE }.status
            )
            assertEquals(
                OnboardingStepStatus.SKIPPED,
                afterRestart.summary.steps.first { it.stepCode == OnboardingStepCode.SERVICE_SETUP }.status
            )
        } finally {
            env.closeAndDelete()
        }
    }

    @Test
    fun `M1_06_state machine transitions prerequisite checks and unavailable modules`() = runBlocking {
        val env = createEnv()
        try {
            setupActiveOwnerSession(env)
            env.progressRepo.ensureStepsInitialized()

            // 1. Mandatory BUSINESS_PROFILE cannot be skipped
            assertEquals(
                OnboardingStepMutationResult.StepNotOptional,
                env.progressRepo.skipStep(OnboardingStepCode.BUSINESS_PROFILE)
            )

            // 2. Unimplemented domain modules cannot be completed (no fake/dummy completion)
            for (unavailable in listOf(
                OnboardingStepCode.SERVICE_SETUP,
                OnboardingStepCode.PRODUCTION_SETUP,
                OnboardingStepCode.FINANCE_SETUP,
                OnboardingStepCode.RECEIPT_SETUP,
                OnboardingStepCode.BACKUP_SETUP
            )) {
                assertEquals(
                    OnboardingStepMutationResult.ModuleNotAvailable,
                    env.progressRepo.completeStep(unavailable)
                )
            }

            // 3. STAFF_SETUP cannot be completed when 0 employees exist in DB
            assertEquals(
                OnboardingStepMutationResult.PrerequisitesNotMet,
                env.progressRepo.completeStep(OnboardingStepCode.STAFF_SETUP)
            )

            // Create real employee -> now STAFF_SETUP can transition to COMPLETED
            val empCreated = env.userRepo.createEmployee("Kasir Bela", "081122334455")
            assertTrue(empCreated is EmployeeCreationResult.Created)

            val staffCompleted = env.progressRepo.completeStep(OnboardingStepCode.STAFF_SETUP)
                as OnboardingStepMutationResult.Updated
            assertEquals(OnboardingStepStatus.COMPLETED, staffCompleted.step.status)
            assertNotNull(staffCompleted.step.completedAt)
            assertTrue(staffCompleted.step.isConfigurationSatisfied)

            // 4. COMPLETED is terminal
            assertEquals(
                OnboardingStepMutationResult.InvalidTransition,
                env.progressRepo.startStep(OnboardingStepCode.STAFF_SETUP)
            )
            assertEquals(
                OnboardingStepMutationResult.InvalidTransition,
                env.progressRepo.skipStep(OnboardingStepCode.STAFF_SETUP)
            )
            assertEquals(
                OnboardingStepMutationResult.InvalidTransition,
                env.progressRepo.resumeSkippedStep(OnboardingStepCode.STAFF_SETUP)
            )

            // 5. SKIPPED -> IN_PROGRESS via resumeSkippedStep clears completedAt to NULL
            val skippedFinance = env.progressRepo.skipStep(OnboardingStepCode.FINANCE_SETUP)
                as OnboardingStepMutationResult.Updated
            assertNotNull(skippedFinance.step.completedAt)

            assertEquals(
                OnboardingStepMutationResult.InvalidTransition,
                env.progressRepo.completeStep(OnboardingStepCode.FINANCE_SETUP)
            )

            val resumed = env.progressRepo.resumeSkippedStep(OnboardingStepCode.FINANCE_SETUP)
                as OnboardingStepMutationResult.Updated
            assertEquals(OnboardingStepStatus.IN_PROGRESS, resumed.step.status)
            assertNull(resumed.step.completedAt)

            assertEquals(
                OnboardingStepMutationResult.InvalidTransition,
                env.progressRepo.startStep(OnboardingStepCode.FINANCE_SETUP)
            )
        } finally {
            env.closeAndDelete()
        }
    }

    @Test
    fun `M1_06_DEC_121 database triggers reject invalid completed_at timestamps`() = runBlocking {
        val env = createEnv()
        try {
            val (business, _) = setupActiveOwnerSession(env)
            val now = env.utcClock.get()

            try {
                env.db.onboardingProgressDao().insert(
                    OnboardingProgressEntity(
                        id = UUID.randomUUID().toString(),
                        businessId = business.id,
                        stepCode = OnboardingStepCode.BUSINESS_PROFILE.name,
                        status = OnboardingStepStatus.COMPLETED.name,
                        completedAt = null,
                        updatedAt = now
                    )
                )
                fail("Expected SQLiteException for COMPLETED with NULL completed_at")
            } catch (_: SQLiteException) {
            }

            try {
                env.db.onboardingProgressDao().insert(
                    OnboardingProgressEntity(
                        id = UUID.randomUUID().toString(),
                        businessId = business.id,
                        stepCode = OnboardingStepCode.SERVICE_SETUP.name,
                        status = OnboardingStepStatus.NOT_STARTED.name,
                        completedAt = now,
                        updatedAt = now
                    )
                )
                fail("Expected SQLiteException for NOT_STARTED with non-NULL completed_at")
            } catch (_: SQLiteException) {
            }
        } finally {
            env.closeAndDelete()
        }
    }

    @Test
    fun `M1_06_authorization active owner lease enforcement and audit rollback atomicity`() = runBlocking {
        val env = createEnv()
        try {
            val (business, owner) = setupActiveOwnerSession(env)
            val createdEmp = env.userRepo.createEmployee("Kasir Raka", null) as EmployeeCreationResult.Created
            val employee = createdEmp.outcome.user

            env.sessionStore.clear()
            assertEquals(
                OnboardingProgressListResult.UnauthenticatedSession,
                env.progressRepo.ensureStepsInitialized()
            )
            assertEquals(
                OnboardingStepMutationResult.UnauthenticatedSession,
                env.progressRepo.completeStep(OnboardingStepCode.BUSINESS_PROFILE)
            )

            env.sessionStore.markAuthenticated(businessId = business.id, ownerId = employee.id)
            assertEquals(
                OnboardingProgressListResult.ActorNotActiveOwner,
                env.progressRepo.ensureStepsInitialized()
            )
            assertEquals(
                OnboardingStepMutationResult.ActorNotActiveOwner,
                env.progressRepo.skipStep(OnboardingStepCode.SERVICE_SETUP)
            )
            assertTrue(env.progressRepo.observeProgress(business.id).first().isEmpty())

            env.sessionStore.markAuthenticated(businessId = business.id, ownerId = owner.id)
            val seeded = env.progressRepo.ensureStepsInitialized() as OnboardingProgressListResult.Success
            assertEquals(7, seeded.summary.totalCount)

            val skipped = env.progressRepo.skipStep(OnboardingStepCode.BACKUP_SETUP)
                as OnboardingStepMutationResult.Updated
            assertEquals(OnboardingStepStatus.SKIPPED, skipped.step.status)

            val skipAudit = env.db.auditLogDao().getByBusinessId(business.id)
                .firstOrNull { it.action == AuditAction.ONBOARDING_STEP_SKIPPED }
            assertNotNull(skipAudit)
            assertEquals(AuditEntityType.ONBOARDING_PROGRESS, skipAudit!!.entityType)
            assertEquals(skipped.step.id, skipAudit.entityId)
            assertFalse(skipAudit.afterData!!.contains("pin"))
            assertFalse(skipAudit.afterData!!.contains("135790"))

            withContext(Dispatchers.IO) {
                env.db.openHelper.writableDatabase.execSQL(
                    """
                    CREATE TRIGGER test_abort_audit_onboarding
                    BEFORE INSERT ON audit_logs
                    WHEN NEW.action = '${AuditAction.ONBOARDING_STEP_COMPLETED}'
                    BEGIN
                        SELECT RAISE(ABORT, 'simulated_audit_failure');
                    END;
                    """.trimIndent()
                )
            }

            val failedComplete = env.progressRepo.completeStep(OnboardingStepCode.BUSINESS_PROFILE)
            assertTrue(failedComplete is OnboardingStepMutationResult.DatabaseError)

            val stepAfterRollback = withContext(Dispatchers.IO) {
                env.db.onboardingProgressDao()
                    .getByBusinessAndStepSync(business.id, OnboardingStepCode.BUSINESS_PROFILE.name)!!
            }
            assertEquals(OnboardingStepStatus.NOT_STARTED.name, stepAfterRollback.status)
            assertNull(stepAfterRollback.completedAt)
        } finally {
            env.closeAndDelete()
        }
    }

    @Test
    fun `M1_06_viewmodel and compose UI cover 4 statuses skip dialog retry and owner entries`() = runTest {
        val env = createEnv()
        try {
            val (business, owner) = setupActiveOwnerSession(env)
            val vm = OnboardingProgressViewModel(env.progressRepo)
            val ownerDomain = User(
                id = owner.id,
                businessId = business.id,
                displayName = owner.displayName,
                phone = owner.phone,
                role = UserRole.OWNER,
                status = UserStatus.ACTIVE,
                createdAt = owner.createdAt,
                lastLoginAt = owner.lastLoginAt,
                mustChangePin = false
            )

            val ownerHomeTree = renderShellTags(MainDestination.BERANDA, ownerDomain, business.businessName)
            assertTrue(ownerHomeTree.contains("home_open_onboarding_progress_button"))
            val ownerMoreTree = renderShellTags(MainDestination.LAINNYA, ownerDomain, business.businessName)
            assertTrue(ownerMoreTree.contains("more_onboarding_progress_button"))

            val empDomain = ownerDomain.copy(id = "emp-id", role = UserRole.EMPLOYEE, displayName = "Kasir")
            assertFalse(renderShellTags(MainDestination.BERANDA, empDomain, business.businessName).contains("home_open_onboarding_progress_button"))
            assertFalse(renderShellTags(MainDestination.LAINNYA, empDomain, business.businessName).contains("more_onboarding_progress_button"))
            vm.openProgress(empDomain)
            assertFalse(vm.uiState.value.isOpen)

            vm.openProgress(ownerDomain)
            awaitCondition { vm.uiState.value.summary?.totalCount == 7 && !vm.uiState.value.isLoading }

            vm.startStep(OnboardingStepCode.SERVICE_SETUP)
            awaitCondition {
                vm.uiState.value.summary?.steps?.first {
                    it.stepCode == OnboardingStepCode.SERVICE_SETUP
                }?.status == OnboardingStepStatus.IN_PROGRESS
            }

            vm.completeStep(OnboardingStepCode.BUSINESS_PROFILE)
            awaitCondition {
                vm.uiState.value.summary?.steps?.first {
                    it.stepCode == OnboardingStepCode.BUSINESS_PROFILE
                }?.status == OnboardingStepStatus.COMPLETED
            }

            vm.requestSkipStep(OnboardingStepCode.PRODUCTION_SETUP)
            assertEquals(OnboardingStepCode.PRODUCTION_SETUP, vm.uiState.value.pendingSkipStep)

            val dialogTree = renderOnboardingScreen(ownerDomain, vm.uiState.value)
            assertTrue(dialogTree.tags.contains("onboarding_skip_dialog"))
            assertTrue(dialogTree.tags.contains("onboarding_skip_confirm_button"))
            assertTrue(dialogTree.tags.contains("onboarding_skip_cancel_button"))

            vm.confirmSkipStep()
            awaitCondition {
                vm.uiState.value.summary?.steps?.first {
                    it.stepCode == OnboardingStepCode.PRODUCTION_SETUP
                }?.status == OnboardingStepStatus.SKIPPED
            }

            val allFourTree = renderOnboardingScreen(ownerDomain, vm.uiState.value)
            assertTrue(allFourTree.tags.contains("onboarding_progress_summary_card"))
            assertTrue(allFourTree.tags.contains("onboarding_progress_skipped_note"))
            assertTrue(allFourTree.texts.any { it.contains("1 dari 7 langkah selesai") })
            assertTrue(allFourTree.texts.any { it.contains("Selesai") })
            assertTrue(allFourTree.texts.any { it.contains("Sedang dikerjakan") })
            assertTrue(allFourTree.texts.any { it.contains("Dilewati") })
            assertTrue(allFourTree.texts.any { it.contains("Belum dimulai") })
            assertTrue(allFourTree.tags.contains("onboarding_step_resume_PRODUCTION_SETUP"))
            assertFalse(allFourTree.tags.contains("onboarding_step_complete_SERVICE_SETUP"))

            val emptyTree = renderOnboardingScreen(
                ownerDomain,
                OnboardingProgressUiState(
                    isOpen = true,
                    isLoading = false,
                    summary = OnboardingProgressSummary(businessId = business.id, steps = emptyList())
                )
            )
            assertTrue(emptyTree.tags.contains("onboarding_progress_empty_card"))

            val errorTree = renderOnboardingScreen(
                ownerDomain,
                OnboardingProgressUiState(
                    isOpen = true,
                    isLoading = false,
                    summary = null,
                    errorMessage = "Kesalahan pembacaan data."
                )
            )
            assertTrue(errorTree.tags.contains("onboarding_progress_error_card"))

            val blockedTree = renderOnboardingScreen(
                empDomain,
                OnboardingProgressUiState(isOpen = true)
            )
            assertTrue(blockedTree.tags.contains("onboarding_progress_blocked"))

            val loadingTree = renderOnboardingScreen(
                ownerDomain,
                OnboardingProgressUiState(isOpen = true, isLoading = true, summary = null)
            )
            assertTrue(loadingTree.tags.contains("onboarding_progress_loading_card"))

            vm.resetForSessionChange()
            assertFalse(vm.uiState.value.isOpen)
            assertNull(vm.uiState.value.summary)
        } finally {
            env.closeAndDelete()
        }
    }

    private fun TestScope.awaitCondition(predicate: () -> Boolean) {
        repeat(240) {
            advanceUntilIdle()
            if (predicate()) return
            Thread.sleep(15)
        }
        advanceUntilIdle()
        assertTrue("Condition was not satisfied before timeout", predicate())
    }

    private data class RenderedTree(
        val tags: Set<String>,
        val texts: Set<String>
    )

    private fun pumpFrames(count: Int = 4) {
        repeat(count) {
            androidx.compose.runtime.snapshots.Snapshot.sendApplyNotifications()
            Shadows.shadowOf(Looper.getMainLooper()).idle()
            Shadows.shadowOf(Looper.getMainLooper()).idleFor(java.time.Duration.ofMillis(16))
            Shadows.shadowOf(Looper.getMainLooper()).idle()
        }
    }

    private fun renderShellTags(
        destination: MainDestination,
        activeUser: User,
        businessName: String
    ): Set<String> {
        val controller = Robolectric.buildActivity(ComponentActivity::class.java).setup()
        var composeView: ComposeView? = null
        try {
            val activity = controller.get()
            val view = ComposeView(activity)
            composeView = view
            view.setContent {
                LaundryManagementTheme {
                    LaundryAppShell(
                        selectedDestination = destination,
                        onSelectDestination = {},
                        homeUiState = HomeUiState(configuredBusinessName = businessName),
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

    private fun renderOnboardingScreen(
        activeUser: User,
        uiState: OnboardingProgressUiState
    ): RenderedTree {
        val controller = Robolectric.buildActivity(ComponentActivity::class.java).setup()
        var composeView: ComposeView? = null
        try {
            val activity = controller.get()
            val view = ComposeView(activity)
            composeView = view
            view.setContent {
                LaundryManagementTheme {
                    OnboardingProgressScreen(
                        activeUser = activeUser,
                        uiState = uiState,
                        onRetry = {},
                        onStartStep = {},
                        onCompleteStep = {},
                        onRequestSkipStep = {},
                        onConfirmSkipStep = {},
                        onDismissSkipDialog = {},
                        onResumeSkippedStep = {},
                        onClose = {}
                    )
                }
            }
            activity.setContentView(view)
            pumpFrames()
            val tags = mutableSetOf<String>()
            val texts = mutableSetOf<String>()
            findRootForTest(view)?.let {
                collectTagsAndTexts(it.semanticsOwner.unmergedRootSemanticsNode, tags, texts)
            }
            ShadowDialog.getLatestDialog()?.let { dialog ->
                dialog.window?.decorView?.let { dialogDecor ->
                    findRootForTest(dialogDecor)?.let {
                        collectTagsAndTexts(it.semanticsOwner.unmergedRootSemanticsNode, tags, texts)
                    }
                }
                dialog.dismiss()
                pumpFrames(count = 2)
            }
            return RenderedTree(tags = tags, texts = texts)
        } finally {
            composeView?.disposeComposition()
            controller.pause().stop().destroy()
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
