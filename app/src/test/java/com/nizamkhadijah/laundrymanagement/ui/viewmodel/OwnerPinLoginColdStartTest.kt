package com.nizamkhadijah.laundrymanagement.ui.viewmodel

import android.content.Context
import android.database.sqlite.SQLiteException
import android.os.Looper
import android.view.View
import android.view.ViewGroup
import androidx.activity.ComponentActivity
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.ui.node.RootForTest
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsNode
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.nizamkhadijah.laundrymanagement.data.local.database.AppDatabase
import com.nizamkhadijah.laundrymanagement.data.local.database.DatabaseOperationCoordinator
import com.nizamkhadijah.laundrymanagement.data.repository.OnboardingRepository
import com.nizamkhadijah.laundrymanagement.data.repository.OnboardingRepositoryImpl
import com.nizamkhadijah.laundrymanagement.domain.model.Business
import com.nizamkhadijah.laundrymanagement.domain.model.BusinessStatus
import com.nizamkhadijah.laundrymanagement.domain.model.CompleteOwnerSetupInput
import com.nizamkhadijah.laundrymanagement.domain.model.InitialSetupInput
import com.nizamkhadijah.laundrymanagement.domain.model.InitialSetupResult
import com.nizamkhadijah.laundrymanagement.domain.model.OwnerPinAuthResult
import com.nizamkhadijah.laundrymanagement.domain.model.RegistrationStatus
import com.nizamkhadijah.laundrymanagement.domain.model.StartupSetupStatus
import com.nizamkhadijah.laundrymanagement.domain.model.User
import com.nizamkhadijah.laundrymanagement.domain.model.UserRole
import com.nizamkhadijah.laundrymanagement.domain.model.UserStatus
import com.nizamkhadijah.laundrymanagement.domain.security.PinHasher
import com.nizamkhadijah.laundrymanagement.domain.security.ProcessAuthSessionStore
import com.nizamkhadijah.laundrymanagement.ui.navigation.LaundryAppShell
import com.nizamkhadijah.laundrymanagement.ui.navigation.MainDestination
import com.nizamkhadijah.laundrymanagement.ui.screens.ForcePinChangeScreen
import com.nizamkhadijah.laundrymanagement.ui.screens.PendingRestoreRestartScreen
import com.nizamkhadijah.laundrymanagement.ui.screens.PinLoginScreen
import com.nizamkhadijah.laundrymanagement.ui.screens.SetupScreen
import com.nizamkhadijah.laundrymanagement.ui.screens.StartupErrorScreen
import com.nizamkhadijah.laundrymanagement.ui.screens.StartupLoadingScreen
import com.nizamkhadijah.laundrymanagement.ui.theme.LaundryManagementTheme
import java.io.File
import java.time.Duration
import java.util.UUID
import java.util.concurrent.atomic.AtomicInteger
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowChoreographer
import org.robolectric.shadows.ShadowLog

