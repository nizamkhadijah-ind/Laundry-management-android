package com.nizamkhadijah.laundrymanagement.data.repository

import android.content.Context
import android.os.Looper
import android.view.View
import android.view.ViewGroup
import androidx.activity.ComponentActivity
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
import com.nizamkhadijah.laundrymanagement.data.local.entity.BusinessEntity
import com.nizamkhadijah.laundrymanagement.data.local.entity.UserEntity
import com.nizamkhadijah.laundrymanagement.domain.model.Business
import com.nizamkhadijah.laundrymanagement.domain.model.BusinessStatus
import com.nizamkhadijah.laundrymanagement.domain.model.DeviceRegistrationResult
import com.nizamkhadijah.laundrymanagement.domain.model.DeviceType
import com.nizamkhadijah.laundrymanagement.domain.model.EmployeeCreationResult
import com.nizamkhadijah.laundrymanagement.domain.model.EmployeeFormField
import com.nizamkhadijah.laundrymanagement.domain.model.EmployeeListResult
import com.nizamkhadijah.laundrymanagement.domain.model.EmployeeStatusUpdateResult
import com.nizamkhadijah.laundrymanagement.domain.model.FirstLoginPinChangeResult
import com.nizamkhadijah.laundrymanagement.domain.model.InitialSetupInput
import com.nizamkhadijah.laundrymanagement.domain.model.InitialSetupResult
import com.nizamkhadijah.laundrymanagement.domain.model.PinVerificationResult
import com.nizamkhadijah.laundrymanagement.domain.model.RegistrationStatus
import com.nizamkhadijah.laundrymanagement.domain.model.SessionActionResult
import com.nizamkhadijah.laundrymanagement.domain.model.User
import com.nizamkhadijah.laundrymanagement.domain.model.UserRole
import com.nizamkhadijah.laundrymanagement.domain.model.UserSessionStatus
import com.nizamkhadijah.laundrymanagement.domain.model.UserStatus
import com.nizamkhadijah.laundrymanagement.domain.security.AppLockCoordinator
import com.nizamkhadijah.laundrymanagement.domain.security.InMemoryInstallationIdentityStore
import com.nizamkhadijah.laundrymanagement.domain.security.PinHasher
import com.nizamkhadijah.laundrymanagement.domain.security.ProcessAuthSessionStore
import com.nizamkhadijah.laundrymanagement.ui.navigation.LaundryAppShell
import com.nizamkhadijah.laundrymanagement.ui.navigation.MainDestination
import com.nizamkhadijah.laundrymanagement.ui.screens.EmployeeManagementScreen
import com.nizamkhadijah.laundrymanagement.ui.screens.ForcePinChangeScreen
import com.nizamkhadijah.laundrymanagement.ui.theme.LaundryManagementTheme
import com.nizamkhadijah.laundrymanagement.ui.viewmodel.EmployeeManagementUiState
import com.nizamkhadijah.laundrymanagement.ui.viewmodel.EmployeeManagementViewModel
import com.nizamkhadijah.laundrymanagement.ui.viewmodel.ForcePinChangeErrorType
import com.nizamkhadijah.laundrymanagement.ui.viewmodel.HomeUiState
import com.nizamkhadijah.laundrymanagement.ui.viewmodel.OnboardingViewModel
import com.nizamkhadijah.laundrymanagement.ui.viewmodel.OrderFilter
import com.nizamkhadijah.laundrymanagement.ui.viewmodel.PinLockMode
import com.nizamkhadijah.laundrymanagement.ui.viewmodel.StartupUiState
import java.io.File
import java.util.UUID
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicLong
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.async
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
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
import org.robolectric.shadows.ShadowLog

@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], qualifiers = "w411dp-h1200dp")
class EmployeeRegistrationAndPinChangeTest {

    private val testDispatcher = StandardTestDispatcher()
    private lateinit var context: Context

    @Before
    fun setUp() {
        Dispatchers.setMain(testDispatcher)
        context = ApplicationProvider.getApplicationContext()
        ShadowLog.clear()
    }

    @After
    fun tearDown() {
        Shadows.shadowOf(Looper.getMainLooper()).idle()
        Dispatchers.resetMain()
    }

    private data class TestEnv(
        val db: AppDatabase,
        val dbFile: File,
        val hasher: PinHasher,
        val sessionStore: ProcessAuthSessionStore,
        val onboardingRepo: OnboardingRepositoryImpl,
        val deviceRepo: DeviceRepositoryImpl,
        val sessionRepo: UserSessionRepositoryImpl,
        val userRepo: UserRepositoryImpl,
        val settingsRepo: SecuritySettingsRepositoryImpl,
        val utcClock: AtomicLong,
        val monoClock: AtomicLong
    ) {
        fun closeAndDelete() {
            db.close()
            dbFile.delete()
            File("${dbFile.absolutePath}-wal").delete()
            File("${dbFile.absolutePath}-shm").delete()
        }
    }

