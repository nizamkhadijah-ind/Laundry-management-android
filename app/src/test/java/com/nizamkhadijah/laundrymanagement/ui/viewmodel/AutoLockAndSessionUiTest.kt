package com.nizamkhadijah.laundrymanagement.ui.viewmodel

import android.content.Context
import android.os.Looper
import android.view.View
import android.view.ViewGroup
import androidx.activity.ComponentActivity
import androidx.compose.ui.node.RootForTest
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.semantics.SemanticsNode
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.nizamkhadijah.laundrymanagement.R
import com.nizamkhadijah.laundrymanagement.data.local.database.AppDatabase
import com.nizamkhadijah.laundrymanagement.data.local.database.DatabaseOperationCoordinator
import com.nizamkhadijah.laundrymanagement.data.local.entity.UserEntity
import com.nizamkhadijah.laundrymanagement.data.repository.DeviceRepositoryImpl
import com.nizamkhadijah.laundrymanagement.data.repository.OnboardingRepositoryImpl
import com.nizamkhadijah.laundrymanagement.data.repository.SecuritySettingsRepositoryImpl
import com.nizamkhadijah.laundrymanagement.data.repository.UserSessionRepository
import com.nizamkhadijah.laundrymanagement.data.repository.UserSessionRepositoryImpl
import com.nizamkhadijah.laundrymanagement.domain.model.AutoLockDurationOption
import com.nizamkhadijah.laundrymanagement.domain.model.AutoLockSettings
import com.nizamkhadijah.laundrymanagement.domain.model.AutoLockSettingsResult
import com.nizamkhadijah.laundrymanagement.domain.model.SessionActionResult
import com.nizamkhadijah.laundrymanagement.domain.model.UserRole
import com.nizamkhadijah.laundrymanagement.domain.model.UserSessionStatus
import com.nizamkhadijah.laundrymanagement.domain.model.UserStatus
import com.nizamkhadijah.laundrymanagement.domain.security.AppLockCoordinator
import com.nizamkhadijah.laundrymanagement.domain.security.AutoLockTriggerReason
import com.nizamkhadijah.laundrymanagement.domain.security.IdleTimerScheduler
import com.nizamkhadijah.laundrymanagement.domain.security.InMemoryInstallationIdentityStore
import com.nizamkhadijah.laundrymanagement.domain.security.PinHasher
import com.nizamkhadijah.laundrymanagement.domain.security.ProcessAuthSessionStore
import com.nizamkhadijah.laundrymanagement.ui.navigation.LaundryAppShell
import com.nizamkhadijah.laundrymanagement.ui.navigation.MainDestination
import com.nizamkhadijah.laundrymanagement.ui.screens.PinLoginScreen
import com.nizamkhadijah.laundrymanagement.ui.theme.LaundryManagementTheme
import java.io.File
import java.util.UUID
import java.util.concurrent.atomic.AtomicLong
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.ViewModelStore
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestCoroutineScheduler
import kotlinx.coroutines.test.TestDispatcher
import kotlinx.coroutines.test.TestScope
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

@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], qualifiers = "w411dp-h1200dp")
class AutoLockAndSessionUiTest {

    private lateinit var testScheduler: TestCoroutineScheduler
    private lateinit var testDispatcher: TestDispatcher
    private lateinit var context: Context

    @Before
    fun setUp() {
        testScheduler = TestCoroutineScheduler()
        testDispatcher = StandardTestDispatcher(testScheduler)
        Dispatchers.setMain(testDispatcher)
        context = ApplicationProvider.getApplicationContext()
    }

    @After
    fun tearDown() {
        try {
            testScheduler.advanceUntilIdle()
            Shadows.shadowOf(Looper.getMainLooper()).idle()
        } finally {
            Dispatchers.resetMain()
        }
    }

