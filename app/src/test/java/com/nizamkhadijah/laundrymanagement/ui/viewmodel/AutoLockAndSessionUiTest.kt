package com.nizamkhadijah.laundrymanagement.ui.viewmodel

import android.content.Context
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
import com.nizamkhadijah.laundrymanagement.data.local.entity.UserEntity
import com.nizamkhadijah.laundrymanagement.data.repository.DeviceRepositoryImpl
import com.nizamkhadijah.laundrymanagement.data.repository.OnboardingRepositoryImpl
import com.nizamkhadijah.laundrymanagement.data.repository.SecuritySettingsRepositoryImpl
import com.nizamkhadijah.laundrymanagement.data.repository.UserSessionRepositoryImpl
import com.nizamkhadijah.laundrymanagement.domain.model.AutoLockDurationOption
import com.nizamkhadijah.laundrymanagement.domain.model.AutoLockSettings
import com.nizamkhadijah.laundrymanagement.domain.model.AutoLockSettingsResult
import com.nizamkhadijah.laundrymanagement.domain.model.UserRole
import com.nizamkhadijah.laundrymanagement.domain.model.UserSessionStatus
import com.nizamkhadijah.laundrymanagement.domain.model.UserStatus
import com.nizamkhadijah.laundrymanagement.domain.security.AppLockCoordinator
import com.nizamkhadijah.laundrymanagement.domain.security.AutoLockTriggerReason
import com.nizamkhadijah.laundrymanagement.domain.security.IdleTimerScheduler
import com.nizamkhadijah.laundrymanagement.domain.security.InMemoryInstallationIdentityStore
import com.nizamkhadijah.laundrymanagement.domain.security.InMemorySecurityLockSettingsStore
import com.nizamkhadijah.laundrymanagement.domain.security.PinHasher
import com.nizamkhadijah.laundrymanagement.domain.security.ProcessAuthSessionStore
import com.nizamkhadijah.laundrymanagement.ui.navigation.LaundryAppShell
import com.nizamkhadijah.laundrymanagement.ui.navigation.MainDestination
import com.nizamkhadijah.laundrymanagement.ui.screens.PinLoginScreen
import com.nizamkhadijah.laundrymanagement.ui.theme.LaundryManagementTheme
import java.io.File
import java.util.UUID
import java.util.concurrent.atomic.AtomicLong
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

    private val testDispatcher = StandardTestDispatcher()
    private lateinit var context: Context

    @Before
    fun setUp() {
        Dispatchers.setMain(testDispatcher)
        context = ApplicationProvider.getApplicationContext()
    }

    @After
    fun tearDown() {
        Dispatchers.resetMain()
    }

    @Test
    fun `M1_04_AppLockCoordinator enforces independent idle and background policies without wall-clock spoofing`() {
        val monoClock = AtomicLong(10_000L)
        val coordinator = AppLockCoordinator(monotonicClockMillis = { monoClock.get() })

        // Default: 5 minutes both
        coordinator.onSessionActivated()
        assertEquals(300_000L, coordinator.remainingIdleMillis())

        // Activity at +4 minutes resets idle deadline
        monoClock.addAndGet(240_000L)
        assertNull(coordinator.evaluateIdleTimeout())
        coordinator.onUserActivity()
        assertEquals(300_000L, coordinator.remainingIdleMillis())

        // +4m59s after activity -> still unlocked
        monoClock.addAndGet(299_000L)
        assertNull(coordinator.evaluateIdleTimeout())

        // +1s -> reaches 5 minutes -> IDLE_TIMEOUT
        monoClock.addAndGet(1_000L)
        assertEquals(AutoLockTriggerReason.IDLE_TIMEOUT, coordinator.evaluateIdleTimeout())

        // Policy NEVER for idle, 10 minutes for background -> idle never fires, background fires at 10m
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

        // Background < 10 minutes stays unlocked
        coordinator.onAppMovedToBackground()
        monoClock.addAndGet(599_000L)
        assertNull(coordinator.onAppReturnedToForeground())

        // Background >= 10 minutes locks with BACKGROUND_TIMEOUT
        coordinator.onAppMovedToBackground()
        monoClock.addAndGet(600_000L)
        assertEquals(AutoLockTriggerReason.BACKGROUND_TIMEOUT, coordinator.onAppReturnedToForeground())
    }

    @Test
    fun `M1_04_idle auto-lock, background auto-lock, cold start under NEVER policy, and multi-user PinLoginScreen work end-to-end`() = runTest {
        val dbFile = File(context.cacheDir, "autolock_ui_${UUID.randomUUID()}.db")
        val walFile = File("${dbFile.absolutePath}-wal")
        val shmFile = File("${dbFile.absolutePath}-shm")
        val fastHasher = PinHasher.createForTesting(defaultIterations = 10_000, minAllowedIterations = 10_000)

        try {
            val db = Room.databaseBuilder(context, AppDatabase::class.java, dbFile.absolutePath)
                .addMigrations(AppDatabase.MIGRATION_1_2, AppDatabase.MIGRATION_2_3, AppDatabase.MIGRATION_3_4)
                .build()
            try {
                val monoClock = AtomicLong(1_000L)
                val utcClock = AtomicLong(1_735_689_600_000L)
                val sessionStore = ProcessAuthSessionStore()
                val installStore = InMemoryInstallationIdentityStore { "aaaaaaaa-aaaa-4aaa-8aaa-aaaaaaaaaaaa" }
                val settingsStore = InMemorySecurityLockSettingsStore()
                val coordinator = AppLockCoordinator(monotonicClockMillis = { monoClock.get() })
                val fakeScheduler = FakeIdleTimerScheduler()

                val onboardingRepo = OnboardingRepositoryImpl(db, fastHasher, Dispatchers.IO)
                val deviceRepo = DeviceRepositoryImpl(db, installStore, Dispatchers.IO, { utcClock.getAndIncrement() })
                val sessionRepo = UserSessionRepositoryImpl(db, sessionStore, fastHasher, Dispatchers.IO, { utcClock.getAndIncrement() })
                val settingsRepo = SecuritySettingsRepositoryImpl(db, sessionStore, settingsStore, Dispatchers.IO)

                val vm1 = OnboardingViewModel(
                    onboardingRepository = onboardingRepo,
                    sessionStore = sessionStore,
                    deviceRepository = deviceRepo,
                    userSessionRepository = sessionRepo,
                    securitySettingsRepository = settingsRepo,
                    appLockCoordinator = coordinator,
                    idleTimerScheduler = fakeScheduler
                )
                awaitCondition { vm1.startupState.value is StartupUiState.NeedsFullSetup }

                vm1.onBusinessNameChanged("Zamira Wash")
                vm1.onOwnerNameChanged("Nizam")
                vm1.onPinChanged("123456")
                vm1.onConfirmPinChanged("123456")
                vm1.submitSetup()
                awaitCondition { vm1.startupState.value is StartupUiState.Ready }

                val business = (vm1.startupState.value as StartupUiState.Ready).business
                val owner = (vm1.startupState.value as StartupUiState.Ready).activeUser

                // Seed an active EMPLOYEE user in the same business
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

                // OWNER sets both auto-lock policies to NEVER
                vm1.updateIdleAutoLockOption(AutoLockDurationOption.NEVER)
                vm1.updateBackgroundAutoLockOption(AutoLockDurationOption.NEVER)
                awaitCondition {
                    val s = vm1.startupState.value as? StartupUiState.Ready
                    s?.autoLockSettings == AutoLockSettings(AutoLockDurationOption.NEVER, AutoLockDurationOption.NEVER)
                }

                // Cold start / fresh process STILL requires PIN even though both policies are NEVER
                val coldSessionStore = ProcessAuthSessionStore()
                val coldCoordinator = AppLockCoordinator(monotonicClockMillis = { monoClock.get() })
                val coldSessionRepo = UserSessionRepositoryImpl(db, coldSessionStore, fastHasher, Dispatchers.IO, { utcClock.getAndIncrement() })
                val coldSettingsRepo = SecuritySettingsRepositoryImpl(db, coldSessionStore, settingsStore, Dispatchers.IO)
                val vmCold = OnboardingViewModel(
                    onboardingRepository = onboardingRepo,
                    sessionStore = coldSessionStore,
                    deviceRepository = deviceRepo,
                    userSessionRepository = coldSessionRepo,
                    securitySettingsRepository = coldSettingsRepo,
                    appLockCoordinator = coldCoordinator,
                    idleTimerScheduler = fakeScheduler
                )
                awaitCondition { vmCold.startupState.value is StartupUiState.NeedsPinLogin }
                val coldLogin = vmCold.startupState.value as StartupUiState.NeedsPinLogin
                assertEquals(PinLockMode.COLD_START, coldLogin.lockMode)
                assertEquals(2, coldLogin.availableUsers.size)

                // Verify PinLoginScreen displays user switcher chips for multi-user
                val loginTags = renderStateTags(coldLogin)
                assertTrue(loginTags.contains("pin_login_user_selector"))
                assertTrue(loginTags.contains("pin_user_option_${owner.id}"))
                assertTrue(loginTags.contains("pin_user_option_$empId"))

                // Unlock as OWNER
                "123456".forEach { vmCold.onLoginPinDigitPressed(it) }
                vmCold.submitPinLogin()
                awaitCondition { vmCold.startupState.value is StartupUiState.Ready }

                // Set idle to 5m, background to 10m
                vmCold.updateIdleAutoLockOption(AutoLockDurationOption.FIVE_MINUTES)
                vmCold.updateBackgroundAutoLockOption(AutoLockDurationOption.TEN_MINUTES)
                awaitCondition {
                    val s = vmCold.startupState.value as? StartupUiState.Ready
                    s?.autoLockSettings?.idleTimeout == AutoLockDurationOption.FIVE_MINUTES
                }

                // Trigger IDLE timeout at +5m
                monoClock.addAndGet(300_000L)
                vmCold.checkIdleTimeoutNow()
                awaitCondition { vmCold.startupState.value is StartupUiState.NeedsPinLogin }
                assertEquals(PinLockMode.IDLE_TIMEOUT, (vmCold.startupState.value as StartupUiState.NeedsPinLogin).lockMode)

                // Unlock again
                "123456".forEach { vmCold.onLoginPinDigitPressed(it) }
                vmCold.submitPinLogin()
                awaitCondition { vmCold.startupState.value is StartupUiState.Ready }

                // Background >= 10m -> BACKGROUND_TIMEOUT
                coldCoordinator.onAppMovedToBackground()
                monoClock.addAndGet(600_000L)
                coldCoordinator.onAppReturnedToForeground()
                awaitCondition { vmCold.startupState.value is StartupUiState.NeedsPinLogin }
                assertEquals(PinLockMode.BACKGROUND_TIMEOUT, (vmCold.startupState.value as StartupUiState.NeedsPinLogin).lockMode)

                // Unlock then Switch User to Employee
                "123456".forEach { vmCold.onLoginPinDigitPressed(it) }
                vmCold.submitPinLogin()
                awaitCondition { vmCold.startupState.value is StartupUiState.Ready }
                val ownerSessionId = (vmCold.startupState.value as StartupUiState.Ready).currentSession!!.id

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

                // Verify MoreScreen disables auto-lock editing for EMPLOYEE & shows owner-only notice
                val moreTags = renderReadyMoreRoot(readyEmployee, vmCold)
                assertTrue(moreTags.contains("more_session_security_card"))
                assertTrue(moreTags.contains("more_autolock_owner_only_notice"))

                // Employee cannot modify auto-lock via ViewModel either
                vmCold.updateIdleAutoLockOption(AutoLockDurationOption.TEN_MINUTES)
                awaitCondition {
                    (vmCold.startupState.value as? StartupUiState.Ready)?.settingsFeedbackMessage != null
                }
                val savedResult = settingsStore.getSettings(business.id)
                assertEquals(AutoLockDurationOption.FIVE_MINUTES, savedResult.idleTimeout)

                // Logout ends employee session and prevents back bypass
                val empSessionId = (vmCold.startupState.value as StartupUiState.Ready).currentSession!!.id
                vmCold.logoutCurrentSession()
                awaitCondition { vmCold.startupState.value is StartupUiState.NeedsPinLogin }
                assertEquals(PinLockMode.LOGGED_OUT, (vmCold.startupState.value as StartupUiState.NeedsPinLogin).lockMode)
                assertEquals(UserSessionStatus.ENDED, coldSessionRepo.getSessionById(empSessionId)?.status)
                assertEquals(AutoLockSettingsResult.UnauthenticatedSession, coldSettingsRepo.updateIdleAutoLock(business.id, AutoLockDurationOption.NEVER))
            } finally {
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
        repeat(200) {
            advanceUntilIdle()
            if (predicate()) return
            Thread.sleep(15)
        }
        advanceUntilIdle()
        assertTrue("Condition was not satisfied before timeout", predicate())
    }

    private fun renderStateTags(state: StartupUiState.NeedsPinLogin): Set<String> {
        val controller = Robolectric.buildActivity(ComponentActivity::class.java).setup()
        try {
            val activity = controller.get()
            val composeView = ComposeView(activity)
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
            val root = findRootForTest(composeView)!!
            val tags = mutableSetOf<String>()
            collectTags(root.semanticsOwner.unmergedRootSemanticsNode, tags)
            return tags
        } finally {
            controller.pause().stop().destroy()
        }
    }

    private fun renderReadyMoreRoot(
        ready: StartupUiState.Ready,
        viewModel: OnboardingViewModel
    ): Set<String> {
        val controller = Robolectric.buildActivity(ComponentActivity::class.java).setup()
        try {
            val activity = controller.get()
            val composeView = ComposeView(activity)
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
            val tags = mutableSetOf<String>()
            collectTags(root, tags)
            val chip5m = findNodeByTag(root, "idle_autolock_option_5m")
            assertNotNull("Expected idle_autolock_option_5m chip", chip5m)
            assertTrue(chip5m!!.config.getOrNull(SemanticsProperties.Disabled) != null)
            return tags
        } finally {
            controller.pause().stop().destroy()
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
}