@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class OwnerPinLoginColdStartTest {

    private val testDispatcher = StandardTestDispatcher()
    private lateinit var context: Context

    @Before
    fun setUp() {
        ShadowLog.clear()
        Dispatchers.setMain(testDispatcher)
        ShadowChoreographer.setPaused(true)
        ShadowChoreographer.setFrameDelay(Duration.ofMillis(16))
        context = ApplicationProvider.getApplicationContext()
    }

    @After
    fun tearDown() {
        testDispatcher.scheduler.advanceUntilIdle()
        Shadows.shadowOf(Looper.getMainLooper()).idle()
        ShadowChoreographer.reset()
        Dispatchers.resetMain()
    }

    @Test
    fun `1_2_3_4_6_9_10 fresh install then onboarding then cold start requires PIN then wrong and right PIN then background resume stays unlocked then process restart requires PIN again`() = runTest {
        val dbFile = File(context.cacheDir, "cold_start_pin_${UUID.randomUUID()}.db")
        val walFile = File("${dbFile.absolutePath}-wal")
        val shmFile = File("${dbFile.absolutePath}-shm")
        val fastHasher = PinHasher.createForTesting(
            defaultIterations = 10_000,
            minAllowedIterations = 10_000
        )

        try {
            // 1. Fresh install: onboarding appears (NeedsFullSetup)
            val dbFirst = openDiskDb(dbFile)
            try {
                val sessionStore1 = ProcessAuthSessionStore()
                val repo1 = OnboardingRepositoryImpl(
                    database = dbFirst,
                    pinHasher = fastHasher,
                    ioDispatcher = Dispatchers.IO,
                    databaseOperationCoordinator = DatabaseOperationCoordinator(isMainThread = { false })
                )
                val vm1 = OnboardingViewModel(
                    onboardingRepository = repo1,
                    sessionStore = sessionStore1
                )
                awaitCondition { vm1.startupState.value is StartupUiState.NeedsFullSetup }

                // 2. Setup OWNER & PIN works
                vm1.onBusinessNameChanged("Zamira Wash")
                vm1.onOwnerNameChanged("Nizam")
                vm1.onPinChanged("258014")
                vm1.onConfirmPinChanged("258014")
                vm1.submitSetup()
                awaitCondition { vm1.startupState.value is StartupUiState.Ready }
            } finally {
                dbFirst.close()
            }

            // 3 & 4. New process / Cold start after onboarding: dashboard must NOT open directly;
            // PinLoginScreen must be displayed.
            val dbColdStart = openDiskDb(dbFile)
            try {
                val liveProcessSessionStore = ProcessAuthSessionStore()
                val repoColdStart = OnboardingRepositoryImpl(
                    database = dbColdStart,
                    pinHasher = fastHasher,
                    ioDispatcher = Dispatchers.IO,
                    databaseOperationCoordinator = DatabaseOperationCoordinator(isMainThread = { false })
                )
                val vmColdStart = OnboardingViewModel(
                    onboardingRepository = repoColdStart,
                    sessionStore = liveProcessSessionStore
                )
                awaitCondition { vmColdStart.startupState.value is StartupUiState.NeedsPinLogin }

                val lockedTags = renderViewModelTags(vmColdStart)
                assertTrue(lockedTags.contains("pin_login_screen"))
                assertFalse(lockedTags.contains("dashboard_hero_header"))

                val storedOwnerBeforeWrongAttempt = dbColdStart.userDao().getUsersByRoleAndStatus(
                    businessId = dbColdStart.businessDao().getPrimaryBusiness()!!.id,
                    role = UserRole.OWNER.name,
                    status = UserStatus.ACTIVE.name
                ).single()

                // 5. Wrong PIN keeps home locked, clears input, shows error, and preserves stored hash
                "111111".forEach { vmColdStart.onLoginPinDigitPressed(it) }
                vmColdStart.submitPinLogin()
                awaitCondition {
                    val s = vmColdStart.startupState.value
                    s is StartupUiState.NeedsPinLogin && !s.loginState.isVerifying && s.loginState.errorType != null
                }

                val afterWrong = vmColdStart.startupState.value as StartupUiState.NeedsPinLogin
                assertEquals("", afterWrong.loginState.pin)
                assertEquals(PinLoginErrorType.INVALID_CREDENTIALS, afterWrong.loginState.errorType)
                val storedOwnerAfterWrongAttempt = dbColdStart.userDao().getUserById(storedOwnerBeforeWrongAttempt.id)
                assertEquals(storedOwnerBeforeWrongAttempt.pinHash, storedOwnerAfterWrongAttempt?.pinHash)
                assertEquals(storedOwnerBeforeWrongAttempt.pinSalt, storedOwnerAfterWrongAttempt?.pinSalt)

                // 6. Correct PIN unlocks main dashboard
                "258014".forEach { vmColdStart.onLoginPinDigitPressed(it) }
                vmColdStart.submitPinLogin()
                awaitCondition { vmColdStart.startupState.value is StartupUiState.Ready }

                val readyTags = renderViewModelTags(vmColdStart)
                assertTrue(readyTags.contains("dashboard_hero_header"))
                assertFalse(readyTags.contains("pin_login_screen"))

                // 9. Returning from background while process is alive (even if ViewModel/Activity recreates)
                // keeps user authenticated without asking PIN again
                val vmRecreatedInSameProcess = OnboardingViewModel(
                    onboardingRepository = repoColdStart,
                    sessionStore = liveProcessSessionStore
                )
                awaitCondition { vmRecreatedInSameProcess.startupState.value is StartupUiState.Ready }
                assertTrue(vmRecreatedInSameProcess.startupState.value is StartupUiState.Ready)
            } finally {
                dbColdStart.close()
            }

            // 10. Process killed and restarted (fresh ProcessAuthSessionStore): PIN requested again
            val dbRestarted = openDiskDb(dbFile)
            try {
                val freshSessionStoreAfterRestart = ProcessAuthSessionStore()
                val repoRestarted = OnboardingRepositoryImpl(
                    database = dbRestarted,
                    pinHasher = fastHasher,
                    ioDispatcher = Dispatchers.IO,
                    databaseOperationCoordinator = DatabaseOperationCoordinator(isMainThread = { false })
                )
                val vmRestarted = OnboardingViewModel(
                    onboardingRepository = repoRestarted,
                    sessionStore = freshSessionStoreAfterRestart
                )
                awaitCondition { vmRestarted.startupState.value is StartupUiState.NeedsPinLogin }
                assertTrue(vmRestarted.startupState.value is StartupUiState.NeedsPinLogin)
            } finally {
                dbRestarted.close()
            }
        } finally {
            dbFile.delete()
            walFile.delete()
            shmFile.delete()
        }
    }

    @Test
    fun `7_empty or short PIN cannot be confirmed and keypad backspace and clear work accurately`() = runTest {
        val fakeRepo = FakeAuthRepository(
            startupResult = StartupSetupStatus.Completed(sampleBusiness(), sampleOwner()),
            authResult = OwnerPinAuthResult.Verified(sampleBusiness(), sampleOwner())
        )
        val viewModel = OnboardingViewModel(
            onboardingRepository = fakeRepo,
            sessionStore = ProcessAuthSessionStore()
        )
        advanceUntilIdle()

        // Empty PIN: confirm button is disabled in UI and calling submitPinLogin does not hit repository
        val emptyState = viewModel.startupState.value as StartupUiState.NeedsPinLogin
        assertFalse(emptyState.loginState.isConfirmEnabled)
        val emptyConfirmDisabled = withViewModelRoot(viewModel) { root ->
            findNodeByTag(root, "pin_login_confirm_button")!!
                .config.getOrNull(SemanticsProperties.Disabled) != null
        }
        assertTrue(emptyConfirmDisabled)
        viewModel.submitPinLogin()
        advanceUntilIdle()
        assertEquals(0, fakeRepo.verifyCalls.get())

        // Enter 4 digits (< 6): still disabled and rejected
        "1234".forEach { viewModel.onLoginPinDigitPressed(it) }
        val shortState = viewModel.startupState.value as StartupUiState.NeedsPinLogin
        assertEquals(4, shortState.loginState.pin.length)
        assertFalse(shortState.loginState.isConfirmEnabled)
        viewModel.submitPinLogin()
        advanceUntilIdle()
        assertEquals(0, fakeRepo.verifyCalls.get())

        // Backspace removes 1 digit; Clear removes all digits
        viewModel.onLoginPinBackspace()
        assertEquals("123", (viewModel.startupState.value as StartupUiState.NeedsPinLogin).loginState.pin)
        viewModel.onLoginPinClear()
        assertEquals("", (viewModel.startupState.value as StartupUiState.NeedsPinLogin).loginState.pin)

        // Enter full 6 digits: confirm button enabled
        "123456".forEach { viewModel.onLoginPinDigitPressed(it) }
        val fullState = viewModel.startupState.value as StartupUiState.NeedsPinLogin
        assertTrue(fullState.loginState.isConfirmEnabled)
        val enabledConfirmDisabled = withViewModelRoot(viewModel) { root ->
            findNodeByTag(root, "pin_login_confirm_button")!!
                .config.getOrNull(SemanticsProperties.Disabled) != null
        }
        assertFalse(enabledConfirmDisabled)
    }

    @Test
    fun `8_rapid repeated confirm clicks trigger only one verification in flight`() = runTest {
        val gate = CompletableDeferred<OwnerPinAuthResult>()
        val fakeRepo = FakeAuthRepository(
            startupResult = StartupSetupStatus.Completed(sampleBusiness(), sampleOwner()),
            deferredAuthResult = gate
        )
        val viewModel = OnboardingViewModel(
            onboardingRepository = fakeRepo,
            sessionStore = ProcessAuthSessionStore()
        )
        advanceUntilIdle()

        "123456".forEach { viewModel.onLoginPinDigitPressed(it) }
        viewModel.submitPinLogin()
        viewModel.submitPinLogin()
        viewModel.submitPinLogin()

        val verifyingState = viewModel.startupState.value as StartupUiState.NeedsPinLogin
        assertTrue(verifyingState.loginState.isVerifying)
        assertFalse(verifyingState.loginState.isConfirmEnabled)

        gate.complete(OwnerPinAuthResult.Verified(sampleBusiness(), sampleOwner()))
        advanceUntilIdle()

        assertEquals(1, fakeRepo.verifyCalls.get())
        assertTrue(viewModel.startupState.value is StartupUiState.Ready)
    }

    @Test
    fun `11_database failure on startup or during PIN verification never grants access`() = runTest {
        // Case A: Startup DB read error
        val startupErrorRepo = FakeAuthRepository(
            startupResult = StartupSetupStatus.DatabaseError("DB korup atau tidak terbaca")
        )
        val vmStartupErr = OnboardingViewModel(
            onboardingRepository = startupErrorRepo,
            sessionStore = ProcessAuthSessionStore()
        )
        advanceUntilIdle()
        assertTrue(vmStartupErr.startupState.value is StartupUiState.Error)
        val errTags = renderViewModelTags(vmStartupErr)
        assertTrue(errTags.contains("startup_error_screen"))
        assertFalse(errTags.contains("dashboard_hero_header"))

        // Case B: DB failure during verifyActiveOwnerPin keeps user on PinLoginScreen
        val authDbErrorRepo = FakeAuthRepository(
            startupResult = StartupSetupStatus.Completed(sampleBusiness(), sampleOwner()),
            authResult = OwnerPinAuthResult.DatabaseError("Gagal membaca hash PIN dari SQLite", SQLiteException("IO err"))
        )
        val vmAuthErr = OnboardingViewModel(
            onboardingRepository = authDbErrorRepo,
            sessionStore = ProcessAuthSessionStore()
        )
        advanceUntilIdle()
        "123456".forEach { vmAuthErr.onLoginPinDigitPressed(it) }
        vmAuthErr.submitPinLogin()
        advanceUntilIdle()

        val afterAuthErr = vmAuthErr.startupState.value
        assertTrue(afterAuthErr is StartupUiState.NeedsPinLogin)
        assertEquals(PinLoginErrorType.DATABASE_ERROR, (afterAuthErr as StartupUiState.NeedsPinLogin).loginState.errorType)
        assertEquals("", afterAuthErr.loginState.pin)
        val loginTags = renderViewModelTags(vmAuthErr)
        assertTrue(loginTags.contains("pin_login_screen"))
        assertTrue(loginTags.contains("pin_login_error_text"))
        assertFalse(loginTags.contains("dashboard_hero_header"))
    }

    @Test
    fun `12_back button on PinLoginScreen cannot bypass authentication`() = runTest {
        val fakeRepo = FakeAuthRepository(
            startupResult = StartupSetupStatus.Completed(sampleBusiness(), sampleOwner())
        )
        val viewModel = OnboardingViewModel(
            onboardingRepository = fakeRepo,
            sessionStore = ProcessAuthSessionStore()
        )
        advanceUntilIdle()

        val controller = Robolectric.buildActivity(ComponentActivity::class.java).setup()
        var composeView: ComposeView? = null
        try {
            val activity = controller.get()
            val view = ComposeView(activity)
            composeView = view
            view.setContent {
                val state by viewModel.startupState.collectAsState()
                LaundryManagementTheme {
                    when (val s = state) {
                        is StartupUiState.NeedsPinLogin -> PinLoginScreen(
                            business = s.business,
                            owner = s.owner,
                            loginState = s.loginState,
                            onDigitPress = viewModel::onLoginPinDigitPressed,
                            onBackspace = viewModel::onLoginPinBackspace,
                            onClear = viewModel::onLoginPinClear,
                            onConfirm = viewModel::submitPinLogin
                        )
                        is StartupUiState.Ready -> LaundryAppShell(
                            selectedDestination = MainDestination.BERANDA,
                            onSelectDestination = {},
                            homeUiState = HomeUiState(),
                            selectedOrderFilter = OrderFilter.ALL,
                            onSelectOrderFilter = {},
                            onOpenOrdersWithFilter = {},
                            customerSearchQuery = "",
                            onCustomerSearchQueryChange = {}
                        )
                        else -> StartupLoadingScreen()
                    }
                }
            }
            activity.setContentView(view)
            pumpFrames()

            // Press hardware/system Back button
            activity.onBackPressedDispatcher.onBackPressed()
            pumpFrames(count = 2)

            assertFalse(activity.isFinishing)
            assertTrue(viewModel.startupState.value is StartupUiState.NeedsPinLogin)
            val root = findRootForTest(view)!!
            val tags = mutableSetOf<String>()
            collectTags(root.semanticsOwner.unmergedRootSemanticsNode, tags)
            assertTrue(tags.contains("pin_login_screen"))
            assertFalse(tags.contains("dashboard_hero_header"))
        } finally {
            composeView?.disposeComposition()
            controller.pause().stop().destroy()
            testDispatcher.scheduler.advanceUntilIdle()
            Shadows.shadowOf(Looper.getMainLooper()).idle()
        }
    }

    @Test
    fun `raw PIN never appears in PinLoginFormState toString, UI semantics, or ShadowLog`() = runTest {
        ShadowLog.clear()
        val secretPin = "739104"
        val db = Room.inMemoryDatabaseBuilder(context, AppDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        try {
            val fastHasher = PinHasher.createForTesting(
                defaultIterations = 10_000,
                minAllowedIterations = 10_000
            )
            val repo = OnboardingRepositoryImpl(
                database = db,
                pinHasher = fastHasher,
                ioDispatcher = Dispatchers.IO,
                databaseOperationCoordinator = DatabaseOperationCoordinator(isMainThread = { false })
            )
            val vmSeed = OnboardingViewModel(onboardingRepository = repo, sessionStore = ProcessAuthSessionStore())
            awaitCondition { vmSeed.startupState.value is StartupUiState.NeedsFullSetup }
            vmSeed.onBusinessNameChanged("Zamira Wash")
            vmSeed.onOwnerNameChanged("Nizam")
            vmSeed.onPinChanged(secretPin)
            vmSeed.onConfirmPinChanged(secretPin)
            vmSeed.submitSetup()
            awaitCondition { vmSeed.startupState.value is StartupUiState.Ready }

            // Cold start
            val vmLogin = OnboardingViewModel(onboardingRepository = repo, sessionStore = ProcessAuthSessionStore())
            awaitCondition { vmLogin.startupState.value is StartupUiState.NeedsPinLogin }
            secretPin.forEach { vmLogin.onLoginPinDigitPressed(it) }

            val loginState = (vmLogin.startupState.value as StartupUiState.NeedsPinLogin).loginState
            assertFalse(loginState.toString().contains(secretPin))

            // Verify masked dots semantics never contain raw digits
            val cd = withViewModelRoot(vmLogin) { root ->
                val dotsNode = findNodeByTag(root, "pin_login_dots_display")!!
                dotsNode.config.getOrNull(SemanticsProperties.ContentDescription)?.joinToString(" ").orEmpty()
            }
            assertFalse(cd.contains(secretPin))

            // Verify wrong + right PIN logs never contain raw PIN
            vmLogin.onLoginPinClear()
            "000000".forEach { vmLogin.onLoginPinDigitPressed(it) }
            vmLogin.submitPinLogin()
            awaitCondition {
                val s = vmLogin.startupState.value
                s is StartupUiState.NeedsPinLogin && !s.loginState.isVerifying
            }

            secretPin.forEach { vmLogin.onLoginPinDigitPressed(it) }
            vmLogin.submitPinLogin()
            awaitCondition { vmLogin.startupState.value is StartupUiState.Ready }

            val logs = ShadowLog.getLogs().joinToString("\n") { "${it.tag}:${it.msg}" }
            assertFalse(logs.contains(secretPin))
        } finally {
            db.close()
        }
    }

    private fun openDiskDb(file: File): AppDatabase {
        return Room.databaseBuilder(context, AppDatabase::class.java, file.absolutePath)
            .addMigrations(AppDatabase.MIGRATION_1_2)
            .build()
    }

    private fun TestScope.awaitCondition(predicate: () -> Boolean) {
        repeat(200) {
            advanceUntilIdle()
            if (predicate()) return
            Thread.sleep(15)
        }
        advanceUntilIdle()
        assertTrue("Condition was not satisfied before timeout", predicate())
    }

    private fun renderViewModelTags(viewModel: OnboardingViewModel): Set<String> {
        return withViewModelRoot(viewModel) { root ->
            val tags = mutableSetOf<String>()
            collectTags(root, tags)
            tags
        }
    }

    private fun <T> withViewModelRoot(
        viewModel: OnboardingViewModel,
        block: (SemanticsNode) -> T
    ): T {
        val controller = Robolectric.buildActivity(ComponentActivity::class.java).setup()
        var composeView: ComposeView? = null
        try {
            val activity = controller.get()
            val view = ComposeView(activity)
            composeView = view
            view.setContent {
                val state by viewModel.startupState.collectAsState()
                LaundryManagementTheme {
                    when (val s = state) {
                        StartupUiState.Loading -> StartupLoadingScreen()
                        is StartupUiState.PendingRestoreRestart -> PendingRestoreRestartScreen(
                            journal = s.journal,
                            isCancelling = s.isCancelling,
                            errorMessage = s.errorMessage,
                            onCloseAppForRestart = {},
                            onCancelScheduledRestore = {}
                        )
                        is StartupUiState.Error -> StartupErrorScreen(message = s.message, onRetry = {})
                        is StartupUiState.NeedsFullSetup -> SetupScreen(
                            formState = s.form,
                            existingBusiness = null,
                            onBusinessNameChange = {},
                            onBusinessAddressChange = {},
                            onBusinessTimezoneChange = {},
                            onOwnerNameChange = {},
                            onOwnerPhoneChange = {},
                            onPinChange = {},
                            onConfirmPinChange = {},
                            onSubmit = {}
                        )
                        is StartupUiState.NeedsOwnerSetup -> SetupScreen(
                            formState = s.form,
                            existingBusiness = s.existingBusiness,
                            onBusinessNameChange = {},
                            onBusinessAddressChange = {},
                            onBusinessTimezoneChange = {},
                            onOwnerNameChange = {},
                            onOwnerPhoneChange = {},
                            onPinChange = {},
                            onConfirmPinChange = {},
                            onSubmit = {}
                        )
                        is StartupUiState.NeedsPinLogin -> PinLoginScreen(
                            business = s.business,
                            owner = s.owner,
                            loginState = s.loginState,
                            onDigitPress = viewModel::onLoginPinDigitPressed,
                            onBackspace = viewModel::onLoginPinBackspace,
                            onClear = viewModel::onLoginPinClear,
                            onConfirm = viewModel::submitPinLogin
                        )
                        is StartupUiState.MustChangePin -> ForcePinChangeScreen(
                            business = s.business,
                            user = s.user,
                            formState = s.form,
                            onNewPinChange = viewModel::onForceNewPinChanged,
                            onConfirmPinChange = viewModel::onForceConfirmPinChanged,
                            onSubmit = viewModel::submitForcePinChange,
                            onLogout = viewModel::logoutFromForcePinChange
                        )
                        is StartupUiState.Ready -> LaundryAppShell(
                            selectedDestination = MainDestination.BERANDA,
                            onSelectDestination = {},
                            homeUiState = HomeUiState(configuredBusinessName = s.business.businessName),
                            selectedOrderFilter = OrderFilter.ALL,
                            onSelectOrderFilter = {},
                            onOpenOrdersWithFilter = {},
                            customerSearchQuery = "",
                            onCustomerSearchQueryChange = {}
                        )
                    }
                }
            }
            activity.setContentView(view)
            pumpFrames()
            val rootForTest = findRootForTest(view)
            assertNotNull(rootForTest)
            return block(rootForTest!!.semanticsOwner.unmergedRootSemanticsNode)
        } finally {
            composeView?.disposeComposition()
            controller.pause().stop().destroy()
            testDispatcher.scheduler.advanceUntilIdle()
            Shadows.shadowOf(Looper.getMainLooper()).idle()
        }
    }

    private fun pumpFrames(count: Int = 4) {
        repeat(count) {
            Snapshot.sendApplyNotifications()
            Shadows.shadowOf(Looper.getMainLooper()).idle()
            Shadows.shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(16))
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

    private fun collectTags(node: SemanticsNode, out: MutableSet<String>) {
        node.config.getOrNull(SemanticsProperties.TestTag)?.let { out.add(it) }
        node.children.forEach { child -> collectTags(child, out) }
    }

    private fun findNodeByTag(node: SemanticsNode, tag: String): SemanticsNode? {
        if (node.config.getOrNull(SemanticsProperties.TestTag) == tag) return node
        for (child in node.children) {
            val found = findNodeByTag(child, tag)
            if (found != null) return found
        }
        return null
    }

    private fun sampleBusiness(): Business = Business(
        id = "biz-1",
        centralBusinessId = null,
        businessName = "Zamira Wash",
        ownerName = "Nizam",
        ownerPhone = "081234567890",
        businessAddress = "Jl. Mawar No. 1",
        businessStatus = BusinessStatus.ACTIVE,
        registrationStatus = RegistrationStatus.LOCAL_ONLY,
        identityVerifiedAt = null,
        businessTimezone = "Asia/Jakarta",
        createdAt = 1_735_689_600_000L,
        updatedAt = 1_735_689_600_000L
    )

    private fun sampleOwner(): User = User(
        id = "owner-1",
        businessId = "biz-1",
        displayName = "Nizam",
        phone = "081234567890",
        role = UserRole.OWNER,
        status = UserStatus.ACTIVE,
        createdAt = 1_735_689_600_000L,
        lastLoginAt = null
    )

    private class FakeAuthRepository(
        var startupResult: StartupSetupStatus,
        var authResult: OwnerPinAuthResult? = null,
        var deferredAuthResult: CompletableDeferred<OwnerPinAuthResult>? = null
    ) : OnboardingRepository {

        val verifyCalls = AtomicInteger(0)

        override suspend fun checkStartupStatus(): StartupSetupStatus = startupResult

        override suspend fun submitInitialSetup(input: InitialSetupInput): InitialSetupResult {
            error("Not used in this test")
        }

        override suspend fun completeOwnerSetupForExistingBusiness(
            input: CompleteOwnerSetupInput
        ): InitialSetupResult {
            error("Not used in this test")
        }

        override suspend fun verifyActiveOwnerPin(pin: String): OwnerPinAuthResult {
            verifyCalls.incrementAndGet()
            deferredAuthResult?.let { return it.await() }
            return authResult ?: OwnerPinAuthResult.InvalidCredentials
        }
    }
}