    @Test
    fun `M1_04_AppLockCoordinator enforces independent idle and background policies without wall-clock spoofing`() {
        val monoClock = AtomicLong(10_000L)
        val coordinator = AppLockCoordinator(monotonicClockMillis = { monoClock.get() })

        coordinator.onSessionActivated()
        assertEquals(300_000L, coordinator.remainingIdleMillis())

        monoClock.addAndGet(240_000L)
        assertNull(coordinator.evaluateIdleTimeout())
        coordinator.onUserActivity()
        assertEquals(300_000L, coordinator.remainingIdleMillis())

        monoClock.addAndGet(299_000L)
        assertNull(coordinator.evaluateIdleTimeout())

        monoClock.addAndGet(1_000L)
        assertEquals(AutoLockTriggerReason.IDLE_TIMEOUT, coordinator.evaluateIdleTimeout())

        coordinator.updateSettings(
            AutoLockSettings(
                idleTimeout = AutoLockDurationOption.NEVER,
                backgroundTimeout = AutoLockDurationOption.TEN_MINUTES
            )
        )
        coordinator.onSessionActivated()
        assertNull(coordinator.remainingIdleMillis())
        monoClock.addAndGet(3_600_000L)
        assertNull(coordinator.evaluateIdleTimeout())

        coordinator.onAppMovedToBackground()
        monoClock.addAndGet(599_000L)
        assertNull(coordinator.onAppReturnedToForeground())

        coordinator.onAppMovedToBackground()
        monoClock.addAndGet(600_000L)
        assertEquals(AutoLockTriggerReason.BACKGROUND_TIMEOUT, coordinator.onAppReturnedToForeground())
    }

