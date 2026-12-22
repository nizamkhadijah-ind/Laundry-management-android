package com.nizamkhadijah.laundrymanagement.data.repository

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.nizamkhadijah.laundrymanagement.ZamiraWashApplication
import com.nizamkhadijah.laundrymanagement.data.local.database.AppDatabase
import com.nizamkhadijah.laundrymanagement.data.local.database.DatabaseMaintenanceInProgressException
import com.nizamkhadijah.laundrymanagement.data.local.database.DatabaseMaintenancePhase
import com.nizamkhadijah.laundrymanagement.data.local.database.DatabaseOperationCoordinator
import com.nizamkhadijah.laundrymanagement.domain.license.H2JcsCanonicalizer
import com.nizamkhadijah.laundrymanagement.domain.license.H2VerificationResult
import com.nizamkhadijah.laundrymanagement.domain.license.Rfc8785JcsCanonicalizer
import com.nizamkhadijah.laundrymanagement.domain.model.AuditAction
import com.nizamkhadijah.laundrymanagement.domain.model.AuditEntityType
import com.nizamkhadijah.laundrymanagement.domain.model.PermissionCode
import com.nizamkhadijah.laundrymanagement.domain.model.UserRole
import com.nizamkhadijah.laundrymanagement.domain.order.OrderStatus
import com.nizamkhadijah.laundrymanagement.domain.production.ChangeReworkStatusRequest
import com.nizamkhadijah.laundrymanagement.domain.production.CreateReworkJobRequest
import com.nizamkhadijah.laundrymanagement.domain.production.DomainCCanonicalPayloadHasher
import com.nizamkhadijah.laundrymanagement.domain.production.IncidentCreateResult
import com.nizamkhadijah.laundrymanagement.domain.production.IncidentDecisionType
import com.nizamkhadijah.laundrymanagement.domain.production.IncidentEventType
import com.nizamkhadijah.laundrymanagement.domain.production.IncidentListResult
import com.nizamkhadijah.laundrymanagement.domain.production.IncidentMutationResult
import com.nizamkhadijah.laundrymanagement.domain.production.IncidentSeverity
import com.nizamkhadijah.laundrymanagement.domain.production.IncidentStatus
import com.nizamkhadijah.laundrymanagement.domain.production.IncidentType
import com.nizamkhadijah.laundrymanagement.domain.production.InMemoryHandoverPolicyStore
import com.nizamkhadijah.laundrymanagement.domain.production.PackingConfirmationResult
import com.nizamkhadijah.laundrymanagement.domain.production.ProductionAuthFailureReason
import com.nizamkhadijah.laundrymanagement.domain.production.ReportIncidentRequest
import com.nizamkhadijah.laundrymanagement.domain.production.ReworkCreateResult
import com.nizamkhadijah.laundrymanagement.domain.production.ReworkListResult
import com.nizamkhadijah.laundrymanagement.domain.production.ReworkMutationResult
import com.nizamkhadijah.laundrymanagement.domain.production.ReworkStatus
import com.nizamkhadijah.laundrymanagement.domain.production.ReworkType
import com.nizamkhadijah.laundrymanagement.domain.production.TransitionIncidentRequest
import com.nizamkhadijah.laundrymanagement.domain.security.ProcessAuthSessionStore
import java.io.File
import java.lang.reflect.InvocationTargetException
import java.util.Collections
import java.util.concurrent.CountDownLatch
import java.util.concurrent.Executor
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicLong
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class IncidentAndReworkRepositoryCoordinatorTest {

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
    fun `M6_01B_22_inc_constructor_requires_explicit_databaseOperationCoordinator_without_default`() {
        val nonSyntheticConstructors = IncidentAndReworkRepositoryImpl::class.java.declaredConstructors
            .filterNot { it.isSynthetic }
        assertTrue("Expected at least 1 non-synthetic constructor", nonSyntheticConstructors.isNotEmpty())
        assertTrue(
            "All constructors must require DatabaseOperationCoordinator",
            nonSyntheticConstructors.all { it.parameterTypes.contains(DatabaseOperationCoordinator::class.java) }
        )

        val syntheticBridges = IncidentAndReworkRepositoryImpl::class.java.declaredConstructors
            .filter { it.isSynthetic }
        assertTrue("Expected synthetic \$default constructor bridge", syntheticBridges.isNotEmpty())

        M4DomainCTestHarness.openInMemory().use { h ->
            for (syntheticBridge in syntheticBridges) {
                val params = syntheticBridge.parameterTypes
                val coordinatorIndex = params.indexOf(DatabaseOperationCoordinator::class.java)
                assertTrue("Synthetic bridge must include DatabaseOperationCoordinator", coordinatorIndex >= 0)
                val args = arrayOfNulls<Any>(params.size)
                args[0] = h.db
                args[1] = h.sessionStore
                var mask = 0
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
            }
        }
    }

    @Test
    fun `M6_01B_22_inc_appContainer_injects_singleton_coordinator`() = runBlocking {
        withTimeout(15_000L) {
            val app = context as ZamiraWashApplication
            val container = app.appContainer
            container.processAuthSessionStore.markAuthenticated(
                businessId = "biz-singleton-inc",
                userId = "owner-singleton-inc",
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

                val repo = container.incidentAndReworkRepository
                assertThrowsMaintenanceInProgress { repo.getIncident("inc-1") }
                assertThrowsMaintenanceInProgress { repo.listIncidentsForOrder("ord-1") }
                assertThrowsMaintenanceInProgress { repo.listBlockingIncidents() }
                assertThrowsMaintenanceInProgress { repo.getReworkJob("rwk-1") }
                assertThrowsMaintenanceInProgress { repo.listReworkJobsForOrder("ord-1") }

                releaseMaint.complete(Unit)
                maintJob.join()
                assertEquals(DatabaseMaintenancePhase.IDLE, container.databaseOperationCoordinator.maintenanceState.value.phase)
            } finally {
                container.processAuthSessionStore.clear()
            }
        }
    }

    @Test
    fun `M6_01B_22_inc_all_public_methods_run_sql_under_db_lease_and_reject_in_maintenance_active_and_draining`() = runBlocking {
        withTimeout(20_000L) {
            val coordinator = DatabaseOperationCoordinator(isMainThread = { false })
            val captureSql = AtomicBoolean(false)
            val observedLeaseCounts = Collections.synchronizedList(mutableListOf<Pair<String, Int>>())

            val sqlCapturedDb = Room.inMemoryDatabaseBuilder(context, AppDatabase::class.java)
                .allowMainThreadQueries()
                .setQueryExecutor { it.run() }
                .setTransactionExecutor { it.run() }
                .setQueryCallback(
                    { sqlQuery, _ ->
                        if (captureSql.get() && isIncRepoSql(sqlQuery)) {
                            observedLeaseCounts.add(sqlQuery to coordinator.activeOperationCount)
                        }
                    },
                    Executor { it.run() }
                )
                .addCallback(AppDatabase.constraintCallback)
                .build()

            M4DomainCTestHarness(
                db = sqlCapturedDb,
                sessionStore = ProcessAuthSessionStore(),
                handoverPolicyStore = InMemoryHandoverPolicyStore(),
                clockMillis = AtomicLong(1_767_225_600_000L)
            ).use { h ->
                h.seedStandardTenants()
                val order = h.createMixedOrder("m6-inc-cov", kgGrams = 2_000L, pcsQty = 2)
                val kgItem = order.items[0]

                val repo = IncidentAndReworkRepositoryImpl(
                    database = h.db,
                    sessionStore = h.sessionStore,
                    databaseOperationCoordinator = coordinator,
                    payloadHasher = h.payloadHasher,
                    ioDispatcher = Dispatchers.IO,
                    utcTimeProvider = { h.clockMillis.addAndGet(1_000L) }
                )

                fun assertAllSqlUnderLease(label: String) {
                    assertTrue("Expected SQL queries during $label", observedLeaseCounts.isNotEmpty())
                    assertTrue(
                        "All SQL in $label must run with activeOperationCount == 1, got $observedLeaseCounts",
                        observedLeaseCounts.all { it.second == 1 }
                    )
                    assertEquals("DB lease leaked after $label", 0, coordinator.activeOperationCount)
                    assertEquals("Session lease leaked after $label", 0, h.sessionStore.activeMutationLeaseCount())
                    observedLeaseCounts.clear()
                }

                captureSql.set(true)

                // 1. reportIncident
                val createdInc = repo.reportIncident(
                    ReportIncidentRequest(
                        orderId = order.id,
                        orderItemId = kgItem.id,
                        idempotencyKey = "inc-cov-1",
                        incidentType = IncidentType.STAIN,
                        severity = IncidentSeverity.MEDIUM,
                        description = "Noda sulit hilang"
                    )
                ) as IncidentCreateResult.Created
                assertAllSqlUnderLease("reportIncident")
                val incId = createdInc.incident.id

                // 2. getIncident
                assertTrue(repo.getIncident(incId) is IncidentMutationResult.Success)
                assertAllSqlUnderLease("getIncident")

                // 3. listIncidentsForOrder
                assertEquals(1, (repo.listIncidentsForOrder(order.id) as IncidentListResult.Success).incidents.size)
                assertAllSqlUnderLease("listIncidentsForOrder")

                // 4. listBlockingIncidents
                assertEquals(1, (repo.listBlockingIncidents() as IncidentListResult.Success).incidents.size)
                assertAllSqlUnderLease("listBlockingIncidents")

                // 5. transitionIncident
                val transitioned = repo.transitionIncident(
                    TransitionIncidentRequest(
                        incidentId = incId,
                        newStatus = IncidentStatus.INVESTIGATING,
                        assignedToUserId = h.productionEmpId,
                        notes = "Sedang diperiksa"
                    )
                )
                assertTrue(transitioned is IncidentMutationResult.Success)
                assertAllSqlUnderLease("transitionIncident")

                // 6. createReworkJob
                val createdRework = repo.createReworkJob(
                    CreateReworkJobRequest(
                        orderId = order.id,
                        orderItemId = kgItem.id,
                        incidentId = incId,
                        idempotencyKey = "rwk-cov-1",
                        reworkType = ReworkType.REWASH,
                        description = "Cuci ulang khusus"
                    )
                ) as ReworkCreateResult.Created
                assertAllSqlUnderLease("createReworkJob")
                val reworkId = createdRework.reworkJob.id

                // 7. getReworkJob
                assertTrue(repo.getReworkJob(reworkId) is ReworkMutationResult.Success)
                assertAllSqlUnderLease("getReworkJob")

                // 8. listReworkJobsForOrder
                assertEquals(1, (repo.listReworkJobsForOrder(order.id) as ReworkListResult.Success).reworkJobs.size)
                assertAllSqlUnderLease("listReworkJobsForOrder")

                // 9. changeReworkStatus
                assertTrue(
                    repo.changeReworkStatus(
                        ChangeReworkStatusRequest(reworkId, ReworkStatus.IN_PROGRESS, h.productionEmpId)
                    ) is ReworkMutationResult.Success
                )
                assertAllSqlUnderLease("changeReworkStatus")

                // Reject all 9 public methods during MAINTENANCE_ACTIVE
                captureSql.set(false)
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

                captureSql.set(true)
                observedLeaseCounts.clear()
                assertThrowsMaintenanceInProgress {
                    repo.reportIncident(
                        ReportIncidentRequest(order.id, kgItem.id, "inc-m", IncidentType.OTHER, IncidentSeverity.LOW, "x")
                    )
                }
                assertThrowsMaintenanceInProgress { repo.getIncident(incId) }
                assertThrowsMaintenanceInProgress { repo.listIncidentsForOrder(order.id) }
                assertThrowsMaintenanceInProgress { repo.listBlockingIncidents() }
                assertThrowsMaintenanceInProgress {
                    repo.transitionIncident(TransitionIncidentRequest(incId, IncidentStatus.RESOLVED, resolutionSummary = "x"))
                }
                assertThrowsMaintenanceInProgress {
                    repo.createReworkJob(
                        CreateReworkJobRequest(order.id, kgItem.id, incidentId = incId, idempotencyKey = "rwk-m", reworkType = ReworkType.REWASH, description = "x")
                    )
                }
                assertThrowsMaintenanceInProgress { repo.getReworkJob(reworkId) }
                assertThrowsMaintenanceInProgress { repo.listReworkJobsForOrder(order.id) }
                assertThrowsMaintenanceInProgress {
                    repo.changeReworkStatus(ChangeReworkStatusRequest(reworkId, ReworkStatus.COMPLETED))
                }
                assertTrue("No SQL may run during MAINTENANCE_ACTIVE: $observedLeaseCounts", observedLeaseCounts.isEmpty())
                assertEquals(0, h.sessionStore.activeMutationLeaseCount())

                releaseMaint.complete(Unit)
                maintJob.join()

                // Reject all 9 public methods during DRAINING
                val opHeld = CompletableDeferred<Unit>()
                val releaseOp = CompletableDeferred<Unit>()
                val holderJob = launch(Dispatchers.IO) {
                    coordinator.withDatabaseOperation {
                        opHeld.complete(Unit)
                        releaseOp.await()
                    }
                }
                opHeld.await()
                val drainJob = launch(Dispatchers.IO) {
                    coordinator.withMaintenance(timeoutMillis = 5_000L) {}
                }
                while (coordinator.maintenanceState.value.phase != DatabaseMaintenancePhase.DRAINING) {
                    delay(5L)
                }

                observedLeaseCounts.clear()
                assertThrowsMaintenanceInProgress {
                    repo.reportIncident(
                        ReportIncidentRequest(order.id, kgItem.id, "inc-d", IncidentType.OTHER, IncidentSeverity.LOW, "x")
                    )
                }
                assertThrowsMaintenanceInProgress { repo.getIncident(incId) }
                assertThrowsMaintenanceInProgress { repo.listIncidentsForOrder(order.id) }
                assertThrowsMaintenanceInProgress { repo.listBlockingIncidents() }
                assertThrowsMaintenanceInProgress {
                    repo.transitionIncident(TransitionIncidentRequest(incId, IncidentStatus.RESOLVED, resolutionSummary = "x"))
                }
                assertThrowsMaintenanceInProgress {
                    repo.createReworkJob(
                        CreateReworkJobRequest(order.id, kgItem.id, incidentId = incId, idempotencyKey = "rwk-d", reworkType = ReworkType.REWASH, description = "x")
                    )
                }
                assertThrowsMaintenanceInProgress { repo.getReworkJob(reworkId) }
                assertThrowsMaintenanceInProgress { repo.listReworkJobsForOrder(order.id) }
                assertThrowsMaintenanceInProgress {
                    repo.changeReworkStatus(ChangeReworkStatusRequest(reworkId, ReworkStatus.COMPLETED))
                }
                assertTrue("No SQL may run during DRAINING: $observedLeaseCounts", observedLeaseCounts.isEmpty())
                assertEquals(0, h.sessionStore.activeMutationLeaseCount())

                releaseOp.complete(Unit)
                holderJob.join()
                drainJob.join()
                assertEquals(DatabaseMaintenancePhase.IDLE, coordinator.maintenanceState.value.phase)
                assertEquals(0, coordinator.activeOperationCount)
            }
        }
    }

    @Test
    fun `M6_01B_22_inc_maintenance_waits_for_active_op_and_blocks_new_operations_during_drain`() = runBlocking {
        withTimeout(20_000L) {
            val dbFile = File.createTempFile("m6_inc_drain_", ".db")
            try {
                val coordinator = DatabaseOperationCoordinator(isMainThread = { false })
                val opEnteredTx = CountDownLatch(1)
                val releaseActiveOp = CountDownLatch(1)
                val armPause = AtomicBoolean(false)

                val db = Room.databaseBuilder(context, AppDatabase::class.java, dbFile.absolutePath)
                    .allowMainThreadQueries()
                    .setQueryCallback(
                        { sqlQuery, _ ->
                            if (armPause.get() && sqlQuery.lowercase().contains("incidents") &&
                                armPause.compareAndSet(true, false)
                            ) {
                                opEnteredTx.countDown()
                                releaseActiveOp.await(10, TimeUnit.SECONDS)
                            }
                        },
                        Executor { it.run() }
                    )
                    .addCallback(AppDatabase.constraintCallback)
                    .build()

                M4DomainCTestHarness(
                    db = db,
                    sessionStore = ProcessAuthSessionStore(),
                    handoverPolicyStore = InMemoryHandoverPolicyStore(),
                    clockMillis = AtomicLong(1_767_225_600_000L)
                ).use { h ->
                    h.seedStandardTenants()
                    val order = h.createMixedOrder("m6-inc-drain", kgGrams = 1_500L, pcsQty = 1)
                    val kgItem = order.items[0]

                    val repo = IncidentAndReworkRepositoryImpl(
                        database = h.db,
                        sessionStore = h.sessionStore,
                        databaseOperationCoordinator = coordinator,
                        payloadHasher = h.payloadHasher,
                        ioDispatcher = Dispatchers.IO,
                        utcTimeProvider = { h.clockMillis.addAndGet(1_000L) }
                    )

                    armPause.set(true)
                    val activeOp = async(Dispatchers.IO) {
                        repo.reportIncident(
                            ReportIncidentRequest(
                                orderId = order.id,
                                orderItemId = kgItem.id,
                                idempotencyKey = "inc-inflight",
                                incidentType = IncidentType.DAMAGE,
                                severity = IncidentSeverity.HIGH,
                                description = "Kancing lepas saat proses"
                            )
                        )
                    }
                    assertTrue("Active incident op must enter DB lease", opEnteredTx.await(10, TimeUnit.SECONDS))
                    assertEquals(1, coordinator.activeOperationCount)

                    val maintEntered = AtomicBoolean(false)
                    val releaseMaint = CompletableDeferred<Unit>()
                    val maintJob = launch(Dispatchers.IO) {
                        coordinator.withMaintenance(timeoutMillis = 10_000L) {
                            maintEntered.set(true)
                            releaseMaint.await()
                        }
                    }
                    while (coordinator.maintenanceState.value.phase != DatabaseMaintenancePhase.DRAINING) {
                        delay(5L)
                    }
                    assertTrue("Maintenance must wait while active op holds lease", !maintEntered.get())

                    // While activeOp holds sessionStore.stateLock + DB lease, verify draining rejects new ops
                    // immediately via an independent sessionStore sharing the same coordinator and DB.
                    val secondSessionStore = ProcessAuthSessionStore().apply {
                        markAuthenticated(h.bizAId, h.ownerAId, UserRole.OWNER, h.ownerASessId, h.devAId)
                    }
                    val secondRepo = IncidentAndReworkRepositoryImpl(
                        database = h.db,
                        sessionStore = secondSessionStore,
                        databaseOperationCoordinator = coordinator,
                        payloadHasher = h.payloadHasher,
                        ioDispatcher = Dispatchers.IO,
                        utcTimeProvider = { h.clockMillis.addAndGet(1_000L) }
                    )
                    assertThrowsMaintenanceInProgress { secondRepo.listBlockingIncidents() }
                    assertThrowsMaintenanceInProgress { secondRepo.listReworkJobsForOrder(order.id) }
                    assertEquals(1, coordinator.activeOperationCount)
                    assertEquals(0, secondSessionStore.activeMutationLeaseCount())

                    // Also confirm a queued call on the same repo is rejected once activeOp releases stateLock.
                    val queuedOnSameRepo = async(Dispatchers.IO) {
                        try {
                            repo.listBlockingIncidents()
                            false
                        } catch (_: DatabaseMaintenanceInProgressException) {
                            true
                        }
                    }

                    releaseActiveOp.countDown()
                    val activeResult = activeOp.await()
                    assertTrue("Queued call must throw DatabaseMaintenanceInProgressException", queuedOnSameRepo.await())
                    releaseMaint.complete(Unit)
                    maintJob.join()

                    assertTrue("Expected Created, got $activeResult", activeResult is IncidentCreateResult.Created)
                    assertTrue("Maintenance must enter after drain completes", maintEntered.get())
                    assertEquals(DatabaseMaintenancePhase.IDLE, coordinator.maintenanceState.value.phase)
                    assertEquals(0, coordinator.activeOperationCount)
                    assertEquals(0, h.sessionStore.activeMutationLeaseCount())
                }
            } finally {
                dbFile.delete()
                File("${dbFile.absolutePath}-wal").delete()
                File("${dbFile.absolutePath}-shm").delete()
            }
        }
    }

    @Test
    fun `M6_01B_22_inc_cancellation_and_exception_release_leases_and_writeMutex`() = runBlocking {
        withTimeout(20_000L) {
            val dbFile = File.createTempFile("m6_inc_cancel_", ".db")
            try {
                val coordinator = DatabaseOperationCoordinator(isMainThread = { false })
                val opEntered = CountDownLatch(1)
                val releaseOp = CountDownLatch(1)
                val armPause = AtomicBoolean(false)

                val db = Room.databaseBuilder(context, AppDatabase::class.java, dbFile.absolutePath)
                    .allowMainThreadQueries()
                    .setQueryCallback(
                        { sqlQuery, _ ->
                            if (armPause.get() && sqlQuery.lowercase().contains("incidents") &&
                                armPause.compareAndSet(true, false)
                            ) {
                                opEntered.countDown()
                                releaseOp.await(10, TimeUnit.SECONDS)
                            }
                        },
                        Executor { it.run() }
                    )
                    .addCallback(AppDatabase.constraintCallback)
                    .build()

                M4DomainCTestHarness(
                    db = db,
                    sessionStore = ProcessAuthSessionStore(),
                    handoverPolicyStore = InMemoryHandoverPolicyStore(),
                    clockMillis = AtomicLong(1_767_225_600_000L)
                ).use { h ->
                    h.seedStandardTenants()
                    val order = h.createMixedOrder("m6-inc-cancel", kgGrams = 1_500L, pcsQty = 1)
                    val kgItem = order.items[0]

                    val repo = IncidentAndReworkRepositoryImpl(
                        database = h.db,
                        sessionStore = h.sessionStore,
                        databaseOperationCoordinator = coordinator,
                        payloadHasher = h.payloadHasher,
                        ioDispatcher = Dispatchers.IO,
                        utcTimeProvider = { h.clockMillis.addAndGet(1_000L) }
                    )

                    // 1. Cancel in-flight mutation -> CancellationException propagated, leases + writeMutex released
                    armPause.set(true)
                    val job = launch(Dispatchers.IO) {
                        repo.reportIncident(
                            ReportIncidentRequest(
                                orderId = order.id,
                                orderItemId = kgItem.id,
                                idempotencyKey = "inc-cancelled",
                                incidentType = IncidentType.OTHER,
                                severity = IncidentSeverity.LOW,
                                description = "Akan dibatalkan"
                            )
                        )
                    }
                    assertTrue(opEntered.await(10, TimeUnit.SECONDS))
                    job.cancel()
                    releaseOp.countDown()
                    job.join()
                    assertTrue(job.isCancelled)
                    assertEquals(0, coordinator.activeOperationCount)
                    assertEquals(0, h.sessionStore.activeMutationLeaseCount())

                    // 2. Subsequent write succeeds
                    val recovered = repo.reportIncident(
                        ReportIncidentRequest(
                            orderId = order.id,
                            orderItemId = kgItem.id,
                            idempotencyKey = "inc-recover",
                            incidentType = IncidentType.OTHER,
                            severity = IncidentSeverity.LOW,
                            description = "Pemulihan berhasil"
                        )
                    )
                    assertTrue(recovered is IncidentCreateResult.Created)
                    assertEquals(0, coordinator.activeOperationCount)
                    assertEquals(0, h.sessionStore.activeMutationLeaseCount())

                    // 3. Closed database -> DatabaseError without leaking leases
                    h.db.close()
                    assertTrue(repo.listBlockingIncidents() is IncidentListResult.DatabaseError)
                    assertTrue(repo.listReworkJobsForOrder(order.id) is ReworkListResult.DatabaseError)
                    assertTrue(
                        repo.transitionIncident(
                            TransitionIncidentRequest("x", IncidentStatus.INVESTIGATING)
                        ) is IncidentMutationResult.DatabaseError
                    )
                    assertEquals(0, coordinator.activeOperationCount)
                    assertEquals(0, h.sessionStore.activeMutationLeaseCount())
                }
            } finally {
                dbFile.delete()
                File("${dbFile.absolutePath}-wal").delete()
                File("${dbFile.absolutePath}-shm").delete()
            }
        }
    }

    @Test
    fun `M6_01B_22_inc_workflow_authorization_tenant_isolation_transitions_and_audit_atomicity`() = runBlocking {
        withTimeout(20_000L) {
            M4DomainCTestHarness.openInMemory().use { h ->
                h.seedStandardTenants()
                val coordinator = DatabaseOperationCoordinator(isMainThread = { false })
                val order = h.createMixedOrder("m6-inc-wf", kgGrams = 2_000L, pcsQty = 1)
                val kgItem = order.items[0]

                val repo = IncidentAndReworkRepositoryImpl(
                    database = h.db,
                    sessionStore = h.sessionStore,
                    databaseOperationCoordinator = coordinator,
                    payloadHasher = h.payloadHasher,
                    ioDispatcher = Dispatchers.IO,
                    utcTimeProvider = { h.clockMillis.addAndGet(1_000L) }
                )

                // Cashier denied reporting incident
                h.switchToCashierEmployee()
                val cashierDenied = repo.reportIncident(
                    ReportIncidentRequest(order.id, kgItem.id, "inc-cash", IncidentType.LOST, IncidentSeverity.HIGH, "Hilang")
                )
                assertTrue(cashierDenied is IncidentCreateResult.AuthorizationFailure)
                assertEquals(
                    ProductionAuthFailureReason.PERMISSION_DENIED,
                    (cashierDenied as IncidentCreateResult.AuthorizationFailure).reason
                )

                // Owner A reports incident + replay + conflict
                h.switchToOwnerA()
                val incReq = ReportIncidentRequest(
                    orderId = order.id,
                    orderItemId = kgItem.id,
                    idempotencyKey = "inc-wf-1",
                    incidentType = IncidentType.COLOR_BLEED,
                    severity = IncidentSeverity.HIGH,
                    description = "Luntur di kerah"
                )
                val created = repo.reportIncident(incReq) as IncidentCreateResult.Created
                assertTrue(repo.reportIncident(incReq) is IncidentCreateResult.IdempotentReplay)
                assertTrue(
                    repo.reportIncident(incReq.copy(description = "Berbeda")) is IncidentCreateResult.IdempotencyConflict
                )
                val incId = created.incident.id

                // Tenant B isolated
                h.switchToOwnerB()
                assertTrue(repo.getIncident(incId) is IncidentMutationResult.NotFound)
                assertTrue((repo.listIncidentsForOrder(order.id) as IncidentListResult.Success).incidents.isEmpty())

                // Transitions + validation + reopen
                h.switchToOwnerA()
                assertTrue(
                    repo.transitionIncident(
                        TransitionIncidentRequest(incId, IncidentStatus.RESOLVED, resolutionSummary = null)
                    ) is IncidentMutationResult.ValidationFailure
                )
                val resolved = repo.transitionIncident(
                    TransitionIncidentRequest(
                        incidentId = incId,
                        newStatus = IncidentStatus.RESOLVED,
                        decisionType = IncidentDecisionType.REWASH,
                        resolutionSummary = "Selesai dicuci ulang"
                    )
                ) as IncidentMutationResult.Success
                assertEquals(IncidentStatus.RESOLVED, resolved.incident.status)

                val reopened = repo.transitionIncident(
                    TransitionIncidentRequest(incId, IncidentStatus.OPEN, notes = "Perlu pengecekan ulang")
                ) as IncidentMutationResult.Success
                assertEquals(IncidentStatus.OPEN, reopened.incident.status)
                assertTrue(reopened.incident.events.any { it.eventType == IncidentEventType.REOPENED })

                // Rework XOR validation (neither or both rejected)
                assertTrue(
                    repo.createReworkJob(
                        CreateReworkJobRequest(order.id, kgItem.id, null, null, "rwk-xor-0", ReworkType.REWASH, "Invalid")
                    ) is ReworkCreateResult.ValidationFailure
                )
                assertTrue(
                    repo.createReworkJob(
                        CreateReworkJobRequest(order.id, kgItem.id, incId, "qc-both", "rwk-xor-2", ReworkType.REWASH, "Invalid")
                    ) is ReworkCreateResult.ValidationFailure
                )

                // Create rework + replay + conflict + complete + terminal guard
                val rwkReq = CreateReworkJobRequest(
                    orderId = order.id,
                    orderItemId = kgItem.id,
                    incidentId = incId,
                    idempotencyKey = "rwk-wf-1",
                    reworkType = ReworkType.REWASH,
                    description = "Rewash warna"
                )
                val rework = repo.createReworkJob(rwkReq) as ReworkCreateResult.Created
                assertTrue(repo.createReworkJob(rwkReq) is ReworkCreateResult.IdempotentReplay)
                assertTrue(
                    repo.createReworkJob(rwkReq.copy(description = "Berbeda")) is ReworkCreateResult.IdempotencyConflict
                )
                val reworkId = rework.reworkJob.id

                val done = repo.changeReworkStatus(
                    ChangeReworkStatusRequest(reworkId, ReworkStatus.COMPLETED, h.productionEmpId)
                ) as ReworkMutationResult.Success
                assertEquals(ReworkStatus.COMPLETED, done.reworkJob.status)
                assertTrue(
                    repo.changeReworkStatus(
                        ChangeReworkStatusRequest(reworkId, ReworkStatus.IN_PROGRESS)
                    ) is ReworkMutationResult.StateConflict
                )

                // Verify atomic audit logs for incident & rework lifecycle
                assertEquals(
                    1,
                    h.db.auditLogDao().listByEntitySync(h.bizAId, AuditAction.INCIDENT_REPORTED, AuditEntityType.INCIDENT, incId).size
                )
                assertEquals(
                    2,
                    h.db.auditLogDao().listByEntitySync(h.bizAId, AuditAction.INCIDENT_STATUS_CHANGED, AuditEntityType.INCIDENT, incId).size
                )
                assertEquals(
                    1,
                    h.db.auditLogDao().listByEntitySync(h.bizAId, AuditAction.REWORK_CREATED, AuditEntityType.REWORK_JOB, reworkId).size
                )
                assertEquals(
                    1,
                    h.db.auditLogDao().listByEntitySync(h.bizAId, AuditAction.REWORK_STATUS_CHANGED, AuditEntityType.REWORK_JOB, reworkId).size
                )
                assertEquals(0, coordinator.activeOperationCount)
                assertEquals(0, h.sessionStore.activeMutationLeaseCount())
            }
        }
    }

    @Test
    fun `M6_01B_22_FIX_inc_reportIncident_and_createReworkJob_hash_outside_db_lease_and_tx_once_and_revalidate`() = runBlocking {
        withTimeout(20_000L) {
            M4DomainCTestHarness.openInMemory().use { h ->
                h.seedStandardTenants()
                val coordinator = DatabaseOperationCoordinator(isMainThread = { false })
                val order = h.createMixedOrder("m6-inc-hash", kgGrams = 2_000L, pcsQty = 1)
                val kgItem = order.items[0]

                val delegateJcs = Rfc8785JcsCanonicalizer()
                val observedActiveOps = Collections.synchronizedList(mutableListOf<Int>())
                val observedInTx = Collections.synchronizedList(mutableListOf<Boolean>())
                var onHashHook: (() -> Unit)? = null

                val spyJcs = object : H2JcsCanonicalizer {
                    override fun canonicalize(rawJson: String): H2VerificationResult<ByteArray> =
                        delegateJcs.canonicalize(rawJson)

                    override fun canonicalizeToString(rawJson: String): H2VerificationResult<String> {
                        observedActiveOps.add(coordinator.activeOperationCount)
                        observedInTx.add(h.db.inTransaction())
                        onHashHook?.invoke()
                        return delegateJcs.canonicalizeToString(rawJson)
                    }
                }

                val repo = IncidentAndReworkRepositoryImpl(
                    database = h.db,
                    sessionStore = h.sessionStore,
                    databaseOperationCoordinator = coordinator,
                    payloadHasher = DomainCCanonicalPayloadHasher(spyJcs),
                    ioDispatcher = Dispatchers.IO,
                    utcTimeProvider = { h.clockMillis.addAndGet(1_000L) }
                )

                // --- reportIncident ---
                val incReq = ReportIncidentRequest(
                    order.id, kgItem.id, "inc-hash-1", IncidentType.STAIN, IncidentSeverity.MEDIUM, "Noda uji"
                )
                val incCreated = repo.reportIncident(incReq) as IncidentCreateResult.Created
                val incReplay = repo.reportIncident(incReq)
                assertTrue(incReplay is IncidentCreateResult.IdempotentReplay)
                assertEquals(listOf(0, 0), observedActiveOps)
                assertEquals(listOf(false, false), observedInTx)

                val incCountBefore = countTableRows(h.db, "incidents")
                val incEventCountBefore = countTableRows(h.db, "incident_events")
                val auditAfterInc = countTableRows(h.db, "audit_logs")

                // Session cleared during reportIncident hashing
                observedActiveOps.clear()
                observedInTx.clear()
                onHashHook = {
                    onHashHook = null
                    h.sessionStore.clear()
                }
                val incCleared = repo.reportIncident(incReq.copy(idempotencyKey = "inc-hash-cleared"))
                assertTrue(incCleared is IncidentCreateResult.AuthorizationFailure)
                assertEquals(
                    ProductionAuthFailureReason.UNAUTHENTICATED_SESSION,
                    (incCleared as IncidentCreateResult.AuthorizationFailure).reason
                )
                assertEquals(listOf(0), observedActiveOps)
                assertEquals(listOf(false), observedInTx)
                assertEquals(incCountBefore, countTableRows(h.db, "incidents"))
                assertEquals(incEventCountBefore, countTableRows(h.db, "incident_events"))
                assertEquals(auditAfterInc, countTableRows(h.db, "audit_logs"))
                assertEquals(0, coordinator.activeOperationCount)
                assertEquals(0, h.sessionStore.activeMutationLeaseCount())

                // Session replaced with Tenant B during reportIncident hashing
                h.switchToOwnerA()
                observedActiveOps.clear()
                observedInTx.clear()
                onHashHook = {
                    onHashHook = null
                    h.switchToOwnerB()
                }
                val incReplaced = repo.reportIncident(incReq.copy(idempotencyKey = "inc-hash-replaced"))
                assertTrue(incReplaced is IncidentCreateResult.AuthorizationFailure)
                assertEquals(
                    ProductionAuthFailureReason.INVALID_SESSION,
                    (incReplaced as IncidentCreateResult.AuthorizationFailure).reason
                )
                assertEquals(listOf(0), observedActiveOps)
                assertEquals(listOf(false), observedInTx)
                assertEquals(incCountBefore, countTableRows(h.db, "incidents"))
                assertEquals(incEventCountBefore, countTableRows(h.db, "incident_events"))
                assertEquals(auditAfterInc, countTableRows(h.db, "audit_logs"))

                // --- createReworkJob ---
                h.switchToOwnerA()
                observedActiveOps.clear()
                observedInTx.clear()
                val rwkReq = CreateReworkJobRequest(
                    orderId = order.id,
                    orderItemId = kgItem.id,
                    incidentId = incCreated.incident.id,
                    idempotencyKey = "rwk-hash-1",
                    reworkType = ReworkType.REWASH,
                    description = "Cuci ulang uji"
                )
                val rwkCreated = repo.createReworkJob(rwkReq)
                assertTrue(rwkCreated is ReworkCreateResult.Created)
                val rwkReplay = repo.createReworkJob(rwkReq)
                assertTrue(rwkReplay is ReworkCreateResult.IdempotentReplay)
                assertEquals(listOf(0, 0), observedActiveOps)
                assertEquals(listOf(false, false), observedInTx)

                val rwkCountBefore = countTableRows(h.db, "rework_jobs")
                val auditAfterRwk = countTableRows(h.db, "audit_logs")

                // Session cleared during createReworkJob hashing
                observedActiveOps.clear()
                observedInTx.clear()
                onHashHook = {
                    onHashHook = null
                    h.sessionStore.clear()
                }
                val rwkCleared = repo.createReworkJob(rwkReq.copy(idempotencyKey = "rwk-hash-cleared"))
                assertTrue(rwkCleared is ReworkCreateResult.AuthorizationFailure)
                assertEquals(
                    ProductionAuthFailureReason.UNAUTHENTICATED_SESSION,
                    (rwkCleared as ReworkCreateResult.AuthorizationFailure).reason
                )
                assertEquals(listOf(0), observedActiveOps)
                assertEquals(listOf(false), observedInTx)
                assertEquals(rwkCountBefore, countTableRows(h.db, "rework_jobs"))
                assertEquals(auditAfterRwk, countTableRows(h.db, "audit_logs"))
                assertEquals(0, coordinator.activeOperationCount)
                assertEquals(0, h.sessionStore.activeMutationLeaseCount())

                // Session replaced with Tenant B during createReworkJob hashing
                h.switchToOwnerA()
                observedActiveOps.clear()
                observedInTx.clear()
                onHashHook = {
                    onHashHook = null
                    h.switchToOwnerB()
                }
                val rwkReplaced = repo.createReworkJob(rwkReq.copy(idempotencyKey = "rwk-hash-replaced"))
                assertTrue(rwkReplaced is ReworkCreateResult.AuthorizationFailure)
                assertEquals(
                    ProductionAuthFailureReason.INVALID_SESSION,
                    (rwkReplaced as ReworkCreateResult.AuthorizationFailure).reason
                )
                assertEquals(listOf(0), observedActiveOps)
                assertEquals(listOf(false), observedInTx)
                assertEquals(rwkCountBefore, countTableRows(h.db, "rework_jobs"))
                assertEquals(auditAfterRwk, countTableRows(h.db, "audit_logs"))

                // Permission revoked in DB between pre-check and commit tx #2 for reportIncident
                h.switchToProductionEmployee()
                observedActiveOps.clear()
                observedInTx.clear()
                onHashHook = {
                    onHashHook = null
                    h.db.openHelper.writableDatabase.execSQL(
                        "DELETE FROM user_permissions WHERE user_id = ? AND permission_code = ?",
                        arrayOf(h.productionEmpId, PermissionCode.PRODUCTION_INCIDENT_REPORT.name)
                    )
                }
                val deniedNoPerm = repo.reportIncident(incReq.copy(idempotencyKey = "inc-hash-noperm"))
                assertTrue(deniedNoPerm is IncidentCreateResult.AuthorizationFailure)
                assertEquals(
                    ProductionAuthFailureReason.PERMISSION_DENIED,
                    (deniedNoPerm as IncidentCreateResult.AuthorizationFailure).reason
                )
                assertEquals(listOf(0), observedActiveOps)
                assertEquals(listOf(false), observedInTx)
                assertEquals(incCountBefore, countTableRows(h.db, "incidents"))
                assertEquals(incEventCountBefore, countTableRows(h.db, "incident_events"))
                assertEquals(0, coordinator.activeOperationCount)
                assertEquals(0, h.sessionStore.activeMutationLeaseCount())
            }
        }
    }

    @Test
    fun `M6_01B_22_FIX_inc_reportIncident_audit_failure_rolls_back_incident_and_event`() = runBlocking {
        withTimeout(20_000L) {
            M4DomainCTestHarness.openInMemory().use { h ->
                h.seedStandardTenants()
                val coordinator = DatabaseOperationCoordinator(isMainThread = { false })
                val order = h.createMixedOrder("m6-inc-rb", kgGrams = 2_000L, pcsQty = 1)
                val kgItem = order.items[0]

                val repo = IncidentAndReworkRepositoryImpl(
                    database = h.db,
                    sessionStore = h.sessionStore,
                    databaseOperationCoordinator = coordinator,
                    payloadHasher = h.payloadHasher,
                    ioDispatcher = Dispatchers.IO,
                    utcTimeProvider = { h.clockMillis.addAndGet(1_000L) }
                )

                val incBefore = countTableRows(h.db, "incidents")
                val eventsBefore = countTableRows(h.db, "incident_events")
                val auditBefore = countTableRows(h.db, "audit_logs")

                h.db.openHelper.writableDatabase.execSQL(
                    """
                    CREATE TRIGGER fail_audit_insert_inc
                    BEFORE INSERT ON audit_logs
                    BEGIN
                        SELECT RAISE(ABORT, 'Simulated incident audit insert failure');
                    END
                    """.trimIndent()
                )

                val req = ReportIncidentRequest(
                    orderId = order.id,
                    orderItemId = kgItem.id,
                    idempotencyKey = "inc-audit-rollback",
                    incidentType = IncidentType.DAMAGE,
                    severity = IncidentSeverity.HIGH,
                    description = "Robek saat uji rollback"
                )
                val failedRes = repo.reportIncident(req)
                assertTrue("Expected DatabaseError, got $failedRes", failedRes is IncidentCreateResult.DatabaseError)
                assertEquals("Incident row must roll back", incBefore, countTableRows(h.db, "incidents"))
                assertEquals("Incident event row must roll back", eventsBefore, countTableRows(h.db, "incident_events"))
                assertEquals("Audit row must not persist", auditBefore, countTableRows(h.db, "audit_logs"))
                assertEquals(0, coordinator.activeOperationCount)
                assertEquals(0, h.sessionStore.activeMutationLeaseCount())

                h.db.openHelper.writableDatabase.execSQL("DROP TRIGGER fail_audit_insert_inc")
                val retryRes = repo.reportIncident(req)
                assertTrue("Expected Created after trigger drop, got $retryRes", retryRes is IncidentCreateResult.Created)
                assertEquals(incBefore + 1, countTableRows(h.db, "incidents"))
                assertEquals(eventsBefore + 1, countTableRows(h.db, "incident_events"))
                assertEquals(auditBefore + 1, countTableRows(h.db, "audit_logs"))
                assertEquals(0, coordinator.activeOperationCount)
                assertEquals(0, h.sessionStore.activeMutationLeaseCount())
            }
        }
    }

    @Test
    fun `M6_01B_22_FIX_inc_createReworkJob_audit_failure_rolls_back_rework_and_order_status`() = runBlocking {
        withTimeout(20_000L) {
            M4DomainCTestHarness.openInMemory().use { h ->
                h.seedStandardTenants()
                val coordinator = DatabaseOperationCoordinator(isMainThread = { false })
                val order = h.createMixedOrder("m6-rwk-rb", kgGrams = 2_000L, pcsQty = 1)
                val kgItem = order.items[0]
                h.completeAllPreHandoverStages(order.id)

                val qcRepo = QualityControlRepositoryImpl(
                    database = h.db,
                    sessionStore = h.sessionStore,
                    databaseOperationCoordinator = coordinator,
                    payloadHasher = h.payloadHasher,
                    ioDispatcher = Dispatchers.IO,
                    utcTimeProvider = { h.clockMillis.addAndGet(1_000L) }
                )
                val repo = IncidentAndReworkRepositoryImpl(
                    database = h.db,
                    sessionStore = h.sessionStore,
                    databaseOperationCoordinator = coordinator,
                    payloadHasher = h.payloadHasher,
                    ioDispatcher = Dispatchers.IO,
                    utcTimeProvider = { h.clockMillis.addAndGet(1_000L) }
                )

                val packed = qcRepo.confirmPackingReady(order.id)
                assertTrue("Expected Confirmed, got $packed", packed is PackingConfirmationResult.Confirmed)
                assertEquals(
                    OrderStatus.READY_FOR_HANDOVER.name,
                    h.db.orderDao().getByIdInBusinessSync(h.bizAId, order.id)!!.orderStatus
                )

                val sourceInc = repo.reportIncident(
                    ReportIncidentRequest(
                        order.id, kgItem.id, "inc-src-rwk-rb", IncidentType.STAIN, IncidentSeverity.MEDIUM, "Sumber rework"
                    )
                ) as IncidentCreateResult.Created

                val rwkBefore = countTableRows(h.db, "rework_jobs")
                val auditBefore = countTableRows(h.db, "audit_logs")

                h.db.openHelper.writableDatabase.execSQL(
                    """
                    CREATE TRIGGER fail_audit_insert_rwk
                    BEFORE INSERT ON audit_logs
                    BEGIN
                        SELECT RAISE(ABORT, 'Simulated rework audit insert failure');
                    END
                    """.trimIndent()
                )

                val rwkReq = CreateReworkJobRequest(
                    orderId = order.id,
                    orderItemId = kgItem.id,
                    incidentId = sourceInc.incident.id,
                    idempotencyKey = "rwk-audit-rollback",
                    reworkType = ReworkType.REWASH,
                    description = "Rework uji rollback"
                )
                val failedRes = repo.createReworkJob(rwkReq)
                assertTrue("Expected DatabaseError, got $failedRes", failedRes is ReworkCreateResult.DatabaseError)
                assertEquals("Rework row must roll back", rwkBefore, countTableRows(h.db, "rework_jobs"))
                assertEquals(
                    "Order status revert must roll back to READY_FOR_HANDOVER",
                    OrderStatus.READY_FOR_HANDOVER.name,
                    h.db.orderDao().getByIdInBusinessSync(h.bizAId, order.id)!!.orderStatus
                )
                assertEquals("Audit row must not persist", auditBefore, countTableRows(h.db, "audit_logs"))
                assertEquals(0, coordinator.activeOperationCount)
                assertEquals(0, h.sessionStore.activeMutationLeaseCount())

                h.db.openHelper.writableDatabase.execSQL("DROP TRIGGER fail_audit_insert_rwk")
                val retryRes = repo.createReworkJob(rwkReq)
                assertTrue("Expected Created after trigger drop, got $retryRes", retryRes is ReworkCreateResult.Created)
                assertEquals(rwkBefore + 1, countTableRows(h.db, "rework_jobs"))
                assertEquals(
                    OrderStatus.IN_PROGRESS.name,
                    h.db.orderDao().getByIdInBusinessSync(h.bizAId, order.id)!!.orderStatus
                )
                assertEquals(auditBefore + 1, countTableRows(h.db, "audit_logs"))
                assertEquals(0, coordinator.activeOperationCount)
                assertEquals(0, h.sessionStore.activeMutationLeaseCount())
            }
        }
    }

    private fun countTableRows(db: AppDatabase, tableName: String): Int =
        db.openHelper.readableDatabase.query("SELECT COUNT(*) FROM $tableName").use { cursor ->
            if (cursor.moveToFirst()) cursor.getInt(0) else 0
        }

    private suspend fun assertThrowsMaintenanceInProgress(block: suspend () -> Unit) {
        try {
            block()
            fail("Expected DatabaseMaintenanceInProgressException")
        } catch (_: DatabaseMaintenanceInProgressException) {
            // Expected
        }
    }

    private fun isIncRepoSql(sql: String): Boolean {
        val normalized = sql.trim().uppercase()
        if (normalized.startsWith("PRAGMA") || normalized.startsWith("BEGIN") ||
            normalized == "COMMIT" || normalized == "END" || normalized == "ROLLBACK"
        ) {
            return false
        }
        val lower = sql.lowercase()
        return lower.contains("incidents") ||
            lower.contains("incident_events") ||
            lower.contains("rework_jobs") ||
            lower.contains("quality_checks") ||
            lower.contains("orders") ||
            lower.contains("order_items") ||
            lower.contains("businesses") ||
            lower.contains("users") ||
            lower.contains("user_sessions") ||
            lower.contains("user_permissions") ||
            lower.contains("audit_logs")
    }
}