    private fun createEnv(
        utcTimeOverride: (() -> Long)? = null
    ): TestEnv {
        val dbFile = File(context.cacheDir, "emp_reg_${UUID.randomUUID()}.db")
        val db = Room.databaseBuilder(context, AppDatabase::class.java, dbFile.absolutePath)
            .addMigrations(
                AppDatabase.MIGRATION_1_2,
                AppDatabase.MIGRATION_2_3,
                AppDatabase.MIGRATION_3_4,
                AppDatabase.MIGRATION_4_5,
                AppDatabase.MIGRATION_5_6
            )
            .build()
        val utcClock = AtomicLong(1_735_689_600_000L)
        val monoClock = AtomicLong(10_000L)
        val timeProvider = utcTimeOverride ?: { utcClock.getAndIncrement() }
        val hasher = PinHasher.createForTesting(defaultIterations = 10_000, minAllowedIterations = 10_000)
        val sessionStore = ProcessAuthSessionStore()
        val installStore = InMemoryInstallationIdentityStore { "cccccccc-cccc-4ccc-8ccc-cccccccccccc" }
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
        val settingsRepo = SecuritySettingsRepositoryImpl(
            database = db,
            sessionStore = sessionStore,
            databaseOperationCoordinator = DatabaseOperationCoordinator(isMainThread = { false }),
            ioDispatcher = Dispatchers.IO,
            utcTimeProvider = timeProvider
        )
        return TestEnv(
            db = db,
            dbFile = dbFile,
            hasher = hasher,
            sessionStore = sessionStore,
            onboardingRepo = onboardingRepo,
            deviceRepo = deviceRepo,
            sessionRepo = sessionRepo,
            userRepo = userRepo,
            settingsRepo = settingsRepo,
            utcClock = utcClock,
            monoClock = monoClock
        )
    }

    private suspend fun setupOwnerAndLogin(
        env: TestEnv,
        businessName: String = "Zamira Wash",
        ownerName: String = "Nizam",
        ownerPin: String = "123456"
    ): Triple<Business, User, String> {
        val setup = env.onboardingRepo.submitInitialSetup(
            InitialSetupInput(
                businessName = businessName,
                businessAddress = "Jl. Merdeka 10",
                businessTimezone = "Asia/Jakarta",
                ownerName = ownerName,
                ownerPhone = "08123456789",
                pin = ownerPin,
                confirmPin = ownerPin
            )
        ) as InitialSetupResult.Success

        val dev = (env.deviceRepo.ensureCurrentDeviceRegistered(
            businessId = setup.outcome.business.id,
            deviceName = "Pixel Kasir",
            deviceType = DeviceType.PHONE
        ) as DeviceRegistrationResult.Success).device

        val active = env.sessionRepo.authenticateAndStartSession(
            businessId = setup.outcome.business.id,
            userId = setup.outcome.owner.id,
            deviceId = dev.id,
            pin = ownerPin
        ) as SessionActionResult.Active

        return Triple(setup.outcome.business, active.user, dev.id)
    }

    @Test
    fun `1_and_2_active owner registers employee with random 6-digit temp PIN hashed in DB, masked in toString and absent from logs, and authenticates with mustChangePin true`() = runBlocking {
        val env = createEnv()
        try {
            val (business, owner, deviceId) = setupOwnerAndLogin(env)
            assertFalse(owner.mustChangePin)

            val creation = env.userRepo.createEmployee("Kasir Sari", "081299988877")
            assertTrue("Expected Created but got $creation", creation is EmployeeCreationResult.Created)
            val outcome = (creation as EmployeeCreationResult.Created).outcome

            // 6-digit ASCII temporary PIN returned once in memory
            assertTrue(outcome.temporaryPin.matches(Regex("^[0-9]{6}$")))
            assertFalse(outcome.toString().contains(outcome.temporaryPin))
            assertTrue(outcome.toString().contains("***"))

            val employee = outcome.user
            assertEquals(business.id, employee.businessId)
            assertEquals("Kasir Sari", employee.displayName)
            assertEquals("081299988877", employee.phone)
            assertEquals(UserRole.EMPLOYEE, employee.role)
            assertEquals(UserStatus.ACTIVE, employee.status)
            assertTrue(employee.mustChangePin)

            // Stored entity contains hash + salt, never plaintext PIN, with must_change_pin = 1
            val storedEntity = env.db.userDao().getUserById(employee.id)!!
            assertEquals(1, storedEntity.mustChangePin)
            assertNotEquals(outcome.temporaryPin, storedEntity.pinHash)
            assertFalse(storedEntity.pinHash.contains(outcome.temporaryPin))
            assertFalse(storedEntity.pinSalt.contains(outcome.temporaryPin))

            // Plaintext temporary PIN was never written to Logcat
            val allLogs = ShadowLog.getLogs().joinToString("\n") { "${it.tag}:${it.msg}" }
            assertFalse(allLogs.contains(outcome.temporaryPin))

            // Switch to employee using temporary PIN -> authenticates and returns mustChangePin = true
            val authResult = env.sessionRepo.switchUser(
                businessId = business.id,
                deviceId = deviceId,
                targetUserId = employee.id,
                pin = outcome.temporaryPin
            )
            assertTrue(authResult is SessionActionResult.Active)
            val activeEmp = (authResult as SessionActionResult.Active).user
            assertEquals(employee.id, activeEmp.id)
            assertTrue(activeEmp.mustChangePin)
        } finally {
            env.closeAndDelete()
        }
    }

