package com.nizamkhadijah.laundrymanagement.data.repository

import android.content.Context
import android.os.Looper
import android.view.View
import android.view.ViewGroup
import androidx.activity.ComponentActivity
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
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
import com.nizamkhadijah.laundrymanagement.domain.model.AuditAction
import com.nizamkhadijah.laundrymanagement.domain.model.DeviceRegistrationResult
import com.nizamkhadijah.laundrymanagement.domain.model.DeviceType
import com.nizamkhadijah.laundrymanagement.domain.model.EmployeeCreationResult
import com.nizamkhadijah.laundrymanagement.domain.model.FirstLoginPinChangeResult
import com.nizamkhadijah.laundrymanagement.domain.model.InitialSetupInput
import com.nizamkhadijah.laundrymanagement.domain.model.InitialSetupResult
import com.nizamkhadijah.laundrymanagement.domain.model.PermissionCode
import com.nizamkhadijah.laundrymanagement.domain.model.PermissionListResult
import com.nizamkhadijah.laundrymanagement.domain.model.PermissionMutationResult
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
import com.nizamkhadijah.laundrymanagement.ui.theme.LaundryManagementTheme
import com.nizamkhadijah.laundrymanagement.ui.viewmodel.EmployeeManagementUiState
import com.nizamkhadijah.laundrymanagement.ui.viewmodel.EmployeeManagementViewModel
import com.nizamkhadijah.laundrymanagement.ui.viewmodel.HomeUiState
import com.nizamkhadijah.laundrymanagement.ui.viewmodel.OnboardingViewModel
import com.nizamkhadijah.laundrymanagement.ui.viewmodel.OrderFilter
import com.nizamkhadijah.laundrymanagement.ui.viewmodel.StartupUiState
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
import org.robolectric.shadows.ShadowDialog
import org.robolectric.shadows.ShadowLog

@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], qualifiers = "w411dp-h2400dp")
class EmployeeProfilePermissionsAndResetPinTest {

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
        val permissionRepo: UserPermissionRepositoryImpl,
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

    private fun createEnv(): TestEnv {
        val dbFile = File(context.cacheDir, "emp_profile_${UUID.randomUUID()}.db")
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
        val monoClock = AtomicLong(10_000L)
        val timeProvider = { utcClock.getAndIncrement() }
        val hasher = PinHasher.createForTesting(defaultIterations = 10_000, minAllowedIterations = 10_000)
        val sessionStore = ProcessAuthSessionStore()
        val installStore = InMemoryInstallationIdentityStore { "eeeeeeee-eeee-4eee-8eee-eeeeeeeeeeee" }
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
        val permissionRepo = UserPermissionRepositoryImpl(
            database = db,
            sessionStore = sessionStore,
            databaseOperationCoordinator = DatabaseOperationCoordinator(isMainThread = { false }),
            ioDispatcher = Dispatchers.IO,
            utcTimeProvider = timeProvider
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
            permissionRepo = permissionRepo,
            settingsRepo = settingsRepo,
            utcClock = utcClock,
            monoClock = monoClock
        )
    }

    private suspend fun setupOwnerAndEmployees(env: TestEnv): Triple<BusinessEntity, UserEntity, String> {
        val setup = env.onboardingRepo.submitInitialSetup(
            InitialSetupInput(
                businessName = "Zamira Wash",
                ownerName = "Pemilik Utama",
                ownerPhone = "081299998888",
                businessAddress = "Jl. Kenanga No. 8",
                businessTimezone = "Asia/Jakarta",
                pin = "246810",
                confirmPin = "246810"
            )
        ) as InitialSetupResult.Success

        val deviceResult = env.deviceRepo.ensureCurrentDeviceRegistered(
            businessId = setup.outcome.business.id,
            deviceName = "Tablet Outlet",
            deviceType = DeviceType.TABLET
        ) as DeviceRegistrationResult.Success

        val active = env.sessionRepo.authenticateAndStartSession(
            businessId = setup.outcome.business.id,
            userId = setup.outcome.owner.id,
            deviceId = deviceResult.device.id,
            pin = "246810"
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
            Triple(businessEntity, ownerEntity, deviceResult.device.id)
        }
    }

