package com.nizamkhadijah.laundrymanagement.data.repository

import android.content.Context
import androidx.room.RoomDatabase
import androidx.test.core.app.ApplicationProvider
import com.nizamkhadijah.laundrymanagement.ZamiraWashApplication
import com.nizamkhadijah.laundrymanagement.data.local.database.AppDatabase
import com.nizamkhadijah.laundrymanagement.data.local.database.DatabaseMaintenanceInProgressException
import com.nizamkhadijah.laundrymanagement.data.local.database.DatabaseMaintenancePhase
import com.nizamkhadijah.laundrymanagement.data.local.database.DatabaseOperationCoordinator
import com.nizamkhadijah.laundrymanagement.domain.dashboard.HomeDashboardReadResult
import com.nizamkhadijah.laundrymanagement.domain.model.BusinessStatus
import com.nizamkhadijah.laundrymanagement.domain.model.UserRole
import com.nizamkhadijah.laundrymanagement.domain.model.UserSessionStatus
import com.nizamkhadijah.laundrymanagement.domain.model.UserStatus
import com.nizamkhadijah.laundrymanagement.domain.numbering.DocumentNumberSequenceAllocator
import com.nizamkhadijah.laundrymanagement.domain.payment.CreatePaymentComponentInput
import com.nizamkhadijah.laundrymanagement.domain.payment.CreateSettlementWithPaymentsRequest
import com.nizamkhadijah.laundrymanagement.domain.payment.OrderAllocationInput
import com.nizamkhadijah.laundrymanagement.domain.payment.PaymentAllocationsInput
import com.nizamkhadijah.laundrymanagement.domain.payment.PaymentMutationResult
import com.nizamkhadijah.laundrymanagement.domain.payment.PaymentPayerType
import com.nizamkhadijah.laundrymanagement.domain.security.ProcessAuthSessionStore
import java.lang.reflect.InvocationTargetException
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.util.Collections
import java.util.concurrent.CountDownLatch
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
import org.junit.After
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
class HomeDashboardRepositoryCoordinatorTest {

    private lateinit var context: Context