    @Test
    fun `3_blank displayName is rejected and blank optional phone persists as SQL NULL`() = runBlocking {
        val env = createEnv()
        try {
            setupOwnerAndLogin(env)

            val blankResult = env.userRepo.createEmployee("   ", "0812000111")
            assertTrue(blankResult is EmployeeCreationResult.ValidationError)
            assertEquals(EmployeeFormField.DISPLAY_NAME, (blankResult as EmployeeCreationResult.ValidationError).field)

            val validNoPhone = env.userRepo.createEmployee("  Kasir Andi  ", "   ") as EmployeeCreationResult.Created
            assertEquals("Kasir Andi", validNoPhone.outcome.user.displayName)
            assertNull(validNoPhone.outcome.user.phone)
            assertNull(env.db.userDao().getUserById(validNoPhone.outcome.user.id)!!.phone)
        } finally {
            env.closeAndDelete()
        }
    }

    @Test
    fun `4_and_5_non-OWNER EMPLOYEE and inactive OWNER cannot register, list, or toggle employees`() = runBlocking {
        val env = createEnv()
        try {
            val (business, owner, deviceId) = setupOwnerAndLogin(env)
            val empCreated = (env.userRepo.createEmployee("Kasir Budi", null) as EmployeeCreationResult.Created)
            val employee = empCreated.outcome.user

            // Switch to EMPLOYEE session
            val empLogin = env.sessionRepo.switchUser(
                businessId = business.id,
                deviceId = deviceId,
                targetUserId = employee.id,
                pin = empCreated.outcome.temporaryPin
            )
            assertTrue(empLogin is SessionActionResult.Active)

            assertEquals(
                EmployeeCreationResult.ActorNotActiveOwner,
                env.userRepo.createEmployee("Illegal Sub-Employee", null)
            )
            assertEquals(
                EmployeeListResult.ActorNotActiveOwner,
                env.userRepo.getEmployeesForCurrentBusiness()
            )
            assertEquals(
                EmployeeStatusUpdateResult.ActorNotActiveOwner,
                env.userRepo.updateEmployeeStatus(employee.id, UserStatus.INACTIVE)
            )

            // Re-auth as OWNER, then mark OWNER INACTIVE in DB -> fail-closed
            val ownerReLogin = env.sessionRepo.switchUser(
                businessId = business.id,
                deviceId = deviceId,
                targetUserId = owner.id,
                pin = "123456"
            )
            assertTrue(ownerReLogin is SessionActionResult.Active)
            env.db.openHelper.writableDatabase.execSQL(
                "UPDATE users SET status = 'INACTIVE' WHERE id = ?",
                arrayOf(owner.id)
            )

            assertEquals(
                EmployeeCreationResult.ActorNotActiveOwner,
                env.userRepo.createEmployee("Blocked Under Inactive Owner", null)
            )
            assertEquals(
                EmployeeStatusUpdateResult.ActorNotActiveOwner,
                env.userRepo.updateEmployeeStatus(employee.id, UserStatus.INACTIVE)
            )
        } finally {
            env.closeAndDelete()
        }
    }

    @Test
    fun `6_unauthenticated and mid-flight invalidated or replaced session lease rejects createEmployee and changeTemporaryPinOnFirstLogin without DB commit`() = runBlocking {
        val enterCreateGate = CountDownLatch(1)
        val allowCreateCommit = CountDownLatch(1)
        val gateCreateActive = AtomicBoolean(false)
        val enterPinChangeGate = CountDownLatch(1)
        val allowPinChangeCommit = CountDownLatch(1)
        val gatePinChangeActive = AtomicBoolean(false)
        val clock = AtomicLong(1_735_689_600_000L)

        val env = createEnv {
            if (gateCreateActive.compareAndSet(true, false)) {
                enterCreateGate.countDown()
                allowCreateCommit.await(5, TimeUnit.SECONDS)
            }
            if (gatePinChangeActive.compareAndSet(true, false)) {
                enterPinChangeGate.countDown()
                allowPinChangeCommit.await(5, TimeUnit.SECONDS)
            }
            clock.getAndIncrement()
        }

        try {
            // Unauthenticated rejection before login
            assertEquals(
                EmployeeCreationResult.UnauthenticatedSession,
                env.userRepo.createEmployee("No Auth", null)
            )
            assertEquals(
                FirstLoginPinChangeResult.UnauthenticatedSession,
                env.userRepo.changeTemporaryPinOnFirstLogin("112233", "112233")
            )

            val (business, owner, deviceId) = setupOwnerAndLogin(env)

            // Mid-flight clear() during createEmployee -> lease invalidated -> no employee created
            gateCreateActive.set(true)
            val createJob = async(Dispatchers.IO) {
                env.userRepo.createEmployee("Race Employee", null)
            }
            assertTrue(enterCreateGate.await(5, TimeUnit.SECONDS))
            env.sessionStore.clear()
            allowCreateCommit.countDown()

            val createRaceResult = createJob.await()
            assertEquals(EmployeeCreationResult.UnauthenticatedSession, createRaceResult)
            assertEquals(0, env.db.userDao().getEmployeesByBusiness(business.id).size)

            // Re-login as owner, create employee cleanly, then log in as employee and race session replacement during first-login PIN change
            val ownerReAuth = env.sessionRepo.authenticateAndStartSession(business.id, owner.id, deviceId, "123456")
            assertTrue(ownerReAuth is SessionActionResult.Active)

            val created = env.userRepo.createEmployee("Kasir Race PIN", null) as EmployeeCreationResult.Created
            val empId = created.outcome.user.id
            val tempPin = created.outcome.temporaryPin

            val empAuth = env.sessionRepo.switchUser(business.id, deviceId, empId, tempPin)
            assertTrue(empAuth is SessionActionResult.Active)
            val empBefore = env.db.userDao().getUserById(empId)!!

            gatePinChangeActive.set(true)
            val pinChangeJob = async(Dispatchers.IO) {
                env.userRepo.changeTemporaryPinOnFirstLogin("789012", "789012")
            }
            assertTrue(enterPinChangeGate.await(5, TimeUnit.SECONDS))
            // Session gets replaced by another login mid-flight
            env.sessionStore.markAuthenticated(
                businessId = business.id,
                userId = owner.id,
                role = UserRole.OWNER,
                userSessionId = "replacement-session"
            )
            allowPinChangeCommit.countDown()

            val pinRaceResult = pinChangeJob.await()
            assertEquals(FirstLoginPinChangeResult.InvalidSession, pinRaceResult)

            val empAfter = env.db.userDao().getUserById(empId)!!
            assertEquals(1, empAfter.mustChangePin)
            assertEquals(empBefore.pinHash, empAfter.pinHash)
            assertEquals(empBefore.pinSalt, empAfter.pinSalt)
        } finally {
            env.closeAndDelete()
        }
    }

