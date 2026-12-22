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
import com.nizamkhadijah.laundrymanagement.domain.production.AcceptQcFindingRequest
import com.nizamkhadijah.laundrymanagement.domain.production.DomainCCanonicalPayloadHasher
import com.nizamkhadijah.laundrymanagement.domain.production.InMemoryHandoverPolicyStore
import com.nizamkhadijah.laundrymanagement.domain.production.PackingConfirmationResult
import com.nizamkhadijah.laundrymanagement.domain.production.ProductionAuthFailureReason
import com.nizamkhadijah.laundrymanagement.domain.production.QcFindingInput
import com.nizamkhadijah.laundrymanagement.domain.production.QcFindingMutationResult
import com.nizamkhadijah.laundrymanagement.domain.production.QcFindingResolutionStatus
import com.nizamkhadijah.laundrymanagement.domain.production.QcFindingSeverity
import com.nizamkhadijah.laundrymanagement.domain.production.QcFindingType
import com.nizamkhadijah.laundrymanagement.domain.production.QualityCheckListResult
import com.nizamkhadijah.laundrymanagement.domain.production.QualityCheckRecordResult
import com.nizamkhadijah.laundrymanagement.domain.production.QualityCheckStatus
import com.nizamkhadijah.laundrymanagement.domain.production.RecordQualityCheckRequest
import com.nizamkhadijah.laundrymanagement.domain.production.ResolveQcFindingRequest
import com.nizamkhadijah.laundrymanagement.domain.security.ProcessAuthSessionStore
import java.io.File
import java.lang.reflect.InvocationTargetException
import java.util.Collections
import java.util.concurrent.CountDownLatch
import java.util.concurrent.Executor
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicLong
import kotlinx.coroutines.CancellationException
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
class QualityControlRepositoryCoordinatorTest {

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
    fun `M6_01B_22_qc_constructor_requires_explicit_databaseOperationCoordinator_without_default`() {
        val nonSyntheticConstructors = QualityControlRepositoryImpl::class.java.declaredConstructors
            .filterNot { it.isSynthetic }
        assertTrue("Expected at least 1 non-synthetic constructor", nonSyntheticConstructors.isNotEmpty())
        assertTrue(
            "All constructors must require DatabaseOperationCoordinator",
            nonSyntheticConstructors.all { it.parameterTypes.contains(DatabaseOperationCoordinator::class.java) }
        )

        val syntheticBridges = QualityControlRepositoryImpl::class.java.declaredConstructors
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
    fun `M6_01B_22_qc_appContainer_injects_singleton_coordinator`() = runBlocking {
        withTimeout(15_000L) {
            val app = context as ZamiraWashApplication
            val container = app.appContainer
            container.processAuthSessionStore.markAuthenticated(
                businessId = "biz-singleton-qc",
                userId = "owner-singleton-qc",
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

                val repo = container.qualityControlRepository
                assertThrowsMaintenanceInProgress { repo.listQualityChecksForOrder("ord-1") }
                assertThrowsMaintenanceInProgress { repo.listQualityChecksForOrderItem("item-1") }
                assertThrowsMaintenanceInProgress { repo.confirmPackingReady("ord-1") }

                releaseMaint.complete(Unit)
                maintJob.join()
                assertEquals(DatabaseMaintenancePhase.IDLE, container.databaseOperationCoordinator.maintenanceState.value.phase)
            } finally {
                container.processAuthSessionStore.clear()
            }
        }
    }

    @Test
    fun `M6_01B_22_qc_all_public_methods_run_sql_under_db_lease_and_reject_in_maintenance_active_and_draining`() = runBlocking {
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
                        if (captureSql.get() && isQcRepoSql(sqlQuery)) {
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
                val order = h.createMixedOrder("m6-qc-cov", kgGrams = 2_000L, pcsQty = 2)
                val kgItem = order.items[0]
                h.completeAllPreHandoverStages(order.id)

                val repo = QualityControlRepositoryImpl(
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

                // 1. recordQualityCheck (FAIL with 2 findings)
                val failRecord = repo.recordQualityCheck(
                    RecordQualityCheckRequest(
                        orderId = order.id,
                        orderItemId = kgItem.id,
                        idempotencyKey = "qc-fail-cov",
                        checkStatus = QualityCheckStatus.FAIL,
                        notes = "Perlu perbaikan",
                        findings = listOf(
                            QcFindingInput("STN-01", QcFindingType.STAIN, "Noda kerah", QcFindingSeverity.MEDIUM),
                            QcFindingInput("DMG-01", QcFindingType.DAMAGE, "Benang lepas", QcFindingSeverity.LOW)
                        )
                    )
                ) as QualityCheckRecordResult.Recorded
                assertAllSqlUnderLease("recordQualityCheck")
                val finding1 = failRecord.qualityCheck.findings[0]
                val finding2 = failRecord.qualityCheck.findings[1]

                // 2. listQualityChecksForOrder
                val listOrder = repo.listQualityChecksForOrder(order.id) as QualityCheckListResult.Success
                assertEquals(1, listOrder.checks.size)
                assertAllSqlUnderLease("listQualityChecksForOrder")

                // 3. listQualityChecksForOrderItem
                val listItem = repo.listQualityChecksForOrderItem(kgItem.id) as QualityCheckListResult.Success
                assertEquals(1, listItem.checks.size)
                assertAllSqlUnderLease("listQualityChecksForOrderItem")

                // 4. resolveFinding
                val resolved = repo.resolveFinding(ResolveQcFindingRequest(finding1.id, "Sudah dicuci ulang"))
                assertTrue(resolved is QcFindingMutationResult.Success)
                assertAllSqlUnderLease("resolveFinding")

                // 5. acceptFinding
                val accepted = repo.acceptFinding(AcceptQcFindingRequest(finding2.id, "Risiko minor diterima Owner"))
                assertTrue(accepted is QcFindingMutationResult.Success)
                assertAllSqlUnderLease("acceptFinding")

                // Record passing re-check on kgItem so packing readiness gate allows confirmation
                val passRecord = repo.recordQualityCheck(
                    RecordQualityCheckRequest(order.id, kgItem.id, "qc-pass-cov", QualityCheckStatus.PASS, notes = "Lolos cek ulang")
                )
                assertTrue(passRecord is QualityCheckRecordResult.Recorded)
                assertAllSqlUnderLease("recordQualityCheck(PASS)")

                // 6. confirmPackingReady
                val packed = repo.confirmPackingReady(order.id)
                assertTrue("Expected Confirmed, got $packed", packed is PackingConfirmationResult.Confirmed)
                assertAllSqlUnderLease("confirmPackingReady")

                // Reject all 6 public methods during MAINTENANCE_ACTIVE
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
                    repo.recordQualityCheck(
                        RecordQualityCheckRequest(order.id, kgItem.id, "qc-m", QualityCheckStatus.PASS)
                    )
                }
                assertThrowsMaintenanceInProgress { repo.listQualityChecksForOrder(order.id) }
                assertThrowsMaintenanceInProgress { repo.listQualityChecksForOrderItem(kgItem.id) }
                assertThrowsMaintenanceInProgress { repo.resolveFinding(ResolveQcFindingRequest(finding1.id, "x")) }
                assertThrowsMaintenanceInProgress { repo.acceptFinding(AcceptQcFindingRequest(finding2.id, "x")) }
                assertThrowsMaintenanceInProgress { repo.confirmPackingReady(order.id) }
                assertTrue("No SQL may run during MAINTENANCE_ACTIVE: $observedLeaseCounts", observedLeaseCounts.isEmpty())
                assertEquals(0, h.sessionStore.activeMutationLeaseCount())

                releaseMaint.complete(Unit)
                maintJob.join()

                // Reject all 6 public methods during DRAINING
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
                    repo.recordQualityCheck(
                        RecordQualityCheckRequest(order.id, kgItem.id, "qc-d", QualityCheckStatus.PASS)
                    )
                }
                assertThrowsMaintenanceInProgress { repo.listQualityChecksForOrder(order.id) }
                assertThrowsMaintenanceInProgress { repo.listQualityChecksForOrderItem(kgItem.id) }
                assertThrowsMaintenanceInProgress { repo.resolveFinding(ResolveQcFindingRequest(finding1.id, "x")) }
                assertThrowsMaintenanceInProgress { repo.acceptFinding(AcceptQcFindingRequest(finding2.id, "x")) }
                assertThrowsMaintenanceInProgress { repo.confirmPackingReady(order.id) }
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
    fun `M6_01B_22_qc_maintenance_waits_for_active_op_and_blocks_new_operations_during_drain`() = runBlocking {
        withTimeout(20_000L) {
            val dbFile = File.createTempFile("m6_qc_drain_", ".db")
            try {
                val coordinator = DatabaseOperationCoordinator(isMainThread = { false })
                val opEnteredTx = CountDownLatch(1)
                val releaseActiveOp = CountDownLatch(1)
                val armPause = AtomicBoolean(false)

                val db = Room.databaseBuilder(context, AppDatabase::class.java, dbFile.absolutePath)
                    .allowMainThreadQueries()
                    .setQueryCallback(
                        { sqlQuery, _ ->
                            if (armPause.get() && sqlQuery.lowercase().contains("quality_checks") &&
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
                    val order = h.createMixedOrder("m6-qc-drain", kgGrams = 1_500L, pcsQty = 1)
                    val kgItem = order.items[0]

                    val repo = QualityControlRepositoryImpl(
                        database = h.db,
                        sessionStore = h.sessionStore,
                        databaseOperationCoordinator = coordinator,
                        payloadHasher = h.payloadHasher,
                        ioDispatcher = Dispatchers.IO,
                        utcTimeProvider = { h.clockMillis.addAndGet(1_000L) }
                    )

                    armPause.set(true)
                    val activeOp = async(Dispatchers.IO) {
                        repo.recordQualityCheck(
                            RecordQualityCheckRequest(order.id, kgItem.id, "qc-inflight", QualityCheckStatus.PASS)
                        )
                    }
                    assertTrue("Active QC op must enter DB lease", opEnteredTx.await(10, TimeUnit.SECONDS))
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
                    val secondRepo = QualityControlRepositoryImpl(
                        database = h.db,
                        sessionStore = secondSessionStore,
                        databaseOperationCoordinator = coordinator,
                        payloadHasher = h.payloadHasher,
                        ioDispatcher = Dispatchers.IO,
                        utcTimeProvider = { h.clockMillis.addAndGet(1_000L) }
                    )
                    assertThrowsMaintenanceInProgress { secondRepo.listQualityChecksForOrder(order.id) }
                    assertThrowsMaintenanceInProgress { secondRepo.confirmPackingReady(order.id) }
                    assertEquals(1, coordinator.activeOperationCount)
                    assertEquals(0, secondSessionStore.activeMutationLeaseCount())

                    // Also confirm a queued call on the same repo is rejected once activeOp releases stateLock.
                    val queuedOnSameRepo = async(Dispatchers.IO) {
                        try {
                            repo.listQualityChecksForOrder(order.id)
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

                    assertTrue("Expected Recorded, got $activeResult", activeResult is QualityCheckRecordResult.Recorded)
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
    fun `M6_01B_22_qc_cancellation_and_exception_release_leases_and_writeMutex`() = runBlocking {
        withTimeout(20_000L) {
            val dbFile = File.createTempFile("m6_qc_cancel_", ".db")
            try {
                val coordinator = DatabaseOperationCoordinator(isMainThread = { false })
                val opEntered = CountDownLatch(1)
                val releaseOp = CountDownLatch(1)
                val armPause = AtomicBoolean(false)

                val db = Room.databaseBuilder(context, AppDatabase::class.java, dbFile.absolutePath)
                    .allowMainThreadQueries()
                    .setQueryCallback(
                        { sqlQuery, _ ->
                            if (armPause.get() && sqlQuery.lowercase().contains("quality_checks") &&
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
                    val order = h.createMixedOrder("m6-qc-cancel", kgGrams = 1_500L, pcsQty = 1)
                    val kgItem = order.items[0]

                    val repo = QualityControlRepositoryImpl(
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
                        repo.recordQualityCheck(
                            RecordQualityCheckRequest(order.id, kgItem.id, "qc-cancelled", QualityCheckStatus.PASS)
                        )
                    }
                    assertTrue(opEntered.await(10, TimeUnit.SECONDS))
                    job.cancel()
                    releaseOp.countDown()
                    job.join()
                    assertTrue(job.isCancelled)
                    assertEquals(0, coordinator.activeOperationCount)
                    assertEquals(0, h.sessionStore.activeMutationLeaseCount())

                    // 2. Subsequent write acquires writeMutex + DB lease and succeeds
                    val recovered = repo.recordQualityCheck(
                        RecordQualityCheckRequest(order.id, kgItem.id, "qc-recover", QualityCheckStatus.PASS)
                    )
                    assertTrue(recovered is QualityCheckRecordResult.Recorded)
                    assertEquals(0, coordinator.activeOperationCount)
                    assertEquals(0, h.sessionStore.activeMutationLeaseCount())

                    // 3. Closed database -> DatabaseError without leaking leases
                    h.db.close()
                    val closedRead = repo.listQualityChecksForOrder(order.id)
                    assertTrue(closedRead is QualityCheckListResult.DatabaseError)
                    val closedWrite = repo.confirmPackingReady(order.id)
                    assertTrue(closedWrite is PackingConfirmationResult.DatabaseError)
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
    fun `M6_01B_22_qc_workflow_authorization_tenant_isolation_and_audit_atomicity`() = runBlocking {
        withTimeout(20_000L) {
            M4DomainCTestHarness.openInMemory().use { h ->
                h.seedStandardTenants()
                val coordinator = DatabaseOperationCoordinator(isMainThread = { false })
                val order = h.createMixedOrder("m6-qc-wf", kgGrams = 2_000L, pcsQty = 1)
                val kgItem = order.items[0]
                h.completeAllPreHandoverStages(order.id)

                val repo = QualityControlRepositoryImpl(
                    database = h.db,
                    sessionStore = h.sessionStore,
                    databaseOperationCoordinator = coordinator,
                    payloadHasher = h.payloadHasher,
                    ioDispatcher = Dispatchers.IO,
                    utcTimeProvider = { h.clockMillis.addAndGet(1_000L) }
                )

                // Cashier denied recording QC
                h.switchToCashierEmployee()
                val cashierDenied = repo.recordQualityCheck(
                    RecordQualityCheckRequest(order.id, kgItem.id, "qc-cashier", QualityCheckStatus.PASS)
                )
                assertTrue(cashierDenied is QualityCheckRecordResult.AuthorizationFailure)
                assertEquals(
                    ProductionAuthFailureReason.PERMISSION_DENIED,
                    (cashierDenied as QualityCheckRecordResult.AuthorizationFailure).reason
                )

                // Tenant B isolated
                h.switchToOwnerB()
                val crossRead = repo.listQualityChecksForOrder(order.id) as QualityCheckListResult.Success
                assertTrue(crossRead.checks.isEmpty())

                // PASS with finding rejected
                h.switchToProductionEmployee()
                val invalidPass = repo.recordQualityCheck(
                    RecordQualityCheckRequest(
                        orderId = order.id,
                        orderItemId = kgItem.id,
                        idempotencyKey = "qc-bad-pass",
                        checkStatus = QualityCheckStatus.PASS,
                        findings = listOf(QcFindingInput("X", QcFindingType.OTHER, "Salah", QcFindingSeverity.LOW))
                    )
                )
                assertTrue(invalidPass is QualityCheckRecordResult.ValidationFailure)

                // Record FAIL with 2 findings + replay + conflict
                val failReq = RecordQualityCheckRequest(
                    orderId = order.id,
                    orderItemId = kgItem.id,
                    idempotencyKey = "qc-wf-fail",
                    checkStatus = QualityCheckStatus.FAIL,
                    notes = "Cek awal gagal",
                    findings = listOf(
                        QcFindingInput("F-1", QcFindingType.STAIN, "Noda lengan", QcFindingSeverity.HIGH),
                        QcFindingInput("F-2", QcFindingType.ODOR, "Aroma kurang segar", QcFindingSeverity.LOW)
                    )
                )
                val failRes = repo.recordQualityCheck(failReq) as QualityCheckRecordResult.Recorded
                assertTrue(repo.recordQualityCheck(failReq) is QualityCheckRecordResult.IdempotentReplay)
                assertTrue(
                    repo.recordQualityCheck(failReq.copy(notes = "Payload beda")) is QualityCheckRecordResult.IdempotencyConflict
                )
                val f1 = failRes.qualityCheck.findings[0]
                val f2 = failRes.qualityCheck.findings[1]

                // Open findings block packing confirmation
                assertTrue(repo.confirmPackingReady(order.id) is PackingConfirmationResult.GateRejected)

                // Production employee resolves f1, cannot accept f2 (Owner-only)
                val resF1 = repo.resolveFinding(ResolveQcFindingRequest(f1.id, "Noda dibersihkan")) as QcFindingMutationResult.Success
                assertEquals(QcFindingResolutionStatus.RESOLVED, resF1.finding.resolutionStatus)
                val empAcceptDenied = repo.acceptFinding(AcceptQcFindingRequest(f2.id, "Coba terima"))
                assertTrue(empAcceptDenied is QcFindingMutationResult.AuthorizationFailure)

                // Owner accepts f2 and records passing re-check -> packing confirmation now succeeds
                h.switchToOwnerA()
                val accF2 = repo.acceptFinding(AcceptQcFindingRequest(f2.id, "Diterima owner")) as QcFindingMutationResult.Success
                assertEquals(QcFindingResolutionStatus.ACCEPTED, accF2.finding.resolutionStatus)
                assertTrue(repo.confirmPackingReady(order.id) is PackingConfirmationResult.GateRejected)
                assertTrue(
                    repo.recordQualityCheck(
                        RecordQualityCheckRequest(order.id, kgItem.id, "qc-wf-pass", QualityCheckStatus.PASS, notes = "Lolos QC ulang")
                    ) is QualityCheckRecordResult.Recorded
                )
                val packed = repo.confirmPackingReady(order.id) as PackingConfirmationResult.Confirmed
                assertEquals(OrderStatus.READY_FOR_HANDOVER, packed.newOrderStatus)

                // Subsequent FAIL on READY_FOR_HANDOVER reverts order to IN_PROGRESS
                val revertFail = repo.recordQualityCheck(
                    RecordQualityCheckRequest(order.id, kgItem.id, "qc-revert-fail", QualityCheckStatus.FAIL, notes = "Temuan baru")
                )
                assertTrue(revertFail is QualityCheckRecordResult.Recorded)
                assertEquals(
                    OrderStatus.IN_PROGRESS.name,
                    h.db.orderDao().getByIdInBusinessSync(h.bizAId, order.id)!!.orderStatus
                )

                // Verify atomic audit logs exist for QC, finding resolution/acceptance, and packing confirm
                assertEquals(
                    1,
                    h.db.auditLogDao().listByEntitySync(
                        h.bizAId, AuditAction.QC_RECORDED, AuditEntityType.QUALITY_CHECK, failRes.qualityCheck.id
                    ).size
                )
                assertEquals(
                    1,
                    h.db.auditLogDao().listByEntitySync(
                        h.bizAId, AuditAction.QC_FINDING_RESOLVED, AuditEntityType.QUALITY_CHECK_FINDING, f1.id
                    ).size
                )
                assertEquals(
                    1,
                    h.db.auditLogDao().listByEntitySync(
                        h.bizAId, AuditAction.QC_FINDING_ACCEPTED, AuditEntityType.QUALITY_CHECK_FINDING, f2.id
                    ).size
                )
                assertEquals(
                    1,
                    h.db.auditLogDao().listByEntitySync(
                        h.bizAId, AuditAction.PRODUCTION_PACKING_CONFIRMED, AuditEntityType.ORDER, order.id
                    ).size
                )
                assertEquals(0, coordinator.activeOperationCount)
                assertEquals(0, h.sessionStore.activeMutationLeaseCount())
            }
        }
    }

    @Test
    fun `M6_01B_22_FIX_qc_recordQualityCheck_hashes_outside_db_lease_and_tx_once_and_revalidates_before_commit`() = runBlocking {
        withTimeout(20_000L) {
            M4DomainCTestHarness.openInMemory().use { h ->
                h.seedStandardTenants()
                val coordinator = DatabaseOperationCoordinator(isMainThread = { false })
                val order = h.createMixedOrder("m6-qc-hash", kgGrams = 2_000L, pcsQty = 1)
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

                val repo = QualityControlRepositoryImpl(
                    database = h.db,
                    sessionStore = h.sessionStore,
                    databaseOperationCoordinator = coordinator,
                    payloadHasher = DomainCCanonicalPayloadHasher(spyJcs),
                    ioDispatcher = Dispatchers.IO,
                    utcTimeProvider = { h.clockMillis.addAndGet(1_000L) }
                )

                // A. Normal record hashes exactly once, outside DB lease and outside Room transaction
                val req = RecordQualityCheckRequest(order.id, kgItem.id, "qc-hash-1", QualityCheckStatus.PASS, notes = "OK")
                val recorded = repo.recordQualityCheck(req)
                assertTrue("Expected Recorded, got $recorded", recorded is QualityCheckRecordResult.Recorded)
                assertEquals(listOf(0), observedActiveOps)
                assertEquals(listOf(false), observedInTx)
                assertEquals(0, coordinator.activeOperationCount)
                assertEquals(0, h.sessionStore.activeMutationLeaseCount())

                // B. Idempotent replay still hashes once per call (never re-hashed inside commit tx)
                val replay = repo.recordQualityCheck(req)
                assertTrue("Expected IdempotentReplay, got $replay", replay is QualityCheckRecordResult.IdempotentReplay)
                assertEquals(listOf(0, 0), observedActiveOps)
                assertEquals(listOf(false, false), observedInTx)

                val qcCountBeforeInvalidation = countTableRows(h.db, "quality_checks")
                val auditCountBeforeInvalidation = countTableRows(h.db, "audit_logs")

                // C. Session cleared between hashing and commit tx #2 -> rejected, zero writes
                observedActiveOps.clear()
                observedInTx.clear()
                onHashHook = {
                    onHashHook = null
                    h.sessionStore.clear()
                }
                val clearedRes = repo.recordQualityCheck(
                    RecordQualityCheckRequest(order.id, kgItem.id, "qc-hash-cleared", QualityCheckStatus.PASS)
                )
                assertTrue("Expected AuthorizationFailure, got $clearedRes", clearedRes is QualityCheckRecordResult.AuthorizationFailure)
                assertEquals(
                    ProductionAuthFailureReason.UNAUTHENTICATED_SESSION,
                    (clearedRes as QualityCheckRecordResult.AuthorizationFailure).reason
                )
                assertEquals(listOf(0), observedActiveOps)
                assertEquals(listOf(false), observedInTx)
                assertEquals(qcCountBeforeInvalidation, countTableRows(h.db, "quality_checks"))
                assertEquals(auditCountBeforeInvalidation, countTableRows(h.db, "audit_logs"))
                assertEquals(0, coordinator.activeOperationCount)
                assertEquals(0, h.sessionStore.activeMutationLeaseCount())

                // D. Session replaced with Tenant B during hashing -> rejected, zero writes
                h.switchToOwnerA()
                observedActiveOps.clear()
                observedInTx.clear()
                onHashHook = {
                    onHashHook = null
                    h.switchToOwnerB()
                }
                val replacedRes = repo.recordQualityCheck(
                    RecordQualityCheckRequest(order.id, kgItem.id, "qc-hash-replaced", QualityCheckStatus.PASS)
                )
                assertTrue("Expected AuthorizationFailure, got $replacedRes", replacedRes is QualityCheckRecordResult.AuthorizationFailure)
                assertEquals(
                    ProductionAuthFailureReason.INVALID_SESSION,
                    (replacedRes as QualityCheckRecordResult.AuthorizationFailure).reason
                )
                assertEquals(listOf(0), observedActiveOps)
                assertEquals(listOf(false), observedInTx)
                assertEquals(qcCountBeforeInvalidation, countTableRows(h.db, "quality_checks"))
                assertEquals(auditCountBeforeInvalidation, countTableRows(h.db, "audit_logs"))
                assertEquals(0, coordinator.activeOperationCount)
                assertEquals(0, h.sessionStore.activeMutationLeaseCount())

                // E. Permission revoked in DB between pre-check and commit tx #2 -> rejected on revalidation
                h.switchToProductionEmployee()
                observedActiveOps.clear()
                observedInTx.clear()
                onHashHook = {
                    onHashHook = null
                    h.db.openHelper.writableDatabase.execSQL(
                        "DELETE FROM user_permissions WHERE user_id = ? AND permission_code = ?",
                        arrayOf(h.productionEmpId, PermissionCode.PRODUCTION_QC_RECORD.name)
                    )
                }
                val revokedRes = repo.recordQualityCheck(
                    RecordQualityCheckRequest(order.id, kgItem.id, "qc-hash-revoked", QualityCheckStatus.PASS)
                )
                assertTrue("Expected AuthorizationFailure, got $revokedRes", revokedRes is QualityCheckRecordResult.AuthorizationFailure)
                assertEquals(
                    ProductionAuthFailureReason.PERMISSION_DENIED,
                    (revokedRes as QualityCheckRecordResult.AuthorizationFailure).reason
                )
                assertEquals(listOf(0), observedActiveOps)
                assertEquals(listOf(false), observedInTx)
                assertEquals(qcCountBeforeInvalidation, countTableRows(h.db, "quality_checks"))
                assertEquals(auditCountBeforeInvalidation, countTableRows(h.db, "audit_logs"))
                assertEquals(0, coordinator.activeOperationCount)
                assertEquals(0, h.sessionStore.activeMutationLeaseCount())
            }
        }
    }

    @Test
    fun `M6_01B_22_FIX_qc_recordQualityCheck_audit_failure_rolls_back_qc_findings_and_order_status`() = runBlocking {
        withTimeout(20_000L) {
            M4DomainCTestHarness.openInMemory().use { h ->
                h.seedStandardTenants()
                val coordinator = DatabaseOperationCoordinator(isMainThread = { false })
                val order = h.createMixedOrder("m6-qc-rollback", kgGrams = 2_000L, pcsQty = 1)
                val kgItem = order.items[0]
                h.completeAllPreHandoverStages(order.id)

                val repo = QualityControlRepositoryImpl(
                    database = h.db,
                    sessionStore = h.sessionStore,
                    databaseOperationCoordinator = coordinator,
                    payloadHasher = h.payloadHasher,
                    ioDispatcher = Dispatchers.IO,
                    utcTimeProvider = { h.clockMillis.addAndGet(1_000L) }
                )

                val packed = repo.confirmPackingReady(order.id)
                assertTrue("Expected Confirmed, got $packed", packed is PackingConfirmationResult.Confirmed)
                assertEquals(
                    OrderStatus.READY_FOR_HANDOVER.name,
                    h.db.orderDao().getByIdInBusinessSync(h.bizAId, order.id)!!.orderStatus
                )

                val qcBefore = countTableRows(h.db, "quality_checks")
                val findingsBefore = countTableRows(h.db, "quality_check_findings")
                val auditBefore = countTableRows(h.db, "audit_logs")

                h.db.openHelper.writableDatabase.execSQL(
                    """
                    CREATE TRIGGER fail_audit_insert_qc
                    BEFORE INSERT ON audit_logs
                    BEGIN
                        SELECT RAISE(ABORT, 'Simulated QC audit insert failure');
                    END
                    """.trimIndent()
                )

                val failReq = RecordQualityCheckRequest(
                    orderId = order.id,
                    orderItemId = kgItem.id,
                    idempotencyKey = "qc-audit-rollback",
                    checkStatus = QualityCheckStatus.FAIL,
                    notes = "Cek gagal untuk uji rollback",
                    findings = listOf(
                        QcFindingInput("STN-RB", QcFindingType.STAIN, "Noda uji", QcFindingSeverity.HIGH),
                        QcFindingInput("DMG-RB", QcFindingType.DAMAGE, "Sobek kecil", QcFindingSeverity.MEDIUM)
                    )
                )

                val failedRes = repo.recordQualityCheck(failReq)
                assertTrue("Expected DatabaseError, got $failedRes", failedRes is QualityCheckRecordResult.DatabaseError)
                assertEquals("QC row must roll back", qcBefore, countTableRows(h.db, "quality_checks"))
                assertEquals("Finding rows must roll back", findingsBefore, countTableRows(h.db, "quality_check_findings"))
                assertEquals(
                    "Order status revert must roll back to READY_FOR_HANDOVER",
                    OrderStatus.READY_FOR_HANDOVER.name,
                    h.db.orderDao().getByIdInBusinessSync(h.bizAId, order.id)!!.orderStatus
                )
                assertEquals("Audit row must not persist", auditBefore, countTableRows(h.db, "audit_logs"))
                assertEquals(0, coordinator.activeOperationCount)
                assertEquals(0, h.sessionStore.activeMutationLeaseCount())

                // Drop trigger and confirm a subsequent retry succeeds cleanly
                h.db.openHelper.writableDatabase.execSQL("DROP TRIGGER fail_audit_insert_qc")
                val retryRes = repo.recordQualityCheck(failReq)
                assertTrue("Expected Recorded after trigger drop, got $retryRes", retryRes is QualityCheckRecordResult.Recorded)
                assertEquals(qcBefore + 1, countTableRows(h.db, "quality_checks"))
                assertEquals(findingsBefore + 2, countTableRows(h.db, "quality_check_findings"))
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

    private fun isQcRepoSql(sql: String): Boolean {
        val normalized = sql.trim().uppercase()
        if (normalized.startsWith("PRAGMA") || normalized.startsWith("BEGIN") ||
            normalized == "COMMIT" || normalized == "END" || normalized == "ROLLBACK"
        ) {
            return false
        }
        val lower = sql.lowercase()
        return lower.contains("quality_check") ||
            lower.contains("orders") ||
            lower.contains("order_items") ||
            lower.contains("businesses") ||
            lower.contains("users") ||
            lower.contains("user_sessions") ||
            lower.contains("user_permissions") ||
            lower.contains("audit_logs")
    }
}