    @Test
    fun `M1_04_idle auto-lock, background auto-lock, cold start under NEVER policy, and multi-user PinLoginScreen work end-to-end`() = runTest(testDispatcher) {
        val dbFile = File(context.cacheDir, "autolock_ui_${UUID.randomUUID()}.db")
        val walFile = File("${dbFile.absolutePath}-wal")
        val shmFile = File("${dbFile.absolutePath}-shm")
        val fastHasher = PinHasher.createForTesting(defaultIterations = 10_000, minAllowedIterations = 10_000)

        try {
            val db = Room.databaseBuilder(context, AppDatabase::class.java, dbFile.absolutePath)
                .allowMainThreadQueries()
                .setQueryExecutor { it.run() }
                .setTransactionExecutor { it.run() }
                .addMigrations(
                    AppDatabase.MIGRATION_1_2,
                    AppDatabase.MIGRATION_2_3,
                    AppDatabase.MIGRATION_3_4,
                    AppDatabase.MIGRATION_4_5,
                    AppDatabase.MIGRATION_5_6
                )
                .build()
            val vm1Store = ViewModelStore()
            val vmColdStore = ViewModelStore()
            try {
                val monoClock = AtomicLong(1_000L)
                val utcClock = AtomicLong(1_735_689_600_000L)
                val sessionStore = ProcessAuthSessionStore()
                val installStore = InMemoryInstallationIdentityStore { "aaaaaaaa-aaaa-4aaa-8aaa-aaaaaaaaaaaa" }
                val coordinator = AppLockCoordinator(monotonicClockMillis = { monoClock.get() })
                val fakeScheduler = FakeIdleTimerScheduler()

                val onboardingRepo = OnboardingRepositoryImpl(db, fastHasher, testDispatcher, databaseOperationCoordinator = DatabaseOperationCoordinator(isMainThread = { false }))
                val deviceRepo = DeviceRepositoryImpl(
                    database = db,
                    installationIdentityStore = installStore,
                    ioDispatcher = testDispatcher,
                    utcTimeProvider = { utcClock.getAndIncrement() },
                    databaseOperationCoordinator = DatabaseOperationCoordinator(isMainThread = { false })
                )
                val sessionRepo = UserSessionRepositoryImpl(db, sessionStore, DatabaseOperationCoordinator(isMainThread = { false }), fastHasher, testDispatcher, { utcClock.getAndIncrement() })
                val settingsRepo = SecuritySettingsRepositoryImpl(
                    database = db,
                    sessionStore = sessionStore,
                    databaseOperationCoordinator = DatabaseOperationCoordinator(isMainThread = { false }),
                    ioDispatcher = testDispatcher,
                    utcTimeProvider = { utcClock.getAndIncrement() }
                )

                val vm1 = ViewModelProvider(
                    vm1Store,
                    OnboardingViewModel.Factory(
                        onboardingRepositoryProvider = { onboardingRepo },
                        sessionStoreProvider = { sessionStore },
                        deviceRepositoryProvider = { deviceRepo },
                        userSessionRepositoryProvider = { sessionRepo },
                        securitySettingsRepositoryProvider = { settingsRepo },
                        appLockCoordinatorProvider = { coordinator },
                        idleTimerSchedulerProvider = { fakeScheduler }
                    )
                )[OnboardingViewModel::class.java]
                awaitCondition { vm1.startupState.value is StartupUiState.NeedsFullSetup }

                vm1.onBusinessNameChanged("Zamira Wash")
                vm1.onOwnerNameChanged("Nizam")
                vm1.onPinChanged("123456")
                vm1.onConfirmPinChanged("123456")
                vm1.submitSetup()
                awaitCondition { vm1.startupState.value is StartupUiState.Ready }

                val business = (vm1.startupState.value as StartupUiState.Ready).business
                val owner = (vm1.startupState.value as StartupUiState.Ready).activeUser

                val empHash = fastHasher.hashPin("654321")
                val empId = UUID.randomUUID().toString()
                db.userDao().insert(
                    UserEntity(
                        id = empId,
                        businessId = business.id,
                        displayName = "Kasir Budi",
                        phone = null,
                        pinHash = empHash.pinHash,
                        pinSalt = empHash.pinSalt,
                        role = UserRole.EMPLOYEE.name,
                        status = UserStatus.ACTIVE.name,
                        createdAt = utcClock.get(),
                        lastLoginAt = null
                    )
                )

                vm1.updateIdleAutoLockOption(AutoLockDurationOption.NEVER)
                vm1.updateBackgroundAutoLockOption(AutoLockDurationOption.NEVER)
                awaitCondition {
                    val s = vm1.startupState.value as? StartupUiState.Ready
                    s?.autoLockSettings == AutoLockSettings(AutoLockDurationOption.NEVER, AutoLockDurationOption.NEVER)
                }

                // Tear down prior process ViewModel cleanly before simulating cold start
                vm1Store.clear()
                testScheduler.advanceUntilIdle()

                // Cold start / fresh process STILL requires PIN even though both policies are NEVER
                val coldSessionStore = ProcessAuthSessionStore()
                val coldCoordinator = AppLockCoordinator(monotonicClockMillis = { monoClock.get() })
                val coldSessionRepo = UserSessionRepositoryImpl(db, coldSessionStore, DatabaseOperationCoordinator(isMainThread = { false }), fastHasher, testDispatcher, { utcClock.getAndIncrement() })
                val coldSettingsRepo = SecuritySettingsRepositoryImpl(
                    database = db,
                    sessionStore = coldSessionStore,
                    databaseOperationCoordinator = DatabaseOperationCoordinator(isMainThread = { false }),
                    ioDispatcher = testDispatcher,
                    utcTimeProvider = { utcClock.getAndIncrement() }
                )
                val vmCold = ViewModelProvider(
                    vmColdStore,
                    OnboardingViewModel.Factory(
                        onboardingRepositoryProvider = { onboardingRepo },
                        sessionStoreProvider = { coldSessionStore },
                        deviceRepositoryProvider = { deviceRepo },
                        userSessionRepositoryProvider = { coldSessionRepo },
                        securitySettingsRepositoryProvider = { coldSettingsRepo },
                        appLockCoordinatorProvider = { coldCoordinator },
                        idleTimerSchedulerProvider = { fakeScheduler }
                    )
                )[OnboardingViewModel::class.java]
                awaitCondition { vmCold.startupState.value is StartupUiState.NeedsPinLogin }
                val coldLogin = vmCold.startupState.value as StartupUiState.NeedsPinLogin
                assertEquals(PinLockMode.COLD_START, coldLogin.lockMode)
                assertEquals(2, coldLogin.availableUsers.size)

                val loginTags = renderStateTags(coldLogin)
                assertTrue(loginTags.contains("pin_login_user_selector"))
                assertTrue(loginTags.contains("pin_user_option_${owner.id}"))
                assertTrue(loginTags.contains("pin_user_option_$empId"))

                "123456".forEach { vmCold.onLoginPinDigitPressed(it) }
                vmCold.submitPinLogin()
                awaitCondition { vmCold.startupState.value is StartupUiState.Ready }

                vmCold.updateIdleAutoLockOption(AutoLockDurationOption.FIVE_MINUTES)
                vmCold.updateBackgroundAutoLockOption(AutoLockDurationOption.TEN_MINUTES)
                awaitCondition {
                    val s = vmCold.startupState.value as? StartupUiState.Ready
                    s?.autoLockSettings == AutoLockSettings(
                        idleTimeout = AutoLockDurationOption.FIVE_MINUTES,
                        backgroundTimeout = AutoLockDurationOption.TEN_MINUTES
                    )
                }

                monoClock.addAndGet(300_000L)
                vmCold.checkIdleTimeoutNow()
                awaitCondition { vmCold.startupState.value is StartupUiState.NeedsPinLogin }
                assertEquals(PinLockMode.IDLE_TIMEOUT, (vmCold.startupState.value as StartupUiState.NeedsPinLogin).lockMode)

                "123456".forEach { vmCold.onLoginPinDigitPressed(it) }
                vmCold.submitPinLogin()
                awaitCondition { vmCold.startupState.value is StartupUiState.Ready }

                coldCoordinator.onAppMovedToBackground()
                monoClock.addAndGet(600_000L)
                coldCoordinator.onAppReturnedToForeground()
                awaitCondition { vmCold.startupState.value is StartupUiState.NeedsPinLogin }
                assertEquals(PinLockMode.BACKGROUND_TIMEOUT, (vmCold.startupState.value as StartupUiState.NeedsPinLogin).lockMode)

                "123456".forEach { vmCold.onLoginPinDigitPressed(it) }
                vmCold.submitPinLogin()
                awaitCondition { vmCold.startupState.value is StartupUiState.Ready }
                val ownerSessionId = (vmCold.startupState.value as StartupUiState.Ready).currentSession!!.id

                // Switch User A -> B -> A preserves A's session ID and resumes LOCKED session
                vmCold.initiateSwitchUser()
                awaitCondition { vmCold.startupState.value is StartupUiState.NeedsPinLogin }
                assertEquals(PinLockMode.SWITCH_USER, (vmCold.startupState.value as StartupUiState.NeedsPinLogin).lockMode)
                assertEquals(UserSessionStatus.LOCKED, coldSessionRepo.getSessionById(ownerSessionId)?.status)

                vmCold.selectPinLoginUser(empId)
                "654321".forEach { vmCold.onLoginPinDigitPressed(it) }
                vmCold.submitPinLogin()
                awaitCondition { vmCold.startupState.value is StartupUiState.Ready }
                val readyEmployee = vmCold.startupState.value as StartupUiState.Ready
                assertEquals(empId, readyEmployee.activeUser.id)
                val empSessionId = readyEmployee.currentSession!!.id

                // Switch back B -> A through UI/ViewModel
                vmCold.initiateSwitchUser()
                awaitCondition { vmCold.startupState.value is StartupUiState.NeedsPinLogin }
                vmCold.selectPinLoginUser(owner.id)
                "123456".forEach { vmCold.onLoginPinDigitPressed(it) }
                vmCold.submitPinLogin()
                awaitCondition { vmCold.startupState.value is StartupUiState.Ready }
                val readyOwnerAgain = vmCold.startupState.value as StartupUiState.Ready
                assertEquals(owner.id, readyOwnerAgain.activeUser.id)
                assertEquals(ownerSessionId, readyOwnerAgain.currentSession!!.id)
                assertEquals(UserSessionStatus.LOCKED, coldSessionRepo.getSessionById(empSessionId)?.status)

                // Switch back A -> B to test EMPLOYEE UI restrictions & logout
                vmCold.initiateSwitchUser()
                awaitCondition { vmCold.startupState.value is StartupUiState.NeedsPinLogin }
                vmCold.selectPinLoginUser(empId)
                "654321".forEach { vmCold.onLoginPinDigitPressed(it) }
                vmCold.submitPinLogin()
                awaitCondition { vmCold.startupState.value is StartupUiState.Ready }
                val readyEmployeeAgain = vmCold.startupState.value as StartupUiState.Ready
                assertEquals(empSessionId, readyEmployeeAgain.currentSession!!.id)

                val moreTags = renderReadyMoreRoot(readyEmployeeAgain, vmCold)
                assertTrue(moreTags.contains("more_session_security_card"))
                assertTrue(moreTags.contains("more_autolock_owner_only_notice"))

                vmCold.updateIdleAutoLockOption(AutoLockDurationOption.TEN_MINUTES)
                awaitCondition {
                    (vmCold.startupState.value as? StartupUiState.Ready)?.settingsFeedbackMessage != null
                }
                val savedResult = coldSettingsRepo.getAutoLockSettings(business.id)
                assertEquals(AutoLockDurationOption.FIVE_MINUTES, savedResult.idleTimeout)

                // Logout ends employee session and prevents back bypass
                vmCold.logoutCurrentSession()
                awaitCondition { vmCold.startupState.value is StartupUiState.NeedsPinLogin }
                assertEquals(PinLockMode.LOGGED_OUT, (vmCold.startupState.value as StartupUiState.NeedsPinLogin).lockMode)
                assertEquals(UserSessionStatus.ENDED, coldSessionRepo.getSessionById(empSessionId)?.status)
                assertEquals(
                    AutoLockSettingsResult.UnauthenticatedSession,
                    coldSettingsRepo.updateIdleAutoLock(business.id, AutoLockDurationOption.NEVER)
                )
            } finally {
                vm1Store.clear()
                vmColdStore.clear()
                testScheduler.advanceUntilIdle()
                db.close()
            }
        } finally {
            dbFile.delete()
            walFile.delete()
            shmFile.delete()
        }
    }

