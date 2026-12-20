package com.nizamkhadijah.laundrymanagement.data.repository

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.nizamkhadijah.laundrymanagement.ZamiraWashApplication
import com.nizamkhadijah.laundrymanagement.data.local.database.AppDatabase
import com.nizamkhadijah.laundrymanagement.data.local.database.DatabaseMaintenanceInProgressException
import com.nizamkhadijah.laundrymanagement.data.local.database.DatabaseMaintenancePhase
import com.nizamkhadijah.laundrymanagement.data.local.database.DatabaseOperationCoordinator
import com.nizamkhadijah.laundrymanagement.data.local.entity.AuditLogEntity
import com.nizamkhadijah.laundrymanagement.data.local.entity.BusinessEntity
import com.nizamkhadijah.laundrymanagement.data.local.entity.RegisteredDeviceEntity
import com.nizamkhadijah.laundrymanagement.data.local.entity.UserEntity
import com.nizamkhadijah.laundrymanagement.data.local.entity.UserSessionEntity
import com.nizamkhadijah.laundrymanagement.domain.model.AuditAction
import com.nizamkhadijah.laundrymanagement.domain.model.AuditActorType
import com.nizamkhadijah.laundrymanagement.domain.model.AuditEntityType
import com.nizamkhadijah.laundrymanagement.domain.model.AuditLogQueryResult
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
import java.util.concurrent.atomic.AtomicReference
import kotlin.coroutines.CoroutineContext
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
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
class AuditLogRepositoryCoordinatorTest {

