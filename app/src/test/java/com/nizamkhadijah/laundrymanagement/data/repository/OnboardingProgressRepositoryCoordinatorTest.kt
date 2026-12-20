package com.nizamkhadijah.laundrymanagement.data.repository

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.nizamkhadijah.laundrymanagement.ZamiraWashApplication
import com.nizamkhadijah.laundrymanagement.data.local.database.AppDatabase
import com.nizamkhadijah.laundrymanagement.data.local.database.DatabaseMaintenanceInProgressException
import com.nizamkhadijah.laundrymanagement.data.local.database.DatabaseMaintenancePhase
import com.nizamkhadijah.laundrymanagement.data.local.database.DatabaseOperationCoordinator
import com.nizamkhadijah.laundrymanagement.data.local.entity.BusinessEntity
import com.nizamkhadijah.laundrymanagement.data.local.entity.UserEntity
import com.nizamkhadijah.laundrymanagement.domain.model.AuditAction
import com.nizamkhadijah.laundrymanagement.domain.model.BusinessStatus
import com.nizamkhadijah.laundrymanagement.domain.model.OnboardingProgressListResult
import com.nizamkhadijah.laundrymanagement.domain.model.OnboardingStepCode
import com.nizamkhadijah.laundrymanagement.domain.model.OnboardingStepMutationResult
import com.nizamkhadijah.laundrymanagement.domain.model.OnboardingStepStatus
import com.nizamkhadijah.laundrymanagement.domain.model.RegistrationStatus
import com.nizamkhadijah.laundrymanagement.domain.model.UserRole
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
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.withTimeout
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
class OnboardingProgressRepositoryCoordinatorTest {