    @Test
    fun `M1_04_audit_lock and logout database failures stay fail-closed, show error feedback, and preserve session history`() = runTest(testDispatcher) {
        val dbFile = File(context.cacheDir, "session_fail_ui_${UUID.randomUUID()}.db")
        val walFile = File("${dbFile.absolutePath}-wal")
        val shmFile = File("${dbFile.absolutePath}-shm")
        val fastHasher = PinHasher.createForTesting(defaultIterations = 10_000, minAllowedIterations = 10_000)

        try {
            val db = Room.databaseBuilder(context, AppDatabase::class.java, dbFile.absolutePath)
                .allowMainThreadQueries()
                .setQueryExecutor { it.run() }
                .setTransactionExecutor { it.run() }
                .addMigrations(
                    AppDatabase.MIGRATION_1_2,
                    AppDatabase.MIGRATION_2_3,
                    AppDatabase.MIGRATION_3_4,
                    AppDatabase.MIGRATION_4_5,
                    AppDatabase.MIGRATION_5_6
                )
                .build()
            val vmStore = ViewModelStore()
            try {
                val utcClock = AtomicLong(1_735_689_600_000L)
                val monoClock = AtomicLong(1_000L)
                val sessionStore = ProcessAuthSessionStore()
                val installStore = InMemoryInstallationIdentityStore { "bbbbbbbb-bbbb-4bbb-8bbb-bbbbbbbbbbbb" }
                val coordinator = AppLockCoordinator(monotonicClockMillis = { monoClock.get() })
                val fakeScheduler = FakeIdleTimerScheduler()

                val onboardingRepo = OnboardingRepositoryImpl(db, fastHasher, testDispatcher, databaseOperationCoordinator = DatabaseOperationCoordinator(isMainThread = { false }))
                val deviceRepo = DeviceRepositoryImpl(
                    database = db,
                    installationIdentityStore = installStore,
                    ioDispatcher = testDispatcher,
                    utcTimeProvider = { utcClock.getAndIncrement() },
                    databaseOperationCoordinator = DatabaseOperationCoordinator(isMainThread = { false })
                )
                val realSessionRepo = UserSessionRepositoryImpl(db, sessionStore, DatabaseOperationCoordinator(isMainThread = { false }), fastHasher, testDispatcher, { utcClock.getAndIncrement() })
                val settingsRepo = SecuritySettingsRepositoryImpl(
                    database = db,
                    sessionStore = sessionStore,
                    databaseOperationCoordinator = DatabaseOperationCoordinator(isMainThread = { false }),
                    ioDispatcher = testDispatcher,
                    utcTimeProvider = { utcClock.getAndIncrement() }
                )

                var failLockWithError = false
                var failLogoutWithError = false
                val controllableSessionRepo = object : UserSessionRepository by realSessionRepo {
                    override suspend fun lockSession(sessionId: String, businessId: String): SessionActionResult {
                        if (failLockWithError) {
                            return SessionActionResult.DatabaseError("Simulasi kegagalan tulis lock ke database lokal")
                        }
                        return realSessionRepo.lockSession(sessionId, businessId)
                    }

                    override suspend fun logoutSession(sessionId: String, businessId: String): SessionActionResult {
                        if (failLogoutWithError) {
                            return SessionActionResult.DatabaseError("Simulasi kegagalan tulis logout ke database lokal")
                        }
                        return realSessionRepo.logoutSession(sessionId, businessId)
                    }
                }

                val vm = ViewModelProvider(
                    vmStore,
                    OnboardingViewModel.Factory(
                        onboardingRepositoryProvider = { onboardingRepo },
                        sessionStoreProvider = { sessionStore },
                        deviceRepositoryProvider = { deviceRepo },
                        userSessionRepositoryProvider = { controllableSessionRepo },
                        securitySettingsRepositoryProvider = { settingsRepo },
                        appLockCoordinatorProvider = { coordinator },
                        idleTimerSchedulerProvider = { fakeScheduler }
                    )
                )[OnboardingViewModel::class.java]
                awaitCondition { vm.startupState.value is StartupUiState.NeedsFullSetup }

                vm.onBusinessNameChanged("Zamira FailSafe")
                vm.onOwnerNameChanged("Nizam")
                vm.onPinChanged("123456")
                vm.onConfirmPinChanged("123456")
                vm.submitSetup()
                awaitCondition { vm.startupState.value is StartupUiState.Ready }

                val initialReady = vm.startupState.value as StartupUiState.Ready
                val businessId = initialReady.business.id
                val sessionId = initialReady.currentSession!!.id

                // 1. Database failure during manual lock -> fail-closed, clears in-memory session, shows error banner, keeps DB history
                failLockWithError = true
                vm.lockCurrentSession()
                awaitCondition { vm.startupState.value is StartupUiState.NeedsPinLogin }

                assertNull(sessionStore.getAuthenticatedSession())
                val lockErrorState = vm.startupState.value as StartupUiState.NeedsPinLogin
                assertEquals(PinLockMode.SESSION_ERROR, lockErrorState.lockMode)
                assertNull(lockErrorState.lockedSessionId)
                assertEquals(PinLoginErrorType.DATABASE_ERROR, lockErrorState.loginState.errorType)
                assertEquals("Simulasi kegagalan tulis lock ke database lokal", lockErrorState.loginState.errorMessageOverride)
                assertEquals(1, realSessionRepo.getSessionsForBusiness(businessId).size)

                val lockErrorRendered = renderStateTagsAndTexts(lockErrorState)
                assertTrue(lockErrorRendered.tags.contains("pin_login_error_banner"))
                assertTrue(lockErrorRendered.texts.contains("Simulasi kegagalan tulis lock ke database lokal"))

                // Re-authenticate once DB recovers
                failLockWithError = false
                "123456".forEach { vm.onLoginPinDigitPressed(it) }
                vm.submitPinLogin()
                awaitCondition { vm.startupState.value is StartupUiState.Ready }

                // 2. Database failure during logout -> MUST NOT claim LOGGED_OUT success, stays fail-closed, keeps DB session history
                failLogoutWithError = true
                vm.logoutCurrentSession()
                awaitCondition { vm.startupState.value is StartupUiState.NeedsPinLogin }

                assertNull(sessionStore.getAuthenticatedSession())
                val logoutErrorState = vm.startupState.value as StartupUiState.NeedsPinLogin
                assertEquals(PinLockMode.SESSION_ERROR, logoutErrorState.lockMode)
                assertNull(logoutErrorState.lockedSessionId)
                assertEquals(PinLoginErrorType.DATABASE_ERROR, logoutErrorState.loginState.errorType)
                assertEquals("Simulasi kegagalan tulis logout ke database lokal", logoutErrorState.loginState.errorMessageOverride)
                assertTrue(realSessionRepo.getSessionsForBusiness(businessId).any { it.id == sessionId })

                val logoutErrorRendered = renderStateTagsAndTexts(logoutErrorState)
                assertTrue(logoutErrorRendered.tags.contains("pin_login_error_banner"))
                assertTrue(logoutErrorRendered.texts.contains("Simulasi kegagalan tulis logout ke database lokal"))
                assertFalse(
                    logoutErrorRendered.texts.contains(context.getString(R.string.pin_lock_subtitle_logout))
                )
            } finally {
                vmStore.clear()
                testScheduler.advanceUntilIdle()
                db.close()
            }
        } finally {
            dbFile.delete()
            walFile.delete()
            shmFile.delete()
        }
    }