    @Test
    fun `7_cross-business tenant isolation prevents listing or toggling another business employee`() = runBlocking {
        val env = createEnv()
        try {
            val (businessA, _, _) = setupOwnerAndLogin(env, businessName = "Outlet A")
            val businessBId = UUID.randomUUID().toString()
            val empBId = UUID.randomUUID().toString()
            val hashedB = env.hasher.hashPin("998877")

            env.db.businessDao().insert(
                BusinessEntity(
                    id = businessBId,
                    centralBusinessId = null,
                    businessName = "Outlet B",
                    ownerName = "Owner B",
                    ownerPhone = null,
                    businessAddress = null,
                    businessStatus = BusinessStatus.ACTIVE.name,
                    registrationStatus = RegistrationStatus.LOCAL_ONLY.name,
                    identityVerifiedAt = null,
                    businessTimezone = "Asia/Jakarta",
                    createdAt = 1_735_689_600_000L,
                    updatedAt = 1_735_689_600_000L
                )
            )
            env.db.userDao().insert(
                UserEntity(
                    id = empBId,
                    businessId = businessBId,
                    displayName = "Kasir B",
                    phone = null,
                    pinHash = hashedB.pinHash,
                    pinSalt = hashedB.pinSalt,
                    role = UserRole.EMPLOYEE.name,
                    status = UserStatus.ACTIVE.name,
                    mustChangePin = 1,
                    createdAt = 1_735_689_600_000L,
                    lastLoginAt = null
                )
            )

            val createdA = env.userRepo.createEmployee("Kasir A", null) as EmployeeCreationResult.Created
            assertEquals(businessA.id, createdA.outcome.user.businessId)

            val listA = env.userRepo.getEmployeesForCurrentBusiness() as EmployeeListResult.Success
            assertEquals(listOf(createdA.outcome.user.id), listA.employees.map { it.id })

            assertEquals(
                EmployeeStatusUpdateResult.TenantMismatch,
                env.userRepo.updateEmployeeStatus(empBId, UserStatus.INACTIVE)
            )
            assertEquals(UserStatus.ACTIVE.name, env.db.userDao().getUserById(empBId)!!.status)
        } finally {
            env.closeAndDelete()
        }
    }

