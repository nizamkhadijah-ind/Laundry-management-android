package com.nizamkhadijah.laundrymanagement.data.repository

import android.content.Context
import android.database.Cursor
import androidx.room.Room
import androidx.sqlite.db.SupportSQLiteDatabase
import androidx.sqlite.db.SupportSQLiteOpenHelper
import androidx.sqlite.db.SupportSQLiteQuery
import androidx.sqlite.db.framework.FrameworkSQLiteOpenHelperFactory
import androidx.test.core.app.ApplicationProvider
import com.nizamkhadijah.laundrymanagement.ZamiraWashApplication
import com.nizamkhadijah.laundrymanagement.data.local.database.AppDatabase
import com.nizamkhadijah.laundrymanagement.data.local.database.DatabaseMaintenancePhase
import com.nizamkhadijah.laundrymanagement.data.local.database.DatabaseOperationCoordinator
import com.nizamkhadijah.laundrymanagement.data.local.entity.BusinessEntity
import com.nizamkhadijah.laundrymanagement.data.local.entity.OnboardingProgressEntity
import com.nizamkhadijah.laundrymanagement.data.local.entity.RegisteredDeviceEntity
import com.nizamkhadijah.laundrymanagement.data.local.entity.UserEntity
import com.nizamkhadijah.laundrymanagement.data.local.entity.UserPermissionEntity
import com.nizamkhadijah.laundrymanagement.data.local.entity.UserSessionEntity
import com.nizamkhadijah.laundrymanagement.domain.model.BusinessStatus
import com.nizamkhadijah.laundrymanagement.domain.model.DeviceStatus
import com.nizamkhadijah.laundrymanagement.domain.model.DeviceType
import com.nizamkhadijah.laundrymanagement.domain.model.OnboardingStepCode
import com.nizamkhadijah.laundrymanagement.domain.model.OnboardingStepProgress
import com.nizamkhadijah.laundrymanagement.domain.model.OnboardingStepStatus
import com.nizamkhadijah.laundrymanagement.domain.model.PermissionCode
import com.nizamkhadijah.laundrymanagement.domain.model.RegistrationStatus
import com.nizamkhadijah.laundrymanagement.domain.model.User
import com.nizamkhadijah.laundrymanagement.domain.model.UserPermission
import com.nizamkhadijah.laundrymanagement.domain.model.UserRole
import com.nizamkhadijah.laundrymanagement.domain.model.UserSession
import com.nizamkhadijah.laundrymanagement.domain.model.UserSessionStatus
import com.nizamkhadijah.laundrymanagement.domain.model.UserStatus
import com.nizamkhadijah.laundrymanagement.domain.security.ProcessAuthSessionStore
import java.util.Collections
import java.util.UUID
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicInteger
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class GroupBMaintenanceAwareRoomFlowTest {

    private lateinit var context: Context
    private lateinit var coordinator: DatabaseOperationCoordinator
    private lateinit var db: AppDatabase
    private lateinit var sessionStore: ProcessAuthSessionStore

    private val captureSql = AtomicBoolean(false)
    private val pauseNextOnboardingSelectQuery = AtomicBoolean(false)
    private val selectQueryEntered = CountDownLatch(1)
    private val allowSelectQueryFinish = CountDownLatch(1)
    private val recordedGroupBSelects = Collections.synchronizedList(mutableListOf<SqlObservation>())

    data class SqlObservation(
        val sql: String,
        val activeLeases: Int,
        val phase: DatabaseMaintenancePhase
    )

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
        coordinator = DatabaseOperationCoordinator(isMainThread = { false })
        sessionStore = ProcessAuthSessionStore()
        val delegateFactory = FrameworkSQLiteOpenHelperFactory()
        val interceptingFactory = SupportSQLiteOpenHelper.Factory { config ->
            val delegateHelper = delegateFactory.create(config)
            object : SupportSQLiteOpenHelper by delegateHelper {
                override val writableDatabase: SupportSQLiteDatabase
                    get() = wrapDb(delegateHelper.writableDatabase)

                override val readableDatabase: SupportSQLiteDatabase
                    get() = wrapDb(delegateHelper.readableDatabase)
            }
        }
        db = Room.inMemoryDatabaseBuilder(context, AppDatabase::class.java)
            .openHelperFactory(interceptingFactory)
            .addCallback(AppDatabase.constraintCallback)
            .allowMainThreadQueries()
            .build()
    }

    private fun wrapDb(delegate: SupportSQLiteDatabase): SupportSQLiteDatabase {
        return object : SupportSQLiteDatabase by delegate {
            override fun query(query: SupportSQLiteQuery): Cursor {
                recordAndMaybePause(query.sql)
                return delegate.query(query)
            }

            override fun query(query: String): Cursor {
                recordAndMaybePause(query)
                return delegate.query(query)
            }

            override fun query(query: String, bindArgs: Array<out Any?>): Cursor {
                recordAndMaybePause(query)
                return delegate.query(query, bindArgs)
            }

            override fun query(
                query: SupportSQLiteQuery,
                cancellationSignal: android.os.CancellationSignal?
            ): Cursor {
                recordAndMaybePause(query.sql)
                return delegate.query(query, cancellationSignal)
            }
        }
    }

    private fun recordAndMaybePause(sqlQuery: String) {
        val upper = sqlQuery.trim().uppercase()
        if (isGroupBObservedSelect(upper)) {
            if (captureSql.get()) {
                recordedGroupBSelects.add(
                    SqlObservation(
                        sql = upper,
                        activeLeases = coordinator.activeOperationCount,
                        phase = coordinator.maintenanceState.value.phase
                    )
                )
            }
            if (upper.contains("FROM ONBOARDING_PROGRESS") &&
                pauseNextOnboardingSelectQuery.compareAndSet(true, false)
            ) {
                selectQueryEntered.countDown()
                check(allowSelectQueryFinish.await(5, TimeUnit.SECONDS)) {
                    "Timed out waiting for SQL query gate"
                }
            }
        }
    }

    @After
    fun tearDown() {
        allowSelectQueryFinish.countDown()
        sessionStore.clear()
        db.close()
    }

    @Test
    fun `1_and_2_all_6_group_B_flows_emit_initial_data_and_requery_under_lease_on_mutations`() = runBlocking {
        withTimeout(15_000L) {
            val now = 1_760_100_000_000L
            val fixture = seedBusinessFixture(
                businessId = "biz-${UUID.randomUUID()}",
                businessName = "Zamira Group B",
                now = now
            )
            sessionStore.markAuthenticated(
                businessId = fixture.businessId,
                userId = fixture.ownerId,
                role = UserRole.OWNER,
                userSessionId = fixture.ownerSessionId,
                deviceId = fixture.deviceId
            )

            val onboardingProgressRepo = OnboardingProgressRepositoryImpl(
                database = db,
                sessionStore = sessionStore,
                ioDispatcher = Dispatchers.IO,
                databaseOperationCoordinator = coordinator
            )
            val userPermissionRepo = UserPermissionRepositoryImpl(
                database = db,
                sessionStore = sessionStore,
                databaseOperationCoordinator = coordinator,
                ioDispatcher = Dispatchers.IO
            )
            val userRepo = UserRepositoryImpl(
                userDao = db.userDao(),
                databaseOperationCoordinator = coordinator,
                ioDispatcher = Dispatchers.IO,
                database = db,
                sessionStore = sessionStore
            )
            val userSessionRepo = UserSessionRepositoryImpl(
                database = db,
                sessionStore = sessionStore,
                databaseOperationCoordinator = coordinator,
                ioDispatcher = Dispatchers.IO
            )

            captureSql.set(true)
            recordedGroupBSelects.clear()

            val initialProgressReady = CompletableDeferred<Unit>()
            val updatedProgressReady = CompletableDeferred<Unit>()
            val initialPermsReady = CompletableDeferred<Unit>()
            val updatedPermsReady = CompletableDeferred<Unit>()
            val initialUsersReady = CompletableDeferred<Unit>()
            val updatedUsersReady = CompletableDeferred<Unit>()
            val initialEmployeesReady = CompletableDeferred<Unit>()
            val updatedEmployeesReady = CompletableDeferred<Unit>()
            val initialActiveSessionReady = CompletableDeferred<Unit>()
            val updatedActiveSessionReady = CompletableDeferred<Unit>()
            val initialSessionsListReady = CompletableDeferred<Unit>()
            val updatedSessionsListReady = CompletableDeferred<Unit>()

            val j1 = launch(Dispatchers.Default) {
                onboardingProgressRepo.observeProgress(fixture.businessId).collect { steps ->
                    val staffStep = steps.firstOrNull { it.stepCode == OnboardingStepCode.STAFF_SETUP }
                    if (staffStep?.status == OnboardingStepStatus.NOT_STARTED) {
                        initialProgressReady.complete(Unit)
                    }
                    if (staffStep?.status == OnboardingStepStatus.COMPLETED) {
                        updatedProgressReady.complete(Unit)
                    }
                }
            }
            val j2 = launch(Dispatchers.Default) {
                userPermissionRepo.observePermissionsForUser(fixture.businessId, fixture.employeeId).collect { perms ->
                    if (perms.size == 1 && perms.first().permissionCode == PermissionCode.ORDER_CREATE) {
                        initialPermsReady.complete(Unit)
                    }
                    if (perms.any { it.permissionCode == PermissionCode.PAYMENT_RECEIVE && it.isAllowed }) {
                        updatedPermsReady.complete(Unit)
                    }
                }
            }
            val j3 = launch(Dispatchers.Default) {
                userRepo.observeUsers(fixture.businessId).collect { users ->
                    if (users.size == 2) {
                        initialUsersReady.complete(Unit)
                    }
                    if (users.size == 3 && users.any { it.displayName == "Kasir Baru" }) {
                        updatedUsersReady.complete(Unit)
                    }
                }
            }
            val j4 = launch(Dispatchers.Default) {
                userRepo.observeEmployees(fixture.businessId).collect { employees ->
                    if (employees.size == 1 && employees.first().id == fixture.employeeId) {
                        initialEmployeesReady.complete(Unit)
                    }
                    if (employees.size == 2 && employees.any { it.displayName == "Kasir Baru" }) {
                        updatedEmployeesReady.complete(Unit)
                    }
                }
            }
            val j5 = launch(Dispatchers.Default) {
                userSessionRepo.observeActiveSessionOnDevice(fixture.businessId, fixture.deviceId).collect { session ->
                    if (session?.id == fixture.ownerSessionId && session.status == UserSessionStatus.ACTIVE) {
                        initialActiveSessionReady.complete(Unit)
                    }
                    if (session?.id == fixture.newSessionId && session.status == UserSessionStatus.ACTIVE) {
                        updatedActiveSessionReady.complete(Unit)
                    }
                }
            }
            val j6 = launch(Dispatchers.Default) {
                userSessionRepo.observeSessionsForBusiness(fixture.businessId).collect { sessions ->
                    if (sessions.size == 1 && sessions.first().id == fixture.ownerSessionId) {
                        initialSessionsListReady.complete(Unit)
                    }
                    if (sessions.size == 2 && sessions.any { it.id == fixture.newSessionId }) {
                        updatedSessionsListReady.complete(Unit)
                    }
                }
            }

            initialProgressReady.await()
            initialPermsReady.await()
            initialUsersReady.await()
            initialEmployeesReady.await()
            initialActiveSessionReady.await()
            initialSessionsListReady.await()
            assertEquals(6, coordinator.activeOperationCount)

            // Mutate tables via Room during IDLE and verify all 6 Flows re-emit latest state.
            val updateNow = now + 5_000L
            db.onboardingProgressDao().updateStepStatusConditionallySync(
                businessId = fixture.businessId,
                stepCode = OnboardingStepCode.STAFF_SETUP.name,
                expectedStatus = OnboardingStepStatus.NOT_STARTED.name,
                newStatus = OnboardingStepStatus.COMPLETED.name,
                completedAt = updateNow,
                updatedAt = updateNow
            )
            db.userPermissionDao().insert(
                UserPermissionEntity(
                    id = "perm-${UUID.randomUUID()}",
                    businessId = fixture.businessId,
                    userId = fixture.employeeId,
                    permissionCode = PermissionCode.PAYMENT_RECEIVE.name,
                    isAllowed = 1,
                    createdAt = updateNow,
                    updatedAt = updateNow
                )
            )
            val newEmpId = "emp-new-${UUID.randomUUID()}"
            db.userDao().insert(
                UserEntity(
                    id = newEmpId,
                    businessId = fixture.businessId,
                    displayName = "Kasir Baru",
                    phone = null,
                    pinHash = "hash",
                    pinSalt = "salt",
                    role = UserRole.EMPLOYEE.name,
                    status = UserStatus.ACTIVE.name,
                    createdAt = updateNow
                )
            )
            db.userSessionDao().lockAllActiveSessionsOnDeviceSync(
                businessId = fixture.businessId,
                deviceId = fixture.deviceId,
                lockedAt = updateNow
            )
            db.userSessionDao().insertSync(
                UserSessionEntity(
                    id = fixture.newSessionId,
                    businessId = fixture.businessId,
                    userId = fixture.employeeId,
                    deviceId = fixture.deviceId,
                    startedAt = updateNow,
                    lastActivityAt = updateNow,
                    lockedAt = null,
                    endedAt = null,
                    status = UserSessionStatus.ACTIVE.name
                )
            )

            updatedProgressReady.await()
            updatedPermsReady.await()
            updatedUsersReady.await()
            updatedEmployeesReady.await()
            updatedActiveSessionReady.await()
            updatedSessionsListReady.await()

            captureSql.set(false)
            assertTrue(
                "Expected SQL queries across all 4 backing tables: $recordedGroupBSelects",
                recordedGroupBSelects.any { it.sql.contains("FROM ONBOARDING_PROGRESS") } &&
                    recordedGroupBSelects.any { it.sql.contains("FROM USER_PERMISSIONS") } &&
                    recordedGroupBSelects.any { it.sql.contains("FROM USERS") } &&
                    recordedGroupBSelects.any { it.sql.contains("FROM USER_SESSIONS") }
            )
            assertTrue(
                "Every Room Flow query/re-query must hold active lease during IDLE: $recordedGroupBSelects",
                recordedGroupBSelects.all { it.activeLeases >= 1 && it.phase == DatabaseMaintenancePhase.IDLE }
            )

            listOf(j1, j2, j3, j4, j5, j6).forEach {
                it.cancel()
                it.join()
            }
            assertEquals(0, coordinator.activeOperationCount)
        }
    }

    @Test
    fun `3_4_5_and_9_draining_waits_for_inflight_query_blocks_queries_during_maintenance_drops_stale_and_resubscribes_all_6_flows`() = runBlocking {
        withTimeout(15_000L) {
            val now = 1_760_200_000_000L
            val fixture = seedBusinessFixture(
                businessId = "biz-${UUID.randomUUID()}",
                businessName = "Zamira Maintenance",
                now = now
            )
            sessionStore.markAuthenticated(
                businessId = fixture.businessId,
                userId = fixture.ownerId,
                role = UserRole.OWNER,
                userSessionId = fixture.ownerSessionId,
                deviceId = fixture.deviceId
            )

            val onboardingProgressRepo = OnboardingProgressRepositoryImpl(
                database = db,
                sessionStore = sessionStore,
                ioDispatcher = Dispatchers.IO,
                databaseOperationCoordinator = coordinator
            )
            val userPermissionRepo = UserPermissionRepositoryImpl(
                database = db,
                sessionStore = sessionStore,
                databaseOperationCoordinator = coordinator,
                ioDispatcher = Dispatchers.IO
            )
            val userRepo = UserRepositoryImpl(
                userDao = db.userDao(),
                databaseOperationCoordinator = coordinator,
                ioDispatcher = Dispatchers.IO,
                database = db,
                sessionStore = sessionStore
            )
            val userSessionRepo = UserSessionRepositoryImpl(
                database = db,
                sessionStore = sessionStore,
                databaseOperationCoordinator = coordinator,
                ioDispatcher = Dispatchers.IO
            )

            val progressEmissions = Collections.synchronizedList(mutableListOf<List<OnboardingStepProgress>>())
            val permsEmissions = Collections.synchronizedList(mutableListOf<List<UserPermission>>())
            val usersEmissions = Collections.synchronizedList(mutableListOf<List<User>>())
            val employeesEmissions = Collections.synchronizedList(mutableListOf<List<User>>())
            val activeSessionEmissions = Collections.synchronizedList(mutableListOf<UserSession?>())
            val sessionsListEmissions = Collections.synchronizedList(mutableListOf<List<UserSession>>())

            val initialAllReady = CountDownLatch(6)
            val afterMaintAllReady = CountDownLatch(6)

            val j1 = launch(Dispatchers.Default) {
                onboardingProgressRepo.observeProgress(fixture.businessId).collect { steps ->
                    progressEmissions.add(steps)
                    val staffStep = steps.firstOrNull { it.stepCode == OnboardingStepCode.STAFF_SETUP }
                    if (staffStep?.status == OnboardingStepStatus.NOT_STARTED) initialAllReady.countDown()
                    if (staffStep?.status == OnboardingStepStatus.COMPLETED) afterMaintAllReady.countDown()
                }
            }
            val j2 = launch(Dispatchers.Default) {
                userPermissionRepo.observePermissionsForUser(fixture.businessId, fixture.employeeId).collect { perms ->
                    permsEmissions.add(perms)
                    if (perms.size == 1) initialAllReady.countDown()
                    if (perms.any { it.permissionCode == PermissionCode.REPORT_VIEW && it.isAllowed }) {
                        afterMaintAllReady.countDown()
                    }
                }
            }
            val j3 = launch(Dispatchers.Default) {
                userRepo.observeUsers(fixture.businessId).collect { users ->
                    usersEmissions.add(users)
                    if (users.size == 2) initialAllReady.countDown()
                    if (users.any { it.displayName == "Post Maintenance Employee" }) {
                        afterMaintAllReady.countDown()
                    }
                }
            }
            val j4 = launch(Dispatchers.Default) {
                userRepo.observeEmployees(fixture.businessId).collect { employees ->
                    employeesEmissions.add(employees)
                    if (employees.size == 1) initialAllReady.countDown()
                    if (employees.any { it.displayName == "Post Maintenance Employee" }) {
                        afterMaintAllReady.countDown()
                    }
                }
            }
            val j5 = launch(Dispatchers.Default) {
                userSessionRepo.observeActiveSessionOnDevice(fixture.businessId, fixture.deviceId).collect { session ->
                    activeSessionEmissions.add(session)
                    if (session?.id == fixture.ownerSessionId) initialAllReady.countDown()
                    if (session?.id == fixture.newSessionId) afterMaintAllReady.countDown()
                }
            }
            val j6 = launch(Dispatchers.Default) {
                userSessionRepo.observeSessionsForBusiness(fixture.businessId).collect { sessions ->
                    sessionsListEmissions.add(sessions)
                    if (sessions.size == 1) initialAllReady.countDown()
                    if (sessions.any { it.id == fixture.newSessionId }) afterMaintAllReady.countDown()
                }
            }

            assertTrue(initialAllReady.await(5, TimeUnit.SECONDS))
            assertEquals(6, coordinator.activeOperationCount)

            // Arm the SQL pause gate and mutate onboarding_progress so an in-flight SELECT pauses mid-SQL.
            pauseNextOnboardingSelectQuery.set(true)
            db.onboardingProgressDao().updateStepStatusConditionallySync(
                businessId = fixture.businessId,
                stepCode = OnboardingStepCode.STAFF_SETUP.name,
                expectedStatus = OnboardingStepStatus.NOT_STARTED.name,
                newStatus = OnboardingStepStatus.IN_PROGRESS.name,
                completedAt = null,
                updatedAt = now + 100L
            )
            assertTrue(selectQueryEntered.await(5, TimeUnit.SECONDS))

            // Start maintenance while SQL query is in-flight!
            val maintEntered = CompletableDeferred<Unit>()
            val releaseMaint = CompletableDeferred<Unit>()
            val selectsDuringMaintenance = AtomicInteger(0)
            val maintJob = launch(start = CoroutineStart.UNDISPATCHED) {
                coordinator.withMaintenance(timeoutMillis = 5_000L) {
                    assertEquals(0, coordinator.activeOperationCount)
                    assertEquals(
                        DatabaseMaintenancePhase.MAINTENANCE_ACTIVE,
                        coordinator.maintenanceState.value.phase
                    )
                    captureSql.set(true)
                    recordedGroupBSelects.clear()
                    maintEntered.complete(Unit)
                    releaseMaint.await()
                    selectsDuringMaintenance.set(recordedGroupBSelects.size)
                    captureSql.set(false)
                }
            }

            // Coordinator MUST remain in DRAINING while in-flight SELECT is still paused.
            delay(60)
            assertEquals(DatabaseMaintenancePhase.DRAINING, coordinator.maintenanceState.value.phase)
            assertFalse(maintEntered.isCompleted)

            // Unblock SQL query -> stale IN_PROGRESS result must be suppressed, all 6 Flows drain, maintenance starts.
            allowSelectQueryFinish.countDown()
            maintEntered.await()

            // Perform table mutations during MAINTENANCE_ACTIVE across all 4 backing tables.
            val postNow = now + 1_000L
            db.onboardingProgressDao().updateStepStatusConditionallySync(
                businessId = fixture.businessId,
                stepCode = OnboardingStepCode.STAFF_SETUP.name,
                expectedStatus = OnboardingStepStatus.IN_PROGRESS.name,
                newStatus = OnboardingStepStatus.COMPLETED.name,
                completedAt = postNow,
                updatedAt = postNow
            )
            db.userPermissionDao().insert(
                UserPermissionEntity(
                    id = "perm-post-${UUID.randomUUID()}",
                    businessId = fixture.businessId,
                    userId = fixture.employeeId,
                    permissionCode = PermissionCode.REPORT_VIEW.name,
                    isAllowed = 1,
                    createdAt = postNow,
                    updatedAt = postNow
                )
            )
            db.userDao().insert(
                UserEntity(
                    id = "emp-post-${UUID.randomUUID()}",
                    businessId = fixture.businessId,
                    displayName = "Post Maintenance Employee",
                    phone = null,
                    pinHash = "hash",
                    pinSalt = "salt",
                    role = UserRole.EMPLOYEE.name,
                    status = UserStatus.ACTIVE.name,
                    createdAt = postNow
                )
            )
            db.userSessionDao().lockAllActiveSessionsOnDeviceSync(
                businessId = fixture.businessId,
                deviceId = fixture.deviceId,
                lockedAt = postNow
            )
            db.userSessionDao().insertSync(
                UserSessionEntity(
                    id = fixture.newSessionId,
                    businessId = fixture.businessId,
                    userId = fixture.employeeId,
                    deviceId = fixture.deviceId,
                    startedAt = postNow,
                    lastActivityAt = postNow,
                    lockedAt = null,
                    endedAt = null,
                    status = UserSessionStatus.ACTIVE.name
                )
            )

            // Verify zero Group B Flow re-queries executed during MAINTENANCE_ACTIVE.
            delay(60)
            releaseMaint.complete(Unit)
            maintJob.join()
            assertEquals(0, selectsDuringMaintenance.get())

            // Wait for all 6 Flows to resubscribe automatically after IDLE and emit post-maintenance state.
            assertTrue(afterMaintAllReady.await(5, TimeUnit.SECONDS))

            // Verify stale in-flight IN_PROGRESS result was never emitted downstream after draining started.
            val emittedStatuses = progressEmissions.flatten()
                .filter { it.stepCode == OnboardingStepCode.STAFF_SETUP }
                .map { it.status }
            assertFalse(
                "Stale in-flight IN_PROGRESS result must not emit after draining began: $emittedStatuses",
                emittedStatuses.contains(OnboardingStepStatus.IN_PROGRESS)
            )
            assertEquals(
                OnboardingStepStatus.COMPLETED,
                progressEmissions.last().first { it.stepCode == OnboardingStepCode.STAFF_SETUP }.status
            )
            assertTrue(permsEmissions.last().any { it.permissionCode == PermissionCode.REPORT_VIEW })
            assertTrue(usersEmissions.last().any { it.displayName == "Post Maintenance Employee" })
            assertTrue(employeesEmissions.last().any { it.displayName == "Post Maintenance Employee" })
            assertEquals(fixture.newSessionId, activeSessionEmissions.last()?.id)
            assertTrue(sessionsListEmissions.last().any { it.id == fixture.newSessionId })

            listOf(j1, j2, j3, j4, j5, j6).forEach {
                it.cancel()
                it.join()
            }
            assertEquals(0, coordinator.activeOperationCount)
        }
    }

    @Test
    fun `6_tenant_business_user_and_device_isolation_holds_before_and_after_maintenance`() = runBlocking {
        withTimeout(15_000L) {
            val now = 1_760_300_000_000L
            val fixtureA = seedBusinessFixture(
                businessId = "biz-a-${UUID.randomUUID()}",
                businessName = "Tenant A",
                now = now
            )
            val fixtureB = seedBusinessFixture(
                businessId = "biz-b-${UUID.randomUUID()}",
                businessName = "Tenant B",
                now = now + 100L
            )
            // Authenticate session strictly for Tenant A.
            sessionStore.markAuthenticated(
                businessId = fixtureA.businessId,
                userId = fixtureA.ownerId,
                role = UserRole.OWNER,
                userSessionId = fixtureA.ownerSessionId,
                deviceId = fixtureA.deviceId
            )

            val onboardingProgressRepo = OnboardingProgressRepositoryImpl(
                database = db,
                sessionStore = sessionStore,
                ioDispatcher = Dispatchers.IO,
                databaseOperationCoordinator = coordinator
            )
            val userPermissionRepo = UserPermissionRepositoryImpl(
                database = db,
                sessionStore = sessionStore,
                databaseOperationCoordinator = coordinator,
                ioDispatcher = Dispatchers.IO
            )
            val userRepo = UserRepositoryImpl(
                userDao = db.userDao(),
                databaseOperationCoordinator = coordinator,
                ioDispatcher = Dispatchers.IO,
                database = db,
                sessionStore = sessionStore
            )
            val userSessionRepo = UserSessionRepositoryImpl(
                database = db,
                sessionStore = sessionStore,
                databaseOperationCoordinator = coordinator,
                ioDispatcher = Dispatchers.IO
            )

            val bizAProgress = Collections.synchronizedList(mutableListOf<List<OnboardingStepProgress>>())
            val bizBProgressUnauthorized = Collections.synchronizedList(mutableListOf<List<OnboardingStepProgress>>())
            val empAPerms = Collections.synchronizedList(mutableListOf<List<UserPermission>>())
            val empBPermsUnauthorized = Collections.synchronizedList(mutableListOf<List<UserPermission>>())
            val bizAUsers = Collections.synchronizedList(mutableListOf<List<User>>())
            val bizAEmployees = Collections.synchronizedList(mutableListOf<List<User>>())
            val devASession = Collections.synchronizedList(mutableListOf<UserSession?>())
            val otherDeviceSession = Collections.synchronizedList(mutableListOf<UserSession?>())
            val bizASessions = Collections.synchronizedList(mutableListOf<List<UserSession>>())

            val readyBefore = CountDownLatch(9)
            val j1 = launch(Dispatchers.Default) {
                onboardingProgressRepo.observeProgress(fixtureA.businessId).collect {
                    bizAProgress.add(it)
                    if (it.isNotEmpty()) readyBefore.countDown()
                }
            }
            val j2 = launch(Dispatchers.Default) {
                // Authenticated as Tenant A -> observing Tenant B progress must emit emptyList()
                onboardingProgressRepo.observeProgress(fixtureB.businessId).collect {
                    bizBProgressUnauthorized.add(it)
                    readyBefore.countDown()
                }
            }
            val j3 = launch(Dispatchers.Default) {
                userPermissionRepo.observePermissionsForUser(fixtureA.businessId, fixtureA.employeeId).collect {
                    empAPerms.add(it)
                    if (it.isNotEmpty()) readyBefore.countDown()
                }
            }
            val j4 = launch(Dispatchers.Default) {
                userPermissionRepo.observePermissionsForUser(fixtureB.businessId, fixtureB.employeeId).collect {
                    empBPermsUnauthorized.add(it)
                    readyBefore.countDown()
                }
            }
            val j5 = launch(Dispatchers.Default) {
                userRepo.observeUsers(fixtureA.businessId).collect {
                    bizAUsers.add(it)
                    if (it.isNotEmpty()) readyBefore.countDown()
                }
            }
            val j6 = launch(Dispatchers.Default) {
                userRepo.observeEmployees(fixtureA.businessId).collect {
                    bizAEmployees.add(it)
                    if (it.isNotEmpty()) readyBefore.countDown()
                }
            }
            val j7 = launch(Dispatchers.Default) {
                userSessionRepo.observeActiveSessionOnDevice(fixtureA.businessId, fixtureA.deviceId).collect {
                    devASession.add(it)
                    if (it != null) readyBefore.countDown()
                }
            }
            val j8 = launch(Dispatchers.Default) {
                userSessionRepo.observeActiveSessionOnDevice(fixtureA.businessId, "other-device").collect {
                    otherDeviceSession.add(it)
                    readyBefore.countDown()
                }
            }
            val j9 = launch(Dispatchers.Default) {
                userSessionRepo.observeSessionsForBusiness(fixtureA.businessId).collect {
                    bizASessions.add(it)
                    if (it.isNotEmpty()) readyBefore.countDown()
                }
            }

            assertTrue(readyBefore.await(5, TimeUnit.SECONDS))

            // During maintenance, add rows exclusively to Tenant B and blank/cross-tenant check after maintenance.
            coordinator.withMaintenance(timeoutMillis = 5_000L) {
                db.userDao().insert(
                    UserEntity(
                        id = "emp-b-extra-${UUID.randomUUID()}",
                        businessId = fixtureB.businessId,
                        displayName = "Karyawan Tenant B",
                        phone = null,
                        pinHash = "hash",
                        pinSalt = "salt",
                        role = UserRole.EMPLOYEE.name,
                        status = UserStatus.ACTIVE.name,
                        createdAt = now + 500L
                    )
                )
            }

            delay(150)
            assertTrue(bizAProgress.last().all { it.businessId == fixtureA.businessId })
            assertTrue(bizBProgressUnauthorized.all { it.isEmpty() })
            assertTrue(empAPerms.last().all { it.businessId == fixtureA.businessId && it.userId == fixtureA.employeeId })
            assertTrue(empBPermsUnauthorized.all { it.isEmpty() })
            assertTrue(bizAUsers.last().all { it.businessId == fixtureA.businessId })
            assertTrue(bizAEmployees.last().all { it.businessId == fixtureA.businessId && it.role == UserRole.EMPLOYEE })
            assertEquals(fixtureA.businessId, devASession.last()?.businessId)
            assertEquals(fixtureA.deviceId, devASession.last()?.deviceId)
            assertNull(otherDeviceSession.last())
            assertTrue(bizASessions.last().all { it.businessId == fixtureA.businessId })

            // Verify blank/empty input behavior remains intact on all Flows.
            assertTrue(onboardingProgressRepo.observeProgress("   ").first().isEmpty())
            assertTrue(userPermissionRepo.observePermissionsForUser("   ", fixtureA.employeeId).first().isEmpty())
            assertTrue(userPermissionRepo.observePermissionsForUser(fixtureA.businessId, " ").first().isEmpty())
            assertTrue(userRepo.observeUsers("   ").first().isEmpty())
            assertTrue(userRepo.observeEmployees("   ").first().isEmpty())
            assertNull(userSessionRepo.observeActiveSessionOnDevice(" ", fixtureA.deviceId).first())
            assertNull(userSessionRepo.observeActiveSessionOnDevice(fixtureA.businessId, " ").first())
            assertTrue(userSessionRepo.observeSessionsForBusiness(" ").first().isEmpty())

            listOf(j1, j2, j3, j4, j5, j6, j7, j8, j9).forEach {
                it.cancel()
                it.join()
            }
            assertEquals(0, coordinator.activeOperationCount)
        }
    }

    @Test
    fun `7_and_8_appContainer_concurrent_group_B_flows_and_cancellation_release_leases_without_deadlock`() = runBlocking {
        withTimeout(15_000L) {
            val app = context as ZamiraWashApplication
            val container = app.appContainer
            val bizId = "biz-container-${UUID.randomUUID()}"
            val userId = "user-container-${UUID.randomUUID()}"
            val deviceId = "dev-container-${UUID.randomUUID()}"

            val jobs = listOf(
                launch(Dispatchers.IO) { container.onboardingProgressRepository.observeProgress(bizId).collect {} },
                launch(Dispatchers.IO) { container.onboardingProgressRepository.observeProgress(bizId).collect {} },
                launch(Dispatchers.IO) { container.userPermissionRepository.observePermissionsForUser(bizId, userId).collect {} },
                launch(Dispatchers.IO) { container.userPermissionRepository.observePermissionsForUser(bizId, userId).collect {} },
                launch(Dispatchers.IO) { container.userRepository.observeUsers(bizId).collect {} },
                launch(Dispatchers.IO) { container.userRepository.observeUsers(bizId).collect {} },
                launch(Dispatchers.IO) { container.userRepository.observeEmployees(bizId).collect {} },
                launch(Dispatchers.IO) { container.userRepository.observeEmployees(bizId).collect {} },
                launch(Dispatchers.IO) { container.userSessionRepository.observeActiveSessionOnDevice(bizId, deviceId).collect {} },
                launch(Dispatchers.IO) { container.userSessionRepository.observeActiveSessionOnDevice(bizId, deviceId).collect {} },
                launch(Dispatchers.IO) { container.userSessionRepository.observeSessionsForBusiness(bizId).collect {} },
                launch(Dispatchers.IO) { container.userSessionRepository.observeSessionsForBusiness(bizId).collect {} }
            )

            // Verify reads succeed and repeated maintenance cycles never deadlock with 12 active Group B flows.
            assertTrue(container.userRepository.observeUsers(bizId).first().isEmpty())
            assertNull(container.userSessionRepository.observeActiveSessionOnDevice(bizId, deviceId).first())

            repeat(3) {
                container.databaseOperationCoordinator.withMaintenance(timeoutMillis = 5_000L) {
                    assertEquals(0, container.databaseOperationCoordinator.activeOperationCount)
                    assertEquals(
                        DatabaseMaintenancePhase.MAINTENANCE_ACTIVE,
                        container.databaseOperationCoordinator.maintenanceState.value.phase
                    )
                }
            }

            jobs.forEach { it.cancel() }
            jobs.forEach { it.join() }
            assertEquals(0, container.databaseOperationCoordinator.activeOperationCount)
            assertEquals(
                DatabaseMaintenancePhase.IDLE,
                container.databaseOperationCoordinator.maintenanceState.value.phase
            )
        }
    }

    private suspend fun seedBusinessFixture(
        businessId: String,
        businessName: String,
        now: Long
    ): SeededFixture {
        val ownerId = "owner-${UUID.randomUUID()}"
        val employeeId = "emp-${UUID.randomUUID()}"
        val deviceId = "dev-${UUID.randomUUID()}"
        val ownerSessionId = "sess-owner-${UUID.randomUUID()}"
        val newSessionId = "sess-new-${UUID.randomUUID()}"

        db.businessDao().insert(
            BusinessEntity(
                id = businessId,
                centralBusinessId = null,
                businessName = businessName,
                ownerName = "Pemilik $businessName",
                ownerPhone = null,
                businessAddress = null,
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
                displayName = "Owner $businessName",
                phone = null,
                pinHash = "owner-hash",
                pinSalt = "owner-salt",
                role = UserRole.OWNER.name,
                status = UserStatus.ACTIVE.name,
                createdAt = now
            )
        )
        db.userDao().insert(
            UserEntity(
                id = employeeId,
                businessId = businessId,
                displayName = "Employee $businessName",
                phone = null,
                pinHash = "emp-hash",
                pinSalt = "emp-salt",
                role = UserRole.EMPLOYEE.name,
                status = UserStatus.ACTIVE.name,
                createdAt = now
            )
        )
        db.registeredDeviceDao().insert(
            RegisteredDeviceEntity(
                id = deviceId,
                businessId = businessId,
                deviceName = "Kasir $businessName",
                deviceType = DeviceType.PHONE.name,
                appInstallationId = "install-$businessId",
                centralDeviceId = null,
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
                startedAt = now,
                lastActivityAt = now,
                lockedAt = null,
                endedAt = null,
                status = UserSessionStatus.ACTIVE.name
            )
        )
        db.onboardingProgressDao().insert(
            OnboardingProgressEntity(
                id = "step-${UUID.randomUUID()}",
                businessId = businessId,
                stepCode = OnboardingStepCode.STAFF_SETUP.name,
                status = OnboardingStepStatus.NOT_STARTED.name,
                completedAt = null,
                updatedAt = now
            )
        )
        db.userPermissionDao().insert(
            UserPermissionEntity(
                id = "perm-${UUID.randomUUID()}",
                businessId = businessId,
                userId = employeeId,
                permissionCode = PermissionCode.ORDER_CREATE.name,
                isAllowed = 1,
                createdAt = now,
                updatedAt = now
            )
        )

        return SeededFixture(
            businessId = businessId,
            ownerId = ownerId,
            employeeId = employeeId,
            deviceId = deviceId,
            ownerSessionId = ownerSessionId,
            newSessionId = newSessionId
        )
    }

    private fun isGroupBObservedSelect(upperSql: String): Boolean {
        if (!upperSql.startsWith("SELECT")) return false
        return upperSql.contains("FROM ONBOARDING_PROGRESS") ||
            upperSql.contains("FROM USER_PERMISSIONS") ||
            upperSql.contains("FROM USERS") ||
            upperSql.contains("FROM USER_SESSIONS")
    }

    private data class SeededFixture(
        val businessId: String,
        val ownerId: String,
        val employeeId: String,
        val deviceId: String,
        val ownerSessionId: String,
        val newSessionId: String
    )
}
