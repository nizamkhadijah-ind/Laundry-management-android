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
import com.nizamkhadijah.laundrymanagement.domain.model.BusinessSettingConstants
import com.nizamkhadijah.laundrymanagement.domain.model.BusinessSettingHistoryResult
import com.nizamkhadijah.laundrymanagement.domain.model.BusinessSettingReadResult
import com.nizamkhadijah.laundrymanagement.domain.model.BusinessSettingUpdateResult
import com.nizamkhadijah.laundrymanagement.domain.model.BusinessSettingValueType
import com.nizamkhadijah.laundrymanagement.domain.model.BusinessSettingVersionAtResult
import com.nizamkhadijah.laundrymanagement.domain.model.BusinessStatus
import com.nizamkhadijah.laundrymanagement.domain.model.DayOperatingHours
import com.nizamkhadijah.laundrymanagement.domain.model.DeviceStatus
import com.nizamkhadijah.laundrymanagement.domain.model.DeviceType
import com.nizamkhadijah.laundrymanagement.domain.model.OperatingHoursDayOfWeek
import com.nizamkhadijah.laundrymanagement.domain.model.OperatingHoursSchedule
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
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class BusinessSettingsRepositoryCoordinatorTest {

    private lateinit var context: Context

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
    }

    @Test
    fun `M6_01B_06_all_constructors_require_explicit_databaseOperationCoordinator_without_default`() {
        val nonSyntheticConstructors = BusinessSettingsRepositoryImpl::class.java.declaredConstructors
            .filterNot { it.isSynthetic }
        assertEquals(
            "Expected exactly two non-synthetic constructors (internal primary + public secondary)",
            2,
            nonSyntheticConstructors.size
        )
        assertTrue(
            "Every non-synthetic constructor must require DatabaseOperationCoordinator",
            nonSyntheticConstructors.all { it.parameterTypes.contains(DatabaseOperationCoordinator::class.java) }
        )

        val syntheticBridges = BusinessSettingsRepositoryImpl::class.java.declaredConstructors
            .filter { it.isSynthetic }
        assertEquals(
            "Expected synthetic \$default bridge for both constructors",
            2,
            syntheticBridges.size
        )

        val db = createInMemoryDb()
        try {
            for (bridge in syntheticBridges) {
                val params = bridge.parameterTypes
                val coordinatorIndex = params.indexOf(DatabaseOperationCoordinator::class.java)
                assertTrue("Synthetic bridge must include DatabaseOperationCoordinator parameter", coordinatorIndex >= 0)
                val args = arrayOfNulls<Any>(params.size)
                args[0] = db
                args[1] = ProcessAuthSessionStore()
                // Leave coordinatorIndex null and set bit for coordinator + all optional trailing parameters.
                var mask = 1 shl coordinatorIndex
                for (i in (coordinatorIndex + 1) until (params.size - 2)) {
                    mask = mask or (1 shl i)
                }
                args[params.size - 2] = mask
                try {
                    bridge.newInstance(*args)
                    fail("Expected failure when databaseOperationCoordinator is omitted on ${bridge.toGenericString()}")
                } catch (e: InvocationTargetException) {
                    assertTrue(
                        "Expected NullPointerException for required coordinator parameter, got ${e.targetException}",
                        e.targetException is NullPointerException
                    )
                }
            }
        } finally {
            db.close()
        }
    }

    @Test
    fun `M6_01B_06_appContainer_injects_singleton_coordinator_into_businessSettingsRepository`() = runBlocking {
        withTimeout(10_000L) {
            val app = context as ZamiraWashApplication
            val container = app.appContainer
            container.processAuthSessionStore.markAuthenticated(
                businessId = "biz-singleton-settings",
                userId = "owner-singleton-settings",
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

                val repo = container.businessSettingsRepository
                val sampleJson = validOperatingHoursJson(monOpen = "08:00", monClose = "20:00")
                val sampleSchedule = buildWeekSchedule(monOpen = "08:00", monClose = "20:00")

                assertThrowsMaintenanceInProgress {
                    repo.getOperatingHours("biz-singleton-settings")
                }
                assertThrowsMaintenanceInProgress {
                    repo.getOperatingHoursHistory("biz-singleton-settings")
                }
                assertThrowsMaintenanceInProgress {
                    repo.getOperatingHoursEffectiveAt("biz-singleton-settings", 100L)
                }
                assertThrowsMaintenanceInProgress {
                    repo.updateOperatingHours(
                        businessId = "biz-singleton-settings",
                        settingKey = BusinessSettingConstants.SETTING_KEY_OPERATING_HOURS,
                        valueType = BusinessSettingValueType.JSON,
                        rawSettingValueJson = sampleJson,
                        changeReason = "Singleton test"
                    )
                }
                assertThrowsMaintenanceInProgress {
                    repo.updateOperatingHoursSchedule(
                        businessId = "biz-singleton-settings",
                        schedule = sampleSchedule,
                        changeReason = "Singleton test"
                    )
                }
                assertEquals(0, container.processAuthSessionStore.activeMutationLeaseCount())

                // Confirm same singleton coordinator also gates previously integrated repositories.
                assertThrowsMaintenanceInProgress {
                    container.businessRepository.hasPrimaryBusiness()
                }
                assertThrowsMaintenanceInProgress {
                    container.deviceRepository.getPrimaryActiveDevice("biz-singleton-settings")
                }
                assertThrowsMaintenanceInProgress {
                    container.onboardingProgressRepository.getProgress()
                }
                assertThrowsMaintenanceInProgress {
                    container.auditLogRepository.getAuditLogsForCurrentBusiness("biz-singleton-settings")
                }
                assertThrowsMaintenanceInProgress {
                    container.receiptTemplateRepository.listTemplates("biz-singleton-settings")
                }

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
    fun `M6_01B_06_all_five_operations_acquire_single_db_lease_and_release_both_leases_on_success`() = runBlocking {
        val coordinator = DatabaseOperationCoordinator(isMainThread = { false })
        val captureEnabled = AtomicBoolean(false)
        val observedLeaseCounts = Collections.synchronizedList(mutableListOf<Pair<String, Int>>())

        val db = createInMemoryDb { sqlQuery ->
            if (captureEnabled.get() && isSettingsRepoSql(sqlQuery)) {
                observedLeaseCounts.add(sqlQuery to coordinator.activeOperationCount)
            }
        }
        try {
            val clock = AtomicLong(1_750_100_000_000L)
            val sessionStore = ProcessAuthSessionStore()
            val fixture = seedActiveFixtureWithDefaultSetting(db, sessionStore, now = clock.get())

            val repo = BusinessSettingsRepositoryImpl(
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

            // 1. getOperatingHours
            observedLeaseCounts.clear()
            captureEnabled.set(true)
            val readRes = repo.getOperatingHours(fixture.businessId)
            captureEnabled.set(false)
            assertTrue(readRes is BusinessSettingReadResult.Success)
            assertSingleLeaseRecorded("getOperatingHours")

            // 2. updateOperatingHours
            observedLeaseCounts.clear()
            captureEnabled.set(true)
            val updateRawRes = repo.updateOperatingHours(
                businessId = fixture.businessId,
                settingKey = BusinessSettingConstants.SETTING_KEY_OPERATING_HOURS,
                valueType = BusinessSettingValueType.JSON,
                rawSettingValueJson = validOperatingHoursJson(monOpen = "08:00", monClose = "20:00"),
                changeReason = "Ubah jam Senin"
            )
            captureEnabled.set(false)
            assertTrue(updateRawRes is BusinessSettingUpdateResult.Updated)
            val v2Effective = (updateRawRes as BusinessSettingUpdateResult.Updated).version.effectiveFrom
            assertSingleLeaseRecorded("updateOperatingHours")

            // 3. updateOperatingHoursSchedule
            observedLeaseCounts.clear()
            captureEnabled.set(true)
            val updateSchedRes = repo.updateOperatingHoursSchedule(
                businessId = fixture.businessId,
                schedule = buildWeekSchedule(monOpen = "07:30", monClose = "21:00", sundayOpen = true),
                changeReason = "Buka Minggu"
            )
            captureEnabled.set(false)
            assertTrue(updateSchedRes is BusinessSettingUpdateResult.Updated)
            assertSingleLeaseRecorded("updateOperatingHoursSchedule")

            // 4. getOperatingHoursHistory
            observedLeaseCounts.clear()
            captureEnabled.set(true)
            val historyRes = repo.getOperatingHoursHistory(fixture.businessId)
            captureEnabled.set(false)
            assertTrue(historyRes is BusinessSettingHistoryResult.Success && historyRes.versions.size == 3)
            assertSingleLeaseRecorded("getOperatingHoursHistory")

            // 5. getOperatingHoursEffectiveAt
            observedLeaseCounts.clear()
            captureEnabled.set(true)
            val effectiveRes = repo.getOperatingHoursEffectiveAt(fixture.businessId, v2Effective)
            captureEnabled.set(false)
            assertTrue(effectiveRes is BusinessSettingVersionAtResult.Found && effectiveRes.version.versionNumber == 2L)
            assertSingleLeaseRecorded("getOperatingHoursEffectiveAt")

            assertEquals(DatabaseMaintenancePhase.IDLE, coordinator.maintenanceState.value.phase)
        } finally {
            captureEnabled.set(false)
            db.close()
        }
    }

    @Test
    fun `M6_01B_06_active_maintenance_rejects_all_five_operations_without_sql_or_database_error_mapping`() = runBlocking {
        withTimeout(10_000L) {
            val coordinator = DatabaseOperationCoordinator(isMainThread = { false })
            val sqlCount = AtomicInteger(0)
            val trackingActive = AtomicBoolean(false)

            val db = createInMemoryDb { sqlQuery ->
                if (trackingActive.get() && isSettingsRepoSql(sqlQuery)) {
                    sqlCount.incrementAndGet()
                }
            }
            try {
                val clock = AtomicLong(1_750_100_000_000L)
                val sessionStore = ProcessAuthSessionStore()
                val fixture = seedActiveFixtureWithDefaultSetting(db, sessionStore, now = clock.get())
                val repo = BusinessSettingsRepositoryImpl(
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

                // Verify maintenance exception propagates directly (never mapped to DatabaseError).
                assertThrowsMaintenanceInProgress { repo.getOperatingHours(fixture.businessId) }
                assertThrowsMaintenanceInProgress { repo.getOperatingHoursHistory(fixture.businessId) }
                assertThrowsMaintenanceInProgress { repo.getOperatingHoursEffectiveAt(fixture.businessId, clock.get()) }
                assertThrowsMaintenanceInProgress {
                    repo.updateOperatingHours(
                        businessId = fixture.businessId,
                        settingKey = BusinessSettingConstants.SETTING_KEY_OPERATING_HOURS,
                        valueType = BusinessSettingValueType.JSON,
                        rawSettingValueJson = validOperatingHoursJson(monOpen = "08:00", monClose = "20:00"),
                        changeReason = "Blocked"
                    )
                }
                assertThrowsMaintenanceInProgress {
                    repo.updateOperatingHoursSchedule(
                        businessId = fixture.businessId,
                        schedule = buildWeekSchedule(monOpen = "08:00", monClose = "20:00"),
                        changeReason = "Blocked"
                    )
                }

                trackingActive.set(false)
                assertEquals("Zero SQL queries must execute during maintenance rejection", 0, sqlCount.get())
                assertEquals(0, coordinator.activeOperationCount)
                assertEquals(0, sessionStore.activeMutationLeaseCount())

                releaseMaint.complete(Unit)
                maintJob.join()

                // Operations resume normally after maintenance completes.
                assertEquals(DatabaseMaintenancePhase.IDLE, coordinator.maintenanceState.value.phase)
                val afterRead = repo.getOperatingHours(fixture.businessId)
                assertTrue(afterRead is BusinessSettingReadResult.Success)
                val afterUpdate = repo.updateOperatingHoursSchedule(
                    businessId = fixture.businessId,
                    schedule = buildWeekSchedule(monOpen = "09:00", monClose = "21:00"),
                    changeReason = "After Maintenance"
                )
                assertTrue(afterUpdate is BusinessSettingUpdateResult.Updated)
                assertEquals(0, coordinator.activeOperationCount)
                assertEquals(0, sessionStore.activeMutationLeaseCount())
            } finally {
                trackingActive.set(false)
                db.close()
            }
        }
    }

    @Test
    fun `M6_01B_06_maintenance_drains_active_mutation_and_rejects_new_operations_during_draining`() = runBlocking {
        withTimeout(10_000L) {
            val coordinator = DatabaseOperationCoordinator(isMainThread = { false })
            val clock = AtomicLong(1_750_100_000_000L)
            val pauseNextClock = AtomicBoolean(false)
            val clockEntered = CountDownLatch(1)
            val allowClockFinish = CountDownLatch(1)
            val sqlDuringDraining = AtomicInteger(0)
            val trackDrainingSql = AtomicBoolean(false)

            val db = createInMemoryDb { sqlQuery ->
                if (trackDrainingSql.get() && isSettingsRepoSql(sqlQuery)) {
                    sqlDuringDraining.incrementAndGet()
                }
            }
            try {
                val sessionStore = ProcessAuthSessionStore()
                val fixture = seedActiveFixtureWithDefaultSetting(db, sessionStore, now = clock.get())
                val repo = BusinessSettingsRepositoryImpl(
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

                // Phase A: Active mutation paused inside DB lease + writeMutex + executeWithVerifiedLease + Room tx.
                pauseNextClock.set(true)
                val activeMutation = async(Dispatchers.IO) {
                    repo.updateOperatingHoursSchedule(
                        businessId = fixture.businessId,
                        schedule = buildWeekSchedule(monOpen = "08:00", monClose = "20:00"),
                        changeReason = "In flight"
                    )
                }
                assertTrue(clockEntered.await(5, TimeUnit.SECONDS))
                assertEquals(1, coordinator.activeOperationCount)

                // Note: ProcessAuthSessionStore.stateLock is intentionally held by executeWithVerifiedLease
                // for the duration of the Room transaction, so do not query sessionStore while paused.
                val maintEntered = CompletableDeferred<Unit>()
                val maintJob = launch(start = CoroutineStart.UNDISPATCHED) {
                    coordinator.withMaintenance(timeoutMillis = 5_000L) {
                        assertEquals(0, coordinator.activeOperationCount)
                        maintEntered.complete(Unit)
                    }
                }
                assertEquals(DatabaseMaintenancePhase.DRAINING, coordinator.maintenanceState.value.phase)
                assertFalse(maintEntered.isCompleted)

                allowClockFinish.countDown()
                val activeResult = activeMutation.await()
                assertTrue(activeResult is BusinessSettingUpdateResult.Updated)
                maintEntered.await()
                maintJob.join()
                assertEquals(DatabaseMaintenancePhase.IDLE, coordinator.maintenanceState.value.phase)
                assertEquals(0, coordinator.activeOperationCount)
                assertEquals(0, sessionStore.activeMutationLeaseCount())

                // Phase B: Hold an independent DB lease so DRAINING is active while ProcessAuthSessionStore.stateLock is free.
                val holderEntered = CompletableDeferred<Unit>()
                val releaseHolder = CompletableDeferred<Unit>()
                val holderJob = launch(Dispatchers.IO) {
                    coordinator.withDatabaseOperation {
                        holderEntered.complete(Unit)
                        releaseHolder.await()
                    }
                }
                holderEntered.await()
                assertEquals(1, coordinator.activeOperationCount)

                val drainMaintEntered = CompletableDeferred<Unit>()
                val drainMaintJob = launch(start = CoroutineStart.UNDISPATCHED) {
                    coordinator.withMaintenance(timeoutMillis = 5_000L) {
                        assertEquals(0, coordinator.activeOperationCount)
                        drainMaintEntered.complete(Unit)
                    }
                }
                assertEquals(DatabaseMaintenancePhase.DRAINING, coordinator.maintenanceState.value.phase)
                assertFalse(drainMaintEntered.isCompleted)

                trackDrainingSql.set(true)
                assertThrowsMaintenanceInProgress { repo.getOperatingHours(fixture.businessId) }
                assertThrowsMaintenanceInProgress { repo.getOperatingHoursHistory(fixture.businessId) }
                assertThrowsMaintenanceInProgress { repo.getOperatingHoursEffectiveAt(fixture.businessId, clock.get()) }
                assertThrowsMaintenanceInProgress {
                    repo.updateOperatingHours(
                        businessId = fixture.businessId,
                        settingKey = BusinessSettingConstants.SETTING_KEY_OPERATING_HOURS,
                        valueType = BusinessSettingValueType.JSON,
                        rawSettingValueJson = validOperatingHoursJson(monOpen = "07:00", monClose = "19:00"),
                        changeReason = "Draining raw"
                    )
                }
                assertThrowsMaintenanceInProgress {
                    repo.updateOperatingHoursSchedule(
                        businessId = fixture.businessId,
                        schedule = buildWeekSchedule(monOpen = "07:00", monClose = "19:00"),
                        changeReason = "Draining schedule"
                    )
                }
                trackDrainingSql.set(false)
                assertEquals("No SQL allowed from rejected ops during DRAINING", 0, sqlDuringDraining.get())
                assertEquals(1, coordinator.activeOperationCount)
                assertEquals(0, sessionStore.activeMutationLeaseCount())

                releaseHolder.complete(Unit)
                holderJob.join()
                drainMaintEntered.await()
                drainMaintJob.join()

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
    fun `M6_01B_06_exceptions_and_cancellation_release_all_leases_and_writeMutex`() = runBlocking {
        withTimeout(10_000L) {
            // 1. Closed database produces DatabaseError and releases all leases.
            val closedCoordinator = DatabaseOperationCoordinator(isMainThread = { false })
            val closedSessionStore = ProcessAuthSessionStore()
            val closedDb = createInMemoryDb()
            val closedFixture = seedActiveFixtureWithDefaultSetting(closedDb, closedSessionStore)
            closedDb.close()

            val closedRepo = BusinessSettingsRepositoryImpl(
                database = closedDb,
                sessionStore = closedSessionStore,
                databaseOperationCoordinator = closedCoordinator,
                ioDispatcher = Dispatchers.IO
            )

            assertTrue(closedRepo.getOperatingHours(closedFixture.businessId) is BusinessSettingReadResult.DatabaseError)
            assertEquals(0, closedCoordinator.activeOperationCount)
            assertEquals(0, closedSessionStore.activeMutationLeaseCount())

            assertTrue(
                closedRepo.getOperatingHoursHistory(closedFixture.businessId)
                    is BusinessSettingHistoryResult.DatabaseError
            )
            assertEquals(0, closedCoordinator.activeOperationCount)
            assertEquals(0, closedSessionStore.activeMutationLeaseCount())

            assertTrue(
                closedRepo.getOperatingHoursEffectiveAt(closedFixture.businessId, 100L)
                    is BusinessSettingVersionAtResult.DatabaseError
            )
            assertEquals(0, closedCoordinator.activeOperationCount)
            assertEquals(0, closedSessionStore.activeMutationLeaseCount())

            assertTrue(
                closedRepo.updateOperatingHoursSchedule(
                    businessId = closedFixture.businessId,
                    schedule = buildWeekSchedule(monOpen = "08:00", monClose = "20:00"),
                    changeReason = "Closed DB"
                ) is BusinessSettingUpdateResult.DatabaseError
            )
            assertEquals(0, closedCoordinator.activeOperationCount)
            assertEquals(0, closedSessionStore.activeMutationLeaseCount())

            var closedMaintOk = false
            closedCoordinator.withMaintenance(timeoutMillis = 2_000L) { closedMaintOk = true }
            assertTrue(closedMaintOk)

            // 2. Injected atomic write failure rolls back and releases DB lease, session lease, and writeMutex.
            val failCoordinator = DatabaseOperationCoordinator(isMainThread = { false })
            val failClock = AtomicLong(1_750_100_000_000L)
            val failAuditFlag = AtomicBoolean(true)
            val failDb = createInMemoryDb()
            try {
                val failSessionStore = ProcessAuthSessionStore()
                val failFixture = seedActiveFixtureWithDefaultSetting(failDb, failSessionStore, now = failClock.get())
                val failRepo = BusinessSettingsRepositoryImpl(
                    database = failDb,
                    sessionStore = failSessionStore,
                    databaseOperationCoordinator = failCoordinator,
                    ioDispatcher = Dispatchers.IO,
                    utcTimeProvider = { failClock.addAndGet(1_000L) },
                    insertAuditLogAction = { entity ->
                        if (failAuditFlag.get()) {
                            throw IllegalStateException("Injected audit insert failure")
                        }
                        failDb.auditLogDao().insertSync(entity)
                    }
                )
                val failedRes = failRepo.updateOperatingHoursSchedule(
                    businessId = failFixture.businessId,
                    schedule = buildWeekSchedule(monOpen = "08:00", monClose = "20:00"),
                    changeReason = "Should rollback"
                )
                assertTrue(failedRes is BusinessSettingUpdateResult.DatabaseError)
                assertEquals(0, failCoordinator.activeOperationCount)
                assertEquals(0, failSessionStore.activeMutationLeaseCount())

                val historyAfterRollback = failRepo.getOperatingHoursHistory(failFixture.businessId) as BusinessSettingHistoryResult.Success
                assertEquals(1, historyAfterRollback.versions.size)

                // Subsequent mutation succeeds (writeMutex released) and maintenance runs cleanly.
                failAuditFlag.set(false)
                val recoveryRes = failRepo.updateOperatingHoursSchedule(
                    businessId = failFixture.businessId,
                    schedule = buildWeekSchedule(monOpen = "08:00", monClose = "20:00"),
                    changeReason = "Recovered"
                )
                assertTrue(recoveryRes is BusinessSettingUpdateResult.Updated)
                var failMaintOk = false
                failCoordinator.withMaintenance(timeoutMillis = 2_000L) { failMaintOk = true }
                assertTrue(failMaintOk)
            } finally {
                failDb.close()
            }

            // 3. Cancellation before ioDispatcher runs releases session lease and never acquires DB lease.
            val readDispatchEntered = CompletableDeferred<Unit>()
            val pendingReadDispatch = AtomicReference<Runnable?>(null)
            val pausedReadDispatcher = object : CoroutineDispatcher() {
                override fun dispatch(context: CoroutineContext, block: Runnable) {
                    pendingReadDispatch.set(block)
                    readDispatchEntered.complete(Unit)
                }
            }
            val cancelSessionStore = ProcessAuthSessionStore()
            cancelSessionStore.markAuthenticated("biz-cancel", "owner-cancel", role = UserRole.OWNER)
            val cancelCoordinator = DatabaseOperationCoordinator(isMainThread = { false })
            val cancelDb = createInMemoryDb()
            try {
                val readRepo = BusinessSettingsRepositoryImpl(
                    database = cancelDb,
                    sessionStore = cancelSessionStore,
                    databaseOperationCoordinator = cancelCoordinator,
                    ioDispatcher = pausedReadDispatcher
                )
                val cancelledRead = launch(start = CoroutineStart.UNDISPATCHED) {
                    readRepo.getOperatingHours("biz-cancel")
                }
                readDispatchEntered.await()
                assertEquals(1, cancelSessionStore.activeMutationLeaseCount())
                assertEquals(0, cancelCoordinator.activeOperationCount)
                cancelledRead.cancel()
                pendingReadDispatch.get()?.run()
                cancelledRead.join()
                assertTrue(cancelledRead.isCancelled)
                assertEquals(0, cancelSessionStore.activeMutationLeaseCount())
                assertEquals(0, cancelCoordinator.activeOperationCount)

                val mutDispatchEntered = CompletableDeferred<Unit>()
                val pendingMutDispatch = AtomicReference<Runnable?>(null)
                val pausedMutDispatcher = object : CoroutineDispatcher() {
                    override fun dispatch(context: CoroutineContext, block: Runnable) {
                        pendingMutDispatch.set(block)
                        mutDispatchEntered.complete(Unit)
                    }
                }
                val mutRepo = BusinessSettingsRepositoryImpl(
                    database = cancelDb,
                    sessionStore = cancelSessionStore,
                    databaseOperationCoordinator = cancelCoordinator,
                    ioDispatcher = pausedMutDispatcher
                )
                val cancelledMut = launch(start = CoroutineStart.UNDISPATCHED) {
                    mutRepo.updateOperatingHoursSchedule(
                        businessId = "biz-cancel",
                        schedule = buildWeekSchedule(monOpen = "08:00", monClose = "20:00"),
                        changeReason = "Cancelled before IO"
                    )
                }
                mutDispatchEntered.await()
                assertEquals(1, cancelSessionStore.activeMutationLeaseCount())
                assertEquals(0, cancelCoordinator.activeOperationCount)
                cancelledMut.cancel()
                pendingMutDispatch.get()?.run()
                cancelledMut.join()
                assertTrue(cancelledMut.isCancelled)
                assertEquals(0, cancelSessionStore.activeMutationLeaseCount())
                assertEquals(0, cancelCoordinator.activeOperationCount)
            } finally {
                cancelDb.close()
            }

            // 4. Cancellation while holding DB lease + writeMutex releases everything and unblocks maintenance.
            val activeCancelCoordinator = DatabaseOperationCoordinator(isMainThread = { false })
            val clock = AtomicLong(1_750_100_000_000L)
            val pauseClock = AtomicBoolean(true)
            val clockEntered = CountDownLatch(1)
            val throwCancel = AtomicBoolean(false)
            val releaseClock = CountDownLatch(1)
            val activeCancelDb = createInMemoryDb()
            try {
                val sessionStore = ProcessAuthSessionStore()
                val fixture = seedActiveFixtureWithDefaultSetting(activeCancelDb, sessionStore, now = clock.get())
                val repo = BusinessSettingsRepositoryImpl(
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
                    repo.updateOperatingHoursSchedule(
                        businessId = fixture.businessId,
                        schedule = buildWeekSchedule(monOpen = "08:00", monClose = "20:00"),
                        changeReason = "Cancel active"
                    )
                }
                assertTrue(clockEntered.await(5, TimeUnit.SECONDS))
                assertEquals(1, activeCancelCoordinator.activeOperationCount)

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
                val followUp = repo.updateOperatingHoursSchedule(
                    businessId = fixture.businessId,
                    schedule = buildWeekSchedule(monOpen = "09:00", monClose = "21:00"),
                    changeReason = "After cancel"
                )
                assertTrue(followUp is BusinessSettingUpdateResult.Updated)
            } finally {
                releaseClock.countDown()
                activeCancelDb.close()
            }
        }
    }

    @Test
    fun `M6_01B_06_business_rules_canonicalization_versioning_audit_and_authorization_are_preserved`() = runBlocking {
        val coordinator = DatabaseOperationCoordinator(isMainThread = { false })
        val baseTime = 1_750_100_000_000L
        val clock = AtomicLong(baseTime)
        val db = createInMemoryDb()
        try {
            val sessionStore = ProcessAuthSessionStore()
            val fixture = seedActiveFixtureWithDefaultSetting(db, sessionStore, now = baseTime)
            val repo = BusinessSettingsRepositoryImpl(
                database = db,
                sessionStore = sessionStore,
                databaseOperationCoordinator = coordinator,
                ioDispatcher = Dispatchers.IO,
                utcTimeProvider = { clock.get() }
            )

            // Input validation runs before acquiring DB or session lease.
            assertTrue(
                repo.updateOperatingHours(
                    businessId = fixture.businessId,
                    settingKey = "unknown_key",
                    valueType = BusinessSettingValueType.JSON,
                    rawSettingValueJson = validOperatingHoursJson(),
                    changeReason = null
                ) is BusinessSettingUpdateResult.UnsupportedSettingKey
            )
            assertTrue(
                repo.updateOperatingHours(
                    businessId = fixture.businessId,
                    settingKey = BusinessSettingConstants.SETTING_KEY_OPERATING_HOURS,
                    valueType = BusinessSettingValueType.STRING,
                    rawSettingValueJson = validOperatingHoursJson(),
                    changeReason = null
                ) is BusinessSettingUpdateResult.InvalidValueType
            )
            assertTrue(
                repo.updateOperatingHours(
                    businessId = fixture.businessId,
                    settingKey = BusinessSettingConstants.SETTING_KEY_OPERATING_HOURS,
                    valueType = BusinessSettingValueType.JSON,
                    rawSettingValueJson = "{invalid-json",
                    changeReason = null
                ) is BusinessSettingUpdateResult.ValidationError
            )
            assertEquals(0, coordinator.activeOperationCount)
            assertEquals(0, sessionStore.activeMutationLeaseCount())

            // Non-monotonic timestamp rejected as ClockRegression.
            val regression = repo.updateOperatingHours(
                businessId = fixture.businessId,
                settingKey = BusinessSettingConstants.SETTING_KEY_OPERATING_HOURS,
                valueType = BusinessSettingValueType.JSON,
                rawSettingValueJson = validOperatingHoursJson(monOpen = "08:00", monClose = "20:00"),
                changeReason = "Same clock"
            )
            assertTrue(regression is BusinessSettingUpdateResult.ClockRegression)

            // Valid update increments version to 2 and persists canonical JSON + atomic audit log.
            val t2 = clock.addAndGet(5_000L)
            val v2Res = repo.updateOperatingHours(
                businessId = fixture.businessId,
                settingKey = BusinessSettingConstants.SETTING_KEY_OPERATING_HOURS,
                valueType = BusinessSettingValueType.JSON,
                rawSettingValueJson = validOperatingHoursJsonReorderedWhitespace(monOpen = "08:00", monClose = "20:00"),
                changeReason = "  Jam baru  "
            ) as BusinessSettingUpdateResult.Updated
            assertEquals(2L, v2Res.version.versionNumber)
            assertEquals(t2, v2Res.version.effectiveFrom)
            assertEquals("Jam baru", v2Res.version.changeReason)

            // Semantically identical JSON with different formatting returns NoOp (canonicalization preserved).
            val noOpRes = repo.updateOperatingHours(
                businessId = fixture.businessId,
                settingKey = BusinessSettingConstants.SETTING_KEY_OPERATING_HOURS,
                valueType = BusinessSettingValueType.JSON,
                rawSettingValueJson = validOperatingHoursJson(monOpen = "08:00", monClose = "20:00"),
                changeReason = "No-op formatting"
            )
            assertTrue(noOpRes is BusinessSettingUpdateResult.NoOp)

            // Historical lookup returns v1 before t2 and v2 at/after t2.
            val atV1 = repo.getOperatingHoursEffectiveAt(fixture.businessId, baseTime)
            assertTrue(atV1 is BusinessSettingVersionAtResult.Found && atV1.version.versionNumber == 1L)
            val atV2 = repo.getOperatingHoursEffectiveAt(fixture.businessId, t2)
            assertTrue(atV2 is BusinessSettingVersionAtResult.Found && atV2.version.versionNumber == 2L)

            // Verify atomic A6 audit log entry.
            val logs = db.auditLogDao().getByBusinessId(fixture.businessId, limit = 20)
            val changeLog = logs.single { it.action == AuditAction.BUSINESS_SETTING_CHANGED }
            assertEquals(AuditEntityType.BUSINESS_SETTING, changeLog.entityType)
            assertEquals(fixture.ownerId, changeLog.actorUserId)
            assertEquals(fixture.deviceId, changeLog.deviceId)
            assertEquals("Jam baru", changeLog.reason)
            assertNotNull(changeLog.beforeData)
            assertNotNull(changeLog.afterData)
            val beforeEnvelope = JSONObject(changeLog.beforeData!!)
            val afterEnvelope = JSONObject(changeLog.afterData!!)
            assertEquals(1, beforeEnvelope.getInt("schema_version"))
            assertEquals(1, afterEnvelope.getInt("schema_version"))
            assertEquals(1L, beforeEnvelope.getJSONObject("data").getLong("version_number"))
            assertEquals(2L, afterEnvelope.getJSONObject("data").getLong("version_number"))

            // Tenant mismatch rejected.
            assertTrue(repo.getOperatingHours("other-business-id") is BusinessSettingReadResult.TenantMismatch)

            // Employee rejected on both reads and mutations (owner-only policy).
            sessionStore.markAuthenticated(
                businessId = fixture.businessId,
                userId = fixture.employeeId,
                role = UserRole.EMPLOYEE,
                userSessionId = fixture.employeeSessionId,
                deviceId = fixture.employeeDeviceId
            )
            assertTrue(repo.getOperatingHours(fixture.businessId) is BusinessSettingReadResult.ActorNotActiveOwner)
            assertTrue(repo.getOperatingHoursHistory(fixture.businessId) is BusinessSettingHistoryResult.ActorNotActiveOwner)
            assertTrue(
                repo.getOperatingHoursEffectiveAt(fixture.businessId, t2)
                    is BusinessSettingVersionAtResult.ActorNotActiveOwner
            )
            assertTrue(
                repo.updateOperatingHoursSchedule(
                    businessId = fixture.businessId,
                    schedule = buildWeekSchedule(monOpen = "10:00", monClose = "18:00"),
                    changeReason = "Emp attempt"
                ) is BusinessSettingUpdateResult.ActorNotActiveOwner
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
                lockedAt = t2
            )
            assertTrue(repo.getOperatingHours(fixture.businessId) is BusinessSettingReadResult.InvalidSession)

            // Suspended business rejected.
            sessionStore.markAuthenticated(
                businessId = fixture.businessId,
                userId = fixture.ownerId,
                role = UserRole.OWNER,
                userSessionId = fixture.ownerSessionId,
                deviceId = fixture.deviceId
            )
            db.openHelper.writableDatabase.execSQL(
                "UPDATE businesses SET business_status = ? WHERE id = ?",
                arrayOf<Any?>(BusinessStatus.SUSPENDED.name, fixture.businessId)
            )
            assertTrue(repo.getOperatingHours(fixture.businessId) is BusinessSettingReadResult.InvalidSession)

            // Unauthenticated session rejected.
            sessionStore.clear()
            assertTrue(repo.getOperatingHours(fixture.businessId) is BusinessSettingReadResult.UnauthenticatedSession)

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

    private suspend fun seedActiveFixtureWithDefaultSetting(
        db: AppDatabase,
        sessionStore: ProcessAuthSessionStore,
        now: Long = 1_750_100_000_000L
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
            DomainGRepositorySupport.seedDefaultOperatingHoursIfMissingInActiveTx(
                database = db,
                businessId = businessId,
                nowUtcMillis = now,
                uuidGenerator = { UUID.randomUUID().toString() }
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

    private fun buildWeekSchedule(
        monOpen: String = "08:00",
        monClose: String = "20:00",
        sundayOpen: Boolean = false
    ): OperatingHoursSchedule {
        return OperatingHoursSchedule(
            schemaVersion = 1,
            configured = true,
            days = mapOf(
                OperatingHoursDayOfWeek.MONDAY to DayOperatingHours(true, monOpen, monClose),
                OperatingHoursDayOfWeek.TUESDAY to DayOperatingHours(true, "08:00", "20:00"),
                OperatingHoursDayOfWeek.WEDNESDAY to DayOperatingHours(true, "08:00", "20:00"),
                OperatingHoursDayOfWeek.THURSDAY to DayOperatingHours(true, "08:00", "20:00"),
                OperatingHoursDayOfWeek.FRIDAY to DayOperatingHours(true, "08:00", "21:00"),
                OperatingHoursDayOfWeek.SATURDAY to DayOperatingHours(true, "09:00", "18:00"),
                OperatingHoursDayOfWeek.SUNDAY to if (sundayOpen) {
                    DayOperatingHours(true, "10:00", "16:00")
                } else {
                    DayOperatingHours(false, null, null)
                }
            )
        )
    }

    private fun validOperatingHoursJson(
        monOpen: String = "08:00",
        monClose: String = "20:00"
    ): String = """
        {
          "schema_version": 1,
          "configured": true,
          "days": {
            "MONDAY": {"is_open": true, "open_time": "$monOpen", "close_time": "$monClose"},
            "TUESDAY": {"is_open": true, "open_time": "08:00", "close_time": "20:00"},
            "WEDNESDAY": {"is_open": true, "open_time": "08:00", "close_time": "20:00"},
            "THURSDAY": {"is_open": true, "open_time": "08:00", "close_time": "20:00"},
            "FRIDAY": {"is_open": true, "open_time": "08:00", "close_time": "21:00"},
            "SATURDAY": {"is_open": true, "open_time": "09:00", "close_time": "18:00"},
            "SUNDAY": {"is_open": false, "open_time": null, "close_time": null}
          }
        }
    """.trimIndent()

    private fun validOperatingHoursJsonReorderedWhitespace(
        monOpen: String = "08:00",
        monClose: String = "20:00"
    ): String = """{ "days": { "SUNDAY": { "close_time": null, "open_time": null, "is_open": false }, "SATURDAY": { "open_time": "09:00", "close_time": "18:00", "is_open": true }, "FRIDAY": { "is_open": true, "close_time": "21:00", "open_time": "08:00" }, "THURSDAY": { "close_time": "20:00", "open_time": "08:00", "is_open": true }, "WEDNESDAY": { "open_time": "08:00", "is_open": true, "close_time": "20:00" }, "TUESDAY": { "is_open": true, "open_time": "08:00", "close_time": "20:00" }, "MONDAY": { "close_time": "$monClose", "is_open": true, "open_time": "$monOpen" } }, "configured": true, "schema_version": 1 }"""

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

    private fun isSettingsRepoSql(sqlQuery: String): Boolean {
        val upper = sqlQuery.uppercase()
        return upper.contains("BUSINESS_SETTINGS") ||
            upper.contains("BUSINESS_SETTING_VERSIONS") ||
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