    private lateinit var context: Context

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
    }

    @Test
    fun `M6_01B_04_constructor_requires_explicit_databaseOperationCoordinator_without_default`() {
        val nonSyntheticConstructors = AuditLogRepositoryImpl::class.java.declaredConstructors
            .filterNot { it.isSynthetic }
        assertTrue(
            "Expected exactly one non-synthetic constructor on AuditLogRepositoryImpl",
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
            val defaultBridge = AuditLogRepositoryImpl::class.java.declaredConstructors
                .singleOrNull { it.isSynthetic }
            assertNotNull(defaultBridge)
            val args = arrayOfNulls<Any>(defaultBridge!!.parameterTypes.size)
            args[0] = db
            args[1] = ProcessAuthSessionStore()
            // Bit 2 is defaulted ioDispatcher; bit 3 (coordinator) has no default.
            args[defaultBridge.parameterTypes.size - 2] = 0b0100 or (1 shl 3)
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
    fun `M6_01B_04_appContainer_injects_singleton_coordinator_into_auditLogRepository`() = runBlocking {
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
                    container.auditLogRepository.getAuditLogsForCurrentBusiness("biz-singleton-check")
                }
                assertThrowsMaintenanceInProgress {
                    container.auditLogRepository.getAuditLogsForEntity("biz-singleton-check", AuditEntityType.USER, "u-1")
                }
                assertThrowsMaintenanceInProgress {
                    container.auditLogRepository.getAuditLogsForActor("biz-singleton-check", "owner-singleton-check")
                }
                assertEquals(0, container.processAuthSessionStore.activeMutationLeaseCount())

                // Same singleton gate also controls previously integrated repositories.
                assertThrowsMaintenanceInProgress {
                    container.businessRepository.hasPrimaryBusiness()
                }
                assertThrowsMaintenanceInProgress {
                    container.deviceRepository.getPrimaryActiveDevice("biz-singleton-check")
                }
                assertThrowsMaintenanceInProgress {
                    container.onboardingProgressRepository.getProgress()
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
    fun `M6_01B_04_all_three_operations_acquire_single_db_lease_and_release_both_leases_on_success`() = runBlocking {
        val coordinator = DatabaseOperationCoordinator(isMainThread = { false })
        val captureEnabled = AtomicBoolean(false)
        val observedLeaseCounts = Collections.synchronizedList(mutableListOf<Pair<String, Int>>())

        val db = createInMemoryDb { sqlQuery ->
            if (captureEnabled.get() && isAuditRepoSql(sqlQuery)) {
                observedLeaseCounts.add(sqlQuery to coordinator.activeOperationCount)
            }
        }
        try {
            val sessionStore = ProcessAuthSessionStore()
            val fixture = seedActiveFixture(db, sessionStore)
            insertAuditLog(
                db = db,
                businessId = fixture.businessId,
                actorUserId = fixture.ownerId,
                entityType = AuditEntityType.USER,
                entityId = fixture.ownerId,
                createdAt = 1_735_689_700_000L
            )

            val repo = AuditLogRepositoryImpl(
                database = db,
                sessionStore = sessionStore,
                ioDispatcher = Dispatchers.IO,
                databaseOperationCoordinator = coordinator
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

            // 1. getAuditLogsForCurrentBusiness
            observedLeaseCounts.clear()
            captureEnabled.set(true)
            val byBiz = repo.getAuditLogsForCurrentBusiness(fixture.businessId)
            captureEnabled.set(false)
            assertTrue(byBiz is AuditLogQueryResult.Success && byBiz.logs.size == 1)
            assertSingleLeaseRecorded("getAuditLogsForCurrentBusiness")

            // 2. getAuditLogsForEntity
            observedLeaseCounts.clear()
            captureEnabled.set(true)
            val byEntity = repo.getAuditLogsForEntity(fixture.businessId, AuditEntityType.USER, fixture.ownerId)
            captureEnabled.set(false)
            assertTrue(byEntity is AuditLogQueryResult.Success && byEntity.logs.size == 1)
            assertSingleLeaseRecorded("getAuditLogsForEntity")

            // 3. getAuditLogsForActor
            observedLeaseCounts.clear()
            captureEnabled.set(true)
            val byActor = repo.getAuditLogsForActor(fixture.businessId, fixture.ownerId)
            captureEnabled.set(false)
            assertTrue(byActor is AuditLogQueryResult.Success && byActor.logs.size == 1)
            assertSingleLeaseRecorded("getAuditLogsForActor")

            assertEquals(DatabaseMaintenancePhase.IDLE, coordinator.maintenanceState.value.phase)
        } finally {
            captureEnabled.set(false)
            db.close()
        }
    }

    @Test
    fun `M6_01B_04_active_maintenance_rejects_all_three_operations_without_sql_or_leaked_leases`() = runBlocking {
        withTimeout(10_000L) {
            val coordinator = DatabaseOperationCoordinator(isMainThread = { false })
            val sqlCount = AtomicInteger(0)
            val trackingActive = AtomicBoolean(false)

            val db = createInMemoryDb { sqlQuery ->
                if (trackingActive.get() && isAuditRepoSql(sqlQuery)) {
                    sqlCount.incrementAndGet()
                }
            }
            try {
                val sessionStore = ProcessAuthSessionStore()
                val fixture = seedActiveFixture(db, sessionStore)
                insertAuditLog(
                    db = db,
                    businessId = fixture.businessId,
                    actorUserId = fixture.ownerId,
                    entityType = AuditEntityType.USER,
                    entityId = fixture.ownerId,
                    createdAt = 1_735_689_700_000L
                )

                val repo = AuditLogRepositoryImpl(
                    database = db,
                    sessionStore = sessionStore,
                    ioDispatcher = Dispatchers.IO,
                    databaseOperationCoordinator = coordinator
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
                trackingActive.set(true)

                // Invalid inputs still return InvalidInput without acquiring lease or hitting SQL.
                assertEquals(AuditLogQueryResult.InvalidInput, repo.getAuditLogsForCurrentBusiness("  "))
                assertEquals(AuditLogQueryResult.InvalidInput, repo.getAuditLogsForCurrentBusiness(fixture.businessId, limit = 0))
                assertEquals(AuditLogQueryResult.InvalidInput, repo.getAuditLogsForEntity(fixture.businessId, " ", fixture.ownerId))
                assertEquals(AuditLogQueryResult.InvalidInput, repo.getAuditLogsForActor(fixture.businessId, " "))

                assertThrowsMaintenanceInProgress {
                    repo.getAuditLogsForCurrentBusiness(fixture.businessId)
                }
                assertEquals(0, sessionStore.activeMutationLeaseCount())
                assertThrowsMaintenanceInProgress {
                    repo.getAuditLogsForEntity(fixture.businessId, AuditEntityType.USER, fixture.ownerId)
                }
                assertEquals(0, sessionStore.activeMutationLeaseCount())
                assertThrowsMaintenanceInProgress {
                    repo.getAuditLogsForActor(fixture.businessId, fixture.ownerId)
                }
                assertEquals(0, sessionStore.activeMutationLeaseCount())
                assertEquals("Expected zero SQL queries while maintenance is active", 0, sqlCount.get())

                trackingActive.set(false)
                releaseMaint.complete(Unit)
                maintJob.join()
                assertEquals(DatabaseMaintenancePhase.IDLE, coordinator.maintenanceState.value.phase)

                // After maintenance ends, queries resume normally.
                assertTrue(repo.getAuditLogsForCurrentBusiness(fixture.businessId) is AuditLogQueryResult.Success)
                assertTrue(
                    repo.getAuditLogsForEntity(fixture.businessId, AuditEntityType.USER, fixture.ownerId)
                        is AuditLogQueryResult.Success
                )
                assertTrue(repo.getAuditLogsForActor(fixture.businessId, fixture.ownerId) is AuditLogQueryResult.Success)
                assertEquals(0, coordinator.activeOperationCount)
                assertEquals(0, sessionStore.activeMutationLeaseCount())
            } finally {
                trackingActive.set(false)
                db.close()
            }
        }
    }

    @Test
    fun `M6_01B_04_maintenance_waits_for_active_audit_query_and_rejects_new_queries_while_draining`() = runBlocking {
        withTimeout(10_000L) {
            val coordinator = DatabaseOperationCoordinator(isMainThread = { false })
            val pauseNextAuditSelect = AtomicBoolean(false)
            val selectEntered = CountDownLatch(1)
            val allowSelectFinish = CountDownLatch(1)

            val db = createInMemoryDb { sqlQuery ->
                val upper = sqlQuery.uppercase()
                if (pauseNextAuditSelect.get() && upper.contains("SELECT") && upper.contains("AUDIT_LOGS")) {
                    pauseNextAuditSelect.set(false)
                    selectEntered.countDown()
                    check(allowSelectFinish.await(5, TimeUnit.SECONDS)) { "Timed out waiting for audit SELECT gate" }
                }
            }
            try {
                val sessionStore = ProcessAuthSessionStore()
                val fixture = seedActiveFixture(db, sessionStore)
                insertAuditLog(
                    db = db,
                    businessId = fixture.businessId,
                    actorUserId = fixture.ownerId,
                    entityType = AuditEntityType.USER,
                    entityId = fixture.ownerId,
                    createdAt = 1_735_689_700_000L
                )

                val repo = AuditLogRepositoryImpl(
                    database = db,
                    sessionStore = sessionStore,
                    ioDispatcher = Dispatchers.IO,
                    databaseOperationCoordinator = coordinator
                )

                pauseNextAuditSelect.set(true)
                val activeQueryDeferred = async(Dispatchers.IO) {
                    repo.getAuditLogsForCurrentBusiness(fixture.businessId)
                }
                assertTrue(selectEntered.await(5, TimeUnit.SECONDS))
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

                // New queries are rejected immediately while draining.
                assertThrowsMaintenanceInProgress { repo.getAuditLogsForCurrentBusiness(fixture.businessId) }
                assertThrowsMaintenanceInProgress {
                    repo.getAuditLogsForEntity(fixture.businessId, AuditEntityType.USER, fixture.ownerId)
                }
                assertThrowsMaintenanceInProgress { repo.getAuditLogsForActor(fixture.businessId, fixture.ownerId) }
                assertEquals(1, sessionStore.activeMutationLeaseCount())

                allowSelectFinish.countDown()
                val activeResult = activeQueryDeferred.await()
                assertTrue(activeResult is AuditLogQueryResult.Success && activeResult.logs.size == 1)

                maintEntered.await()
                maintJob.join()
                assertEquals(DatabaseMaintenancePhase.IDLE, coordinator.maintenanceState.value.phase)
                assertEquals(0, coordinator.activeOperationCount)
                assertEquals(0, sessionStore.activeMutationLeaseCount())
            } finally {
                allowSelectFinish.countDown()
                db.close()
            }
        }
    }

    @Test
    fun `M6_01B_04_exceptions_and_cancellation_release_db_and_session_leases`() = runBlocking {
        withTimeout(10_000L) {
            // 1. Database exceptions on closed DB map to DatabaseError and release both leases.
            val closedDb = createInMemoryDb()
            closedDb.close()
            val closedSessionStore = ProcessAuthSessionStore()
            closedSessionStore.markAuthenticated(
                businessId = "biz-closed",
                userId = "owner-closed",
                role = UserRole.OWNER
            )
            val closedCoordinator = DatabaseOperationCoordinator(isMainThread = { false })
            val closedRepo = AuditLogRepositoryImpl(
                database = closedDb,
                sessionStore = closedSessionStore,
                ioDispatcher = Dispatchers.IO,
                databaseOperationCoordinator = closedCoordinator
            )

            assertTrue(closedRepo.getAuditLogsForCurrentBusiness("biz-closed") is AuditLogQueryResult.DatabaseError)
            assertEquals(0, closedCoordinator.activeOperationCount)
            assertEquals(0, closedSessionStore.activeMutationLeaseCount())
            assertTrue(
                closedRepo.getAuditLogsForEntity("biz-closed", AuditEntityType.USER, "owner-closed")
                    is AuditLogQueryResult.DatabaseError
            )
            assertEquals(0, closedCoordinator.activeOperationCount)
            assertEquals(0, closedSessionStore.activeMutationLeaseCount())
            assertTrue(
                closedRepo.getAuditLogsForActor("biz-closed", "owner-closed")
                    is AuditLogQueryResult.DatabaseError
            )
            assertEquals(0, closedCoordinator.activeOperationCount)
            assertEquals(0, closedSessionStore.activeMutationLeaseCount())

            var closedMaintOk = false
            closedCoordinator.withMaintenance(timeoutMillis = 2_000L) { closedMaintOk = true }
            assertTrue(closedMaintOk)

            // 2. Cancellation before ioDispatcher dispatch releases session lease and never acquires DB lease.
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
                val cancelRepo = AuditLogRepositoryImpl(
                    database = cancelDb,
                    sessionStore = cancelSessionStore,
                    ioDispatcher = pausedDispatcher,
                    databaseOperationCoordinator = cancelCoordinator
                )
                val cancelledJob = launch(start = CoroutineStart.UNDISPATCHED) {
                    cancelRepo.getAuditLogsForCurrentBusiness("biz-cancel")
                }
                dispatchEntered.await()
                assertEquals(1, cancelSessionStore.activeMutationLeaseCount())
                assertEquals(0, cancelCoordinator.activeOperationCount)

                cancelledJob.cancel()
                pendingDispatch.get()?.run()
                cancelledJob.join()
                assertTrue(cancelledJob.isCancelled)
                assertEquals(0, cancelSessionStore.activeMutationLeaseCount())
                assertEquals(0, cancelCoordinator.activeOperationCount)
            } finally {
                cancelDb.close()
            }

            // 3. Cancellation while holding the DB lease during an active audit SELECT unblocks draining maintenance.
            val cancelInQueryCoordinator = DatabaseOperationCoordinator(isMainThread = { false })
            val pauseCancelSelect = AtomicBoolean(false)
            val cancelSelectEntered = CountDownLatch(1)
            val allowCancelSelectFinish = CountDownLatch(1)
            val activeOpJobRef = AtomicReference<Job?>(null)

            val cancelQueryDb = createInMemoryDb { sqlQuery ->
                val upper = sqlQuery.uppercase()
                if (pauseCancelSelect.get() && upper.contains("SELECT") && upper.contains("AUDIT_LOGS")) {
                    pauseCancelSelect.set(false)
                    cancelSelectEntered.countDown()
                    check(allowCancelSelectFinish.await(5, TimeUnit.SECONDS)) { "Timed out waiting for cancel SELECT gate" }
                }
            }
            try {
                val sessionStore = ProcessAuthSessionStore()
                val fixture = seedActiveFixture(cancelQueryDb, sessionStore)
                insertAuditLog(
                    db = cancelQueryDb,
                    businessId = fixture.businessId,
                    actorUserId = fixture.ownerId,
                    entityType = AuditEntityType.USER,
                    entityId = fixture.ownerId,
                    createdAt = 1_735_689_700_000L
                )
                val repo = AuditLogRepositoryImpl(
                    database = cancelQueryDb,
                    sessionStore = sessionStore,
                    ioDispatcher = Dispatchers.IO,
                    databaseOperationCoordinator = cancelInQueryCoordinator
                )

                pauseCancelSelect.set(true)
                val opJob = launch(Dispatchers.IO) {
                    repo.getAuditLogsForCurrentBusiness(fixture.businessId)
                }
                activeOpJobRef.set(opJob)
                assertTrue(cancelSelectEntered.await(5, TimeUnit.SECONDS))
                assertEquals(1, cancelInQueryCoordinator.activeOperationCount)
                assertEquals(1, sessionStore.activeMutationLeaseCount())

                val maintEntered = CompletableDeferred<Unit>()
                val maintJob = launch(start = CoroutineStart.UNDISPATCHED) {
                    cancelInQueryCoordinator.withMaintenance(timeoutMillis = 5_000L) {
                        assertEquals(0, cancelInQueryCoordinator.activeOperationCount)
                        maintEntered.complete(Unit)
                    }
                }
                assertEquals(DatabaseMaintenancePhase.DRAINING, cancelInQueryCoordinator.maintenanceState.value.phase)

                opJob.cancel(CancellationException("simulated-cancel-in-audit-query"))
                allowCancelSelectFinish.countDown()
                opJob.join()
                assertTrue(activeOpJobRef.get()!!.isCancelled)
                assertEquals(0, cancelInQueryCoordinator.activeOperationCount)
                assertEquals(0, sessionStore.activeMutationLeaseCount())

                maintEntered.await()
                maintJob.join()
                assertEquals(DatabaseMaintenancePhase.IDLE, cancelInQueryCoordinator.maintenanceState.value.phase)
            } finally {
                allowCancelSelectFinish.countDown()
                cancelQueryDb.close()
            }
        }
    }

    @Test
    fun `M6_01B_04_security_validations_and_max_limit_500_are_preserved`() = runBlocking {
        val db = createInMemoryDb()
        try {
            val sessionStore = ProcessAuthSessionStore()
            val coordinator = DatabaseOperationCoordinator(isMainThread = { false })
            val fixture = seedActiveFixture(db, sessionStore)
            val repo = AuditLogRepositoryImpl(
                database = db,
                sessionStore = sessionStore,
                ioDispatcher = Dispatchers.IO,
                databaseOperationCoordinator = coordinator
            )

            // 1. Insert 505 audit logs and verify all 3 methods enforce MAX_QUERY_LIMIT = 500.
            db.openHelper.writableDatabase.beginTransaction()
            try {
                repeat(505) { index ->
                    insertAuditLog(
                        db = db,
                        businessId = fixture.businessId,
                        actorUserId = fixture.ownerId,
                        entityType = AuditEntityType.USER,
                        entityId = fixture.ownerId,
                        createdAt = 1_735_689_700_000L + index
                    )
                }
                db.openHelper.writableDatabase.setTransactionSuccessful()
            } finally {
                db.openHelper.writableDatabase.endTransaction()
            }

            val allBiz = repo.getAuditLogsForCurrentBusiness(fixture.businessId, limit = 1000)
            assertEquals(500, (allBiz as AuditLogQueryResult.Success).logs.size)
            val allEntity = repo.getAuditLogsForEntity(fixture.businessId, AuditEntityType.USER, fixture.ownerId, limit = 1000)
            assertEquals(500, (allEntity as AuditLogQueryResult.Success).logs.size)
            val allActor = repo.getAuditLogsForActor(fixture.businessId, fixture.ownerId, limit = 1000)
            assertEquals(500, (allActor as AuditLogQueryResult.Success).logs.size)

            // 2. Tenant mismatch.
            assertEquals(
                AuditLogQueryResult.TenantMismatch,
                repo.getAuditLogsForCurrentBusiness("other-business-id")
            )

            // 3. Invalid inputs.
            assertEquals(AuditLogQueryResult.InvalidInput, repo.getAuditLogsForCurrentBusiness(" "))
            assertEquals(AuditLogQueryResult.InvalidInput, repo.getAuditLogsForCurrentBusiness(fixture.businessId, limit = -1))
            assertEquals(AuditLogQueryResult.InvalidInput, repo.getAuditLogsForEntity(fixture.businessId, AuditEntityType.USER, ""))
            assertEquals(AuditLogQueryResult.InvalidInput, repo.getAuditLogsForActor(fixture.businessId, ""))

            // 4. Bound userSessionId must remain ACTIVE.
            sessionStore.markAuthenticated(
                businessId = fixture.businessId,
                userId = fixture.ownerId,
                role = UserRole.OWNER,
                userSessionId = fixture.sessionId,
                deviceId = fixture.deviceId
            )
            assertTrue(repo.getAuditLogsForCurrentBusiness(fixture.businessId) is AuditLogQueryResult.Success)

            db.openHelper.writableDatabase.execSQL(
                "UPDATE user_sessions SET status = '${UserSessionStatus.LOCKED.name}', locked_at = 1735689800000 WHERE id = ?",
                arrayOf(fixture.sessionId)
            )
            assertEquals(
                AuditLogQueryResult.InvalidSession,
                repo.getAuditLogsForCurrentBusiness(fixture.businessId)
            )

            // 5. Actor must be ACTIVE OWNER.
            db.openHelper.writableDatabase.execSQL(
                "UPDATE user_sessions SET status = '${UserSessionStatus.ACTIVE.name}', locked_at = NULL WHERE id = ?",
                arrayOf(fixture.sessionId)
            )
            val employeeId = UUID.randomUUID().toString()
            db.userDao().insert(
                UserEntity(
                    id = employeeId,
                    businessId = fixture.businessId,
                    displayName = "Kasir",
                    phone = null,
                    pinHash = "hash",
                    pinSalt = "salt",
                    role = UserRole.EMPLOYEE.name,
                    status = UserStatus.ACTIVE.name,
                    createdAt = 1_735_689_500_000L,
                    lastLoginAt = null,
                    mustChangePin = 0
                )
            )
            sessionStore.markAuthenticated(
                businessId = fixture.businessId,
                userId = employeeId,
                role = UserRole.EMPLOYEE
            )
            assertEquals(
                AuditLogQueryResult.ActorNotActiveOwner,
                repo.getAuditLogsForCurrentBusiness(fixture.businessId)
            )

            // 6. Business must remain ACTIVE.
            sessionStore.markAuthenticated(
                businessId = fixture.businessId,
                userId = fixture.ownerId,
                role = UserRole.OWNER
            )
            db.openHelper.writableDatabase.execSQL(
                "UPDATE businesses SET business_status = '${BusinessStatus.SUSPENDED.name}' WHERE id = ?",
                arrayOf(fixture.businessId)
            )
            assertEquals(
                AuditLogQueryResult.InvalidSession,
                repo.getAuditLogsForCurrentBusiness(fixture.businessId)
            )

            // 7. Cleared session returns UnauthenticatedSession without touching DB lease.
            sessionStore.clear()
            assertEquals(
                AuditLogQueryResult.UnauthenticatedSession,
                repo.getAuditLogsForCurrentBusiness(fixture.businessId)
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
        val deviceId: String,
        val sessionId: String
    )

    private suspend fun seedActiveFixture(
        db: AppDatabase,
        sessionStore: ProcessAuthSessionStore
    ): SeededFixture {
        val businessId = UUID.randomUUID().toString()
        val ownerId = UUID.randomUUID().toString()
        val deviceId = UUID.randomUUID().toString()
        val sessionId = UUID.randomUUID().toString()
        val now = 1_735_689_500_000L

        db.businessDao().insert(
            BusinessEntity(
                id = businessId,
                centralBusinessId = null,
                businessName = "Zamira Wash",
                ownerName = "Nizam",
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
                displayName = "Nizam",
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
        db.registeredDeviceDao().insertSync(
            RegisteredDeviceEntity(
                id = deviceId,
                businessId = businessId,
                deviceName = "POS Utama",
                deviceType = DeviceType.PHONE.name,
                appInstallationId = UUID.randomUUID().toString(),
                centralDeviceId = null,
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
                userId = ownerId,
                deviceId = deviceId,
                startedAt = now,
                lastActivityAt = now,
                lockedAt = null,
                endedAt = null,
                status = UserSessionStatus.ACTIVE.name
            )
        )
        sessionStore.markAuthenticated(
            businessId = businessId,
            userId = ownerId,
            role = UserRole.OWNER,
            userSessionId = sessionId,
            deviceId = deviceId
        )
        return SeededFixture(businessId, ownerId, deviceId, sessionId)
    }

    private fun insertAuditLog(
        db: AppDatabase,
        businessId: String,
        actorUserId: String,
        entityType: String,
        entityId: String,
        createdAt: Long
    ) {
        db.auditLogDao().insertSync(
            AuditLogEntity(
                id = UUID.randomUUID().toString(),
                businessId = businessId,
                actorUserId = actorUserId,
                actorType = AuditActorType.USER.name,
                action = AuditAction.EMPLOYEE_CREATED,
                entityType = entityType,
                entityId = entityId,
                beforeData = null,
                afterData = """{"status":"ACTIVE"}""",
                reason = null,
                deviceId = null,
                correlationId = null,
                createdAt = createdAt
            )
        )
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

    private fun isAuditRepoSql(sqlQuery: String): Boolean {
        val upper = sqlQuery.uppercase()
        return upper.contains("AUDIT_LOGS") ||
            upper.contains("BUSINESSES") ||
            upper.contains("USERS") ||
            upper.contains("USER_SESSIONS")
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