    @Test
    fun `permission reads require active OWNER session`() = runBlocking {
        val env = createEnv()
        try {
            val (business, owner, _) = setupOwnerAndEmployees(env)
            val createdEmp = env.userRepo.createEmployee("Kasir Nina", "081111222333") as EmployeeCreationResult.Created
            val employee = createdEmp.outcome.user

            assertTrue(
                env.permissionRepo.setPermission(
                    businessId = business.id,
                    targetUserId = employee.id,
                    permissionCode = PermissionCode.ORDER_CREATE,
                    isAllowed = true
                ) is PermissionMutationResult.Updated
            )

            env.sessionStore.clear()
            assertEquals(
                PermissionListResult.UnauthenticatedSession,
                env.permissionRepo.getPermissionsForUser(business.id, employee.id)
            )
            assertTrue(env.permissionRepo.observePermissionsForUser(business.id, employee.id).first().isEmpty())

            env.sessionStore.markAuthenticated(businessId = business.id, ownerId = employee.id)
            assertEquals(
                PermissionListResult.ActorNotActiveOwner,
                env.permissionRepo.getPermissionsForUser(business.id, employee.id)
            )
            assertTrue(env.permissionRepo.observePermissionsForUser(business.id, employee.id).first().isEmpty())

            env.sessionStore.markAuthenticated(businessId = business.id, ownerId = owner.id)
            val ownerRead = env.permissionRepo.getPermissionsForUser(business.id, employee.id)
                as PermissionListResult.Success
            assertEquals(1, ownerRead.permissions.size)
            assertEquals(PermissionCode.ORDER_CREATE, ownerRead.permissions.first().permissionCode)
        } finally {
            env.closeAndDelete()
        }
    }

