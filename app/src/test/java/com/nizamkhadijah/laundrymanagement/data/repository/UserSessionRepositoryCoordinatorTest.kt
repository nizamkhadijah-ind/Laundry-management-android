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
import com.nizamkhadijah.laundrymanagement.domain.model.BusinessStatus
import com.nizamkhadijah.laundrymanagement.domain.model.DeviceStatus
import com.nizamkhadijah.laundrymanagement.domain.model.DeviceType
import com.nizamkhadijah.laundrymanagement.domain.model.RegistrationStatus
import com.nizamkhadijah.laundrymanagement.domain.model.SessionActionResult
import com.nizamkhadijah.laundrymanagement.domain.model.UserRole
import com.nizamkhadijah.laundrymanagement.domain.model.UserSessionStatus
import com.nizamkhadijah.laundrymanagement.domain.model.UserStatus
import com.nizamkhadijah.laundrymanagement.domain.security.PinHasher
import com.nizamkhadijah.laundrymanagement.domain.security.ProcessAuthSessionStore
import java.lang.reflect.InvocationTargetException
import java.security.Provider
import java.security.Security
import java.security.spec.KeySpec
import java.util.Collections
import java.util.UUID
import java.util.concurrent.CountDownLatch
import java.util.concurrent.Executor
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicInteger
import java.util.concurrent.atomic.AtomicLong
import java.util.concurrent.atomic.AtomicReference
import javax.crypto.SecretKey
import javax.crypto.SecretKeyFactory
import javax.crypto.SecretKeyFactorySpi
import kotlin.coroutines.CoroutineContext
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Runnable
import kotlinx.coroutines.async
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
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
class UserSessionRepositoryCoordinatorTest {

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
    fun `M6_01B_10_constructor_requires_explicit_databaseOperationCoordinator_without_default`() {
        val nonSyntheticConstructors = UserSessionRepositoryImpl::class.java.declaredConstructors
            .filterNot { it.isSynthetic }
        assertEquals(
            "Expected exactly one non-synthetic constructor on UserSessionRepositoryImpl",
            1,
            nonSyntheticConstructors.size
        )
        val primaryConstructor = nonSyntheticConstructors.single()
        assertTrue(
            "Primary constructor must require DatabaseOperationCoordinator",
            primaryConstructor.parameterTypes.contains(DatabaseOperationCoordinator::class.java)
        )

        val syntheticBridge = UserSessionRepositoryImpl::class.java.declaredConstructors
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
                fail("Expected NullPointerException when databaseOperationCoordinator is omitted")
            } catch (e: InvocationTargetException) {
                assertTrue(
                    "Expected NullPointerException for omitted coordinator, got ${e.targetException}",
                    e.targetException is NullPointerException
                )
            }
        } finally {
            db.close()
        }
    }

    @Test
    fun `M6_01B_10_appContainer_injects_singleton_coordinator_into_userSessionRepository`() = runBlocking {
        withTimeout(10_000L) {
            val app = context as ZamiraWashApplication
            val container = app.appContainer
            container.processAuthSessionStore.markAuthenticated(
                businessId = "biz-singleton-sess",
                userId = "owner-singleton-sess",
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

                val repo = container.userSessionRepository
                val bizId = "biz-singleton-sess"
                val userId = "user-singleton-sess"
                val devId = "dev-singleton-sess"
                val sessId = "sess-singleton-sess"

                assertThrowsMaintenanceInProgress { repo.startSessionAfterSetup(bizId, userId, devId) }
                assertThrowsMaintenanceInProgress { repo.authenticateAndStartSession(bizId, userId, devId, "123456") }
                assertThrowsMaintenanceInProgress { repo.lockSession(sessId, bizId) }
                assertThrowsMaintenanceInProgress { repo.lockActiveSessionOnDevice(bizId, devId) }
                assertThrowsMaintenanceInProgress { repo.resumeLockedSession(sessId, bizId, devId, "123456") }
                assertThrowsMaintenanceInProgress { repo.logoutSession(sessId, bizId) }
                assertThrowsMaintenanceInProgress { repo.switchUser(bizId, devId, userId, "123456") }
                assertThrowsMaintenanceInProgress { repo.recordUserActivity(sessId, bizId) }
                assertThrowsMaintenanceInProgress { repo.validateCurrentSessionIntegrity(bizId, userId, devId, sessId) }
                assertThrowsMaintenanceInProgress { repo.getSessionById(sessId) }
                assertThrowsMaintenanceInProgress { repo.getActiveSessionOnDevice(bizId, devId) }
                assertThrowsMaintenanceInProgress { repo.getLatestNonEndedSession(bizId, devId) }
                assertThrowsMaintenanceInProgress { repo.getActiveUsersForBusiness(bizId) }
                assertThrowsMaintenanceInProgress { repo.getSessionsForBusiness(bizId) }

                // Verify same singleton coordinator gates all other previously integrated repositories while authenticated
                assertThrowsMaintenanceInProgress { container.businessRepository.hasPrimaryBusiness() }
                assertThrowsMaintenanceInProgress { container.deviceRepository.getPrimaryActiveDevice(bizId) }
                assertThrowsMaintenanceInProgress { container.onboardingProgressRepository.getProgress() }
                assertThrowsMaintenanceInProgress { container.auditLogRepository.getAuditLogsForCurrentBusiness(bizId) }
                assertThrowsMaintenanceInProgress { container.receiptTemplateRepository.listTemplates(bizId) }
                assertThrowsMaintenanceInProgress { container.businessSettingsRepository.getOperatingHours(bizId) }
                assertThrowsMaintenanceInProgress { container.securitySettingsRepository.getAutoLockSettings(bizId) }
                assertThrowsMaintenanceInProgress { container.userPermissionRepository.getPermissionsForUser(bizId, userId) }
                assertThrowsMaintenanceInProgress { container.userRepository.getPrimaryBusinessOwner() }

                // reconcileColdStartSessions short-circuits only when authenticated; once cleared, hits singleton coordinator
                container.processAuthSessionStore.clear()
                assertThrowsMaintenanceInProgress { repo.reconcileColdStartSessions(bizId) }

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
    fun `M6_01B_10_all_15_suspend_operations_acquire_single_db_lease_and_flows_remain_functional`() = runBlocking {
        withTimeout(15_000L) {
            val coordinator = DatabaseOperationCoordinator(isMainThread = { false })
            val captureEnabled = AtomicBoolean(false)
            val observedLeaseCounts = Collections.synchronizedList(mutableListOf<Pair<String, Int>>())

            val db = createInMemoryDb { sqlQuery ->
                if (captureEnabled.get() && isSessionRepoSql(sqlQuery)) {
                    observedLeaseCounts.add(sqlQuery to coordinator.activeOperationCount)
                }
            }
            try {
                val clock = AtomicLong(1_760_000_000_000L)
                val sessionStore = ProcessAuthSessionStore()
                val fixture = seedBusinessUsersAndDevice(db, clock.get())
                val repo = UserSessionRepositoryImpl(
                    database = db,
                    sessionStore = sessionStore,
                    databaseOperationCoordinator = coordinator,
                    pinHasher = fastHasher,
                    ioDispatcher = Dispatchers.IO,
                    utcTimeProvider = { clock.addAndGet(1_000L) }
                )

                fun assertSingleLeaseRecorded(label: String) {
                    assertTrue("Expected SQL queries during $label", observedLeaseCounts.isNotEmpty())
                    assertTrue(
                        "Expected activeOperationCount == 1 during $label, got $observedLeaseCounts",
                        observedLeaseCounts.all { it.second == 1 }
                    )
                    assertEquals("DB lease leaked after $label", 0, coordinator.activeOperationCount)
                }

                // 1. startSessionAfterSetup
                observedLeaseCounts.clear()
                captureEnabled.set(true)
                val startRes = repo.startSessionAfterSetup(fixture.businessId, fixture.ownerId, fixture.deviceId)
                captureEnabled.set(false)
                assertTrue(startRes is SessionActionResult.Active)
                val ownerSessionId = (startRes as SessionActionResult.Active).session.id
                assertSingleLeaseRecorded("startSessionAfterSetup")
                assertEquals(ownerSessionId, sessionStore.getAuthenticatedSession()?.userSessionId)

                // 9. recordUserActivity
                observedLeaseCounts.clear()
                captureEnabled.set(true)
                repo.recordUserActivity(ownerSessionId, fixture.businessId)
                captureEnabled.set(false)
                assertSingleLeaseRecorded("recordUserActivity")

                // 10. validateCurrentSessionIntegrity
                observedLeaseCounts.clear()
                captureEnabled.set(true)
                val validIntegrity = repo.validateCurrentSessionIntegrity(
                    businessId = fixture.businessId,
                    userId = fixture.ownerId,
                    deviceId = fixture.deviceId,
                    sessionId = ownerSessionId
                )
                captureEnabled.set(false)
                assertTrue(validIntegrity)
                assertSingleLeaseRecorded("validateCurrentSessionIntegrity")

                // 11. getSessionById
                observedLeaseCounts.clear()
                captureEnabled.set(true)
                assertEquals(ownerSessionId, repo.getSessionById(ownerSessionId)?.id)
                captureEnabled.set(false)
                assertSingleLeaseRecorded("getSessionById")

                // 12. getActiveSessionOnDevice
                observedLeaseCounts.clear()
                captureEnabled.set(true)
                assertEquals(ownerSessionId, repo.getActiveSessionOnDevice(fixture.businessId, fixture.deviceId)?.id)
                captureEnabled.set(false)
                assertSingleLeaseRecorded("getActiveSessionOnDevice")

                // 13. getLatestNonEndedSession
                observedLeaseCounts.clear()
                captureEnabled.set(true)
                assertEquals(ownerSessionId, repo.getLatestNonEndedSession(fixture.businessId, fixture.deviceId)?.id)
                captureEnabled.set(false)
                assertSingleLeaseRecorded("getLatestNonEndedSession")

                // 14. getActiveUsersForBusiness
                observedLeaseCounts.clear()
                captureEnabled.set(true)
                assertEquals(2, repo.getActiveUsersForBusiness(fixture.businessId).size)
                captureEnabled.set(false)
                assertSingleLeaseRecorded("getActiveUsersForBusiness")

                // 15. getSessionsForBusiness
                observedLeaseCounts.clear()
                captureEnabled.set(true)
                assertEquals(1, repo.getSessionsForBusiness(fixture.businessId).size)
                captureEnabled.set(false)
                assertSingleLeaseRecorded("getSessionsForBusiness")

                // Flow queries remain untouched and functional
                assertEquals(
                    ownerSessionId,
                    repo.observeActiveSessionOnDevice(fixture.businessId, fixture.deviceId).first()?.id
                )
                assertEquals(
                    1,
                    repo.observeSessionsForBusiness(fixture.businessId).first().size
                )

                // 3. lockSession
                observedLeaseCounts.clear()
                captureEnabled.set(true)
                val lockRes = repo.lockSession(ownerSessionId, fixture.businessId)
                captureEnabled.set(false)
                assertTrue(lockRes is SessionActionResult.Locked)
                assertSingleLeaseRecorded("lockSession")
                assertNull(sessionStore.getAuthenticatedSession())

                // 5. resumeLockedSession
                observedLeaseCounts.clear()
                captureEnabled.set(true)
                val resumeRes = repo.resumeLockedSession(ownerSessionId, fixture.businessId, fixture.deviceId, "123456")
                captureEnabled.set(false)
                assertTrue(resumeRes is SessionActionResult.Active)
                assertSingleLeaseRecorded("resumeLockedSession")
                assertEquals(fixture.ownerId, sessionStore.getAuthenticatedSession()?.ownerId)

                // 4. lockActiveSessionOnDevice
                observedLeaseCounts.clear()
                captureEnabled.set(true)
                val lockDevRes = repo.lockActiveSessionOnDevice(fixture.businessId, fixture.deviceId)
                captureEnabled.set(false)
                assertTrue(lockDevRes is SessionActionResult.Locked)
                assertSingleLeaseRecorded("lockActiveSessionOnDevice")
                assertNull(sessionStore.getAuthenticatedSession())

                // 7. switchUser (locks any prior active session and starts/resumes target employee session)
                observedLeaseCounts.clear()
                captureEnabled.set(true)
                val switchRes = repo.switchUser(fixture.businessId, fixture.deviceId, fixture.employeeId, "223344")
                captureEnabled.set(false)
                assertTrue(switchRes is SessionActionResult.Active)
                val empSessionId = (switchRes as SessionActionResult.Active).session.id
                assertSingleLeaseRecorded("switchUser")
                assertEquals(fixture.employeeId, sessionStore.getAuthenticatedSession()?.ownerId)

                // 8. reconcileColdStartSessions (requires empty in-memory sessionStore)
                sessionStore.clear()
                observedLeaseCounts.clear()
                captureEnabled.set(true)
                repo.reconcileColdStartSessions(fixture.businessId)
                captureEnabled.set(false)
                assertSingleLeaseRecorded("reconcileColdStartSessions")
                assertEquals(UserSessionStatus.LOCKED, repo.getSessionById(empSessionId)?.status)

                // 6. logoutSession
                observedLeaseCounts.clear()
                captureEnabled.set(true)
                val logoutRes = repo.logoutSession(empSessionId, fixture.businessId)
                captureEnabled.set(false)
                assertTrue(logoutRes is SessionActionResult.Ended)
                assertSingleLeaseRecorded("logoutSession")

                // 2. authenticateAndStartSession
                observedLeaseCounts.clear()
                captureEnabled.set(true)
                val authRes = repo.authenticateAndStartSession(fixture.businessId, fixture.ownerId, fixture.deviceId, "123456")
                captureEnabled.set(false)
                assertTrue(authRes is SessionActionResult.Active)
                assertSingleLeaseRecorded("authenticateAndStartSession")
                assertEquals(0, coordinator.activeOperationCount)
            } finally {
                captureEnabled.set(false)
                db.close()
            }
        }
    }

    @Test
    fun `M6_01B_10_maintenance_active_rejects_all_15_suspend_operations_with_zero_sql_and_resumes_after_maintenance`() = runBlocking {
        withTimeout(10_000L) {
            val coordinator = DatabaseOperationCoordinator(isMainThread = { false })
            val sqlCount = AtomicInteger(0)
            val trackSql = AtomicBoolean(false)
            val db = createInMemoryDb { sql ->
                if (trackSql.get() && isSessionRepoSql(sql)) {
                    sqlCount.incrementAndGet()
                }
            }
            try {
                val clock = AtomicLong(1_760_100_000_000L)
                val sessionStore = ProcessAuthSessionStore()
                val fixture = seedBusinessUsersAndDevice(db, clock.get())
                val repo = UserSessionRepositoryImpl(
                    database = db,
                    sessionStore = sessionStore,
                    databaseOperationCoordinator = coordinator,
                    pinHasher = fastHasher,
                    ioDispatcher = Dispatchers.IO,
                    utcTimeProvider = { clock.addAndGet(1_000L) }
                )

                val initial = repo.startSessionAfterSetup(fixture.businessId, fixture.ownerId, fixture.deviceId)
                    as SessionActionResult.Active
                val activeSessionId = initial.session.id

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

                // Invalid inputs still short-circuit cleanly pre-lease without executing SQL.
                sqlCount.set(0)
                trackSql.set(true)
                assertEquals(SessionActionResult.InvalidInput, repo.startSessionAfterSetup("  ", fixture.ownerId, fixture.deviceId))
                assertEquals(SessionActionResult.InvalidPinFormat, repo.authenticateAndStartSession(fixture.businessId, fixture.ownerId, fixture.deviceId, "12ab"))
                assertNull(repo.getSessionById("  "))
                assertTrue(repo.getActiveUsersForBusiness("  ").isEmpty())
                assertFalse(repo.validateCurrentSessionIntegrity("  ", fixture.ownerId, fixture.deviceId, activeSessionId))

                // All 15 valid suspend calls must throw DatabaseMaintenanceInProgressException directly (never DatabaseError or swallowed).
                assertThrowsMaintenanceInProgress { repo.startSessionAfterSetup(fixture.businessId, fixture.ownerId, fixture.deviceId) }
                assertThrowsMaintenanceInProgress { repo.authenticateAndStartSession(fixture.businessId, fixture.ownerId, fixture.deviceId, "123456") }
                assertThrowsMaintenanceInProgress { repo.lockSession(activeSessionId, fixture.businessId) }
                assertThrowsMaintenanceInProgress { repo.lockActiveSessionOnDevice(fixture.businessId, fixture.deviceId) }
                assertThrowsMaintenanceInProgress { repo.resumeLockedSession(activeSessionId, fixture.businessId, fixture.deviceId, "123456") }
                assertThrowsMaintenanceInProgress { repo.logoutSession(activeSessionId, fixture.businessId) }
                assertThrowsMaintenanceInProgress { repo.switchUser(fixture.businessId, fixture.deviceId, fixture.employeeId, "223344") }
                assertThrowsMaintenanceInProgress { repo.recordUserActivity(activeSessionId, fixture.businessId) }
                assertThrowsMaintenanceInProgress { repo.validateCurrentSessionIntegrity(fixture.businessId, fixture.ownerId, fixture.deviceId, activeSessionId) }
                assertThrowsMaintenanceInProgress { repo.getSessionById(activeSessionId) }
                assertThrowsMaintenanceInProgress { repo.getActiveSessionOnDevice(fixture.businessId, fixture.deviceId) }
                assertThrowsMaintenanceInProgress { repo.getLatestNonEndedSession(fixture.businessId, fixture.deviceId) }
                assertThrowsMaintenanceInProgress { repo.getActiveUsersForBusiness(fixture.businessId) }
                assertThrowsMaintenanceInProgress { repo.getSessionsForBusiness(fixture.businessId) }

                // Store current session temporarily to verify reconcileColdStartSessions throws when cold-start needed.
                val beforeClearSession = sessionStore.getAuthenticatedSession()
                assertNotNull(beforeClearSession)
                sessionStore.clear()
                assertThrowsMaintenanceInProgress { repo.reconcileColdStartSessions(fixture.businessId) }

                trackSql.set(false)
                assertEquals("Zero SQL should execute during active maintenance", 0, sqlCount.get())
                assertEquals(0, coordinator.activeOperationCount)

                // Release maintenance and restore authenticated state -> operations resume cleanly.
                releaseMaint.complete(Unit)
                maintJob.join()
                assertEquals(DatabaseMaintenancePhase.IDLE, coordinator.maintenanceState.value.phase)

                repo.reconcileColdStartSessions(fixture.businessId)
                assertEquals(UserSessionStatus.LOCKED, repo.getSessionById(activeSessionId)?.status)
                assertTrue(repo.resumeLockedSession(activeSessionId, fixture.businessId, fixture.deviceId, "123456") is SessionActionResult.Active)
                assertEquals(0, coordinator.activeOperationCount)
            } finally {
                trackSql.set(false)
                db.close()
            }
        }
    }

    @Test
    fun `M6_01B_10_draining_phase_waits_for_active_db_operation_and_rejects_new_operations`() = runBlocking {
        withTimeout(10_000L) {
            val coordinator = DatabaseOperationCoordinator(isMainThread = { false })
            val incomingSqlCount = AtomicInteger(0)
            val trackIncomingSql = AtomicBoolean(false)
            val db = createInMemoryDb { sql ->
                if (trackIncomingSql.get() && isSessionRepoSql(sql)) {
                    incomingSqlCount.incrementAndGet()
                }
            }
            try {
                val clock = AtomicLong(1_760_200_000_000L)
                val sessionStore = ProcessAuthSessionStore()
                val fixture = seedBusinessUsersAndDevice(db, clock.get())

                val pauseUtcClock = AtomicBoolean(false)
                val inFlightEntered = CountDownLatch(1)
                val allowInFlightFinish = CountDownLatch(1)

                val repo = UserSessionRepositoryImpl(
                    database = db,
                    sessionStore = sessionStore,
                    databaseOperationCoordinator = coordinator,
                    pinHasher = fastHasher,
                    ioDispatcher = Dispatchers.IO,
                    utcTimeProvider = {
                        val t = clock.addAndGet(1_000L)
                        if (pauseUtcClock.compareAndSet(true, false)) {
                            inFlightEntered.countDown()
                            check(allowInFlightFinish.await(5, TimeUnit.SECONDS)) {
                                "Timed out waiting inside in-flight DB operation"
                            }
                        }
                        t
                    }
                )

                val initialSession = (repo.startSessionAfterSetup(fixture.businessId, fixture.ownerId, fixture.deviceId)
                    as SessionActionResult.Active).session

                pauseUtcClock.set(true)
                val inFlightJob = async(Dispatchers.IO) {
                    repo.recordUserActivity(initialSession.id, fixture.businessId)
                }
                assertTrue(inFlightEntered.await(5, TimeUnit.SECONDS))
                assertEquals(1, coordinator.activeOperationCount)

                val maintenanceAcquired = AtomicBoolean(false)
                val maintenanceCompleted = CompletableDeferred<Unit>()
                val maintJob = launch(start = CoroutineStart.UNDISPATCHED) {
                    coordinator.withMaintenance(timeoutMillis = 5_000L) {
                        maintenanceAcquired.set(true)
                        assertEquals(0, coordinator.activeOperationCount)
                    }
                    maintenanceCompleted.complete(Unit)
                }

                // Drain must wait for the active DB lease; phase is DRAINING and new operations are rejected.
                assertEquals(DatabaseMaintenancePhase.DRAINING, coordinator.maintenanceState.value.phase)
                assertFalse(maintenanceAcquired.get())

                trackIncomingSql.set(true)
                assertThrowsMaintenanceInProgress { repo.getActiveSessionOnDevice(fixture.businessId, fixture.deviceId) }
                assertThrowsMaintenanceInProgress { repo.lockActiveSessionOnDevice(fixture.businessId, fixture.deviceId) }
                assertThrowsMaintenanceInProgress {
                    repo.authenticateAndStartSession(fixture.businessId, fixture.ownerId, fixture.deviceId, "123456")
                }
                trackIncomingSql.set(false)
                assertEquals(0, incomingSqlCount.get())
                assertFalse(maintenanceAcquired.get())

                allowInFlightFinish.countDown()
                inFlightJob.await()

                maintenanceCompleted.await()
                maintJob.join()
                assertTrue(maintenanceAcquired.get())
                assertEquals(DatabaseMaintenancePhase.IDLE, coordinator.maintenanceState.value.phase)
                assertEquals(0, coordinator.activeOperationCount)
            } finally {
                trackIncomingSql.set(false)
                db.close()
            }
        }
    }

    @Test
    fun `M6_01B_10_pin_verification_runs_outside_db_lease_and_maintenance_drains_cleanly_during_verify`() = runBlocking {
        withTimeout(15_000L) {
            val coordinator = DatabaseOperationCoordinator(isMainThread = { false })
            val captureSql = AtomicBoolean(false)
            val inPhaseTwo = AtomicBoolean(false)
            val phaseOneLeaseCounts = Collections.synchronizedList(mutableListOf<Int>())
            val phaseTwoWriteLeaseCounts = Collections.synchronizedList(mutableListOf<Pair<String, Int>>())

            val db = createInMemoryDb { sql ->
                if (captureSql.get() && isSessionRepoSql(sql)) {
                    val active = coordinator.activeOperationCount
                    val upper = sql.uppercase()
                    if (inPhaseTwo.get() && (upper.contains("INSERT") || upper.contains("UPDATE"))) {
                        phaseTwoWriteLeaseCounts.add(sql to active)
                    } else if (!inPhaseTwo.get()) {
                        phaseOneLeaseCounts.add(active)
                    }
                }
            }

            withPbkdf2Hook(coordinator) { hook ->
                try {
                    val clock = AtomicLong(1_760_300_000_000L)
                    val sessionStore = ProcessAuthSessionStore()
                    val fixture = seedBusinessUsersAndDevice(db, clock.get())
                    val repo = UserSessionRepositoryImpl(
                        database = db,
                        sessionStore = sessionStore,
                        databaseOperationCoordinator = coordinator,
                        pinHasher = fastHasher,
                        ioDispatcher = Dispatchers.IO,
                        utcTimeProvider = { clock.addAndGet(1_000L) }
                    )

                    // Wrong PIN never acquires DB lease #2 or activates sessionStore.
                    phaseTwoWriteLeaseCounts.clear()
                    inPhaseTwo.set(true)
                    captureSql.set(true)
                    assertEquals(
                        SessionActionResult.InvalidCredentials,
                        repo.authenticateAndStartSession(fixture.businessId, fixture.ownerId, fixture.deviceId, "000000")
                    )
                    captureSql.set(false)
                    assertEquals(0, phaseTwoWriteLeaseCounts.size)
                    assertNull(sessionStore.getAuthenticatedSession())
                    assertEquals(0, coordinator.activeOperationCount)

                    // 1. authenticateAndStartSession: DB lease #1 -> verifyPin (0 active DB leases) -> maintenance completes -> DB lease #2
                    val authEntered = CountDownLatch(1)
                    val authRelease = CountDownLatch(1)
                    hook.armNext(authEntered, authRelease)
                    phaseOneLeaseCounts.clear()
                    phaseTwoWriteLeaseCounts.clear()
                    inPhaseTwo.set(false)
                    captureSql.set(true)

                    val authJob = async(Dispatchers.IO) {
                        repo.authenticateAndStartSession(fixture.businessId, fixture.ownerId, fixture.deviceId, "123456")
                    }
                    assertTrue(authEntered.await(5, TimeUnit.SECONDS))
                    assertEquals("verifyPin must run with 0 active DB leases", 0, hook.activeLeaseAtVerify.get())
                    assertTrue("DB lease #1 SQL must run with activeCount == 1", phaseOneLeaseCounts.isNotEmpty() && phaseOneLeaseCounts.all { it == 1 })

                    var maintRanDuringAuth = false
                    coordinator.withMaintenance(timeoutMillis = 2_000L) {
                        assertEquals(0, coordinator.activeOperationCount)
                        maintRanDuringAuth = true
                    }
                    assertTrue(maintRanDuringAuth)

                    inPhaseTwo.set(true)
                    authRelease.countDown()
                    val authRes = authJob.await() as SessionActionResult.Active
                    captureSql.set(false)
                    assertTrue("DB lease #2 write SQL must acquire lease", phaseTwoWriteLeaseCounts.isNotEmpty() && phaseTwoWriteLeaseCounts.all { it.second == 1 })
                    assertEquals(fixture.ownerId, sessionStore.getAuthenticatedSession()?.ownerId)
                    assertEquals(0, coordinator.activeOperationCount)

                    // Lock owner session to test resumeLockedSession two-phase flow
                    assertTrue(repo.lockSession(authRes.session.id, fixture.businessId) is SessionActionResult.Locked)

                    // 2. resumeLockedSession: DB lease #1 -> verifyPin (0 active DB leases) -> maintenance completes -> DB lease #2
                    val resumeEntered = CountDownLatch(1)
                    val resumeRelease = CountDownLatch(1)
                    hook.armNext(resumeEntered, resumeRelease)
                    phaseOneLeaseCounts.clear()
                    phaseTwoWriteLeaseCounts.clear()
                    inPhaseTwo.set(false)
                    captureSql.set(true)

                    val resumeJob = async(Dispatchers.IO) {
                        repo.resumeLockedSession(authRes.session.id, fixture.businessId, fixture.deviceId, "123456")
                    }
                    assertTrue(resumeEntered.await(5, TimeUnit.SECONDS))
                    assertEquals("resumeLockedSession verifyPin must run outside DB lease", 0, hook.activeLeaseAtVerify.get())
                    assertTrue("DB lease #1 SQL must run with activeCount == 1", phaseOneLeaseCounts.isNotEmpty() && phaseOneLeaseCounts.all { it == 1 })

                    var maintRanDuringResume = false
                    coordinator.withMaintenance(timeoutMillis = 2_000L) {
                        assertEquals(0, coordinator.activeOperationCount)
                        maintRanDuringResume = true
                    }
                    assertTrue(maintRanDuringResume)

                    inPhaseTwo.set(true)
                    resumeRelease.countDown()
                    val resumeRes = resumeJob.await() as SessionActionResult.Active
                    captureSql.set(false)
                    assertEquals(authRes.session.id, resumeRes.session.id)
                    assertTrue("DB lease #2 write SQL must acquire lease", phaseTwoWriteLeaseCounts.isNotEmpty() && phaseTwoWriteLeaseCounts.all { it.second == 1 })
                    assertEquals(0, coordinator.activeOperationCount)

                    // 3. switchUser: DB lease #1 -> verifyPin (0 active DB leases) -> maintenance completes -> DB lease #2
                    val switchEntered = CountDownLatch(1)
                    val switchRelease = CountDownLatch(1)
                    hook.armNext(switchEntered, switchRelease)
                    phaseOneLeaseCounts.clear()
                    phaseTwoWriteLeaseCounts.clear()
                    inPhaseTwo.set(false)
                    captureSql.set(true)

                    val switchJob = async(Dispatchers.IO) {
                        repo.switchUser(fixture.businessId, fixture.deviceId, fixture.employeeId, "223344")
                    }
                    assertTrue(switchEntered.await(5, TimeUnit.SECONDS))
                    assertEquals("switchUser verifyPin must run outside DB lease", 0, hook.activeLeaseAtVerify.get())
                    assertTrue("DB lease #1 SQL must run with activeCount == 1", phaseOneLeaseCounts.isNotEmpty() && phaseOneLeaseCounts.all { it == 1 })

                    var maintRanDuringSwitch = false
                    coordinator.withMaintenance(timeoutMillis = 2_000L) {
                        assertEquals(0, coordinator.activeOperationCount)
                        maintRanDuringSwitch = true
                    }
                    assertTrue(maintRanDuringSwitch)

                    inPhaseTwo.set(true)
                    switchRelease.countDown()
                    val switchRes = switchJob.await() as SessionActionResult.Active
                    captureSql.set(false)
                    assertEquals(fixture.employeeId, switchRes.user.id)
                    assertEquals(fixture.employeeId, sessionStore.getAuthenticatedSession()?.ownerId)
                    assertTrue("DB lease #2 write SQL must acquire lease", phaseTwoWriteLeaseCounts.isNotEmpty() && phaseTwoWriteLeaseCounts.all { it.second == 1 })
                    assertEquals(0, coordinator.activeOperationCount)
                } finally {
                    captureSql.set(false)
                    db.close()
                }
            }
        }
    }

    @Test
    fun `M6_01B_10_active_maintenance_during_pin_verification_rejects_second_db_lease_without_mutating_store`() = runBlocking {
        withTimeout(15_000L) {
            val coordinator = DatabaseOperationCoordinator(isMainThread = { false })
            val trackWriteSql = AtomicBoolean(false)
            val writeSqlCount = AtomicInteger(0)
            val db = createInMemoryDb { sql ->
                if (trackWriteSql.get() && isSessionRepoSql(sql)) {
                    val upper = sql.uppercase()
                    if (upper.contains("INSERT") || upper.contains("UPDATE") || upper.contains("DELETE")) {
                        writeSqlCount.incrementAndGet()
                    }
                }
            }

            withPbkdf2Hook(coordinator) { hook ->
                try {
                    val clock = AtomicLong(1_760_400_000_000L)
                    val sessionStore = ProcessAuthSessionStore()
                    val fixture = seedBusinessUsersAndDevice(db, clock.get())
                    val repo = UserSessionRepositoryImpl(
                        database = db,
                        sessionStore = sessionStore,
                        databaseOperationCoordinator = coordinator,
                        pinHasher = fastHasher,
                        ioDispatcher = Dispatchers.IO,
                        utcTimeProvider = { clock.addAndGet(1_000L) }
                    )

                    suspend fun verifyRejectsSecondLeaseDuringMaintenance(
                        expectedSessionSnapshotUserId: String?,
                        op: suspend () -> SessionActionResult
                    ) {
                        val entered = CountDownLatch(1)
                        val release = CountDownLatch(1)
                        hook.armNext(entered, release)

                        val job = async(Dispatchers.IO) { runCatching { op() } }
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
                            "Expected DatabaseMaintenanceInProgressException at DB lease #2, got $failure",
                            failure is DatabaseMaintenanceInProgressException
                        )
                        assertEquals(0, writeSqlCount.get())
                        assertEquals(expectedSessionSnapshotUserId, sessionStore.getAuthenticatedSession()?.ownerId)
                        assertEquals(0, coordinator.activeOperationCount)

                        releaseMaint.complete(Unit)
                        maintJob.join()
                    }

                    // 1. authenticateAndStartSession rejected at DB lease #2
                    verifyRejectsSecondLeaseDuringMaintenance(expectedSessionSnapshotUserId = null) {
                        repo.authenticateAndStartSession(fixture.businessId, fixture.ownerId, fixture.deviceId, "123456")
                    }
                    // Subsequent call succeeds -> sessionMutex released cleanly
                    val ownerActive = repo.authenticateAndStartSession(
                        fixture.businessId,
                        fixture.ownerId,
                        fixture.deviceId,
                        "123456"
                    ) as SessionActionResult.Active

                    // 2. resumeLockedSession rejected at DB lease #2
                    assertTrue(repo.lockSession(ownerActive.session.id, fixture.businessId) is SessionActionResult.Locked)
                    verifyRejectsSecondLeaseDuringMaintenance(expectedSessionSnapshotUserId = null) {
                        repo.resumeLockedSession(ownerActive.session.id, fixture.businessId, fixture.deviceId, "123456")
                    }
                    assertTrue(
                        repo.resumeLockedSession(ownerActive.session.id, fixture.businessId, fixture.deviceId, "123456")
                            is SessionActionResult.Active
                    )

                    // 3. switchUser rejected at DB lease #2 (sessionStore stays on owner)
                    verifyRejectsSecondLeaseDuringMaintenance(expectedSessionSnapshotUserId = fixture.ownerId) {
                        repo.switchUser(fixture.businessId, fixture.deviceId, fixture.employeeId, "223344")
                    }
                    assertTrue(
                        repo.switchUser(fixture.businessId, fixture.deviceId, fixture.employeeId, "223344")
                            is SessionActionResult.Active
                    )
                    assertEquals(fixture.employeeId, sessionStore.getAuthenticatedSession()?.ownerId)
                    assertEquals(0, coordinator.activeOperationCount)
                } finally {
                    trackWriteSql.set(false)
                    db.close()
                }
            }
        }
    }

    @Test
    fun `M6_01B_10_second_lease_revalidates_user_and_session_state_changed_during_pin_verification`() = runBlocking {
        withTimeout(15_000L) {
            val coordinator = DatabaseOperationCoordinator(isMainThread = { false })
            val db = createInMemoryDb()
            withPbkdf2Hook(coordinator) { hook ->
                try {
                    val clock = AtomicLong(1_760_500_000_000L)
                    val sessionStore = ProcessAuthSessionStore()
                    val fixture = seedBusinessUsersAndDevice(db, clock.get())
                    val repo = UserSessionRepositoryImpl(
                        database = db,
                        sessionStore = sessionStore,
                        databaseOperationCoordinator = coordinator,
                        pinHasher = fastHasher,
                        ioDispatcher = Dispatchers.IO,
                        utcTimeProvider = { clock.addAndGet(1_000L) }
                    )

                    // A. authenticateAndStartSession detects employee deactivated during PIN verification pause
                    val authEntered = CountDownLatch(1)
                    val authRelease = CountDownLatch(1)
                    hook.armNext(authEntered, authRelease)
                    val authJob = async(Dispatchers.IO) {
                        repo.authenticateAndStartSession(fixture.businessId, fixture.employeeId, fixture.deviceId, "223344")
                    }
                    assertTrue(authEntered.await(5, TimeUnit.SECONDS))
                    db.openHelper.writableDatabase.execSQL(
                        "UPDATE users SET status = '${UserStatus.INACTIVE.name}' WHERE id = '${fixture.employeeId}'"
                    )
                    authRelease.countDown()
                    assertEquals(SessionActionResult.UserInactive, authJob.await())
                    assertNull(sessionStore.getAuthenticatedSession())
                    assertEquals(0, repo.getSessionsForBusiness(fixture.businessId).size)

                    // Re-activate employee and start+lock owner session for B and C
                    db.openHelper.writableDatabase.execSQL(
                        "UPDATE users SET status = '${UserStatus.ACTIVE.name}' WHERE id = '${fixture.employeeId}'"
                    )
                    val ownerSess = repo.startSessionAfterSetup(fixture.businessId, fixture.ownerId, fixture.deviceId)
                        as SessionActionResult.Active
                    assertTrue(repo.lockSession(ownerSess.session.id, fixture.businessId) is SessionActionResult.Locked)

                    // B. resumeLockedSession detects session ENDED during PIN verification pause
                    val resumeEntered = CountDownLatch(1)
                    val resumeRelease = CountDownLatch(1)
                    hook.armNext(resumeEntered, resumeRelease)
                    val resumeJob = async(Dispatchers.IO) {
                        repo.resumeLockedSession(ownerSess.session.id, fixture.businessId, fixture.deviceId, "123456")
                    }
                    assertTrue(resumeEntered.await(5, TimeUnit.SECONDS))
                    db.userSessionDao().endSessionSync(ownerSess.session.id, fixture.businessId, clock.addAndGet(500L))
                    resumeRelease.countDown()
                    assertEquals(SessionActionResult.SessionAlreadyEnded, resumeJob.await())
                    assertNull(sessionStore.getAuthenticatedSession())

                    // C. switchUser detects target employee deactivated during PIN verification pause
                    repo.startSessionAfterSetup(fixture.businessId, fixture.ownerId, fixture.deviceId) as SessionActionResult.Active
                    val switchEntered = CountDownLatch(1)
                    val switchRelease = CountDownLatch(1)
                    hook.armNext(switchEntered, switchRelease)
                    val switchJob = async(Dispatchers.IO) {
                        repo.switchUser(fixture.businessId, fixture.deviceId, fixture.employeeId, "223344")
                    }
                    assertTrue(switchEntered.await(5, TimeUnit.SECONDS))
                    db.openHelper.writableDatabase.execSQL(
                        "UPDATE users SET status = '${UserStatus.INACTIVE.name}' WHERE id = '${fixture.employeeId}'"
                    )
                    switchRelease.countDown()
                    assertEquals(SessionActionResult.UserInactive, switchJob.await())
                    assertEquals(fixture.ownerId, sessionStore.getAuthenticatedSession()?.ownerId)
                    assertEquals(0, coordinator.activeOperationCount)
                } finally {
                    db.close()
                }
            }
        }
    }

    @Test
    fun `M6_01B_10_cancellation_and_mid_tx_rollback_release_all_locks_and_keep_store_consistent`() = runBlocking {
        withTimeout(15_000L) {
            val coordinator = DatabaseOperationCoordinator(isMainThread = { false })
            val db = createInMemoryDb()
            withPbkdf2Hook(coordinator) { hook ->
                try {
                    val clock = AtomicLong(1_760_600_000_000L)
                    val sessionStore = ProcessAuthSessionStore()
                    val fixture = seedBusinessUsersAndDevice(db, clock.get())

                    val throwInTxUuid = AtomicBoolean(false)
                    val pauseClockGate = AtomicBoolean(false)
                    val clockGateEntered = AtomicReference<CountDownLatch?>(null)
                    val clockGateRelease = AtomicReference<CountDownLatch?>(null)

                    val repo = UserSessionRepositoryImpl(
                        database = db,
                        sessionStore = sessionStore,
                        databaseOperationCoordinator = coordinator,
                        pinHasher = fastHasher,
                        ioDispatcher = Dispatchers.IO,
                        utcTimeProvider = {
                            val t = clock.addAndGet(1_000L)
                            if (pauseClockGate.compareAndSet(true, false)) {
                                clockGateEntered.get()?.countDown()
                                check(clockGateRelease.get()!!.await(5, TimeUnit.SECONDS)) {
                                    "Timed out inside utcTimeProvider"
                                }
                            }
                            t
                        },
                        uuidGenerator = {
                            if (throwInTxUuid.get() && db.inTransaction()) {
                                throw IllegalStateException("Simulated mid-tx audit UUID failure")
                            }
                            UUID.randomUUID().toString()
                        }
                    )

                    // 1. Pre-IO cancellation while sessionMutex is held
                    val authEntered = CountDownLatch(1)
                    val authRelease = CountDownLatch(1)
                    hook.armNext(authEntered, authRelease)
                    val holderJob = async(Dispatchers.IO) {
                        repo.authenticateAndStartSession(fixture.businessId, fixture.ownerId, fixture.deviceId, "123456")
                    }
                    assertTrue(authEntered.await(5, TimeUnit.SECONDS))

                    val waitingEnter = CountDownLatch(1)
                    val waitingJob = launch(
                        object : CoroutineDispatcher() {
                            override fun dispatch(context: CoroutineContext, block: Runnable) {
                                waitingEnter.countDown()
                                Dispatchers.IO.dispatch(context, block)
                            }
                        }
                    ) {
                        repo.lockActiveSessionOnDevice(fixture.businessId, fixture.deviceId)
                    }
                    assertTrue(waitingEnter.await(5, TimeUnit.SECONDS))
                    waitingJob.cancel()
                    authRelease.countDown()
                    val heldResult = holderJob.await() as SessionActionResult.Active
                    waitingJob.join()
                    assertTrue(waitingJob.isCancelled)
                    assertEquals(0, coordinator.activeOperationCount)
                    assertEquals(fixture.ownerId, sessionStore.getAuthenticatedSession()?.ownerId)

                    // 2. Cancellation inside verifyPinOutsideTransaction: releases sessionMutex, 0 DB lease #2, store unchanged
                    val cancelAuthEntered = CountDownLatch(1)
                    val cancelAuthRelease = CountDownLatch(1)
                    hook.armNext(cancelAuthEntered, cancelAuthRelease)
                    val cancelledSwitchJob = launch(Dispatchers.IO) {
                        repo.switchUser(fixture.businessId, fixture.deviceId, fixture.employeeId, "223344")
                    }
                    assertTrue(cancelAuthEntered.await(5, TimeUnit.SECONDS))
                    cancelledSwitchJob.cancel()
                    cancelAuthRelease.countDown()
                    cancelledSwitchJob.join()
                    assertTrue(cancelledSwitchJob.isCancelled)
                    assertEquals(0, coordinator.activeOperationCount)
                    assertEquals(fixture.ownerId, sessionStore.getAuthenticatedSession()?.ownerId)
                    assertEquals(1, repo.getSessionsForBusiness(fixture.businessId).size)

                    // 3. Cancellation inside commit clock before DB tx: rethrows cleanly & releases DB lease + sessionMutex
                    val gateEntered = CountDownLatch(1)
                    val gateRelease = CountDownLatch(1)
                    clockGateEntered.set(gateEntered)
                    clockGateRelease.set(gateRelease)
                    pauseClockGate.set(true)
                    val cancelLockJob = launch(Dispatchers.IO) {
                        repo.lockSession(heldResult.session.id, fixture.businessId)
                    }
                    assertTrue(gateEntered.await(5, TimeUnit.SECONDS))
                    assertEquals(1, coordinator.activeOperationCount)
                    cancelLockJob.cancel()
                    gateRelease.countDown()
                    cancelLockJob.join()
                    assertTrue(cancelLockJob.isCancelled)
                    assertEquals(0, coordinator.activeOperationCount)
                    assertEquals(UserSessionStatus.ACTIVE, repo.getSessionById(heldResult.session.id)?.status)

                    // 4. Mid-transaction rollback atomicity: audit UUID failure rolls back DB writes & skips ProcessAuthSessionStore onCommit
                    val sessionsBeforeSwitch = repo.getSessionsForBusiness(fixture.businessId)
                    val logsBeforeSwitch = db.auditLogDao().getByBusinessId(fixture.businessId, limit = 50).size
                    throwInTxUuid.set(true)

                    // 4a. switchUser fails mid-tx -> owner session remains ACTIVE in Room & in ProcessAuthSessionStore, no new session or audit
                    val switchErr = repo.switchUser(fixture.businessId, fixture.deviceId, fixture.employeeId, "223344")
                    assertTrue(switchErr is SessionActionResult.DatabaseError)
                    assertEquals(UserSessionStatus.ACTIVE, repo.getSessionById(heldResult.session.id)?.status)
                    assertEquals(sessionsBeforeSwitch.size, repo.getSessionsForBusiness(fixture.businessId).size)
                    assertEquals(logsBeforeSwitch, db.auditLogDao().getByBusinessId(fixture.businessId, limit = 50).size)
                    assertEquals(fixture.ownerId, sessionStore.getAuthenticatedSession()?.ownerId)

                    // 4b. logoutSession fails mid-tx -> session remains ACTIVE in Room & ProcessAuthSessionStore NOT cleared
                    val logoutErr = repo.logoutSession(heldResult.session.id, fixture.businessId)
                    assertTrue(logoutErr is SessionActionResult.DatabaseError)
                    assertEquals(UserSessionStatus.ACTIVE, repo.getSessionById(heldResult.session.id)?.status)
                    assertEquals(logsBeforeSwitch, db.auditLogDao().getByBusinessId(fixture.businessId, limit = 50).size)
                    assertEquals(fixture.ownerId, sessionStore.getAuthenticatedSession()?.ownerId)

                    throwInTxUuid.set(false)
                    // Normal follow-up succeeds proving sessionMutex & DB lease were released cleanly after rollbacks
                    assertTrue(repo.logoutSession(heldResult.session.id, fixture.businessId) is SessionActionResult.Ended)
                    assertNull(sessionStore.getAuthenticatedSession())
                    assertEquals(0, coordinator.activeOperationCount)
                } finally {
                    db.close()
                }
            }
        }
    }

    private data class SeededFixture(
        val businessId: String,
        val ownerId: String,
        val employeeId: String,
        val deviceId: String
    )

    private suspend fun seedBusinessUsersAndDevice(
        db: AppDatabase,
        now: Long
    ): SeededFixture {
        val businessId = "biz-${UUID.randomUUID()}"
        val ownerId = "owner-${UUID.randomUUID()}"
        val employeeId = "emp-${UUID.randomUUID()}"
        val deviceId = "dev-${UUID.randomUUID()}"

        val ownerHash = fastHasher.hashPin("123456")
        val empHash = fastHasher.hashPin("223344")

        db.withTransaction {
            db.businessDao().insert(
                BusinessEntity(
                    id = businessId,
                    centralBusinessId = null,
                    businessName = "Zamira Wash",
                    ownerName = "Pemilik",
                    ownerPhone = "081234567890",
                    businessAddress = "Jl. Melati No. 1",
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
                    lastLoginAt = null,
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
                    lastLoginAt = null,
                    mustChangePin = 0
                )
            )
            db.registeredDeviceDao().insertSync(
                RegisteredDeviceEntity(
                    id = deviceId,
                    businessId = businessId,
                    deviceName = "POS Utama",
                    deviceType = DeviceType.TABLET.name,
                    appInstallationId = UUID.randomUUID().toString(),
                    isPrimary = 1,
                    status = DeviceStatus.ACTIVE.name,
                    registeredAt = now,
                    lastSeenAt = now
                )
            )
        }
        return SeededFixture(
            businessId = businessId,
            ownerId = ownerId,
            employeeId = employeeId,
            deviceId = deviceId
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

    private fun isSessionRepoSql(sqlQuery: String): Boolean {
        val normalized = sqlQuery.trim().uppercase()
        return normalized.contains("USER_SESSIONS") ||
            normalized.contains("USERS") ||
            normalized.contains("BUSINESSES") ||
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

    private class Pbkdf2PauseHook(
        val coordinator: DatabaseOperationCoordinator
    ) {
        val armed = AtomicBoolean(false)
        val entered = AtomicReference<CountDownLatch?>(null)
        val release = AtomicReference<CountDownLatch?>(null)
        val activeLeaseAtVerify = AtomicInteger(-1)

        fun armNext(enteredLatch: CountDownLatch, releaseLatch: CountDownLatch) {
            activeLeaseAtVerify.set(-1)
            entered.set(enteredLatch)
            release.set(releaseLatch)
            armed.set(true)
        }
    }

    private suspend fun withPbkdf2Hook(
        coordinator: DatabaseOperationCoordinator,
        block: suspend (Pbkdf2PauseHook) -> Unit
    ) {
        val delegateProvider = SecretKeyFactory.getInstance(PinHasher.JCA_ALGORITHM).provider
        val hook = Pbkdf2PauseHook(coordinator)
        val providerName = "TestPbkdf2PauseProvider_${UUID.randomUUID()}"
        val provider = object : Provider(providerName, 1.0, "Deterministic PBKDF2 verify hook for testing") {
            init {
                putService(
                    object : Service(
                        this,
                        "SecretKeyFactory",
                        PinHasher.JCA_ALGORITHM,
                        PausedSecretKeyFactorySpi::class.java.name,
                        null,
                        null
                    ) {
                        override fun newInstance(constructorParameter: Any?): Any {
                            return PausedSecretKeyFactorySpi(delegateProvider, hook)
                        }
                    }
                )
            }
        }
        Security.insertProviderAt(provider, 1)
        try {
            block(hook)
        } finally {
            Security.removeProvider(providerName)
        }
    }

    private class PausedSecretKeyFactorySpi(
        private val delegateProvider: Provider,
        private val hook: Pbkdf2PauseHook
    ) : SecretKeyFactorySpi() {
        private val delegate = SecretKeyFactory.getInstance(PinHasher.JCA_ALGORITHM, delegateProvider)

        override fun engineGenerateSecret(keySpec: KeySpec): SecretKey {
            if (hook.armed.compareAndSet(true, false)) {
                hook.activeLeaseAtVerify.set(hook.coordinator.activeOperationCount)
                hook.entered.get()?.countDown()
                check(hook.release.get()!!.await(5, TimeUnit.SECONDS)) {
                    "Timed out waiting inside PBKDF2 verify gate"
                }
            }
            return delegate.generateSecret(keySpec)
        }

        override fun engineGetKeySpec(key: SecretKey, keySpec: Class<*>): KeySpec {
            return delegate.getKeySpec(key, keySpec)
        }

        override fun engineTranslateKey(key: SecretKey): SecretKey {
            return delegate.translateKey(key)
        }
    }
}