    private lateinit var context: Context

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
    }

    @Test
    fun `M6_01B_03_constructor_requires_explicit_databaseOperationCoordinator_without_default`() {
        val nonSyntheticConstructors = OnboardingProgressRepositoryImpl::class.java.declaredConstructors
            .filterNot { it.isSynthetic }
        assertTrue(
            "Expected exactly one non-synthetic constructor on OnboardingProgressRepositoryImpl",
            nonSyntheticConstructors.size == 1
        )
        val primaryConstructor = nonSyntheticConstructors.single()
        assertTrue(
            "Primary constructor must require DatabaseOperationCoordinator",
            primaryConstructor.parameterTypes.contains(DatabaseOperationCoordinator::class.java)
        )
        assertFalse(
            "No constructor overload may omit DatabaseOperationCoordinator",
            nonSyntheticConstructors.any { !it.parameterTypes.contains(DatabaseOperationCoordinator::class.java) }
        )

        val db = createInMemoryDb()
        try {
            val defaultBridge = OnboardingProgressRepositoryImpl::class.java.declaredConstructors
                .singleOrNull { it.isSynthetic }
            assertNotNull(defaultBridge)
            val args = arrayOfNulls<Any>(defaultBridge!!.parameterTypes.size)
            args[0] = db
            args[1] = ProcessAuthSessionStore()
            // Bits 2..4 are defaulted optional parameters; bit 5 (coordinator) has no default.
            args[defaultBridge.parameterTypes.size - 2] = 0b011100 or (1 shl 5)
            try {
                defaultBridge.newInstance(*args)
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
    fun `M6_01B_03_appContainer_injects_singleton_coordinator_into_onboardingProgressRepository`() = runBlocking {
        withTimeout(10_000L) {
            val app = context as ZamiraWashApplication
            val container = app.appContainer
            container.processAuthSessionStore.markAuthenticated(
                businessId = "biz-singleton-check",
                userId = "owner-singleton-check",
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

                assertThrowsMaintenanceInProgress {
                    container.onboardingProgressRepository.getProgress()
                }
                assertEquals(0, container.processAuthSessionStore.activeMutationLeaseCount())

                // Same singleton gate also controls other integrated repositories.
                assertThrowsMaintenanceInProgress {
                    container.businessRepository.hasPrimaryBusiness()
                }
                assertThrowsMaintenanceInProgress {
                    container.deviceRepository.getPrimaryActiveDevice("biz-singleton-check")
                }

                releaseMaint.complete(Unit)
                maintJob.join()
                assertEquals(DatabaseMaintenancePhase.IDLE, container.databaseOperationCoordinator.maintenanceState.value.phase)
            } finally {
                container.processAuthSessionStore.clear()
            }
        }
    }

    @Test
    fun `M6_01B_03_all_six_suspend_methods_acquire_single_lease_and_release_on_success`() = runBlocking {
        val coordinator = DatabaseOperationCoordinator(isMainThread = { false })
        val captureEnabled = AtomicBoolean(false)
        val observedLeaseCounts = Collections.synchronizedList(mutableListOf<Pair<String, Int>>())

        val db = createInMemoryDb { sqlQuery ->
            if (captureEnabled.get() && isOnboardingSql(sqlQuery)) {
                observedLeaseCounts.add(sqlQuery to coordinator.activeOperationCount)
            }
        }
        try {
            val sessionStore = ProcessAuthSessionStore()
            val (businessId, _) = seedActiveBusinessAndOwner(db, sessionStore)
            val clock = AtomicLong(1_735_689_600_000L)
            val repo = OnboardingProgressRepositoryImpl(
                database = db,
                sessionStore = sessionStore,
                ioDispatcher = Dispatchers.IO,
                utcTimeProvider = { clock.getAndIncrement() },
                databaseOperationCoordinator = coordinator
            )

            fun assertSingleLeaseRecorded(label: String) {
                assertTrue("Expected SQL queries during $label", observedLeaseCounts.isNotEmpty())
                assertTrue(
                    "Expected exactly 1 active lease for all SQL calls in $label, got $observedLeaseCounts",
                    observedLeaseCounts.all { it.second == 1 }
                )
                assertEquals("DB lease not released after $label", 0, coordinator.activeOperationCount)
                assertEquals("Session lease not released after $label", 0, sessionStore.activeMutationLeaseCount())
            }

            // 1. ensureStepsInitialized
            observedLeaseCounts.clear()
            captureEnabled.set(true)
            val initResult = repo.ensureStepsInitialized()
            captureEnabled.set(false)
            assertTrue(initResult is OnboardingProgressListResult.Success)
            assertSingleLeaseRecorded("ensureStepsInitialized")

            // 2. getProgress
            observedLeaseCounts.clear()
            captureEnabled.set(true)
            val getResult = repo.getProgress()
            captureEnabled.set(false)
            assertTrue(getResult is OnboardingProgressListResult.Success)
            assertEquals(businessId, (getResult as OnboardingProgressListResult.Success).summary.businessId)
            assertSingleLeaseRecorded("getProgress")

            // 3. startStep
            observedLeaseCounts.clear()
            captureEnabled.set(true)
            val startResult = repo.startStep(OnboardingStepCode.BUSINESS_PROFILE)
            captureEnabled.set(false)
            assertTrue(startResult is OnboardingStepMutationResult.Updated)
            assertSingleLeaseRecorded("startStep")

            // 4. completeStep
            observedLeaseCounts.clear()
            captureEnabled.set(true)
            val completeResult = repo.completeStep(OnboardingStepCode.BUSINESS_PROFILE)
            captureEnabled.set(false)
            assertTrue(completeResult is OnboardingStepMutationResult.Updated)
            assertSingleLeaseRecorded("completeStep")

            // 5. skipStep
            observedLeaseCounts.clear()
            captureEnabled.set(true)
            val skipResult = repo.skipStep(OnboardingStepCode.STAFF_SETUP)
            captureEnabled.set(false)
            assertTrue(skipResult is OnboardingStepMutationResult.Updated)
            assertSingleLeaseRecorded("skipStep")

            // 6. resumeSkippedStep
            observedLeaseCounts.clear()
            captureEnabled.set(true)
            val resumeResult = repo.resumeSkippedStep(OnboardingStepCode.STAFF_SETUP)
            captureEnabled.set(false)
            assertTrue(resumeResult is OnboardingStepMutationResult.Updated)
            assertSingleLeaseRecorded("resumeSkippedStep")

            assertEquals(DatabaseMaintenancePhase.IDLE, coordinator.maintenanceState.value.phase)
        } finally {
            captureEnabled.set(false)
            db.close()
        }
    }

    @Test
    fun `M6_01B_03_active_maintenance_rejects_all_six_methods_without_sql_or_leaked_session_lease`() = runBlocking {
        withTimeout(10_000L) {
            val coordinator = DatabaseOperationCoordinator(isMainThread = { false })
            val sqlCount = AtomicInteger(0)
            val trackingActive = AtomicBoolean(false)

            val db = createInMemoryDb { sqlQuery ->
                if (trackingActive.get() && isOnboardingSql(sqlQuery)) {
                    sqlCount.incrementAndGet()
                }
            }
            try {
                val sessionStore = ProcessAuthSessionStore()
                val (businessId, _) = seedActiveBusinessAndOwner(db, sessionStore)
                val repo = OnboardingProgressRepositoryImpl(
                    database = db,
                    sessionStore = sessionStore,
                    ioDispatcher = Dispatchers.IO,
                    databaseOperationCoordinator = coordinator
                )
                assertTrue(repo.ensureStepsInitialized() is OnboardingProgressListResult.Success)
                assertTrue(repo.skipStep(OnboardingStepCode.STAFF_SETUP) is OnboardingStepMutationResult.Updated)
                val beforeProfileStatus = queryStepStatus(db, businessId, OnboardingStepCode.BUSINESS_PROFILE)
                val beforeStaffStatus = queryStepStatus(db, businessId, OnboardingStepCode.STAFF_SETUP)
                val beforeAuditCount = queryInt(db, "SELECT COUNT(*) FROM audit_logs")

                val maintEntered = CompletableDeferred<Unit>()
                val releaseMaint = CompletableDeferred<Unit>()
                val maintJob = launch(start = CoroutineStart.UNDISPATCHED) {
                    coordinator.withMaintenance(timeoutMillis = 5_000L) {
                        maintEntered.complete(Unit)
                        releaseMaint.await()
                    }
                }
                maintEntered.await()
                trackingActive.set(true)

                assertThrowsMaintenanceInProgress { repo.ensureStepsInitialized() }
                assertEquals(0, sessionStore.activeMutationLeaseCount())
                assertThrowsMaintenanceInProgress { repo.getProgress() }
                assertEquals(0, sessionStore.activeMutationLeaseCount())
                assertThrowsMaintenanceInProgress { repo.startStep(OnboardingStepCode.BUSINESS_PROFILE) }
                assertEquals(0, sessionStore.activeMutationLeaseCount())
                assertThrowsMaintenanceInProgress { repo.completeStep(OnboardingStepCode.BUSINESS_PROFILE) }
                assertEquals(0, sessionStore.activeMutationLeaseCount())
                assertThrowsMaintenanceInProgress { repo.skipStep(OnboardingStepCode.SERVICE_SETUP) }
                assertEquals(0, sessionStore.activeMutationLeaseCount())
                assertThrowsMaintenanceInProgress { repo.resumeSkippedStep(OnboardingStepCode.STAFF_SETUP) }
                assertEquals(0, sessionStore.activeMutationLeaseCount())

                assertEquals("Expected zero SQL queries while maintenance is active", 0, sqlCount.get())

                trackingActive.set(false)
                releaseMaint.complete(Unit)
                maintJob.join()
                assertEquals(DatabaseMaintenancePhase.IDLE, coordinator.maintenanceState.value.phase)

                // No partial changes occurred during rejection.
                assertEquals(beforeProfileStatus, queryStepStatus(db, businessId, OnboardingStepCode.BUSINESS_PROFILE))
                assertEquals(beforeStaffStatus, queryStepStatus(db, businessId, OnboardingStepCode.STAFF_SETUP))
                assertEquals(beforeAuditCount, queryInt(db, "SELECT COUNT(*) FROM audit_logs"))

                // Operations resume normally after maintenance ends.
                assertTrue(repo.getProgress() is OnboardingProgressListResult.Success)
                assertTrue(repo.startStep(OnboardingStepCode.BUSINESS_PROFILE) is OnboardingStepMutationResult.Updated)
                assertTrue(repo.completeStep(OnboardingStepCode.BUSINESS_PROFILE) is OnboardingStepMutationResult.Updated)
                assertTrue(repo.resumeSkippedStep(OnboardingStepCode.STAFF_SETUP) is OnboardingStepMutationResult.Updated)
                assertEquals(0, coordinator.activeOperationCount)
                assertEquals(0, sessionStore.activeMutationLeaseCount())
            } finally {
                trackingActive.set(false)
                db.close()
            }
        }
    }

    @Test
    fun `M6_01B_03_maintenance_waits_for_active_operation_and_rejects_new_operations_while_draining`() = runBlocking {
        withTimeout(10_000L) {
            val coordinator = DatabaseOperationCoordinator(isMainThread = { false })
            val pauseNextClock = AtomicBoolean(false)
            val opEntered = CountDownLatch(1)
            val allowOpFinish = CountDownLatch(1)

            val db = createInMemoryDb()
            try {
                val sessionStore = ProcessAuthSessionStore()
                val (businessId, _) = seedActiveBusinessAndOwner(db, sessionStore)
                val repo = OnboardingProgressRepositoryImpl(
                    database = db,
                    sessionStore = sessionStore,
                    ioDispatcher = Dispatchers.IO,
                    utcTimeProvider = {
                        if (pauseNextClock.compareAndSet(true, false)) {
                            opEntered.countDown()
                            check(allowOpFinish.await(5, TimeUnit.SECONDS)) { "Timed out waiting for operation gate" }
                        }
                        1_735_689_600_000L
                    },
                    databaseOperationCoordinator = coordinator
                )
                assertTrue(repo.ensureStepsInitialized() is OnboardingProgressListResult.Success)

                pauseNextClock.set(true)
                val activeWriteDeferred = async(Dispatchers.IO) {
                    repo.completeStep(OnboardingStepCode.BUSINESS_PROFILE)
                }
                assertTrue(opEntered.await(5, TimeUnit.SECONDS))
                assertEquals(1, coordinator.activeOperationCount)
                assertEquals(1, coordinator.maintenanceState.value.activeOperationCount)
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

                // New operations are rejected immediately while draining (without waiting for active writeMutex).
                assertThrowsMaintenanceInProgress { repo.ensureStepsInitialized() }
                assertThrowsMaintenanceInProgress { repo.getProgress() }
                assertThrowsMaintenanceInProgress { repo.startStep(OnboardingStepCode.STAFF_SETUP) }
                assertThrowsMaintenanceInProgress { repo.skipStep(OnboardingStepCode.STAFF_SETUP) }
                assertEquals(1, sessionStore.activeMutationLeaseCount())

                allowOpFinish.countDown()
                val result = activeWriteDeferred.await()
                assertTrue(result is OnboardingStepMutationResult.Updated)
                assertEquals(OnboardingStepStatus.COMPLETED, queryStepStatus(db, businessId, OnboardingStepCode.BUSINESS_PROFILE))
                assertEquals(1, queryInt(db, "SELECT COUNT(*) FROM audit_logs WHERE action = '${AuditAction.ONBOARDING_STEP_COMPLETED}'"))

                maintEntered.await()
                maintJob.join()
                assertEquals(DatabaseMaintenancePhase.IDLE, coordinator.maintenanceState.value.phase)
                assertEquals(0, coordinator.activeOperationCount)
                assertEquals(0, sessionStore.activeMutationLeaseCount())
            } finally {
                allowOpFinish.countDown()
                db.close()
            }
        }
    }

    @Test
    fun `M6_01B_03_lock_order_checks_db_admission_gate_before_acquiring_writeMutex`() = runBlocking {
        withTimeout(10_000L) {
            val coordinator = DatabaseOperationCoordinator(isMainThread = { false })
            val db = createInMemoryDb()
            try {
                val sessionStore = ProcessAuthSessionStore()
                seedActiveBusinessAndOwner(db, sessionStore)
                val repo = OnboardingProgressRepositoryImpl(
                    database = db,
                    sessionStore = sessionStore,
                    ioDispatcher = Dispatchers.IO,
                    databaseOperationCoordinator = coordinator
                )

                // 1. Hold writeMutex directly with NO active DB lease, then enter maintenance.
                val writeMutexField = OnboardingProgressRepositoryImpl::class.java.getDeclaredField("writeMutex")
                writeMutexField.isAccessible = true
                val writeMutex = writeMutexField.get(repo) as Mutex
                writeMutex.lock()
                try {
                    val maintEntered = CompletableDeferred<Unit>()
                    val releaseMaint = CompletableDeferred<Unit>()
                    val maintJob = launch(start = CoroutineStart.UNDISPATCHED) {
                        coordinator.withMaintenance(timeoutMillis = 5_000L) {
                            maintEntered.complete(Unit)
                            releaseMaint.await()
                        }
                    }
                    maintEntered.await()

                    // Because DB admission gate precedes writeMutex.withLock, every write rejects immediately.
                    assertThrowsMaintenanceInProgress { repo.ensureStepsInitialized() }
                    assertThrowsMaintenanceInProgress { repo.startStep(OnboardingStepCode.BUSINESS_PROFILE) }
                    assertThrowsMaintenanceInProgress { repo.completeStep(OnboardingStepCode.BUSINESS_PROFILE) }
                    assertThrowsMaintenanceInProgress { repo.skipStep(OnboardingStepCode.STAFF_SETUP) }
                    assertThrowsMaintenanceInProgress { repo.resumeSkippedStep(OnboardingStepCode.STAFF_SETUP) }

                    assertTrue(writeMutex.isLocked)
                    assertEquals(0, coordinator.activeOperationCount)
                    assertEquals(0, sessionStore.activeMutationLeaseCount())

                    releaseMaint.complete(Unit)
                    maintJob.join()
                } finally {
                    writeMutex.unlock()
                }
                assertEquals(DatabaseMaintenancePhase.IDLE, coordinator.maintenanceState.value.phase)
            } finally {
                db.close()
            }
        }
    }

    @Test
    fun `M6_01B_03_step_completion_and_audit_log_are_atomic_and_audit_failure_rolls_back_and_releases_leases`() = runBlocking {
        // Success path: 1 completed step + 1 ONBOARDING_STEP_COMPLETED audit row
        val okDb = createInMemoryDb()
        try {
            val sessionStore = ProcessAuthSessionStore()
            val (businessId, _) = seedActiveBusinessAndOwner(okDb, sessionStore)
            val coordinator = DatabaseOperationCoordinator(isMainThread = { false })
            val repo = OnboardingProgressRepositoryImpl(
                database = okDb,
                sessionStore = sessionStore,
                ioDispatcher = Dispatchers.IO,
                databaseOperationCoordinator = coordinator
            )
            assertTrue(repo.ensureStepsInitialized() is OnboardingProgressListResult.Success)
            assertTrue(repo.startStep(OnboardingStepCode.BUSINESS_PROFILE) is OnboardingStepMutationResult.Updated)
            val completed = repo.completeStep(OnboardingStepCode.BUSINESS_PROFILE)
            assertTrue(completed is OnboardingStepMutationResult.Updated)
            assertEquals(OnboardingStepStatus.COMPLETED, queryStepStatus(okDb, businessId, OnboardingStepCode.BUSINESS_PROFILE))
            assertEquals(1, queryInt(okDb, "SELECT COUNT(*) FROM audit_logs WHERE action = '${AuditAction.ONBOARDING_STEP_COMPLETED}'"))
            assertEquals(0, coordinator.activeOperationCount)
            assertEquals(0, sessionStore.activeMutationLeaseCount())
        } finally {
            okDb.close()
        }

        // Rollback path: failing audit insert rolls back step status and completed_at
        val rollbackDb = createInMemoryDb()
        try {
            val sessionStore = ProcessAuthSessionStore()
            val (businessId, _) = seedActiveBusinessAndOwner(rollbackDb, sessionStore)
            val coordinator = DatabaseOperationCoordinator(isMainThread = { false })
            val repo = OnboardingProgressRepositoryImpl(
                database = rollbackDb,
                sessionStore = sessionStore,
                ioDispatcher = Dispatchers.IO,
                databaseOperationCoordinator = coordinator
            )
            assertTrue(repo.ensureStepsInitialized() is OnboardingProgressListResult.Success)
            assertTrue(repo.startStep(OnboardingStepCode.BUSINESS_PROFILE) is OnboardingStepMutationResult.Updated)

            rollbackDb.openHelper.writableDatabase.execSQL(
                """
                CREATE TRIGGER IF NOT EXISTS fail_audit_insert_onboarding_test
                BEFORE INSERT ON audit_logs
                BEGIN
                    SELECT RAISE(ABORT, 'simulated_audit_failure');
                END
                """.trimIndent()
            )

            val failedComplete = repo.completeStep(OnboardingStepCode.BUSINESS_PROFILE)
            assertTrue(
                "Expected DatabaseError on audit failure during completeStep, got $failedComplete",
                failedComplete is OnboardingStepMutationResult.DatabaseError
            )
            assertEquals(OnboardingStepStatus.IN_PROGRESS, queryStepStatus(rollbackDb, businessId, OnboardingStepCode.BUSINESS_PROFILE))
            assertNull(queryStepCompletedAt(rollbackDb, businessId, OnboardingStepCode.BUSINESS_PROFILE))
            assertEquals(0, queryInt(rollbackDb, "SELECT COUNT(*) FROM audit_logs"))
            assertEquals(0, coordinator.activeOperationCount)
            assertEquals(0, sessionStore.activeMutationLeaseCount())

            val failedSkip = repo.skipStep(OnboardingStepCode.STAFF_SETUP)
            assertTrue(
                "Expected DatabaseError on audit failure during skipStep, got $failedSkip",
                failedSkip is OnboardingStepMutationResult.DatabaseError
            )
            assertEquals(OnboardingStepStatus.NOT_STARTED, queryStepStatus(rollbackDb, businessId, OnboardingStepCode.STAFF_SETUP))
            assertNull(queryStepCompletedAt(rollbackDb, businessId, OnboardingStepCode.STAFF_SETUP))
            assertEquals(0, queryInt(rollbackDb, "SELECT COUNT(*) FROM audit_logs"))
            assertEquals(0, coordinator.activeOperationCount)
            assertEquals(0, sessionStore.activeMutationLeaseCount())

            var maintSucceeded = false
            coordinator.withMaintenance(timeoutMillis = 2_000L) {
                maintSucceeded = true
            }
            assertTrue(maintSucceeded)
        } finally {
            rollbackDb.close()
        }
    }

    @Test
    fun `M6_01B_03_exceptions_and_cancellation_release_db_and_session_leases_and_unblock_maintenance`() = runBlocking {
        withTimeout(10_000L) {
            val db = createInMemoryDb()
            try {
                val sessionStore = ProcessAuthSessionStore()
                seedActiveBusinessAndOwner(db, sessionStore)
                val coordinator = DatabaseOperationCoordinator(isMainThread = { false })

                // 1. CancellationException in ensureStepsInitialized propagates and releases both leases
                val cancelInitRepo = OnboardingProgressRepositoryImpl(
                    database = db,
                    sessionStore = sessionStore,
                    ioDispatcher = Dispatchers.IO,
                    utcTimeProvider = { throw CancellationException("cancel-init") },
                    databaseOperationCoordinator = coordinator
                )
                try {
                    cancelInitRepo.ensureStepsInitialized()
                    fail("Expected CancellationException from ensureStepsInitialized")
                } catch (_: CancellationException) {
                    // Expected
                }
                assertEquals(0, coordinator.activeOperationCount)
                assertEquals(0, sessionStore.activeMutationLeaseCount())

                // 2. CancellationException while holding lease during DRAINING unblocks waiting maintenance
                val timeGateEntered = CountDownLatch(1)
                val allowTimeGateExit = CountDownLatch(1)
                val cancelDuringDrainRepo = OnboardingProgressRepositoryImpl(
                    database = db,
                    sessionStore = sessionStore,
                    ioDispatcher = Dispatchers.IO,
                    utcTimeProvider = {
                        timeGateEntered.countDown()
                        check(allowTimeGateExit.await(5, TimeUnit.SECONDS)) { "Timed out waiting for time gate" }
                        throw CancellationException("cancel-during-drain")
                    },
                    databaseOperationCoordinator = coordinator
                )
                val opJob = launch(Dispatchers.IO) {
                    cancelDuringDrainRepo.completeStep(OnboardingStepCode.BUSINESS_PROFILE)
                }
                assertTrue(timeGateEntered.await(5, TimeUnit.SECONDS))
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
                allowTimeGateExit.countDown()
                opJob.join()
                assertTrue(opJob.isCancelled)
                assertEquals(0, coordinator.activeOperationCount)
                assertEquals(0, sessionStore.activeMutationLeaseCount())
                maintEntered.await()
                maintJob.join()
                assertEquals(DatabaseMaintenancePhase.IDLE, coordinator.maintenanceState.value.phase)
            } finally {
                db.close()
            }

            // 3. Read/write exceptions on closed DB return DatabaseError and release both leases
            val closedDb = createInMemoryDb()
            closedDb.close()
            val closedSessionStore = ProcessAuthSessionStore()
            closedSessionStore.markAuthenticated(
                businessId = "biz-closed",
                userId = "owner-closed",
                role = UserRole.OWNER
            )
            val closedCoordinator = DatabaseOperationCoordinator(isMainThread = { false })
            val closedRepo = OnboardingProgressRepositoryImpl(
                database = closedDb,
                sessionStore = closedSessionStore,
                ioDispatcher = Dispatchers.IO,
                databaseOperationCoordinator = closedCoordinator
            )
            assertTrue(closedRepo.getProgress() is OnboardingProgressListResult.DatabaseError)
            assertEquals(0, closedCoordinator.activeOperationCount)
            assertEquals(0, closedSessionStore.activeMutationLeaseCount())
            assertTrue(closedRepo.ensureStepsInitialized() is OnboardingProgressListResult.DatabaseError)
            assertEquals(0, closedCoordinator.activeOperationCount)
            assertEquals(0, closedSessionStore.activeMutationLeaseCount())
            assertTrue(closedRepo.startStep(OnboardingStepCode.BUSINESS_PROFILE) is OnboardingStepMutationResult.DatabaseError)
            assertEquals(0, closedCoordinator.activeOperationCount)
            assertEquals(0, closedSessionStore.activeMutationLeaseCount())

            var maintSucceeded = false
            closedCoordinator.withMaintenance(timeoutMillis = 2_000L) {
                maintSucceeded = true
            }
            assertTrue(maintSucceeded)
        }
    }

    private fun createInMemoryDb(onSql: ((String) -> Unit)? = null): AppDatabase {
        val builder = Room.inMemoryDatabaseBuilder(context, AppDatabase::class.java)
            .allowMainThreadQueries()
        if (onSql != null) {
            builder.setQueryCallback(
                { sqlQuery, _ -> onSql(sqlQuery) },
                Executor { it.run() }
            )
        }
        val db = builder.build()
        AppDatabase.installConstraintTriggers(db.openHelper.writableDatabase)
        return db
    }

    private suspend fun seedActiveBusinessAndOwner(
        db: AppDatabase,
        sessionStore: ProcessAuthSessionStore
    ): Pair<String, String> {
        val businessId = UUID.randomUUID().toString()
        val ownerId = UUID.randomUUID().toString()
        val now = 1_735_689_500_000L
        db.businessDao().insert(
            BusinessEntity(
                id = businessId,
                centralBusinessId = null,
                businessName = "Zamira Wash",
                ownerName = "Ibu Zamira",
                ownerPhone = "081234567890",
                businessAddress = "Jl. Melati No. 5",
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
                displayName = "Ibu Zamira",
                phone = "081234567890",
                pinHash = "hash",
                pinSalt = "salt",
                role = UserRole.OWNER.name,
                status = UserStatus.ACTIVE.name,
                createdAt = now,
                lastLoginAt = now,
                mustChangePin = 0
            )
        )
        sessionStore.markAuthenticated(
            businessId = businessId,
            userId = ownerId,
            role = UserRole.OWNER
        )
        return businessId to ownerId
    }

    private fun isOnboardingSql(sqlQuery: String): Boolean {
        val upper = sqlQuery.uppercase()
        return upper.contains("ONBOARDING_PROGRESS") ||
            upper.contains("BUSINESSES") ||
            upper.contains("USERS") ||
            upper.contains("AUDIT_LOGS")
    }

    private fun queryInt(db: AppDatabase, sql: String): Int {
        db.openHelper.writableDatabase.query(sql).use { cursor ->
            assertTrue(cursor.moveToFirst())
            return cursor.getInt(0)
        }
    }

    private fun queryStepStatus(
        db: AppDatabase,
        businessId: String,
        stepCode: OnboardingStepCode
    ): OnboardingStepStatus {
        db.openHelper.writableDatabase.query(
            "SELECT status FROM onboarding_progress WHERE business_id = ? AND step_code = ?",
            arrayOf(businessId, stepCode.name)
        ).use { cursor ->
            assertTrue(cursor.moveToFirst())
            return OnboardingStepStatus.fromStorage(cursor.getString(0))
        }
    }

    private fun queryStepCompletedAt(
        db: AppDatabase,
        businessId: String,
        stepCode: OnboardingStepCode
    ): Long? {
        db.openHelper.writableDatabase.query(
            "SELECT completed_at FROM onboarding_progress WHERE business_id = ? AND step_code = ?",
            arrayOf(businessId, stepCode.name)
        ).use { cursor ->
            assertTrue(cursor.moveToFirst())
            return if (cursor.isNull(0)) null else cursor.getLong(0)
        }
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