    @Test
    fun `employee profile opening metadata privacy single menu permissions and inactive rejection`() = runTest {
        val env = createEnv()
        try {
            val (business, owner, _) = setupOwnerAndEmployees(env)
            val createdA = env.userRepo.createEmployee("Kasir Budi", "081234000111") as EmployeeCreationResult.Created
            val createdB = env.userRepo.createEmployee("Kasir Sari", null) as EmployeeCreationResult.Created
            val employeeA = createdA.outcome.user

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

            // Verify MoreScreen has ONLY ONE "Kelola Karyawan" entry
            val moreTexts = renderMoreScreenTexts(ownerDomain, business.businessName)
            assertEquals(1, moreTexts.count { it == "Kelola Karyawan" })

            val empVm = EmployeeManagementViewModel(env.userRepo, env.permissionRepo)
            empVm.openManagement(ownerDomain)
            awaitCondition { !empVm.uiState.value.isLoading && empVm.uiState.value.employees.size == 2 }

            val controller = Robolectric.buildActivity(ComponentActivity::class.java).setup()
            try {
                val activity = controller.get()
                val composeView = ComposeView(activity)
                composeView.setContent {
                    val state by empVm.uiState.collectAsState()
                    LaundryManagementTheme {
                        EmployeeManagementScreen(
                            activeUser = ownerDomain,
                            uiState = state,
                            onDisplayNameChange = empVm::onDisplayNameChanged,
                            onPhoneChange = empVm::onPhoneChanged,
                            onCreateEmployee = empVm::createEmployee,
                            onDismissTemporaryPin = empVm::dismissTemporaryPin,
                            onToggleEmployeeStatus = empVm::toggleEmployeeStatus,
                            onClose = empVm::closeManagement,
                            onSelectEmployee = empVm::selectEmployee,
                            onCloseEmployeeProfile = empVm::closeEmployeeProfile,
                            onToggleEmployeePermission = empVm::toggleEmployeePermission,
                            onRetryLoadEmployeePermissions = empVm::retryLoadSelectedEmployeePermissions,
                            onRequestResetEmployeePin = empVm::requestResetEmployeePin,
                            onConfirmResetEmployeePin = empVm::confirmResetEmployeePin,
                            onDismissResetEmployeePinDialog = empVm::dismissResetEmployeePinDialog,
                            onDismissResetTemporaryPin = empVm::dismissResetTemporaryPin
                        )
                    }
                }
                activity.setContentView(composeView)
                Shadows.shadowOf(Looper.getMainLooper()).idle()

                // Tap employee card to open EmployeeProfileScreen
                val cardNode = findNodeByTag(
                    findRootForTest(composeView)!!.semanticsOwner.unmergedRootSemanticsNode,
                    "employee_card_${employeeA.id}"
                )!!
                cardNode.config[SemanticsActions.OnClick].action!!.invoke()
                awaitCondition {
                    val p = empVm.uiState.value.selectedProfile
                    p != null && !p.isPermissionsLoading
                }
                Shadows.shadowOf(Looper.getMainLooper()).idle()

                val profileRoot = findRootForTest(composeView)!!.semanticsOwner.unmergedRootSemanticsNode
                val profileTags = mutableSetOf<String>()
                val profileTexts = mutableSetOf<String>()
                collectTagsAndTexts(profileRoot, profileTags, profileTexts)

                assertTrue(profileTags.contains("employee_profile_screen"))
                assertTrue(profileTexts.contains("Kasir Budi"))
                assertTrue(profileTexts.contains("081234000111"))
                assertTrue(profileTexts.contains("KARYAWAN"))
                assertTrue(profileTags.contains("employee_profile_status_badge"))
                assertTrue(profileTags.contains("employee_profile_pin_status"))

                val employeeEntityA = withContext(Dispatchers.IO) {
                    env.db.userDao().getUserByIdSync(employeeA.id)!!
                }
                val joinedTexts = profileTexts.joinToString(" ")
                assertFalse(joinedTexts.contains(createdA.outcome.temporaryPin))
                assertFalse(joinedTexts.contains(employeeEntityA.pinHash))
                assertFalse(joinedTexts.contains(employeeEntityA.pinSalt))

                PermissionCode.entries.forEach { code ->
                    assertTrue("Missing switch for $code", profileTags.contains("employee_permission_switch_${code.name}"))
                }

                // Toggle ORDER_CREATE ON and OFF, verify DB + Audit Log
                empVm.toggleEmployeePermission(PermissionCode.ORDER_CREATE, true)
                awaitCondition {
                    empVm.uiState.value.selectedProfile?.mutatingPermissionCode == null &&
                        empVm.uiState.value.selectedProfile?.permissions?.get(PermissionCode.ORDER_CREATE) == true
                }
                val persistedGrant = withContext(Dispatchers.IO) {
                    env.db.userPermissionDao()
                        .getPermissionSync(business.id, employeeA.id, PermissionCode.ORDER_CREATE.name)
                }
                assertEquals(1, persistedGrant?.isAllowed)

                empVm.toggleEmployeePermission(PermissionCode.ORDER_CREATE, false)
                awaitCondition {
                    empVm.uiState.value.selectedProfile?.mutatingPermissionCode == null &&
                        empVm.uiState.value.selectedProfile?.permissions?.get(PermissionCode.ORDER_CREATE) == false
                }
                val persistedRevoke = withContext(Dispatchers.IO) {
                    env.db.userPermissionDao()
                        .getPermissionSync(business.id, employeeA.id, PermissionCode.ORDER_CREATE.name)
                }
                assertEquals(0, persistedRevoke?.isAllowed)

                val audits = env.db.auditLogDao().getByBusinessId(business.id)
                assertTrue(audits.any { it.action == AuditAction.USER_PERMISSION_GRANTED })
                assertTrue(audits.any { it.action == AuditAction.USER_PERMISSION_REVOKED })

                // Deactivate employeeA -> permission grant MUST fail and switch MUST NOT optimistically flip
                empVm.toggleEmployeeStatus(empVm.uiState.value.selectedProfile!!.employee)
                awaitCondition {
                    empVm.uiState.value.selectedProfile?.employee?.status == UserStatus.INACTIVE
                }
                Shadows.shadowOf(Looper.getMainLooper()).idle()

                empVm.toggleEmployeePermission(PermissionCode.REPORT_VIEW, true)
                awaitCondition {
                    empVm.uiState.value.selectedProfile?.mutatingPermissionCode == null &&
                        empVm.uiState.value.selectedProfile?.permissionsErrorMessage != null
                }
                Shadows.shadowOf(Looper.getMainLooper()).idle()

                assertFalse(
                    empVm.uiState.value.selectedProfile?.permissions?.get(PermissionCode.REPORT_VIEW) ?: false
                )
                assertNull(
                    withContext(Dispatchers.IO) {
                        env.db.userPermissionDao().getPermissionSync(business.id, employeeA.id, PermissionCode.REPORT_VIEW.name)
                    }
                )

                val inactiveRoot = findRootForTest(composeView)!!.semanticsOwner.unmergedRootSemanticsNode
                val inactiveTags = mutableSetOf<String>()
                val inactiveTexts = mutableSetOf<String>()
                collectTagsAndTexts(inactiveRoot, inactiveTags, inactiveTexts)
                assertTrue(inactiveTags.contains("employee_permissions_inactive_notice"))
                assertTrue(inactiveTags.contains("employee_permissions_error_banner"))

                val backBtn = findNodeByTag(inactiveRoot, "employee_profile_back_button")!!
                backBtn.config[SemanticsActions.OnClick].action!!.invoke()
                Shadows.shadowOf(Looper.getMainLooper()).idle()
                assertNull(empVm.uiState.value.selectedProfile)
            } finally {
                Shadows.shadowOf(Looper.getMainLooper()).idle()
                controller.pause().stop().destroy()
                Shadows.shadowOf(Looper.getMainLooper()).idle()
            }

            empVm.selectEmployee(createdB.outcome.user)
            awaitCondition { empVm.uiState.value.selectedProfile?.employee?.id == createdB.outcome.user.id }
            assertEquals("Kasir Sari", empVm.uiState.value.selectedProfile?.employee?.displayName)
        } finally {
            env.closeAndDelete()
        }
    }