    @Test
    fun `8_9_10_13_first login PIN change rejects same-as-temp, invalid format, and mismatch and atomic success updates hash, salt, must_change_pin=0 and rejects old temp PIN thereafter`() = runBlocking {
        val env = createEnv()
        try {
            val (business, _, deviceId) = setupOwnerAndLogin(env)
            val created = env.userRepo.createEmployee("Kasir Dewi", "0811223344") as EmployeeCreationResult.Created
            val empId = created.outcome.user.id
            val tempPin = created.outcome.temporaryPin

            val empAuth = env.sessionRepo.switchUser(business.id, deviceId, empId, tempPin)
            assertTrue(empAuth is SessionActionResult.Active)
            val beforeEntity = env.db.userDao().getUserById(empId)!!

            // 8. Same as temporary PIN rejected
            assertEquals(
                FirstLoginPinChangeResult.SameAsTemporaryPin,
                env.userRepo.changeTemporaryPinOnFirstLogin(tempPin, tempPin)
            )
            assertEquals(1, env.db.userDao().getUserById(empId)!!.mustChangePin)

            // 9. Invalid format and mismatch rejected
            assertEquals(
                FirstLoginPinChangeResult.InvalidPinFormat,
                env.userRepo.changeTemporaryPinOnFirstLogin("12ab56", "12ab56")
            )
            assertEquals(
                FirstLoginPinChangeResult.ConfirmPinMismatch,
                env.userRepo.changeTemporaryPinOnFirstLogin("445566", "445567")
            )
            assertEquals(1, env.db.userDao().getUserById(empId)!!.mustChangePin)

            // 10. Pick distinct 6-digit PIN and change atomically
            val newPin = if (tempPin == "778899") "889900" else "778899"
            val changeResult = env.userRepo.changeTemporaryPinOnFirstLogin(newPin, newPin)
            assertTrue("Expected Success but got $changeResult", changeResult is FirstLoginPinChangeResult.Success)
            val updatedUser = (changeResult as FirstLoginPinChangeResult.Success).user
            assertFalse(updatedUser.mustChangePin)

            val afterEntity = env.db.userDao().getUserById(empId)!!
            assertEquals(0, afterEntity.mustChangePin)
            assertNotEquals(beforeEntity.pinHash, afterEntity.pinHash)
            assertNotEquals(beforeEntity.pinSalt, afterEntity.pinSalt)

            // Repeating must-change after already cleared is rejected cleanly
            assertEquals(
                FirstLoginPinChangeResult.MustChangePinNotRequired,
                env.userRepo.changeTemporaryPinOnFirstLogin("112233", "112233")
            )

            // 13. Old temporary PIN rejected, new PIN authenticates with mustChangePin = false
            assertEquals(
                PinVerificationResult.InvalidCredentials,
                env.userRepo.verifyUserPin(empId, tempPin)
            )
            val verifyNew = env.userRepo.verifyUserPin(empId, newPin)
            assertTrue(verifyNew is PinVerificationResult.Verified)
            assertFalse((verifyNew as PinVerificationResult.Verified).user.mustChangePin)
        } finally {
            env.closeAndDelete()
        }
    }

    @Test
    fun `11_and_12_database failure during first login PIN change rolls back transaction and keeps ForcePinChangeScreen blocking App Shell, while legacy owner bypasses MustChangePin`() = runTest {
        val env = createEnv()
        try {
            val fakeScheduler = object : com.nizamkhadijah.laundrymanagement.domain.security.IdleTimerScheduler {
                override fun schedule(delayMillis: Long, action: () -> Unit) = Unit
                override fun cancel() = Unit
            }
            val coordinator = AppLockCoordinator(monotonicClockMillis = { env.monoClock.get() })

            val vm = OnboardingViewModel(
                onboardingRepository = env.onboardingRepo,
                sessionStore = env.sessionStore,
                deviceRepository = env.deviceRepo,
                userSessionRepository = env.sessionRepo,
                securitySettingsRepository = env.settingsRepo,
                appLockCoordinator = coordinator,
                idleTimerScheduler = fakeScheduler,
                userRepository = env.userRepo
            )
            awaitCondition { vm.startupState.value is StartupUiState.NeedsFullSetup }

            // 12. Owner setup -> mustChangePin = false -> enters Ready directly without ForcePinChange
            vm.onBusinessNameChanged("Zamira Rollback")
            vm.onOwnerNameChanged("Nizam")
            vm.onPinChanged("123456")
            vm.onConfirmPinChanged("123456")
            vm.submitSetup()
            awaitCondition { vm.startupState.value is StartupUiState.Ready }
            val readyOwner = vm.startupState.value as StartupUiState.Ready
            assertFalse(readyOwner.activeUser.mustChangePin)

            // Owner creates employee
            val created = env.userRepo.createEmployee("Kasir Rollback", null) as EmployeeCreationResult.Created
            val empId = created.outcome.user.id
            val tempPin = created.outcome.temporaryPin
            val beforeEmp = env.db.userDao().getUserById(empId)!!

            // Employee switches in -> MUST land on StartupUiState.MustChangePin, NOT Ready
            vm.initiateSwitchUser()
            awaitCondition { vm.startupState.value is StartupUiState.NeedsPinLogin }
            vm.selectPinLoginUser(empId)
            tempPin.forEach { vm.onLoginPinDigitPressed(it) }
            vm.submitPinLogin()
            awaitCondition { vm.startupState.value is StartupUiState.MustChangePin }

            // Inject SQLite abort trigger to simulate DB failure during updatePinAndClearMustChangeSync
            val sqliteDb = env.db.openHelper.writableDatabase
            sqliteDb.execSQL(
                """
                CREATE TRIGGER IF NOT EXISTS abort_emp_pin_update
                BEFORE UPDATE OF pin_hash, pin_salt, must_change_pin ON users
                WHEN NEW.id = '$empId'
                BEGIN
                    SELECT RAISE(ABORT, 'simulated_pin_update_failure');
                END;
                """.trimIndent()
            )

            val newPin = if (tempPin == "667788") "778899" else "667788"
            vm.onForceNewPinChanged(newPin)
            vm.onForceConfirmPinChanged(newPin)
            vm.submitForcePinChange()

            awaitCondition {
                val s = vm.startupState.value as? StartupUiState.MustChangePin
                s != null && !s.form.isSubmitting && s.form.errorType == ForcePinChangeErrorType.DATABASE_ERROR
            }

            // Transaction rolled back -> must_change_pin stays 1, temp PIN preserved, App Shell still blocked
            assertTrue(vm.startupState.value is StartupUiState.MustChangePin)
            val afterFailedEmp = env.db.userDao().getUserById(empId)!!
            assertEquals(1, afterFailedEmp.mustChangePin)
            assertEquals(beforeEmp.pinHash, afterFailedEmp.pinHash)
            assertEquals(beforeEmp.pinSalt, afterFailedEmp.pinSalt)

            // Remove simulated fault and retry -> succeeds and opens Ready App Shell
            sqliteDb.execSQL("DROP TRIGGER IF EXISTS abort_emp_pin_update")
            vm.submitForcePinChange()
            awaitCondition { vm.startupState.value is StartupUiState.Ready }
            val readyEmployee = vm.startupState.value as StartupUiState.Ready
            assertEquals(empId, readyEmployee.activeUser.id)
            assertFalse(readyEmployee.activeUser.mustChangePin)
            assertEquals(0, env.db.userDao().getUserById(empId)!!.mustChangePin)
        } finally {
            env.closeAndDelete()
        }
    }

