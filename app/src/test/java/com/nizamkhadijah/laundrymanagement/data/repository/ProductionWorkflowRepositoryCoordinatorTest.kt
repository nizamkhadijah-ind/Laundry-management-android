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
import com.nizamkhadijah.laundrymanagement.domain.production.CanonicalMediumStage
import com.nizamkhadijah.laundrymanagement.domain.production.ConfigureMediumWorkflowInput
import com.nizamkhadijah.laundrymanagement.domain.production.HandoverPolicyResult
import com.nizamkhadijah.laundrymanagement.domain.production.HandoverPolicyStore
import com.nizamkhadijah.laundrymanagement.domain.production.InMemoryHandoverPolicyStore
import com.nizamkhadijah.laundrymanagement.domain.production.ProductionAuthFailureReason
import com.nizamkhadijah.laundrymanagement.domain.production.StageActivationSetting
import com.nizamkhadijah.laundrymanagement.domain.production.WorkflowConfigResult
import com.nizamkhadijah.laundrymanagement.domain.production.WorkflowQueryResult
import com.nizamkhadijah.laundrymanagement.domain.security.ProcessAuthSessionStore
import java.lang.reflect.InvocationTargetException
import java.util.Collections
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap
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
class ProductionWorkflowRepositoryCoordinatorTest {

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
    fun `M6_01B_16_constructor_requires_explicit_databaseOperationCoordinator_without_default`() {
        val nonSyntheticConstructors = ProductionWorkflowRepositoryImpl::class.java.declaredConstructors
            .filterNot { it.isSynthetic }
        assertEquals(
            "Expected exactly one non-synthetic constructor on ProductionWorkflowRepositoryImpl",
            1,
            nonSyntheticConstructors.size
        )
        val primaryConstructor = nonSyntheticConstructors.single()
        assertTrue(
            "Primary constructor must require DatabaseOperationCoordinator",
            primaryConstructor.parameterTypes.contains(DatabaseOperationCoordinator::class.java)
        )

        val syntheticBridge = ProductionWorkflowRepositoryImpl::class.java.declaredConstructors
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
            args[2] = InMemoryHandoverPolicyStore()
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
    fun `M6_01B_16_appContainer_injects_singleton_coordinator_into_productionWorkflowRepository`() = runBlocking {
        withTimeout(10_000L) {
            val app = context as ZamiraWashApplication
            val container = app.appContainer
            container.processAuthSessionStore.markAuthenticated(
                businessId = "biz-singleton-wf",
                userId = "owner-singleton-wf",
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

                assertThrowsMaintenanceInProgress { container.productionWorkflowRepository.getActiveDefaultWorkflow() }
                assertThrowsMaintenanceInProgress {
                    container.productionWorkflowRepository.configureMediumWorkflow(validWorkflowInput())
                }
                assertThrowsMaintenanceInProgress { container.productionWorkflowRepository.isPartialHandoverEnabled() }
                assertThrowsMaintenanceInProgress {
                    container.productionWorkflowRepository.setPartialHandoverEnabled(true)
                }
                assertEquals(0, container.processAuthSessionStore.activeMutationLeaseCount())

                // Same singleton coordinator gates previously integrated repositories
                assertThrowsMaintenanceInProgress { container.productionStageRepository.listProductionQueue() }
                assertThrowsMaintenanceInProgress { container.businessRepository.hasPrimaryBusiness() }
                assertThrowsMaintenanceInProgress { container.orderReadRepository.listOrders() }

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
    fun `M6_01B_16_all_4_operations_run_sql_inside_db_lease_and_never_hold_db_lease_during_policy_store`() = runBlocking {
        withTimeout(15_000L) {
            val coordinator = DatabaseOperationCoordinator(isMainThread = { false })
            val captureEvents = AtomicBoolean(false)
            val observedSqlLeaseCounts = Collections.synchronizedList(mutableListOf<Pair<String, Int>>())
            val timeline = Collections.synchronizedList(mutableListOf<String>())
            val beginTransactionCount = AtomicInteger(0)
            val savepointCount = AtomicInteger(0)

            val db = createInMemoryDb { sql ->
                if (captureEvents.get()) {
                    val upper = sql.trim().uppercase()
                    if (isIgnoredRoomNoise(upper)) return@createInMemoryDb
                    observedSqlLeaseCounts.add(sql to coordinator.activeOperationCount)
                    if (upper.startsWith("BEGIN EXCLUSIVE") || upper.startsWith("BEGIN DEFERRED")) {
                        beginTransactionCount.incrementAndGet()
                        timeline.add("DB_TX_BEGIN(lease=${coordinator.activeOperationCount})")
                    } else if (upper.startsWith("END TRANSACTION") || upper.startsWith("COMMIT")) {
                        timeline.add("DB_TX_COMMIT(lease=${coordinator.activeOperationCount})")
                    } else {
                        timeline.add("DB_SQL(lease=${coordinator.activeOperationCount}):$upper")
                    }
                    if (upper.startsWith("SAVEPOINT")) {
                        savepointCount.incrementAndGet()
                    }
                }
            }

            createHarness(db).use { h ->
                h.seedStandardTenants()
                val spyPolicyStore = SpyHandoverPolicyStore(
                    coordinator = coordinator,
                    timeline = timeline
                )
                val repo = ProductionWorkflowRepositoryImpl(
                    database = db,
                    sessionStore = h.sessionStore,
                    handoverPolicyStore = spyPolicyStore,
                    databaseOperationCoordinator = coordinator,
                    ioDispatcher = Dispatchers.IO,
                    utcTimeProvider = { h.clockMillis.get() }
                )

                fun resetTracking() {
                    observedSqlLeaseCounts.clear()
                    timeline.clear()
                    beginTransactionCount.set(0)
                    savepointCount.set(0)
                }

                // 1. getActiveDefaultWorkflow
                resetTracking()
                captureEvents.set(true)
                val queryRes = repo.getActiveDefaultWorkflow()
                captureEvents.set(false)
                assertTrue("Expected Success, got $queryRes", queryRes is WorkflowQueryResult.Success)
                assertEquals(8, (queryRes as WorkflowQueryResult.Success).workflow.stages.size)
                assertTrue(observedSqlLeaseCounts.isNotEmpty())
                assertTrue(
                    "All SQL in getActiveDefaultWorkflow must run with activeOperationCount == 1: $observedSqlLeaseCounts",
                    observedSqlLeaseCounts.all { it.second == 1 }
                )
                assertEquals(1, beginTransactionCount.get())
                assertEquals(0, savepointCount.get())
                assertEquals(0, coordinator.activeOperationCount)
                assertEquals(0, h.sessionStore.activeMutationLeaseCount())

                // 2. configureMediumWorkflow (in-place update when unreferenced)
                resetTracking()
                captureEvents.set(true)
                val inPlaceRes = repo.configureMediumWorkflow(
                    ConfigureMediumWorkflowInput(
                        stageSettings = listOf(StageActivationSetting(CanonicalMediumStage.DRYING.name, false))
                    )
                )
                captureEvents.set(false)
                assertTrue("Expected Success, got $inPlaceRes", inPlaceRes is WorkflowConfigResult.Success)
                assertFalse((inPlaceRes as WorkflowConfigResult.Success).versionedForkCreated)
                assertTrue(observedSqlLeaseCounts.isNotEmpty())
                assertTrue(observedSqlLeaseCounts.all { it.second == 1 })
                assertEquals(1, beginTransactionCount.get())
                assertEquals(0, savepointCount.get())
                assertEquals(0, coordinator.activeOperationCount)
                assertEquals(0, h.sessionStore.activeMutationLeaseCount())

                // 2b. configureMediumWorkflow (versioned fork when referenced by order snapshot)
                h.createMixedOrder("m6-16-fork-ref")
                resetTracking()
                captureEvents.set(true)
                val forkRes = repo.configureMediumWorkflow(
                    ConfigureMediumWorkflowInput(
                        workflowName = "Alur Medium Forked",
                        stageSettings = listOf(
                            StageActivationSetting(CanonicalMediumStage.WASHING.name, true, "Cuci Spesial"),
                            StageActivationSetting(CanonicalMediumStage.DRYING.name, true)
                        )
                    )
                )
                captureEvents.set(false)
                assertTrue("Expected fork Success, got $forkRes", forkRes is WorkflowConfigResult.Success)
                assertTrue((forkRes as WorkflowConfigResult.Success).versionedForkCreated)
                assertEquals(2L, forkRes.workflow.versionNumber)
                assertTrue(observedSqlLeaseCounts.isNotEmpty())
                assertTrue(observedSqlLeaseCounts.all { it.second == 1 })
                assertEquals(1, beginTransactionCount.get())
                assertEquals(0, savepointCount.get())
                assertEquals(0, coordinator.activeOperationCount)
                assertEquals(0, h.sessionStore.activeMutationLeaseCount())

                // 3. isPartialHandoverEnabled -> DB lease for auth, released before policy store read
                resetTracking()
                captureEvents.set(true)
                val isEnabledRes = repo.isPartialHandoverEnabled()
                captureEvents.set(false)
                assertEquals(HandoverPolicyResult.Success(false), isEnabledRes)
                assertTrue(observedSqlLeaseCounts.isNotEmpty())
                assertTrue(
                    "All SQL in isPartialHandoverEnabled must run with activeOperationCount == 1: $observedSqlLeaseCounts",
                    observedSqlLeaseCounts.all { it.second == 1 }
                )
                assertEquals(1, beginTransactionCount.get())
                assertEquals(0, savepointCount.get())
                assertEquals(listOf(0), spyPolicyStore.observedLeaseCountsDuringRead)
                val readCommitIdx = timeline.indexOfFirst { it.startsWith("DB_TX_COMMIT") }
                val policyReadIdx = timeline.indexOfFirst { it == "POLICY_READ(lease=0)" }
                assertTrue("Expected DB_TX_COMMIT before POLICY_READ, timeline=$timeline", readCommitIdx in 0 until policyReadIdx)
                assertEquals(0, coordinator.activeOperationCount)
                assertEquals(0, h.sessionStore.activeMutationLeaseCount())

                // 4. setPartialHandoverEnabled -> DB lease #1 (auth), release, policy store write (lease=0), DB lease #2 (audit)
                resetTracking()
                captureEvents.set(true)
                val setEnabledRes = repo.setPartialHandoverEnabled(true)
                captureEvents.set(false)
                assertEquals(HandoverPolicyResult.Success(true), setEnabledRes)
                assertTrue(observedSqlLeaseCounts.isNotEmpty())
                assertTrue(
                    "All SQL in setPartialHandoverEnabled must run with activeOperationCount == 1: $observedSqlLeaseCounts",
                    observedSqlLeaseCounts.all { it.second == 1 }
                )
                assertEquals("Expected 2 Room transactions (auth + audit)", 2, beginTransactionCount.get())
                assertEquals(0, savepointCount.get())
                assertEquals(listOf(0), spyPolicyStore.observedLeaseCountsDuringWrite)
                val firstCommitIdx = timeline.indexOfFirst { it.startsWith("DB_TX_COMMIT") }
                val policyWriteIdx = timeline.indexOfFirst { it == "POLICY_WRITE(lease=0)" }
                val secondTxBeginIdx = timeline.indexOfLast { it.startsWith("DB_TX_BEGIN") }
                val auditSqlIdx = timeline.indexOfFirst { it.contains("AUDIT_LOGS") }
                assertTrue(
                    "Expected [DB auth commit -> POLICY_WRITE(lease=0) -> DB audit tx], timeline=$timeline",
                    firstCommitIdx in 0 until policyWriteIdx &&
                        policyWriteIdx < secondTxBeginIdx &&
                        secondTxBeginIdx < auditSqlIdx
                )
                assertEquals(
                    1,
                    db.auditLogDao().listByEntitySync(
                        h.bizAId,
                        AuditAction.PRODUCTION_PARTIAL_HANDOVER_POLICY_UPDATED,
                        AuditEntityType.PRODUCTION_WORKFLOW,
                        h.bizAId
                    ).size
                )
                assertEquals(0, coordinator.activeOperationCount)
                assertEquals(0, h.sessionStore.activeMutationLeaseCount())
            }
        }
    }

    @Test
    fun `M6_01B_16_maintenance_active_rejects_all_4_operations_with_zero_sql_and_zero_policy_calls_then_resumes`() = runBlocking {
        withTimeout(15_000L) {
            val coordinator = DatabaseOperationCoordinator(isMainThread = { false })
            val sqlCount = AtomicInteger(0)
            val trackSql = AtomicBoolean(false)
            val db = createInMemoryDb { sql ->
                if (trackSql.get() && !isIgnoredRoomNoise(sql.trim().uppercase())) {
                    sqlCount.incrementAndGet()
                }
            }
            createHarness(db).use { h ->
                h.seedStandardTenants()
                val spyPolicyStore = SpyHandoverPolicyStore(coordinator = coordinator)
                val repo = ProductionWorkflowRepositoryImpl(
                    database = db,
                    sessionStore = h.sessionStore,
                    handoverPolicyStore = spyPolicyStore,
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
                assertThrowsMaintenanceInProgress { repo.getActiveDefaultWorkflow() }
                assertThrowsMaintenanceInProgress { repo.configureMediumWorkflow(validWorkflowInput()) }
                assertThrowsMaintenanceInProgress { repo.isPartialHandoverEnabled() }
                assertThrowsMaintenanceInProgress { repo.setPartialHandoverEnabled(true) }
                trackSql.set(false)

                assertEquals("Zero app SQL must execute during maintenance", 0, sqlCount.get())
                assertEquals("HandoverPolicyStore must not be read during maintenance", 0, spyPolicyStore.readCallCount.get())
                assertEquals("HandoverPolicyStore must not be written during maintenance", 0, spyPolicyStore.writeCallCount.get())
                assertEquals(0, coordinator.activeOperationCount)
                assertEquals(0, h.sessionStore.activeMutationLeaseCount())

                releaseMaint.complete(Unit)
                maintJob.join()
                assertEquals(DatabaseMaintenancePhase.IDLE, coordinator.maintenanceState.value.phase)

                assertTrue(repo.getActiveDefaultWorkflow() is WorkflowQueryResult.Success)
                assertTrue(repo.configureMediumWorkflow(validWorkflowInput()) is WorkflowConfigResult.Success)
                assertEquals(HandoverPolicyResult.Success(false), repo.isPartialHandoverEnabled())
                assertEquals(HandoverPolicyResult.Success(true), repo.setPartialHandoverEnabled(true))
                assertEquals(0, coordinator.activeOperationCount)
                assertEquals(0, h.sessionStore.activeMutationLeaseCount())
            }
        }
    }

    @Test
    fun `M6_01B_16_draining_waits_for_active_operations_rejects_new_and_does_not_block_on_policy_store`() = runBlocking {
        withTimeout(20_000L) {
            val coordinator = DatabaseOperationCoordinator(isMainThread = { false })
            val pauseNextWorkflowSelect = AtomicBoolean(false)
            val selectEntered = AtomicReference<CountDownLatch?>(null)
            val allowSelectFinish = AtomicReference<CountDownLatch?>(null)
            val pauseNextSessionSelect = AtomicBoolean(false)
            val sessionSelectEntered = AtomicReference<CountDownLatch?>(null)
            val allowSessionSelectFinish = AtomicReference<CountDownLatch?>(null)
            val pauseNextClock = AtomicBoolean(false)
            val clockEntered = AtomicReference<CountDownLatch?>(null)
            val allowClockFinish = AtomicReference<CountDownLatch?>(null)
            val incomingSqlCount = AtomicInteger(0)
            val trackIncomingSql = AtomicBoolean(false)

            val db = createInMemoryDb { sql ->
                val upper = sql.trim().uppercase()
                if (isIgnoredRoomNoise(upper)) return@createInMemoryDb
                if (pauseNextWorkflowSelect.get() && upper.contains("SELECT") && upper.contains("FROM PRODUCTION_WORKFLOWS")) {
                    pauseNextWorkflowSelect.set(false)
                    selectEntered.get()?.countDown()
                    val gate = allowSelectFinish.get()
                    check(gate != null && gate.await(5, TimeUnit.SECONDS)) {
                        "Timed out waiting inside active workflow select"
                    }
                } else if (pauseNextSessionSelect.get() && upper.contains("SELECT") && upper.contains("FROM BUSINESSES")) {
                    pauseNextSessionSelect.set(false)
                    sessionSelectEntered.get()?.countDown()
                    val gate = allowSessionSelectFinish.get()
                    check(gate != null && gate.await(5, TimeUnit.SECONDS)) {
                        "Timed out waiting inside active session auth select"
                    }
                } else if (trackIncomingSql.get() && upper.let {
                        it.contains("PRODUCTION_WORKFLOWS") ||
                            it.contains("PRODUCTION_STAGES") ||
                            it.contains("BUSINESSES") ||
                            it.contains("AUDIT_LOGS")
                    }
                ) {
                    incomingSqlCount.incrementAndGet()
                }
            }

            createHarness(db).use { h ->
                h.seedStandardTenants()
                val spyPolicyStore = SpyHandoverPolicyStore(coordinator = coordinator)
                val repo = ProductionWorkflowRepositoryImpl(
                    database = db,
                    sessionStore = h.sessionStore,
                    handoverPolicyStore = spyPolicyStore,
                    databaseOperationCoordinator = coordinator,
                    ioDispatcher = Dispatchers.IO,
                    utcTimeProvider = {
                        if (pauseNextClock.compareAndSet(true, false)) {
                            clockEntered.get()?.countDown()
                            val gate = allowClockFinish.get()
                            check(gate != null && gate.await(5, TimeUnit.SECONDS)) {
                                "Timed out waiting inside active mutation"
                            }
                        }
                        h.clockMillis.get()
                    }
                )

                // Part A: DRAINING waits for active getActiveDefaultWorkflow
                run {
                    val entered = CountDownLatch(1)
                    val release = CountDownLatch(1)
                    selectEntered.set(entered)
                    allowSelectFinish.set(release)
                    pauseNextWorkflowSelect.set(true)

                    val activeJob = async(Dispatchers.IO) { repo.getActiveDefaultWorkflow() }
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
                        assertTrue(activeJob.await() is WorkflowQueryResult.Success)
                        maintEntered.await()
                        maintJob.join()
                        assertEquals(DatabaseMaintenancePhase.IDLE, coordinator.maintenanceState.value.phase)
                    } finally {
                        release.countDown()
                        pauseNextWorkflowSelect.set(false)
                    }
                }

                // Part B: DRAINING waits for active configureMediumWorkflow
                run {
                    val entered = CountDownLatch(1)
                    val release = CountDownLatch(1)
                    clockEntered.set(entered)
                    allowClockFinish.set(release)
                    pauseNextClock.set(true)

                    val activeJob = async(Dispatchers.IO) { repo.configureMediumWorkflow(validWorkflowInput()) }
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
                        assertTrue(activeJob.await() is WorkflowConfigResult.Success)
                        maintEntered.await()
                        maintJob.join()
                    } finally {
                        release.countDown()
                        pauseNextClock.set(false)
                    }
                }

                // Part C: DRAINING waits for active isPartialHandoverEnabled auth phase & setPartialHandoverEnabled audit phase
                run {
                    val entered = CountDownLatch(1)
                    val release = CountDownLatch(1)
                    sessionSelectEntered.set(entered)
                    allowSessionSelectFinish.set(release)
                    pauseNextSessionSelect.set(true)

                    val activePolicyRead = async(Dispatchers.IO) { repo.isPartialHandoverEnabled() }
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
                        assertTrue(activePolicyRead.await() is HandoverPolicyResult.Success)
                        maintEntered.await()
                        maintJob.join()
                    } finally {
                        release.countDown()
                        pauseNextSessionSelect.set(false)
                    }
                }

                run {
                    val entered = CountDownLatch(1)
                    val release = CountDownLatch(1)
                    clockEntered.set(entered)
                    allowClockFinish.set(release)
                    pauseNextClock.set(true)

                    val activePolicyWriteAudit = async(Dispatchers.IO) { repo.setPartialHandoverEnabled(true) }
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
                        assertEquals(HandoverPolicyResult.Success(true), activePolicyWriteAudit.await())
                        maintEntered.await()
                        maintJob.join()
                    } finally {
                        release.countDown()
                        pauseNextClock.set(false)
                    }
                }

                // Part D: Maintenance does NOT wait when HandoverPolicyStore is suspended (no DB lease held!),
                // and Phase 3 audit is rejected by active maintenance without corrupting leases.
                run {
                    val policyEntered = CompletableDeferred<Unit>()
                    val releasePolicy = CompletableDeferred<Unit>()
                    spyPolicyStore.onNextWriteSuspend = {
                        assertEquals("DB lease must NOT be held inside HandoverPolicyStore", 0, coordinator.activeOperationCount)
                        policyEntered.complete(Unit)
                        releasePolicy.await()
                    }

                    val auditsBefore = db.auditLogDao().listByEntitySync(
                        h.bizAId,
                        AuditAction.PRODUCTION_PARTIAL_HANDOVER_POLICY_UPDATED,
                        AuditEntityType.PRODUCTION_WORKFLOW,
                        h.bizAId
                    ).size

                    val opDeferred = async(Dispatchers.IO) {
                        runCatching { repo.setPartialHandoverEnabled(false) }
                    }
                    policyEntered.await()
                    assertEquals(0, coordinator.activeOperationCount)

                    // Maintenance enters MAINTENANCE_ACTIVE immediately without waiting for HandoverPolicyStore!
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

                    // Now release policy store while maintenance is active -> Phase 3 audit fails with DatabaseMaintenanceInProgressException
                    releasePolicy.complete(Unit)
                    val opErr = opDeferred.await().exceptionOrNull()
                    assertTrue(
                        "Expected Phase 3 audit to reject with DatabaseMaintenanceInProgressException, got $opErr",
                        opErr is DatabaseMaintenanceInProgressException
                    )
                    // Consistency boundary: policy store was already updated before Phase 3, audit was NOT written
                    assertFalse(spyPolicyStore.isPartialHandoverEnabled(h.bizAId))
                    assertEquals(
                        auditsBefore,
                        db.auditLogDao().listByEntitySync(
                            h.bizAId,
                            AuditAction.PRODUCTION_PARTIAL_HANDOVER_POLICY_UPDATED,
                            AuditEntityType.PRODUCTION_WORKFLOW,
                            h.bizAId
                        ).size
                    )
                    assertEquals(0, coordinator.activeOperationCount)
                    assertEquals(0, h.sessionStore.activeMutationLeaseCount())

                    releaseMaint.complete(Unit)
                    maintJob.join()
                }

                // Part E: During DRAINING, all 4 incoming operations are rejected fast with 0 SQL & 0 policy calls
                run {
                    val holderEntered = CompletableDeferred<Unit>()
                    val releaseHolder = CompletableDeferred<Unit>()
                    val holderJob = launch(Dispatchers.IO) {
                        coordinator.withDatabaseOperation {
                            holderEntered.complete(Unit)
                            releaseHolder.await()
                        }
                    }
                    val prevPolicyReads = spyPolicyStore.readCallCount.get()
                    val prevPolicyWrites = spyPolicyStore.writeCallCount.get()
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
                        assertThrowsMaintenanceInProgress { repo.getActiveDefaultWorkflow() }
                        assertThrowsMaintenanceInProgress { repo.configureMediumWorkflow(validWorkflowInput()) }
                        assertThrowsMaintenanceInProgress { repo.isPartialHandoverEnabled() }
                        assertThrowsMaintenanceInProgress { repo.setPartialHandoverEnabled(true) }
                        trackIncomingSql.set(false)

                        assertEquals(0, incomingSqlCount.get())
                        assertEquals(prevPolicyReads, spyPolicyStore.readCallCount.get())
                        assertEquals(prevPolicyWrites, spyPolicyStore.writeCallCount.get())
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

                // Part F: Incoming configureMediumWorkflow staged past session lease fails fast on DRAINING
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
                    val stagedRepo2 = ProductionWorkflowRepositoryImpl(
                        database = db,
                        sessionStore = h.sessionStore,
                        handoverPolicyStore = spyPolicyStore,
                        databaseOperationCoordinator = coordinator,
                        ioDispatcher = pausedDispatcher
                    )

                    val op1Entered = CountDownLatch(1)
                    val releaseOp1 = CountDownLatch(1)
                    clockEntered.set(op1Entered)
                    allowClockFinish.set(releaseOp1)

                    val op2Result = CompletableDeferred<Throwable?>()
                    val op2Job = launch(start = CoroutineStart.UNDISPATCHED) {
                        try {
                            stagedRepo2.configureMediumWorkflow(validWorkflowInput())
                            op2Result.complete(null)
                        } catch (t: Throwable) {
                            op2Result.complete(t)
                        }
                    }
                    op2DispatchEntered.await()

                    pauseNextClock.set(true)
                    val op1Job = async(Dispatchers.IO) {
                        repo.configureMediumWorkflow(validWorkflowInput())
                    }
                    try {
                        assertTrue(op1Entered.await(5, TimeUnit.SECONDS))
                        assertEquals(1, coordinator.activeOperationCount)

                        val maintEntered = CompletableDeferred<Unit>()
                        val maintJob = launch(start = CoroutineStart.UNDISPATCHED) {
                            coordinator.withMaintenance(timeoutMillis = 5_000L) {
                                maintEntered.complete(Unit)
                            }
                        }
                        assertEquals(DatabaseMaintenancePhase.DRAINING, coordinator.maintenanceState.value.phase)

                        val runnable2 = op2PendingRunnable.get()!!
                        val ioDispatchedDone = CountDownLatch(1)
                        Dispatchers.IO.dispatch(
                            EmptyCoroutineContext,
                            Runnable {
                                runnable2.run()
                                ioDispatchedDone.countDown()
                            }
                        )
                        assertTrue(ioDispatchedDone.await(5, TimeUnit.SECONDS))
                        assertEquals(1, coordinator.activeOperationCount)
                        assertFalse(maintEntered.isCompleted)

                        releaseOp1.countDown()
                        assertTrue(op1Job.await() is WorkflowConfigResult.Success)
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
    fun `M6_01B_16_cancellation_and_db_exceptions_release_leases_mutex_and_rollback_atomically`() = runBlocking {
        withTimeout(30_000L) {
            // 1. Pre-IO cancellation across all 4 operations releases session lease & acquires 0 DB leases
            run {
                val preIoDb = createInMemoryDb()
                createHarness(preIoDb).use { h ->
                    h.seedStandardTenants()

                    suspend fun verifyPreIoCancel(label: String, call: suspend (ProductionWorkflowRepositoryImpl) -> Unit) {
                        val dispatchEntered = CompletableDeferred<Unit>()
                        val pendingDispatch = AtomicReference<Runnable?>(null)
                        val pausedDispatcher = object : CoroutineDispatcher() {
                            override fun dispatch(context: CoroutineContext, block: Runnable) {
                                pendingDispatch.set(block)
                                dispatchEntered.complete(Unit)
                            }
                        }
                        val coord = DatabaseOperationCoordinator(isMainThread = { false })
                        val spyStore = SpyHandoverPolicyStore(coordinator = coord)
                        val repo = ProductionWorkflowRepositoryImpl(
                            database = preIoDb,
                            sessionStore = h.sessionStore,
                            handoverPolicyStore = spyStore,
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

                    verifyPreIoCancel("getActiveDefaultWorkflow") { it.getActiveDefaultWorkflow() }
                    verifyPreIoCancel("configureMediumWorkflow") { it.configureMediumWorkflow(validWorkflowInput()) }
                    verifyPreIoCancel("isPartialHandoverEnabled") { it.isPartialHandoverEnabled() }
                    verifyPreIoCancel("setPartialHandoverEnabled") { it.setPartialHandoverEnabled(true) }
                }
            }

            // 2. Queued on writeMutex cancellation releases op2's DB lease & session lease without blocking op1
            run {
                val coord = DatabaseOperationCoordinator(isMainThread = { false })
                val op1Entered = CountDownLatch(1)
                val releaseOp1 = CountDownLatch(1)
                val pauseOp1 = AtomicBoolean(false)
                val db = createInMemoryDb()
                createHarness(db).use { h ->
                    h.seedStandardTenants()
                    val spyStore = SpyHandoverPolicyStore(coordinator = coord)
                    val dispatchCounter = AtomicInteger(0)
                    val op2DispatchEntered = CompletableDeferred<Unit>()
                    val op2Runnable = AtomicReference<Runnable?>(null)

                    val sharedRepo = ProductionWorkflowRepositoryImpl(
                        database = db,
                        sessionStore = h.sessionStore,
                        handoverPolicyStore = spyStore,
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

                    val op2Job = launch(Dispatchers.IO) {
                        sharedRepo.configureMediumWorkflow(
                            ConfigureMediumWorkflowInput(
                                workflowName = "Should Be Cancelled",
                                stageSettings = listOf(StageActivationSetting(CanonicalMediumStage.WASHING.name, true))
                            )
                        )
                    }
                    op2DispatchEntered.await()

                    pauseOp1.set(true)
                    val op1Job = async(Dispatchers.IO) {
                        sharedRepo.configureMediumWorkflow(validWorkflowInput())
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
                        assertEquals(2, coord.activeOperationCount)

                        op2Job.cancel(CancellationException("cancel-while-queued-on-writeMutex"))
                        leaseTwoReleased.await()
                        assertEquals(1, coord.activeOperationCount)
                        observerJob.cancel()

                        releaseOp1.countDown()
                        assertTrue(op1Job.await() is WorkflowConfigResult.Success)
                        op2Job.join()
                        assertTrue(op2Job.isCancelled)
                        assertEquals(1L, db.productionWorkflowDao().getActiveDefaultSync(h.bizAId)!!.versionNumber)
                        assertEquals(0, coord.activeOperationCount)
                        assertEquals(0, h.sessionStore.activeMutationLeaseCount())
                    } finally {
                        observerJob.cancel()
                        releaseOp1.countDown()
                        pauseOp1.set(false)
                    }
                }
            }

            // 3. Mid-transaction cancellation in configureMediumWorkflow rolls back workflow fork + stages + audit atomically
            run {
                val coord = DatabaseOperationCoordinator(isMainThread = { false })
                val uuidEntered = CountDownLatch(1)
                val releaseUuid = CountDownLatch(1)
                val pauseOnAuditUuid = AtomicBoolean(false)
                val uuidStep = AtomicInteger(0)
                val opJobRef = AtomicReference<Job?>(null)
                val db = createInMemoryDb()
                createHarness(db).use { h ->
                    h.seedStandardTenants()
                    val spyStore = SpyHandoverPolicyStore(coordinator = coord)
                    val repo = ProductionWorkflowRepositoryImpl(
                        database = db,
                        sessionStore = h.sessionStore,
                        handoverPolicyStore = spyStore,
                        databaseOperationCoordinator = coord,
                        ioDispatcher = Dispatchers.IO,
                        utcTimeProvider = { h.clockMillis.get() },
                        uuidGenerator = {
                            // Inside forked configureMediumWorkflow:
                            // 1 = newWorkflowId, 2..9 = 8 stage IDs, 10 = audit log ID (after workflow & stage DB writes!)
                            if (pauseOnAuditUuid.get() && uuidStep.incrementAndGet() == 10) {
                                pauseOnAuditUuid.set(false)
                                uuidEntered.countDown()
                                check(releaseUuid.await(15, TimeUnit.SECONDS)) { "Timed out in configureMediumWorkflow" }
                                if (opJobRef.get()?.isCancelled == true) {
                                    throw CancellationException("cancel-mid-configureMediumWorkflow-rollback")
                                }
                            }
                            UUID.randomUUID().toString()
                        }
                    )

                    val wfBefore = db.productionWorkflowDao().getActiveDefaultSync(h.bizAId)!!
                    val auditsBefore = db.auditLogDao().countByBusinessIdSync(h.bizAId)

                    uuidStep.set(0)
                    pauseOnAuditUuid.set(true)
                    val opJob = launch(Dispatchers.IO) {
                        repo.configureMediumWorkflow(
                            ConfigureMediumWorkflowInput(
                                workflowName = "Rolled Back Fork",
                                stageSettings = listOf(StageActivationSetting(CanonicalMediumStage.DRYING.name, false))
                            )
                        )
                    }
                    opJobRef.set(opJob)
                    try {
                        assertTrue(uuidEntered.await(15, TimeUnit.SECONDS))
                        assertEquals(1, coord.activeOperationCount)

                        val maintEntered = CompletableDeferred<Unit>()
                        val maintJob = launch(start = CoroutineStart.UNDISPATCHED) {
                            coord.withMaintenance(timeoutMillis = 5_000L) {
                                assertEquals(0, coord.activeOperationCount)
                                maintEntered.complete(Unit)
                            }
                        }
                        assertEquals(DatabaseMaintenancePhase.DRAINING, coord.maintenanceState.value.phase)

                        opJob.cancel(CancellationException("cancel-mid-tx"))
                        releaseUuid.countDown()
                        opJob.join()
                        assertTrue(opJob.isCancelled)

                        maintEntered.await()
                        maintJob.join()
                        assertEquals(DatabaseMaintenancePhase.IDLE, coord.maintenanceState.value.phase)
                        assertEquals(0, coord.activeOperationCount)
                        assertEquals(0, h.sessionStore.activeMutationLeaseCount())

                        // Verify complete rollback: original workflow remains active default, 0 extra audit rows
                        val wfAfter = db.productionWorkflowDao().getActiveDefaultSync(h.bizAId)!!
                        assertEquals(wfBefore.id, wfAfter.id)
                        assertEquals(wfBefore.name, wfAfter.name)
                        assertEquals(1L, wfAfter.versionNumber)
                        assertEquals(auditsBefore, db.auditLogDao().countByBusinessIdSync(h.bizAId))

                        // Verify writeMutex is released and reusable
                        val followUp = repo.configureMediumWorkflow(
                            ConfigureMediumWorkflowInput(
                                workflowName = "Succeeded After Rollback",
                                stageSettings = listOf(StageActivationSetting(CanonicalMediumStage.DRYING.name, false))
                            )
                        )
                        assertTrue("Expected followUp Success, got $followUp", followUp is WorkflowConfigResult.Success)
                        assertEquals(2L, (followUp as WorkflowConfigResult.Success).workflow.versionNumber)
                    } finally {
                        releaseUuid.countDown()
                        pauseOnAuditUuid.set(false)
                    }
                }
            }

            // 4. Cancellation while awaiting HandoverPolicyStore releases session lease with 0 DB leases
            run {
                val coord = DatabaseOperationCoordinator(isMainThread = { false })
                val db = createInMemoryDb()
                createHarness(db).use { h ->
                    h.seedStandardTenants()
                    val spyStore = SpyHandoverPolicyStore(coordinator = coord)
                    val repo = ProductionWorkflowRepositoryImpl(
                        database = db,
                        sessionStore = h.sessionStore,
                        handoverPolicyStore = spyStore,
                        databaseOperationCoordinator = coord,
                        ioDispatcher = Dispatchers.IO
                    )

                    val policyEntered = CompletableDeferred<Unit>()
                    val releasePolicy = CompletableDeferred<Unit>()
                    spyStore.onNextWriteSuspend = {
                        policyEntered.complete(Unit)
                        releasePolicy.await()
                    }
                    val auditsBefore = db.auditLogDao().countByBusinessIdSync(h.bizAId)

                    val opJob = launch(Dispatchers.IO) { repo.setPartialHandoverEnabled(true) }
                    policyEntered.await()
                    assertEquals(0, coord.activeOperationCount)
                    opJob.cancel()
                    releasePolicy.complete(Unit)
                    opJob.join()
                    assertTrue(opJob.isCancelled)
                    assertEquals(0, coord.activeOperationCount)
                    assertEquals(0, h.sessionStore.activeMutationLeaseCount())
                    assertEquals(auditsBefore, db.auditLogDao().countByBusinessIdSync(h.bizAId))
                }
            }

            // 5. Closed DB -> DatabaseError across all 4 operations, zero leaked leases, coordinator reusable
            run {
                val closedDb = createInMemoryDb()
                closedDb.close()
                val closedSession = ProcessAuthSessionStore()
                closedSession.markAuthenticated("biz-err", "owner-err", UserRole.OWNER, "sess-err", "dev-err")
                val closedCoord = DatabaseOperationCoordinator(isMainThread = { false })
                val spyStore = SpyHandoverPolicyStore(coordinator = closedCoord)
                val closedRepo = ProductionWorkflowRepositoryImpl(
                    database = closedDb,
                    sessionStore = closedSession,
                    handoverPolicyStore = spyStore,
                    databaseOperationCoordinator = closedCoord,
                    ioDispatcher = Dispatchers.IO
                )

                assertTrue(closedRepo.getActiveDefaultWorkflow() is WorkflowQueryResult.DatabaseError)
                assertTrue(closedRepo.configureMediumWorkflow(validWorkflowInput()) is WorkflowConfigResult.DatabaseError)
                assertTrue(closedRepo.isPartialHandoverEnabled() is HandoverPolicyResult.DatabaseError)
                assertTrue(closedRepo.setPartialHandoverEnabled(true) is HandoverPolicyResult.DatabaseError)
                assertEquals(0, spyStore.readCallCount.get())
                assertEquals(0, spyStore.writeCallCount.get())
                assertEquals(0, closedCoord.activeOperationCount)
                assertEquals(0, closedSession.activeMutationLeaseCount())

                var maintOk = false
                closedCoord.withMaintenance(timeoutMillis = 2_000L) { maintOk = true }
                assertTrue(maintOk)
            }
        }
    }

    @Test
    fun `M6_01B_16_configureMediumWorkflow_atomicity_with_audit_rollback_on_audit_failure`() = runBlocking {
        withTimeout(15_000L) {
            val coord = DatabaseOperationCoordinator(isMainThread = { false })
            val db = createInMemoryDb()
            createHarness(db).use { h ->
                h.seedStandardTenants()
                val throwOnAuditUuid = AtomicBoolean(false)
                val uuidStep = AtomicInteger(0)
                val spyStore = SpyHandoverPolicyStore(coordinator = coord)
                val repo = ProductionWorkflowRepositoryImpl(
                    database = db,
                    sessionStore = h.sessionStore,
                    handoverPolicyStore = spyStore,
                    databaseOperationCoordinator = coord,
                    ioDispatcher = Dispatchers.IO,
                    utcTimeProvider = { h.clockMillis.get() },
                    uuidGenerator = {
                        if (throwOnAuditUuid.get() && uuidStep.incrementAndGet() == 10) {
                            throw IllegalStateException("Injected audit failure")
                        }
                        UUID.randomUUID().toString()
                    }
                )

                val wfBefore = db.productionWorkflowDao().getActiveDefaultSync(h.bizAId)!!
                val stagesBefore = db.productionStageDao().listByWorkflowSync(h.bizAId, wfBefore.id)
                val auditsBefore = db.auditLogDao().countByBusinessIdSync(h.bizAId)

                throwOnAuditUuid.set(true)
                val failed = repo.configureMediumWorkflow(
                    ConfigureMediumWorkflowInput(
                        workflowName = "Must Rollback Atomically",
                        stageSettings = listOf(StageActivationSetting(CanonicalMediumStage.DRYING.name, false))
                    )
                )
                throwOnAuditUuid.set(false)
                assertTrue("Expected DatabaseError, got $failed", failed is WorkflowConfigResult.DatabaseError)

                // Neither workflow, stages, nor audit was persisted
                val wfAfter = db.productionWorkflowDao().getActiveDefaultSync(h.bizAId)!!
                assertEquals(wfBefore.id, wfAfter.id)
                assertEquals(wfBefore.name, wfAfter.name)
                assertEquals(stagesBefore, db.productionStageDao().listByWorkflowSync(h.bizAId, wfAfter.id))
                assertEquals(auditsBefore, db.auditLogDao().countByBusinessIdSync(h.bizAId))

                // Normal configureMediumWorkflow succeeds atomically with audit
                val ok = repo.configureMediumWorkflow(
                    ConfigureMediumWorkflowInput(
                        workflowName = "Alur Medium Terkonfigurasi",
                        stageSettings = listOf(StageActivationSetting(CanonicalMediumStage.DRYING.name, false))
                    )
                )
                assertTrue("Expected Success, got $ok", ok is WorkflowConfigResult.Success)
                ok as WorkflowConfigResult.Success
                assertEquals(
                    1,
                    db.auditLogDao().listByEntitySync(
                        h.bizAId,
                        AuditAction.PRODUCTION_WORKFLOW_CONFIGURED,
                        AuditEntityType.PRODUCTION_WORKFLOW,
                        ok.workflow.id
                    ).size
                )
                assertEquals(0, coord.activeOperationCount)
                assertEquals(0, h.sessionStore.activeMutationLeaseCount())
            }
        }
    }

    @Test
    fun `M6_01B_16_session_permission_tenant_and_owner_guards_remain_intact_without_leaking_leases`() = runBlocking {
        withTimeout(15_000L) {
            val coordinator = DatabaseOperationCoordinator(isMainThread = { false })
            val db = createInMemoryDb()
            createHarness(db).use { h ->
                h.seedStandardTenants()
                DomainCRepositorySupport.seedDefaultMediumWorkflowForTesting(
                    database = db,
                    businessId = h.bizBId,
                    actorUserId = h.ownerBId,
                    nowUtcMillis = h.clockMillis.get()
                )
                val spyStore = SpyHandoverPolicyStore(coordinator = coordinator)
                val repo = ProductionWorkflowRepositoryImpl(
                    database = db,
                    sessionStore = h.sessionStore,
                    handoverPolicyStore = spyStore,
                    databaseOperationCoordinator = coordinator,
                    ioDispatcher = Dispatchers.IO
                )

                // 1. Unauthenticated session -> UNAUTHENTICATED_SESSION, 0 DB leases, 0 policy calls
                h.sessionStore.clear()
                assertEquals(
                    ProductionAuthFailureReason.UNAUTHENTICATED_SESSION,
                    (repo.getActiveDefaultWorkflow() as WorkflowQueryResult.AuthorizationFailure).reason
                )
                assertEquals(
                    ProductionAuthFailureReason.UNAUTHENTICATED_SESSION,
                    (repo.configureMediumWorkflow(validWorkflowInput()) as WorkflowConfigResult.AuthorizationFailure).reason
                )
                assertEquals(
                    ProductionAuthFailureReason.UNAUTHENTICATED_SESSION,
                    (repo.isPartialHandoverEnabled() as HandoverPolicyResult.AuthorizationFailure).reason
                )
                assertEquals(
                    ProductionAuthFailureReason.UNAUTHENTICATED_SESSION,
                    (repo.setPartialHandoverEnabled(true) as HandoverPolicyResult.AuthorizationFailure).reason
                )
                assertEquals(0, spyStore.readCallCount.get())
                assertEquals(0, spyStore.writeCallCount.get())
                assertEquals(0, coordinator.activeOperationCount)
                assertEquals(0, h.sessionStore.activeMutationLeaseCount())

                // 2. Invalid session shape -> INVALID_SESSION, 0 DB leases, 0 policy calls
                h.sessionStore.markAuthenticated(businessId = "  ", userId = h.ownerAId, role = UserRole.OWNER)
                assertEquals(
                    ProductionAuthFailureReason.INVALID_SESSION,
                    (repo.getActiveDefaultWorkflow() as WorkflowQueryResult.AuthorizationFailure).reason
                )
                assertEquals(
                    ProductionAuthFailureReason.INVALID_SESSION,
                    (repo.configureMediumWorkflow(validWorkflowInput()) as WorkflowConfigResult.AuthorizationFailure).reason
                )
                assertEquals(
                    ProductionAuthFailureReason.INVALID_SESSION,
                    (repo.isPartialHandoverEnabled() as HandoverPolicyResult.AuthorizationFailure).reason
                )
                assertEquals(
                    ProductionAuthFailureReason.INVALID_SESSION,
                    (repo.setPartialHandoverEnabled(true) as HandoverPolicyResult.AuthorizationFailure).reason
                )
                assertEquals(0, spyStore.readCallCount.get())
                assertEquals(0, spyStore.writeCallCount.get())
                assertEquals(0, coordinator.activeOperationCount)
                assertEquals(0, h.sessionStore.activeMutationLeaseCount())

                // 3. Concurrent CLEARED / REPLACED before executeWithVerifiedLease via paused dispatcher
                suspend fun verifyPreLeaseInvalidation(action: () -> Unit, expectedReason: ProductionAuthFailureReason) {
                    suspend fun <R> runPaused(call: suspend (ProductionWorkflowRepositoryImpl) -> R): R {
                        h.switchToOwnerA()
                        val entered = CompletableDeferred<Unit>()
                        val pending = AtomicReference<Runnable?>(null)
                        val pausedRepo = ProductionWorkflowRepositoryImpl(
                            database = db,
                            sessionStore = h.sessionStore,
                            handoverPolicyStore = spyStore,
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
                        (runPaused { it.getActiveDefaultWorkflow() } as WorkflowQueryResult.AuthorizationFailure).reason
                    )
                    assertEquals(
                        expectedReason,
                        (runPaused { it.configureMediumWorkflow(validWorkflowInput()) } as WorkflowConfigResult.AuthorizationFailure).reason
                    )
                    assertEquals(
                        expectedReason,
                        (runPaused { it.isPartialHandoverEnabled() } as HandoverPolicyResult.AuthorizationFailure).reason
                    )
                    assertEquals(
                        expectedReason,
                        (runPaused { it.setPartialHandoverEnabled(true) } as HandoverPolicyResult.AuthorizationFailure).reason
                    )
                }

                verifyPreLeaseInvalidation({ h.sessionStore.clear() }, ProductionAuthFailureReason.UNAUTHENTICATED_SESSION)
                verifyPreLeaseInvalidation({ h.switchToOwnerA() }, ProductionAuthFailureReason.INVALID_SESSION)
                assertEquals(0, spyStore.readCallCount.get())
                assertEquals(0, spyStore.writeCallCount.get())

                // 4. Employee permissions & hard OWNER-only enforcement
                h.switchToProductionEmployee()
                assertTrue(repo.getActiveDefaultWorkflow() is WorkflowQueryResult.Success)
                assertEquals(HandoverPolicyResult.Success(false), repo.isPartialHandoverEnabled())
                // Even if granted PRODUCTION_WORKFLOW_CONFIGURE, non-OWNER is rejected with OWNER_ONLY_REQUIRED
                h.grantPermission(h.productionEmpId, PermissionCode.PRODUCTION_WORKFLOW_CONFIGURE, allowed = true)
                assertEquals(
                    ProductionAuthFailureReason.OWNER_ONLY_REQUIRED,
                    (repo.configureMediumWorkflow(validWorkflowInput()) as WorkflowConfigResult.AuthorizationFailure).reason
                )
                assertEquals(
                    ProductionAuthFailureReason.OWNER_ONLY_REQUIRED,
                    (repo.setPartialHandoverEnabled(true) as HandoverPolicyResult.AuthorizationFailure).reason
                )
                assertEquals(0, spyStore.writeCallCount.get())

                // Revoking PRODUCTION_QUEUE_VIEW blocks getActiveDefaultWorkflow & isPartialHandoverEnabled
                h.grantPermission(h.productionEmpId, PermissionCode.PRODUCTION_QUEUE_VIEW, allowed = false)
                assertEquals(
                    ProductionAuthFailureReason.PERMISSION_DENIED,
                    (repo.getActiveDefaultWorkflow() as WorkflowQueryResult.AuthorizationFailure).reason
                )
                val readsBeforeDenied = spyStore.readCallCount.get()
                assertEquals(
                    ProductionAuthFailureReason.PERMISSION_DENIED,
                    (repo.isPartialHandoverEnabled() as HandoverPolicyResult.AuthorizationFailure).reason
                )
                assertEquals(readsBeforeDenied, spyStore.readCallCount.get())

                // 5. Tenant isolation: Owner A and Owner B have isolated workflows & handover policies
                h.switchToOwnerA()
                assertEquals(HandoverPolicyResult.Success(true), repo.setPartialHandoverEnabled(true))
                assertTrue(
                    repo.configureMediumWorkflow(
                        ConfigureMediumWorkflowInput(
                            workflowName = "Alur Tenant A",
                            stageSettings = listOf(StageActivationSetting(CanonicalMediumStage.DRYING.name, false))
                        )
                    ) is WorkflowConfigResult.Success
                )

                h.switchToOwnerB()
                assertEquals(HandoverPolicyResult.Success(false), repo.isPartialHandoverEnabled())
                val wfB = (repo.getActiveDefaultWorkflow() as WorkflowQueryResult.Success).workflow
                assertEquals(h.bizBId, wfB.businessId)
                assertEquals(CanonicalMediumStage.DEFAULT_MEDIUM_WORKFLOW_NAME, wfB.name)

                // 6. Locked DB session -> AuthorizationFailure, 0 policy writes
                h.switchToOwnerA()
                db.openHelper.writableDatabase.execSQL(
                    "UPDATE user_sessions SET status = ?, locked_at = ? WHERE id = ?",
                    arrayOf<Any>(UserSessionStatus.LOCKED.name, h.clockMillis.get() + 1_000L, h.ownerASessId)
                )
                val writesBeforeLock = spyStore.writeCallCount.get()
                assertTrue(repo.getActiveDefaultWorkflow() is WorkflowQueryResult.AuthorizationFailure)
                assertTrue(repo.configureMediumWorkflow(validWorkflowInput()) is WorkflowConfigResult.AuthorizationFailure)
                assertTrue(repo.isPartialHandoverEnabled() is HandoverPolicyResult.AuthorizationFailure)
                assertTrue(repo.setPartialHandoverEnabled(false) is HandoverPolicyResult.AuthorizationFailure)
                assertEquals(writesBeforeLock, spyStore.writeCallCount.get())
                assertEquals(0, coordinator.activeOperationCount)
                assertEquals(0, h.sessionStore.activeMutationLeaseCount())
            }
        }
    }

    @Test
    fun `M6_01B_16_policy_store_failure_returns_DatabaseError_without_audit_or_success_claim_and_releases_leases`() = runBlocking {
        withTimeout(15_000L) {
            val coordinator = DatabaseOperationCoordinator(isMainThread = { false })
            val db = createInMemoryDb()
            createHarness(db).use { h ->
                h.seedStandardTenants()
                val spyStore = SpyHandoverPolicyStore(coordinator = coordinator)
                val repo = ProductionWorkflowRepositoryImpl(
                    database = db,
                    sessionStore = h.sessionStore,
                    handoverPolicyStore = spyStore,
                    databaseOperationCoordinator = coordinator,
                    ioDispatcher = Dispatchers.IO,
                    utcTimeProvider = { h.clockMillis.get() }
                )

                // 1. Policy write failure -> DatabaseError, zero audit log written, policy store unchanged
                spyStore.failNextWrite = IllegalStateException("Simulated DataStore write failure")
                val writeFailed = repo.setPartialHandoverEnabled(true)
                assertTrue("Expected DatabaseError on policy write failure, got $writeFailed", writeFailed is HandoverPolicyResult.DatabaseError)
                assertFalse("Policy store must remain false after write failure", spyStore.isPartialHandoverEnabled(h.bizAId))
                assertEquals(
                    "Audit log must NOT be written when policy store update fails",
                    0,
                    db.auditLogDao().listByEntitySync(
                        h.bizAId,
                        AuditAction.PRODUCTION_PARTIAL_HANDOVER_POLICY_UPDATED,
                        AuditEntityType.PRODUCTION_WORKFLOW,
                        h.bizAId
                    ).size
                )
                assertEquals(0, coordinator.activeOperationCount)
                assertEquals(0, h.sessionStore.activeMutationLeaseCount())

                // 2. Policy read failure -> DatabaseError, zero leaked leases
                spyStore.failNextRead = IllegalStateException("Simulated DataStore read failure")
                val readFailed = repo.isPartialHandoverEnabled()
                assertTrue("Expected DatabaseError on policy read failure, got $readFailed", readFailed is HandoverPolicyResult.DatabaseError)
                assertEquals(0, coordinator.activeOperationCount)
                assertEquals(0, h.sessionStore.activeMutationLeaseCount())

                // 3. Subsequent calls succeed cleanly (no stuck mutex/lease)
                assertEquals(HandoverPolicyResult.Success(false), repo.isPartialHandoverEnabled())
                assertEquals(HandoverPolicyResult.Success(true), repo.setPartialHandoverEnabled(true))
                assertEquals(
                    1,
                    db.auditLogDao().listByEntitySync(
                        h.bizAId,
                        AuditAction.PRODUCTION_PARTIAL_HANDOVER_POLICY_UPDATED,
                        AuditEntityType.PRODUCTION_WORKFLOW,
                        h.bizAId
                    ).size
                )
                assertEquals(0, coordinator.activeOperationCount)
                assertEquals(0, h.sessionStore.activeMutationLeaseCount())
            }
        }
    }

    private class SpyHandoverPolicyStore(
        private val coordinator: DatabaseOperationCoordinator,
        private val timeline: MutableList<String>? = null
    ) : HandoverPolicyStore {
        private val flags = ConcurrentHashMap<String, Boolean>()
        val readCallCount = AtomicInteger(0)
        val writeCallCount = AtomicInteger(0)
        val observedLeaseCountsDuringRead: MutableList<Int> = Collections.synchronizedList(mutableListOf())
        val observedLeaseCountsDuringWrite: MutableList<Int> = Collections.synchronizedList(mutableListOf())

        @Volatile
        var failNextRead: Throwable? = null

        @Volatile
        var failNextWrite: Throwable? = null

        @Volatile
        var onNextWriteSuspend: (suspend () -> Unit)? = null

        override suspend fun isPartialHandoverEnabled(businessId: String): Boolean {
            val activeCount = coordinator.activeOperationCount
            readCallCount.incrementAndGet()
            observedLeaseCountsDuringRead.add(activeCount)
            timeline?.add("POLICY_READ(lease=$activeCount)")
            failNextRead?.let { err ->
                failNextRead = null
                throw err
            }
            val normalized = businessId.trim()
            if (normalized.isEmpty()) return false
            return flags[normalized] ?: false
        }

        override suspend fun setPartialHandoverEnabled(businessId: String, enabled: Boolean) {
            val activeCount = coordinator.activeOperationCount
            writeCallCount.incrementAndGet()
            observedLeaseCountsDuringWrite.add(activeCount)
            timeline?.add("POLICY_WRITE(lease=$activeCount)")
            onNextWriteSuspend?.let { hook ->
                onNextWriteSuspend = null
                hook()
            }
            failNextWrite?.let { err ->
                failNextWrite = null
                throw err
            }
            val normalized = businessId.trim()
            require(normalized.isNotEmpty()) { "businessId tidak boleh kosong" }
            flags[normalized] = enabled
        }
    }

    private fun validWorkflowInput(): ConfigureMediumWorkflowInput = ConfigureMediumWorkflowInput(
        stageSettings = listOf(StageActivationSetting(CanonicalMediumStage.WASHING.name, true))
    )

    private fun isIgnoredRoomNoise(upperSql: String): Boolean {
        return upperSql.contains("ROOM_TABLE_MODIFICATION_LOG") || upperSql == "BEGIN IMMEDIATE"
    }

    private fun createHarness(db: AppDatabase): M4DomainCTestHarness = M4DomainCTestHarness(
        db = db,
        sessionStore = ProcessAuthSessionStore(),
        handoverPolicyStore = InMemoryHandoverPolicyStore(),
        clockMillis = AtomicLong(1_742_032_800_000L)
    )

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