    @Test
    fun `employee PIN reset revokes active locked sessions updates DB audits enforces force change and clears temp PIN`() = runTest {
        val env = createEnv()
        try {
            val (business, owner, deviceId) = setupOwnerAndEmployees(env)
            val createdA = env.userRepo.createEmployee("Kasir Dita", "081900001234") as EmployeeCreationResult.Created
            val createdB = env.userRepo.createEmployee("Kasir Eka", null) as EmployeeCreationResult.Created
            val employeeA = createdA.outcome.user
            val initialTempPin = createdA.outcome.temporaryPin

            val empFirstLogin = env.sessionRepo.authenticateAndStartSession(
                businessId = business.id,
                userId = employeeA.id,
                deviceId = deviceId,
                pin = initialTempPin
            ) as SessionActionResult.Active
            env.sessionStore.markAuthenticated(
                businessId = business.id,
                userId = employeeA.id,
                role = UserRole.EMPLOYEE,
                userSessionId = empFirstLogin.session.id,
                deviceId = deviceId
            )

            val changedPin = env.userRepo.changeTemporaryPinOnFirstLogin("556677", "556677")
            assertTrue(changedPin is FirstLoginPinChangeResult.Success)
            val lockedResult = env.sessionRepo.lockSession(empFirstLogin.session.id, business.id)
            assertTrue(lockedResult is SessionActionResult.Locked)
            val lockedSessionBeforeReset = withContext(Dispatchers.IO) {
                env.db.userSessionDao().getSessionByIdSync(empFirstLogin.session.id)!!
            }
            assertEquals(UserSessionStatus.LOCKED.name, lockedSessionBeforeReset.status)

            val ownerLogin = env.sessionRepo.authenticateAndStartSession(
                businessId = business.id,
                userId = owner.id,
                deviceId = deviceId,
                pin = "246810"
            ) as SessionActionResult.Active
            env.sessionStore.markAuthenticated(
                businessId = business.id,
                userId = owner.id,
                role = UserRole.OWNER,
                userSessionId = ownerLogin.session.id,
                deviceId = deviceId
            )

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

            val empVm = EmployeeManagementViewModel(env.userRepo, env.permissionRepo)
            empVm.openManagement(ownerDomain)
            awaitCondition { empVm.uiState.value.employees.size == 2 }

            empVm.selectEmployee(empVm.uiState.value.employees.first { it.id == employeeA.id })
            awaitCondition { empVm.uiState.value.selectedProfile?.isPermissionsLoading == false }

            empVm.requestResetEmployeePin()
            assertTrue(empVm.uiState.value.selectedProfile!!.isResetPinConfirmationVisible)

            val controller = Robolectric.buildActivity(ComponentActivity::class.java).setup()
            try {
                val activity = controller.get()
                val composeView = ComposeView(activity)
                composeView.setContent {
                    val state by empVm.uiState.collectAsState()
                    LaundryManagementTheme {
                        EmployeeManagementScreen(
                            activeUser = ownerDomain,
                            uiState = state,
                            onDisplayNameChange = empVm::onDisplayNameChanged,
                            onPhoneChange = empVm::onPhoneChanged,
                            onCreateEmployee = empVm::createEmployee,
                            onDismissTemporaryPin = empVm::dismissTemporaryPin,
                            onToggleEmployeeStatus = empVm::toggleEmployeeStatus,
                            onClose = empVm::closeManagement,
                            onSelectEmployee = empVm::selectEmployee,
                            onCloseEmployeeProfile = empVm::closeEmployeeProfile,
                            onToggleEmployeePermission = empVm::toggleEmployeePermission,
                            onRetryLoadEmployeePermissions = empVm::retryLoadSelectedEmployeePermissions,
                            onRequestResetEmployeePin = empVm::requestResetEmployeePin,
                            onConfirmResetEmployeePin = empVm::confirmResetEmployeePin,
                            onDismissResetEmployeePinDialog = empVm::dismissResetEmployeePinDialog,
                            onDismissResetTemporaryPin = empVm::dismissResetTemporaryPin
                        )
                    }
                }
                activity.setContentView(composeView)
                Shadows.shadowOf(Looper.getMainLooper()).idle()

                val dialogDecor = ShadowDialog.getLatestDialog()!!.window!!.decorView
                val dialogRoot = findRootForTest(dialogDecor)!!.semanticsOwner.unmergedRootSemanticsNode
                val dialogTags = mutableSetOf<String>()
                val dialogTexts = mutableSetOf<String>()
                collectTagsAndTexts(dialogRoot, dialogTags, dialogTexts)
                assertTrue(dialogTags.contains("employee_reset_pin_confirm_dialog"))

                findNodeByTag(dialogRoot, "employee_reset_pin_dialog_confirm_button")!!
                    .config[SemanticsActions.OnClick].action!!.invoke()
                ShadowDialog.getLatestDialog()?.dismiss()

                awaitCondition {
                    val p = empVm.uiState.value.selectedProfile
                    p != null && !p.isResettingPin && p.resetPinTemporaryPin != null
                }
                advanceUntilIdle()
                Shadows.shadowOf(Looper.getMainLooper()).idle()
                advanceUntilIdle()
                Shadows.shadowOf(Looper.getMainLooper()).idle()

                val resetTempPin = empVm.uiState.value.selectedProfile!!.resetPinTemporaryPin!!
                assertEquals(6, resetTempPin.length)
                assertTrue(resetTempPin.all { it.isDigit() })
                assertNotEquals("556677", resetTempPin)
                assertTrue(empVm.uiState.value.selectedProfile!!.employee.mustChangePin)
                assertTrue((empVm.uiState.value.selectedProfile!!.resetPinRevokedSessionsCount ?: 0) >= 1)

                val revealTree = renderEmployeeMgmtState(ownerDomain, empVm.uiState.value)
                assertTrue(revealTree.tags.contains("employee_profile_reset_pin_result_card"))
                assertTrue(revealTree.tags.contains("employee_profile_reset_pin_value"))
                assertTrue(revealTree.tags.contains("employee_profile_reset_pin_dismiss_button"))
                assertTrue(revealTree.texts.contains(resetTempPin))

                val dbEmpAfter = withContext(Dispatchers.IO) {
                    env.db.userDao().getUserByIdSync(employeeA.id)!!
                }
                assertEquals(1, dbEmpAfter.mustChangePin)
                assertFalse(dbEmpAfter.pinHash.contains(resetTempPin))
                assertFalse(dbEmpAfter.pinSalt.contains(resetTempPin))

                val lockedSessionAfterReset = withContext(Dispatchers.IO) {
                    env.db.userSessionDao().getSessionByIdSync(empFirstLogin.session.id)!!
                }
                assertEquals(UserSessionStatus.ENDED.name, lockedSessionAfterReset.status)

                val resetAudit = env.db.auditLogDao().getByBusinessId(business.id)
                    .lastOrNull { it.action == AuditAction.EMPLOYEE_PIN_RESET }
                assertNotNull(resetAudit)
                assertFalse((resetAudit?.beforeData ?: "").contains(resetTempPin))
                assertFalse((resetAudit?.afterData ?: "").contains(resetTempPin))

                assertFalse(empVm.uiState.value.toString().contains(resetTempPin))
                assertTrue(ShadowLog.getLogs().none { it.msg.contains(resetTempPin) })

                empVm.dismissResetTemporaryPin()
                assertNull(empVm.uiState.value.selectedProfile!!.resetPinTemporaryPin)

                empVm.requestResetEmployeePin()
                empVm.confirmResetEmployeePin()
                awaitCondition {
                    empVm.uiState.value.selectedProfile?.resetPinTemporaryPin != null &&
                        !empVm.uiState.value.selectedProfile!!.isResettingPin
                }
                val secondResetPin = empVm.uiState.value.selectedProfile!!.resetPinTemporaryPin!!
                assertTrue(ShadowLog.getLogs().none { it.msg.contains(secondResetPin) })

                empVm.selectEmployee(createdB.outcome.user)
                assertNull(empVm.uiState.value.selectedProfile?.resetPinTemporaryPin)

                empVm.resetForSessionChange()
                assertFalse(empVm.uiState.value.isOpen)
                assertNull(empVm.uiState.value.selectedProfile)

                env.sessionStore.clear()
                val coordinator = AppLockCoordinator(monotonicClockMillis = { env.monoClock.get() })
                val onboardingVm = OnboardingViewModel(
                    onboardingRepository = env.onboardingRepo,
                    sessionStore = env.sessionStore,
                    deviceRepository = env.deviceRepo,
                    userSessionRepository = env.sessionRepo,
                    securitySettingsRepository = env.settingsRepo,
                    userRepository = env.userRepo,
                    appLockCoordinator = coordinator,
                    deviceTypeProvider = { DeviceType.TABLET }
                )
                awaitCondition { onboardingVm.startupState.value is StartupUiState.NeedsPinLogin }

                onboardingVm.selectPinLoginUser(employeeA.id)

                "556677".forEach { onboardingVm.onLoginPinDigitPressed(it) }
                onboardingVm.submitPinLogin()
                awaitCondition {
                    val s = onboardingVm.startupState.value as? StartupUiState.NeedsPinLogin
                    s != null && !s.loginState.isVerifying && s.loginState.errorType != null
                }

                secondResetPin.forEach { onboardingVm.onLoginPinDigitPressed(it) }
                onboardingVm.submitPinLogin()
                awaitCondition { onboardingVm.startupState.value is StartupUiState.MustChangePin }
                val mustChangeState = onboardingVm.startupState.value as StartupUiState.MustChangePin
                assertEquals(employeeA.id, mustChangeState.user.id)
                assertTrue(mustChangeState.user.mustChangePin)
            } finally {
                Shadows.shadowOf(Looper.getMainLooper()).idle()
                controller.pause().stop().destroy()
                Shadows.shadowOf(Looper.getMainLooper()).idle()
            }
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

    private fun renderEmployeeMgmtState(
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
                        onClose = {},
                        onSelectEmployee = {},
                        onCloseEmployeeProfile = {},
                        onToggleEmployeePermission = { _, _ -> },
                        onRetryLoadEmployeePermissions = {},
                        onRequestResetEmployeePin = {},
                        onConfirmResetEmployeePin = {},
                        onDismissResetEmployeePinDialog = {},
                        onDismissResetTemporaryPin = {}
                    )
                }
            }
            activity.setContentView(composeView)
            Shadows.shadowOf(Looper.getMainLooper()).idle()
            val tags = mutableSetOf<String>()
            val texts = mutableSetOf<String>()
            findRootForTest(composeView)?.let {
                collectTagsAndTexts(it.semanticsOwner.unmergedRootSemanticsNode, tags, texts)
            }
            ShadowDialog.getLatestDialog()?.let { dialog ->
                dialog.window?.decorView?.let { dialogDecor ->
                    findRootForTest(dialogDecor)?.let {
                        collectTagsAndTexts(it.semanticsOwner.unmergedRootSemanticsNode, tags, texts)
                    }
                }
                dialog.dismiss()
            }
            return RenderedTree(tags = tags, texts = texts)
        } finally {
            controller.pause().stop().destroy()
        }
    }

    private fun renderMoreScreenTexts(
        activeUser: User,
        businessName: String
    ): List<String> {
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
            val root = findRootForTest(composeView)!!.semanticsOwner.unmergedRootSemanticsNode
            val texts = mutableListOf<String>()
            collectAllTexts(root, texts)
            return texts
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

    private fun findNodeByTag(node: SemanticsNode, tag: String): SemanticsNode? {
        if (node.config.getOrNull(SemanticsProperties.TestTag) == tag) return node
        for (child in node.children) {
            val found = findNodeByTag(child, tag)
            if (found != null) return found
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

    private fun collectAllTexts(node: SemanticsNode, textsOut: MutableList<String>) {
        node.config.getOrNull(SemanticsProperties.Text)?.forEach { annotated ->
            textsOut.add(annotated.text)
        }
        node.children.forEach { child -> collectAllTexts(child, textsOut) }
    }
}