    private val jakartaZone = ZoneId.of("Asia/Jakarta")
    private val makassarZone = ZoneId.of("Asia/Makassar")
    private val todayLocalDate = LocalDate.of(2026, 6, 15)
    private val todayStartJakarta = todayLocalDate.atStartOfDay(jakartaZone).toInstant().toEpochMilli()
    private val tomorrowStartJakarta = todayLocalDate.plusDays(1).atStartOfDay(jakartaZone).toInstant().toEpochMilli()
    private val todayNoonJakarta = todayLocalDate.atTime(12, 0).atZone(jakartaZone).toInstant().toEpochMilli()

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
    }

    @After
    fun tearDown() {
        val app = context as ZamiraWashApplication
        app.appContainer.processAuthSessionStore.clear()
    }

    @Test
    fun `M6_01B_13_constructor_requires_explicit_databaseOperationCoordinator_without_default`() {
        val nonSyntheticConstructors = HomeDashboardRepositoryImpl::class.java.declaredConstructors
            .filterNot { it.isSynthetic }
        assertEquals(
            "Expected exactly one non-synthetic constructor on HomeDashboardRepositoryImpl",
            1,
            nonSyntheticConstructors.size
        )
        val primaryConstructor = nonSyntheticConstructors.single()
        assertTrue(
            "Primary constructor must require DatabaseOperationCoordinator",
            primaryConstructor.parameterTypes.contains(DatabaseOperationCoordinator::class.java)
        )

        val syntheticBridge = HomeDashboardRepositoryImpl::class.java.declaredConstructors
            .singleOrNull { it.isSynthetic }
        assertNotNull("Expected synthetic \$default constructor bridge", syntheticBridge)

        val db = PaymentTestFixture.openInMemoryDb(context)
        try {
            val params = syntheticBridge!!.parameterTypes
            val coordinatorIndex = params.indexOf(DatabaseOperationCoordinator::class.java)
            assertTrue("Synthetic bridge must include DatabaseOperationCoordinator", coordinatorIndex >= 0)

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
    fun `M6_01B_13_appContainer_injects_singleton_coordinator_into_homeDashboardRepository`() = runBlocking {
        withTimeout(10_000L) {
            val app = context as ZamiraWashApplication
            val container = app.appContainer
            container.processAuthSessionStore.markAuthenticated(
                businessId = "biz-singleton-home",
                userId = "owner-singleton-home",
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

                assertThrowsMaintenanceInProgress { container.homeDashboardRepository.getConfirmedCashInToday() }
                assertThrowsMaintenanceInProgress { container.homeDashboardRepository.getOrdersCreatedTodayCount() }
                assertEquals(0, container.processAuthSessionStore.activeMutationLeaseCount())

                // Same singleton coordinator gates other integrated repositories
                assertThrowsMaintenanceInProgress { container.businessRepository.hasPrimaryBusiness() }
                assertThrowsMaintenanceInProgress { container.orderReadRepository.listOrders() }
                assertThrowsMaintenanceInProgress { container.userSessionRepository.getSessionById("sess-singleton-home") }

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
    fun `M6_01B_13_both_operations_run_all_sql_inside_single_db_lease_and_single_tx_preserving_business_rules`() = runBlocking {
        withTimeout(10_000L) {
            val coordinator = DatabaseOperationCoordinator(isMainThread = { false })
            val captureSql = AtomicBoolean(false)
            val observedActiveCounts = Collections.synchronizedList(mutableListOf<Pair<String, Int>>())
            val beginTransactionCount = AtomicInteger(0)
            val savepointCount = AtomicInteger(0)

            val db = PaymentTestFixture.openInMemoryDb(
                context = context,
                queryCallback = RoomDatabase.QueryCallback { sqlQuery, _ ->
                    if (captureSql.get() && isDashboardScopedSql(sqlQuery)) {
                        observedActiveCounts.add(sqlQuery to coordinator.activeOperationCount)
                        val upper = sqlQuery.trim().uppercase()
                        if (upper.startsWith("BEGIN EXCLUSIVE") || upper.startsWith("BEGIN DEFERRED")) {
                            beginTransactionCount.incrementAndGet()
                        }
                        if (upper.startsWith("SAVEPOINT")) {
                            savepointCount.incrementAndGet()
                        }
                    }
                }
            )
            try {
                val sessionStore = ProcessAuthSessionStore()
                val tenant = PaymentTestFixture.seedStandardPaymentTenant(db, suffix = "lease", orderGrandTotal = 500_000L)
                updateOrderCreatedAt(db, tenant.businessId, tenant.orderId, todayStartJakarta)
                updateOrderCreatedAt(db, tenant.businessId, tenant.secondOrderId, tomorrowStartJakarta - 1L)

                // Seed order just before todayStartJakarta (excluded) and exact tomorrowStartJakarta (excluded)
                PaymentTestFixture.seedOrder(db, "ord-yday", tenant.businessId, tenant.customerId, tenant.ownerId, 10_000L)
                updateOrderCreatedAt(db, tenant.businessId, "ord-yday", todayStartJakarta - 1L)
                PaymentTestFixture.seedOrder(db, "ord-tmrw", tenant.businessId, tenant.customerId, tenant.ownerId, 10_000L)
                updateOrderCreatedAt(db, tenant.businessId, "ord-tmrw", tomorrowStartJakarta)

                sessionStore.markAuthenticated(tenant.businessId, tenant.ownerId, UserRole.OWNER, tenant.ownerSessionId)
                seedConfirmedCashPayment(db, sessionStore, tenant, "lease-pay-1", todayStartJakarta, 75_000L)
                seedConfirmedCashPayment(db, sessionStore, tenant, "lease-pay-outside", tomorrowStartJakarta, 40_000L)

                val repo = HomeDashboardRepositoryImpl(
                    database = db,
                    sessionStore = sessionStore,
                    databaseOperationCoordinator = coordinator,
                    ioDispatcher = Dispatchers.IO,
                    utcTimeProvider = { todayNoonJakarta }
                )

                fun assertSingleLeaseAndSingleTx(label: String) {
                    assertTrue("Expected SQL statements during $label", observedActiveCounts.isNotEmpty())
                    assertTrue(
                        "All SQL in $label must run with activeOperationCount == 1, got $observedActiveCounts",
                        observedActiveCounts.all { it.second == 1 }
                    )
                    assertEquals("Expected single Room transaction for $label", 1, beginTransactionCount.get())
                    assertEquals("Expected zero nested SAVEPOINTs in $label", 0, savepointCount.get())
                    assertEquals("DB lease must be released after $label", 0, coordinator.activeOperationCount)
                    assertEquals("Session lease must be released after $label", 0, sessionStore.activeMutationLeaseCount())
                }

                // 1. OWNER: getConfirmedCashInToday
                observedActiveCounts.clear()
                beginTransactionCount.set(0)
                savepointCount.set(0)
                captureSql.set(true)
                val cashRes = repo.getConfirmedCashInToday()
                captureSql.set(false)
                assertEquals(HomeDashboardReadResult.Success(75_000L), cashRes)
                assertSingleLeaseAndSingleTx("getConfirmedCashInToday(OWNER)")

                // 2. OWNER: getOrdersCreatedTodayCount
                observedActiveCounts.clear()
                beginTransactionCount.set(0)
                savepointCount.set(0)
                captureSql.set(true)
                val countRes = repo.getOrdersCreatedTodayCount()
                captureSql.set(false)
                assertEquals(HomeDashboardReadResult.Success(2), countRes)
                assertSingleLeaseAndSingleTx("getOrdersCreatedTodayCount(OWNER)")

                // 3. EMPLOYEE without PAYMENT_RECEIVE retains read access under single DB lease
                sessionStore.markAuthenticated(
                    tenant.businessId,
                    tenant.cashierNoPermUserId,
                    UserRole.EMPLOYEE,
                    tenant.cashierNoPermSessionId
                )
                observedActiveCounts.clear()
                beginTransactionCount.set(0)
                savepointCount.set(0)
                captureSql.set(true)
                val employeeCashRes = repo.getConfirmedCashInToday()
                captureSql.set(false)
                assertEquals(HomeDashboardReadResult.Success(75_000L), employeeCashRes)
                assertSingleLeaseAndSingleTx("getConfirmedCashInToday(EMPLOYEE)")

                // 4. business_timezone shift (16:30 UTC: June 15 in Asia/Jakarta vs June 16 in Asia/Makassar)
                val boundaryInstantUtc = Instant.parse("2026-06-15T16:30:00Z").toEpochMilli()
                val queryClockUtc = Instant.parse("2026-06-15T12:00:00Z").toEpochMilli()
                val bothYesterdayUtc = Instant.parse("2026-06-14T12:00:00Z").toEpochMilli()
                updateOrderCreatedAt(db, tenant.businessId, tenant.orderId, boundaryInstantUtc)
                updateOrderCreatedAt(db, tenant.businessId, tenant.secondOrderId, bothYesterdayUtc)
                updateOrderCreatedAt(db, tenant.businessId, "ord-yday", bothYesterdayUtc)
                updateBusinessTimezone(db, tenant.businessId, makassarZone.id)
                val tzRepo = HomeDashboardRepositoryImpl(
                    database = db,
                    sessionStore = sessionStore,
                    databaseOperationCoordinator = coordinator,
                    ioDispatcher = Dispatchers.IO,
                    utcTimeProvider = { queryClockUtc }
                )
                assertEquals(HomeDashboardReadResult.Success(0), tzRepo.getOrdersCreatedTodayCount())
                updateBusinessTimezone(db, tenant.businessId, jakartaZone.id)
                assertEquals(HomeDashboardReadResult.Success(1), tzRepo.getOrdersCreatedTodayCount())
                assertEquals(0, coordinator.activeOperationCount)
                assertEquals(0, sessionStore.activeMutationLeaseCount())
            } finally {
                captureSql.set(false)
                db.close()
            }
        }
    }

    @Test
    fun `M6_01B_13_maintenance_active_rejects_both_operations_with_zero_sql_and_resumes_afterwards`() = runBlocking {
        withTimeout(10_000L) {
            val coordinator = DatabaseOperationCoordinator(isMainThread = { false })
            val sqlCount = AtomicInteger(0)
            val trackSql = AtomicBoolean(false)
            val db = PaymentTestFixture.openInMemoryDb(
                context = context,
                queryCallback = RoomDatabase.QueryCallback { sqlQuery, _ ->
                    if (trackSql.get() && isDashboardScopedSql(sqlQuery)) {
                        sqlCount.incrementAndGet()
                    }
                }
            )
            try {
                val sessionStore = ProcessAuthSessionStore()
                val tenant = PaymentTestFixture.seedStandardPaymentTenant(db, suffix = "maint")
                updateOrderCreatedAt(db, tenant.businessId, tenant.orderId, todayNoonJakarta)
                updateOrderCreatedAt(db, tenant.businessId, tenant.secondOrderId, todayNoonJakarta)
                sessionStore.markAuthenticated(tenant.businessId, tenant.ownerId, UserRole.OWNER, tenant.ownerSessionId)
                seedConfirmedCashPayment(db, sessionStore, tenant, "maint-pay", todayNoonJakarta, 85_000L)

                val repo = HomeDashboardRepositoryImpl(
                    database = db,
                    sessionStore = sessionStore,
                    databaseOperationCoordinator = coordinator,
                    ioDispatcher = Dispatchers.IO,
                    utcTimeProvider = { todayNoonJakarta }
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
                assertEquals(DatabaseMaintenancePhase.MAINTENANCE_ACTIVE, coordinator.maintenanceState.value.phase)

                sqlCount.set(0)
                trackSql.set(true)
                assertThrowsMaintenanceInProgress { repo.getConfirmedCashInToday() }
                assertThrowsMaintenanceInProgress { repo.getOrdersCreatedTodayCount() }
                trackSql.set(false)

                assertEquals("Zero SQL queries must execute during active maintenance", 0, sqlCount.get())
                assertEquals(0, coordinator.activeOperationCount)
                assertEquals(0, sessionStore.activeMutationLeaseCount())

                releaseMaint.complete(Unit)
                maintJob.join()
                assertEquals(DatabaseMaintenancePhase.IDLE, coordinator.maintenanceState.value.phase)

                assertEquals(HomeDashboardReadResult.Success(85_000L), repo.getConfirmedCashInToday())
                assertEquals(HomeDashboardReadResult.Success(2), repo.getOrdersCreatedTodayCount())
                assertEquals(0, coordinator.activeOperationCount)
                assertEquals(0, sessionStore.activeMutationLeaseCount())
            } finally {
                trackSql.set(false)
                db.close()
            }
        }
    }

    @Test
    fun `M6_01B_13_draining_waits_for_active_reads_and_rejects_new_reads_with_zero_sql`() = runBlocking {
        withTimeout(10_000L) {
            val coordinator = DatabaseOperationCoordinator(isMainThread = { false })
            val pauseTableMatch = AtomicReference<String?>(null)
            val queryEntered = AtomicReference<CountDownLatch?>(null)
            val allowQueryFinish = AtomicReference<CountDownLatch?>(null)
            val incomingSqlCount = AtomicInteger(0)
            val trackIncomingSql = AtomicBoolean(false)

            val db = PaymentTestFixture.openInMemoryDb(
                context = context,
                queryCallback = RoomDatabase.QueryCallback { sqlQuery, _ ->
                    val normalized = sqlQuery.replace(Regex("\\s+"), " ").uppercase()
                    val targetTable = pauseTableMatch.get()
                    if (targetTable != null &&
                        normalized.contains("SELECT") &&
                        normalized.contains(targetTable)
                    ) {
                        pauseTableMatch.set(null)
                        queryEntered.get()?.countDown()
                        val gate = allowQueryFinish.get()
                        check(gate != null && gate.await(5, TimeUnit.SECONDS)) {
                            "Timed out waiting inside paused dashboard SQL ($targetTable)"
                        }
                    } else if (trackIncomingSql.get() && isDashboardScopedSql(sqlQuery)) {
                        incomingSqlCount.incrementAndGet()
                    }
                }
            )
            try {
                val sessionStore = ProcessAuthSessionStore()
                val tenant = PaymentTestFixture.seedStandardPaymentTenant(db, suffix = "drain", orderGrandTotal = 500_000L)
                updateOrderCreatedAt(db, tenant.businessId, tenant.orderId, todayNoonJakarta)
                updateOrderCreatedAt(db, tenant.businessId, tenant.secondOrderId, todayNoonJakarta)
                sessionStore.markAuthenticated(tenant.businessId, tenant.ownerId, UserRole.OWNER, tenant.ownerSessionId)
                seedConfirmedCashPayment(db, sessionStore, tenant, "drain-pay", todayNoonJakarta, 120_000L)

                val repo = HomeDashboardRepositoryImpl(
                    database = db,
                    sessionStore = sessionStore,
                    databaseOperationCoordinator = coordinator,
                    ioDispatcher = Dispatchers.IO,
                    utcTimeProvider = { todayNoonJakarta }
                )

                // Part A: DRAINING waits for active getConfirmedCashInToday()
                run {
                    val entered = CountDownLatch(1)
                    val release = CountDownLatch(1)
                    queryEntered.set(entered)
                    allowQueryFinish.set(release)
                    pauseTableMatch.set("FROM PAYMENTS")

                    val activeCashJob = async(Dispatchers.IO) { repo.getConfirmedCashInToday() }
                    try {
                        assertTrue(entered.await(5, TimeUnit.SECONDS))
                        assertEquals(1, coordinator.activeOperationCount)

                        val maintEntered = CompletableDeferred<Unit>()
                        val maintJob = launch(start = CoroutineStart.UNDISPATCHED) {
                            coordinator.withMaintenance(timeoutMillis = 5_000L) {
                                assertEquals(0, coordinator.activeOperationCount)
                                maintEntered.complete(Unit)
                            }
                        }
                        assertEquals(DatabaseMaintenancePhase.DRAINING, coordinator.maintenanceState.value.phase)
                        assertFalse(maintEntered.isCompleted)

                        release.countDown()
                        assertEquals(HomeDashboardReadResult.Success(120_000L), activeCashJob.await())

                        maintEntered.await()
                        maintJob.join()
                        assertEquals(DatabaseMaintenancePhase.IDLE, coordinator.maintenanceState.value.phase)
                        assertEquals(0, coordinator.activeOperationCount)
                        assertEquals(0, sessionStore.activeMutationLeaseCount())
                    } finally {
                        release.countDown()
                        pauseTableMatch.set(null)
                    }
                }

                // Part B: DRAINING waits for active getOrdersCreatedTodayCount()
                run {
                    val entered = CountDownLatch(1)
                    val release = CountDownLatch(1)
                    queryEntered.set(entered)
                    allowQueryFinish.set(release)
                    pauseTableMatch.set("FROM ORDERS")

                    val activeCountJob = async(Dispatchers.IO) { repo.getOrdersCreatedTodayCount() }
                    try {
                        assertTrue(entered.await(5, TimeUnit.SECONDS))
                        assertEquals(1, coordinator.activeOperationCount)

                        val maintEntered = CompletableDeferred<Unit>()
                        val maintJob = launch(start = CoroutineStart.UNDISPATCHED) {
                            coordinator.withMaintenance(timeoutMillis = 5_000L) {
                                assertEquals(0, coordinator.activeOperationCount)
                                maintEntered.complete(Unit)
                            }
                        }
                        assertEquals(DatabaseMaintenancePhase.DRAINING, coordinator.maintenanceState.value.phase)
                        assertFalse(maintEntered.isCompleted)

                        release.countDown()
                        assertEquals(HomeDashboardReadResult.Success(2), activeCountJob.await())

                        maintEntered.await()
                        maintJob.join()
                        assertEquals(DatabaseMaintenancePhase.IDLE, coordinator.maintenanceState.value.phase)
                        assertEquals(0, coordinator.activeOperationCount)
                        assertEquals(0, sessionStore.activeMutationLeaseCount())
                    } finally {
                        release.countDown()
                        pauseTableMatch.set(null)
                    }
                }

                // Part C: During DRAINING (stateLock free via independent DB lease holder), incoming dashboard reads are rejected
                run {
                    val holderEntered = CompletableDeferred<Unit>()
                    val releaseHolder = CompletableDeferred<Unit>()
                    val holderJob = launch(Dispatchers.IO) {
                        coordinator.withDatabaseOperation {
                            holderEntered.complete(Unit)
                            releaseHolder.await()
                        }
                    }
                    try {
                        holderEntered.await()
                        assertEquals(1, coordinator.activeOperationCount)

                        val maintEntered = CompletableDeferred<Unit>()
                        val maintJob = launch(start = CoroutineStart.UNDISPATCHED) {
                            coordinator.withMaintenance(timeoutMillis = 5_000L) {
                                assertEquals(0, coordinator.activeOperationCount)
                                maintEntered.complete(Unit)
                            }
                        }
                        assertEquals(DatabaseMaintenancePhase.DRAINING, coordinator.maintenanceState.value.phase)
                        assertFalse(maintEntered.isCompleted)

                        incomingSqlCount.set(0)
                        trackIncomingSql.set(true)
                        assertThrowsMaintenanceInProgress { repo.getConfirmedCashInToday() }
                        assertThrowsMaintenanceInProgress { repo.getOrdersCreatedTodayCount() }
                        trackIncomingSql.set(false)
                        assertEquals(0, incomingSqlCount.get())
                        assertEquals(1, coordinator.activeOperationCount)
                        assertEquals(0, sessionStore.activeMutationLeaseCount())
                        assertFalse(maintEntered.isCompleted)

                        releaseHolder.complete(Unit)
                        holderJob.join()
                        maintEntered.await()
                        maintJob.join()
                        assertEquals(DatabaseMaintenancePhase.IDLE, coordinator.maintenanceState.value.phase)
                        assertEquals(0, coordinator.activeOperationCount)
                        assertEquals(0, sessionStore.activeMutationLeaseCount())
                    } finally {
                        releaseHolder.complete(Unit)
                        trackIncomingSql.set(false)
                    }
                }
            } finally {
                allowQueryFinish.get()?.countDown()
                pauseTableMatch.set(null)
                trackIncomingSql.set(false)
                db.close()
            }
        }
    }

    @Test
    fun `M6_01B_13_cancellation_pre_io_and_during_active_query_releases_db_and_session_leases`() = runBlocking {
        withTimeout(15_000L) {
            // 1. Pre-IO cancellation releases session lease and never acquires DB lease
            val dispatchEntered = CompletableDeferred<Unit>()
            val pendingDispatch = AtomicReference<Runnable?>(null)
            val pausedDispatcher = object : CoroutineDispatcher() {
                override fun dispatch(context: CoroutineContext, block: Runnable) {
                    pendingDispatch.set(block)
                    dispatchEntered.complete(Unit)
                }
            }
            val preIoDb = PaymentTestFixture.openInMemoryDb(context)
            try {
                val preIoSession = ProcessAuthSessionStore()
                preIoSession.markAuthenticated("biz-pre-io", "owner-pre-io", UserRole.OWNER)
                val preIoCoord = DatabaseOperationCoordinator(isMainThread = { false })
                val preIoRepo = HomeDashboardRepositoryImpl(
                    database = preIoDb,
                    sessionStore = preIoSession,
                    databaseOperationCoordinator = preIoCoord,
                    ioDispatcher = pausedDispatcher
                )

                val cancelledJob = launch(start = CoroutineStart.UNDISPATCHED) {
                    preIoRepo.getConfirmedCashInToday()
                }
                dispatchEntered.await()
                assertEquals(1, preIoSession.activeMutationLeaseCount())
                assertEquals(0, preIoCoord.activeOperationCount)

                cancelledJob.cancel()
                pendingDispatch.get()?.run()
                cancelledJob.join()
                assertTrue(cancelledJob.isCancelled)
                assertEquals(0, preIoSession.activeMutationLeaseCount())
                assertEquals(0, preIoCoord.activeOperationCount)
            } finally {
                preIoDb.close()
            }

            // 2. Cancellation during active dashboard SQL unblocks draining maintenance and releases all leases
            val coordinator = DatabaseOperationCoordinator(isMainThread = { false })
            val pauseCancelSelect = AtomicBoolean(false)
            val selectEntered = CountDownLatch(1)
            val allowSelectFinish = CountDownLatch(1)
            val activeOpRef = AtomicReference<Job?>(null)

            val db = PaymentTestFixture.openInMemoryDb(
                context = context,
                queryCallback = RoomDatabase.QueryCallback { sqlQuery, _ ->
                    val normalized = sqlQuery.replace(Regex("\\s+"), " ").uppercase()
                    if (pauseCancelSelect.get() &&
                        normalized.contains("SELECT") &&
                        normalized.contains("FROM PAYMENTS")
                    ) {
                        pauseCancelSelect.set(false)
                        selectEntered.countDown()
                        allowSelectFinish.await(5, TimeUnit.SECONDS)
                    }
                }
            )
            try {
                val sessionStore = ProcessAuthSessionStore()
                val tenant = PaymentTestFixture.seedStandardPaymentTenant(db, suffix = "cancel")
                sessionStore.markAuthenticated(tenant.businessId, tenant.ownerId, UserRole.OWNER, tenant.ownerSessionId)

                val repo = HomeDashboardRepositoryImpl(
                    database = db,
                    sessionStore = sessionStore,
                    databaseOperationCoordinator = coordinator,
                    ioDispatcher = Dispatchers.IO,
                    utcTimeProvider = { todayNoonJakarta }
                )

                pauseCancelSelect.set(true)
                val opJob = launch(Dispatchers.IO) {
                    repo.getConfirmedCashInToday()
                }
                activeOpRef.set(opJob)
                assertTrue(selectEntered.await(5, TimeUnit.SECONDS))
                assertEquals(1, coordinator.activeOperationCount)

                val maintEntered = CompletableDeferred<Unit>()
                val maintJob = launch(start = CoroutineStart.UNDISPATCHED) {
                    coordinator.withMaintenance(timeoutMillis = 5_000L) {
                        assertEquals(0, coordinator.activeOperationCount)
                        maintEntered.complete(Unit)
                    }
                }
                assertEquals(DatabaseMaintenancePhase.DRAINING, coordinator.maintenanceState.value.phase)

                opJob.cancel(CancellationException("simulated-cancel-in-dashboard-read"))
                allowSelectFinish.countDown()
                opJob.join()
                assertTrue(activeOpRef.get()!!.isCancelled)
                assertEquals(0, coordinator.activeOperationCount)
                assertEquals(0, sessionStore.activeMutationLeaseCount())

                maintEntered.await()
                maintJob.join()
                assertEquals(DatabaseMaintenancePhase.IDLE, coordinator.maintenanceState.value.phase)
            } finally {
                allowSelectFinish.countDown()
                activeOpRef.get()?.cancel()
                db.close()
            }
        }
    }

    @Test
    fun `M6_01B_13_database_errors_and_invalid_timezone_map_to_DatabaseFailure_and_release_all_leases`() = runBlocking {
        withTimeout(10_000L) {
            // 1. Closed DB -> DatabaseFailure with exact messages and zero leaked leases
            val closedDb = PaymentTestFixture.openInMemoryDb(context)
            closedDb.close()
            val closedSession = ProcessAuthSessionStore()
            closedSession.markAuthenticated("biz-closed", "owner-closed", UserRole.OWNER)
            val closedCoord = DatabaseOperationCoordinator(isMainThread = { false })
            val closedRepo = HomeDashboardRepositoryImpl(
                database = closedDb,
                sessionStore = closedSession,
                databaseOperationCoordinator = closedCoord,
                ioDispatcher = Dispatchers.IO,
                utcTimeProvider = { todayNoonJakarta }
            )

            val closedCash = closedRepo.getConfirmedCashInToday()
            assertEquals(
                HomeDashboardReadResult.DatabaseFailure("Gagal membaca uang masuk hari ini dari database lokal."),
                closedCash
            )
            assertEquals(0, closedCoord.activeOperationCount)
            assertEquals(0, closedSession.activeMutationLeaseCount())

            val closedOrders = closedRepo.getOrdersCreatedTodayCount()
            assertEquals(
                HomeDashboardReadResult.DatabaseFailure("Gagal membaca jumlah pesanan hari ini dari database lokal."),
                closedOrders
            )
            assertEquals(0, closedCoord.activeOperationCount)
            assertEquals(0, closedSession.activeMutationLeaseCount())

            // Coordinator remains reusable after DB failures
            var maintOk = false
            closedCoord.withMaintenance(timeoutMillis = 2_000L) { maintOk = true }
            assertTrue(maintOk)

            // 2. Invalid business_timezone -> DatabaseFailure("Zona waktu bisnis tidak valid.") and zero leaked leases
            val tzDb = PaymentTestFixture.openInMemoryDb(context)
            try {
                val tzSession = ProcessAuthSessionStore()
                val tzCoord = DatabaseOperationCoordinator(isMainThread = { false })
                val tenant = PaymentTestFixture.seedStandardPaymentTenant(tzDb, suffix = "badtz")
                updateBusinessTimezone(tzDb, tenant.businessId, "Invalid/ZoneId")
                tzSession.markAuthenticated(tenant.businessId, tenant.ownerId, UserRole.OWNER, tenant.ownerSessionId)

                val tzRepo = HomeDashboardRepositoryImpl(
                    database = tzDb,
                    sessionStore = tzSession,
                    databaseOperationCoordinator = tzCoord,
                    ioDispatcher = Dispatchers.IO,
                    utcTimeProvider = { todayNoonJakarta }
                )

                assertEquals(
                    HomeDashboardReadResult.DatabaseFailure("Zona waktu bisnis tidak valid."),
                    tzRepo.getConfirmedCashInToday()
                )
                assertEquals(
                    HomeDashboardReadResult.DatabaseFailure("Zona waktu bisnis tidak valid."),
                    tzRepo.getOrdersCreatedTodayCount()
                )
                assertEquals(0, tzCoord.activeOperationCount)
                assertEquals(0, tzSession.activeMutationLeaseCount())
            } finally {
                tzDb.close()
            }
        }
    }

    @Test
    fun `M6_01B_13_session_invalidation_and_tenant_isolation_preserve_auth_results_and_release_leases`() = runBlocking {
        withTimeout(10_000L) {
            val coordinator = DatabaseOperationCoordinator(isMainThread = { false })
            val db = PaymentTestFixture.openInMemoryDb(context)
            try {
                val sessionStore = ProcessAuthSessionStore()
                val bizA = PaymentTestFixture.seedStandardPaymentTenant(db, suffix = "isoa")
                val bizB = PaymentTestFixture.seedStandardPaymentTenant(db, suffix = "isob")
                updateOrderCreatedAt(db, bizA.businessId, bizA.orderId, todayNoonJakarta)
                updateOrderCreatedAt(db, bizA.businessId, bizA.secondOrderId, todayStartJakarta - 1_000L)
                updateOrderCreatedAt(db, bizB.businessId, bizB.orderId, todayNoonJakarta)
                updateOrderCreatedAt(db, bizB.businessId, bizB.secondOrderId, todayNoonJakarta)

                sessionStore.markAuthenticated(bizA.businessId, bizA.ownerId, UserRole.OWNER, bizA.ownerSessionId)
                seedConfirmedCashPayment(db, sessionStore, bizA, "iso-a", todayNoonJakarta, 45_000L)
                sessionStore.markAuthenticated(bizB.businessId, bizB.ownerId, UserRole.OWNER, bizB.ownerSessionId)
                seedConfirmedCashPayment(db, sessionStore, bizB, "iso-b", todayNoonJakarta, 95_000L)

                val repo = HomeDashboardRepositoryImpl(
                    database = db,
                    sessionStore = sessionStore,
                    databaseOperationCoordinator = coordinator,
                    ioDispatcher = Dispatchers.IO,
                    utcTimeProvider = { todayNoonJakarta }
                )

                // 1. Tenant isolation
                sessionStore.markAuthenticated(bizA.businessId, bizA.ownerId, UserRole.OWNER, bizA.ownerSessionId)
                assertEquals(HomeDashboardReadResult.Success(45_000L), repo.getConfirmedCashInToday())
                assertEquals(HomeDashboardReadResult.Success(1), repo.getOrdersCreatedTodayCount())

                sessionStore.markAuthenticated(bizB.businessId, bizB.ownerId, UserRole.OWNER, bizB.ownerSessionId)
                assertEquals(HomeDashboardReadResult.Success(95_000L), repo.getConfirmedCashInToday())
                assertEquals(HomeDashboardReadResult.Success(2), repo.getOrdersCreatedTodayCount())

                // 2. Unauthenticated session -> AuthorizationFailure without DB lease
                sessionStore.clear()
                assertEquals(
                    HomeDashboardReadResult.AuthorizationFailure("Sesi pengguna tidak aktif."),
                    repo.getConfirmedCashInToday()
                )
                assertEquals(
                    HomeDashboardReadResult.AuthorizationFailure("Sesi pengguna tidak aktif."),
                    repo.getOrdersCreatedTodayCount()
                )
                assertEquals(0, coordinator.activeOperationCount)
                assertEquals(0, sessionStore.activeMutationLeaseCount())

                // 3. Concurrent CLEARED / REPLACED before executeWithVerifiedLease via paused dispatcher
                suspend fun verifyPreLeaseInvalidation(action: () -> Unit, expectedMessage: String) {
                    sessionStore.markAuthenticated(bizA.businessId, bizA.ownerId, UserRole.OWNER, bizA.ownerSessionId)
                    val d1 = CompletableDeferred<Unit>()
                    val r1 = AtomicReference<Runnable?>(null)
                    val p1 = object : CoroutineDispatcher() {
                        override fun dispatch(context: CoroutineContext, block: Runnable) {
                            r1.set(block)
                            d1.complete(Unit)
                        }
                    }
                    val repo1 = HomeDashboardRepositoryImpl(db, sessionStore, coordinator, p1) { todayNoonJakarta }
                    val cashDeferred = async(start = CoroutineStart.UNDISPATCHED) { repo1.getConfirmedCashInToday() }
                    d1.await()
                    action()
                    r1.get()?.run()
                    assertEquals(HomeDashboardReadResult.AuthorizationFailure(expectedMessage), cashDeferred.await())
                    assertEquals(0, coordinator.activeOperationCount)
                    assertEquals(0, sessionStore.activeMutationLeaseCount())

                    sessionStore.markAuthenticated(bizA.businessId, bizA.ownerId, UserRole.OWNER, bizA.ownerSessionId)
                    val d2 = CompletableDeferred<Unit>()
                    val r2 = AtomicReference<Runnable?>(null)
                    val p2 = object : CoroutineDispatcher() {
                        override fun dispatch(context: CoroutineContext, block: Runnable) {
                            r2.set(block)
                            d2.complete(Unit)
                        }
                    }
                    val repo2 = HomeDashboardRepositoryImpl(db, sessionStore, coordinator, p2) { todayNoonJakarta }
                    val countDeferred = async(start = CoroutineStart.UNDISPATCHED) { repo2.getOrdersCreatedTodayCount() }
                    d2.await()
                    action()
                    r2.get()?.run()
                    assertEquals(HomeDashboardReadResult.AuthorizationFailure(expectedMessage), countDeferred.await())
                    assertEquals(0, coordinator.activeOperationCount)
                    assertEquals(0, sessionStore.activeMutationLeaseCount())
                }

                verifyPreLeaseInvalidation(
                    action = { sessionStore.clear() },
                    expectedMessage = "Sesi pengguna telah berakhir."
                )
                verifyPreLeaseInvalidation(
                    action = {
                        sessionStore.markAuthenticated(bizA.businessId, bizA.ownerId, UserRole.OWNER, bizA.ownerSessionId)
                    },
                    expectedMessage = "Sesi pengguna telah berubah."
                )

                // 4. Locked session in SQLite -> AuthorizationFailure
                sessionStore.markAuthenticated(bizA.businessId, bizA.ownerId, UserRole.OWNER, bizA.ownerSessionId)
                db.openHelper.writableDatabase.execSQL(
                    "UPDATE user_sessions SET status = ?, locked_at = ? WHERE id = ?",
                    arrayOf<Any>(UserSessionStatus.LOCKED.name, todayNoonJakarta, bizA.ownerSessionId)
                )
                assertEquals(
                    HomeDashboardReadResult.AuthorizationFailure("Sesi pengguna tidak sah untuk membaca ringkasan."),
                    repo.getConfirmedCashInToday()
                )
                assertEquals(
                    HomeDashboardReadResult.AuthorizationFailure("Sesi pengguna tidak sah untuk membaca ringkasan."),
                    repo.getOrdersCreatedTodayCount()
                )
                assertEquals(0, coordinator.activeOperationCount)
                assertEquals(0, sessionStore.activeMutationLeaseCount())

                // 5. Inactive user / business -> AuthorizationFailure
                PaymentTestFixture.seedUser(db, "usr-off", bizA.businessId, UserRole.EMPLOYEE, UserStatus.INACTIVE)
                PaymentTestFixture.seedSession(db, "sess-off", bizA.businessId, "usr-off")
                sessionStore.markAuthenticated(bizA.businessId, "usr-off", UserRole.EMPLOYEE, "sess-off")
                assertTrue(repo.getConfirmedCashInToday() is HomeDashboardReadResult.AuthorizationFailure)
                assertTrue(repo.getOrdersCreatedTodayCount() is HomeDashboardReadResult.AuthorizationFailure)

                PaymentTestFixture.seedBusiness(db, "biz-inactive-home", status = BusinessStatus.INACTIVE)
                PaymentTestFixture.seedUser(db, "usr-biz-off", "biz-inactive-home", UserRole.OWNER, UserStatus.ACTIVE)
                sessionStore.markAuthenticated("biz-inactive-home", "usr-biz-off", UserRole.OWNER)
                assertTrue(repo.getConfirmedCashInToday() is HomeDashboardReadResult.AuthorizationFailure)
                assertTrue(repo.getOrdersCreatedTodayCount() is HomeDashboardReadResult.AuthorizationFailure)
                assertEquals(0, coordinator.activeOperationCount)
                assertEquals(0, sessionStore.activeMutationLeaseCount())
            } finally {
                db.close()
            }
        }
    }

    private suspend fun seedConfirmedCashPayment(
        db: AppDatabase,
        sessionStore: ProcessAuthSessionStore,
        tenant: PaymentTestFixture.PaymentTenantSeed,
        key: String,
        timestampMillis: Long,
        amount: Long
    ) {
        val paymentRepo = PaymentRepositoryImpl(
            database = db,
            sessionStore = sessionStore,
            documentNumberSequenceAllocator = DocumentNumberSequenceAllocator(db),
            databaseOperationCoordinator = DatabaseOperationCoordinator(isMainThread = { false }),
            ioDispatcher = Dispatchers.IO,
            utcTimeProvider = { timestampMillis }
        )
        val res = paymentRepo.createSettlementWithPayments(
            CreateSettlementWithPaymentsRequest(
                settlementIdempotencyKey = "stl-$key",
                components = listOf(
                    CreatePaymentComponentInput(
                        idempotencyKey = "cmp-$key",
                        paymentMethodId = tenant.cashMethodId,
                        financialAccountId = tenant.cashAccountId,
                        payerType = PaymentPayerType.CUSTOMER,
                        payerCustomerId = tenant.customerId,
                        receivedAmount = amount,
                        changeAmount = 0L,
                        allocations = PaymentAllocationsInput(
                            orderAllocations = listOf(OrderAllocationInput(tenant.orderId, amount))
                        )
                    )
                )
            )
        )
        assertTrue("Expected payment seed success, got $res", res is PaymentMutationResult.Success)
    }

    private fun updateOrderCreatedAt(db: AppDatabase, businessId: String, orderId: String, createdAt: Long) {
        db.openHelper.writableDatabase.execSQL(
            "UPDATE orders SET created_at = ? WHERE business_id = ? AND id = ?",
            arrayOf<Any>(createdAt, businessId, orderId)
        )
    }

    private fun updateBusinessTimezone(db: AppDatabase, businessId: String, timezoneId: String) {
        db.openHelper.writableDatabase.execSQL(
            "UPDATE businesses SET business_timezone = ? WHERE id = ?",
            arrayOf<Any>(timezoneId, businessId)
        )
    }

    private fun isDashboardScopedSql(sqlQuery: String): Boolean {
        val normalized = sqlQuery.replace(Regex("\\s+"), " ").trim().uppercase()
        if (normalized.contains("ROOM_TABLE_MODIFICATION_LOG")) return false
        return normalized.startsWith("BEGIN EXCLUSIVE") ||
            normalized.startsWith("BEGIN DEFERRED") ||
            normalized.startsWith("SAVEPOINT") ||
            normalized.contains("BUSINESSES") ||
            normalized.contains("USERS") ||
            normalized.contains("USER_SESSIONS") ||
            normalized.contains("PAYMENTS") ||
            normalized.contains("ORDERS")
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
