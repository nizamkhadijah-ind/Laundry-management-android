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
import com.nizamkhadijah.laundrymanagement.data.local.entity.CustomerEntity
import com.nizamkhadijah.laundrymanagement.data.local.entity.RegisteredDeviceEntity
import com.nizamkhadijah.laundrymanagement.data.local.entity.ServiceAdditionalFeeEntity
import com.nizamkhadijah.laundrymanagement.data.local.entity.ServiceCategoryEntity
import com.nizamkhadijah.laundrymanagement.data.local.entity.ServiceEntity
import com.nizamkhadijah.laundrymanagement.data.local.entity.UserEntity
import com.nizamkhadijah.laundrymanagement.data.local.entity.UserSessionEntity
import com.nizamkhadijah.laundrymanagement.domain.license.H2LicenseWriteRequest
import com.nizamkhadijah.laundrymanagement.domain.license.H2TestSigningFixture
import com.nizamkhadijah.laundrymanagement.domain.license.H2VerificationResult
import com.nizamkhadijah.laundrymanagement.domain.license.Rfc8785JcsCanonicalizer
import com.nizamkhadijah.laundrymanagement.domain.model.CatalogStatus
import com.nizamkhadijah.laundrymanagement.domain.model.CustomerStatus
import com.nizamkhadijah.laundrymanagement.domain.model.FeeApplicabilityScope
import com.nizamkhadijah.laundrymanagement.domain.model.FeeApplicationMode
import com.nizamkhadijah.laundrymanagement.domain.model.FeeCalculationType
import com.nizamkhadijah.laundrymanagement.domain.model.ServicePricingMode
import com.nizamkhadijah.laundrymanagement.domain.model.ServiceUnitCode
import com.nizamkhadijah.laundrymanagement.domain.model.UserRole
import com.nizamkhadijah.laundrymanagement.domain.model.UserSessionStatus
import com.nizamkhadijah.laundrymanagement.domain.model.UserStatus
import com.nizamkhadijah.laundrymanagement.domain.numbering.DocumentNumberSequenceAllocator
import com.nizamkhadijah.laundrymanagement.domain.order.CreatedOrder
import com.nizamkhadijah.laundrymanagement.domain.order.OrderCanonicalPayloadHasher
import com.nizamkhadijah.laundrymanagement.domain.order.OrderCreateItemInput
import com.nizamkhadijah.laundrymanagement.domain.order.OrderCreateRequest
import com.nizamkhadijah.laundrymanagement.domain.order.OrderCreationCalculator
import com.nizamkhadijah.laundrymanagement.domain.order.OrderCreationResult
import com.nizamkhadijah.laundrymanagement.domain.order.OrderDetailResult
import com.nizamkhadijah.laundrymanagement.domain.order.OrderItemWeightInput
import com.nizamkhadijah.laundrymanagement.domain.order.OrderListResult
import com.nizamkhadijah.laundrymanagement.domain.order.OrderStatus
import com.nizamkhadijah.laundrymanagement.domain.order.PaymentStatus
import com.nizamkhadijah.laundrymanagement.domain.partner.E13TestSigningFixture
import com.nizamkhadijah.laundrymanagement.domain.partner.PartnerClock
import com.nizamkhadijah.laundrymanagement.domain.partner.PartnerCreditRuleBusinessValidator
import com.nizamkhadijah.laundrymanagement.domain.partner.PartnerProgramRule
import com.nizamkhadijah.laundrymanagement.domain.partner.PartnerRuleResult
import com.nizamkhadijah.laundrymanagement.domain.partner.PartnerTestSigningFixture
import com.nizamkhadijah.laundrymanagement.domain.security.PinHasher
import com.nizamkhadijah.laundrymanagement.domain.security.ProcessAuthSessionStore
import java.lang.reflect.InvocationTargetException
import java.security.KeyPair
import java.util.Collections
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
class OrderReadRepositoryCoordinatorTest {

    private lateinit var context: Context
    private val jcs = Rfc8785JcsCanonicalizer()
    private val pinHasher = PinHasher.createForTesting(defaultIterations = 10_000, minAllowedIterations = 10_000)

    private lateinit var h2KeyId: String
    private lateinit var h2KeyPair: KeyPair
    private lateinit var e13KeyId: String
    private lateinit var e13KeyPair: KeyPair

    private val baseUtcMillis = E13TestSigningFixture.utcMillis(2025, 4, 1, 9, 0, 0)
    private val bizId = "biz-read-coord"
    private val otherBizId = "biz-read-other"
    private val ownerId = "usr-read-owner"
    private val otherOwnerId = "usr-read-other"
    private val ownerSessionId = "sess-read-owner"
    private val deviceId = "dev-read-1"
    private val customerId = "cust-read-1"
    private val svcKgId = "svc-read-kg"
    private val feeOrderId = "fee-read-pack"