    @Test
    fun `14_end-to-end ForcePinChangeScreen blocks App Shell until PIN changed, validates same-as-temp and mismatch, supports logout, and skips MustChangePin on subsequent login`() = runTest {
        val env = createEnv()
        try {
            val fakeScheduler = object : com.nizamkhadijah.laundrymanagement.domain.security.IdleTimerScheduler {
                override fun schedule(delayMillis: Long, action: () -> Unit) = Unit
                override fun cancel() = Unit
            }
            val coordinator = AppLockCoordinator(monotonicClockMillis = { env.monoClock.get() })
            val vm = OnboardingViewModel(
                onboardingRepository = env.onboardingRepo,
                sessionStore = env.sessionStore,
                deviceRepository = env.deviceRepo,
                userSessionRepository = env.sessionRepo,
                securitySettingsRepository = env.settingsRepo,
                appLockCoordinator = coordinator,
                idleTimerScheduler = fakeScheduler,
                userRepository = env.userRepo
            )
            awaitCondition { vm.startupState.value is StartupUiState.NeedsFullSetup }

            vm.onBusinessNameChanged("Zamira UI Flow")
            vm.onOwnerNameChanged("Nizam")
            vm.onPinChanged("123456")
            vm.onConfirmPinChanged("123456")
            vm.submitSetup()
            awaitCondition { vm.startupState.value is StartupUiState.Ready }

            val created = env.userRepo.createEmployee("Kasir Rina", "0855123456") as EmployeeCreationResult.Created
            val empId = created.outcome.user.id
            val tempPin = created.outcome.temporaryPin

            // Logout owner, then log in as employee with temporary PIN
            vm.logoutCurrentSession()
            awaitCondition { vm.startupState.value is StartupUiState.NeedsPinLogin }
            vm.selectPinLoginUser(empId)
            tempPin.forEach { vm.onLoginPinDigitPressed(it) }
            vm.submitPinLogin()
            awaitCondition { vm.startupState.value is StartupUiState.MustChangePin }

            val mustChangeState = vm.startupState.value as StartupUiState.MustChangePin
            val initialForceTags = renderForcePinScreenTags(mustChangeState, vm)
            assertTrue(initialForceTags.contains("force_pin_change_screen"))
            assertTrue(initialForceTags.contains("force_pin_new_input"))
            assertTrue(initialForceTags.contains("force_pin_confirm_input"))
            assertTrue(initialForceTags.contains("force_pin_submit_button"))
            assertTrue(initialForceTags.contains("force_pin_logout_button"))

            // Same as temporary PIN shows error banner & stays on MustChangePin
            vm.onForceNewPinChanged(tempPin)
            vm.onForceConfirmPinChanged(tempPin)
            vm.submitForcePinChange()
            awaitCondition {
                (vm.startupState.value as? StartupUiState.MustChangePin)?.form?.errorType ==
                    ForcePinChangeErrorType.SAME_AS_TEMPORARY_PIN
            }
            assertTrue(
                renderForcePinScreenTags(vm.startupState.value as StartupUiState.MustChangePin, vm)
                    .contains("force_pin_error_banner")
            )

            // Valid new PIN transitions into Ready App Shell
            val newPin = if (tempPin == "246810") "357911" else "246810"
            vm.onForceNewPinChanged(newPin)
            vm.onForceConfirmPinChanged(newPin)
            vm.submitForcePinChange()
            awaitCondition { vm.startupState.value is StartupUiState.Ready }
            assertEquals(empId, (vm.startupState.value as StartupUiState.Ready).activeUser.id)

            // Logout and log back in with new PIN -> straight to Ready, NEVER MustChangePin again
            vm.logoutCurrentSession()
            awaitCondition { vm.startupState.value is StartupUiState.NeedsPinLogin }
            assertEquals(PinLockMode.LOGGED_OUT, (vm.startupState.value as StartupUiState.NeedsPinLogin).lockMode)

            vm.selectPinLoginUser(empId)
            newPin.forEach { vm.onLoginPinDigitPressed(it) }
            vm.submitPinLogin()
            awaitCondition { vm.startupState.value is StartupUiState.Ready }
            assertFalse((vm.startupState.value as StartupUiState.Ready).activeUser.mustChangePin)

            // Also verify logoutFromForcePinChange works cleanly for another new employee
            vm.logoutCurrentSession()
            awaitCondition { vm.startupState.value is StartupUiState.NeedsPinLogin }
            val ownerId = (vm.startupState.value as StartupUiState.NeedsPinLogin).availableUsers
                .first { it.role == UserRole.OWNER }.id
            vm.selectPinLoginUser(ownerId)
            "123456".forEach { vm.onLoginPinDigitPressed(it) }
            vm.submitPinLogin()
            awaitCondition { vm.startupState.value is StartupUiState.Ready }

            val created2 = env.userRepo.createEmployee("Kasir Logout", null) as EmployeeCreationResult.Created
            vm.logoutCurrentSession()
            awaitCondition { vm.startupState.value is StartupUiState.NeedsPinLogin }
            vm.selectPinLoginUser(created2.outcome.user.id)
            created2.outcome.temporaryPin.forEach { vm.onLoginPinDigitPressed(it) }
            vm.submitPinLogin()
            awaitCondition { vm.startupState.value is StartupUiState.MustChangePin }

            vm.logoutFromForcePinChange()
            awaitCondition { vm.startupState.value is StartupUiState.NeedsPinLogin }
            assertNull(env.sessionStore.getAuthenticatedSession())
            assertEquals(1, env.db.userDao().getUserById(created2.outcome.user.id)!!.mustChangePin)
        } finally {
            env.closeAndDelete()
        }
    }