    private class FakeIdleTimerScheduler : IdleTimerScheduler {
        var pendingDelayMillis: Long? = null
        var cancelledCount: Int = 0

        override fun schedule(delayMillis: Long, action: () -> Unit) {
            pendingDelayMillis = delayMillis
        }

        override fun cancel() {
            pendingDelayMillis = null
            cancelledCount++
        }
    }

    private fun TestScope.awaitCondition(predicate: () -> Boolean) {
        repeat(400) {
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

    private fun renderStateTags(state: StartupUiState.NeedsPinLogin): Set<String> {
        return renderStateTagsAndTexts(state).tags
    }

    private fun renderStateTagsAndTexts(state: StartupUiState.NeedsPinLogin): RenderedTree {
        val controller = Robolectric.buildActivity(ComponentActivity::class.java).setup()
        var renderedView: ComposeView? = null
        try {
            val activity = controller.get()
            val composeView = ComposeView(activity).also { renderedView = it }
            composeView.setContent {
                LaundryManagementTheme {
                    PinLoginScreen(
                        business = state.business,
                        owner = state.owner,
                        loginState = state.loginState,
                        onDigitPress = {},
                        onBackspace = {},
                        onClear = {},
                        onConfirm = {},
                        availableUsers = state.availableUsers,
                        lockMode = state.lockMode,
                        onSelectUser = {}
                    )
                }
            }
            activity.setContentView(composeView)
            Shadows.shadowOf(Looper.getMainLooper()).idle()
            val root = findRootForTest(composeView)!!.semanticsOwner.unmergedRootSemanticsNode
            val tags = mutableSetOf<String>()
            val texts = mutableSetOf<String>()
            collectTagsAndTexts(root, tags, texts)
            return RenderedTree(tags = tags, texts = texts)
        } finally {
            renderedView?.disposeComposition()
            controller.pause().stop().destroy()
            Shadows.shadowOf(Looper.getMainLooper()).idle()
        }
    }

    private fun renderReadyMoreRoot(
        ready: StartupUiState.Ready,
        viewModel: OnboardingViewModel
    ): Set<String> {
        val controller = Robolectric.buildActivity(ComponentActivity::class.java).setup()
        var renderedView: ComposeView? = null
        try {
            val activity = controller.get()
            val composeView = ComposeView(activity).also { renderedView = it }
            composeView.setContent {
                LaundryManagementTheme {
                    LaundryAppShell(
                        selectedDestination = MainDestination.LAINNYA,
                        onSelectDestination = {},
                        homeUiState = HomeUiState(configuredBusinessName = ready.business.businessName),
                        selectedOrderFilter = OrderFilter.ALL,
                        onSelectOrderFilter = {},
                        onOpenOrdersWithFilter = {},
                        customerSearchQuery = "",
                        onCustomerSearchQueryChange = {},
                        activeUser = ready.activeUser,
                        registeredDevice = ready.currentDevice,
                        activeSession = ready.currentSession,
                        autoLockSettings = ready.autoLockSettings,
                        settingsFeedbackMessage = ready.settingsFeedbackMessage,
                        onUserInteraction = viewModel::onUserInteraction,
                        onLockSession = viewModel::lockCurrentSession,
                        onSwitchUser = viewModel::initiateSwitchUser,
                        onLogout = viewModel::logoutCurrentSession,
                        onSelectIdleAutoLock = viewModel::updateIdleAutoLockOption,
                        onSelectBackgroundAutoLock = viewModel::updateBackgroundAutoLockOption
                    )
                }
            }
            activity.setContentView(composeView)
            Shadows.shadowOf(Looper.getMainLooper()).idle()
            val root = findRootForTest(composeView)!!.semanticsOwner.unmergedRootSemanticsNode
            val header = findNodeByTag(root, "more_autolock_card")
            assertNotNull("Expected collapsed Auto-Lock accordion card", header)
            val onClickAction = header!!.config.getOrNull(SemanticsActions.OnClick)?.action
            assertNotNull("Expected clickable Auto-Lock accordion card", onClickAction)
            onClickAction!!.invoke()
            Shadows.shadowOf(Looper.getMainLooper()).idleFor(java.time.Duration.ofMillis(100))
            Shadows.shadowOf(Looper.getMainLooper()).idle()
            val expandedRoot = findRootForTest(composeView)!!.semanticsOwner.unmergedRootSemanticsNode
            val tags = mutableSetOf<String>()
            collectTags(expandedRoot, tags)
            val chip5m = findNodeByTag(expandedRoot, "idle_autolock_option_5m")
            assertNotNull("Expected idle_autolock_option_5m chip", chip5m)
            assertTrue(chip5m!!.config.getOrNull(SemanticsProperties.Disabled) != null)
            return tags
        } finally {
            renderedView?.disposeComposition()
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

    private fun collectTags(node: SemanticsNode, out: MutableSet<String>) {
        node.config.getOrNull(SemanticsProperties.TestTag)?.let { out.add(it) }
        node.children.forEach { child -> collectTags(child, out) }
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

    private fun findNodeByTag(node: SemanticsNode, tag: String): SemanticsNode? {
        if (node.config.getOrNull(SemanticsProperties.TestTag) == tag) return node
        for (child in node.children) {
            val found = findNodeByTag(child, tag)
            if (found != null) return found
        }
        return null
    }
}
