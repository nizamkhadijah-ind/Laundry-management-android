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
import com.nizamkhadijah.laundrymanagement.domain.model.AutoLockDurationOption
import com.nizamkhadijah.laundrymanagement.domain.model.AutoLockSettings
import com.nizamkhadijah.laundrymanagement.domain.model.AutoLockSettingsResult
import com.nizamkhadijah.laundrymanagement.domain.model.BusinessStatus
import com.nizamkhadijah.laundrymanagement.domain.model.DeviceStatus
import com.nizamkhadijah.laundrymanagement.domain.model.DeviceType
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
class SecuritySettingsRepositoryCoordinatorTest {

    private lateinit var context: Context

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
    }

    @Test
    fun `M6_01B_07_constructor_requires_explicit_databaseOperationCoordinator_without_default`() {
        val nonSyntheticConstructors = SecuritySettingsRepositoryImpl::class.java.declaredConstructors
            .filterNot { it.isSynthetic }
        assertEquals(
            "Expected exactly one non-synthetic constructor on SecuritySettingsRepositoryImpl",
            1,
            nonSyntheticConstructors.size
        )
        val primaryConstructor = nonSyntheticConstructors.single()
        assertTrue(
            "Primary constructor must require DatabaseOperationCoordinator",
            primaryConstructor.parameterTypes.contains(DatabaseOperationCoordinator::class.java)
        )

        val syntheticBridge = SecuritySettingsRepositoryImpl::class.java.declaredConstructors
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
    fun `M6_01B_07_appContainer_injects_singleton_coordinator_into_securitySettingsRepository`() = runBlocking {
        withTimeout(10_000L) {
            val app = context as ZamiraWashApplication
            val container = app.appContainer
            container.processAuthSessionStore.markAuthenticated(
                businessId = "biz-singleton-sec",
                userId = "owner-singleton-sec",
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

                val repo = container.securitySettingsRepository
                assertThrowsMaintenanceInProgress {
                    repo.getAutoLockSettings("biz-singleton-sec")
                }
                assertThrowsMaintenanceInProgress {
                    repo.updateIdleAutoLock("biz-singleton-sec", AutoLockDurationOption.TEN_MINUTES)
                }
                assertThrowsMaintenanceInProgress {
                    repo.updateBackgroundAutoLock("biz-singleton-sec", AutoLockDurationOption.TEN_MINUTES)
                }
                assertEquals(0, container.processAuthSessionStore.activeMutationLeaseCount())

                // Same singleton gate controls previously integrated repositories.
                assertThrowsMaintenanceInProgress { container.businessRepository.hasPrimaryBusiness() }
                assertThrowsMaintenanceInProgress { container.deviceRepository.getPrimaryActiveDevice("biz-singleton-sec") }
                assertThrowsMaintenanceInProgress { container.onboardingProgressRepository.getProgress() }
                assertThrowsMaintenanceInProgress { container.auditLogRepository.getAuditLogsForCurrentBusiness("biz-singleton-sec") }
                assertThrowsMaintenanceInProgress { container.receiptTemplateRepository.listTemplates("biz-singleton-sec") }
                assertThrowsMaintenanceInProgress { container.businessSettingsRepository.getOperatingHours("biz-singleton-sec") }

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
    fun `M6_01B_07_all_three_suspend_operations_acquire_single_db_lease_and_release_leases_on_success`() = runBlocking {
        val coordinator = DatabaseOperationCoordinator(isMainThread = { false })
        val captureEnabled = AtomicBoolean(false)
        val observedLeaseCounts = Collections.synchronizedList(mutableListOf<Pair<String, Int>>())

        val db = createInMemoryDb { sqlQuery ->
            if (captureEnabled.get() && isSecuritySettingsSql(sqlQuery)) {
                observedLeaseCounts.add(sqlQuery to coordinator.activeOperationCount)
            }
        }
        try {
            val clock = AtomicLong(1_750_200_000_000L)
            val sessionStore = ProcessAuthSessionStore()
            val fixture = seedActiveFixture(db, sessionStore, now = clock.get())

            val repo = SecuritySettingsRepositoryImpl(
                database = db,
                sessionStore = sessionStore,
                databaseOperationCoordinator = coordinator,
                ioDispatcher = Dispatchers.IO,
                utcTimeProvider = { clock.addAndGet(1_000L) }
            )

            fun assertSingleLeaseRecorded(label: String) {
                assertTrue("Expected SQL queries during $label", observedLeaseCounts.isNotEmpty())
                assertTrue(
                    "Expected exactly 1 active DB lease for all SQL calls in $label, got $observedLeaseCounts",
                    observedLeaseCounts.all { it.second == 1 }
                )
                assertEquals("DB lease not released after $label", 0, coordinator.activeOperationCount)
                assertEquals("Session lease not released after $label", 0, sessionStore.activeMutationLeaseCount())
            }

            // Empty businessId returns default without acquiring DB or session leases.
            assertEquals(AutoLockSettings(), repo.getAutoLockSettings("   "))
            assertEquals(0, coordinator.activeOperationCount)
            assertEquals(0, sessionStore.activeMutationLeaseCount())

            // 1. getAutoLockSettings (returns default when no row exists yet)
            observedLeaseCounts.clear()
            captureEnabled.set(true)
            val defaultRead = repo.getAutoLockSettings(fixture.businessId)
            captureEnabled.set(false)
            assertEquals(AutoLockSettings(), defaultRead)
            assertSingleLeaseRecorded("getAutoLockSettings")

            // 2. updateIdleAutoLock
            observedLeaseCounts.clear()
            captureEnabled.set(true)
            val idleRes = repo.updateIdleAutoLock(fixture.businessId, AutoLockDurationOption.TEN_MINUTES)
            captureEnabled.set(false)
            assertTrue(idleRes is AutoLockSettingsResult.Success)
            assertEquals(
                AutoLockSettings(AutoLockDurationOption.TEN_MINUTES, AutoLockDurationOption.FIVE_MINUTES),
                (idleRes as AutoLockSettingsResult.Success).settings
            )
            assertSingleLeaseRecorded("updateIdleAutoLock")

            // 3. updateBackgroundAutoLock
            observedLeaseCounts.clear()
            captureEnabled.set(true)
            val bgRes = repo.updateBackgroundAutoLock(fixture.businessId, AutoLockDurationOption.TEN_MINUTES)
            captureEnabled.set(false)
            assertTrue(bgRes is AutoLockSettingsResult.Success)
            assertEquals(
                AutoLockSettings(AutoLockDurationOption.TEN_MINUTES, AutoLockDurationOption.TEN_MINUTES),
                (bgRes as AutoLockSettingsResult.Success).settings
            )
            assertSingleLeaseRecorded("updateBackgroundAutoLock")

            assertEquals(DatabaseMaintenancePhase.IDLE, coordinator.maintenanceState.value.phase)
        } finally {
            captureEnabled.set(false)
            db.close()
        }
    }

    @Test
    fun `M6_01B_07_active_maintenance_rejects_all_three_operations_without_sql_or_error_mapping`() = runBlocking {
        withTimeout(10_000L) {
            val coordinator = DatabaseOperationCoordinator(isMainThread = { false })
            val sqlCount = AtomicInteger(0)
            val trackingActive = AtomicBoolean(false)

            val db = createInMemoryDb { sqlQuery ->
                if (trackingActive.get() && isSecuritySettingsSql(sqlQuery)) {
                    sqlCount.incrementAndGet()
                }
            }
            try {
                val clock = AtomicLong(1_750_200_000_000L)
                val sessionStore = ProcessAuthSessionStore()
                val fixture = seedActiveFixture(db, sessionStore, now = clock.get())
                val repo = SecuritySettingsRepositoryImpl(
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

                // Must propagate DatabaseMaintenanceInProgressException directly (never default or StorageError).
                assertThrowsMaintenanceInProgress { repo.getAutoLockSettings(fixture.businessId) }
                assertThrowsMaintenanceInProgress {
                    repo.updateIdleAutoLock(fixture.businessId, AutoLockDurationOption.TEN_MINUTES)
                }
                assertThrowsMaintenanceInProgress {
                    repo.updateBackgroundAutoLock(fixture.businessId, AutoLockDurationOption.TEN_MINUTES)
                }

                trackingActive.set(false)
                assertEquals("Zero SQL queries must execute during maintenance rejection", 0, sqlCount.get())
                assertEquals(0, coordinator.activeOperationCount)
                assertEquals(0, sessionStore.activeMutationLeaseCount())

                releaseMaint.complete(Unit)
                maintJob.join()

                // Operations resume normally after maintenance finishes.
                assertEquals(DatabaseMaintenancePhase.IDLE, coordinator.maintenanceState.value.phase)
                assertEquals(AutoLockSettings(), repo.getAutoLockSettings(fixture.businessId))
                val updated = repo.updateIdleAutoLock(fixture.businessId, AutoLockDurationOption.NEVER)
                assertTrue(updated is AutoLockSettingsResult.Success)
                assertEquals(
                    AutoLockSettings(AutoLockDurationOption.NEVER, AutoLockDurationOption.FIVE_MINUTES),
                    repo.getAutoLockSettings(fixture.businessId)
                )
                assertEquals(0, coordinator.activeOperationCount)
                assertEquals(0, sessionStore.activeMutationLeaseCount())
            } finally {
                trackingActive.set(false)
                db.close()
            }
        }
    }

    @Test
    fun `M6_01B_07_maintenance_drains_active_mutation_and_rejects_new_operations_during_draining`() = runBlocking {
        withTimeout(10_000L) {
            val coordinator = DatabaseOperationCoordinator(isMainThread = { false })
            val clock = AtomicLong(1_750_200_000_000L)
            val pauseNextClock = AtomicBoolean(true)
            val clockEntered = CountDownLatch(1)
            val allowClockFinish = CountDownLatch(1)
            val sqlDuringDraining = AtomicInteger(0)
            val trackDrainingSql = AtomicBoolean(false)

            val db = createInMemoryDb { sqlQuery ->
                if (trackDrainingSql.get() && isSecuritySettingsSql(sqlQuery)) {
                    sqlDuringDraining.incrementAndGet()
                }
            }
            try {
                val sessionStore = ProcessAuthSessionStore()
                val fixture = seedActiveFixture(db, sessionStore, now = clock.get())
                val repo = SecuritySettingsRepositoryImpl(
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
                    repo.updateIdleAutoLock(fixture.businessId, AutoLockDurationOption.TEN_MINUTES)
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

                // All 3 operations must be rejected immediately during DRAINING with 0 SQL and no leaked leases.
                trackDrainingSql.set(true)
                assertThrowsMaintenanceInProgress { repo.getAutoLockSettings(fixture.businessId) }
                assertThrowsMaintenanceInProgress {
                    repo.updateIdleAutoLock(fixture.businessId, AutoLockDurationOption.TEN_MINUTES)
                }
                assertThrowsMaintenanceInProgress {
                    repo.updateBackgroundAutoLock(fixture.businessId, AutoLockDurationOption.NEVER)
                }
                trackDrainingSql.set(false)
                assertEquals("Zero SQL allowed from rejected ops during DRAINING", 0, sqlDuringDraining.get())
                assertEquals(1, coordinator.activeOperationCount)
                assertEquals(1, sessionStore.activeMutationLeaseCount())

                // Release active mutation -> finishes cleanly and unblocks maintenance to IDLE.
                allowClockFinish.countDown()
                val activeRes = activeMutation.await()
                assertTrue(activeRes is AutoLockSettingsResult.Success)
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
    fun `M6_01B_07_exceptions_and_cancellation_release_all_leases_and_writeMutex`() = runBlocking {
        withTimeout(10_000L) {
            // 1. Closed database: read throws exception, mutation returns StorageError, all leases released.
            val closedCoordinator = DatabaseOperationCoordinator(isMainThread = { false })
            val closedSessionStore = ProcessAuthSessionStore()
            val closedDb = createInMemoryDb()
            val closedFixture = seedActiveFixture(closedDb, closedSessionStore)
            closedDb.close()

            val closedRepo = SecuritySettingsRepositoryImpl(
                database = closedDb,
                sessionStore = closedSessionStore,
                databaseOperationCoordinator = closedCoordinator,
                ioDispatcher = Dispatchers.IO
            )

            try {
                closedRepo.getAutoLockSettings(closedFixture.businessId)
                fail("Expected exception from closed database read")
            } catch (e: Exception) {
                assertFalse("Should not be maintenance exception", e is DatabaseMaintenanceInProgressException)
            }
            assertEquals(0, closedCoordinator.activeOperationCount)
            assertEquals(0, closedSessionStore.activeMutationLeaseCount())

            assertTrue(
                closedRepo.updateIdleAutoLock(closedFixture.businessId, AutoLockDurationOption.TEN_MINUTES)
                    is AutoLockSettingsResult.StorageError
            )
            assertEquals(0, closedCoordinator.activeOperationCount)
            assertEquals(0, closedSessionStore.activeMutationLeaseCount())

            var closedMaintOk = false
            closedCoordinator.withMaintenance(timeoutMillis = 2_000L) { closedMaintOk = true }
            assertTrue(closedMaintOk)

            // 2. Runtime exception thrown inside transaction/clock releases DB lease, session lease, and writeMutex.
            val errCoordinator = DatabaseOperationCoordinator(isMainThread = { false })
            val errClock = AtomicLong(1_750_200_000_000L)
            val throwOnClock = AtomicBoolean(true)
            val errDb = createInMemoryDb()
            try {
                val errSessionStore = ProcessAuthSessionStore()
                val errFixture = seedActiveFixture(errDb, errSessionStore, now = errClock.get())
                val errRepo = SecuritySettingsRepositoryImpl(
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
                    errRepo.updateBackgroundAutoLock(errFixture.businessId, AutoLockDurationOption.TEN_MINUTES)
                        is AutoLockSettingsResult.StorageError
                )
                assertEquals(0, errCoordinator.activeOperationCount)
                assertEquals(0, errSessionStore.activeMutationLeaseCount())

                // Subsequent mutation succeeds (writeMutex released) and maintenance succeeds.
                assertTrue(
                    errRepo.updateBackgroundAutoLock(errFixture.businessId, AutoLockDurationOption.TEN_MINUTES)
                        is AutoLockSettingsResult.Success
                )
                var errMaintOk = false
                errCoordinator.withMaintenance(timeoutMillis = 2_000L) { errMaintOk = true }
                assertTrue(errMaintOk)
            } finally {
                errDb.close()
            }

            // 3. Cancellation before ioDispatcher executes releases session lease and never acquires DB lease.
            val dispatchEntered = CompletableDeferred<Unit>()
            val pendingDispatch = AtomicReference<Runnable?>(null)
            val pausedDispatcher = object : CoroutineDispatcher() {
                override fun dispatch(context: CoroutineContext, block: Runnable) {
                    pendingDispatch.set(block)
                    dispatchEntered.complete(Unit)
                }
            }
            val cancelSessionStore = ProcessAuthSessionStore()
            cancelSessionStore.markAuthenticated("biz-cancel", "owner-cancel", role = UserRole.OWNER)
            val cancelCoordinator = DatabaseOperationCoordinator(isMainThread = { false })
            val cancelDb = createInMemoryDb()
            try {
                val repo = SecuritySettingsRepositoryImpl(
                    database = cancelDb,
                    sessionStore = cancelSessionStore,
                    databaseOperationCoordinator = cancelCoordinator,
                    ioDispatcher = pausedDispatcher
                )
                val cancelledMut = launch(start = CoroutineStart.UNDISPATCHED) {
                    repo.updateIdleAutoLock("biz-cancel", AutoLockDurationOption.TEN_MINUTES)
                }
                dispatchEntered.await()
                assertEquals(1, cancelSessionStore.activeMutationLeaseCount())
                assertEquals(0, cancelCoordinator.activeOperationCount)
                cancelledMut.cancel()
                pendingDispatch.get()?.run()
                cancelledMut.join()
                assertTrue(cancelledMut.isCancelled)
                assertEquals(0, cancelSessionStore.activeMutationLeaseCount())
                assertEquals(0, cancelCoordinator.activeOperationCount)
            } finally {
                cancelDb.close()
            }

            // 4. Cancellation while holding DB lease + writeMutex releases everything and unblocks maintenance.
            val activeCancelCoordinator = DatabaseOperationCoordinator(isMainThread = { false })
            val clock = AtomicLong(1_750_200_000_000L)
            val pauseClock = AtomicBoolean(true)
            val clockEntered = CountDownLatch(1)
            val throwCancel = AtomicBoolean(false)
            val releaseClock = CountDownLatch(1)
            val activeCancelDb = createInMemoryDb()
            try {
                val sessionStore = ProcessAuthSessionStore()
                val fixture = seedActiveFixture(activeCancelDb, sessionStore, now = clock.get())
                val repo = SecuritySettingsRepositoryImpl(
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
                    repo.updateIdleAutoLock(fixture.businessId, AutoLockDurationOption.TEN_MINUTES)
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
                    repo.updateIdleAutoLock(fixture.businessId, AutoLockDurationOption.TEN_MINUTES)
                        is AutoLockSettingsResult.Success
                )
            } finally {
                releaseClock.countDown()
                activeCancelDb.close()
            }
        }
    }

    @Test
    fun `M6_01B_07_settings_audit_log_no_op_same_value_and_authorization_rules_are_preserved`() = runBlocking {
        val coordinator = DatabaseOperationCoordinator(isMainThread = { false })
        val clock = AtomicLong(1_750_200_000_000L)
        val db = createInMemoryDb()
        try {
            val sessionStore = ProcessAuthSessionStore()
            val fixture = seedActiveFixture(db, sessionStore, now = clock.get())
            val repo = SecuritySettingsRepositoryImpl(
                database = db,
                sessionStore = sessionStore,
                databaseOperationCoordinator = coordinator,
                ioDispatcher = Dispatchers.IO,
                utcTimeProvider = { clock.addAndGet(1_000L) }
            )

            // Invalid input rejected before DB/session leases.
            assertEquals(AutoLockSettingsResult.InvalidInput, repo.updateIdleAutoLock("   ", AutoLockDurationOption.NEVER))
            assertEquals(0, coordinator.activeOperationCount)
            assertEquals(0, sessionStore.activeMutationLeaseCount())

            // First insert creates settings and 1 audit log (beforeData == null).
            val firstRes = repo.updateIdleAutoLock(fixture.businessId, AutoLockDurationOption.TEN_MINUTES)
                as AutoLockSettingsResult.Success
            assertEquals(AutoLockDurationOption.TEN_MINUTES, firstRes.settings.idleTimeout)
            assertEquals(AutoLockDurationOption.FIVE_MINUTES, firstRes.settings.backgroundTimeout)

            val logsAfterFirst = db.auditLogDao().getByBusinessId(fixture.businessId, limit = 20)
                .filter { it.action == AuditAction.BUSINESS_SECURITY_SETTINGS_UPDATED }
            assertEquals(1, logsAfterFirst.size)
            assertEquals(AuditEntityType.BUSINESS_SECURITY_SETTINGS, logsAfterFirst[0].entityType)
            assertEquals(fixture.ownerId, logsAfterFirst[0].actorUserId)
            assertEquals(fixture.deviceId, logsAfterFirst[0].deviceId)
            assertNull(logsAfterFirst[0].beforeData)
            val firstAfter = JSONObject(logsAfterFirst[0].afterData!!)
            assertEquals(1, firstAfter.getInt("schema_version"))
            assertEquals("TEN_MINUTES", firstAfter.getJSONObject("data").getString("idle_timeout"))
            assertEquals("FIVE_MINUTES", firstAfter.getJSONObject("data").getString("background_timeout"))

            // Updating idle to the same value MUST NOT create a new audit log entry.
            val sameIdleRes = repo.updateIdleAutoLock(fixture.businessId, AutoLockDurationOption.TEN_MINUTES)
                as AutoLockSettingsResult.Success
            assertEquals(AutoLockDurationOption.TEN_MINUTES, sameIdleRes.settings.idleTimeout)
            val logsAfterSameIdle = db.auditLogDao().getByBusinessId(fixture.businessId, limit = 20)
                .filter { it.action == AuditAction.BUSINESS_SECURITY_SETTINGS_UPDATED }
            assertEquals(1, logsAfterSameIdle.size)

            // Updating background to a new value creates a 2nd audit log with both beforeData and afterData.
            val bgRes = repo.updateBackgroundAutoLock(fixture.businessId, AutoLockDurationOption.NEVER)
                as AutoLockSettingsResult.Success
            assertEquals(AutoLockDurationOption.NEVER, bgRes.settings.backgroundTimeout)
            val logsAfterBg = db.auditLogDao().getByBusinessId(fixture.businessId, limit = 20)
                .filter { it.action == AuditAction.BUSINESS_SECURITY_SETTINGS_UPDATED }
            assertEquals(2, logsAfterBg.size)
            val latestLog = logsAfterBg.maxByOrNull { it.createdAt }!!
            assertNotNull(latestLog.beforeData)
            assertNotNull(latestLog.afterData)
            assertEquals(
                "FIVE_MINUTES",
                JSONObject(latestLog.beforeData!!).getJSONObject("data").getString("background_timeout")
            )
            assertEquals(
                "NEVER",
                JSONObject(latestLog.afterData!!).getJSONObject("data").getString("background_timeout")
            )

            // Updating background to the same value MUST NOT create a 3rd audit log entry.
            val sameBgRes = repo.updateBackgroundAutoLock(fixture.businessId, AutoLockDurationOption.NEVER)
                as AutoLockSettingsResult.Success
            assertEquals(AutoLockDurationOption.NEVER, sameBgRes.settings.backgroundTimeout)
            val logsAfterSameBg = db.auditLogDao().getByBusinessId(fixture.businessId, limit = 20)
                .filter { it.action == AuditAction.BUSINESS_SECURITY_SETTINGS_UPDATED }
            assertEquals(2, logsAfterSameBg.size)

            // Tenant mismatch rejected.
            assertEquals(
                AutoLockSettingsResult.TenantMismatch,
                repo.updateIdleAutoLock("other-business-id", AutoLockDurationOption.TEN_MINUTES)
            )

            // Employee rejected.
            sessionStore.markAuthenticated(
                businessId = fixture.businessId,
                userId = fixture.employeeId,
                role = UserRole.EMPLOYEE,
                userSessionId = fixture.employeeSessionId,
                deviceId = fixture.employeeDeviceId
            )
            assertEquals(
                AutoLockSettingsResult.ActorNotActiveOwner,
                repo.updateIdleAutoLock(fixture.businessId, AutoLockDurationOption.TEN_MINUTES)
            )
            assertEquals(
                AutoLockSettingsResult.ActorNotActiveOwner,
                repo.updateBackgroundAutoLock(fixture.businessId, AutoLockDurationOption.TEN_MINUTES)
            )

            // Locked bound owner session rejected.
            sessionStore.markAuthenticated(
                businessId = fixture.businessId,
                userId = fixture.ownerId,
                role = UserRole.OWNER,
                userSessionId = fixture.ownerSessionId,
                deviceId = fixture.deviceId
            )
            db.userSessionDao().lockActiveSessionSync(
                sessionId = fixture.ownerSessionId,
                businessId = fixture.businessId,
                lockedAt = clock.get()
            )
            assertEquals(
                AutoLockSettingsResult.InvalidSession,
                repo.updateIdleAutoLock(fixture.businessId, AutoLockDurationOption.TEN_MINUTES)
            )

            // Suspended business rejected.
            db.openHelper.writableDatabase.execSQL(
                "UPDATE businesses SET business_status = ? WHERE id = ?",
                arrayOf<Any?>(BusinessStatus.SUSPENDED.name, fixture.businessId)
            )
            assertEquals(
                AutoLockSettingsResult.InvalidSession,
                repo.updateBackgroundAutoLock(fixture.businessId, AutoLockDurationOption.TEN_MINUTES)
            )

            // Unauthenticated session rejected.
            sessionStore.clear()
            assertEquals(
                AutoLockSettingsResult.UnauthenticatedSession,
                repo.updateIdleAutoLock(fixture.businessId, AutoLockDurationOption.TEN_MINUTES)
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
        val deviceId: String,
        val employeeDeviceId: String,
        val ownerSessionId: String,
        val employeeSessionId: String
    )

    private suspend fun seedActiveFixture(
        db: AppDatabase,
        sessionStore: ProcessAuthSessionStore,
        now: Long = 1_750_200_000_000L
    ): SeededFixture {
        val businessId = "biz-${UUID.randomUUID()}"
        val ownerId = "owner-${UUID.randomUUID()}"
        val employeeId = "emp-${UUID.randomUUID()}"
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
        return SeededFixture(businessId, ownerId, employeeId, deviceId, employeeDeviceId, ownerSessionId, employeeSessionId)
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

    private fun isSecuritySettingsSql(sqlQuery: String): Boolean {
        val upper = sqlQuery.uppercase()
        return upper.contains("BUSINESS_SECURITY_SETTINGS") ||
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
