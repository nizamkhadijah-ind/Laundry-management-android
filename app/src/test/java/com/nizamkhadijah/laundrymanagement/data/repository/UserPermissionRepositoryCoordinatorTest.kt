package com.nizamkhadijah.laundrymanagement.data.repository

import android.content.Context
import androidx.room.Room
import androidx.room.withTransaction
import androidx.test.core.app.ApplicationProvider
import com.nizamkhadijah.laundrymanagement.ZamiraWashApplication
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
import com.nizamkhadijah.laundrymanagement.domain.model.PermissionCheckResult
import com.nizamkhadijah.laundrymanagement.domain.model.PermissionCode
import com.nizamkhadijah.laundrymanagement.domain.model.PermissionDenyReason
import com.nizamkhadijah.laundrymanagement.domain.model.PermissionListResult
import com.nizamkhadijah.laundrymanagement.domain.model.PermissionMutationResult
import com.nizamkhadijah.laundrymanagement.domain.model.RegistrationStatus
import com.nizamkhadijah.laundrymanagement.domain.model.UserRole
import com.nizamkhadijah.laundrymanagement.domain.model.UserSessionStatus
import com.nizamkhadijah.laundrymanagement.domain.model.UserStatus
import com.nizamkhadijah.laundrymanagement.domain.security.ProcessAuthSessionStore
import java.lang.reflect.InvocationTargetException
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
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class UserPermissionRepositoryCoordinatorTest {

    private lateinit var context: Context

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
    }

    @Test
    fun `M6_01B_08_constructor_requires_explicit_databaseOperationCoordinator_without_default`() {
        val nonSyntheticConstructors = UserPermissionRepositoryImpl::class.java.declaredConstructors
            .filterNot { it.isSynthetic }
        assertEquals(
            "Expected exactly one non-synthetic constructor on UserPermissionRepositoryImpl",
            1,
            nonSyntheticConstructors.size
        )
        val primaryConstructor = nonSyntheticConstructors.single()
        assertTrue(
            "Primary constructor must require DatabaseOperationCoordinator",
            primaryConstructor.parameterTypes.contains(DatabaseOperationCoordinator::class.java)
        )

        val syntheticBridge = UserPermissionRepositoryImpl::class.java.declaredConstructors
            .singleOrNull { it.isSynthetic }
        assertNotNull("Expected synthetic \$default constructor bridge", syntheticBridge)

        val db = createInMemoryDb()
        try {
            val params = syntheticBridge!!.parameterTypes
            val coordinatorIndex = params.indexOf(DatabaseOperationCoordinator::class.java)
            assertTrue("Synthetic bridge must include DatabaseOperationCoordinator parameter", coordinatorIndex >= 0)
            val args = arrayOfNulls<Any>(params.size)
            args[0] = db
            args[1] = ProcessAuthSessionStore()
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
        } finally {
            db.close()
        }
    }

    @Test
    fun `M6_01B_08_appContainer_injects_singleton_coordinator_into_userPermissionRepository`() = runBlocking {
        withTimeout(10_000L) {
            val app = context as ZamiraWashApplication
            val container = app.appContainer
            container.processAuthSessionStore.markAuthenticated(
                businessId = "biz-singleton-perm",
                userId = "owner-singleton-perm",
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

                val repo = container.userPermissionRepository
                assertThrowsMaintenanceInProgress {
                    repo.checkPermission("biz-singleton-perm", "emp-1", PermissionCode.ORDER_CREATE)
                }
                assertThrowsMaintenanceInProgress {
                    repo.checkPermission("biz-singleton-perm", "emp-1", PermissionCode.ORDER_CREATE.name)
                }
                assertThrowsMaintenanceInProgress {
                    repo.setPermission("biz-singleton-perm", "emp-1", PermissionCode.ORDER_CREATE, true)
                }
                assertThrowsMaintenanceInProgress {
                    repo.setPermission("biz-singleton-perm", "emp-1", PermissionCode.ORDER_CREATE.name, true)
                }
                assertThrowsMaintenanceInProgress {
                    repo.revokePermission("biz-singleton-perm", "emp-1", PermissionCode.ORDER_CREATE)
                }
                assertThrowsMaintenanceInProgress {
                    repo.revokePermission("biz-singleton-perm", "emp-1", PermissionCode.ORDER_CREATE.name)
                }
                assertThrowsMaintenanceInProgress {
                    repo.getPermissionsForUser("biz-singleton-perm", "emp-1")
                }
                assertEquals(0, container.processAuthSessionStore.activeMutationLeaseCount())

                // Same singleton gate controls previously integrated repositories.
                assertThrowsMaintenanceInProgress { container.businessRepository.hasPrimaryBusiness() }
                assertThrowsMaintenanceInProgress { container.deviceRepository.getPrimaryActiveDevice("biz-singleton-perm") }
                assertThrowsMaintenanceInProgress { container.onboardingProgressRepository.getProgress() }
                assertThrowsMaintenanceInProgress { container.auditLogRepository.getAuditLogsForCurrentBusiness("biz-singleton-perm") }
                assertThrowsMaintenanceInProgress { container.receiptTemplateRepository.listTemplates("biz-singleton-perm") }
                assertThrowsMaintenanceInProgress { container.businessSettingsRepository.getOperatingHours("biz-singleton-perm") }
                assertThrowsMaintenanceInProgress { container.securitySettingsRepository.getAutoLockSettings("biz-singleton-perm") }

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
    fun `M6_01B_08_all_suspend_ops_and_enum_overloads_acquire_single_db_lease_without_double_counting`() = runBlocking {
        val coordinator = DatabaseOperationCoordinator(isMainThread = { false })
        val captureEnabled = AtomicBoolean(false)
        val observedLeaseCounts = Collections.synchronizedList(mutableListOf<Pair<String, Int>>())

        val db = createInMemoryDb { sqlQuery ->
            if (captureEnabled.get() && isPermissionRepoSql(sqlQuery)) {
                observedLeaseCounts.add(sqlQuery to coordinator.activeOperationCount)
            }
        }
        try {
            val clock = AtomicLong(1_750_300_000_000L)
            val sessionStore = ProcessAuthSessionStore()
            val fixture = seedActiveFixture(db, sessionStore, now = clock.get())

            val repo = UserPermissionRepositoryImpl(
                database = db,
                sessionStore = sessionStore,
                databaseOperationCoordinator = coordinator,
                ioDispatcher = Dispatchers.IO,
                utcTimeProvider = { clock.addAndGet(1_000L) }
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

            // 1a. setPermission (raw)
            observedLeaseCounts.clear()
            captureEnabled.set(true)
            val rawSet = repo.setPermission(fixture.businessId, fixture.employeeId, PermissionCode.ORDER_CREATE.name, true)
            captureEnabled.set(false)
            assertTrue(rawSet is PermissionMutationResult.Updated)
            assertSingleLeaseRecorded("setPermission(raw)")

            // 1b. setPermission (enum overload -> delegates to raw, single lease only)
            observedLeaseCounts.clear()
            captureEnabled.set(true)
            val enumSet = repo.setPermission(fixture.businessId, fixture.employeeId, PermissionCode.ORDER_EDIT, true)
            captureEnabled.set(false)
            assertTrue(enumSet is PermissionMutationResult.Updated)
            assertSingleLeaseRecorded("setPermission(enum)")

            // 2a. checkPermission (raw)
            observedLeaseCounts.clear()
            captureEnabled.set(true)
            val rawCheck = repo.checkPermission(fixture.businessId, fixture.employeeId, PermissionCode.ORDER_CREATE.name)
            captureEnabled.set(false)
            assertTrue(rawCheck is PermissionCheckResult.Allowed)
            assertSingleLeaseRecorded("checkPermission(raw)")

            // 2b. checkPermission (enum overload -> delegates to raw, single lease only)
            observedLeaseCounts.clear()
            captureEnabled.set(true)
            val enumCheck = repo.checkPermission(fixture.businessId, fixture.employeeId, PermissionCode.ORDER_EDIT)
            captureEnabled.set(false)
            assertTrue(enumCheck is PermissionCheckResult.Allowed)
            assertSingleLeaseRecorded("checkPermission(enum)")

            // 3. getPermissionsForUser
            observedLeaseCounts.clear()
            captureEnabled.set(true)
            val listRes = repo.getPermissionsForUser(fixture.businessId, fixture.employeeId)
            captureEnabled.set(false)
            assertTrue(listRes is PermissionListResult.Success && listRes.permissions.size == 2)
            assertSingleLeaseRecorded("getPermissionsForUser")

            // 4a. revokePermission (raw)
            observedLeaseCounts.clear()
            captureEnabled.set(true)
            val rawRevoke = repo.revokePermission(fixture.businessId, fixture.employeeId, PermissionCode.ORDER_CREATE.name)
            captureEnabled.set(false)
            assertTrue(rawRevoke is PermissionMutationResult.Revoked)
            assertSingleLeaseRecorded("revokePermission(raw)")

            // 4b. revokePermission (enum overload -> delegates to raw, single lease only)
            observedLeaseCounts.clear()
            captureEnabled.set(true)
            val enumRevoke = repo.revokePermission(fixture.businessId, fixture.employeeId, PermissionCode.ORDER_EDIT)
            captureEnabled.set(false)
            assertTrue(enumRevoke is PermissionMutationResult.Revoked)
            assertSingleLeaseRecorded("revokePermission(enum)")

            assertEquals(DatabaseMaintenancePhase.IDLE, coordinator.maintenanceState.value.phase)
        } finally {
            captureEnabled.set(false)
            db.close()
        }
    }

    @Test
    fun `M6_01B_08_active_maintenance_rejects_all_operations_without_sql_or_database_error_mapping`() = runBlocking {
        withTimeout(10_000L) {
            val coordinator = DatabaseOperationCoordinator(isMainThread = { false })
            val sqlCount = AtomicInteger(0)
            val trackingActive = AtomicBoolean(false)

            val db = createInMemoryDb { sqlQuery ->
                if (trackingActive.get() && isPermissionRepoSql(sqlQuery)) {
                    sqlCount.incrementAndGet()
                }
            }
            try {
                val clock = AtomicLong(1_750_300_000_000L)
                val sessionStore = ProcessAuthSessionStore()
                val fixture = seedActiveFixture(db, sessionStore, now = clock.get())
                val repo = UserPermissionRepositoryImpl(
                    database = db,
                    sessionStore = sessionStore,
                    databaseOperationCoordinator = coordinator,
                    ioDispatcher = Dispatchers.IO,
                    utcTimeProvider = { clock.addAndGet(1_000L) }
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

                // Must propagate DatabaseMaintenanceInProgressException directly (never DatabaseError).
                assertThrowsMaintenanceInProgress {
                    repo.checkPermission(fixture.businessId, fixture.employeeId, PermissionCode.ORDER_CREATE.name)
                }
                assertThrowsMaintenanceInProgress {
                    repo.checkPermission(fixture.businessId, fixture.employeeId, PermissionCode.ORDER_CREATE)
                }
                assertThrowsMaintenanceInProgress {
                    repo.setPermission(fixture.businessId, fixture.employeeId, PermissionCode.ORDER_CREATE.name, true)
                }
                assertThrowsMaintenanceInProgress {
                    repo.setPermission(fixture.businessId, fixture.employeeId, PermissionCode.ORDER_CREATE, true)
                }
                assertThrowsMaintenanceInProgress {
                    repo.revokePermission(fixture.businessId, fixture.employeeId, PermissionCode.ORDER_CREATE.name)
                }
                assertThrowsMaintenanceInProgress {
                    repo.revokePermission(fixture.businessId, fixture.employeeId, PermissionCode.ORDER_CREATE)
                }
                assertThrowsMaintenanceInProgress {
                    repo.getPermissionsForUser(fixture.businessId, fixture.employeeId)
                }

                trackingActive.set(false)
                assertEquals("Zero SQL queries allowed during ACTIVE maintenance rejection", 0, sqlCount.get())
                assertEquals(0, coordinator.activeOperationCount)
                assertEquals(0, sessionStore.activeMutationLeaseCount())

                releaseMaint.complete(Unit)
                maintJob.join()

                // Operations resume normally after maintenance finishes.
                assertEquals(DatabaseMaintenancePhase.IDLE, coordinator.maintenanceState.value.phase)
                val granted = repo.setPermission(fixture.businessId, fixture.employeeId, PermissionCode.ORDER_CREATE, true)
                assertTrue(granted is PermissionMutationResult.Updated)
                val checked = repo.checkPermission(fixture.businessId, fixture.employeeId, PermissionCode.ORDER_CREATE)
                assertTrue(checked is PermissionCheckResult.Allowed)
                val listed = repo.getPermissionsForUser(fixture.businessId, fixture.employeeId)
                assertTrue(listed is PermissionListResult.Success && listed.permissions.size == 1)
                assertEquals(0, coordinator.activeOperationCount)
                assertEquals(0, sessionStore.activeMutationLeaseCount())
            } finally {
                trackingActive.set(false)
                db.close()
            }
        }
    }

    @Test
    fun `M6_01B_08_maintenance_drains_active_mutation_and_rejects_new_operations_during_draining`() = runBlocking {
        withTimeout(10_000L) {
            val coordinator = DatabaseOperationCoordinator(isMainThread = { false })
            val clock = AtomicLong(1_750_300_000_000L)
            val pauseNextClock = AtomicBoolean(true)
            val clockEntered = CountDownLatch(1)
            val allowClockFinish = CountDownLatch(1)
            val sqlDuringDraining = AtomicInteger(0)
            val trackDrainingSql = AtomicBoolean(false)

            val db = createInMemoryDb { sqlQuery ->
                if (trackDrainingSql.get() && isPermissionRepoSql(sqlQuery)) {
                    sqlDuringDraining.incrementAndGet()
                }
            }
            try {
                val sessionStore = ProcessAuthSessionStore()
                val fixture = seedActiveFixture(db, sessionStore, now = clock.get())
                val repo = UserPermissionRepositoryImpl(
                    database = db,
                    sessionStore = sessionStore,
                    databaseOperationCoordinator = coordinator,
                    ioDispatcher = Dispatchers.IO,
                    utcTimeProvider = {
                        if (pauseNextClock.compareAndSet(true, false)) {
                            clockEntered.countDown()
                            check(allowClockFinish.await(5, TimeUnit.SECONDS)) {
                                "Timed out waiting for mutation clock gate"
                            }
                        }
                        clock.addAndGet(1_000L)
                    }
                )

                // Active mutation pauses inside DB lease + writeMutex (before executeWithVerifiedLease, so stateLock is free).
                val activeMutation = async(Dispatchers.IO) {
                    repo.setPermission(fixture.businessId, fixture.employeeId, PermissionCode.ORDER_CREATE, true)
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

                // All 4 operations must be rejected immediately during DRAINING with 0 SQL and no leaked leases.
                trackDrainingSql.set(true)
                assertThrowsMaintenanceInProgress {
                    repo.checkPermission(fixture.businessId, fixture.employeeId, PermissionCode.ORDER_EDIT)
                }
                assertThrowsMaintenanceInProgress {
                    repo.setPermission(fixture.businessId, fixture.employeeId, PermissionCode.ORDER_EDIT, true)
                }
                assertThrowsMaintenanceInProgress {
                    repo.revokePermission(fixture.businessId, fixture.employeeId, PermissionCode.ORDER_CREATE)
                }
                assertThrowsMaintenanceInProgress {
                    repo.getPermissionsForUser(fixture.businessId, fixture.employeeId)
                }
                trackDrainingSql.set(false)
                assertEquals("Zero SQL allowed from rejected ops during DRAINING", 0, sqlDuringDraining.get())
                assertEquals(1, coordinator.activeOperationCount)
                assertEquals(1, sessionStore.activeMutationLeaseCount())

                // Release active mutation -> finishes cleanly and unblocks maintenance to IDLE.
                allowClockFinish.countDown()
                val activeRes = activeMutation.await()
                assertTrue(activeRes is PermissionMutationResult.Updated)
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
        }
    }

    @Test
    fun `M6_01B_08_exceptions_and_cancellation_release_all_leases_and_writeMutex`() = runBlocking {
        withTimeout(10_000L) {
            // 1. Closed database maps ordinary exceptions to DatabaseError on all 4 ops and releases leases.
            val closedCoordinator = DatabaseOperationCoordinator(isMainThread = { false })
            val closedSessionStore = ProcessAuthSessionStore()
            val closedDb = createInMemoryDb()
            val closedFixture = seedActiveFixture(closedDb, closedSessionStore)
            closedDb.close()

            val closedRepo = UserPermissionRepositoryImpl(
                database = closedDb,
                sessionStore = closedSessionStore,
                databaseOperationCoordinator = closedCoordinator,
                ioDispatcher = Dispatchers.IO
            )

            assertTrue(
                closedRepo.checkPermission(closedFixture.businessId, closedFixture.employeeId, PermissionCode.ORDER_CREATE)
                    is PermissionCheckResult.DatabaseError
            )
            assertEquals(0, closedCoordinator.activeOperationCount)
            assertEquals(0, closedSessionStore.activeMutationLeaseCount())

            assertTrue(
                closedRepo.setPermission(closedFixture.businessId, closedFixture.employeeId, PermissionCode.ORDER_CREATE, true)
                    is PermissionMutationResult.DatabaseError
            )
            assertEquals(0, closedCoordinator.activeOperationCount)
            assertEquals(0, closedSessionStore.activeMutationLeaseCount())

            assertTrue(
                closedRepo.revokePermission(closedFixture.businessId, closedFixture.employeeId, PermissionCode.ORDER_CREATE)
                    is PermissionMutationResult.DatabaseError
            )
            assertEquals(0, closedCoordinator.activeOperationCount)
            assertEquals(0, closedSessionStore.activeMutationLeaseCount())

            assertTrue(
                closedRepo.getPermissionsForUser(closedFixture.businessId, closedFixture.employeeId)
                    is PermissionListResult.DatabaseError
            )
            assertEquals(0, closedCoordinator.activeOperationCount)
            assertEquals(0, closedSessionStore.activeMutationLeaseCount())

            var closedMaintOk = false
            closedCoordinator.withMaintenance(timeoutMillis = 2_000L) { closedMaintOk = true }
            assertTrue(closedMaintOk)

            // 2. Runtime exception inside utcTimeProvider releases DB lease, session lease, and writeMutex.
            val errCoordinator = DatabaseOperationCoordinator(isMainThread = { false })
            val errClock = AtomicLong(1_750_300_000_000L)
            val throwOnClock = AtomicBoolean(true)
            val errDb = createInMemoryDb()
            try {
                val errSessionStore = ProcessAuthSessionStore()
                val errFixture = seedActiveFixture(errDb, errSessionStore, now = errClock.get())
                val errRepo = UserPermissionRepositoryImpl(
                    database = errDb,
                    sessionStore = errSessionStore,
                    databaseOperationCoordinator = errCoordinator,
                    ioDispatcher = Dispatchers.IO,
                    utcTimeProvider = {
                        if (throwOnClock.compareAndSet(true, false)) {
                            throw IllegalStateException("Simulated clock failure")
                        }
                        errClock.addAndGet(1_000L)
                    }
                )
                assertTrue(
                    errRepo.setPermission(errFixture.businessId, errFixture.employeeId, PermissionCode.ORDER_CREATE, true)
                        is PermissionMutationResult.DatabaseError
                )
                assertEquals(0, errCoordinator.activeOperationCount)
                assertEquals(0, errSessionStore.activeMutationLeaseCount())

                // Subsequent mutation succeeds (writeMutex released) and maintenance runs cleanly.
                assertTrue(
                    errRepo.setPermission(errFixture.businessId, errFixture.employeeId, PermissionCode.ORDER_CREATE, true)
                        is PermissionMutationResult.Updated
                )
                var errMaintOk = false
                errCoordinator.withMaintenance(timeoutMillis = 2_000L) { errMaintOk = true }
                assertTrue(errMaintOk)
            } finally {
                errDb.close()
            }

            // 3. Cancellation before ioDispatcher executes releases session lease and never acquires DB lease.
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

            val cancelSessionStore = ProcessAuthSessionStore()
            cancelSessionStore.markAuthenticated("biz-cancel", "owner-cancel", role = UserRole.OWNER)
            val cancelCoordinator = DatabaseOperationCoordinator(isMainThread = { false })
            val cancelDb = createInMemoryDb()
            try {
                assertCancelledBeforeIo(cancelSessionStore, cancelCoordinator) { disp ->
                    UserPermissionRepositoryImpl(cancelDb, cancelSessionStore, cancelCoordinator, ioDispatcher = disp)
                        .checkPermission("biz-cancel", "emp-cancel", PermissionCode.ORDER_CREATE)
                }
                assertCancelledBeforeIo(cancelSessionStore, cancelCoordinator) { disp ->
                    UserPermissionRepositoryImpl(cancelDb, cancelSessionStore, cancelCoordinator, ioDispatcher = disp)
                        .setPermission("biz-cancel", "emp-cancel", PermissionCode.ORDER_CREATE, true)
                }
                assertCancelledBeforeIo(cancelSessionStore, cancelCoordinator) { disp ->
                    UserPermissionRepositoryImpl(cancelDb, cancelSessionStore, cancelCoordinator, ioDispatcher = disp)
                        .revokePermission("biz-cancel", "emp-cancel", PermissionCode.ORDER_CREATE)
                }
                assertCancelledBeforeIo(cancelSessionStore, cancelCoordinator) { disp ->
                    UserPermissionRepositoryImpl(cancelDb, cancelSessionStore, cancelCoordinator, ioDispatcher = disp)
                        .getPermissionsForUser("biz-cancel", "emp-cancel")
                }
            } finally {
                cancelDb.close()
            }

            // 4. Cancellation while holding DB lease + writeMutex releases everything and unblocks maintenance.
            val activeCancelCoordinator = DatabaseOperationCoordinator(isMainThread = { false })
            val clock = AtomicLong(1_750_300_000_000L)
            val pauseClock = AtomicBoolean(true)
            val clockEntered = CountDownLatch(1)
            val throwCancel = AtomicBoolean(false)
            val releaseClock = CountDownLatch(1)
            val activeCancelDb = createInMemoryDb()
            try {
                val sessionStore = ProcessAuthSessionStore()
                val fixture = seedActiveFixture(activeCancelDb, sessionStore, now = clock.get())
                val repo = UserPermissionRepositoryImpl(
                    database = activeCancelDb,
                    sessionStore = sessionStore,
                    databaseOperationCoordinator = activeCancelCoordinator,
                    ioDispatcher = Dispatchers.IO,
                    utcTimeProvider = {
                        if (pauseClock.compareAndSet(true, false)) {
                            clockEntered.countDown()
                            check(releaseClock.await(5, TimeUnit.SECONDS)) { "Timed out waiting for cancel clock gate" }
                            if (throwCancel.get()) {
                                throw CancellationException("Simulated cancellation inside active mutation")
                            }
                        }
                        clock.addAndGet(1_000L)
                    }
                )

                val opJob = launch(Dispatchers.IO) {
                    repo.setPermission(fixture.businessId, fixture.employeeId, PermissionCode.ORDER_CREATE, true)
                }
                assertTrue(clockEntered.await(5, TimeUnit.SECONDS))
                assertEquals(1, activeCancelCoordinator.activeOperationCount)
                assertEquals(1, sessionStore.activeMutationLeaseCount())

                val maintEntered = CompletableDeferred<Unit>()
                val maintJob = launch(start = CoroutineStart.UNDISPATCHED) {
                    activeCancelCoordinator.withMaintenance(timeoutMillis = 5_000L) {
                        assertEquals(0, activeCancelCoordinator.activeOperationCount)
                        maintEntered.complete(Unit)
                    }
                }
                assertEquals(DatabaseMaintenancePhase.DRAINING, activeCancelCoordinator.maintenanceState.value.phase)

                throwCancel.set(true)
                opJob.cancel()
                releaseClock.countDown()
                opJob.join()
                assertTrue(opJob.isCancelled)

                maintEntered.await()
                maintJob.join()
                assertEquals(0, activeCancelCoordinator.activeOperationCount)
                assertEquals(0, sessionStore.activeMutationLeaseCount())
                assertEquals(DatabaseMaintenancePhase.IDLE, activeCancelCoordinator.maintenanceState.value.phase)

                // Confirm writeMutex was released too: subsequent mutation succeeds.
                assertTrue(
                    repo.setPermission(fixture.businessId, fixture.employeeId, PermissionCode.ORDER_CREATE, true)
                        is PermissionMutationResult.Updated
                )
            } finally {
                releaseClock.countDown()
                activeCancelDb.close()
            }
        }
    }

    @Test
    fun `M6_01B_08_authorization_no_duplicate_audit_on_same_value_and_business_rules_are_preserved`() = runBlocking {
        val coordinator = DatabaseOperationCoordinator(isMainThread = { false })
        val clock = AtomicLong(1_750_300_000_000L)
        val db = createInMemoryDb()
        try {
            val sessionStore = ProcessAuthSessionStore()
            val fixture = seedActiveFixture(db, sessionStore, now = clock.get())
            val repo = UserPermissionRepositoryImpl(
                database = db,
                sessionStore = sessionStore,
                databaseOperationCoordinator = coordinator,
                ioDispatcher = Dispatchers.IO,
                utcTimeProvider = { clock.addAndGet(1_000L) }
            )

            // Pre-lease input validation fails without touching coordinator/sessionStore.
            assertEquals(
                PermissionMutationResult.UnknownPermissionCode,
                repo.setPermission(fixture.businessId, fixture.employeeId, "NOT_A_PERMISSION", true)
            )
            assertEquals(
                PermissionMutationResult.InvalidInput,
                repo.setPermission("   ", fixture.employeeId, PermissionCode.ORDER_CREATE, true)
            )
            assertEquals(
                PermissionCheckResult.Denied(PermissionDenyReason.UNKNOWN_PERMISSION_CODE),
                repo.checkPermission(fixture.businessId, fixture.employeeId, "BAD_CODE")
            )
            assertEquals(
                PermissionListResult.InvalidInput,
                repo.getPermissionsForUser("   ", fixture.employeeId)
            )
            assertEquals(0, coordinator.activeOperationCount)
            assertEquals(0, sessionStore.activeMutationLeaseCount())

            // Owner cannot grant self, non-employee target, or inactive employee.
            assertEquals(
                PermissionMutationResult.SelfGrantForbidden,
                repo.setPermission(fixture.businessId, fixture.ownerId, PermissionCode.ORDER_CREATE, true)
            )
            assertEquals(
                PermissionMutationResult.TargetUserInactive,
                repo.setPermission(fixture.businessId, fixture.inactiveEmployeeId, PermissionCode.ORDER_CREATE, true)
            )
            assertEquals(
                PermissionMutationResult.TenantMismatch,
                repo.setPermission("other-biz", fixture.employeeId, PermissionCode.ORDER_CREATE, true)
            )

            // Grant ORDER_CREATE = true -> creates 1 USER_PERMISSION_GRANTED audit log (beforeData == null).
            val granted1 = repo.setPermission(fixture.businessId, fixture.employeeId, PermissionCode.ORDER_CREATE, true)
            assertTrue(granted1 is PermissionMutationResult.Updated && granted1.permission.isAllowed)
            val logs1 = db.auditLogDao().getByBusinessId(fixture.businessId, limit = 20)
            assertEquals(1, logs1.size)
            assertEquals(AuditAction.USER_PERMISSION_GRANTED, logs1[0].action)
            assertEquals(AuditEntityType.USER_PERMISSION, logs1[0].entityType)
            assertEquals(fixture.ownerId, logs1[0].actorUserId)
            assertEquals(fixture.deviceId, logs1[0].deviceId)
            assertNull(logs1[0].beforeData)
            val grantAfter = JSONObject(logs1[0].afterData!!)
            assertEquals(1, grantAfter.getInt("schema_version"))
            assertTrue(grantAfter.getJSONObject("data").getBoolean("is_allowed"))

            // Idempotent setPermission(true) with same value MUST NOT add duplicate audit log.
            val grantedSame = repo.setPermission(fixture.businessId, fixture.employeeId, PermissionCode.ORDER_CREATE, true)
            assertTrue(grantedSame is PermissionMutationResult.Updated && grantedSame.permission.isAllowed)
            assertEquals(1, db.auditLogDao().getByBusinessId(fixture.businessId, limit = 20).size)

            // Revoke ORDER_CREATE -> creates 1 USER_PERMISSION_REVOKED audit log with before/after.
            val revoked1 = repo.revokePermission(fixture.businessId, fixture.employeeId, PermissionCode.ORDER_CREATE)
            assertTrue(revoked1 is PermissionMutationResult.Revoked && revoked1.permission?.isAllowed == false)
            val logs2 = db.auditLogDao().getByBusinessId(fixture.businessId, limit = 20)
            assertEquals(2, logs2.size)
            val revokeLog = logs2.maxByOrNull { it.createdAt }!!
            assertEquals(AuditAction.USER_PERMISSION_REVOKED, revokeLog.action)
            assertNotNull(revokeLog.beforeData)
            assertTrue(JSONObject(revokeLog.beforeData!!).getJSONObject("data").getBoolean("is_allowed"))
            assertFalse(JSONObject(revokeLog.afterData!!).getJSONObject("data").getBoolean("is_allowed"))

            // Revoking again when already denied (and setting false when already false) MUST NOT add duplicate audit logs.
            val revokedAgain = repo.revokePermission(fixture.businessId, fixture.employeeId, PermissionCode.ORDER_CREATE)
            assertTrue(revokedAgain is PermissionMutationResult.Revoked && revokedAgain.permission?.isAllowed == false)
            val setFalseSame = repo.setPermission(fixture.businessId, fixture.employeeId, PermissionCode.ORDER_CREATE, false)
            assertTrue(setFalseSame is PermissionMutationResult.Updated && !setFalseSame.permission.isAllowed)
            val revokeAbsent = repo.revokePermission(fixture.businessId, fixture.employeeId, PermissionCode.ORDER_CANCEL)
            assertTrue(revokeAbsent is PermissionMutationResult.Revoked && revokeAbsent.permission == null)
            assertEquals(2, db.auditLogDao().getByBusinessId(fixture.businessId, limit = 20).size)

            // checkPermission respects OWNER vs EMPLOYEE & inactive rules.
            assertTrue(
                repo.checkPermission(fixture.businessId, fixture.ownerId, PermissionCode.SETTINGS_MANAGE)
                    is PermissionCheckResult.Allowed
            )
            assertEquals(
                PermissionCheckResult.Denied(PermissionDenyReason.PERMISSION_EXPLICITLY_DENIED),
                repo.checkPermission(fixture.businessId, fixture.employeeId, PermissionCode.ORDER_CREATE)
            )
            assertEquals(
                PermissionCheckResult.Denied(PermissionDenyReason.USER_INACTIVE),
                repo.checkPermission(fixture.businessId, fixture.inactiveEmployeeId, PermissionCode.ORDER_CREATE)
            )

            // Employee actor rejected on owner-only mutations and list.
            sessionStore.markAuthenticated(
                businessId = fixture.businessId,
                userId = fixture.employeeId,
                role = UserRole.EMPLOYEE,
                userSessionId = fixture.employeeSessionId,
                deviceId = fixture.employeeDeviceId
            )
            assertEquals(
                PermissionMutationResult.ActorNotActiveOwner,
                repo.setPermission(fixture.businessId, fixture.employeeId, PermissionCode.ORDER_CREATE, true)
            )
            assertEquals(
                PermissionMutationResult.ActorNotActiveOwner,
                repo.revokePermission(fixture.businessId, fixture.employeeId, PermissionCode.ORDER_CREATE)
            )
            assertEquals(
                PermissionListResult.ActorNotActiveOwner,
                repo.getPermissionsForUser(fixture.businessId, fixture.employeeId)
            )

            // Unauthenticated rejected.
            sessionStore.clear()
            assertEquals(
                PermissionMutationResult.UnauthenticatedSession,
                repo.setPermission(fixture.businessId, fixture.employeeId, PermissionCode.ORDER_CREATE, true)
            )
            assertEquals(
                PermissionListResult.UnauthenticatedSession,
                repo.getPermissionsForUser(fixture.businessId, fixture.employeeId)
            )

            assertEquals(0, coordinator.activeOperationCount)
            assertEquals(0, sessionStore.activeMutationLeaseCount())
        } finally {
            db.close()
        }
    }

    private data class SeededFixture(
        val businessId: String,
        val ownerId: String,
        val employeeId: String,
        val inactiveEmployeeId: String,
        val deviceId: String,
        val employeeDeviceId: String,
        val ownerSessionId: String,
        val employeeSessionId: String
    )

    private suspend fun seedActiveFixture(
        db: AppDatabase,
        sessionStore: ProcessAuthSessionStore,
        now: Long = 1_750_300_000_000L
    ): SeededFixture {
        val businessId = "biz-${UUID.randomUUID()}"
        val ownerId = "owner-${UUID.randomUUID()}"
        val employeeId = "emp-${UUID.randomUUID()}"
        val inactiveEmployeeId = "emp-inact-${UUID.randomUUID()}"
        val deviceId = "dev-owner-${UUID.randomUUID()}"
        val employeeDeviceId = "dev-emp-${UUID.randomUUID()}"
        val ownerSessionId = "sess-owner-${UUID.randomUUID()}"
        val employeeSessionId = "sess-emp-${UUID.randomUUID()}"

        db.withTransaction {
            db.businessDao().insert(
                BusinessEntity(
                    id = businessId,
                    centralBusinessId = null,
                    businessName = "Zamira Wash",
                    ownerName = "Pemilik",
                    ownerPhone = "081234567890",
                    businessAddress = "Jl. Mawar No. 1",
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
                    pinHash = "hash-owner",
                    pinSalt = "salt-owner",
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
                    displayName = "Kasir",
                    phone = "081200000002",
                    role = UserRole.EMPLOYEE.name,
                    pinHash = "hash-emp",
                    pinSalt = "salt-emp",
                    status = UserStatus.ACTIVE.name,
                    createdAt = now,
                    lastLoginAt = now,
                    mustChangePin = 0
                )
            )
            db.userDao().insert(
                UserEntity(
                    id = inactiveEmployeeId,
                    businessId = businessId,
                    displayName = "Kasir Nonaktif",
                    phone = "081200000003",
                    role = UserRole.EMPLOYEE.name,
                    pinHash = "hash-inact",
                    pinSalt = "salt-inact",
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
                    centralDeviceId = null,
                    isPrimary = 1,
                    status = DeviceStatus.ACTIVE.name,
                    registeredAt = now,
                    lastSeenAt = now
                )
            )
            db.registeredDeviceDao().insertSync(
                RegisteredDeviceEntity(
                    id = employeeDeviceId,
                    businessId = businessId,
                    deviceName = "Perangkat Kasir Cadangan",
                    deviceType = DeviceType.PHONE.name,
                    appInstallationId = UUID.randomUUID().toString(),
                    centralDeviceId = null,
                    isPrimary = 0,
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
                    startedAt = now,
                    lastActivityAt = now,
                    lockedAt = null,
                    endedAt = null,
                    status = UserSessionStatus.ACTIVE.name
                )
            )
            db.userSessionDao().insertSync(
                UserSessionEntity(
                    id = employeeSessionId,
                    businessId = businessId,
                    userId = employeeId,
                    deviceId = employeeDeviceId,
                    startedAt = now,
                    lastActivityAt = now,
                    lockedAt = null,
                    endedAt = null,
                    status = UserSessionStatus.ACTIVE.name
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
            employeeDeviceId = employeeDeviceId,
            ownerSessionId = ownerSessionId,
            employeeSessionId = employeeSessionId
        )
    }

    private fun createInMemoryDb(onSql: ((String) -> Unit)? = null): AppDatabase {
        val builder = Room.inMemoryDatabaseBuilder(context, AppDatabase::class.java)
            .addCallback(AppDatabase.constraintCallback)
            .allowMainThreadQueries()
        if (onSql != null) {
            builder.setQueryCallback(
                { sqlQuery, _ -> onSql(sqlQuery) },
                Executor { it.run() }
            )
        }
        return builder.build()
    }

    private fun isPermissionRepoSql(sqlQuery: String): Boolean {
        val upper = sqlQuery.uppercase()
        return upper.contains("USER_PERMISSIONS") ||
            upper.contains("AUDIT_LOGS") ||
            upper.contains("BUSINESSES") ||
            upper.contains("USERS") ||
            upper.contains("USER_SESSIONS") ||
            upper.contains("REGISTERED_DEVICES")
    }

    private suspend fun assertThrowsMaintenanceInProgress(block: suspend () -> Unit) {
        try {
            block()
            fail("Expected DatabaseMaintenanceInProgressException")
        } catch (_: DatabaseMaintenanceInProgressException) {
            // Expected
        }
    }
}