    private val contractedRuleValidator = object : PartnerCreditRuleBusinessValidator {
        override fun validateCreditRuleForOperation(rule: PartnerProgramRule): PartnerRuleResult<PartnerProgramRule> =
            PartnerRuleResult.Verified(rule)
    }

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
        h2KeyId = "ord-read-h2"
        h2KeyPair = H2TestSigningFixture.generateP256KeyPair()
        e13KeyId = "ord-read-e13"
        e13KeyPair = E13TestSigningFixture.generateKeyPair()
    }

    @After
    fun tearDown() {
        val app = context as ZamiraWashApplication
        app.appContainer.processAuthSessionStore.clear()
    }

    @Test
    fun `M6_01B_12_constructor_requires_explicit_databaseOperationCoordinator_without_default`() {
        val nonSyntheticConstructors = OrderReadRepositoryImpl::class.java.declaredConstructors
            .filterNot { it.isSynthetic }
        assertEquals(
            "Expected exactly one non-synthetic constructor on OrderReadRepositoryImpl",
            1,
            nonSyntheticConstructors.size
        )
        val primaryConstructor = nonSyntheticConstructors.single()
        assertTrue(
            "Primary constructor must require DatabaseOperationCoordinator",
            primaryConstructor.parameterTypes.contains(DatabaseOperationCoordinator::class.java)
        )

        val syntheticBridge = OrderReadRepositoryImpl::class.java.declaredConstructors
            .singleOrNull { it.isSynthetic }
        assertNotNull("Expected synthetic \$default constructor bridge", syntheticBridge)

        val db = createInMemoryDb()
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
    fun `M6_01B_12_appContainer_injects_singleton_coordinator_into_orderReadRepository`() = runBlocking {
        withTimeout(10_000L) {
            val app = context as ZamiraWashApplication
            val container = app.appContainer
            container.processAuthSessionStore.markAuthenticated(
                businessId = "biz-singleton-read",
                userId = "owner-singleton-read",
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

                assertThrowsMaintenanceInProgress { container.orderReadRepository.listOrders() }
                assertThrowsMaintenanceInProgress { container.orderReadRepository.getOrderDetail("ord-1") }
                assertEquals(0, container.processAuthSessionStore.activeMutationLeaseCount())

                // Same singleton coordinator gates previously integrated repositories
                assertThrowsMaintenanceInProgress { container.businessRepository.hasPrimaryBusiness() }
                assertThrowsMaintenanceInProgress { container.orderCreationRepository.createOrder(defaultRequest("singleton-check", "biz-singleton-read")) }
                assertThrowsMaintenanceInProgress { container.userSessionRepository.getSessionById("sess-singleton") }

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
    fun `M6_01B_12_listOrders_and_getOrderDetail_run_all_sql_inside_single_db_lease_and_single_tx`() = runBlocking {
        withTimeout(10_000L) {
            val coordinator = DatabaseOperationCoordinator(isMainThread = { false })
            val captureSql = AtomicBoolean(false)
            val observedActiveCounts = Collections.synchronizedList(mutableListOf<Pair<String, Int>>())
            val beginTransactionCount = AtomicInteger(0)
            val savepointCount = AtomicInteger(0)

            val db = createInMemoryDb { sql ->
                if (captureSql.get()) {
                    observedActiveCounts.add(sql to coordinator.activeOperationCount)
                    val upper = sql.trim().uppercase()
                    if (upper.startsWith("BEGIN EXCLUSIVE") || upper.startsWith("BEGIN DEFERRED")) {
                        beginTransactionCount.incrementAndGet()
                    }
                    if (upper.startsWith("SAVEPOINT")) {
                        savepointCount.incrementAndGet()
                    }
                }
            }
            try {
                val sessionStore = ProcessAuthSessionStore()
                seedTenantData(db)
                seedH2License(db)
                sessionStore.markAuthenticated(bizId, ownerId, UserRole.OWNER, ownerSessionId, deviceId)

                val created1 = createSampleOrder(db, sessionStore, coordinator, "ord-read-1")
                val created2 = createSampleOrder(db, sessionStore, coordinator, "ord-read-2")

                val repo = OrderReadRepositoryImpl(
                    database = db,
                    sessionStore = sessionStore,
                    databaseOperationCoordinator = coordinator,
                    ioDispatcher = Dispatchers.IO
                )

                fun assertSingleLeaseAndSingleTx(label: String) {
                    assertTrue("Expected SQL statements during $label", observedActiveCounts.isNotEmpty())
                    assertTrue(
                        "All SQL in $label must run with activeOperationCount == 1, got $observedActiveCounts",
                        observedActiveCounts.all { it.second == 1 }
                    )
                    assertEquals(
                        "Expected single Room transaction for $label",
                        1,
                        beginTransactionCount.get()
                    )
                    assertEquals("Expected zero nested SAVEPOINTs in $label", 0, savepointCount.get())
                    assertEquals("DB lease must be released after $label", 0, coordinator.activeOperationCount)
                    assertEquals("Session lease must be released after $label", 0, sessionStore.activeMutationLeaseCount())
                }

                // 1. listOrders (including limit/offset coercion behavior)
                observedActiveCounts.clear()
                beginTransactionCount.set(0)
                savepointCount.set(0)
                captureSql.set(true)
                val listRes = repo.listOrders(limit = 500, offset = -10)
                captureSql.set(false)

                assertTrue("Expected OrderListResult.Success, got $listRes", listRes is OrderListResult.Success)
                val orders = (listRes as OrderListResult.Success).orders
                assertEquals(2, orders.size)
                assertTrue(orders.all { it.businessId == bizId && it.customerName == "Pelanggan Read" && it.itemCount == 1 })
                assertEquals(OrderStatus.RECEIVED, orders.first().orderStatus)
                assertEquals(PaymentStatus.UNPAID, orders.first().paymentStatus)
                assertTrue(
                    "Expected parameterized LIMIT ? OFFSET ? query, got ${observedActiveCounts.map { it.first }}",
                    observedActiveCounts.any {
                        val normalized = it.first.replace(Regex("\\s+"), " ").uppercase()
                        normalized.contains("FROM ORDERS") && normalized.contains("LIMIT ? OFFSET ?")
                    }
                )
                assertSingleLeaseAndSingleTx("listOrders")

                // Verify lower-bound coercion (limit <= 0 -> 1, offset < 0 -> 0) and pagination
                val clampedMin = repo.listOrders(limit = 0, offset = -5)
                val pageTwo = repo.listOrders(limit = 1, offset = 1)
                assertTrue(clampedMin is OrderListResult.Success && clampedMin.orders.size == 1)
                assertTrue(pageTwo is OrderListResult.Success && pageTwo.orders.size == 1)
                assertTrue(
                    (clampedMin as OrderListResult.Success).orders.single().id !=
                        (pageTwo as OrderListResult.Success).orders.single().id
                )

                // 2. getOrderDetail (found)
                observedActiveCounts.clear()
                beginTransactionCount.set(0)
                savepointCount.set(0)
                captureSql.set(true)
                val detailRes = repo.getOrderDetail(created1.id)
                captureSql.set(false)

                assertTrue("Expected OrderDetailResult.Success, got $detailRes", detailRes is OrderDetailResult.Success)
                val detail = (detailRes as OrderDetailResult.Success).detail
                assertEquals(created1.id, detail.id)
                assertEquals(created1.orderNumber, detail.orderNumber)
                assertEquals("Pelanggan Read", detail.customerName)
                assertEquals(1, detail.items.size)
                assertEquals(1, detail.adjustments.size)
                assertSingleLeaseAndSingleTx("getOrderDetail(found)")

                // 3. getOrderDetail (blank / missing -> OrderNotFound under single DB lease)
                observedActiveCounts.clear()
                beginTransactionCount.set(0)
                savepointCount.set(0)
                captureSql.set(true)
                val missingRes = repo.getOrderDetail("missing-id-${created2.id}")
                captureSql.set(false)

                assertEquals(OrderDetailResult.OrderNotFound, missingRes)
                assertSingleLeaseAndSingleTx("getOrderDetail(notFound)")

                observedActiveCounts.clear()
                beginTransactionCount.set(0)
                savepointCount.set(0)
                captureSql.set(true)
                val blankRes = repo.getOrderDetail("   ")
                captureSql.set(false)

                assertEquals(OrderDetailResult.OrderNotFound, blankRes)
                assertSingleLeaseAndSingleTx("getOrderDetail(blank)")
            } finally {
                captureSql.set(false)
                db.close()
            }
        }
    }

    @Test
    fun `M6_01B_12_maintenance_active_rejects_both_operations_with_zero_sql_and_resumes_afterwards`() = runBlocking {
        withTimeout(10_000L) {
            val coordinator = DatabaseOperationCoordinator(isMainThread = { false })
            val sqlCount = AtomicInteger(0)
            val trackSql = AtomicBoolean(false)
            val db = createInMemoryDb { _ ->
                if (trackSql.get()) {
                    sqlCount.incrementAndGet()
                }
            }
            try {
                val sessionStore = ProcessAuthSessionStore()
                seedTenantData(db)
                seedH2License(db)
                sessionStore.markAuthenticated(bizId, ownerId, UserRole.OWNER, ownerSessionId, deviceId)
                val created = createSampleOrder(db, sessionStore, coordinator, "ord-maint-1")

                val repo = OrderReadRepositoryImpl(
                    database = db,
                    sessionStore = sessionStore,
                    databaseOperationCoordinator = coordinator,
                    ioDispatcher = Dispatchers.IO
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
                assertThrowsMaintenanceInProgress { repo.listOrders() }
                assertThrowsMaintenanceInProgress { repo.getOrderDetail(created.id) }
                assertThrowsMaintenanceInProgress { repo.getOrderDetail("   ") }
                trackSql.set(false)

                assertEquals("Zero SQL queries must execute during active maintenance", 0, sqlCount.get())
                assertEquals(0, coordinator.activeOperationCount)
                assertEquals(0, sessionStore.activeMutationLeaseCount())

                releaseMaint.complete(Unit)
                maintJob.join()
                assertEquals(DatabaseMaintenancePhase.IDLE, coordinator.maintenanceState.value.phase)

                val listAfter = repo.listOrders()
                val detailAfter = repo.getOrderDetail(created.id)
                assertTrue("listOrders must resume after maintenance, got $listAfter", listAfter is OrderListResult.Success)
                assertEquals(1, (listAfter as OrderListResult.Success).orders.size)
                assertTrue("getOrderDetail must resume after maintenance, got $detailAfter", detailAfter is OrderDetailResult.Success)
                assertEquals(created.id, (detailAfter as OrderDetailResult.Success).detail.id)
                assertEquals(0, coordinator.activeOperationCount)
                assertEquals(0, sessionStore.activeMutationLeaseCount())
            } finally {
                trackSql.set(false)
                db.close()
            }
        }
    }

    @Test
    fun `M6_01B_12_draining_waits_for_active_listOrders_and_getOrderDetail_and_rejects_new_reads`() = runBlocking {
        withTimeout(10_000L) {
            val coordinator = DatabaseOperationCoordinator(isMainThread = { false })
            val pauseNextOrderSelect = AtomicBoolean(false)
            val selectEntered = AtomicReference<CountDownLatch?>(null)
            val allowSelectFinish = AtomicReference<CountDownLatch?>(null)
            val incomingSqlCount = AtomicInteger(0)
            val trackIncomingSql = AtomicBoolean(false)

            val db = createInMemoryDb { sql ->
                val upper = sql.uppercase()
                if (pauseNextOrderSelect.get() && upper.contains("SELECT") && upper.contains("FROM ORDERS")) {
                    pauseNextOrderSelect.set(false)
                    selectEntered.get()?.countDown()
                    val gate = allowSelectFinish.get()
                    check(gate != null && gate.await(5, TimeUnit.SECONDS)) {
                        "Timed out waiting inside active order read query"
                    }
                } else if (trackIncomingSql.get() && upper.let { it.contains("ORDERS") || it.contains("BUSINESSES") }) {
                    incomingSqlCount.incrementAndGet()
                }
            }
            try {
                val sessionStore = ProcessAuthSessionStore()
                seedTenantData(db)
                seedH2License(db)
                sessionStore.markAuthenticated(bizId, ownerId, UserRole.OWNER, ownerSessionId, deviceId)
                val created = createSampleOrder(db, sessionStore, coordinator, "ord-drain-1")

                val repo = OrderReadRepositoryImpl(
                    database = db,
                    sessionStore = sessionStore,
                    databaseOperationCoordinator = coordinator,
                    ioDispatcher = Dispatchers.IO
                )

                // Part A: DRAINING waits for active listOrders (note: stateLock is held while executeWithVerifiedLease is paused)
                run {
                    val entered = CountDownLatch(1)
                    val release = CountDownLatch(1)
                    selectEntered.set(entered)
                    allowSelectFinish.set(release)
                    pauseNextOrderSelect.set(true)

                    val activeListJob = async(Dispatchers.IO) { repo.listOrders() }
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
                        val res = activeListJob.await()
                        assertTrue(res is OrderListResult.Success && res.orders.size == 1)

                        maintEntered.await()
                        maintJob.join()
                        assertEquals(DatabaseMaintenancePhase.IDLE, coordinator.maintenanceState.value.phase)
                        assertEquals(0, coordinator.activeOperationCount)
                        assertEquals(0, sessionStore.activeMutationLeaseCount())
                    } finally {
                        release.countDown()
                        pauseNextOrderSelect.set(false)
                        trackIncomingSql.set(false)
                    }
                }

                // Part B: DRAINING waits for active getOrderDetail
                run {
                    val entered = CountDownLatch(1)
                    val release = CountDownLatch(1)
                    selectEntered.set(entered)
                    allowSelectFinish.set(release)
                    pauseNextOrderSelect.set(true)

                    val activeDetailJob = async(Dispatchers.IO) { repo.getOrderDetail(created.id) }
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
                        val res = activeDetailJob.await()
                        assertTrue(res is OrderDetailResult.Success && res.detail.id == created.id)

                        maintEntered.await()
                        maintJob.join()
                        assertEquals(DatabaseMaintenancePhase.IDLE, coordinator.maintenanceState.value.phase)
                        assertEquals(0, coordinator.activeOperationCount)
                        assertEquals(0, sessionStore.activeMutationLeaseCount())
                    } finally {
                        release.countDown()
                        pauseNextOrderSelect.set(false)
                        trackIncomingSql.set(false)
                    }
                }

                // Part C: During DRAINING (with ProcessAuthSessionStore.stateLock free), incoming listOrders and getOrderDetail
                // fail immediately with DatabaseMaintenanceInProgressException, 0 SQL, and 0 leaked session leases.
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
                        assertThrowsMaintenanceInProgress { repo.listOrders() }
                        assertThrowsMaintenanceInProgress { repo.getOrderDetail(created.id) }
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
                allowSelectFinish.get()?.countDown()
                trackIncomingSql.set(false)
                db.close()
            }
        }
    }

    @Test
    fun `M6_01B_12_cancellation_pre_io_and_during_active_query_releases_db_and_session_leases`() = runBlocking {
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
            val preIoDb = createInMemoryDb()
            try {
                val preIoSession = ProcessAuthSessionStore()
                preIoSession.markAuthenticated(bizId, ownerId, UserRole.OWNER, ownerSessionId, deviceId)
                val preIoCoord = DatabaseOperationCoordinator(isMainThread = { false })
                val preIoRepo = OrderReadRepositoryImpl(
                    database = preIoDb,
                    sessionStore = preIoSession,
                    databaseOperationCoordinator = preIoCoord,
                    ioDispatcher = pausedDispatcher
                )

                val cancelledListJob = launch(start = CoroutineStart.UNDISPATCHED) {
                    preIoRepo.listOrders()
                }
                dispatchEntered.await()
                assertEquals(1, preIoSession.activeMutationLeaseCount())
                assertEquals(0, preIoCoord.activeOperationCount)

                cancelledListJob.cancel()
                pendingDispatch.get()?.run()
                cancelledListJob.join()
                assertTrue(cancelledListJob.isCancelled)
                assertEquals(0, preIoSession.activeMutationLeaseCount())
                assertEquals(0, preIoCoord.activeOperationCount)
            } finally {
                preIoDb.close()
            }

            // 2. Cancellation during active read SQL unblocks draining maintenance and leaks 0 leases
            val coordinator = DatabaseOperationCoordinator(isMainThread = { false })
            val pauseCancelSelect = AtomicBoolean(false)
            val selectEntered = CountDownLatch(1)
            val allowSelectFinish = CountDownLatch(1)
            val activeOpRef = AtomicReference<Job?>(null)

            val db = createInMemoryDb { sql ->
                val upper = sql.uppercase()
                if (pauseCancelSelect.get() && upper.contains("SELECT") && upper.contains("FROM ORDERS")) {
                    pauseCancelSelect.set(false)
                    selectEntered.countDown()
                    check(allowSelectFinish.await(5, TimeUnit.SECONDS)) {
                        "Timed out waiting for cancel SELECT gate"
                    }
                }
            }
            try {
                val sessionStore = ProcessAuthSessionStore()
                seedTenantData(db)
                seedH2License(db)
                sessionStore.markAuthenticated(bizId, ownerId, UserRole.OWNER, ownerSessionId, deviceId)
                val created = createSampleOrder(db, sessionStore, coordinator, "ord-cancel-1")

                val repo = OrderReadRepositoryImpl(
                    database = db,
                    sessionStore = sessionStore,
                    databaseOperationCoordinator = coordinator,
                    ioDispatcher = Dispatchers.IO
                )

                pauseCancelSelect.set(true)
                val opJob = launch(Dispatchers.IO) {
                    repo.getOrderDetail(created.id)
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

                opJob.cancel(CancellationException("simulated-cancel-in-order-read"))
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
                db.close()
            }
        }
    }

    @Test
    fun `M6_01B_12_database_errors_map_to_DatabaseError_and_release_all_leases`() = runBlocking {
        withTimeout(10_000L) {
            // 1. Closed DB / SQLite failure -> DatabaseError and zero leaked leases
            val closedDb = createInMemoryDb()
            closedDb.close()
            val closedSession = ProcessAuthSessionStore()
            closedSession.markAuthenticated(bizId, ownerId, UserRole.OWNER, ownerSessionId, deviceId)
            val closedCoord = DatabaseOperationCoordinator(isMainThread = { false })
            val closedRepo = OrderReadRepositoryImpl(
                database = closedDb,
                sessionStore = closedSession,
                databaseOperationCoordinator = closedCoord,
                ioDispatcher = Dispatchers.IO
            )

            val closedList = closedRepo.listOrders()
            assertTrue("Expected DatabaseError on closed DB listOrders, got $closedList", closedList is OrderListResult.DatabaseError)
            assertEquals(0, closedCoord.activeOperationCount)
            assertEquals(0, closedSession.activeMutationLeaseCount())

            val closedDetail = closedRepo.getOrderDetail("ord-1")
            assertTrue("Expected DatabaseError on closed DB getOrderDetail, got $closedDetail", closedDetail is OrderDetailResult.DatabaseError)
            assertEquals(0, closedCoord.activeOperationCount)
            assertEquals(0, closedSession.activeMutationLeaseCount())

            // Coordinator remains reusable for maintenance after DB errors
            var maintOk = false
            closedCoord.withMaintenance(timeoutMillis = 2_000L) { maintOk = true }
            assertTrue(maintOk)

            // 2. Corrupted enum status in SQLite -> IllegalArgumentException mapped to DatabaseError with exact messages
            val corruptDb = Room.inMemoryDatabaseBuilder(context, AppDatabase::class.java)
                .allowMainThreadQueries()
                .setQueryExecutor { it.run() }
                .setTransactionExecutor { it.run() }
                .build()
            try {
                val corruptSession = ProcessAuthSessionStore()
                val corruptCoord = DatabaseOperationCoordinator(isMainThread = { false })
                seedTenantData(corruptDb)
                seedH2License(corruptDb)
                corruptSession.markAuthenticated(bizId, ownerId, UserRole.OWNER, ownerSessionId, deviceId)
                val created = createSampleOrder(corruptDb, corruptSession, corruptCoord, "ord-corrupt-1")

                corruptDb.openHelper.writableDatabase.execSQL(
                    "UPDATE orders SET order_status = 'CORRUPT_STATUS' WHERE id = ?",
                    arrayOf(created.id)
                )

                val corruptRepo = OrderReadRepositoryImpl(
                    database = corruptDb,
                    sessionStore = corruptSession,
                    databaseOperationCoordinator = corruptCoord,
                    ioDispatcher = Dispatchers.IO
                )

                val listErr = corruptRepo.listOrders()
                assertTrue("Expected DatabaseError on corrupt status in listOrders, got $listErr", listErr is OrderListResult.DatabaseError)
                assertEquals(
                    "Data status pesanan tidak valid pada basis data lokal.",
                    (listErr as OrderListResult.DatabaseError).message
                )
                assertTrue(listErr.cause is IllegalArgumentException)
                assertEquals(0, corruptCoord.activeOperationCount)
                assertEquals(0, corruptSession.activeMutationLeaseCount())

                val detailErr = corruptRepo.getOrderDetail(created.id)
                assertTrue("Expected DatabaseError on corrupt status in getOrderDetail, got $detailErr", detailErr is OrderDetailResult.DatabaseError)
                assertEquals(
                    "Data detail pesanan tidak valid pada basis data lokal.",
                    (detailErr as OrderDetailResult.DatabaseError).message
                )
                assertTrue(detailErr.cause is IllegalArgumentException)
                assertEquals(0, corruptCoord.activeOperationCount)
                assertEquals(0, corruptSession.activeMutationLeaseCount())
            } finally {
                corruptDb.close()
            }
        }
    }

    @Test
    fun `M6_01B_12_session_invalidation_and_tenant_isolation_preserve_auth_statuses_and_release_leases`() = runBlocking {
        withTimeout(10_000L) {
            val coordinator = DatabaseOperationCoordinator(isMainThread = { false })
            val db = createInMemoryDb()
            try {
                val sessionStore = ProcessAuthSessionStore()
                seedTenantData(db)
                seedSecondBusiness(db)
                seedH2License(db)
                sessionStore.markAuthenticated(bizId, ownerId, UserRole.OWNER, ownerSessionId, deviceId)
                val created = createSampleOrder(db, sessionStore, coordinator, "ord-auth-1")

                val repo = OrderReadRepositoryImpl(
                    database = db,
                    sessionStore = sessionStore,
                    databaseOperationCoordinator = coordinator,
                    ioDispatcher = Dispatchers.IO
                )

                // 1. Unauthenticated session returns UnauthenticatedSession without DB lease
                sessionStore.clear()
                assertEquals(OrderListResult.UnauthenticatedSession, repo.listOrders())
                assertEquals(OrderDetailResult.UnauthenticatedSession, repo.getOrderDetail(created.id))
                assertEquals(0, coordinator.activeOperationCount)
                assertEquals(0, sessionStore.activeMutationLeaseCount())

                // 2. Concurrent CLEARED / REPLACED before executeWithVerifiedLease via paused dispatcher
                suspend fun testPreLeaseInvalidation(action: () -> Unit, expectedList: OrderListResult, expectedDetail: OrderDetailResult) {
                    sessionStore.markAuthenticated(bizId, ownerId, UserRole.OWNER, ownerSessionId, deviceId)
                    val dispatchEntered = CompletableDeferred<Unit>()
                    val pendingDispatch = AtomicReference<Runnable?>(null)
                    val pausedDispatcher = object : CoroutineDispatcher() {
                        override fun dispatch(context: CoroutineContext, block: Runnable) {
                            pendingDispatch.set(block)
                            dispatchEntered.complete(Unit)
                        }
                    }
                    val pausedRepo = OrderReadRepositoryImpl(db, sessionStore, coordinator, pausedDispatcher)

                    val listDeferred = async(start = CoroutineStart.UNDISPATCHED) { pausedRepo.listOrders() }
                    dispatchEntered.await()
                    action()
                    pendingDispatch.get()?.run()
                    assertEquals(expectedList, listDeferred.await())
                    assertEquals(0, coordinator.activeOperationCount)
                    assertEquals(0, sessionStore.activeMutationLeaseCount())

                    // Same for getOrderDetail
                    sessionStore.markAuthenticated(bizId, ownerId, UserRole.OWNER, ownerSessionId, deviceId)
                    val dispatch2 = CompletableDeferred<Unit>()
                    val pending2 = AtomicReference<Runnable?>(null)
                    val pausedDispatcher2 = object : CoroutineDispatcher() {
                        override fun dispatch(context: CoroutineContext, block: Runnable) {
                            pending2.set(block)
                            dispatch2.complete(Unit)
                        }
                    }
                    val pausedRepo2 = OrderReadRepositoryImpl(db, sessionStore, coordinator, pausedDispatcher2)
                    val detailDeferred = async(start = CoroutineStart.UNDISPATCHED) { pausedRepo2.getOrderDetail(created.id) }
                    dispatch2.await()
                    action()
                    pending2.get()?.run()
                    assertEquals(expectedDetail, detailDeferred.await())
                    assertEquals(0, coordinator.activeOperationCount)
                    assertEquals(0, sessionStore.activeMutationLeaseCount())
                }

                testPreLeaseInvalidation(
                    action = { sessionStore.clear() },
                    expectedList = OrderListResult.UnauthenticatedSession,
                    expectedDetail = OrderDetailResult.UnauthenticatedSession
                )
                testPreLeaseInvalidation(
                    action = {
                        sessionStore.markAuthenticated(bizId, ownerId, UserRole.OWNER, ownerSessionId, deviceId)
                    },
                    expectedList = OrderListResult.InvalidSession,
                    expectedDetail = OrderDetailResult.InvalidSession
                )

                // 3. Tenant isolation: other active business cannot see bizId's order
                sessionStore.markAuthenticated(otherBizId, otherOwnerId, UserRole.OWNER)
                val otherList = repo.listOrders()
                assertEquals(OrderListResult.Success(emptyList()), otherList)
                assertEquals(OrderDetailResult.OrderNotFound, repo.getOrderDetail(created.id))

                // 4. Locked DB session -> InvalidSession
                sessionStore.markAuthenticated(bizId, ownerId, UserRole.OWNER, ownerSessionId, deviceId)
                db.openHelper.writableDatabase.execSQL(
                    "UPDATE user_sessions SET status = ?, locked_at = ? WHERE id = ?",
                    arrayOf(UserSessionStatus.LOCKED.name, baseUtcMillis + 1_000L, ownerSessionId)
                )
                assertEquals(OrderListResult.InvalidSession, repo.listOrders())
                assertEquals(OrderDetailResult.InvalidSession, repo.getOrderDetail(created.id))
                assertEquals(0, coordinator.activeOperationCount)
                assertEquals(0, sessionStore.activeMutationLeaseCount())
            } finally {
                db.close()
            }
        }
    }

    private fun createInMemoryDb(onSql: ((String) -> Unit)? = null): AppDatabase {
        val builder = Room.inMemoryDatabaseBuilder(context, AppDatabase::class.java)
            .allowMainThreadQueries()
            .setQueryExecutor { it.run() }
            .setTransactionExecutor { it.run() }
            .addCallback(AppDatabase.constraintCallback)
        if (onSql != null) {
            builder.setQueryCallback(
                { sqlQuery, _ -> onSql(sqlQuery) },
                Executor { it.run() }
            )
        }
        return builder.build()
    }

    private fun seedTenantData(targetDb: AppDatabase) {
        val pin = pinHasher.hashPin("123456")
        runBlocking {
            targetDb.businessDao().insert(
                BusinessEntity(
                    id = bizId,
                    businessName = "Laundry Read Coord",
                    ownerName = "Owner",
                    businessStatus = "ACTIVE",
                    registrationStatus = "LOCAL_ONLY",
                    createdAt = baseUtcMillis,
                    updatedAt = baseUtcMillis
                )
            )
            targetDb.userDao().insertSync(
                UserEntity(
                    id = ownerId,
                    businessId = bizId,
                    displayName = "Owner",
                    phone = "08123450000",
                    pinHash = pin.pinHash,
                    pinSalt = pin.pinSalt,
                    role = UserRole.OWNER.name,
                    status = UserStatus.ACTIVE.name,
                    createdAt = baseUtcMillis
                )
            )
            targetDb.registeredDeviceDao().insertSync(
                RegisteredDeviceEntity(
                    id = deviceId,
                    businessId = bizId,
                    deviceName = "POS Read",
                    deviceType = "TABLET",
                    appInstallationId = "inst-read-coord",
                    isPrimary = 1,
                    status = "ACTIVE",
                    registeredAt = baseUtcMillis
                )
            )
            targetDb.userSessionDao().insertSync(
                UserSessionEntity(
                    id = ownerSessionId,
                    businessId = bizId,
                    userId = ownerId,
                    deviceId = deviceId,
                    status = UserSessionStatus.ACTIVE.name,
                    startedAt = baseUtcMillis,
                    lastActivityAt = baseUtcMillis
                )
            )
            targetDb.customerDao().insertSync(
                CustomerEntity(
                    id = customerId,
                    businessId = bizId,
                    customerNumber = "PEL-READ-001",
                    name = "Pelanggan Read",
                    normalizedName = "pelanggan read",
                    status = CustomerStatus.ACTIVE.name,
                    createdAt = baseUtcMillis,
                    updatedAt = baseUtcMillis
                )
            )
            targetDb.serviceCategoryDao().insertSync(
                ServiceCategoryEntity(
                    id = "cat-read-1",
                    businessId = bizId,
                    name = "Kiloan",
                    code = "KILOAN",
                    status = CatalogStatus.ACTIVE.name,
                    createdAt = baseUtcMillis,
                    updatedAt = baseUtcMillis
                )
            )
            targetDb.serviceDao().insertSync(
                ServiceEntity(
                    id = svcKgId,
                    businessId = bizId,
                    categoryId = "cat-read-1",
                    serviceCode = "KG_READ",
                    name = "Cuci Kiloan Read",
                    unitCode = ServiceUnitCode.KG.name,
                    pricingMode = ServicePricingMode.PER_WEIGHT.name,
                    basePrice = 8_000L,
                    status = CatalogStatus.ACTIVE.name,
                    createdAt = baseUtcMillis,
                    updatedAt = baseUtcMillis
                )
            )
            targetDb.serviceAdditionalFeeDao().insertSync(
                ServiceAdditionalFeeEntity(
                    id = feeOrderId,
                    businessId = bizId,
                    serviceId = null,
                    feeCode = "PACK_READ",
                    name = "Packing Wajib",
                    applicabilityScope = FeeApplicabilityScope.ORDER.name,
                    calculationType = FeeCalculationType.FIXED.name,
                    amount = 2_000L,
                    percentageBasisPoints = null,
                    isOptional = 0,
                    applicationMode = FeeApplicationMode.AUTOMATIC.name,
                    status = CatalogStatus.ACTIVE.name
                )
            )
            DomainCRepositorySupport.seedDefaultMediumWorkflowForTesting(
                database = targetDb,
                businessId = bizId,
                actorUserId = ownerId,
                nowUtcMillis = baseUtcMillis
            )
        }
    }

    private fun seedSecondBusiness(targetDb: AppDatabase) {
        val pin = pinHasher.hashPin("654321")
        runBlocking {
            targetDb.businessDao().insert(
                BusinessEntity(
                    id = otherBizId,
                    businessName = "Other Laundry",
                    ownerName = "Other Owner",
                    businessStatus = "ACTIVE",
                    registrationStatus = "LOCAL_ONLY",
                    createdAt = baseUtcMillis,
                    updatedAt = baseUtcMillis
                )
            )
            targetDb.userDao().insertSync(
                UserEntity(
                    id = otherOwnerId,
                    businessId = otherBizId,
                    displayName = "Other Owner",
                    phone = "08123450001",
                    pinHash = pin.pinHash,
                    pinSalt = pin.pinSalt,
                    role = UserRole.OWNER.name,
                    status = UserStatus.ACTIVE.name,
                    createdAt = baseUtcMillis
                )
            )
        }
    }

    private fun seedH2License(targetDb: AppDatabase) {
        val h2 = H2TestSigningFixture.createVerificationService(
            database = targetDb,
            pinnedKeys = mapOf(h2KeyId to h2KeyPair),
            clockMillis = { baseUtcMillis }
        )
        val claims = H2TestSigningFixture.buildClaimsJson(
            businessId = bizId,
            centralLicenseId = "cl-$bizId",
            licenseVersion = 1L,
            issuedAt = baseUtcMillis - 60_000L,
            validUntil = baseUtcMillis + 30L * 24L * 3600_000L,
            lastValidatedAt = baseUtcMillis,
            snapshotJson = """{"schema_version":1,"order_create":{"enabled":true,"mode":"UNLIMITED"}}"""
        )
        val res = h2.verifyAndPersist(
            H2LicenseWriteRequest(
                businessId = bizId,
                centralLicenseId = "cl-$bizId",
                rawClaimsJson = claims,
                signaturePayload = H2TestSigningFixture.signRawJson(jcs, h2KeyPair.private, claims),
                signatureAlgorithm = "ECDSA_P256_SHA256",
                signingKeyId = h2KeyId
            )
        )
        assertTrue(res is H2VerificationResult.Verified)
    }

    private suspend fun createSampleOrder(
        targetDb: AppDatabase,
        sessionStore: ProcessAuthSessionStore,
        coordinator: DatabaseOperationCoordinator,
        idempotencyKey: String
    ): CreatedOrder {
        val createRepo = OrderCreationRepositoryImpl(
            database = targetDb,
            sessionStore = sessionStore,
            documentNumberSequenceAllocator = DocumentNumberSequenceAllocator(targetDb),
            h2LicenseVerificationService = H2TestSigningFixture.createVerificationService(
                database = targetDb,
                pinnedKeys = mapOf(h2KeyId to h2KeyPair),
                databaseOperationCoordinator = coordinator,
                clockMillis = { baseUtcMillis }
            ),
            perfumePartnerProfileRepository = RoomPerfumePartnerProfileRepository(
                database = targetDb,
                syncAuthenticator = PartnerTestSigningFixture.createAuthenticator(mapOf(h2KeyId to h2KeyPair), jcs),
                clock = PartnerClock { baseUtcMillis }
            ),
            partnerProgramRuleRepository = RoomPartnerProgramRuleRepository(
                database = targetDb,
                jcsCanonicalizer = jcs,
                centralSyncAuthenticator = PartnerTestSigningFixture.TestCentralPartnerRuleSyncAuthenticator(jcs),
                creditBusinessValidator = contractedRuleValidator,
                clock = PartnerClock { baseUtcMillis }
            ),
            partnerCreditLotRepository = RoomPartnerCreditLotRepository(
                database = targetDb,
                jcsCanonicalizer = jcs,
                grantVerifier = E13TestSigningFixture.createGrantVerifier(mapOf(e13KeyId to e13KeyPair), jcs),
                clock = PartnerClock { baseUtcMillis }
            ),
            partnerCreditLedgerRepository = RoomPartnerCreditLedgerRepository(
                database = targetDb,
                grantVerifier = E13TestSigningFixture.createGrantVerifier(mapOf(e13KeyId to e13KeyPair), jcs)
            ),
            databaseOperationCoordinator = coordinator,
            calculator = OrderCreationCalculator(
                payloadHasher = OrderCanonicalPayloadHasher(jcs),
                jcsCanonicalizer = jcs
            ),
            ioDispatcher = Dispatchers.IO,
            utcTimeProvider = { baseUtcMillis }
        )
        val res = createRepo.createOrder(defaultRequest(idempotencyKey))
        assertTrue("Expected Created sample order, got $res", res is OrderCreationResult.Created)
        return (res as OrderCreationResult.Created).order
    }

    private fun defaultRequest(
        idempotencyKey: String,
        businessId: String = bizId
    ) = OrderCreateRequest(
        businessId = businessId,
        customerId = customerId,
        idempotencyKey = idempotencyKey,
        items = listOf(
            OrderCreateItemInput(
                serviceId = svcKgId,
                quantity = 1,
                weightInput = OrderItemWeightInput.Grams(2_000L)
            )
        ),
        selectedOrderFeeIds = emptyList(),
        excludedOptionalAutoOrderFeeIds = emptyList(),
        notes = "Catatan OrderRead Coordinator"
    )

    private suspend fun assertThrowsMaintenanceInProgress(block: suspend () -> Unit) {
        try {
            block()
            fail("Expected DatabaseMaintenanceInProgressException")
        } catch (_: DatabaseMaintenanceInProgressException) {
            // Expected
        }
    }
}
