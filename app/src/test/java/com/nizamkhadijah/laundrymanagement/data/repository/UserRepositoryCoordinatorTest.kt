package com.nizamkhadijah.laundrymanagement.data.repository

import android.content.Context
import androidx.room.Room
import androidx.room.withTransaction
import androidx.test.core.app.ApplicationProvider
import com.nizamkhadijah.laundrymanagement.ZamiraWashApplication
import com.nizamkhadijah.laundrymanagement.data.local.dao.CreateInitialOwnerDaoOutcome
import com.nizamkhadijah.laundrymanagement.data.local.dao.UserDao
import com.nizamkhadijah.laundrymanagement.data.local.database.AppDatabase
import com.nizamkhadijah.laundrymanagement.data.local.database.DatabaseMaintenanceInProgressException
import com.nizamkhadijah.laundrymanagement.data.local.database.DatabaseMaintenancePhase
import com.nizamkhadijah.laundrymanagement.data.local.database.DatabaseOperationCoordinator
import com.nizamkhadijah.laundrymanagement.data.local.entity.BusinessEntity
import com.nizamkhadijah.laundrymanagement.data.local.entity.RegisteredDeviceEntity
import com.nizamkhadijah.laundrymanagement.data.local.entity.UserEntity
import com.nizamkhadijah.laundrymanagement.data.local.entity.UserSessionEntity
import com.nizamkhadijah.laundrymanagement.domain.model.AuditAction
import com.nizamkhadijah.laundrymanagement.domain.model.AuditEntityType
import com.nizamkhadijah.laundrymanagement.domain.model.BusinessStatus
import com.nizamkhadijah.laundrymanagement.domain.model.DeviceStatus
import com.nizamkhadijah.laundrymanagement.domain.model.DeviceType
import com.nizamkhadijah.laundrymanagement.domain.model.EmployeeCreationResult
import com.nizamkhadijah.laundrymanagement.domain.model.EmployeeListResult
import com.nizamkhadijah.laundrymanagement.domain.model.EmployeePinResetResult
import com.nizamkhadijah.laundrymanagement.domain.model.EmployeeStatusUpdateResult
import com.nizamkhadijah.laundrymanagement.domain.model.EmployeeUpdateResult
import com.nizamkhadijah.laundrymanagement.domain.model.FirstLoginPinChangeResult
import com.nizamkhadijah.laundrymanagement.domain.model.PinVerificationResult
import com.nizamkhadijah.laundrymanagement.domain.model.RegistrationStatus
import com.nizamkhadijah.laundrymanagement.domain.model.UserResult
import com.nizamkhadijah.laundrymanagement.domain.model.UserRole
import com.nizamkhadijah.laundrymanagement.domain.model.UserSessionStatus
import com.nizamkhadijah.laundrymanagement.domain.model.UserStatus
import com.nizamkhadijah.laundrymanagement.domain.security.PinHasher
import com.nizamkhadijah.laundrymanagement.domain.security.ProcessAuthSessionStore
import java.lang.reflect.InvocationTargetException
import java.security.SecureRandom
import java.util.Collections
import java.util.UUID
import java.util.concurrent.CountDownLatch
import java.util.concurrent.Executor
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicInteger
import java.util.concurrent.atomic.AtomicLong
import java.util.concurrent.atomic.AtomicReference
import kotlin.coroutines.CoroutineContext
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Runnable
import kotlinx.coroutines.async
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class UserRepositoryCoordinatorTest {

    private lateinit var context: Context
    private val fastHasher = PinHasher.createForTesting(
        defaultIterations = 10_000,
        minAllowedIterations = 10_000
    )

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
    }

    @Test
    fun `M6_01B_09_constructor_requires_explicit_databaseOperationCoordinator_without_default_and_keeps_nullable_compat`() = runBlocking {
        val nonSyntheticConstructors = UserRepositoryImpl::class.java.declaredConstructors
            .filterNot { it.isSynthetic }
        assertEquals(
            "Expected exactly one non-synthetic constructor on UserRepositoryImpl",
            1,
            nonSyntheticConstructors.size
        )
        val primaryConstructor = nonSyntheticConstructors.single()
        assertTrue(
            "Primary constructor must require DatabaseOperationCoordinator",
            primaryConstructor.parameterTypes.contains(DatabaseOperationCoordinator::class.java)
        )

        val syntheticBridge = UserRepositoryImpl::class.java.declaredConstructors
            .singleOrNull { it.isSynthetic }
        assertNotNull("Expected synthetic \$default constructor bridge", syntheticBridge)

        val db = createInMemoryDb()
        try {
            val params = syntheticBridge!!.parameterTypes
            val coordinatorIndex = params.indexOf(DatabaseOperationCoordinator::class.java)
            assertTrue("Synthetic bridge must include DatabaseOperationCoordinator parameter", coordinatorIndex >= 0)
            val args = arrayOfNulls<Any>(params.size)
            args[0] = db.userDao()
            var mask = 1 shl coordinatorIndex
            for (i in (coordinatorIndex + 1) until (params.size - 2)) {
                mask = mask or (1 shl i)
            }
            args[params.size - 2] = mask
            try {
                syntheticBridge.newInstance(*args)
                fail("Expected failure when databaseOperationCoordinator is omitted")
            } catch (e: InvocationTargetException) {
                assertTrue(
                    "Expected NullPointerException for required coordinator parameter, got ${e.targetException}",
                    e.targetException is NullPointerException
                )
            }

            // Old callers that omit nullable database/sessionStore remain compatible.
            val coordinator = DatabaseOperationCoordinator(isMainThread = { false })
            val compatRepo = UserRepositoryImpl(
                userDao = db.userDao(),
                databaseOperationCoordinator = coordinator,
                pinHasher = fastHasher
            )
            assertEquals(UserResult.Success(null), compatRepo.getPrimaryBusinessOwner())
            assertEquals(
                EmployeeCreationResult.UnauthenticatedSession,
                compatRepo.createEmployee("Kasir Compat", null)
            )
            assertEquals(0, coordinator.activeOperationCount)
        } finally {
            db.close()
        }
    }

    @Test
    fun `M6_01B_09_appContainer_injects_singleton_coordinator_into_userRepository`() = runBlocking {
        withTimeout(10_000L) {
            val app = context as ZamiraWashApplication
            val container = app.appContainer
            container.processAuthSessionStore.markAuthenticated(
                businessId = "biz-singleton-user",
                userId = "owner-singleton-user",
                role = UserRole.OWNER
            )
            try {
                val maintEntered = CompletableDeferred<Unit>()
                val releaseMaint = CompletableDeferred<Unit>()
                val maintJob = launch(start = CoroutineStart.UNDISPATCHED) {
                    container.databaseOperationCoordinator.withMaintenance(timeoutMillis = 5_000L) {
                        maintEntered.complete(Unit)
                        releaseMaint.await()
                    }
                }
                maintEntered.await()

                val repo = container.userRepository
                val validUserId = UUID.randomUUID().toString()
                assertThrowsMaintenanceInProgress { repo.createInitialOwner("123456") }
                assertThrowsMaintenanceInProgress { repo.verifyUserPin(validUserId, "123456") }
                assertThrowsMaintenanceInProgress { repo.getUserById(validUserId) }
                assertThrowsMaintenanceInProgress { repo.getPrimaryBusinessOwner() }
                assertThrowsMaintenanceInProgress { repo.createEmployee("Kasir Test", null) }
                assertThrowsMaintenanceInProgress { repo.updateEmployee(validUserId, "Kasir Update", null) }
                assertThrowsMaintenanceInProgress { repo.updateEmployeeStatus(validUserId, UserStatus.INACTIVE) }
                assertThrowsMaintenanceInProgress { repo.resetEmployeePin(validUserId) }
                assertThrowsMaintenanceInProgress { repo.getEmployeesForCurrentBusiness() }
                assertThrowsMaintenanceInProgress { repo.changeTemporaryPinOnFirstLogin("654321", "654321") }
                assertEquals(0, container.processAuthSessionStore.activeMutationLeaseCount())

                // Same singleton gate controls previously integrated repositories.
                assertThrowsMaintenanceInProgress { container.businessRepository.hasPrimaryBusiness() }
                assertThrowsMaintenanceInProgress { container.deviceRepository.getPrimaryActiveDevice("biz-singleton-user") }
                assertThrowsMaintenanceInProgress { container.onboardingProgressRepository.getProgress() }
                assertThrowsMaintenanceInProgress { container.auditLogRepository.getAuditLogsForCurrentBusiness("biz-singleton-user") }
                assertThrowsMaintenanceInProgress { container.receiptTemplateRepository.listTemplates("biz-singleton-user") }
                assertThrowsMaintenanceInProgress { container.businessSettingsRepository.getOperatingHours("biz-singleton-user") }
                assertThrowsMaintenanceInProgress { container.securitySettingsRepository.getAutoLockSettings("biz-singleton-user") }
                assertThrowsMaintenanceInProgress { container.userPermissionRepository.getPermissionsForUser("biz-singleton-user", validUserId) }

                releaseMaint.complete(Unit)
                maintJob.join()
                assertEquals(
                    DatabaseMaintenancePhase.IDLE,
                    container.databaseOperationCoordinator.maintenanceState.value.phase
                )
            } finally {
                container.processAuthSessionStore.clear()
            }
        }
    }

    @Test
    fun `M6_01B_09_all_10_suspend_operations_acquire_single_db_lease_and_release_cleanly`() = runBlocking {
        val coordinator = DatabaseOperationCoordinator(isMainThread = { false })
        val captureEnabled = AtomicBoolean(false)
        val observedLeaseCounts = Collections.synchronizedList(mutableListOf<Pair<String, Int>>())

        val db = createInMemoryDb { sqlQuery ->
            if (captureEnabled.get() && isUserRepoSql(sqlQuery)) {
                observedLeaseCounts.add(sqlQuery to coordinator.activeOperationCount)
            }
        }
        try {
            val clock = AtomicLong(1_750_400_000_000L)
            val sessionStore = ProcessAuthSessionStore()
            val bizId = "biz-${UUID.randomUUID()}"
            val deviceId = "dev-${UUID.randomUUID()}"
            val ownerSessionId = "sess-owner-${UUID.randomUUID()}"
            seedBusinessOnly(db, bizId, now = clock.get())

            val repo = UserRepositoryImpl(
                userDao = db.userDao(),
                databaseOperationCoordinator = coordinator,
                pinHasher = fastHasher,
                ioDispatcher = Dispatchers.IO,
                utcTimeProvider = { clock.addAndGet(1_000L) },
                database = db,
                sessionStore = sessionStore
            )

            fun assertSingleLeaseRecorded(label: String) {
                assertTrue("Expected SQL queries during $label", observedLeaseCounts.isNotEmpty())
                assertTrue(
                    "Expected exactly 1 active DB lease (no double-counting) in $label, got $observedLeaseCounts",
                    observedLeaseCounts.all { it.second == 1 }
                )
                assertEquals("DB lease not released after $label", 0, coordinator.activeOperationCount)
                assertEquals("Session lease not released after $label", 0, sessionStore.activeMutationLeaseCount())
            }

            // 1. createInitialOwner
            observedLeaseCounts.clear()
            captureEnabled.set(true)
            val ownerRes = repo.createInitialOwner("123456")
            captureEnabled.set(false)
            assertTrue(ownerRes is UserResult.Success)
            val owner = (ownerRes as UserResult.Success).data
            assertSingleLeaseRecorded("createInitialOwner")

            // 2. getPrimaryBusinessOwner
            observedLeaseCounts.clear()
            captureEnabled.set(true)
            val primaryOwner = repo.getPrimaryBusinessOwner()
            captureEnabled.set(false)
            assertTrue(primaryOwner is UserResult.Success && primaryOwner.data?.id == owner.id)
            assertSingleLeaseRecorded("getPrimaryBusinessOwner")

            // 3. getUserById
            observedLeaseCounts.clear()
            captureEnabled.set(true)
            val fetchedUser = repo.getUserById(owner.id)
            captureEnabled.set(false)
            assertTrue(fetchedUser is UserResult.Success && fetchedUser.data?.id == owner.id)
            assertSingleLeaseRecorded("getUserById")

            // 4. verifyUserPin
            observedLeaseCounts.clear()
            captureEnabled.set(true)
            val pinVerify = repo.verifyUserPin(owner.id, "123456")
            captureEnabled.set(false)
            assertTrue(pinVerify is PinVerificationResult.Verified)
            assertSingleLeaseRecorded("verifyUserPin")

            seedDeviceAndSession(db, bizId, owner.id, deviceId, ownerSessionId, clock.get())
            sessionStore.markAuthenticated(
                businessId = bizId,
                userId = owner.id,
                role = UserRole.OWNER,
                userSessionId = ownerSessionId,
                deviceId = deviceId
            )

            // 5. createEmployee
            observedLeaseCounts.clear()
            captureEnabled.set(true)
            val empCreation = repo.createEmployee("Kasir Lease", "081200001111")
            captureEnabled.set(false)
            assertTrue(empCreation is EmployeeCreationResult.Created)
            val emp = (empCreation as EmployeeCreationResult.Created).outcome.user
            assertSingleLeaseRecorded("createEmployee")

            // 6. getEmployeesForCurrentBusiness
            observedLeaseCounts.clear()
            captureEnabled.set(true)
            val empList = repo.getEmployeesForCurrentBusiness()
            captureEnabled.set(false)
            assertTrue(empList is EmployeeListResult.Success && empList.employees.size == 1)
            assertSingleLeaseRecorded("getEmployeesForCurrentBusiness")

            // 7. updateEmployee
            observedLeaseCounts.clear()
            captureEnabled.set(true)
            val empUpdate = repo.updateEmployee(emp.id, "Kasir Lease Baru", "081200002222")
            captureEnabled.set(false)
            assertTrue(empUpdate is EmployeeUpdateResult.Updated)
            assertSingleLeaseRecorded("updateEmployee")

            // 8. updateEmployeeStatus
            observedLeaseCounts.clear()
            captureEnabled.set(true)
            val empDeactivate = repo.updateEmployeeStatus(emp.id, UserStatus.INACTIVE)
            captureEnabled.set(false)
            assertTrue(empDeactivate is EmployeeStatusUpdateResult.Updated)
            assertSingleLeaseRecorded("updateEmployeeStatus(INACTIVE)")

            assertTrue(repo.updateEmployeeStatus(emp.id, UserStatus.ACTIVE) is EmployeeStatusUpdateResult.Updated)

            // 9. resetEmployeePin
            observedLeaseCounts.clear()
            captureEnabled.set(true)
            val resetRes = repo.resetEmployeePin(emp.id)
            captureEnabled.set(false)
            assertTrue(resetRes is EmployeePinResetResult.Reset)
            val newTempPin = (resetRes as EmployeePinResetResult.Reset).outcome.temporaryPin
            assertSingleLeaseRecorded("resetEmployeePin")

            // 10. changeTemporaryPinOnFirstLogin (authenticated as that employee)
            db.userSessionDao().endAllSessionsForUserSync(bizId, owner.id, clock.get())
            val empSessionId = "sess-emp-${UUID.randomUUID()}"
            db.userSessionDao().insertSync(
                UserSessionEntity(
                    id = empSessionId,
                    businessId = bizId,
                    userId = emp.id,
                    deviceId = deviceId,
                    status = UserSessionStatus.ACTIVE.name,
                    startedAt = clock.get(),
                    lastActivityAt = clock.get(),
                    lockedAt = null,
                    endedAt = null
                )
            )
            sessionStore.markAuthenticated(
                businessId = bizId,
                userId = emp.id,
                role = UserRole.EMPLOYEE,
                userSessionId = empSessionId,
                deviceId = deviceId
            )

            val chosenPin = if (newTempPin == "778899") "889900" else "778899"
            observedLeaseCounts.clear()
            captureEnabled.set(true)
            val pinChangeRes = repo.changeTemporaryPinOnFirstLogin(chosenPin, chosenPin)
            captureEnabled.set(false)
            assertTrue(pinChangeRes is FirstLoginPinChangeResult.Success)
            assertSingleLeaseRecorded("changeTemporaryPinOnFirstLogin")

            assertEquals(DatabaseMaintenancePhase.IDLE, coordinator.maintenanceState.value.phase)
        } finally {
            captureEnabled.set(false)
            db.close()
        }
    }

    @Test
    fun `M6_01B_09_active_maintenance_rejects_all_10_operations_with_zero_sql_and_resumes_afterwards`() = runBlocking {
        withTimeout(10_000L) {
            val coordinator = DatabaseOperationCoordinator(isMainThread = { false })
            val sqlCount = AtomicInteger(0)
            val trackingActive = AtomicBoolean(false)

            val db = createInMemoryDb { sqlQuery ->
                if (trackingActive.get() && isUserRepoSql(sqlQuery)) {
                    sqlCount.incrementAndGet()
                }
            }
            try {
                val clock = AtomicLong(1_750_400_000_000L)
                val sessionStore = ProcessAuthSessionStore()
                val fixture = seedOwnerAndEmployeeFixture(db, sessionStore, fastHasher, clock.get())
                val repo = UserRepositoryImpl(
                    userDao = db.userDao(),
                    databaseOperationCoordinator = coordinator,
                    pinHasher = fastHasher,
                    ioDispatcher = Dispatchers.IO,
                    utcTimeProvider = { clock.addAndGet(1_000L) },
                    database = db,
                    sessionStore = sessionStore
                )

                val maintEntered = CompletableDeferred<Unit>()
                val releaseMaint = CompletableDeferred<Unit>()
                val maintJob = launch(start = CoroutineStart.UNDISPATCHED) {
                    coordinator.withMaintenance(timeoutMillis = 5_000L) {
                        maintEntered.complete(Unit)
                        releaseMaint.await()
                    }
                }
                maintEntered.await()

                sqlCount.set(0)
                trackingActive.set(true)

                assertThrowsMaintenanceInProgress { repo.createInitialOwner("123456") }
                assertThrowsMaintenanceInProgress { repo.verifyUserPin(fixture.ownerId, "123456") }
                assertThrowsMaintenanceInProgress { repo.getUserById(fixture.ownerId) }
                assertThrowsMaintenanceInProgress { repo.getPrimaryBusinessOwner() }
                assertThrowsMaintenanceInProgress { repo.createEmployee("Kasir Blocked", null) }
                assertThrowsMaintenanceInProgress { repo.updateEmployee(fixture.employeeId, "Kasir Blocked", null) }
                assertThrowsMaintenanceInProgress { repo.updateEmployeeStatus(fixture.employeeId, UserStatus.INACTIVE) }
                assertThrowsMaintenanceInProgress { repo.resetEmployeePin(fixture.employeeId) }
                assertThrowsMaintenanceInProgress { repo.getEmployeesForCurrentBusiness() }
                assertThrowsMaintenanceInProgress { repo.changeTemporaryPinOnFirstLogin("445566", "445566") }

                trackingActive.set(false)
                assertEquals("Zero SQL queries allowed during ACTIVE maintenance rejection", 0, sqlCount.get())
                assertEquals(0, coordinator.activeOperationCount)
                assertEquals(0, sessionStore.activeMutationLeaseCount())

                releaseMaint.complete(Unit)
                maintJob.join()

                assertEquals(DatabaseMaintenancePhase.IDLE, coordinator.maintenanceState.value.phase)
                val ownerRead = repo.getUserById(fixture.ownerId)
                assertTrue(ownerRead is UserResult.Success && ownerRead.data?.id == fixture.ownerId)
                val created = repo.createEmployee("Kasir Pasca Maintenance", null)
                assertTrue(created is EmployeeCreationResult.Created)
                assertEquals(0, coordinator.activeOperationCount)
                assertEquals(0, sessionStore.activeMutationLeaseCount())
            } finally {
                trackingActive.set(false)
                db.close()
            }
        }
    }

    @Test
    fun `M6_01B_09_maintenance_drains_active_mutation_and_createOwnerMutex_does_not_hold_db_lease_while_waiting`() = runBlocking {
        withTimeout(10_000L) {
            val coordinator = DatabaseOperationCoordinator(isMainThread = { false })
            val clock = AtomicLong(1_750_400_000_000L)
            val pauseClock = AtomicBoolean(true)
            val clockEntered = CountDownLatch(1)
            val allowClockFinish = CountDownLatch(1)
            val sqlDuringDraining = AtomicInteger(0)
            val trackDrainingSql = AtomicBoolean(false)

            val db = createInMemoryDb { sqlQuery ->
                if (trackDrainingSql.get() && isUserRepoSql(sqlQuery)) {
                    sqlDuringDraining.incrementAndGet()
                }
            }
            try {
                // Part A: Active session mutation drains cleanly while new ops during DRAINING fail immediately with 0 SQL.
                val sessionStore = ProcessAuthSessionStore()
                val fixture = seedOwnerAndEmployeeFixture(db, sessionStore, fastHasher, clock.get())
                val repo = UserRepositoryImpl(
                    userDao = db.userDao(),
                    databaseOperationCoordinator = coordinator,
                    pinHasher = fastHasher,
                    ioDispatcher = Dispatchers.IO,
                    utcTimeProvider = {
                        if (pauseClock.compareAndSet(true, false)) {
                            clockEntered.countDown()
                            check(allowClockFinish.await(5, TimeUnit.SECONDS)) {
                                "Timed out waiting for active mutation gate"
                            }
                        }
                        clock.addAndGet(1_000L)
                    },
                    database = db,
                    sessionStore = sessionStore
                )

                val activeMutation = async(Dispatchers.IO) {
                    repo.updateEmployee(fixture.employeeId, "Kasir Diperbarui", "081234567899")
                }
                assertTrue(clockEntered.await(5, TimeUnit.SECONDS))
                assertEquals(1, coordinator.activeOperationCount)
                assertEquals(1, sessionStore.activeMutationLeaseCount())

                val maintEntered = CompletableDeferred<Unit>()
                val maintJob = launch(start = CoroutineStart.UNDISPATCHED) {
                    coordinator.withMaintenance(timeoutMillis = 5_000L) {
                        assertEquals(0, coordinator.activeOperationCount)
                        maintEntered.complete(Unit)
                    }
                }
                assertEquals(DatabaseMaintenancePhase.DRAINING, coordinator.maintenanceState.value.phase)
                assertFalse(maintEntered.isCompleted)

                trackDrainingSql.set(true)
                assertThrowsMaintenanceInProgress { repo.getUserById(fixture.ownerId) }
                assertThrowsMaintenanceInProgress { repo.getPrimaryBusinessOwner() }
                assertThrowsMaintenanceInProgress { repo.verifyUserPin(fixture.ownerId, "123456") }
                assertThrowsMaintenanceInProgress { repo.getEmployeesForCurrentBusiness() }
                assertThrowsMaintenanceInProgress { repo.createEmployee("Kasir Ditolak", null) }
                assertThrowsMaintenanceInProgress { repo.updateEmployeeStatus(fixture.employeeId, UserStatus.INACTIVE) }
                assertThrowsMaintenanceInProgress { repo.resetEmployeePin(fixture.employeeId) }
                assertThrowsMaintenanceInProgress { repo.changeTemporaryPinOnFirstLogin("778899", "778899") }
                trackDrainingSql.set(false)
                assertEquals("Zero SQL queries allowed from rejected ops during DRAINING", 0, sqlDuringDraining.get())
                assertEquals(1, coordinator.activeOperationCount)

                allowClockFinish.countDown()
                val updateResult = activeMutation.await()
                assertTrue(updateResult is EmployeeUpdateResult.Updated)
                maintEntered.await()
                maintJob.join()
                assertEquals(DatabaseMaintenancePhase.IDLE, coordinator.maintenanceState.value.phase)
                assertEquals(0, coordinator.activeOperationCount)
                assertEquals(0, sessionStore.activeMutationLeaseCount())
            } finally {
                allowClockFinish.countDown()
                trackDrainingSql.set(false)
                db.close()
            }

            // Part B: Concurrent createInitialOwner waiting on createOwnerMutex does NOT hold DB lease or extend drain.
            val ownerCoordinator = DatabaseOperationCoordinator(isMainThread = { false })
            val ownerClock = AtomicLong(1_750_400_100_000L)
            val pauseOwnerClock = AtomicBoolean(true)
            val ownerClockEntered = CountDownLatch(1)
            val allowOwnerClockFinish = CountDownLatch(1)
            val ownerDb = createInMemoryDb()
            try {
                seedBusinessOnly(ownerDb, "biz-owner-drain", now = ownerClock.get())
                val ownerRepo = UserRepositoryImpl(
                    userDao = ownerDb.userDao(),
                    databaseOperationCoordinator = ownerCoordinator,
                    pinHasher = fastHasher,
                    ioDispatcher = Dispatchers.IO,
                    utcTimeProvider = {
                        if (pauseOwnerClock.compareAndSet(true, false)) {
                            ownerClockEntered.countDown()
                            check(allowOwnerClockFinish.await(5, TimeUnit.SECONDS)) {
                                "Timed out waiting for owner setup gate"
                            }
                        }
                        ownerClock.addAndGet(1_000L)
                    }
                )

                val firstOwnerCall = async(Dispatchers.IO) {
                    ownerRepo.createInitialOwner("123456")
                }
                assertTrue(ownerClockEntered.await(5, TimeUnit.SECONDS))
                assertEquals(1, ownerCoordinator.activeOperationCount)

                // Second concurrent caller blocks on createOwnerMutex without holding a DB lease.
                val secondOwnerCall = async(Dispatchers.IO) {
                    runCatching { ownerRepo.createInitialOwner("654321") }
                }

                val maintActive = CompletableDeferred<Unit>()
                val releaseMaint = CompletableDeferred<Unit>()
                val maintJob = launch(start = CoroutineStart.UNDISPATCHED) {
                    ownerCoordinator.withMaintenance(timeoutMillis = 5_000L) {
                        maintActive.complete(Unit)
                        releaseMaint.await()
                    }
                }
                assertEquals(DatabaseMaintenancePhase.DRAINING, ownerCoordinator.maintenanceState.value.phase)
                assertEquals(
                    "Caller waiting on createOwnerMutex must not hold an extra DB lease",
                    1,
                    ownerCoordinator.activeOperationCount
                )

                allowOwnerClockFinish.countDown()
                val firstResult = firstOwnerCall.await()
                assertTrue(firstResult is UserResult.Success)

                // Maintenance immediately advances to MAINTENANCE_ACTIVE (no drain extension by waiter).
                maintActive.await()
                assertEquals(DatabaseMaintenancePhase.MAINTENANCE_ACTIVE, ownerCoordinator.maintenanceState.value.phase)

                // Second caller now enters withDatabaseOperation during MAINTENANCE_ACTIVE and is rejected.
                val secondFailure = secondOwnerCall.await().exceptionOrNull()
                assertTrue(
                    "Expected DatabaseMaintenanceInProgressException for second createInitialOwner during MAINTENANCE_ACTIVE, got $secondFailure",
                    secondFailure is DatabaseMaintenanceInProgressException
                )

                releaseMaint.complete(Unit)
                maintJob.join()
                assertEquals(DatabaseMaintenancePhase.IDLE, ownerCoordinator.maintenanceState.value.phase)
                assertEquals(0, ownerCoordinator.activeOperationCount)
            } finally {
                allowOwnerClockFinish.countDown()
                ownerDb.close()
            }
        }
    }

    @Test
    fun `M6_01B_09_pin_hashing_outside_db_lease_and_verifyUserPin_outcomes_are_preserved`() = runBlocking {
        withTimeout(10_000L) {
            // 1. Prove createInitialOwner runs pinHasher.hashPin(pin) OUTSIDE DB lease (activeOperationCount == 0).
            val coordinator = DatabaseOperationCoordinator(isMainThread = { false })
            val hashRandomEntered = CountDownLatch(1)
            val allowHashRandomFinish = CountDownLatch(1)
            val activeCountDuringHash = AtomicInteger(-1)
            val trackingSecureRandom = object : SecureRandom() {
                override fun nextBytes(bytes: ByteArray) {
                    super.nextBytes(bytes)
                    activeCountDuringHash.set(coordinator.activeOperationCount)
                    hashRandomEntered.countDown()
                    check(allowHashRandomFinish.await(5, TimeUnit.SECONDS)) {
                        "Timed out waiting inside SecureRandom"
                    }
                }
            }
            val observedSqlActiveCount = AtomicInteger(-1)
            val db = createInMemoryDb { sqlQuery ->
                val upper = sqlQuery.uppercase()
                if (upper.contains("INSERT") && upper.contains("USERS")) {
                    observedSqlActiveCount.set(coordinator.activeOperationCount)
                }
            }
            try {
                seedBusinessOnly(db, "biz-pin-lease", now = 1_750_400_200_000L)
                val trackedHasher = PinHasher.createForTesting(
                    secureRandom = trackingSecureRandom,
                    defaultIterations = 10_000,
                    minAllowedIterations = 10_000
                )
                val repo = UserRepositoryImpl(
                    userDao = db.userDao(),
                    databaseOperationCoordinator = coordinator,
                    pinHasher = trackedHasher,
                    ioDispatcher = Dispatchers.IO,
                    utcTimeProvider = { 1_750_400_200_000L }
                )

                val ownerCall = async(Dispatchers.IO) {
                    repo.createInitialOwner("246810")
                }
                assertTrue(hashRandomEntered.await(5, TimeUnit.SECONDS))
                assertEquals(
                    "DB lease must NOT be held during PBKDF2 hashPin()",
                    0,
                    activeCountDuringHash.get()
                )
                // Maintenance can enter/finish immediately while hashPin() is executing without waiting!
                var maintRanDuringHash = false
                coordinator.withMaintenance(timeoutMillis = 2_000L) {
                    maintRanDuringHash = true
                }
                assertTrue(maintRanDuringHash)

                allowHashRandomFinish.countDown()
                val created = ownerCall.await()
                assertTrue(created is UserResult.Success)
                assertEquals(1, observedSqlActiveCount.get())
                assertEquals(0, coordinator.activeOperationCount)
            } finally {
                allowHashRandomFinish.countDown()
                db.close()
            }

            // 2. Verify all verifyUserPin outcomes remain exact with DAO read inside DB lease & PBKDF2 outside.
            val verifyCoordinator = DatabaseOperationCoordinator(isMainThread = { false })
            val verifySqlLeases = Collections.synchronizedList(mutableListOf<Int>())
            val captureVerifySql = AtomicBoolean(false)
            val verifyDb = createInMemoryDb { sqlQuery ->
                if (captureVerifySql.get() && isUserRepoSql(sqlQuery)) {
                    verifySqlLeases.add(verifyCoordinator.activeOperationCount)
                }
            }
            try {
                val now = 1_750_400_300_000L
                val sessionStore = ProcessAuthSessionStore()
                val fixture = seedOwnerAndEmployeeFixture(verifyDb, sessionStore, fastHasher, now)

                // Seed legacy hash below production policy + corrupted hash + inactive user.
                val legacyHasher = PinHasher.createForTesting(defaultIterations = 2_000, minAllowedIterations = 2_000)
                val legacyHashed = legacyHasher.hashPin("112233")
                val legacyUserId = "user-legacy-${UUID.randomUUID()}"
                val corruptUserId = "user-corrupt-${UUID.randomUUID()}"
                verifyDb.withTransaction {
                    verifyDb.userDao().insertSync(
                        UserEntity(
                            id = legacyUserId,
                            businessId = fixture.businessId,
                            displayName = "Legacy Emp",
                            phone = null,
                            pinHash = legacyHashed.pinHash,
                            pinSalt = legacyHashed.pinSalt,
                            role = UserRole.EMPLOYEE.name,
                            status = UserStatus.ACTIVE.name,
                            createdAt = now,
                            lastLoginAt = null,
                            mustChangePin = 0
                        )
                    )
                    verifyDb.userDao().insertSync(
                        UserEntity(
                            id = corruptUserId,
                            businessId = fixture.businessId,
                            displayName = "Corrupt Emp",
                            phone = null,
                            pinHash = "not-valid-hash",
                            pinSalt = "bad-salt",
                            role = UserRole.EMPLOYEE.name,
                            status = UserStatus.ACTIVE.name,
                            createdAt = now,
                            lastLoginAt = null,
                            mustChangePin = 0
                        )
                    )
                }

                val prodHasher = PinHasher()
                val prodOwnerPin = "918273"
                val prodHashed = prodHasher.hashPin(prodOwnerPin)
                val prodUserId = "user-prod-${UUID.randomUUID()}"
                verifyDb.userDao().insertSync(
                    UserEntity(
                        id = prodUserId,
                        businessId = fixture.businessId,
                        displayName = "Prod User",
                        phone = null,
                        pinHash = prodHashed.pinHash,
                        pinSalt = prodHashed.pinSalt,
                        role = UserRole.EMPLOYEE.name,
                        status = UserStatus.ACTIVE.name,
                        createdAt = now,
                        lastLoginAt = null,
                        mustChangePin = 0
                    )
                )

                val prodRepo = UserRepositoryImpl(
                    userDao = verifyDb.userDao(),
                    databaseOperationCoordinator = verifyCoordinator,
                    pinHasher = prodHasher,
                    ioDispatcher = Dispatchers.IO,
                    database = verifyDb,
                    sessionStore = sessionStore
                )

                // Invalid input never acquires DB lease.
                assertEquals(PinVerificationResult.UserNotFound, prodRepo.verifyUserPin("   ", "123456"))
                assertEquals(PinVerificationResult.InvalidPinFormat, prodRepo.verifyUserPin(prodUserId, "12ab56"))

                captureVerifySql.set(true)
                val ok = prodRepo.verifyUserPin(prodUserId, prodOwnerPin)
                assertTrue(ok is PinVerificationResult.Verified && ok.user.id == prodUserId)
                assertEquals(PinVerificationResult.InvalidCredentials, prodRepo.verifyUserPin(prodUserId, "000000"))
                assertEquals(PinVerificationResult.UserNotFound, prodRepo.verifyUserPin(UUID.randomUUID().toString(), prodOwnerPin))
                assertEquals(PinVerificationResult.UserInactive, prodRepo.verifyUserPin(fixture.inactiveEmployeeId, "123456"))
                assertEquals(PinVerificationResult.UnrecognizedHashFormat, prodRepo.verifyUserPin(corruptUserId, "123456"))
                assertEquals(PinVerificationResult.ReauthenticationUpgradeRequired, prodRepo.verifyUserPin(legacyUserId, "112233"))
                assertEquals(PinVerificationResult.InvalidCredentials, prodRepo.verifyUserPin(legacyUserId, "999999"))
                captureVerifySql.set(false)

                assertTrue(verifySqlLeases.isNotEmpty() && verifySqlLeases.all { it == 1 })
                assertEquals(0, verifyCoordinator.activeOperationCount)
            } finally {
                captureVerifySql.set(false)
                verifyDb.close()
            }
        }
    }

    @Test
    fun `M6_01B_09_exceptions_and_cancellation_release_all_leases_writeMutex_and_createOwnerMutex`() = runBlocking {
        withTimeout(10_000L) {
            // 1a. Simulated ordinary DAO exceptions map to DatabaseError on suspend-DAO operations and release leases.
            val daoErrCoordinator = DatabaseOperationCoordinator(isMainThread = { false })
            val daoErrDb = createInMemoryDb()
            try {
                val failingDao = object : UserDao by daoErrDb.userDao() {
                    override suspend fun createInitialOwnerIfAbsent(
                        userId: String,
                        pinHash: String,
                        pinSalt: String,
                        createdAtUtcMillis: Long
                    ): CreateInitialOwnerDaoOutcome = throw IllegalStateException("Simulated createInitialOwner failure")

                    override suspend fun getUserById(userId: String) =
                        throw IllegalStateException("Simulated getUserById failure")

                    override suspend fun getPrimaryBusinessForOwnerSetup() =
                        throw IllegalStateException("Simulated getPrimaryBusinessOwner failure")
                }
                val failingDaoRepo = UserRepositoryImpl(
                    userDao = failingDao,
                    databaseOperationCoordinator = daoErrCoordinator,
                    pinHasher = fastHasher,
                    ioDispatcher = Dispatchers.IO,
                    database = daoErrDb
                )
                assertTrue(failingDaoRepo.createInitialOwner("123456") is UserResult.DatabaseError)
                assertTrue(failingDaoRepo.verifyUserPin("owner-err", "123456") is PinVerificationResult.DatabaseError)
                assertTrue(failingDaoRepo.getUserById("owner-err") is UserResult.DatabaseError)
                assertTrue(failingDaoRepo.getPrimaryBusinessOwner() is UserResult.DatabaseError)
                assertEquals(0, daoErrCoordinator.activeOperationCount)
                var daoErrMaintOk = false
                daoErrCoordinator.withMaintenance(timeoutMillis = 2_000L) { daoErrMaintOk = true }
                assertTrue(daoErrMaintOk)
            } finally {
                daoErrDb.close()
            }

            // 1b. Closed DB maps ordinary exceptions to DatabaseError across transaction-backed operations and releases leases.
            val closedCoordinator = DatabaseOperationCoordinator(isMainThread = { false })
            val closedSessionStore = ProcessAuthSessionStore()
            val closedDb = createInMemoryDb()
            val closedFixture = seedOwnerAndEmployeeFixture(closedDb, closedSessionStore, fastHasher)
            closedDb.close()

            val closedRepo = UserRepositoryImpl(
                userDao = closedDb.userDao(),
                databaseOperationCoordinator = closedCoordinator,
                pinHasher = fastHasher,
                ioDispatcher = Dispatchers.IO,
                database = closedDb,
                sessionStore = closedSessionStore
            )

            assertTrue(closedRepo.createEmployee("Kasir Fail", null) is EmployeeCreationResult.DatabaseError)
            assertTrue(closedRepo.updateEmployee(closedFixture.employeeId, "Kasir Fail", null) is EmployeeUpdateResult.DatabaseError)
            assertTrue(closedRepo.updateEmployeeStatus(closedFixture.employeeId, UserStatus.INACTIVE) is EmployeeStatusUpdateResult.DatabaseError)
            assertTrue(closedRepo.resetEmployeePin(closedFixture.employeeId) is EmployeePinResetResult.DatabaseError)
            assertTrue(closedRepo.getEmployeesForCurrentBusiness() is EmployeeListResult.DatabaseError)
            assertTrue(closedRepo.changeTemporaryPinOnFirstLogin("445566", "445566") is FirstLoginPinChangeResult.DatabaseError)

            assertEquals(0, closedCoordinator.activeOperationCount)
            assertEquals(0, closedSessionStore.activeMutationLeaseCount())
            var closedMaintOk = false
            closedCoordinator.withMaintenance(timeoutMillis = 2_000L) { closedMaintOk = true }
            assertTrue(closedMaintOk)

            // 2. Runtime exception in utcTimeProvider releases DB lease, session lease, writeMutex, and createOwnerMutex.
            val errCoordinator = DatabaseOperationCoordinator(isMainThread = { false })
            val errClock = AtomicLong(1_750_400_400_000L)
            val throwOnClock = AtomicBoolean(true)
            val errDb = createInMemoryDb()
            try {
                seedBusinessOnly(errDb, "biz-err-owner", now = errClock.get())
                val errSessionStore = ProcessAuthSessionStore()
                val errRepo = UserRepositoryImpl(
                    userDao = errDb.userDao(),
                    databaseOperationCoordinator = errCoordinator,
                    pinHasher = fastHasher,
                    ioDispatcher = Dispatchers.IO,
                    utcTimeProvider = {
                        if (throwOnClock.compareAndSet(true, false)) {
                            throw IllegalStateException("Simulated clock failure")
                        }
                        errClock.addAndGet(1_000L)
                    },
                    database = errDb,
                    sessionStore = errSessionStore
                )

                assertTrue(errRepo.createInitialOwner("123456") is UserResult.DatabaseError)
                assertEquals(0, errCoordinator.activeOperationCount)
                // createOwnerMutex must be released: retry succeeds.
                val ownerCreated = errRepo.createInitialOwner("123456")
                assertTrue(ownerCreated is UserResult.Success)
                val owner = (ownerCreated as UserResult.Success).data
                seedDeviceAndSession(errDb, owner.businessId, owner.id, "dev-err", "sess-err", errClock.get())
                errSessionStore.markAuthenticated(
                    businessId = owner.businessId,
                    userId = owner.id,
                    role = UserRole.OWNER,
                    userSessionId = "sess-err",
                    deviceId = "dev-err"
                )

                throwOnClock.set(true)
                assertTrue(errRepo.createEmployee("Kasir Clock Fail", null) is EmployeeCreationResult.DatabaseError)
                assertEquals(0, errCoordinator.activeOperationCount)
                assertEquals(0, errSessionStore.activeMutationLeaseCount())
                // writeMutex must be released: retry succeeds.
                assertTrue(errRepo.createEmployee("Kasir Clock Retry", null) is EmployeeCreationResult.Created)
            } finally {
                errDb.close()
            }

            // 3. Cancellation before ioDispatcher runs releases session lease and never acquires DB lease.
            suspend fun assertCancelledBeforeIo(
                sessionStore: ProcessAuthSessionStore,
                coordinator: DatabaseOperationCoordinator,
                op: suspend (CoroutineDispatcher) -> Unit
            ) {
                val dispatchEntered = CompletableDeferred<Unit>()
                val pendingDispatch = AtomicReference<Runnable?>(null)
                val pausedDispatcher = object : CoroutineDispatcher() {
                    override fun dispatch(context: CoroutineContext, block: Runnable) {
                        pendingDispatch.set(block)
                        dispatchEntered.complete(Unit)
                    }
                }
                val job = launch(start = CoroutineStart.UNDISPATCHED) {
                    op(pausedDispatcher)
                }
                dispatchEntered.await()
                assertEquals(0, coordinator.activeOperationCount)
                job.cancel()
                pendingDispatch.get()?.run()
                job.join()
                assertTrue(job.isCancelled)
                assertEquals(0, sessionStore.activeMutationLeaseCount())
                assertEquals(0, coordinator.activeOperationCount)
            }

            val preIoSessionStore = ProcessAuthSessionStore()
            preIoSessionStore.markAuthenticated("biz-cancel", "owner-cancel", role = UserRole.OWNER)
            val preIoCoordinator = DatabaseOperationCoordinator(isMainThread = { false })
            val preIoDb = createInMemoryDb()
            try {
                assertCancelledBeforeIo(preIoSessionStore, preIoCoordinator) { disp ->
                    UserRepositoryImpl(preIoDb.userDao(), preIoCoordinator, fastHasher, ioDispatcher = disp, database = preIoDb, sessionStore = preIoSessionStore)
                        .createInitialOwner("123456")
                }
                assertCancelledBeforeIo(preIoSessionStore, preIoCoordinator) { disp ->
                    UserRepositoryImpl(preIoDb.userDao(), preIoCoordinator, fastHasher, ioDispatcher = disp, database = preIoDb, sessionStore = preIoSessionStore)
                        .verifyUserPin("owner-cancel", "123456")
                }
                assertCancelledBeforeIo(preIoSessionStore, preIoCoordinator) { disp ->
                    UserRepositoryImpl(preIoDb.userDao(), preIoCoordinator, fastHasher, ioDispatcher = disp, database = preIoDb, sessionStore = preIoSessionStore)
                        .getUserById("owner-cancel")
                }
                assertCancelledBeforeIo(preIoSessionStore, preIoCoordinator) { disp ->
                    UserRepositoryImpl(preIoDb.userDao(), preIoCoordinator, fastHasher, ioDispatcher = disp, database = preIoDb, sessionStore = preIoSessionStore)
                        .getPrimaryBusinessOwner()
                }
                assertCancelledBeforeIo(preIoSessionStore, preIoCoordinator) { disp ->
                    UserRepositoryImpl(preIoDb.userDao(), preIoCoordinator, fastHasher, ioDispatcher = disp, database = preIoDb, sessionStore = preIoSessionStore)
                        .createEmployee("Kasir Cancel", null)
                }
                assertCancelledBeforeIo(preIoSessionStore, preIoCoordinator) { disp ->
                    UserRepositoryImpl(preIoDb.userDao(), preIoCoordinator, fastHasher, ioDispatcher = disp, database = preIoDb, sessionStore = preIoSessionStore)
                        .updateEmployee("emp-cancel", "Kasir Cancel", null)
                }
                assertCancelledBeforeIo(preIoSessionStore, preIoCoordinator) { disp ->
                    UserRepositoryImpl(preIoDb.userDao(), preIoCoordinator, fastHasher, ioDispatcher = disp, database = preIoDb, sessionStore = preIoSessionStore)
                        .updateEmployeeStatus("emp-cancel", UserStatus.INACTIVE)
                }
                assertCancelledBeforeIo(preIoSessionStore, preIoCoordinator) { disp ->
                    UserRepositoryImpl(preIoDb.userDao(), preIoCoordinator, fastHasher, ioDispatcher = disp, database = preIoDb, sessionStore = preIoSessionStore)
                        .resetEmployeePin("emp-cancel")
                }
                assertCancelledBeforeIo(preIoSessionStore, preIoCoordinator) { disp ->
                    UserRepositoryImpl(preIoDb.userDao(), preIoCoordinator, fastHasher, ioDispatcher = disp, database = preIoDb, sessionStore = preIoSessionStore)
                        .getEmployeesForCurrentBusiness()
                }
                assertCancelledBeforeIo(preIoSessionStore, preIoCoordinator) { disp ->
                    UserRepositoryImpl(preIoDb.userDao(), preIoCoordinator, fastHasher, ioDispatcher = disp, database = preIoDb, sessionStore = preIoSessionStore)
                        .changeTemporaryPinOnFirstLogin("654321", "654321")
                }
            } finally {
                preIoDb.close()
            }

            // 4. Mid-flight cancellation inside DB lease + writeMutex + createOwnerMutex releases everything and unblocks maintenance.
            val activeCancelCoordinator = DatabaseOperationCoordinator(isMainThread = { false })
            val cancelClock = AtomicLong(1_750_400_500_000L)
            val pauseCancelClock = AtomicBoolean(true)
            val cancelClockEntered = CountDownLatch(1)
            val releaseCancelClock = CountDownLatch(1)
            val throwCancel = AtomicBoolean(false)
            val activeCancelDb = createInMemoryDb()
            try {
                seedBusinessOnly(activeCancelDb, "biz-cancel-owner", now = cancelClock.get())
                val sessionStore = ProcessAuthSessionStore()
                val repo = UserRepositoryImpl(
                    userDao = activeCancelDb.userDao(),
                    databaseOperationCoordinator = activeCancelCoordinator,
                    pinHasher = fastHasher,
                    ioDispatcher = Dispatchers.IO,
                    utcTimeProvider = {
                        if (pauseCancelClock.compareAndSet(true, false)) {
                            cancelClockEntered.countDown()
                            check(releaseCancelClock.await(5, TimeUnit.SECONDS)) { "Timed out waiting for cancel gate" }
                            if (throwCancel.get()) {
                                throw CancellationException("Simulated cancellation inside active operation")
                            }
                        }
                        cancelClock.addAndGet(1_000L)
                    },
                    database = activeCancelDb,
                    sessionStore = sessionStore
                )

                // Cancel createInitialOwner inside createOwnerMutex + DB lease.
                val ownerJob = launch(Dispatchers.IO) {
                    repo.createInitialOwner("123456")
                }
                assertTrue(cancelClockEntered.await(5, TimeUnit.SECONDS))
                assertEquals(1, activeCancelCoordinator.activeOperationCount)

                val maintEntered1 = CompletableDeferred<Unit>()
                val maintJob1 = launch(start = CoroutineStart.UNDISPATCHED) {
                    activeCancelCoordinator.withMaintenance(timeoutMillis = 5_000L) {
                        maintEntered1.complete(Unit)
                    }
                }
                assertEquals(DatabaseMaintenancePhase.DRAINING, activeCancelCoordinator.maintenanceState.value.phase)

                throwCancel.set(true)
                ownerJob.cancel()
                releaseCancelClock.countDown()
                ownerJob.join()
                assertTrue(ownerJob.isCancelled)

                maintEntered1.await()
                maintJob1.join()
                assertEquals(0, activeCancelCoordinator.activeOperationCount)
                assertEquals(DatabaseMaintenancePhase.IDLE, activeCancelCoordinator.maintenanceState.value.phase)

                // Confirm createOwnerMutex was released: subsequent createInitialOwner succeeds.
                val ownerCreated = repo.createInitialOwner("123456")
                assertTrue(ownerCreated is UserResult.Success)
                val owner = (ownerCreated as UserResult.Success).data
                seedDeviceAndSession(activeCancelDb, owner.businessId, owner.id, "dev-cancel", "sess-cancel", cancelClock.get())
                sessionStore.markAuthenticated(
                    businessId = owner.businessId,
                    userId = owner.id,
                    role = UserRole.OWNER,
                    userSessionId = "sess-cancel",
                    deviceId = "dev-cancel"
                )

                // Now cancel createEmployee inside DB lease + writeMutex.
                val pauseEmpClock = AtomicBoolean(true)
                val empClockEntered = CountDownLatch(1)
                val releaseEmpClock = CountDownLatch(1)
                val empThrowCancel = AtomicBoolean(false)
                val empRepo = UserRepositoryImpl(
                    userDao = activeCancelDb.userDao(),
                    databaseOperationCoordinator = activeCancelCoordinator,
                    pinHasher = fastHasher,
                    ioDispatcher = Dispatchers.IO,
                    utcTimeProvider = {
                        if (pauseEmpClock.compareAndSet(true, false)) {
                            empClockEntered.countDown()
                            check(releaseEmpClock.await(5, TimeUnit.SECONDS)) { "Timed out waiting for emp cancel gate" }
                            if (empThrowCancel.get()) {
                                throw CancellationException("Simulated cancellation inside employee mutation")
                            }
                        }
                        cancelClock.addAndGet(1_000L)
                    },
                    database = activeCancelDb,
                    sessionStore = sessionStore
                )

                val empJob = launch(Dispatchers.IO) {
                    empRepo.createEmployee("Kasir Batal", null)
                }
                assertTrue(empClockEntered.await(5, TimeUnit.SECONDS))
                assertEquals(1, activeCancelCoordinator.activeOperationCount)
                assertEquals(1, sessionStore.activeMutationLeaseCount())

                val maintEntered2 = CompletableDeferred<Unit>()
                val maintJob2 = launch(start = CoroutineStart.UNDISPATCHED) {
                    activeCancelCoordinator.withMaintenance(timeoutMillis = 5_000L) {
                        maintEntered2.complete(Unit)
                    }
                }
                assertEquals(DatabaseMaintenancePhase.DRAINING, activeCancelCoordinator.maintenanceState.value.phase)

                empThrowCancel.set(true)
                empJob.cancel()
                releaseEmpClock.countDown()
                empJob.join()
                assertTrue(empJob.isCancelled)

                maintEntered2.await()
                maintJob2.join()
                assertEquals(0, activeCancelCoordinator.activeOperationCount)
                assertEquals(0, sessionStore.activeMutationLeaseCount())
                assertEquals(DatabaseMaintenancePhase.IDLE, activeCancelCoordinator.maintenanceState.value.phase)

                // Confirm writeMutex was released: subsequent createEmployee succeeds.
                assertTrue(empRepo.createEmployee("Kasir Lanjut", null) is EmployeeCreationResult.Created)
                assertEquals(0, activeCancelCoordinator.activeOperationCount)
                assertEquals(0, sessionStore.activeMutationLeaseCount())
            } finally {
                releaseCancelClock.countDown()
                activeCancelDb.close()
            }
        }
    }

    @Test
    fun `M6_01B_09_owner_tenant_employee_status_pin_and_audit_business_rules_are_preserved`() = runBlocking {
        val coordinator = DatabaseOperationCoordinator(isMainThread = { false })
        val clock = AtomicLong(1_750_400_600_000L)
        val db = createInMemoryDb()
        try {
            val sessionStore = ProcessAuthSessionStore()
            val fixture = seedOwnerAndEmployeeFixture(db, sessionStore, fastHasher, clock.get())
            val otherBizId = "biz-other-${UUID.randomUUID()}"
            val otherEmpId = "emp-other-${UUID.randomUUID()}"
            seedBusinessOnly(db, otherBizId, now = clock.get())
            val otherHashed = fastHasher.hashPin("556677")
            db.userDao().insertSync(
                UserEntity(
                    id = otherEmpId,
                    businessId = otherBizId,
                    displayName = "Kasir Tenant Lain",
                    phone = null,
                    pinHash = otherHashed.pinHash,
                    pinSalt = otherHashed.pinSalt,
                    role = UserRole.EMPLOYEE.name,
                    status = UserStatus.ACTIVE.name,
                    createdAt = clock.get(),
                    lastLoginAt = null,
                    mustChangePin = 1
                )
            )

            val repo = UserRepositoryImpl(
                userDao = db.userDao(),
                databaseOperationCoordinator = coordinator,
                pinHasher = fastHasher,
                ioDispatcher = Dispatchers.IO,
                utcTimeProvider = { clock.addAndGet(1_000L) },
                database = db,
                sessionStore = sessionStore
            )

            // Pre-lease input validation fails without acquiring DB or session leases.
            assertTrue(repo.createInitialOwner("12ab") is UserResult.ValidationError)
            assertEquals(UserResult.Success(null), repo.getUserById("   "))
            assertTrue(repo.createEmployee("   ", null) is EmployeeCreationResult.ValidationError)
            assertEquals(EmployeeUpdateResult.TargetUserNotFound, repo.updateEmployee("   ", "Nama", null))
            assertEquals(EmployeeStatusUpdateResult.TargetUserNotFound, repo.updateEmployeeStatus("   ", UserStatus.INACTIVE))
            assertEquals(EmployeePinResetResult.TargetUserNotFound, repo.resetEmployeePin("   "))
            assertEquals(FirstLoginPinChangeResult.InvalidPinFormat, repo.changeTemporaryPinOnFirstLogin("12ab", "12ab"))
            assertEquals(FirstLoginPinChangeResult.ConfirmPinMismatch, repo.changeTemporaryPinOnFirstLogin("112233", "112234"))
            assertEquals(0, coordinator.activeOperationCount)
            assertEquals(0, sessionStore.activeMutationLeaseCount())

            // Tenant isolation & target role checks.
            assertEquals(EmployeeUpdateResult.TenantMismatch, repo.updateEmployee(otherEmpId, "Hack", null))
            assertEquals(EmployeeUpdateResult.TargetNotEmployee, repo.updateEmployee(fixture.ownerId, "Hack", null))
            assertEquals(EmployeeStatusUpdateResult.TenantMismatch, repo.updateEmployeeStatus(otherEmpId, UserStatus.INACTIVE))
            assertEquals(EmployeeStatusUpdateResult.TargetNotEmployee, repo.updateEmployeeStatus(fixture.ownerId, UserStatus.INACTIVE))
            assertEquals(EmployeePinResetResult.TenantMismatch, repo.resetEmployeePin(otherEmpId))
            assertEquals(EmployeePinResetResult.TargetNotEmployee, repo.resetEmployeePin(fixture.ownerId))

            // Create employee + audit log (no PIN secrets leaked).
            val created = repo.createEmployee("Kasir Audit", "081234560000") as EmployeeCreationResult.Created
            val createdEmp = created.outcome.user
            assertTrue(createdEmp.mustChangePin)

            // Update profile -> audit log; no-op update -> no duplicate audit log.
            val updated = repo.updateEmployee(createdEmp.id, "Kasir Audit Baru", "081234561111")
            assertTrue(updated is EmployeeUpdateResult.Updated && updated.user.displayName == "Kasir Audit Baru")
            val noopUpdate = repo.updateEmployee(createdEmp.id, "Kasir Audit Baru", "081234561111")
            assertTrue(noopUpdate is EmployeeUpdateResult.Updated)

            // Deactivate employee -> revokes active session & writes EMPLOYEE_DEACTIVATED audit.
            val empDeviceId = "dev-emp-${UUID.randomUUID()}"
            val empSessionId = "sess-created-emp-${UUID.randomUUID()}"
            db.withTransaction {
                db.registeredDeviceDao().insertSync(
                    RegisteredDeviceEntity(
                        id = empDeviceId,
                        businessId = fixture.businessId,
                        deviceName = "Perangkat Kasir 2",
                        deviceType = DeviceType.PHONE.name,
                        appInstallationId = UUID.randomUUID().toString(),
                        isPrimary = 0,
                        status = DeviceStatus.ACTIVE.name,
                        registeredAt = clock.get(),
                        lastSeenAt = clock.get()
                    )
                )
                db.userSessionDao().insertSync(
                    UserSessionEntity(
                        id = empSessionId,
                        businessId = fixture.businessId,
                        userId = createdEmp.id,
                        deviceId = empDeviceId,
                        status = UserSessionStatus.ACTIVE.name,
                        startedAt = clock.get(),
                        lastActivityAt = clock.get(),
                        lockedAt = null,
                        endedAt = null
                    )
                )
            }
            assertTrue(repo.updateEmployeeStatus(createdEmp.id, UserStatus.INACTIVE) is EmployeeStatusUpdateResult.Updated)
            assertEquals(UserSessionStatus.ENDED.name, db.userSessionDao().getSessionByIdSync(empSessionId)?.status)
            assertTrue(repo.updateEmployeeStatus(createdEmp.id, UserStatus.ACTIVE) is EmployeeStatusUpdateResult.Updated)

            val reset = repo.resetEmployeePin(createdEmp.id) as EmployeePinResetResult.Reset
            val logs = db.auditLogDao().getByBusinessId(fixture.businessId, limit = 20)
            assertEquals(
                listOf(
                    AuditAction.EMPLOYEE_CREATED,
                    AuditAction.EMPLOYEE_UPDATED,
                    AuditAction.EMPLOYEE_DEACTIVATED,
                    AuditAction.EMPLOYEE_ACTIVATED,
                    AuditAction.EMPLOYEE_PIN_RESET
                ),
                logs.sortedBy { it.createdAt }.map { it.action }
            )
            assertTrue(logs.all { it.entityType == AuditEntityType.USER && it.actorUserId == fixture.ownerId })
            assertTrue(logs.none { (it.afterData ?: "").contains(created.outcome.temporaryPin) })
            assertTrue(logs.none { (it.afterData ?: "").contains(reset.outcome.temporaryPin) })

            // Non-owner session rejected on owner-only mutations and list.
            sessionStore.markAuthenticated(
                businessId = fixture.businessId,
                userId = createdEmp.id,
                role = UserRole.EMPLOYEE,
                userSessionId = null,
                deviceId = fixture.deviceId
            )
            assertEquals(EmployeeCreationResult.ActorNotActiveOwner, repo.createEmployee("Unauthorized", null))
            assertEquals(EmployeeListResult.ActorNotActiveOwner, repo.getEmployeesForCurrentBusiness())
            assertEquals(EmployeeUpdateResult.ActorNotActiveOwner, repo.updateEmployee(fixture.employeeId, "X", null))
            assertEquals(EmployeeStatusUpdateResult.ActorNotActiveOwner, repo.updateEmployeeStatus(fixture.employeeId, UserStatus.INACTIVE))
            assertEquals(EmployeePinResetResult.ActorNotActiveOwner, repo.resetEmployeePin(fixture.employeeId))

            // Unauthenticated rejected.
            sessionStore.clear()
            assertEquals(EmployeeCreationResult.UnauthenticatedSession, repo.createEmployee("Unauth", null))
            assertEquals(EmployeeListResult.UnauthenticatedSession, repo.getEmployeesForCurrentBusiness())
            assertEquals(FirstLoginPinChangeResult.UnauthenticatedSession, repo.changeTemporaryPinOnFirstLogin("334455", "334455"))

            assertEquals(0, coordinator.activeOperationCount)
            assertEquals(0, sessionStore.activeMutationLeaseCount())
        } finally {
            db.close()
        }
    }

    @Test
    fun `M6_01B_09_FIX_pin_hashing_runs_outside_db_lease_and_maintenance_drains_and_resumes_via_second_lease`() = runBlocking {
        withTimeout(10_000L) {
            val coordinator = DatabaseOperationCoordinator(isMainThread = { false })
            val captureSql = AtomicBoolean(false)
            val preCheckSqlLeases = Collections.synchronizedList(mutableListOf<Int>())
            val writeSqlLeases = Collections.synchronizedList(mutableListOf<Pair<String, Int>>())
            val inWritePhase = AtomicBoolean(false)

            val db = createInMemoryDb { sqlQuery ->
                if (captureSql.get() && isUserRepoSql(sqlQuery)) {
                    val activeCount = coordinator.activeOperationCount
                    val upper = sqlQuery.uppercase()
                    if (inWritePhase.get() && (upper.contains("INSERT") || upper.contains("UPDATE"))) {
                        writeSqlLeases.add(sqlQuery to activeCount)
                    } else if (!inWritePhase.get()) {
                        preCheckSqlLeases.add(activeCount)
                    }
                }
            }
            try {
                val clock = AtomicLong(1_750_500_000_000L)
                val sessionStore = ProcessAuthSessionStore()
                val fixture = seedOwnerAndEmployeeFixture(db, sessionStore, fastHasher, clock.get())

                val pauseNextInt = AtomicBoolean(false)
                val nextIntEntered = AtomicReference<CountDownLatch?>(null)
                val allowNextInt = AtomicReference<CountDownLatch?>(null)
                val activeCountDuringTempPin = AtomicInteger(-1)

                val pauseNextBytes = AtomicBoolean(false)
                val nextBytesEntered = AtomicReference<CountDownLatch?>(null)
                val allowNextBytes = AtomicReference<CountDownLatch?>(null)
                val activeCountDuringHashPin = AtomicInteger(-1)

                val trackedRandom = object : SecureRandom() {
                    override fun nextInt(bound: Int): Int {
                        val value = super.nextInt(bound)
                        if (pauseNextInt.compareAndSet(true, false)) {
                            activeCountDuringTempPin.set(coordinator.activeOperationCount)
                            nextIntEntered.get()?.countDown()
                            check(allowNextInt.get()!!.await(5, TimeUnit.SECONDS)) {
                                "Timed out waiting inside nextInt gate"
                            }
                        }
                        return value
                    }

                    override fun nextBytes(bytes: ByteArray) {
                        super.nextBytes(bytes)
                        if (pauseNextBytes.compareAndSet(true, false)) {
                            activeCountDuringHashPin.set(coordinator.activeOperationCount)
                            nextBytesEntered.get()?.countDown()
                            check(allowNextBytes.get()!!.await(5, TimeUnit.SECONDS)) {
                                "Timed out waiting inside nextBytes gate"
                            }
                        }
                    }
                }
                val trackedHasher = PinHasher.createForTesting(
                    secureRandom = trackedRandom,
                    defaultIterations = 10_000,
                    minAllowedIterations = 10_000
                )
                val repo = UserRepositoryImpl(
                    userDao = db.userDao(),
                    databaseOperationCoordinator = coordinator,
                    pinHasher = trackedHasher,
                    ioDispatcher = Dispatchers.IO,
                    utcTimeProvider = { clock.addAndGet(1_000L) },
                    database = db,
                    sessionStore = sessionStore
                )

                // 1. createEmployee: DB lease #1 releases after pre-check; temp PIN + hashPin run with activeCount == 0; maintenance drains cleanly; DB lease #2 writes.
                val createTempEntered = CountDownLatch(1)
                val createTempRelease = CountDownLatch(1)
                val createHashEntered = CountDownLatch(1)
                val createHashRelease = CountDownLatch(1)
                nextIntEntered.set(createTempEntered)
                allowNextInt.set(createTempRelease)
                nextBytesEntered.set(createHashEntered)
                allowNextBytes.set(createHashRelease)
                pauseNextInt.set(true)
                pauseNextBytes.set(false)
                preCheckSqlLeases.clear()
                writeSqlLeases.clear()
                inWritePhase.set(false)
                captureSql.set(true)

                val createJob = async(Dispatchers.IO) {
                    repo.createEmployee("Kasir Dua Fase", "081211112222")
                }
                assertTrue(createTempEntered.await(5, TimeUnit.SECONDS))
                assertEquals("createEmployee temp PIN must run outside DB lease", 0, activeCountDuringTempPin.get())
                assertTrue("Pre-check SQL must run with DB lease #1 == 1", preCheckSqlLeases.isNotEmpty() && preCheckSqlLeases.all { it == 1 })
                pauseNextBytes.set(true)
                createTempRelease.countDown()

                assertTrue(createHashEntered.await(5, TimeUnit.SECONDS))
                assertEquals("createEmployee hashPin must run outside DB lease", 0, activeCountDuringHashPin.get())
                assertEquals(0, coordinator.activeOperationCount)

                var maintRanDuringCreateHash = false
                coordinator.withMaintenance(timeoutMillis = 2_000L) {
                    assertEquals(0, coordinator.activeOperationCount)
                    maintRanDuringCreateHash = true
                }
                assertTrue(maintRanDuringCreateHash)

                inWritePhase.set(true)
                createHashRelease.countDown()
                val createRes = createJob.await() as EmployeeCreationResult.Created
                captureSql.set(false)
                assertTrue("createEmployee write SQL must acquire DB lease #2", writeSqlLeases.isNotEmpty() && writeSqlLeases.all { it.second == 1 })
                assertEquals(0, coordinator.activeOperationCount)
                assertEquals(0, sessionStore.activeMutationLeaseCount())

                // 2. resetEmployeePin: DB lease #1 releases; temp PIN + hashPin run with activeCount == 0; maintenance drains cleanly; DB lease #2 writes.
                val resetTempEntered = CountDownLatch(1)
                val resetTempRelease = CountDownLatch(1)
                val resetHashEntered = CountDownLatch(1)
                val resetHashRelease = CountDownLatch(1)
                nextIntEntered.set(resetTempEntered)
                allowNextInt.set(resetTempRelease)
                nextBytesEntered.set(resetHashEntered)
                allowNextBytes.set(resetHashRelease)
                pauseNextInt.set(true)
                pauseNextBytes.set(false)
                preCheckSqlLeases.clear()
                writeSqlLeases.clear()
                inWritePhase.set(false)
                captureSql.set(true)

                val resetJob = async(Dispatchers.IO) {
                    repo.resetEmployeePin(createRes.outcome.user.id)
                }
                assertTrue(resetTempEntered.await(5, TimeUnit.SECONDS))
                assertEquals("resetEmployeePin temp PIN must run outside DB lease", 0, activeCountDuringTempPin.get())
                assertTrue("Pre-check SQL must run with DB lease #1 == 1", preCheckSqlLeases.isNotEmpty() && preCheckSqlLeases.all { it == 1 })
                pauseNextBytes.set(true)
                resetTempRelease.countDown()

                assertTrue(resetHashEntered.await(5, TimeUnit.SECONDS))
                assertEquals("resetEmployeePin hashPin must run outside DB lease", 0, activeCountDuringHashPin.get())
                assertEquals(0, coordinator.activeOperationCount)

                var maintRanDuringResetHash = false
                coordinator.withMaintenance(timeoutMillis = 2_000L) {
                    assertEquals(0, coordinator.activeOperationCount)
                    maintRanDuringResetHash = true
                }
                assertTrue(maintRanDuringResetHash)

                inWritePhase.set(true)
                resetHashRelease.countDown()
                val resetRes = resetJob.await() as EmployeePinResetResult.Reset
                captureSql.set(false)
                assertTrue("resetEmployeePin write SQL must acquire DB lease #2", writeSqlLeases.isNotEmpty() && writeSqlLeases.all { it.second == 1 })
                assertEquals(0, coordinator.activeOperationCount)
                assertEquals(0, sessionStore.activeMutationLeaseCount())

                // 3. changeTemporaryPinOnFirstLogin: DB lease #1 releases; verifyPin + hashPin run with activeCount == 0; maintenance drains cleanly; DB lease #2 writes.
                val empDeviceId = "dev-emp-${UUID.randomUUID()}"
                val empSessionId = "sess-emp-${UUID.randomUUID()}"
                db.withTransaction {
                    db.registeredDeviceDao().insertSync(
                        RegisteredDeviceEntity(
                            id = empDeviceId,
                            businessId = fixture.businessId,
                            deviceName = "Perangkat Kasir 2",
                            deviceType = DeviceType.PHONE.name,
                            appInstallationId = UUID.randomUUID().toString(),
                            isPrimary = 0,
                            status = DeviceStatus.ACTIVE.name,
                            registeredAt = clock.get(),
                            lastSeenAt = clock.get()
                        )
                    )
                    db.userSessionDao().insertSync(
                        UserSessionEntity(
                            id = empSessionId,
                            businessId = fixture.businessId,
                            userId = createRes.outcome.user.id,
                            deviceId = empDeviceId,
                            status = UserSessionStatus.ACTIVE.name,
                            startedAt = clock.get(),
                            lastActivityAt = clock.get(),
                            lockedAt = null,
                            endedAt = null
                        )
                    )
                }
                sessionStore.markAuthenticated(
                    businessId = fixture.businessId,
                    userId = createRes.outcome.user.id,
                    role = UserRole.EMPLOYEE,
                    userSessionId = empSessionId,
                    deviceId = empDeviceId
                )

                // SameAsTemporaryPin triggers inside verifyPin outside DB lease #1 and never touches write SQL or DB lease #2.
                val tempPin = resetRes.outcome.temporaryPin
                writeSqlLeases.clear()
                inWritePhase.set(true)
                captureSql.set(true)
                assertEquals(
                    FirstLoginPinChangeResult.SameAsTemporaryPin,
                    repo.changeTemporaryPinOnFirstLogin(tempPin, tempPin)
                )
                captureSql.set(false)
                assertEquals(0, writeSqlLeases.size)
                assertEquals(0, coordinator.activeOperationCount)

                val chosenNewPin = if (tempPin == "778899") "889900" else "778899"
                val changeHashEntered = CountDownLatch(1)
                val changeHashRelease = CountDownLatch(1)
                nextBytesEntered.set(changeHashEntered)
                allowNextBytes.set(changeHashRelease)
                pauseNextBytes.set(true)
                preCheckSqlLeases.clear()
                writeSqlLeases.clear()
                inWritePhase.set(false)
                captureSql.set(true)

                val changeJob = async(Dispatchers.IO) {
                    repo.changeTemporaryPinOnFirstLogin(chosenNewPin, chosenNewPin)
                }
                assertTrue(changeHashEntered.await(5, TimeUnit.SECONDS))
                assertEquals("changeTemporaryPinOnFirstLogin hashPin must run outside DB lease", 0, activeCountDuringHashPin.get())
                assertTrue("Pre-check SQL must run with DB lease #1 == 1", preCheckSqlLeases.isNotEmpty() && preCheckSqlLeases.all { it == 1 })
                assertEquals(0, coordinator.activeOperationCount)

                var maintRanDuringChangeHash = false
                coordinator.withMaintenance(timeoutMillis = 2_000L) {
                    assertEquals(0, coordinator.activeOperationCount)
                    maintRanDuringChangeHash = true
                }
                assertTrue(maintRanDuringChangeHash)

                inWritePhase.set(true)
                changeHashRelease.countDown()
                val changeRes = changeJob.await()
                captureSql.set(false)
                assertTrue(changeRes is FirstLoginPinChangeResult.Success)
                assertTrue("changeTemporaryPinOnFirstLogin write SQL must acquire DB lease #2", writeSqlLeases.isNotEmpty() && writeSqlLeases.all { it.second == 1 })
                assertEquals(0, coordinator.activeOperationCount)
                assertEquals(0, sessionStore.activeMutationLeaseCount())
            } finally {
                captureSql.set(false)
                db.close()
            }
        }
    }

    @Test
    fun `M6_01B_09_FIX_active_maintenance_during_hashing_rejects_second_db_lease_with_zero_write_sql`() = runBlocking {
        withTimeout(10_000L) {
            val coordinator = DatabaseOperationCoordinator(isMainThread = { false })
            val trackWriteSql = AtomicBoolean(false)
            val writeSqlCount = AtomicInteger(0)

            val db = createInMemoryDb { sqlQuery ->
                if (trackWriteSql.get() && isUserRepoSql(sqlQuery)) {
                    val upper = sqlQuery.uppercase()
                    if (upper.contains("INSERT") || upper.contains("UPDATE") || upper.contains("DELETE")) {
                        writeSqlCount.incrementAndGet()
                    }
                }
            }
            try {
                val clock = AtomicLong(1_750_500_100_000L)
                val sessionStore = ProcessAuthSessionStore()
                val fixture = seedOwnerAndEmployeeFixture(db, sessionStore, fastHasher, clock.get())

                val pauseHash = AtomicBoolean(false)
                val hashEntered = AtomicReference<CountDownLatch?>(null)
                val releaseHash = AtomicReference<CountDownLatch?>(null)
                val trackedRandom = object : SecureRandom() {
                    override fun nextBytes(bytes: ByteArray) {
                        super.nextBytes(bytes)
                        if (pauseHash.compareAndSet(true, false)) {
                            hashEntered.get()?.countDown()
                            check(releaseHash.get()!!.await(5, TimeUnit.SECONDS)) {
                                "Timed out waiting inside SecureRandom"
                            }
                        }
                    }
                }
                val repo = UserRepositoryImpl(
                    userDao = db.userDao(),
                    databaseOperationCoordinator = coordinator,
                    pinHasher = PinHasher.createForTesting(
                        secureRandom = trackedRandom,
                        defaultIterations = 10_000,
                        minAllowedIterations = 10_000
                    ),
                    ioDispatcher = Dispatchers.IO,
                    utcTimeProvider = { clock.addAndGet(1_000L) },
                    database = db,
                    sessionStore = sessionStore
                )

                suspend fun verifyRejectsSecondLeaseDuringMaintenance(
                    op: suspend () -> Any?
                ) {
                    val entered = CountDownLatch(1)
                    val release = CountDownLatch(1)
                    hashEntered.set(entered)
                    releaseHash.set(release)
                    pauseHash.set(true)

                    val job = async(Dispatchers.IO) {
                        runCatching { op() }
                    }
                    assertTrue(entered.await(5, TimeUnit.SECONDS))
                    assertEquals(0, coordinator.activeOperationCount)

                    val maintEntered = CompletableDeferred<Unit>()
                    val releaseMaint = CompletableDeferred<Unit>()
                    val maintJob = launch(start = CoroutineStart.UNDISPATCHED) {
                        coordinator.withMaintenance(timeoutMillis = 5_000L) {
                            maintEntered.complete(Unit)
                            releaseMaint.await()
                        }
                    }
                    maintEntered.await()
                    assertEquals(DatabaseMaintenancePhase.MAINTENANCE_ACTIVE, coordinator.maintenanceState.value.phase)

                    writeSqlCount.set(0)
                    trackWriteSql.set(true)
                    release.countDown()
                    val failure = job.await().exceptionOrNull()
                    trackWriteSql.set(false)

                    assertTrue(
                        "Expected DatabaseMaintenanceInProgressException when asking for DB lease #2 during maintenance, got $failure",
                        failure is DatabaseMaintenanceInProgressException
                    )
                    assertEquals("Zero write SQL allowed when DB lease #2 is rejected", 0, writeSqlCount.get())
                    assertEquals(0, coordinator.activeOperationCount)
                    assertEquals(0, sessionStore.activeMutationLeaseCount())

                    releaseMaint.complete(Unit)
                    maintJob.join()
                    assertEquals(DatabaseMaintenancePhase.IDLE, coordinator.maintenanceState.value.phase)
                }

                // 1. createEmployee rejected at DB lease #2, then subsequent createEmployee succeeds (writeMutex released).
                verifyRejectsSecondLeaseDuringMaintenance {
                    repo.createEmployee("Kasir Maint Tolak", null)
                }
                assertTrue(repo.createEmployee("Kasir Lanjut", null) is EmployeeCreationResult.Created)

                // 2. resetEmployeePin rejected at DB lease #2, then subsequent resetEmployeePin succeeds (writeMutex released).
                verifyRejectsSecondLeaseDuringMaintenance {
                    repo.resetEmployeePin(fixture.employeeId)
                }
                assertTrue(repo.resetEmployeePin(fixture.employeeId) is EmployeePinResetResult.Reset)

                // 3. changeTemporaryPinOnFirstLogin rejected at DB lease #2, then subsequent call succeeds (writeMutex released).
                val empDeviceId = "dev-emp-maint-${UUID.randomUUID()}"
                val empSessionId = "sess-emp-maint-${UUID.randomUUID()}"
                db.withTransaction {
                    db.registeredDeviceDao().insertSync(
                        RegisteredDeviceEntity(
                            id = empDeviceId,
                            businessId = fixture.businessId,
                            deviceName = "Perangkat Kasir 3",
                            deviceType = DeviceType.PHONE.name,
                            appInstallationId = UUID.randomUUID().toString(),
                            isPrimary = 0,
                            status = DeviceStatus.ACTIVE.name,
                            registeredAt = clock.get(),
                            lastSeenAt = clock.get()
                        )
                    )
                    db.userSessionDao().insertSync(
                        UserSessionEntity(
                            id = empSessionId,
                            businessId = fixture.businessId,
                            userId = fixture.employeeId,
                            deviceId = empDeviceId,
                            status = UserSessionStatus.ACTIVE.name,
                            startedAt = clock.get(),
                            lastActivityAt = clock.get(),
                            lockedAt = null,
                            endedAt = null
                        )
                    )
                }
                sessionStore.markAuthenticated(
                    businessId = fixture.businessId,
                    userId = fixture.employeeId,
                    role = UserRole.EMPLOYEE,
                    userSessionId = empSessionId,
                    deviceId = empDeviceId
                )

                verifyRejectsSecondLeaseDuringMaintenance {
                    repo.changeTemporaryPinOnFirstLogin("654987", "654987")
                }
                assertTrue(repo.changeTemporaryPinOnFirstLogin("654987", "654987") is FirstLoginPinChangeResult.Success)
                assertEquals(0, coordinator.activeOperationCount)
                assertEquals(0, sessionStore.activeMutationLeaseCount())
            } finally {
                trackWriteSql.set(false)
                db.close()
            }
        }
    }

    @Test
    fun `M6_01B_09_FIX_cancellation_during_hashing_releases_all_leases_and_writeMutex`() = runBlocking {
        withTimeout(10_000L) {
            val coordinator = DatabaseOperationCoordinator(isMainThread = { false })
            val trackWriteSql = AtomicBoolean(false)
            val writeSqlCount = AtomicInteger(0)

            val db = createInMemoryDb { sqlQuery ->
                if (trackWriteSql.get() && isUserRepoSql(sqlQuery)) {
                    val upper = sqlQuery.uppercase()
                    if (upper.contains("INSERT") || upper.contains("UPDATE")) {
                        writeSqlCount.incrementAndGet()
                    }
                }
            }
            try {
                val clock = AtomicLong(1_750_500_200_000L)
                val sessionStore = ProcessAuthSessionStore()
                val fixture = seedOwnerAndEmployeeFixture(db, sessionStore, fastHasher, clock.get())

                val pauseHash = AtomicBoolean(false)
                val hashEntered = AtomicReference<CountDownLatch?>(null)
                val releaseHash = AtomicReference<CountDownLatch?>(null)
                val trackedRandom = object : SecureRandom() {
                    override fun nextBytes(bytes: ByteArray) {
                        super.nextBytes(bytes)
                        if (pauseHash.compareAndSet(true, false)) {
                            hashEntered.get()?.countDown()
                            check(releaseHash.get()!!.await(5, TimeUnit.SECONDS)) {
                                "Timed out waiting inside SecureRandom"
                            }
                        }
                    }
                }
                val repo = UserRepositoryImpl(
                    userDao = db.userDao(),
                    databaseOperationCoordinator = coordinator,
                    pinHasher = PinHasher.createForTesting(
                        secureRandom = trackedRandom,
                        defaultIterations = 10_000,
                        minAllowedIterations = 10_000
                    ),
                    ioDispatcher = Dispatchers.IO,
                    utcTimeProvider = { clock.addAndGet(1_000L) },
                    database = db,
                    sessionStore = sessionStore
                )

                suspend fun verifyCancelDuringHash(op: suspend () -> Unit) {
                    val entered = CountDownLatch(1)
                    val release = CountDownLatch(1)
                    hashEntered.set(entered)
                    releaseHash.set(release)
                    pauseHash.set(true)

                    val job = launch(Dispatchers.IO) { op() }
                    assertTrue(entered.await(5, TimeUnit.SECONDS))
                    assertEquals(0, coordinator.activeOperationCount)
                    assertEquals(1, sessionStore.activeMutationLeaseCount())

                    writeSqlCount.set(0)
                    trackWriteSql.set(true)
                    job.cancel()
                    release.countDown()
                    job.join()
                    trackWriteSql.set(false)

                    assertTrue(job.isCancelled)
                    assertEquals("Cancelled operation must not execute write SQL", 0, writeSqlCount.get())
                    assertEquals(0, coordinator.activeOperationCount)
                    assertEquals(0, sessionStore.activeMutationLeaseCount())

                    var maintOk = false
                    coordinator.withMaintenance(timeoutMillis = 2_000L) { maintOk = true }
                    assertTrue(maintOk)
                }

                verifyCancelDuringHash { repo.createEmployee("Kasir Batal Hash", null) }
                assertTrue(repo.createEmployee("Kasir Setelah Batal", null) is EmployeeCreationResult.Created)

                verifyCancelDuringHash { repo.resetEmployeePin(fixture.employeeId) }
                assertTrue(repo.resetEmployeePin(fixture.employeeId) is EmployeePinResetResult.Reset)

                val empDeviceId = "dev-emp-cancel-${UUID.randomUUID()}"
                val empSessionId = "sess-emp-cancel-${UUID.randomUUID()}"
                db.withTransaction {
                    db.registeredDeviceDao().insertSync(
                        RegisteredDeviceEntity(
                            id = empDeviceId,
                            businessId = fixture.businessId,
                            deviceName = "Perangkat Kasir 4",
                            deviceType = DeviceType.PHONE.name,
                            appInstallationId = UUID.randomUUID().toString(),
                            isPrimary = 0,
                            status = DeviceStatus.ACTIVE.name,
                            registeredAt = clock.get(),
                            lastSeenAt = clock.get()
                        )
                    )
                    db.userSessionDao().insertSync(
                        UserSessionEntity(
                            id = empSessionId,
                            businessId = fixture.businessId,
                            userId = fixture.employeeId,
                            deviceId = empDeviceId,
                            status = UserSessionStatus.ACTIVE.name,
                            startedAt = clock.get(),
                            lastActivityAt = clock.get(),
                            lockedAt = null,
                            endedAt = null
                        )
                    )
                }
                sessionStore.markAuthenticated(
                    businessId = fixture.businessId,
                    userId = fixture.employeeId,
                    role = UserRole.EMPLOYEE,
                    userSessionId = empSessionId,
                    deviceId = empDeviceId
                )

                verifyCancelDuringHash { repo.changeTemporaryPinOnFirstLogin("556644", "556644") }
                assertTrue(repo.changeTemporaryPinOnFirstLogin("556644", "556644") is FirstLoginPinChangeResult.Success)
                assertEquals(0, coordinator.activeOperationCount)
                assertEquals(0, sessionStore.activeMutationLeaseCount())
            } finally {
                trackWriteSql.set(false)
                db.close()
            }
        }
    }

    @Test
    fun `M6_01B_09_FIX_final_transaction_revalidates_concurrent_state_and_commits_atomically`() = runBlocking {
        withTimeout(10_000L) {
            // Part A: Mid-hashing DB mutations between DB lease #1 and DB lease #2 are caught by final transaction re-validation.
            val coordinator = DatabaseOperationCoordinator(isMainThread = { false })
            val db = createInMemoryDb()
            try {
                val clock = AtomicLong(1_750_500_300_000L)
                val sessionStore = ProcessAuthSessionStore()
                val fixture = seedOwnerAndEmployeeFixture(db, sessionStore, fastHasher, clock.get())

                val pauseHash = AtomicBoolean(false)
                val hashEntered = AtomicReference<CountDownLatch?>(null)
                val releaseHash = AtomicReference<CountDownLatch?>(null)
                val trackedRandom = object : SecureRandom() {
                    override fun nextBytes(bytes: ByteArray) {
                        super.nextBytes(bytes)
                        if (pauseHash.compareAndSet(true, false)) {
                            hashEntered.get()?.countDown()
                            check(releaseHash.get()!!.await(5, TimeUnit.SECONDS)) {
                                "Timed out waiting inside SecureRandom"
                            }
                        }
                    }
                }
                val repo = UserRepositoryImpl(
                    userDao = db.userDao(),
                    databaseOperationCoordinator = coordinator,
                    pinHasher = PinHasher.createForTesting(
                        secureRandom = trackedRandom,
                        defaultIterations = 10_000,
                        minAllowedIterations = 10_000
                    ),
                    ioDispatcher = Dispatchers.IO,
                    utcTimeProvider = { clock.addAndGet(1_000L) },
                    database = db,
                    sessionStore = sessionStore
                )

                // A1. resetEmployeePin: target promoted to OWNER while hashing -> DB lease #2 rejects TargetNotEmployee with no mutation or audit log.
                val resetEntered = CountDownLatch(1)
                val resetRelease = CountDownLatch(1)
                hashEntered.set(resetEntered)
                releaseHash.set(resetRelease)
                pauseHash.set(true)

                val originalEmpBeforeReset = db.userDao().getUserByIdSync(fixture.employeeId)!!
                val resetJob = async(Dispatchers.IO) { repo.resetEmployeePin(fixture.employeeId) }
                assertTrue(resetEntered.await(5, TimeUnit.SECONDS))
                db.openHelper.writableDatabase.execSQL(
                    "UPDATE users SET role = ?, status = ? WHERE id = ?",
                    arrayOf<Any>(UserRole.OWNER.name, UserStatus.INACTIVE.name, fixture.employeeId)
                )
                resetRelease.countDown()
                assertEquals(EmployeePinResetResult.TargetNotEmployee, resetJob.await())
                val empAfterRejectedReset = db.userDao().getUserByIdSync(fixture.employeeId)!!
                assertEquals(originalEmpBeforeReset.pinHash, empAfterRejectedReset.pinHash)
                assertEquals(0, db.auditLogDao().getByBusinessId(fixture.businessId, limit = 20).size)

                // Restore target role back to EMPLOYEE for subsequent checks.
                db.openHelper.writableDatabase.execSQL(
                    "UPDATE users SET role = ?, status = ? WHERE id = ?",
                    arrayOf<Any>(UserRole.EMPLOYEE.name, UserStatus.ACTIVE.name, fixture.employeeId)
                )

                // A2. createEmployee: owner DB session ended while hashing -> DB lease #2 rejects InvalidSession with no employee or audit log.
                val createEntered = CountDownLatch(1)
                val createRelease = CountDownLatch(1)
                hashEntered.set(createEntered)
                releaseHash.set(createRelease)
                pauseHash.set(true)

                val createJob = async(Dispatchers.IO) { repo.createEmployee("Kasir Session Revoked", null) }
                assertTrue(createEntered.await(5, TimeUnit.SECONDS))
                db.userSessionDao().endAllSessionsForUserSync(fixture.businessId, fixture.ownerId, clock.get())
                createRelease.countDown()
                assertEquals(EmployeeCreationResult.InvalidSession, createJob.await())
                assertEquals(2, db.userDao().getEmployeesByBusiness(fixture.businessId).size)
                assertEquals(0, db.auditLogDao().getByBusinessId(fixture.businessId, limit = 20).size)

                // A3. changeTemporaryPinOnFirstLogin: user pinHash rotated concurrently while hashing -> DB lease #2 rejects InvalidSession and keeps mustChangePin == 1.
                val empDeviceId = "dev-emp-race-${UUID.randomUUID()}"
                val empSessionId = "sess-emp-race-${UUID.randomUUID()}"
                db.withTransaction {
                    db.registeredDeviceDao().insertSync(
                        RegisteredDeviceEntity(
                            id = empDeviceId,
                            businessId = fixture.businessId,
                            deviceName = "Perangkat Kasir 5",
                            deviceType = DeviceType.PHONE.name,
                            appInstallationId = UUID.randomUUID().toString(),
                            isPrimary = 0,
                            status = DeviceStatus.ACTIVE.name,
                            registeredAt = clock.get(),
                            lastSeenAt = clock.get()
                        )
                    )
                    db.userSessionDao().insertSync(
                        UserSessionEntity(
                            id = empSessionId,
                            businessId = fixture.businessId,
                            userId = fixture.employeeId,
                            deviceId = empDeviceId,
                            status = UserSessionStatus.ACTIVE.name,
                            startedAt = clock.get(),
                            lastActivityAt = clock.get(),
                            lockedAt = null,
                            endedAt = null
                        )
                    )
                }
                sessionStore.markAuthenticated(
                    businessId = fixture.businessId,
                    userId = fixture.employeeId,
                    role = UserRole.EMPLOYEE,
                    userSessionId = empSessionId,
                    deviceId = empDeviceId
                )

                val changeEntered = CountDownLatch(1)
                val changeRelease = CountDownLatch(1)
                hashEntered.set(changeEntered)
                releaseHash.set(changeRelease)
                pauseHash.set(true)

                val changeJob = async(Dispatchers.IO) { repo.changeTemporaryPinOnFirstLogin("445566", "445566") }
                assertTrue(changeEntered.await(5, TimeUnit.SECONDS))
                val rotatedHash = fastHasher.hashPin("998877")
                db.userDao().resetEmployeePinSync(
                    userId = fixture.employeeId,
                    businessId = fixture.businessId,
                    pinHash = rotatedHash.pinHash,
                    pinSalt = rotatedHash.pinSalt
                )
                changeRelease.countDown()
                assertEquals(FirstLoginPinChangeResult.InvalidSession, changeJob.await())
                val empAfterRace = db.userDao().getUserByIdSync(fixture.employeeId)!!
                assertEquals(rotatedHash.pinHash, empAfterRace.pinHash)
                assertEquals(1, empAfterRace.mustChangePin)
                assertEquals(0, db.auditLogDao().getByBusinessId(fixture.businessId, limit = 20).size)
            } finally {
                db.close()
            }

            // Part B: Failure mid-transaction inside DB lease #2 rolls back user + session + audit writes atomically.
            val atomCoordinator = DatabaseOperationCoordinator(isMainThread = { false })
            val atomDb = createInMemoryDb()
            try {
                val atomClock = AtomicLong(1_750_500_400_000L)
                val atomSessionStore = ProcessAuthSessionStore()
                val atomFixture = seedOwnerAndEmployeeFixture(atomDb, atomSessionStore, fastHasher, atomClock.get())
                val throwOnAuditUuidCall = AtomicInteger(-1)
                val uuidCalls = AtomicInteger(0)

                val atomRepo = UserRepositoryImpl(
                    userDao = atomDb.userDao(),
                    databaseOperationCoordinator = atomCoordinator,
                    pinHasher = fastHasher,
                    ioDispatcher = Dispatchers.IO,
                    utcTimeProvider = { atomClock.addAndGet(1_000L) },
                    uuidGenerator = {
                        val callIndex = uuidCalls.incrementAndGet()
                        if (throwOnAuditUuidCall.get() == callIndex) {
                            throw IllegalStateException("Simulated atomic failure on audit log insert")
                        }
                        UUID.randomUUID().toString()
                    },
                    database = atomDb,
                    sessionStore = atomSessionStore
                )

                // B1. createEmployee rolls back user insert when audit UUID throws (2nd uuidGenerator call inside Room tx).
                uuidCalls.set(0)
                throwOnAuditUuidCall.set(2)
                assertTrue(atomRepo.createEmployee("Kasir Rollback", null) is EmployeeCreationResult.DatabaseError)
                assertEquals(2, atomDb.userDao().getEmployeesByBusiness(atomFixture.businessId).size)
                assertEquals(0, atomDb.auditLogDao().getByBusinessId(atomFixture.businessId, limit = 20).size)
                assertEquals(0, atomCoordinator.activeOperationCount)
                assertEquals(0, atomSessionStore.activeMutationLeaseCount())

                throwOnAuditUuidCall.set(-1)
                val createdEmp = (atomRepo.createEmployee("Kasir Atomik", null) as EmployeeCreationResult.Created).outcome.user

                // B2. resetEmployeePin rolls back PIN update & session revocation when audit UUID throws (1st uuidGenerator call).
                val empDeviceId = "dev-emp-atom-${UUID.randomUUID()}"
                val empSessionId = "sess-emp-atom-${UUID.randomUUID()}"
                atomDb.withTransaction {
                    atomDb.registeredDeviceDao().insertSync(
                        RegisteredDeviceEntity(
                            id = empDeviceId,
                            businessId = atomFixture.businessId,
                            deviceName = "Perangkat Kasir Atom",
                            deviceType = DeviceType.PHONE.name,
                            appInstallationId = UUID.randomUUID().toString(),
                            isPrimary = 0,
                            status = DeviceStatus.ACTIVE.name,
                            registeredAt = atomClock.get(),
                            lastSeenAt = atomClock.get()
                        )
                    )
                    atomDb.userSessionDao().insertSync(
                        UserSessionEntity(
                            id = empSessionId,
                            businessId = atomFixture.businessId,
                            userId = createdEmp.id,
                            deviceId = empDeviceId,
                            status = UserSessionStatus.ACTIVE.name,
                            startedAt = atomClock.get(),
                            lastActivityAt = atomClock.get(),
                            lockedAt = null,
                            endedAt = null
                        )
                    )
                }
                val beforeResetHash = atomDb.userDao().getUserByIdSync(createdEmp.id)!!.pinHash
                val logsBeforeReset = atomDb.auditLogDao().getByBusinessId(atomFixture.businessId, limit = 20).size

                uuidCalls.set(0)
                throwOnAuditUuidCall.set(1)
                assertTrue(atomRepo.resetEmployeePin(createdEmp.id) is EmployeePinResetResult.DatabaseError)
                assertEquals(beforeResetHash, atomDb.userDao().getUserByIdSync(createdEmp.id)!!.pinHash)
                assertEquals(UserSessionStatus.ACTIVE.name, atomDb.userSessionDao().getSessionByIdSync(empSessionId)?.status)
                assertEquals(logsBeforeReset, atomDb.auditLogDao().getByBusinessId(atomFixture.businessId, limit = 20).size)

                // B3. changeTemporaryPinOnFirstLogin rolls back PIN & mustChangePin=0 when audit UUID throws (1st uuidGenerator call).
                atomSessionStore.markAuthenticated(
                    businessId = atomFixture.businessId,
                    userId = createdEmp.id,
                    role = UserRole.EMPLOYEE,
                    userSessionId = empSessionId,
                    deviceId = empDeviceId
                )
                uuidCalls.set(0)
                throwOnAuditUuidCall.set(1)
                assertTrue(atomRepo.changeTemporaryPinOnFirstLogin("314159", "314159") is FirstLoginPinChangeResult.DatabaseError)
                val afterChangeRollback = atomDb.userDao().getUserByIdSync(createdEmp.id)!!
                assertEquals(beforeResetHash, afterChangeRollback.pinHash)
                assertEquals(1, afterChangeRollback.mustChangePin)
                assertEquals(logsBeforeReset, atomDb.auditLogDao().getByBusinessId(atomFixture.businessId, limit = 20).size)

                throwOnAuditUuidCall.set(-1)
                assertTrue(atomRepo.changeTemporaryPinOnFirstLogin("314159", "314159") is FirstLoginPinChangeResult.Success)
                assertEquals(0, atomCoordinator.activeOperationCount)
                assertEquals(0, atomSessionStore.activeMutationLeaseCount())
            } finally {
                atomDb.close()
            }
        }
    }

    private data class SeededFixture(
        val businessId: String,
        val ownerId: String,
        val employeeId: String,
        val inactiveEmployeeId: String,
        val deviceId: String,
        val ownerSessionId: String
    )

    private suspend fun seedBusinessOnly(
        db: AppDatabase,
        businessId: String,
        now: Long = 1_750_400_000_000L
    ) {
        db.withTransaction {
            db.businessDao().insert(
                BusinessEntity(
                    id = businessId,
                    centralBusinessId = null,
                    businessName = "Zamira Wash",
                    ownerName = "Pemilik",
                    ownerPhone = "081234567890",
                    businessAddress = "Jl. Kenanga No. 1",
                    businessStatus = BusinessStatus.ACTIVE.name,
                    registrationStatus = RegistrationStatus.LOCAL_ONLY.name,
                    identityVerifiedAt = null,
                    businessTimezone = "Asia/Jakarta",
                    createdAt = now,
                    updatedAt = now
                )
            )
        }
    }

    private suspend fun seedDeviceAndSession(
        db: AppDatabase,
        businessId: String,
        userId: String,
        deviceId: String,
        sessionId: String,
        now: Long
    ) {
        db.withTransaction {
            db.registeredDeviceDao().insertSync(
                RegisteredDeviceEntity(
                    id = deviceId,
                    businessId = businessId,
                    deviceName = "Perangkat Kasir",
                    deviceType = DeviceType.PHONE.name,
                    appInstallationId = UUID.randomUUID().toString(),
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
                    userId = userId,
                    deviceId = deviceId,
                    status = UserSessionStatus.ACTIVE.name,
                    startedAt = now,
                    lastActivityAt = now,
                    lockedAt = null,
                    endedAt = null
                )
            )
        }
    }

    private suspend fun seedOwnerAndEmployeeFixture(
        db: AppDatabase,
        sessionStore: ProcessAuthSessionStore,
        hasher: PinHasher,
        now: Long = 1_750_400_000_000L
    ): SeededFixture {
        val businessId = "biz-${UUID.randomUUID()}"
        val ownerId = "owner-${UUID.randomUUID()}"
        val employeeId = "emp-${UUID.randomUUID()}"
        val inactiveEmployeeId = "emp-inact-${UUID.randomUUID()}"
        val deviceId = "dev-${UUID.randomUUID()}"
        val ownerSessionId = "sess-owner-${UUID.randomUUID()}"

        val ownerHash = hasher.hashPin("123456")
        val empHash = hasher.hashPin("223344")
        val inactHash = hasher.hashPin("334455")

        db.withTransaction {
            db.businessDao().insert(
                BusinessEntity(
                    id = businessId,
                    centralBusinessId = null,
                    businessName = "Zamira Wash",
                    ownerName = "Pemilik",
                    ownerPhone = "081234567890",
                    businessAddress = "Jl. Kenanga No. 1",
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
                    displayName = "Pemilik",
                    phone = "081200000001",
                    role = UserRole.OWNER.name,
                    pinHash = ownerHash.pinHash,
                    pinSalt = ownerHash.pinSalt,
                    status = UserStatus.ACTIVE.name,
                    createdAt = now,
                    lastLoginAt = now,
                    mustChangePin = 0
                )
            )
            db.userDao().insert(
                UserEntity(
                    id = employeeId,
                    businessId = businessId,
                    displayName = "Kasir Aktif",
                    phone = "081200000002",
                    role = UserRole.EMPLOYEE.name,
                    pinHash = empHash.pinHash,
                    pinSalt = empHash.pinSalt,
                    status = UserStatus.ACTIVE.name,
                    createdAt = now,
                    lastLoginAt = now,
                    mustChangePin = 1
                )
            )
            db.userDao().insert(
                UserEntity(
                    id = inactiveEmployeeId,
                    businessId = businessId,
                    displayName = "Kasir Nonaktif",
                    phone = "081200000003",
                    role = UserRole.EMPLOYEE.name,
                    pinHash = inactHash.pinHash,
                    pinSalt = inactHash.pinSalt,
                    status = UserStatus.INACTIVE.name,
                    createdAt = now,
                    lastLoginAt = now,
                    mustChangePin = 0
                )
            )
            db.registeredDeviceDao().insertSync(
                RegisteredDeviceEntity(
                    id = deviceId,
                    businessId = businessId,
                    deviceName = "Perangkat Kasir",
                    deviceType = DeviceType.PHONE.name,
                    appInstallationId = UUID.randomUUID().toString(),
                    isPrimary = 1,
                    status = DeviceStatus.ACTIVE.name,
                    registeredAt = now,
                    lastSeenAt = now
                )
            )
            db.userSessionDao().insertSync(
                UserSessionEntity(
                    id = ownerSessionId,
                    businessId = businessId,
                    userId = ownerId,
                    deviceId = deviceId,
                    status = UserSessionStatus.ACTIVE.name,
                    startedAt = now,
                    lastActivityAt = now,
                    lockedAt = null,
                    endedAt = null
                )
            )
        }

        sessionStore.markAuthenticated(
            businessId = businessId,
            userId = ownerId,
            role = UserRole.OWNER,
            userSessionId = ownerSessionId,
            deviceId = deviceId
        )

        return SeededFixture(
            businessId = businessId,
            ownerId = ownerId,
            employeeId = employeeId,
            inactiveEmployeeId = inactiveEmployeeId,
            deviceId = deviceId,
            ownerSessionId = ownerSessionId
        )
    }

    private fun createInMemoryDb(
        onQuery: ((String) -> Unit)? = null
    ): AppDatabase {
        val builder = Room.inMemoryDatabaseBuilder(context, AppDatabase::class.java)
            .allowMainThreadQueries()
            .addCallback(AppDatabase.constraintCallback)
        if (onQuery != null) {
            builder.setQueryCallback(
                { sqlQuery, _ -> onQuery(sqlQuery) },
                Executor { runnable -> runnable.run() }
            )
        }
        return builder.build()
    }

    private fun isUserRepoSql(sqlQuery: String): Boolean {
        val normalized = sqlQuery.trim().uppercase()
        return normalized.contains("USERS") ||
            normalized.contains("BUSINESSES") ||
            normalized.contains("USER_SESSIONS") ||
            normalized.contains("REGISTERED_DEVICES") ||
            normalized.contains("AUDIT_LOGS")
    }

    private suspend fun assertThrowsMaintenanceInProgress(block: suspend () -> Any?) {
        try {
            val unexpected = block()
            fail("Expected DatabaseMaintenanceInProgressException, but got $unexpected")
        } catch (_: DatabaseMaintenanceInProgressException) {
            // Expected
        }
    }
}
