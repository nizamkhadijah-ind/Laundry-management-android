package com.nizamkhadijah.laundrymanagement.ui.viewmodel

import android.content.Context
import android.os.Looper
import android.view.View
import android.view.ViewGroup
import androidx.activity.ComponentActivity
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.ui.node.RootForTest
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.semantics.SemanticsNode
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.nizamkhadijah.laundrymanagement.data.local.database.AppDatabase
import com.nizamkhadijah.laundrymanagement.data.local.database.DatabaseOperationCoordinator
import com.nizamkhadijah.laundrymanagement.data.repository.BusinessRepositoryImpl
import com.nizamkhadijah.laundrymanagement.data.repository.OnboardingRepository
import com.nizamkhadijah.laundrymanagement.data.repository.OnboardingRepositoryImpl
import com.nizamkhadijah.laundrymanagement.domain.model.Business
import com.nizamkhadijah.laundrymanagement.domain.model.BusinessResult
import com.nizamkhadijah.laundrymanagement.domain.model.BusinessStatus
import com.nizamkhadijah.laundrymanagement.domain.model.CompleteOwnerSetupInput
import com.nizamkhadijah.laundrymanagement.domain.model.CreateBusinessInput
import com.nizamkhadijah.laundrymanagement.domain.model.InitialSetupInput
import com.nizamkhadijah.laundrymanagement.domain.model.InitialSetupOutcome
import com.nizamkhadijah.laundrymanagement.domain.model.InitialSetupResult
import com.nizamkhadijah.laundrymanagement.domain.model.OwnerPinAuthResult
import com.nizamkhadijah.laundrymanagement.domain.model.RegistrationStatus
import com.nizamkhadijah.laundrymanagement.domain.model.StartupSetupStatus
import com.nizamkhadijah.laundrymanagement.domain.model.User
import com.nizamkhadijah.laundrymanagement.domain.model.UserRole
import com.nizamkhadijah.laundrymanagement.domain.model.UserStatus
import com.nizamkhadijah.laundrymanagement.domain.security.PinHasher
import com.nizamkhadijah.laundrymanagement.ui.navigation.LaundryAppShell
import com.nizamkhadijah.laundrymanagement.ui.navigation.MainDestination
import com.nizamkhadijah.laundrymanagement.ui.screens.ForcePinChangeScreen
import com.nizamkhadijah.laundrymanagement.ui.screens.PendingRestoreRestartScreen
import com.nizamkhadijah.laundrymanagement.ui.screens.PinLoginScreen
import com.nizamkhadijah.laundrymanagement.ui.screens.SetupScreen
import com.nizamkhadijah.laundrymanagement.ui.screens.StartupErrorScreen
import com.nizamkhadijah.laundrymanagement.ui.screens.StartupLoadingScreen
import com.nizamkhadijah.laundrymanagement.ui.theme.LaundryManagementTheme
import java.time.Duration
import java.util.concurrent.atomic.AtomicInteger
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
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
import org.robolectric.shadows.ShadowLog