    @Test
    fun `15_role-gated MoreScreen and EmployeeManagementViewModel allow active OWNER to register, view temp PIN once, toggle status and end sessions, while hiding and blocking for EMPLOYEE`() = runTest {
        val env = createEnv()
        try {
            val (business, owner, deviceId) = setupOwnerAndLogin(env)

            // Owner sees Kelola Karyawan in MoreScreen
            val ownerMoreTags = renderMoreScreenTags(
                activeUser = owner,
                businessName = business.businessName
            )
            assertTrue(ownerMoreTags.contains("more_manage_employees_button"))

            // Owner opens EmployeeManagementViewModel, creates employee, sees revealed PIN once, dismisses, and toggles status
            val empVm = EmployeeManagementViewModel(env.userRepo)
            empVm.openManagement(owner)
            awaitCondition { empVm.uiState.value.isOpen && !empVm.uiState.value.isLoading }

            empVm.onDisplayNameChanged("Kasir Tari")
            empVm.onPhoneChanged("081900011122")
            empVm.createEmployee()
            awaitCondition { !empVm.uiState.value.isCreating && empVm.uiState.value.revealedTemporaryPin != null }

            val revealedState = empVm.uiState.value
            val tempPin = revealedState.revealedTemporaryPin!!
            assertTrue(tempPin.matches(Regex("^[0-9]{6}$")))
            assertFalse(revealedState.toString().contains(tempPin))

            val mgmtTagsWithReveal = renderEmployeeMgmtTagsAndTexts(owner, revealedState)
            assertTrue(mgmtTagsWithReveal.tags.contains("employee_mgmt_screen"))
            assertTrue(mgmtTagsWithReveal.tags.contains("employee_temp_pin_card"))
            assertTrue(mgmtTagsWithReveal.texts.contains(tempPin))

            empVm.dismissTemporaryPin()
            assertNull(empVm.uiState.value.revealedTemporaryPin)
            val createdEmployee = empVm.uiState.value.employees.single { it.displayName == "Kasir Tari" }

            // Create a LOCKED session for the employee, then deactivate employee -> session must be ENDED
            val empAuth = env.sessionRepo.switchUser(business.id, deviceId, createdEmployee.id, tempPin)
            assertTrue(empAuth is SessionActionResult.Active)
            val empSessionId = (empAuth as SessionActionResult.Active).session.id
            // Switch back to owner (locks employee session)
            val backOwner = env.sessionRepo.switchUser(business.id, deviceId, owner.id, "123456")
            assertTrue(backOwner is SessionActionResult.Active)
            assertEquals(UserSessionStatus.LOCKED, env.sessionRepo.getSessionById(empSessionId)?.status)

            empVm.toggleEmployeeStatus(createdEmployee)
            awaitCondition {
                empVm.uiState.value.updatingEmployeeId == null &&
                    empVm.uiState.value.employees.any { it.id == createdEmployee.id && it.status == UserStatus.INACTIVE }
            }
            assertEquals(UserSessionStatus.ENDED, env.sessionRepo.getSessionById(empSessionId)?.status)

            // Re-activate employee for EMPLOYEE role UI check
            val deactivatedEmployee = empVm.uiState.value.employees.single { it.id == createdEmployee.id }
            empVm.toggleEmployeeStatus(deactivatedEmployee)
            awaitCondition {
                empVm.uiState.value.updatingEmployeeId == null &&
                    empVm.uiState.value.employees.any { it.id == createdEmployee.id && it.status == UserStatus.ACTIVE }
            }

            // EMPLOYEE in MoreScreen does NOT see Kelola Karyawan button, and direct screen render is blocked
            val activeEmployee = env.db.userDao().getUserById(createdEmployee.id)!!
            val employeeDomain = User(
                id = activeEmployee.id,
                businessId = activeEmployee.businessId,
                displayName = activeEmployee.displayName,
                phone = activeEmployee.phone,
                role = UserRole.EMPLOYEE,
                status = UserStatus.ACTIVE,
                createdAt = activeEmployee.createdAt,
                lastLoginAt = activeEmployee.lastLoginAt,
                mustChangePin = true
            )
            val empMoreTags = renderMoreScreenTags(
                activeUser = employeeDomain,
                businessName = business.businessName
            )
            assertFalse(empMoreTags.contains("more_manage_employees_button"))
            assertTrue(empMoreTags.contains("more_autolock_card"))
            val empExpandedMoreTags = renderMoreScreenTags(
                activeUser = employeeDomain,
                businessName = business.businessName,
                expandAutoLock = true
            )
            assertFalse(empExpandedMoreTags.contains("more_manage_employees_button"))
            assertTrue(empExpandedMoreTags.contains("more_autolock_owner_only_notice"))

            val blockedMgmt = renderEmployeeMgmtTagsAndTexts(employeeDomain, EmployeeManagementUiState(isOpen = true))
            assertTrue(blockedMgmt.tags.contains("employee_mgmt_blocked"))
            assertFalse(blockedMgmt.tags.contains("employee_create_button"))

            empVm.openManagement(employeeDomain)
            assertFalse(empVm.uiState.value.isOpen)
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

    private fun renderForcePinScreenTags(
        state: StartupUiState.MustChangePin,
        vm: OnboardingViewModel
    ): Set<String> {
        val controller = Robolectric.buildActivity(ComponentActivity::class.java).setup()
        try {
            val activity = controller.get()
            val composeView = ComposeView(activity)
            composeView.setContent {
                LaundryManagementTheme {
                    ForcePinChangeScreen(
                        business = state.business,
                        user = state.user,
                        formState = state.form,
                        onNewPinChange = vm::onForceNewPinChanged,
                        onConfirmPinChange = vm::onForceConfirmPinChanged,
                        onSubmit = vm::submitForcePinChange,
                        onLogout = vm::logoutFromForcePinChange
                    )
                }
            }
            activity.setContentView(composeView)
            Shadows.shadowOf(Looper.getMainLooper()).idle()
            val root = findRootForTest(composeView)!!.semanticsOwner.unmergedRootSemanticsNode
            val tags = mutableSetOf<String>()
            val texts = mutableSetOf<String>()
            collectTagsAndTexts(root, tags, texts)
            return tags
        } finally {
            controller.pause().stop().destroy()
            Shadows.shadowOf(Looper.getMainLooper()).idle()
        }
    }

    private fun renderMoreScreenTags(
        activeUser: User,
        businessName: String,
        expandAutoLock: Boolean = false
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
            activity.setContentView(composeView)
            Shadows.shadowOf(Looper.getMainLooper()).idle()
            var root = findRootForTest(composeView)!!.semanticsOwner.unmergedRootSemanticsNode
            if (expandAutoLock) {
                val autoLockCard = findNodeByTag(root, "more_autolock_card")
                assertNotNull("Expected collapsed Auto-Lock accordion card", autoLockCard)
                val onClickAction = autoLockCard!!.config.getOrNull(SemanticsActions.OnClick)?.action
                assertNotNull("Expected clickable Auto-Lock accordion card", onClickAction)
                onClickAction!!.invoke()
                Shadows.shadowOf(Looper.getMainLooper()).idleFor(java.time.Duration.ofMillis(100))
                Shadows.shadowOf(Looper.getMainLooper()).idle()
                root = findRootForTest(composeView)!!.semanticsOwner.unmergedRootSemanticsNode
            }
            val tags = mutableSetOf<String>()
            val texts = mutableSetOf<String>()
            collectTagsAndTexts(root, tags, texts)
            return tags
        } finally {
            controller.pause().stop().destroy()
            Shadows.shadowOf(Looper.getMainLooper()).idle()
        }
    }

    private fun renderEmployeeMgmtTagsAndTexts(
        activeUser: User,
        uiState: EmployeeManagementUiState
    ): RenderedTree {
        val controller = Robolectric.buildActivity(ComponentActivity::class.java).setup()
        try {
            val activity = controller.get()
            val composeView = ComposeView(activity)
            composeView.setContent {
                LaundryManagementTheme {
                    EmployeeManagementScreen(
                        activeUser = activeUser,
                        uiState = uiState,
                        onDisplayNameChange = {},
                        onPhoneChange = {},
                        onCreateEmployee = {},
                        onDismissTemporaryPin = {},
                        onToggleEmployeeStatus = {},
                        onClose = {}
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

    private fun findNodeByTag(node: SemanticsNode, tag: String): SemanticsNode? {
        if (node.config.getOrNull(SemanticsProperties.TestTag) == tag) return node
        for (child in node.children) {
            val found = findNodeByTag(child, tag)
            if (found != null) return found
        }
        return null
    }
}
