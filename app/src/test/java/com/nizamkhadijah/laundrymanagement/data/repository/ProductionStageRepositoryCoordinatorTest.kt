package com.nizamkhadijah.laundrymanagement.data.repository

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.nizamkhadijah.laundrymanagement.ZamiraWashApplication
import com.nizamkhadijah.laundrymanagement.data.local.database.AppDatabase
import com.nizamkhadijah.laundrymanagement.data.local.database.DatabaseMaintenanceInProgressException
import com.nizamkhadijah.laundrymanagement.data.local.database.DatabaseMaintenancePhase
import com.nizamkhadijah.laundrymanagement.data.local.database.DatabaseOperationCoordinator
import com.nizamkhadijah.laundrymanagement.domain.model.AuditAction
import com.nizamkhadijah.laundrymanagement.domain.model.AuditEntityType
import com.nizamkhadijah.laundrymanagement.domain.model.PermissionCode
import com.nizamkhadijah.laundrymanagement.domain.model.UserRole
import com.nizamkhadijah.laundrymanagement.domain.model.UserSessionStatus
import com.nizamkhadijah.laundrymanagement.domain.order.OrderStatus
import com.nizamkhadijah.laundrymanagement.domain.production.CanonicalMediumStage
import com.nizamkhadijah.laundrymanagement.domain.production.InMemoryHandoverPolicyStore
import com.nizamkhadijah.laundrymanagement.domain.production.OrderItemStageStatus
import com.nizamkhadijah.laundrymanagement.domain.production.OrderProductionDetailResult
import com.nizamkhadijah.laundrymanagement.domain.production.ProductionAuthFailureReason
import com.nizamkhadijah.laundrymanagement.domain.production.ProductionQueueResult
import com.nizamkhadijah.laundrymanagement.domain.production.ProductionStageEventType
import com.nizamkhadijah.laundrymanagement.domain.production.ReopenStageRequest
import com.nizamkhadijah.laundrymanagement.domain.production.StageTransitionRequest
import com.nizamkhadijah.laundrymanagement.domain.production.StageTransitionResult
import com.nizamkhadijah.laundrymanagement.domain.security.ProcessAuthSessionStore
import java.lang.reflect.InvocationTargetException
import java.util.Collections
import java.util.concurrent.CountDownLatch
import java.util.concurrent.Executor
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicInteger
import java.util.concurrent.atomic.AtomicLong
import java.util.concurrent.atomic.AtomicReference
import kotlin.coroutines.CoroutineContext
import kotlin.coroutines.EmptyCoroutineContext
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
class ProductionStageRepositoryCoordinatorTest {