@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class OnboardingViewModelAndStartupUiTest {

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
    fun `9_database error on startup keeps user on Error UI and NEVER navigates to Beranda`() = runTest {
        val fakeRepo = FakeOnboardingRepository(
            startupStatusResult = StartupSetupStatus.DatabaseError("Koneksi SQLite gagal")
        )
        val viewModel = OnboardingViewModel(onboardingRepository = fakeRepo)
        advanceUntilIdle()

        val state = viewModel.startupState.value
        assertTrue(state is StartupUiState.Error)
        assertEquals("Koneksi SQLite gagal", (state as StartupUiState.Error).message)

        val tags = renderAndCollectTestTags(state)
        assertTrue(tags.contains("startup_error_screen"))
        assertTrue(tags.contains("error_state_retry_button"))
        assertFalse(tags.contains("dashboard_hero_header"))
        assertFalse(tags.contains("setup_screen"))

        // Retry after DB recovers transitions cleanly to NeedsFullSetup
        fakeRepo.startupStatusResult = StartupSetupStatus.NeedsFullSetup
        viewModel.loadStartupStatus()
        advanceUntilIdle()

        assertTrue(viewModel.startupState.value is StartupUiState.NeedsFullSetup)
    }

    @Test
    fun `validation errors highlight specific fields and never invoke repository`() = runTest {
        val fakeRepo = FakeOnboardingRepository(startupStatusResult = StartupSetupStatus.NeedsFullSetup)
        val viewModel = OnboardingViewModel(onboardingRepository = fakeRepo)
        advanceUntilIdle()

        // Blank business & owner & invalid PIN & mismatched confirm
        viewModel.onBusinessNameChanged("  ")
        viewModel.onOwnerNameChanged("")
        viewModel.onPinChanged("12a")
        viewModel.onConfirmPinChanged("999999")
        viewModel.submitSetup()
        advanceUntilIdle()

        val invalidState = viewModel.startupState.value as StartupUiState.NeedsFullSetup
        assertEquals(SetupFieldError.BUSINESS_NAME_REQUIRED, invalidState.form.businessNameError)
        assertEquals(SetupFieldError.OWNER_NAME_REQUIRED, invalidState.form.ownerNameError)
        assertEquals(SetupFieldError.PIN_INVALID_FORMAT, invalidState.form.pinError)
        assertEquals(SetupFieldError.CONFIRM_PIN_MISMATCH, invalidState.form.confirmPinError)
        assertEquals(0, fakeRepo.submitCalls.get())

        // Verify SetupScreen renders field errors without navigating to Beranda
        val tags = renderAndCollectTestTags(invalidState)
        assertTrue(tags.contains("setup_screen"))
        assertTrue(tags.contains("setup_business_name_error"))
        assertTrue(tags.contains("setup_owner_name_error"))
        assertTrue(tags.contains("setup_pin_error"))
        assertTrue(tags.contains("setup_confirm_pin_error"))
        assertFalse(tags.contains("dashboard_hero_header"))
    }

    @Test
    fun `7_double tap submit while request in flight sends only one repository request`() = runTest {
        val gate = CompletableDeferred<InitialSetupResult>()
        val fakeRepo = FakeOnboardingRepository(
            startupStatusResult = StartupSetupStatus.NeedsFullSetup,
            deferredSubmitResult = gate
        )
        val viewModel = OnboardingViewModel(onboardingRepository = fakeRepo)
        advanceUntilIdle()

        viewModel.onBusinessNameChanged("Zamira Wash")
        viewModel.onOwnerNameChanged("Nizam")
        viewModel.onPinChanged("123456")
        viewModel.onConfirmPinChanged("123456")

        // First tap
        viewModel.submitSetup()
        // Immediate second tap before first finishes
        viewModel.submitSetup()

        val submittingState = viewModel.startupState.value as StartupUiState.NeedsFullSetup
        assertTrue(submittingState.form.isSubmitting)

        val business = sampleBusiness()
        val owner = sampleOwner(business.id)
        gate.complete(InitialSetupResult.Success(InitialSetupOutcome(business, owner)))
        advanceUntilIdle()

        assertEquals(1, fakeRepo.submitCalls.get())
        assertTrue(viewModel.startupState.value is StartupUiState.Ready)
    }

    @Test
    fun `database error on submit stays on setup screen with error banner and never navigates to Beranda`() = runTest {
        val fakeRepo = FakeOnboardingRepository(
            startupStatusResult = StartupSetupStatus.NeedsFullSetup,
            submitResult = InitialSetupResult.DatabaseError("Penulisan ke database lokal ditolak")
        )
        val viewModel = OnboardingViewModel(onboardingRepository = fakeRepo)
        advanceUntilIdle()

        viewModel.onBusinessNameChanged("Zamira Wash")
        viewModel.onOwnerNameChanged("Nizam")
        viewModel.onPinChanged("123456")
        viewModel.onConfirmPinChanged("123456")
        viewModel.submitSetup()
        advanceUntilIdle()

        val state = viewModel.startupState.value
        assertTrue(state is StartupUiState.NeedsFullSetup)
        val form = (state as StartupUiState.NeedsFullSetup).form
        assertFalse(form.isSubmitting)
        assertEquals("Penulisan ke database lokal ditolak", form.submitErrorMessage)

        val tags = renderAndCollectTestTags(state)
        assertTrue(tags.contains("setup_submit_error_banner"))
        assertFalse(tags.contains("dashboard_hero_header"))
    }

    @Test
    fun `1_and_10_full setup UI transitions to Beranda and clears raw PIN from active state`() = runTest {
        val db = Room.inMemoryDatabaseBuilder(context, AppDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        try {
            val fastHasher = PinHasher.createForTesting(
                defaultIterations = 10_000,
                minAllowedIterations = 10_000
            )
            val onboardingRepo = OnboardingRepositoryImpl(
                database = db,
                pinHasher = fastHasher,
                ioDispatcher = Dispatchers.IO,
                databaseOperationCoordinator = DatabaseOperationCoordinator(isMainThread = { false })
            )
            val viewModel = OnboardingViewModel(onboardingRepository = onboardingRepo)
            awaitCondition { viewModel.startupState.value is StartupUiState.NeedsFullSetup }

            val setupTags = renderAndCollectTestTags(viewModel.startupState.value)
            assertTrue(setupTags.contains("setup_screen"))
            assertTrue(setupTags.contains("setup_business_name_input"))
            assertTrue(setupTags.contains("setup_owner_name_input"))
            assertTrue(setupTags.contains("setup_pin_input"))
            assertTrue(setupTags.contains("setup_confirm_pin_input"))
            assertFalse(setupTags.contains("dashboard_hero_header"))

            viewModel.onBusinessNameChanged("Zamira Wash")
            viewModel.onBusinessAddressChanged("Jl. Melati No. 1")
            viewModel.onOwnerNameChanged("Nizam Khadijah")
            viewModel.onOwnerPhoneChanged("081234567890")
            viewModel.onPinChanged("246810")
            viewModel.onConfirmPinChanged("246810")
            viewModel.submitSetup()

            awaitCondition { viewModel.startupState.value is StartupUiState.Ready }

            val readyState = viewModel.startupState.value as StartupUiState.Ready
            assertEquals("Zamira Wash", readyState.business.businessName)
            assertEquals("Nizam Khadijah", readyState.owner.displayName)
            assertFalse(readyState.toString().contains("246810"))

            val readyTags = renderAndCollectTestTags(readyState)
            assertTrue(readyTags.contains("dashboard_hero_header"))
            assertFalse(readyTags.contains("setup_screen"))
        } finally {
            db.close()
        }
    }

    @Test
    fun `10_existing business without active OWNER renders owner-only setup and transitions to Beranda after completion`() = runTest {
        val db = Room.inMemoryDatabaseBuilder(context, AppDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        try {
            val fastHasher = PinHasher.createForTesting(
                defaultIterations = 10_000,
                minAllowedIterations = 10_000
            )
            val businessRepo = BusinessRepositoryImpl(
                businessDao = db.businessDao(),
                ioDispatcher = Dispatchers.IO,
                databaseOperationCoordinator = DatabaseOperationCoordinator(isMainThread = { false })
            )
            val existingBusiness = (businessRepo.createPrimaryBusiness(
                CreateBusinessInput(
                    businessName = "Zamira Wash Cabang Utama",
                    ownerName = "Khadijah",
                    ownerPhone = "081234000111",
                    businessAddress = "Jl. Melati No. 3"
                )
            ) as BusinessResult.Success).data

            val onboardingRepo = OnboardingRepositoryImpl(
                database = db,
                pinHasher = fastHasher,
                ioDispatcher = Dispatchers.IO,
                databaseOperationCoordinator = DatabaseOperationCoordinator(isMainThread = { false })
            )
            val viewModel = OnboardingViewModel(onboardingRepository = onboardingRepo)
            awaitCondition { viewModel.startupState.value is StartupUiState.NeedsOwnerSetup }

            val needsOwnerState = viewModel.startupState.value
            assertTrue(needsOwnerState is StartupUiState.NeedsOwnerSetup)
            assertEquals(existingBusiness, (needsOwnerState as StartupUiState.NeedsOwnerSetup).existingBusiness)

            val ownerSetupTags = renderAndCollectTestTags(needsOwnerState)
            assertTrue(ownerSetupTags.contains("setup_screen"))
            assertTrue(ownerSetupTags.contains("setup_existing_business_card"))
            assertFalse(ownerSetupTags.contains("setup_business_name_input"))
            assertTrue(ownerSetupTags.contains("setup_pin_input"))
            assertFalse(ownerSetupTags.contains("dashboard_hero_header"))

            viewModel.onPinChanged("654321")
            viewModel.onConfirmPinChanged("654321")
            viewModel.submitSetup()
            awaitCondition { viewModel.startupState.value is StartupUiState.Ready }

            val readyState = viewModel.startupState.value
            assertTrue(readyState is StartupUiState.Ready)
            assertEquals(1, db.businessDao().count())
            assertEquals(1, db.userDao().countAll())

            val readyTags = renderAndCollectTestTags(readyState)
            assertTrue(readyTags.contains("dashboard_hero_header"))
            assertFalse(readyTags.contains("setup_screen"))
        } finally {
            db.close()
        }
    }

    private fun kotlinx.coroutines.test.TestScope.awaitCondition(predicate: () -> Boolean) {
        repeat(200) {
            advanceUntilIdle()
            if (predicate()) return
            Thread.sleep(15)
        }
        advanceUntilIdle()
        assertTrue("Condition was not satisfied before timeout", predicate())
    }

    @Test
    fun `raw PIN is absent from SetupFormState toString and ShadowLog`() {
        ShadowLog.clear()
        val secretPin = "837261"
        val formState = SetupFormState(
            businessName = "Zamira Wash",
            ownerName = "Nizam",
            pin = secretPin,
            confirmPin = secretPin
        )
        assertFalse(formState.toString().contains(secretPin))
        assertNull(formState.submitErrorMessage)

        val logs = ShadowLog.getLogs().joinToString("\n") { "${it.tag}:${it.msg}" }
        assertFalse(logs.contains(secretPin))
    }

    private fun renderAndCollectTestTags(state: StartupUiState): Set<String> {
        val controller = Robolectric.buildActivity(ComponentActivity::class.java).setup()
        var composeView: ComposeView? = null
        try {
            val activity = controller.get()
            val view = ComposeView(activity)
            composeView = view
            view.setContent {
                LaundryManagementTheme {
                    when (state) {
                        StartupUiState.Loading -> StartupLoadingScreen()
                        is StartupUiState.PendingRestoreRestart -> PendingRestoreRestartScreen(
                            journal = state.journal,
                            isCancelling = state.isCancelling,
                            errorMessage = state.errorMessage,
                            onCloseAppForRestart = {},
                            onCancelScheduledRestore = {}
                        )
                        is StartupUiState.Error -> StartupErrorScreen(
                            message = state.message,
                            onRetry = {}
                        )
                        is StartupUiState.NeedsFullSetup -> SetupScreen(
                            formState = state.form,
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
                            formState = state.form,
                            existingBusiness = state.existingBusiness,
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
                            business = state.business,
                            owner = state.owner,
                            loginState = state.loginState,
                            onDigitPress = {},
                            onBackspace = {},
                            onClear = {},
                            onConfirm = {}
                        )
                        is StartupUiState.MustChangePin -> ForcePinChangeScreen(
                            business = state.business,
                            user = state.user,
                            formState = state.form,
                            onNewPinChange = {},
                            onConfirmPinChange = {},
                            onSubmit = {},
                            onLogout = {}
                        )
                        is StartupUiState.Ready -> LaundryAppShell(
                            selectedDestination = MainDestination.BERANDA,
                            onSelectDestination = {},
                            homeUiState = HomeUiState(configuredBusinessName = state.business.businessName),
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
            assertNotNull("Expected Compose RootForTest to be attached", rootForTest)

            val tags = mutableSetOf<String>()
            collectTags(rootForTest!!.semanticsOwner.unmergedRootSemanticsNode, tags)
            return tags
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

    private fun sampleOwner(businessId: String): User = User(
        id = "user-1",
        businessId = businessId,
        displayName = "Nizam",
        phone = "081234567890",
        role = UserRole.OWNER,
        status = UserStatus.ACTIVE,
        createdAt = 1_735_689_600_000L,
        lastLoginAt = null
    )

    private class FakeOnboardingRepository(
        var startupStatusResult: StartupSetupStatus,
        var submitResult: InitialSetupResult? = null,
        var deferredSubmitResult: CompletableDeferred<InitialSetupResult>? = null
    ) : OnboardingRepository {

        val submitCalls = AtomicInteger(0)

        override suspend fun checkStartupStatus(): StartupSetupStatus = startupStatusResult

        override suspend fun submitInitialSetup(input: InitialSetupInput): InitialSetupResult {
            submitCalls.incrementAndGet()
            deferredSubmitResult?.let { return it.await() }
            return submitResult ?: error("submitResult not configured")
        }

        override suspend fun completeOwnerSetupForExistingBusiness(
            input: CompleteOwnerSetupInput
        ): InitialSetupResult {
            submitCalls.incrementAndGet()
            deferredSubmitResult?.let { return it.await() }
            return submitResult ?: error("submitResult not configured")
        }

        override suspend fun verifyActiveOwnerPin(pin: String): OwnerPinAuthResult {
            return OwnerPinAuthResult.InvalidCredentials
        }
    }
}