    private lateinit var context: Context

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
    fun `M6_01B_14_constructor_requires_explicit_databaseOperationCoordinator_without_default`() {
        val nonSyntheticConstructors = ProductionStageRepositoryImpl::class.java.declaredConstructors
            .filterNot { it.isSynthetic }
        assertEquals(
            "Expected exactly one non-synthetic constructor on ProductionStageRepositoryImpl",
            1,
            nonSyntheticConstructors.size
        )
        val primaryConstructor = nonSyntheticConstructors.single()
        assertTrue(
            "Primary constructor must require DatabaseOperationCoordinator",
            primaryConstructor.parameterTypes.contains(DatabaseOperationCoordinator::class.java)
        )

        val syntheticBridge = ProductionStageRepositoryImpl::class.java.declaredConstructors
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
    fun `M6_01B_14_appContainer_injects_singleton_coordinator_into_productionStageRepository`() = runBlocking {
        withTimeout(10_000L) {
            val app = context as ZamiraWashApplication
            val container = app.appContainer
            container.processAuthSessionStore.markAuthenticated(
                businessId = "biz-singleton-stage",
                userId = "owner-singleton-stage",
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

                assertThrowsMaintenanceInProgress { container.productionStageRepository.listProductionQueue() }
                assertThrowsMaintenanceInProgress { container.productionStageRepository.getOrderProductionDetail("ord-1") }
                assertThrowsMaintenanceInProgress {
                    container.productionStageRepository.startStage(StageTransitionRequest("stg-1"))
                }
                assertThrowsMaintenanceInProgress {
                    container.productionStageRepository.completeStage(StageTransitionRequest("stg-1"))
                }
                assertThrowsMaintenanceInProgress {
                    container.productionStageRepository.reopenStage(ReopenStageRequest("stg-1", "Perlu ulang"))
                }
                assertEquals(0, container.processAuthSessionStore.activeMutationLeaseCount())

                // Same singleton coordinator gates previously integrated repositories
                assertThrowsMaintenanceInProgress { container.businessRepository.hasPrimaryBusiness() }
                assertThrowsMaintenanceInProgress { container.orderReadRepository.listOrders() }
                assertThrowsMaintenanceInProgress { container.homeDashboardRepository.getConfirmedCashInToday() }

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
    fun `M6_01B_14_all_5_operations_run_sql_inside_single_db_lease_and_single_tx_preserving_business_rules`() = runBlocking {
        withTimeout(15_000L) {
            val coordinator = DatabaseOperationCoordinator(isMainThread = { false })
            val captureSql = AtomicBoolean(false)
            val observedActiveCounts = Collections.synchronizedList(mutableListOf<Pair<String, Int>>())
            val beginTransactionCount = AtomicInteger(0)
            val savepointCount = AtomicInteger(0)

            val db = createInMemoryDb { sql ->
                if (captureSql.get()) {
                    val upper = sql.trim().uppercase()
                    if (isIgnoredRoomNoise(upper)) return@createInMemoryDb
                    observedActiveCounts.add(sql to coordinator.activeOperationCount)
                    if (upper.startsWith("BEGIN EXCLUSIVE") || upper.startsWith("BEGIN DEFERRED")) {
                        beginTransactionCount.incrementAndGet()
                    }
                    if (upper.startsWith("SAVEPOINT")) {
                        savepointCount.incrementAndGet()
                    }
                }
            }

            createHarness(db, coordinator = coordinator).use { h ->
                h.seedStandardTenants()
                val order = h.createMixedOrder("m6-14-all-5")
                val item1Stages = db.orderItemProductionStageDao()
                    .listByOrderItemSync(h.bizAId, order.items.first().id)
                    .sortedBy { it.sequenceNumber }
                val firstStage = item1Stages.first()

                h.switchToProductionEmployee()
                val repo = ProductionStageRepositoryImpl(
                    database = db,
                    sessionStore = h.sessionStore,
                    databaseOperationCoordinator = coordinator,
                    ioDispatcher = Dispatchers.IO,
                    utcTimeProvider = { h.clockMillis.get() }
                )

                fun resetSqlTracking() {
                    observedActiveCounts.clear()
                    beginTransactionCount.set(0)
                    savepointCount.set(0)
                }

                fun assertSingleLeaseAndSingleTx(label: String) {
                    assertTrue("Expected SQL statements during $label", observedActiveCounts.isNotEmpty())
                    assertTrue(
                        "All SQL in $label must run with activeOperationCount == 1, got $observedActiveCounts",
                        observedActiveCounts.all { it.second == 1 }
                    )
                    assertEquals("Expected single Room transaction for $label", 1, beginTransactionCount.get())
                    assertEquals("Expected zero nested SAVEPOINTs in $label", 0, savepointCount.get())
                    assertEquals("DB lease must be released after $label", 0, coordinator.activeOperationCount)
                    assertEquals("Session lease must be released after $label", 0, h.sessionStore.activeMutationLeaseCount())
                }

                // 1. startStage (PENDING -> IN_PROGRESS, order RECEIVED -> IN_PROGRESS)
                resetSqlTracking()
                captureSql.set(true)
                val startRes = repo.startStage(StageTransitionRequest(firstStage.id, "Mulai sortir"))
                captureSql.set(false)
                assertTrue("Expected startStage Success, got $startRes", startRes is StageTransitionResult.Success)
                startRes as StageTransitionResult.Success
                assertEquals(OrderItemStageStatus.IN_PROGRESS, startRes.stage.status)
                assertEquals(ProductionStageEventType.STARTED, startRes.event.eventType)
                assertEquals(OrderStatus.IN_PROGRESS, startRes.updatedOrderStatus)
                assertSingleLeaseAndSingleTx("startStage")

                // 2. listProductionQueue
                resetSqlTracking()
                captureSql.set(true)
                val queueRes = repo.listProductionQueue(statusFilter = OrderItemStageStatus.IN_PROGRESS)
                captureSql.set(false)
                assertTrue("Expected ProductionQueueResult.Success, got $queueRes", queueRes is ProductionQueueResult.Success)
                assertTrue((queueRes as ProductionQueueResult.Success).stages.any { it.id == firstStage.id })
                assertSingleLeaseAndSingleTx("listProductionQueue")

                // 3. getOrderProductionDetail
                resetSqlTracking()
                captureSql.set(true)
                val detailRes = repo.getOrderProductionDetail(order.id)
                captureSql.set(false)
                assertTrue("Expected OrderProductionDetailResult.Success, got $detailRes", detailRes is OrderProductionDetailResult.Success)
                detailRes as OrderProductionDetailResult.Success
                assertEquals(order.id, detailRes.orderId)
                assertEquals(OrderStatus.IN_PROGRESS, detailRes.orderStatus)
                assertTrue(detailRes.eventsByStageId[firstStage.id]?.size == 1)
                assertSingleLeaseAndSingleTx("getOrderProductionDetail")

                // 4. completeStage (IN_PROGRESS -> COMPLETED)
                resetSqlTracking()
                captureSql.set(true)
                val completeRes = repo.completeStage(StageTransitionRequest(firstStage.id, "Selesai sortir"))
                captureSql.set(false)
                assertTrue("Expected completeStage Success, got $completeRes", completeRes is StageTransitionResult.Success)
                completeRes as StageTransitionResult.Success
                assertEquals(OrderItemStageStatus.COMPLETED, completeRes.stage.status)
                assertEquals(ProductionStageEventType.COMPLETED, completeRes.event.eventType)
                assertSingleLeaseAndSingleTx("completeStage")

                // 5. reopenStage (requires PRODUCTION_STAGE_REOPEN -> OWNER, audit log inserted)
                h.switchToOwnerA()
                resetSqlTracking()
                captureSql.set(true)
                val reopenRes = repo.reopenStage(ReopenStageRequest(firstStage.id, "Cek ulang noda"))
                captureSql.set(false)
                assertTrue("Expected reopenStage Success, got $reopenRes", reopenRes is StageTransitionResult.Success)
                reopenRes as StageTransitionResult.Success
                assertEquals(OrderItemStageStatus.IN_PROGRESS, reopenRes.stage.status)
                assertEquals(ProductionStageEventType.REOPENED, reopenRes.event.eventType)
                assertEquals("Cek ulang noda", reopenRes.event.notes)
                val audits = db.auditLogDao().listByEntitySync(
                    h.bizAId,
                    AuditAction.PRODUCTION_STAGE_REOPENED,
                    AuditEntityType.ORDER_ITEM_STAGE,
                    firstStage.id
                )
                assertEquals(1, audits.size)
                assertSingleLeaseAndSingleTx("reopenStage")
            }
        }
    }

    @Test
    fun `M6_01B_14_maintenance_active_rejects_all_5_operations_with_zero_sql_and_resumes_afterwards`() = runBlocking {
        withTimeout(15_000L) {
            val coordinator = DatabaseOperationCoordinator(isMainThread = { false })
            val sqlCount = AtomicInteger(0)
            val trackSql = AtomicBoolean(false)
            val db = createInMemoryDb { sql ->
                if (trackSql.get() && !isIgnoredRoomNoise(sql.trim().uppercase())) {
                    sqlCount.incrementAndGet()
                }
            }
            createHarness(db, coordinator = coordinator).use { h ->
                h.seedStandardTenants()
                val order = h.createMixedOrder("m6-14-maint")
                val stageId = db.orderItemProductionStageDao()
                    .listByOrderItemSync(h.bizAId, order.items.first().id)
                    .minByOrNull { it.sequenceNumber }!!
                    .id

                val repo = ProductionStageRepositoryImpl(
                    database = db,
                    sessionStore = h.sessionStore,
                    databaseOperationCoordinator = coordinator,
                    ioDispatcher = Dispatchers.IO,
                    utcTimeProvider = { h.clockMillis.get() }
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
                assertThrowsMaintenanceInProgress { repo.listProductionQueue() }
                assertThrowsMaintenanceInProgress { repo.getOrderProductionDetail(order.id) }
                assertThrowsMaintenanceInProgress { repo.startStage(StageTransitionRequest(stageId)) }
                assertThrowsMaintenanceInProgress { repo.completeStage(StageTransitionRequest(stageId)) }
                assertThrowsMaintenanceInProgress { repo.reopenStage(ReopenStageRequest(stageId, "Perlu cek")) }
                trackSql.set(false)

                assertEquals("Zero app SQL must execute during maintenance", 0, sqlCount.get())
                assertEquals(0, coordinator.activeOperationCount)
                assertEquals(0, h.sessionStore.activeMutationLeaseCount())

                releaseMaint.complete(Unit)
                maintJob.join()
                assertEquals(DatabaseMaintenancePhase.IDLE, coordinator.maintenanceState.value.phase)

                assertTrue(repo.startStage(StageTransitionRequest(stageId, "Mulai")) is StageTransitionResult.Success)
                assertTrue(repo.listProductionQueue() is ProductionQueueResult.Success)
                assertTrue(repo.getOrderProductionDetail(order.id) is OrderProductionDetailResult.Success)
                assertTrue(repo.completeStage(StageTransitionRequest(stageId, "Selesai")) is StageTransitionResult.Success)
                assertTrue(repo.reopenStage(ReopenStageRequest(stageId, "Reopen")) is StageTransitionResult.Success)
                assertEquals(0, coordinator.activeOperationCount)
                assertEquals(0, h.sessionStore.activeMutationLeaseCount())
            }
        }
    }

    @Test
    fun `M6_01B_14_draining_waits_for_active_read_and_mutation_and_rejects_incoming_even_under_writeMutex`() = runBlocking {
        withTimeout(15_000L) {
            val coordinator = DatabaseOperationCoordinator(isMainThread = { false })
            val pauseNextStageSelect = AtomicBoolean(false)
            val selectEntered = AtomicReference<CountDownLatch?>(null)
            val allowSelectFinish = AtomicReference<CountDownLatch?>(null)
            val pauseNextClock = AtomicBoolean(false)
            val clockEntered = AtomicReference<CountDownLatch?>(null)
            val allowClockFinish = AtomicReference<CountDownLatch?>(null)
            val incomingSqlCount = AtomicInteger(0)
            val trackIncomingSql = AtomicBoolean(false)

            val db = createInMemoryDb { sql ->
                val upper = sql.trim().uppercase()
                if (isIgnoredRoomNoise(upper)) return@createInMemoryDb
                if (pauseNextStageSelect.get() && upper.contains("SELECT") && upper.contains("FROM ORDER_ITEM_PRODUCTION_STAGES")) {
                    pauseNextStageSelect.set(false)
                    selectEntered.get()?.countDown()
                    val gate = allowSelectFinish.get()
                    check(gate != null && gate.await(5, TimeUnit.SECONDS)) {
                        "Timed out waiting inside active stage read query"
                    }
                } else if (trackIncomingSql.get() && upper.let {
                        it.contains("ORDER_ITEM_PRODUCTION_STAGES") ||
                            it.contains("PRODUCTION_STAGE_EVENTS") ||
                            it.contains("ORDERS")
                    }
                ) {
                    incomingSqlCount.incrementAndGet()
                }
            }

            createHarness(db, coordinator = coordinator).use { h ->
                h.seedStandardTenants()
                val order = h.createMixedOrder("m6-14-drain")
                val stage1Id = db.orderItemProductionStageDao()
                    .listByOrderItemSync(h.bizAId, order.items.first().id)
                    .minByOrNull { it.sequenceNumber }!!
                    .id

                val repo = ProductionStageRepositoryImpl(
                    database = db,
                    sessionStore = h.sessionStore,
                    databaseOperationCoordinator = coordinator,
                    ioDispatcher = Dispatchers.IO,
                    utcTimeProvider = {
                        if (pauseNextClock.compareAndSet(true, false)) {
                            clockEntered.get()?.countDown()
                            val gate = allowClockFinish.get()
                            check(gate != null && gate.await(5, TimeUnit.SECONDS)) {
                                "Timed out waiting inside active stage transition"
                            }
                        }
                        h.clockMillis.get()
                    }
                )

                // Part A: DRAINING waits for active listProductionQueue and active getOrderProductionDetail
                suspend fun verifyDrainWaitsForRead(label: String, runRead: suspend () -> Any) {
                    val entered = CountDownLatch(1)
                    val release = CountDownLatch(1)
                    selectEntered.set(entered)
                    allowSelectFinish.set(release)
                    pauseNextStageSelect.set(true)

                    val activeReadJob = async(Dispatchers.IO) { runRead() }
                    try {
                        assertTrue("Timed out entering $label", entered.await(5, TimeUnit.SECONDS))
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
                        val result = activeReadJob.await()
                        assertTrue("$label should succeed, got $result", result is ProductionQueueResult.Success || result is OrderProductionDetailResult.Success)
                        maintEntered.await()
                        maintJob.join()
                        assertEquals(DatabaseMaintenancePhase.IDLE, coordinator.maintenanceState.value.phase)
                        assertEquals(0, coordinator.activeOperationCount)
                        assertEquals(0, h.sessionStore.activeMutationLeaseCount())
                    } finally {
                        release.countDown()
                        pauseNextStageSelect.set(false)
                    }
                }
                verifyDrainWaitsForRead("listProductionQueue") { repo.listProductionQueue() }
                verifyDrainWaitsForRead("getOrderProductionDetail") { repo.getOrderProductionDetail(order.id) }

                // Part B: DRAINING waits for active startStage/completeStage/reopenStage mutation
                suspend fun verifyDrainWaitsForMutation(label: String, runMutation: suspend () -> StageTransitionResult) {
                    val entered = CountDownLatch(1)
                    val release = CountDownLatch(1)
                    clockEntered.set(entered)
                    allowClockFinish.set(release)
                    pauseNextClock.set(true)

                    val activeMutationJob = async(Dispatchers.IO) { runMutation() }
                    try {
                        assertTrue("Timed out entering $label", entered.await(5, TimeUnit.SECONDS))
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
                        val res = activeMutationJob.await()
                        assertTrue("Expected $label Success, got $res", res is StageTransitionResult.Success)
                        maintEntered.await()
                        maintJob.join()
                        assertEquals(DatabaseMaintenancePhase.IDLE, coordinator.maintenanceState.value.phase)
                        assertEquals(0, coordinator.activeOperationCount)
                        assertEquals(0, h.sessionStore.activeMutationLeaseCount())
                    } finally {
                        release.countDown()
                        pauseNextClock.set(false)
                    }
                }
                verifyDrainWaitsForMutation("startStage") {
                    repo.startStage(StageTransitionRequest(stage1Id, "Mulai drain"))
                }
                verifyDrainWaitsForMutation("completeStage") {
                    repo.completeStage(StageTransitionRequest(stage1Id, "Selesai drain"))
                }
                verifyDrainWaitsForMutation("reopenStage") {
                    repo.reopenStage(ReopenStageRequest(stage1Id, "Reopen drain"))
                }

                // Part C: During DRAINING (with ProcessAuthSessionStore.stateLock free), all 5 incoming operations reject fast with 0 SQL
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
                        val maintEntered = CompletableDeferred<Unit>()
                        val maintJob = launch(start = CoroutineStart.UNDISPATCHED) {
                            coordinator.withMaintenance(timeoutMillis = 5_000L) {
                                maintEntered.complete(Unit)
                            }
                        }
                        assertEquals(DatabaseMaintenancePhase.DRAINING, coordinator.maintenanceState.value.phase)

                        incomingSqlCount.set(0)
                        trackIncomingSql.set(true)
                        assertThrowsMaintenanceInProgress { repo.listProductionQueue() }
                        assertThrowsMaintenanceInProgress { repo.getOrderProductionDetail(order.id) }
                        assertThrowsMaintenanceInProgress { repo.startStage(StageTransitionRequest(stage1Id)) }
                        assertThrowsMaintenanceInProgress { repo.completeStage(StageTransitionRequest(stage1Id)) }
                        assertThrowsMaintenanceInProgress { repo.reopenStage(ReopenStageRequest(stage1Id, "Drain reject")) }
                        trackIncomingSql.set(false)
                        assertEquals(0, incomingSqlCount.get())
                        assertEquals(1, coordinator.activeOperationCount)
                        assertEquals(0, h.sessionStore.activeMutationLeaseCount())

                        releaseHolder.complete(Unit)
                        holderJob.join()
                        maintEntered.await()
                        maintJob.join()
                    } finally {
                        releaseHolder.complete(Unit)
                        trackIncomingSql.set(false)
                    }
                }

                // Part D: Incoming mutation staged past session-lease before op1 enters transaction fails fast on DRAINING
                // WITHOUT blocking on writeMutex held by op1!
                run {
                    val op2DispatchEntered = CompletableDeferred<Unit>()
                    val op2PendingRunnable = AtomicReference<Runnable?>(null)
                    val pausedDispatcher = object : CoroutineDispatcher() {
                        override fun dispatch(context: CoroutineContext, block: Runnable) {
                            op2PendingRunnable.set(block)
                            op2DispatchEntered.complete(Unit)
                        }
                    }
                    val stagedRepo2 = ProductionStageRepositoryImpl(
                        database = db,
                        sessionStore = h.sessionStore,
                        databaseOperationCoordinator = coordinator,
                        ioDispatcher = pausedDispatcher
                    )

                    val op1Entered = CountDownLatch(1)
                    val releaseOp1 = CountDownLatch(1)
                    clockEntered.set(op1Entered)
                    allowClockFinish.set(releaseOp1)

                    // 1) Stage op2 past acquireMutationLease (so it does not contend on stateLock later)
                    val op2Result = CompletableDeferred<Throwable?>()
                    val op2Job = launch(start = CoroutineStart.UNDISPATCHED) {
                        try {
                            stagedRepo2.completeStage(StageTransitionRequest(stage1Id, "Should fail fast"))
                            op2Result.complete(null)
                        } catch (t: Throwable) {
                            op2Result.complete(t)
                        }
                    }
                    op2DispatchEntered.await()

                    // 2) Op1 acquires writeMutex + DB lease and pauses inside transaction
                    pauseNextClock.set(true)
                    val op1Job = async(Dispatchers.IO) {
                        repo.completeStage(StageTransitionRequest(stage1Id, "Op1 memegang writeMutex"))
                    }
                    try {
                        assertTrue(op1Entered.await(5, TimeUnit.SECONDS))
                        assertEquals(1, coordinator.activeOperationCount)

                        // 3) Begin draining maintenance while op1 holds writeMutex
                        val maintEntered = CompletableDeferred<Unit>()
                        val maintJob = launch(start = CoroutineStart.UNDISPATCHED) {
                            coordinator.withMaintenance(timeoutMillis = 5_000L) {
                                maintEntered.complete(Unit)
                            }
                        }
                        assertEquals(DatabaseMaintenancePhase.DRAINING, coordinator.maintenanceState.value.phase)

                        // 4) Run op2's continuation on IO: must NOT acquire DB lease or block on writeMutex!
                        val runnable2 = op2PendingRunnable.get()!!
                        val ioDispatchedDone = CountDownLatch(1)
                        Dispatchers.IO.dispatch(
                            EmptyCoroutineContext,
                            Runnable {
                                runnable2.run()
                                ioDispatchedDone.countDown()
                            }
                        )
                        assertTrue("Op2 withContext(ioDispatcher) must exit immediately without blocking on writeMutex", ioDispatchedDone.await(5, TimeUnit.SECONDS))
                        assertEquals(
                            "Op2 must fail before acquiring DB lease or writeMutex",
                            1,
                            coordinator.activeOperationCount
                        )
                        assertFalse(maintEntered.isCompleted)

                        // Release op1; op2 finishes immediately with DatabaseMaintenanceInProgressException
                        releaseOp1.countDown()
                        assertTrue(op1Job.await() is StageTransitionResult.Success)
                        val op2Err = op2Result.await()
                        assertTrue(
                            "Expected DatabaseMaintenanceInProgressException, got $op2Err",
                            op2Err is DatabaseMaintenanceInProgressException
                        )
                        op2Job.join()
                        maintEntered.await()
                        maintJob.join()
                        assertEquals(0, coordinator.activeOperationCount)
                        assertEquals(0, h.sessionStore.activeMutationLeaseCount())
                    } finally {
                        releaseOp1.countDown()
                        pauseNextClock.set(false)
                    }
                }
            }
        }
    }

    @Test
    fun `M6_01B_14_cancellation_pre_io_writeMutex_queue_and_mid_transaction_releases_leases_and_rolls_back`() = runBlocking {
        withTimeout(30_000L) {
            // 1. Pre-IO cancellation across all 5 operations releases session lease and acquires 0 DB leases
            run {
                val preIoDb = createInMemoryDb()
                createHarness(preIoDb).use { h ->
                    h.seedStandardTenants()
                    val order = h.createMixedOrder("m6-14-preio")
                    val stageId = preIoDb.orderItemProductionStageDao()
                        .listByOrderItemSync(h.bizAId, order.items.first().id)
                        .minByOrNull { it.sequenceNumber }!!
                        .id

                    suspend fun verifyPreIoCancel(label: String, call: suspend (ProductionStageRepositoryImpl) -> Unit) {
                        val dispatchEntered = CompletableDeferred<Unit>()
                        val pendingDispatch = AtomicReference<Runnable?>(null)
                        val pausedDispatcher = object : CoroutineDispatcher() {
                            override fun dispatch(context: CoroutineContext, block: Runnable) {
                                pendingDispatch.set(block)
                                dispatchEntered.complete(Unit)
                            }
                        }
                        val coord = DatabaseOperationCoordinator(isMainThread = { false })
                        val repo = ProductionStageRepositoryImpl(
                            database = preIoDb,
                            sessionStore = h.sessionStore,
                            databaseOperationCoordinator = coord,
                            ioDispatcher = pausedDispatcher
                        )
                        val job = launch(start = CoroutineStart.UNDISPATCHED) { call(repo) }
                        dispatchEntered.await()
                        assertEquals("Session lease active before cancel for $label", 1, h.sessionStore.activeMutationLeaseCount())
                        assertEquals("DB lease not acquired before io for $label", 0, coord.activeOperationCount)

                        job.cancel()
                        pendingDispatch.get()?.run()
                        job.join()
                        assertTrue("$label should be cancelled", job.isCancelled)
                        assertEquals("Session lease leaked on $label", 0, h.sessionStore.activeMutationLeaseCount())
                        assertEquals("DB lease leaked on $label", 0, coord.activeOperationCount)
                    }

                    verifyPreIoCancel("listProductionQueue") { it.listProductionQueue() }
                    verifyPreIoCancel("getOrderProductionDetail") { it.getOrderProductionDetail(order.id) }
                    verifyPreIoCancel("startStage") { it.startStage(StageTransitionRequest(stageId)) }
                    verifyPreIoCancel("completeStage") { it.completeStage(StageTransitionRequest(stageId)) }
                    verifyPreIoCancel("reopenStage") { it.reopenStage(ReopenStageRequest(stageId, "Batal pre-io")) }
                }
            }

            // 2. Queued on writeMutex cancellation releases op2's DB lease cleanly without blocking op1
            run {
                val coord = DatabaseOperationCoordinator(isMainThread = { false })
                val op1Entered = CountDownLatch(1)
                val releaseOp1 = CountDownLatch(1)
                val pauseOp1 = AtomicBoolean(false)
                val db = createInMemoryDb()
                createHarness(db, coordinator = coord).use { h ->
                    h.seedStandardTenants()
                    val order = h.createMixedOrder("m6-14-mutex-cancel")
                    val stages = db.orderItemProductionStageDao()
                        .listByOrderItemSync(h.bizAId, order.items.first().id)
                        .sortedBy { it.sequenceNumber }
                    val item2Stages = db.orderItemProductionStageDao()
                        .listByOrderItemSync(h.bizAId, order.items[1].id)
                        .sortedBy { it.sequenceNumber }

                    val repo = ProductionStageRepositoryImpl(
                        database = db,
                        sessionStore = h.sessionStore,
                        databaseOperationCoordinator = coord,
                        ioDispatcher = Dispatchers.IO,
                        utcTimeProvider = {
                            if (pauseOp1.compareAndSet(true, false)) {
                                op1Entered.countDown()
                                check(releaseOp1.await(5, TimeUnit.SECONDS)) { "Timed out waiting inside op1" }
                            }
                            h.clockMillis.get()
                        }
                    )

                    val op2DispatchEntered = CompletableDeferred<Unit>()
                    val op2Runnable = AtomicReference<Runnable?>(null)
                    val stagedDispatcher = object : CoroutineDispatcher() {
                        override fun dispatch(context: CoroutineContext, block: Runnable) {
                            op2Runnable.set(block)
                            op2DispatchEntered.complete(Unit)
                        }
                    }
                    // Same repo instance holds the shared writeMutex! Let's instead use op1 on repo,
                    // wait: op2 needs the SAME writeMutex instance to queue on writeMutex.
                    // Wait: op2 on `repo` runs on Dispatchers.IO! Why wouldn't op2 run directly?
                    // Because `op2` calls `acquireMutationLease()` BEFORE `op1` holds `stateLock`!
                    // How can `op2` call `acquireMutationLease()` first? No need if `op2` enters `ioDispatcher`,
                    // UNLESS we pause `op1` BEFORE `executeWithVerifiedLease`? No, inside `executeWithVerifiedLease` `op1` holds `stateLock`.
                    // Actually, inside `repo`, `writeMutex` is private per instance, OR `acquireMutationLease()` only needs `stateLock`.
                    // Wait: if `op1` uses `Dispatchers.IO` and enters `pauseOp1` inside `executeWithVerifiedLease`, `stateLock` IS held.
                    // If instead `op2` uses a custom `ioDispatcher` on `repo`? No, `repo` has a single `ioDispatcher`.
                    // Wait: we can trigger `op1` paused INSIDE `withDatabaseOperation` (via `writeMutex`? No, only `utcTimeProvider` is a hook inside `repo`!).
                    // Wait: why not launch `op1` and `op2` on a repo whose `ioDispatcher` delegates to a wrapper that pauses ONLY the 2nd dispatch BEFORE `withDatabaseOperation`, OR pauses the 1st dispatch AFTER `withDatabaseOperation`?
                    // Let's trace! If a wrapper dispatcher wraps every `block` on `Dispatchers.IO`:
                    // Actually, for `op2`: if `op2` calls `repo.startStage` BEFORE `op1`, `op2` acquires `sessionLease` (`stateLock` freed!), enters wrapper `dispatch`, and blocks its `op2Gate.await()`? No, `op2` just holds the runnable in `op2Runnable` without running it on `IO` yet!
                    // Then `op1` runs on the 2nd dispatch (straight to `Dispatchers.IO`), acquires `writeMutex` + `stateLock` + pauses inside `utcTimeProvider`!
                    // Then we dispatch `op2Runnable` onto `Dispatchers.IO` -> `op2` ALREADY passed `acquireMutationLease()`! It acquires DB lease #2 (`activeOperationCount == 2`) and suspends on `repo.writeMutex.withLock`!
                    val dispatchCounter = AtomicInteger(0)
                    val sharedRepo = ProductionStageRepositoryImpl(
                        database = db,
                        sessionStore = h.sessionStore,
                        databaseOperationCoordinator = coord,
                        ioDispatcher = object : CoroutineDispatcher() {
                            override fun dispatch(context: CoroutineContext, block: Runnable) {
                                if (dispatchCounter.incrementAndGet() == 1) {
                                    op2Runnable.set(block)
                                    op2DispatchEntered.complete(Unit)
                                } else {
                                    Dispatchers.IO.dispatch(context, block)
                                }
                            }
                        },
                        utcTimeProvider = {
                            if (pauseOp1.compareAndSet(true, false)) {
                                op1Entered.countDown()
                                check(releaseOp1.await(15, TimeUnit.SECONDS)) { "Timed out waiting inside op1" }
                            }
                            h.clockMillis.get()
                        }
                    )

                    val op2Job = launch(start = CoroutineStart.UNDISPATCHED) {
                        sharedRepo.startStage(StageTransitionRequest(item2Stages.first().id, "Op2 queued on mutex"))
                    }
                    op2DispatchEntered.await()

                    pauseOp1.set(true)
                    val op1Job = async(Dispatchers.IO) {
                        sharedRepo.startStage(StageTransitionRequest(stages.first().id, "Op1 holds mutex"))
                    }
                    val leaseTwoAcquired = CompletableDeferred<Unit>()
                    val leaseTwoReleased = CompletableDeferred<Unit>()
                    val observerJob = launch(start = CoroutineStart.UNDISPATCHED) {
                        coord.maintenanceState.collect { state ->
                            if (state.activeOperationCount == 2) {
                                leaseTwoAcquired.complete(Unit)
                            } else if (leaseTwoAcquired.isCompleted && state.activeOperationCount == 1) {
                                leaseTwoReleased.complete(Unit)
                            }
                        }
                    }
                    try {
                        assertTrue(op1Entered.await(15, TimeUnit.SECONDS))
                        assertEquals(1, coord.activeOperationCount)

                        Dispatchers.IO.dispatch(EmptyCoroutineContext, op2Runnable.get()!!)
                        leaseTwoAcquired.await()
                        assertEquals("Op2 must be holding DB lease #2 while suspended on writeMutex", 2, coord.activeOperationCount)

                        op2Job.cancel(CancellationException("cancel-while-queued-on-writeMutex"))
                        leaseTwoReleased.await()
                        assertEquals("Op2 DB lease must be released immediately on writeMutex cancel", 1, coord.activeOperationCount)
                        observerJob.cancel()

                        releaseOp1.countDown()
                        val op1Res = op1Job.await()
                        assertTrue("Op1 must finish normally, got $op1Res", op1Res is StageTransitionResult.Success)
                        op2Job.join()
                        assertTrue(op2Job.isCancelled)
                        assertEquals(OrderItemStageStatus.PENDING.name, db.orderItemProductionStageDao().getByIdSync(h.bizAId, item2Stages.first().id)!!.status)
                        assertEquals(0, coord.activeOperationCount)
                        assertEquals(0, h.sessionStore.activeMutationLeaseCount())
                    } finally {
                        observerJob.cancel()
                        releaseOp1.countDown()
                        pauseOp1.set(false)
                    }
                }
            }

            // 3. Mid-transaction cancellation (reopenStage after DB writes before commit) rolls back & unblocks DRAINING
            run {
                val coord = DatabaseOperationCoordinator(isMainThread = { false })
                val auditUuidEntered = CountDownLatch(1)
                val releaseAuditUuid = CountDownLatch(1)
                val pauseOnAuditUuid = AtomicBoolean(false)
                val db = createInMemoryDb()
                createHarness(db, coordinator = coord).use { h ->
                    h.seedStandardTenants()
                    val order = h.createMixedOrder("m6-14-midtx-cancel")
                    val stage1Id = db.orderItemProductionStageDao()
                        .listByOrderItemSync(h.bizAId, order.items.first().id)
                        .minByOrNull { it.sequenceNumber }!!
                        .id

                    val reopenUuidStep = AtomicInteger(0)
                    val opJobRef = AtomicReference<Job?>(null)
                    val repo = ProductionStageRepositoryImpl(
                        database = db,
                        sessionStore = h.sessionStore,
                        databaseOperationCoordinator = coord,
                        ioDispatcher = Dispatchers.IO,
                        utcTimeProvider = { h.clockMillis.get() },
                        uuidGenerator = {
                            // Inside reopenStage: 1st UUID is ProductionStageEventEntity, 2nd UUID is AuditLogEntity (after stage/event/order UPDATE)
                            if (pauseOnAuditUuid.get() && reopenUuidStep.incrementAndGet() == 2) {
                                pauseOnAuditUuid.set(false)
                                auditUuidEntered.countDown()
                                check(releaseAuditUuid.await(15, TimeUnit.SECONDS)) {
                                    "Timed out waiting inside reopenStage transaction"
                                }
                                if (opJobRef.get()?.isCancelled == true) {
                                    throw CancellationException("cancel-mid-reopenStage-rollback")
                                }
                            }
                            java.util.UUID.randomUUID().toString()
                        }
                    )

                    assertTrue(repo.startStage(StageTransitionRequest(stage1Id)) is StageTransitionResult.Success)
                    assertTrue(repo.completeStage(StageTransitionRequest(stage1Id)) is StageTransitionResult.Success)
                    val eventsBeforeCancel = db.productionStageEventDao().listByStageSync(h.bizAId, stage1Id).size
                    val auditsBeforeCancel = db.auditLogDao().listByEntitySync(
                        h.bizAId,
                        AuditAction.PRODUCTION_STAGE_REOPENED,
                        AuditEntityType.ORDER_ITEM_STAGE,
                        stage1Id
                    ).size

                    reopenUuidStep.set(0)
                    pauseOnAuditUuid.set(true)
                    val opJob = launch(Dispatchers.IO) {
                        repo.reopenStage(ReopenStageRequest(stage1Id, "Cancel mid tx"))
                    }
                    opJobRef.set(opJob)
                    try {
                        assertTrue(auditUuidEntered.await(15, TimeUnit.SECONDS))
                        assertEquals(1, coord.activeOperationCount)

                        val maintEntered = CompletableDeferred<Unit>()
                        val maintJob = launch(start = CoroutineStart.UNDISPATCHED) {
                            coord.withMaintenance(timeoutMillis = 5_000L) {
                                assertEquals(0, coord.activeOperationCount)
                                maintEntered.complete(Unit)
                            }
                        }
                        assertEquals(DatabaseMaintenancePhase.DRAINING, coord.maintenanceState.value.phase)

                        opJob.cancel(CancellationException("cancel-mid-reopenStage"))
                        releaseAuditUuid.countDown()
                        opJob.join()
                        assertTrue(opJob.isCancelled)

                        maintEntered.await()
                        maintJob.join()
                        assertEquals(DatabaseMaintenancePhase.IDLE, coord.maintenanceState.value.phase)
                        assertEquals(0, coord.activeOperationCount)
                        assertEquals(0, h.sessionStore.activeMutationLeaseCount())

                        // Verify transaction rolled back: stage stays COMPLETED, no extra event/audit row
                        assertEquals(OrderItemStageStatus.COMPLETED.name, db.orderItemProductionStageDao().getByIdSync(h.bizAId, stage1Id)!!.status)
                        assertEquals(eventsBeforeCancel, db.productionStageEventDao().listByStageSync(h.bizAId, stage1Id).size)
                        assertEquals(
                            auditsBeforeCancel,
                            db.auditLogDao().listByEntitySync(
                                h.bizAId,
                                AuditAction.PRODUCTION_STAGE_REOPENED,
                                AuditEntityType.ORDER_ITEM_STAGE,
                                stage1Id
                            ).size
                        )

                        // Also verify writeMutex is released so subsequent mutation succeeds
                        val nextReopen = repo.reopenStage(ReopenStageRequest(stage1Id, "After rollback"))
                        assertTrue("writeMutex must remain usable after cancellation rollback, got $nextReopen", nextReopen is StageTransitionResult.Success)
                    } finally {
                        releaseAuditUuid.countDown()
                        pauseOnAuditUuid.set(false)
                    }
                }
            }
        }
    }

    @Test
    fun `M6_01B_14_database_errors_map_to_DatabaseError_and_release_all_leases_and_mutex`() = runBlocking {
        withTimeout(15_000L) {
            // 1. Closed DB across all 5 operations -> DatabaseError, zero leaked leases, coordinator reusable
            val closedDb = createInMemoryDb()
            closedDb.close()
            val closedSession = ProcessAuthSessionStore()
            closedSession.markAuthenticated("biz-err", "owner-err", UserRole.OWNER, "sess-err", "dev-err")
            val closedCoord = DatabaseOperationCoordinator(isMainThread = { false })
            val closedRepo = ProductionStageRepositoryImpl(
                database = closedDb,
                sessionStore = closedSession,
                databaseOperationCoordinator = closedCoord,
                ioDispatcher = Dispatchers.IO
            )

            assertTrue(closedRepo.listProductionQueue() is ProductionQueueResult.DatabaseError)
            assertTrue(closedRepo.getOrderProductionDetail("ord-1") is OrderProductionDetailResult.DatabaseError)
            assertTrue(closedRepo.startStage(StageTransitionRequest("stg-1")) is StageTransitionResult.DatabaseError)
            assertTrue(closedRepo.completeStage(StageTransitionRequest("stg-1")) is StageTransitionResult.DatabaseError)
            assertTrue(closedRepo.reopenStage(ReopenStageRequest("stg-1", "Alasan")) is StageTransitionResult.DatabaseError)
            assertEquals(0, closedCoord.activeOperationCount)
            assertEquals(0, closedSession.activeMutationLeaseCount())

            var maintOk = false
            closedCoord.withMaintenance(timeoutMillis = 2_000L) { maintOk = true }
            assertTrue(maintOk)

            // 2. Corrupted stage status in SQLite -> DatabaseError on all 5 operations, zero leaked leases
            val corruptCoord = DatabaseOperationCoordinator(isMainThread = { false })
            val corruptDb = Room.inMemoryDatabaseBuilder(context, AppDatabase::class.java)
                .allowMainThreadQueries()
                .setQueryExecutor { it.run() }
                .setTransactionExecutor { it.run() }
                .build()
            createHarness(corruptDb, coordinator = corruptCoord).use { h ->
                h.seedStandardTenants()
                val order = h.createMixedOrder("m6-14-corrupt")
                val stageId = corruptDb.orderItemProductionStageDao()
                    .listByOrderItemSync(h.bizAId, order.items.first().id)
                    .minByOrNull { it.sequenceNumber }!!
                    .id

                corruptDb.openHelper.writableDatabase.execSQL(
                    "UPDATE order_item_production_stages SET status = 'CORRUPT_STAGE_STATUS' WHERE id = ?",
                    arrayOf(stageId)
                )

                val repo = ProductionStageRepositoryImpl(
                    database = corruptDb,
                    sessionStore = h.sessionStore,
                    databaseOperationCoordinator = corruptCoord,
                    ioDispatcher = Dispatchers.IO
                )

                assertTrue(repo.listProductionQueue() is ProductionQueueResult.DatabaseError)
                assertTrue(repo.getOrderProductionDetail(order.id) is OrderProductionDetailResult.DatabaseError)
                assertTrue(repo.startStage(StageTransitionRequest(stageId)) is StageTransitionResult.DatabaseError)
                assertTrue(repo.completeStage(StageTransitionRequest(stageId)) is StageTransitionResult.DatabaseError)
                assertTrue(repo.reopenStage(ReopenStageRequest(stageId, "Alasan")) is StageTransitionResult.DatabaseError)
                assertEquals(0, corruptCoord.activeOperationCount)
                assertEquals(0, h.sessionStore.activeMutationLeaseCount())
            }
        }
    }

    @Test
    fun `M6_01B_14_session_invalidation_permissions_and_tenant_isolation_preserve_auth_and_release_leases`() = runBlocking {
        withTimeout(15_000L) {
            val coordinator = DatabaseOperationCoordinator(isMainThread = { false })
            val db = createInMemoryDb()
            createHarness(db, coordinator = coordinator).use { h ->
                h.seedStandardTenants()
                val orderA = h.createMixedOrder("m6-14-auth-a")
                val stageAId = db.orderItemProductionStageDao()
                    .listByOrderItemSync(h.bizAId, orderA.items.first().id)
                    .minByOrNull { it.sequenceNumber }!!
                    .id

                val repo = ProductionStageRepositoryImpl(
                    database = db,
                    sessionStore = h.sessionStore,
                    databaseOperationCoordinator = coordinator,
                    ioDispatcher = Dispatchers.IO
                )

                // 1. Unauthenticated session -> UNAUTHENTICATED_SESSION, 0 DB lease
                h.sessionStore.clear()
                assertEquals(
                    ProductionAuthFailureReason.UNAUTHENTICATED_SESSION,
                    (repo.listProductionQueue() as ProductionQueueResult.AuthorizationFailure).reason
                )
                assertEquals(
                    ProductionAuthFailureReason.UNAUTHENTICATED_SESSION,
                    (repo.getOrderProductionDetail(orderA.id) as OrderProductionDetailResult.AuthorizationFailure).reason
                )
                assertEquals(
                    ProductionAuthFailureReason.UNAUTHENTICATED_SESSION,
                    (repo.startStage(StageTransitionRequest(stageAId)) as StageTransitionResult.AuthorizationFailure).reason
                )
                assertEquals(
                    ProductionAuthFailureReason.UNAUTHENTICATED_SESSION,
                    (repo.completeStage(StageTransitionRequest(stageAId)) as StageTransitionResult.AuthorizationFailure).reason
                )
                assertEquals(
                    ProductionAuthFailureReason.UNAUTHENTICATED_SESSION,
                    (repo.reopenStage(ReopenStageRequest(stageAId, "Cek")) as StageTransitionResult.AuthorizationFailure).reason
                )
                assertEquals(0, coordinator.activeOperationCount)
                assertEquals(0, h.sessionStore.activeMutationLeaseCount())

                // 2. Concurrent CLEARED / REPLACED before executeWithVerifiedLease via paused dispatcher
                suspend fun verifyPreLeaseInvalidation(action: () -> Unit, expectedReason: ProductionAuthFailureReason) {
                    suspend fun <R> runPaused(call: suspend (ProductionStageRepositoryImpl) -> R): R {
                        h.switchToOwnerA()
                        val entered = CompletableDeferred<Unit>()
                        val pending = AtomicReference<Runnable?>(null)
                        val pausedRepo = ProductionStageRepositoryImpl(
                            database = db,
                            sessionStore = h.sessionStore,
                            databaseOperationCoordinator = coordinator,
                            ioDispatcher = object : CoroutineDispatcher() {
                                override fun dispatch(context: CoroutineContext, block: Runnable) {
                                    pending.set(block)
                                    entered.complete(Unit)
                                }
                            }
                        )
                        val deferred = async(start = CoroutineStart.UNDISPATCHED) { call(pausedRepo) }
                        entered.await()
                        action()
                        pending.get()?.run()
                        val result = deferred.await()
                        assertEquals(0, coordinator.activeOperationCount)
                        assertEquals(0, h.sessionStore.activeMutationLeaseCount())
                        return result
                    }

                    assertEquals(
                        expectedReason,
                        (runPaused { it.listProductionQueue() } as ProductionQueueResult.AuthorizationFailure).reason
                    )
                    assertEquals(
                        expectedReason,
                        (runPaused { it.getOrderProductionDetail(orderA.id) } as OrderProductionDetailResult.AuthorizationFailure).reason
                    )
                    assertEquals(
                        expectedReason,
                        (runPaused { it.startStage(StageTransitionRequest(stageAId)) } as StageTransitionResult.AuthorizationFailure).reason
                    )
                    assertEquals(
                        expectedReason,
                        (runPaused { it.completeStage(StageTransitionRequest(stageAId)) } as StageTransitionResult.AuthorizationFailure).reason
                    )
                    assertEquals(
                        expectedReason,
                        (runPaused { it.reopenStage(ReopenStageRequest(stageAId, "Cek")) } as StageTransitionResult.AuthorizationFailure).reason
                    )
                }

                verifyPreLeaseInvalidation({ h.sessionStore.clear() }, ProductionAuthFailureReason.UNAUTHENTICATED_SESSION)
                verifyPreLeaseInvalidation({ h.switchToOwnerA() }, ProductionAuthFailureReason.INVALID_SESSION)

                // 3. Cashier has PRODUCTION_QUEUE_VIEW by preset, lacks UPDATE/REOPEN -> PERMISSION_DENIED;
                // revoking PRODUCTION_QUEUE_VIEW denies listProductionQueue & getOrderProductionDetail too;
                // Production emp lacks REOPEN -> PERMISSION_DENIED.
                h.switchToCashierEmployee()
                assertTrue(repo.listProductionQueue() is ProductionQueueResult.Success)
                assertTrue(repo.getOrderProductionDetail(orderA.id) is OrderProductionDetailResult.Success)
                assertEquals(
                    ProductionAuthFailureReason.PERMISSION_DENIED,
                    (repo.startStage(StageTransitionRequest(stageAId)) as StageTransitionResult.AuthorizationFailure).reason
                )
                assertEquals(
                    ProductionAuthFailureReason.PERMISSION_DENIED,
                    (repo.completeStage(StageTransitionRequest(stageAId)) as StageTransitionResult.AuthorizationFailure).reason
                )
                assertEquals(
                    ProductionAuthFailureReason.PERMISSION_DENIED,
                    (repo.reopenStage(ReopenStageRequest(stageAId, "Cek")) as StageTransitionResult.AuthorizationFailure).reason
                )
                h.grantPermission(h.cashierEmpId, PermissionCode.PRODUCTION_QUEUE_VIEW, allowed = false)
                assertEquals(
                    ProductionAuthFailureReason.PERMISSION_DENIED,
                    (repo.listProductionQueue() as ProductionQueueResult.AuthorizationFailure).reason
                )
                assertEquals(
                    ProductionAuthFailureReason.PERMISSION_DENIED,
                    (repo.getOrderProductionDetail(orderA.id) as OrderProductionDetailResult.AuthorizationFailure).reason
                )
                h.switchToProductionEmployee()
                assertEquals(
                    ProductionAuthFailureReason.PERMISSION_DENIED,
                    (repo.reopenStage(ReopenStageRequest(stageAId, "Cek")) as StageTransitionResult.AuthorizationFailure).reason
                )

                // 4. Tenant isolation: Owner B cannot view or mutate bizA order/stage
                h.switchToOwnerB()
                assertEquals(ProductionQueueResult.Success(emptyList()), repo.listProductionQueue())
                assertEquals(OrderProductionDetailResult.NotFound, repo.getOrderProductionDetail(orderA.id))
                assertTrue(repo.startStage(StageTransitionRequest(stageAId)) is StageTransitionResult.StateConflict)
                assertTrue(repo.completeStage(StageTransitionRequest(stageAId)) is StageTransitionResult.StateConflict)
                assertTrue(repo.reopenStage(ReopenStageRequest(stageAId, "Cross tenant")) is StageTransitionResult.StateConflict)

                // 5. Locked DB session (with locked_at set per SQLite trigger) -> INVALID_SESSION / auth failure
                h.switchToOwnerA()
                db.openHelper.writableDatabase.execSQL(
                    "UPDATE user_sessions SET status = ?, locked_at = ? WHERE id = ?",
                    arrayOf<Any>(UserSessionStatus.LOCKED.name, h.clockMillis.get() + 1_000L, h.ownerASessId)
                )
                assertTrue(repo.listProductionQueue() is ProductionQueueResult.AuthorizationFailure)
                assertTrue(repo.getOrderProductionDetail(orderA.id) is OrderProductionDetailResult.AuthorizationFailure)
                assertTrue(repo.startStage(StageTransitionRequest(stageAId)) is StageTransitionResult.AuthorizationFailure)
                assertTrue(repo.completeStage(StageTransitionRequest(stageAId)) is StageTransitionResult.AuthorizationFailure)
                assertTrue(repo.reopenStage(ReopenStageRequest(stageAId, "Locked")) is StageTransitionResult.AuthorizationFailure)
                assertEquals(0, coordinator.activeOperationCount)
                assertEquals(0, h.sessionStore.activeMutationLeaseCount())
            }
        }
    }

    private fun isIgnoredRoomNoise(upperSql: String): Boolean {
        return upperSql.contains("ROOM_TABLE_MODIFICATION_LOG") || upperSql == "BEGIN IMMEDIATE"
    }

    private fun createHarness(
        db: AppDatabase,
        coordinator: DatabaseOperationCoordinator = DatabaseOperationCoordinator(isMainThread = { false })
    ): M4DomainCTestHarness = M4DomainCTestHarness(
        db = db,
        sessionStore = ProcessAuthSessionStore(),
        handoverPolicyStore = InMemoryHandoverPolicyStore(),
        clockMillis = AtomicLong(1_742_032_800_000L)
    ).also {
        // Ensure passed coordinator isn't unused if caller wants its own test instance
        checkNotNull(coordinator)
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

    private suspend fun assertThrowsMaintenanceInProgress(block: suspend () -> Unit) {
        try {
            block()
            fail("Expected DatabaseMaintenanceInProgressException")
        } catch (_: DatabaseMaintenanceInProgressException) {
            // expected
        }
    }
}
