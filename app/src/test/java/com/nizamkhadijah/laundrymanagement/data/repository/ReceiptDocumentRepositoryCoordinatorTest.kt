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
import com.nizamkhadijah.laundrymanagement.domain.model.AttachmentStatus
import com.nizamkhadijah.laundrymanagement.domain.model.AttachmentType
import com.nizamkhadijah.laundrymanagement.domain.model.AuditAction
import com.nizamkhadijah.laundrymanagement.domain.model.AuditEntityType
import com.nizamkhadijah.laundrymanagement.domain.model.DeviceStatus
import com.nizamkhadijah.laundrymanagement.domain.model.DeviceType
import com.nizamkhadijah.laundrymanagement.domain.model.InitialSetupInput
import com.nizamkhadijah.laundrymanagement.domain.model.InitialSetupResult
import com.nizamkhadijah.laundrymanagement.domain.model.IssueReceiptResult
import com.nizamkhadijah.laundrymanagement.domain.model.PermissionCode
import com.nizamkhadijah.laundrymanagement.domain.model.ReceiptDocumentListResult
import com.nizamkhadijah.laundrymanagement.domain.model.ReceiptDocumentReadResult
import com.nizamkhadijah.laundrymanagement.domain.model.ReceiptDocumentType
import com.nizamkhadijah.laundrymanagement.domain.model.UserRole
import com.nizamkhadijah.laundrymanagement.domain.model.UserSessionStatus
import com.nizamkhadijah.laundrymanagement.domain.model.UserStatus
import com.nizamkhadijah.laundrymanagement.domain.numbering.DocumentNumberSequenceAllocator
import com.nizamkhadijah.laundrymanagement.domain.order.OrderStatus
import com.nizamkhadijah.laundrymanagement.domain.security.PinHasher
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
import kotlin.coroutines.EmptyCoroutineContext
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.Runnable
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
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
class ReceiptDocumentRepositoryCoordinatorTest {

    private lateinit var context: Context
    private val baseClock = 1_760_950_000_000L
    private val validSha = "a".repeat(64)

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
    fun `M6_01B_15_constructor_requires_explicit_databaseOperationCoordinator_without_default`() {
        val nonSyntheticConstructors = ReceiptDocumentRepositoryImpl::class.java.declaredConstructors
            .filterNot { it.isSynthetic }
        assertEquals(
            "Expected exactly one non-synthetic constructor on ReceiptDocumentRepositoryImpl",
            1,
            nonSyntheticConstructors.size
        )
        val primaryConstructor = nonSyntheticConstructors.single()
        assertTrue(
            "Primary constructor must require DatabaseOperationCoordinator",
            primaryConstructor.parameterTypes.contains(DatabaseOperationCoordinator::class.java)
        )

        val syntheticBridge = ReceiptDocumentRepositoryImpl::class.java.declaredConstructors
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
            args[2] = DocumentNumberSequenceAllocator(db)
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
    fun `M6_01B_15_appContainer_injects_singleton_coordinator_into_receiptDocumentRepository`() = runBlocking {
        withTimeout(15_000L) {
            val app = context as ZamiraWashApplication
            val container = app.appContainer
            container.processAuthSessionStore.markAuthenticated(
                businessId = "biz-singleton-receipt",
                userId = "owner-singleton-receipt",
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
                    container.receiptDocumentRepository.issueOrderReceipt("biz-singleton-receipt", "ord-1")
                }
                assertThrowsMaintenanceInProgress {
                    container.receiptDocumentRepository.issuePaymentReceipt("biz-singleton-receipt", "pay-1")
                }
                assertThrowsMaintenanceInProgress {
                    container.receiptDocumentRepository.getReceiptForReprint("biz-singleton-receipt", "doc-1")
                }
                assertThrowsMaintenanceInProgress {
                    container.receiptDocumentRepository.listOrderReceipts("biz-singleton-receipt", "ord-1")
                }
                assertThrowsMaintenanceInProgress {
                    container.receiptDocumentRepository.listPaymentReceipts("biz-singleton-receipt", "pay-1")
                }
                assertEquals(0, container.processAuthSessionStore.activeMutationLeaseCount())

                // Same singleton coordinator gates previously integrated repositories
                assertThrowsMaintenanceInProgress { container.businessRepository.hasPrimaryBusiness() }
                assertThrowsMaintenanceInProgress { container.receiptTemplateRepository.listTemplates("biz-singleton-receipt") }
                assertThrowsMaintenanceInProgress { container.productionStageRepository.listProductionQueue() }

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
    fun `M6_01B_15_all_5_operations_and_DocumentNumberSequenceAllocator_run_sql_inside_single_db_lease_and_tx`() = runBlocking {
        withTimeout(20_000L) {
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
            try {
                val fx = seedReceiptFixture(db)
                val sessionStore = fx.sessionStore
                val allocator = DocumentNumberSequenceAllocator(db)
                val repo = ReceiptDocumentRepositoryImpl(
                    database = db,
                    sessionStore = sessionStore,
                    documentNumberSequenceAllocator = allocator,
                    databaseOperationCoordinator = coordinator,
                    ioDispatcher = Dispatchers.IO,
                    utcTimeProvider = { fx.clock.get() }
                )

                fun resetSqlTracking() {
                    observedActiveCounts.clear()
                    beginTransactionCount.set(0)
                    savepointCount.set(0)
                }

                fun assertSingleLeaseAndSingleTx(label: String, expectSequenceTable: Boolean = false) {
                    assertTrue("Expected SQL statements during $label", observedActiveCounts.isNotEmpty())
                    assertTrue(
                        "All SQL in $label must run with activeOperationCount == 1, got $observedActiveCounts",
                        observedActiveCounts.all { it.second == 1 }
                    )
                    if (expectSequenceTable) {
                        assertTrue(
                            "Expected DocumentNumberSequenceAllocator SQL inside DB lease for $label",
                            observedActiveCounts.any { it.first.uppercase().contains("DOCUMENT_NUMBER_SEQUENCES") }
                        )
                    }
                    assertEquals("Expected single Room transaction for $label", 1, beginTransactionCount.get())
                    assertEquals("Expected zero nested SAVEPOINTs in $label", 0, savepointCount.get())
                    assertEquals("DB lease must be released after $label", 0, coordinator.activeOperationCount)
                    assertEquals("Session lease must be released after $label", 0, sessionStore.activeMutationLeaseCount())
                }

                // 1. issueOrderReceipt (allocates RCP-...-000001 + snapshot + audit log + active attachment)
                resetSqlTracking()
                captureSql.set(true)
                val ordRes = repo.issueOrderReceipt(fx.bizId, fx.orderId, fileAttachmentId = fx.activeAttachmentId)
                captureSql.set(false)
                assertTrue("Expected Success, got $ordRes", ordRes is IssueReceiptResult.Success)
                val ordDoc = (ordRes as IssueReceiptResult.Success).document
                assertEquals(ReceiptDocumentType.ORDER_RECEIPT, ordDoc.documentType)
                assertEquals(fx.activeAttachmentId, ordDoc.fileAttachmentId)
                assertTrue(ordDoc.documentNumber.endsWith("-000001"))
                assertSingleLeaseAndSingleTx("issueOrderReceipt", expectSequenceTable = true)

                // 2. issuePaymentReceipt (allocates RCP-...-000002 + snapshot + audit log)
                resetSqlTracking()
                captureSql.set(true)
                val payRes = repo.issuePaymentReceipt(fx.bizId, fx.confirmedPayId)
                captureSql.set(false)
                assertTrue("Expected Success, got $payRes", payRes is IssueReceiptResult.Success)
                val payDoc = (payRes as IssueReceiptResult.Success).document
                assertEquals(ReceiptDocumentType.PAYMENT_RECEIPT, payDoc.documentType)
                assertTrue(payDoc.documentNumber.endsWith("-000002"))
                assertSingleLeaseAndSingleTx("issuePaymentReceipt", expectSequenceTable = true)

                // 3. getReceiptForReprint
                resetSqlTracking()
                captureSql.set(true)
                val reprintRes = repo.getReceiptForReprint(fx.bizId, ordDoc.id)
                captureSql.set(false)
                assertTrue("Expected Found, got $reprintRes", reprintRes is ReceiptDocumentReadResult.Found)
                assertEquals(ordDoc.documentNumber, (reprintRes as ReceiptDocumentReadResult.Found).document.documentNumber)
                assertSingleLeaseAndSingleTx("getReceiptForReprint")

                // 4. listOrderReceipts
                resetSqlTracking()
                captureSql.set(true)
                val listOrdRes = repo.listOrderReceipts(fx.bizId, fx.orderId)
                captureSql.set(false)
                assertTrue("Expected Success, got $listOrdRes", listOrdRes is ReceiptDocumentListResult.Success)
                assertEquals(listOf(ordDoc.id), (listOrdRes as ReceiptDocumentListResult.Success).documents.map { it.id })
                assertSingleLeaseAndSingleTx("listOrderReceipts")

                // 5. listPaymentReceipts
                resetSqlTracking()
                captureSql.set(true)
                val listPayRes = repo.listPaymentReceipts(fx.bizId, fx.confirmedPayId)
                captureSql.set(false)
                assertTrue("Expected Success, got $listPayRes", listPayRes is ReceiptDocumentListResult.Success)
                assertEquals(listOf(payDoc.id), (listPayRes as ReceiptDocumentListResult.Success).documents.map { it.id })
                assertSingleLeaseAndSingleTx("listPaymentReceipts")

                val ordAudits = db.auditLogDao().listByEntitySync(
                    fx.bizId,
                    AuditAction.RECEIPT_DOCUMENT_ISSUED,
                    AuditEntityType.RECEIPT_DOCUMENT,
                    ordDoc.id
                )
                assertEquals(1, ordAudits.size)
            } finally {
                captureSql.set(false)
                db.close()
            }
        }
    }

    @Test
    fun `M6_01B_15_concurrent_receipt_issuance_preserves_atomic_unique_sequential_numbering`() = runBlocking {
        withTimeout(20_000L) {
            val coordinator = DatabaseOperationCoordinator(isMainThread = { false })
            val db = createInMemoryDb()
            try {
                val fx = seedReceiptFixture(db)
                val repo = ReceiptDocumentRepositoryImpl(
                    database = db,
                    sessionStore = fx.sessionStore,
                    documentNumberSequenceAllocator = DocumentNumberSequenceAllocator(db),
                    databaseOperationCoordinator = coordinator,
                    ioDispatcher = Dispatchers.IO,
                    utcTimeProvider = { fx.clock.get() }
                )

                // Failed attempt (PENDING payment) must NOT consume sequence number
                val pendingRes = repo.issuePaymentReceipt(fx.bizId, fx.pendingPayId)
                assertEquals(IssueReceiptResult.PaymentNotConfirmed, pendingRes)

                // 4 concurrent issuances serialized safely -> 000001..000004 without gaps or duplicates
                val results = listOf(
                    async(Dispatchers.IO) { repo.issueOrderReceipt(fx.bizId, fx.orderId) },
                    async(Dispatchers.IO) { repo.issuePaymentReceipt(fx.bizId, fx.confirmedPayId) },
                    async(Dispatchers.IO) { repo.issueOrderReceipt(fx.bizId, fx.orderId) },
                    async(Dispatchers.IO) { repo.issuePaymentReceipt(fx.bizId, fx.confirmedPayId) }
                ).awaitAll()

                assertTrue("All 4 concurrent issuances must succeed, got $results", results.all { it is IssueReceiptResult.Success })
                val numbers = results.map { (it as IssueReceiptResult.Success).document.documentNumber }.sorted()
                assertEquals(4, numbers.toSet().size)
                assertTrue(numbers[0].endsWith("-000001"))
                assertTrue(numbers[1].endsWith("-000002"))
                assertTrue(numbers[2].endsWith("-000003"))
                assertTrue(numbers[3].endsWith("-000004"))
                assertEquals(0, coordinator.activeOperationCount)
                assertEquals(0, fx.sessionStore.activeMutationLeaseCount())
            } finally {
                db.close()
            }
        }
    }

    @Test
    fun `M6_01B_15_maintenance_active_rejects_all_5_operations_with_zero_sql_and_resumes_with_sequence_continuity`() = runBlocking {
        withTimeout(15_000L) {
            val coordinator = DatabaseOperationCoordinator(isMainThread = { false })
            val sqlCount = AtomicInteger(0)
            val trackSql = AtomicBoolean(false)
            val db = createInMemoryDb { sql ->
                if (trackSql.get() && !isIgnoredRoomNoise(sql.trim().uppercase())) {
                    sqlCount.incrementAndGet()
                }
            }
            try {
                val fx = seedReceiptFixture(db)
                val repo = ReceiptDocumentRepositoryImpl(
                    database = db,
                    sessionStore = fx.sessionStore,
                    documentNumberSequenceAllocator = DocumentNumberSequenceAllocator(db),
                    databaseOperationCoordinator = coordinator,
                    ioDispatcher = Dispatchers.IO,
                    utcTimeProvider = { fx.clock.get() }
                )

                val initial = repo.issueOrderReceipt(fx.bizId, fx.orderId) as IssueReceiptResult.Success
                assertTrue(initial.document.documentNumber.endsWith("-000001"))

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
                assertThrowsMaintenanceInProgress { repo.issueOrderReceipt(fx.bizId, fx.orderId) }
                assertThrowsMaintenanceInProgress { repo.issuePaymentReceipt(fx.bizId, fx.confirmedPayId) }
                assertThrowsMaintenanceInProgress { repo.getReceiptForReprint(fx.bizId, initial.document.id) }
                assertThrowsMaintenanceInProgress { repo.listOrderReceipts(fx.bizId, fx.orderId) }
                assertThrowsMaintenanceInProgress { repo.listPaymentReceipts(fx.bizId, fx.confirmedPayId) }
                trackSql.set(false)

                assertEquals("Zero app SQL must execute during maintenance", 0, sqlCount.get())
                assertEquals(0, coordinator.activeOperationCount)
                assertEquals(0, fx.sessionStore.activeMutationLeaseCount())

                releaseMaint.complete(Unit)
                maintJob.join()
                assertEquals(DatabaseMaintenancePhase.IDLE, coordinator.maintenanceState.value.phase)

                val resumedOrd = repo.issueOrderReceipt(fx.bizId, fx.orderId) as IssueReceiptResult.Success
                val resumedPay = repo.issuePaymentReceipt(fx.bizId, fx.confirmedPayId) as IssueReceiptResult.Success
                assertTrue(resumedOrd.document.documentNumber.endsWith("-000002"))
                assertTrue(resumedPay.document.documentNumber.endsWith("-000003"))
                assertTrue(repo.getReceiptForReprint(fx.bizId, resumedOrd.document.id) is ReceiptDocumentReadResult.Found)
                assertTrue(repo.listOrderReceipts(fx.bizId, fx.orderId) is ReceiptDocumentListResult.Success)
                assertTrue(repo.listPaymentReceipts(fx.bizId, fx.confirmedPayId) is ReceiptDocumentListResult.Success)
                assertEquals(0, coordinator.activeOperationCount)
                assertEquals(0, fx.sessionStore.activeMutationLeaseCount())
            } finally {
                trackSql.set(false)
                db.close()
            }
        }
    }

    @Test
    fun `M6_01B_15_draining_waits_for_active_read_and_issue_and_rejects_incoming_even_under_writeMutex`() = runBlocking {
        withTimeout(20_000L) {
            val coordinator = DatabaseOperationCoordinator(isMainThread = { false })
            val pauseNextReceiptSelect = AtomicBoolean(false)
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
                if (pauseNextReceiptSelect.get() && upper.contains("SELECT") && upper.contains("FROM RECEIPT_DOCUMENTS")) {
                    pauseNextReceiptSelect.set(false)
                    selectEntered.get()?.countDown()
                    val gate = allowSelectFinish.get()
                    check(gate != null && gate.await(15, TimeUnit.SECONDS)) {
                        "Timed out waiting inside active receipt read query"
                    }
                } else if (trackIncomingSql.get() && upper.let {
                        it.contains("RECEIPT_DOCUMENTS") ||
                            it.contains("DOCUMENT_NUMBER_SEQUENCES") ||
                            it.contains("RECEIPT_TEMPLATES") ||
                            it.contains("AUDIT_LOGS")
                    }
                ) {
                    incomingSqlCount.incrementAndGet()
                }
            }
            try {
                val fx = seedReceiptFixture(db)
                val repo = ReceiptDocumentRepositoryImpl(
                    database = db,
                    sessionStore = fx.sessionStore,
                    documentNumberSequenceAllocator = DocumentNumberSequenceAllocator(db),
                    databaseOperationCoordinator = coordinator,
                    ioDispatcher = Dispatchers.IO,
                    utcTimeProvider = {
                        if (pauseNextClock.compareAndSet(true, false)) {
                            clockEntered.get()?.countDown()
                            val gate = allowClockFinish.get()
                            check(gate != null && gate.await(15, TimeUnit.SECONDS)) {
                                "Timed out waiting inside active receipt issuance"
                            }
                        }
                        fx.clock.get()
                    }
                )

                val seededDoc = (repo.issueOrderReceipt(fx.bizId, fx.orderId) as IssueReceiptResult.Success).document

                // Part A: DRAINING waits for active read operations
                suspend fun verifyDrainWaitsForRead(label: String, runRead: suspend () -> Any) {
                    val entered = CountDownLatch(1)
                    val release = CountDownLatch(1)
                    selectEntered.set(entered)
                    allowSelectFinish.set(release)
                    pauseNextReceiptSelect.set(true)

                    val activeJob = async(Dispatchers.IO) { runRead() }
                    try {
                        assertTrue("Timed out entering $label", entered.await(15, TimeUnit.SECONDS))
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
                        val res = activeJob.await()
                        assertTrue(
                            "$label should succeed, got $res",
                            res is ReceiptDocumentReadResult.Found || res is ReceiptDocumentListResult.Success
                        )
                        maintEntered.await()
                        maintJob.join()
                        assertEquals(DatabaseMaintenancePhase.IDLE, coordinator.maintenanceState.value.phase)
                        assertEquals(0, coordinator.activeOperationCount)
                        assertEquals(0, fx.sessionStore.activeMutationLeaseCount())
                    } finally {
                        release.countDown()
                        pauseNextReceiptSelect.set(false)
                    }
                }
                verifyDrainWaitsForRead("getReceiptForReprint") { repo.getReceiptForReprint(fx.bizId, seededDoc.id) }
                verifyDrainWaitsForRead("listOrderReceipts") { repo.listOrderReceipts(fx.bizId, fx.orderId) }
                verifyDrainWaitsForRead("listPaymentReceipts") { repo.listPaymentReceipts(fx.bizId, fx.confirmedPayId) }

                // Part B: DRAINING waits for active issueOrderReceipt & issuePaymentReceipt
                suspend fun verifyDrainWaitsForIssue(label: String, runIssue: suspend () -> IssueReceiptResult) {
                    val entered = CountDownLatch(1)
                    val release = CountDownLatch(1)
                    clockEntered.set(entered)
                    allowClockFinish.set(release)
                    pauseNextClock.set(true)

                    val activeJob = async(Dispatchers.IO) { runIssue() }
                    try {
                        assertTrue("Timed out entering $label", entered.await(15, TimeUnit.SECONDS))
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
                        assertTrue(activeJob.await() is IssueReceiptResult.Success)
                        maintEntered.await()
                        maintJob.join()
                        assertEquals(DatabaseMaintenancePhase.IDLE, coordinator.maintenanceState.value.phase)
                        assertEquals(0, coordinator.activeOperationCount)
                        assertEquals(0, fx.sessionStore.activeMutationLeaseCount())
                    } finally {
                        release.countDown()
                        pauseNextClock.set(false)
                    }
                }
                verifyDrainWaitsForIssue("issueOrderReceipt") { repo.issueOrderReceipt(fx.bizId, fx.orderId) }
                verifyDrainWaitsForIssue("issuePaymentReceipt") { repo.issuePaymentReceipt(fx.bizId, fx.confirmedPayId) }

                // Part C: During DRAINING (stateLock free), all 5 incoming operations reject fast with 0 SQL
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
                        assertThrowsMaintenanceInProgress { repo.issueOrderReceipt(fx.bizId, fx.orderId) }
                        assertThrowsMaintenanceInProgress { repo.issuePaymentReceipt(fx.bizId, fx.confirmedPayId) }
                        assertThrowsMaintenanceInProgress { repo.getReceiptForReprint(fx.bizId, seededDoc.id) }
                        assertThrowsMaintenanceInProgress { repo.listOrderReceipts(fx.bizId, fx.orderId) }
                        assertThrowsMaintenanceInProgress { repo.listPaymentReceipts(fx.bizId, fx.confirmedPayId) }
                        trackIncomingSql.set(false)
                        assertEquals(0, incomingSqlCount.get())
                        assertEquals(1, coordinator.activeOperationCount)
                        assertEquals(0, fx.sessionStore.activeMutationLeaseCount())

                        releaseHolder.complete(Unit)
                        holderJob.join()
                        maintEntered.await()
                        maintJob.join()
                    } finally {
                        releaseHolder.complete(Unit)
                        trackIncomingSql.set(false)
                    }
                }

                // Part D: Incoming issuance fails fast on DRAINING WITHOUT blocking on writeMutex held by op1
                run {
                    val op2DispatchEntered = CompletableDeferred<Unit>()
                    val op2PendingRunnable = AtomicReference<Runnable?>(null)
                    val stagedRepo2 = ReceiptDocumentRepositoryImpl(
                        database = db,
                        sessionStore = fx.sessionStore,
                        documentNumberSequenceAllocator = DocumentNumberSequenceAllocator(db),
                        databaseOperationCoordinator = coordinator,
                        ioDispatcher = object : CoroutineDispatcher() {
                            override fun dispatch(context: CoroutineContext, block: Runnable) {
                                op2PendingRunnable.set(block)
                                op2DispatchEntered.complete(Unit)
                            }
                        }
                    )

                    val op1Entered = CountDownLatch(1)
                    val releaseOp1 = CountDownLatch(1)
                    clockEntered.set(op1Entered)
                    allowClockFinish.set(releaseOp1)

                    val op2Result = CompletableDeferred<Throwable?>()
                    val op2Job = launch(start = CoroutineStart.UNDISPATCHED) {
                        try {
                            stagedRepo2.issuePaymentReceipt(fx.bizId, fx.confirmedPayId)
                            op2Result.complete(null)
                        } catch (t: Throwable) {
                            op2Result.complete(t)
                        }
                    }
                    op2DispatchEntered.await()

                    pauseNextClock.set(true)
                    val op1Job = async(Dispatchers.IO) {
                        repo.issueOrderReceipt(fx.bizId, fx.orderId)
                    }
                    try {
                        assertTrue(op1Entered.await(15, TimeUnit.SECONDS))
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
                        assertTrue(
                            "Op2 withContext(ioDispatcher) must exit immediately without blocking on writeMutex",
                            ioDispatchedDone.await(15, TimeUnit.SECONDS)
                        )
                        assertEquals(1, coordinator.activeOperationCount)
                        assertFalse(maintEntered.isCompleted)

                        releaseOp1.countDown()
                        assertTrue(op1Job.await() is IssueReceiptResult.Success)
                        assertTrue(op2Result.await() is DatabaseMaintenanceInProgressException)
                        op2Job.join()
                        maintEntered.await()
                        maintJob.join()
                        assertEquals(0, coordinator.activeOperationCount)
                        assertEquals(0, fx.sessionStore.activeMutationLeaseCount())
                    } finally {
                        releaseOp1.countDown()
                        pauseNextClock.set(false)
                    }
                }
            } finally {
                allowSelectFinish.get()?.countDown()
                allowClockFinish.get()?.countDown()
                trackIncomingSql.set(false)
                db.close()
            }
        }
    }

    @Test
    fun `M6_01B_15_cancellation_pre_io_writeMutex_queue_and_mid_transaction_releases_leases_and_rolls_back`() = runBlocking {
        withTimeout(30_000L) {
            // 1. Pre-IO cancellation across all 5 operations releases session lease and acquires 0 DB leases
            run {
                val preIoDb = createInMemoryDb()
                try {
                    val fx = seedReceiptFixture(preIoDb)
                    suspend fun verifyPreIoCancel(label: String, call: suspend (ReceiptDocumentRepositoryImpl) -> Unit) {
                        val dispatchEntered = CompletableDeferred<Unit>()
                        val pendingDispatch = AtomicReference<Runnable?>(null)
                        val coord = DatabaseOperationCoordinator(isMainThread = { false })
                        val repo = ReceiptDocumentRepositoryImpl(
                            database = preIoDb,
                            sessionStore = fx.sessionStore,
                            documentNumberSequenceAllocator = DocumentNumberSequenceAllocator(preIoDb),
                            databaseOperationCoordinator = coord,
                            ioDispatcher = object : CoroutineDispatcher() {
                                override fun dispatch(context: CoroutineContext, block: Runnable) {
                                    pendingDispatch.set(block)
                                    dispatchEntered.complete(Unit)
                                }
                            }
                        )
                        val job = launch(start = CoroutineStart.UNDISPATCHED) { call(repo) }
                        dispatchEntered.await()
                        assertEquals("Session lease active before cancel ($label)", 1, fx.sessionStore.activeMutationLeaseCount())
                        assertEquals("DB lease 0 before IO ($label)", 0, coord.activeOperationCount)

                        job.cancel()
                        pendingDispatch.get()?.run()
                        job.join()
                        assertTrue("$label should be cancelled", job.isCancelled)
                        assertEquals(0, fx.sessionStore.activeMutationLeaseCount())
                        assertEquals(0, coord.activeOperationCount)
                    }

                    verifyPreIoCancel("issueOrderReceipt") { it.issueOrderReceipt(fx.bizId, fx.orderId) }
                    verifyPreIoCancel("issuePaymentReceipt") { it.issuePaymentReceipt(fx.bizId, fx.confirmedPayId) }
                    verifyPreIoCancel("getReceiptForReprint") { it.getReceiptForReprint(fx.bizId, "doc-1") }
                    verifyPreIoCancel("listOrderReceipts") { it.listOrderReceipts(fx.bizId, fx.orderId) }
                    verifyPreIoCancel("listPaymentReceipts") { it.listPaymentReceipts(fx.bizId, fx.confirmedPayId) }
                } finally {
                    preIoDb.close()
                }
            }

            // 2. Queued on writeMutex cancellation releases op2's DB lease cleanly while op1 succeeds
            run {
                val coord = DatabaseOperationCoordinator(isMainThread = { false })
                val op1Entered = CountDownLatch(1)
                val releaseOp1 = CountDownLatch(1)
                val pauseOp1 = AtomicBoolean(false)
                val db = createInMemoryDb()
                try {
                    val fx = seedReceiptFixture(db)
                    val op2DispatchEntered = CompletableDeferred<Unit>()
                    val op2Runnable = AtomicReference<Runnable?>(null)
                    val dispatchCounter = AtomicInteger(0)
                    val sharedRepo = ReceiptDocumentRepositoryImpl(
                        database = db,
                        sessionStore = fx.sessionStore,
                        documentNumberSequenceAllocator = DocumentNumberSequenceAllocator(db),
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
                            fx.clock.get()
                        }
                    )

                    val op2Job = launch(start = CoroutineStart.UNDISPATCHED) {
                        sharedRepo.issuePaymentReceipt(fx.bizId, fx.confirmedPayId)
                    }
                    op2DispatchEntered.await()

                    pauseOp1.set(true)
                    val op1Job = async(Dispatchers.IO) {
                        sharedRepo.issueOrderReceipt(fx.bizId, fx.orderId)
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
                        val op1Res = op1Job.await()
                        assertTrue("Op1 must finish normally, got $op1Res", op1Res is IssueReceiptResult.Success)
                        assertTrue((op1Res as IssueReceiptResult.Success).document.documentNumber.endsWith("-000001"))
                        op2Job.join()
                        assertTrue(op2Job.isCancelled)
                        assertEquals(0, db.receiptDocumentDao().listByPaymentSync(fx.bizId, fx.confirmedPayId).size)
                        assertEquals(0, coord.activeOperationCount)
                        assertEquals(0, fx.sessionStore.activeMutationLeaseCount())
                    } finally {
                        observerJob.cancel()
                        releaseOp1.countDown()
                        pauseOp1.set(false)
                    }
                } finally {
                    db.close()
                }
            }

            // 3. Mid-transaction cancellation AFTER DocumentNumberSequenceAllocator & receipt/audit writes rolls back sequence + rows cleanly
            run {
                val coord = DatabaseOperationCoordinator(isMainThread = { false })
                val auditUuidEntered = CountDownLatch(1)
                val releaseAuditUuid = CountDownLatch(1)
                val pauseOnAuditUuid = AtomicBoolean(false)
                val db = createInMemoryDb()
                try {
                    val fx = seedReceiptFixture(db)
                    val issueUuidStep = AtomicInteger(0)
                    val opJobRef = AtomicReference<Job?>(null)
                    val repo = ReceiptDocumentRepositoryImpl(
                        database = db,
                        sessionStore = fx.sessionStore,
                        documentNumberSequenceAllocator = DocumentNumberSequenceAllocator(db),
                        databaseOperationCoordinator = coord,
                        ioDispatcher = Dispatchers.IO,
                        utcTimeProvider = { fx.clock.get() },
                        uuidGenerator = {
                            // 1st UUID is ReceiptDocumentEntity (after DocumentNumberSequenceAllocator ran),
                            // 2nd UUID is AuditLogEntity (after receiptDocumentDao.insertSync)
                            if (pauseOnAuditUuid.get() && issueUuidStep.incrementAndGet() == 2) {
                                pauseOnAuditUuid.set(false)
                                auditUuidEntered.countDown()
                                check(releaseAuditUuid.await(15, TimeUnit.SECONDS)) {
                                    "Timed out waiting inside issueOrderReceipt transaction"
                                }
                                if (opJobRef.get()?.isCancelled == true) {
                                    throw CancellationException("cancel-mid-issueOrderReceipt-rollback")
                                }
                            }
                            UUID.randomUUID().toString()
                        }
                    )

                    issueUuidStep.set(0)
                    pauseOnAuditUuid.set(true)
                    val opJob = launch(Dispatchers.IO) {
                        repo.issueOrderReceipt(fx.bizId, fx.orderId)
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

                        opJob.cancel(CancellationException("cancel-mid-issue"))
                        releaseAuditUuid.countDown()
                        opJob.join()
                        assertTrue(opJob.isCancelled)

                        maintEntered.await()
                        maintJob.join()
                        assertEquals(DatabaseMaintenancePhase.IDLE, coord.maintenanceState.value.phase)
                        assertEquals(0, coord.activeOperationCount)
                        assertEquals(0, fx.sessionStore.activeMutationLeaseCount())

                        // Sequence allocation, receipt document insert, and audit log must ALL roll back
                        assertEquals(0, db.receiptDocumentDao().listByOrderSync(fx.bizId, fx.orderId).size)
                        assertEquals(0, db.documentNumberSequenceDao().countByBusinessSync(fx.bizId))

                        // Next issuance after rollback & maintenance receives 000001 (no sequence gap) & writeMutex is free
                        val nextRes = repo.issueOrderReceipt(fx.bizId, fx.orderId)
                        assertTrue("Expected Success after rollback, got $nextRes", nextRes is IssueReceiptResult.Success)
                        assertTrue((nextRes as IssueReceiptResult.Success).document.documentNumber.endsWith("-000001"))
                    } finally {
                        releaseAuditUuid.countDown()
                        pauseOnAuditUuid.set(false)
                    }
                } finally {
                    db.close()
                }
            }
        }
    }

    @Test
    fun `M6_01B_15_database_errors_map_to_DatabaseError_and_release_all_leases_and_mutex`() = runBlocking {
        withTimeout(15_000L) {
            // 1. Closed DB -> DatabaseError across all 5 ops, zero leaked leases, coordinator reusable
            val closedDb = createInMemoryDb()
            closedDb.close()
            val closedSession = ProcessAuthSessionStore()
            closedSession.markAuthenticated("biz-err", "owner-err", UserRole.OWNER, "sess-err", "dev-err")
            val closedCoord = DatabaseOperationCoordinator(isMainThread = { false })
            val closedRepo = ReceiptDocumentRepositoryImpl(
                database = closedDb,
                sessionStore = closedSession,
                documentNumberSequenceAllocator = DocumentNumberSequenceAllocator(closedDb),
                databaseOperationCoordinator = closedCoord,
                ioDispatcher = Dispatchers.IO
            )

            assertTrue(closedRepo.issueOrderReceipt("biz-err", "ord-1") is IssueReceiptResult.DatabaseError)
            assertTrue(closedRepo.issuePaymentReceipt("biz-err", "pay-1") is IssueReceiptResult.DatabaseError)
            assertTrue(closedRepo.getReceiptForReprint("biz-err", "doc-1") is ReceiptDocumentReadResult.DatabaseError)
            assertTrue(closedRepo.listOrderReceipts("biz-err", "ord-1") is ReceiptDocumentListResult.DatabaseError)
            assertTrue(closedRepo.listPaymentReceipts("biz-err", "pay-1") is ReceiptDocumentListResult.DatabaseError)
            assertEquals(0, closedCoord.activeOperationCount)
            assertEquals(0, closedSession.activeMutationLeaseCount())

            var maintOk = false
            closedCoord.withMaintenance(timeoutMillis = 2_000L) { maintOk = true }
            assertTrue(maintOk)

            // 2. Corrupted document_snapshot JSON in SQLite -> DatabaseError on reads, zero leaked leases
            val corruptCoord = DatabaseOperationCoordinator(isMainThread = { false })
            val corruptDb = Room.inMemoryDatabaseBuilder(context, AppDatabase::class.java)
                .allowMainThreadQueries()
                .setQueryExecutor { it.run() }
                .setTransactionExecutor { it.run() }
                .build()
            try {
                val fx = seedReceiptFixture(corruptDb)
                val repo = ReceiptDocumentRepositoryImpl(
                    database = corruptDb,
                    sessionStore = fx.sessionStore,
                    documentNumberSequenceAllocator = DocumentNumberSequenceAllocator(corruptDb),
                    databaseOperationCoordinator = corruptCoord,
                    ioDispatcher = Dispatchers.IO,
                    utcTimeProvider = { fx.clock.get() }
                )
                val ordDoc = (repo.issueOrderReceipt(fx.bizId, fx.orderId) as IssueReceiptResult.Success).document
                val payDoc = (repo.issuePaymentReceipt(fx.bizId, fx.confirmedPayId) as IssueReceiptResult.Success).document

                corruptDb.openHelper.writableDatabase.execSQL(
                    "UPDATE receipt_documents SET document_snapshot = '{CORRUPT_JSON' WHERE id IN (?, ?)",
                    arrayOf<Any>(ordDoc.id, payDoc.id)
                )

                assertTrue(repo.getReceiptForReprint(fx.bizId, ordDoc.id) is ReceiptDocumentReadResult.DatabaseError)
                assertTrue(repo.listOrderReceipts(fx.bizId, fx.orderId) is ReceiptDocumentListResult.DatabaseError)
                assertTrue(repo.listPaymentReceipts(fx.bizId, fx.confirmedPayId) is ReceiptDocumentListResult.DatabaseError)
                assertEquals(0, corruptCoord.activeOperationCount)
                assertEquals(0, fx.sessionStore.activeMutationLeaseCount())
            } finally {
                corruptDb.close()
            }
        }
    }

    @Test
    fun `M6_01B_15_session_invalidation_permissions_business_rules_and_tenant_isolation_release_leases`() = runBlocking {
        withTimeout(20_000L) {
            val coordinator = DatabaseOperationCoordinator(isMainThread = { false })
            val db = createInMemoryDb()
            try {
                val fx = seedReceiptFixture(db)
                val repo = ReceiptDocumentRepositoryImpl(
                    database = db,
                    sessionStore = fx.sessionStore,
                    documentNumberSequenceAllocator = DocumentNumberSequenceAllocator(db),
                    databaseOperationCoordinator = coordinator,
                    ioDispatcher = Dispatchers.IO,
                    utcTimeProvider = { fx.clock.get() }
                )

                val issuedByOwner = (repo.issueOrderReceipt(fx.bizId, fx.orderId) as IssueReceiptResult.Success).document

                // 1. Unauthenticated session -> UnauthenticatedSession, 0 DB lease
                fx.sessionStore.clear()
                assertEquals(IssueReceiptResult.UnauthenticatedSession, repo.issueOrderReceipt(fx.bizId, fx.orderId))
                assertEquals(IssueReceiptResult.UnauthenticatedSession, repo.issuePaymentReceipt(fx.bizId, fx.confirmedPayId))
                assertEquals(ReceiptDocumentReadResult.UnauthenticatedSession, repo.getReceiptForReprint(fx.bizId, issuedByOwner.id))
                assertEquals(ReceiptDocumentListResult.UnauthenticatedSession, repo.listOrderReceipts(fx.bizId, fx.orderId))
                assertEquals(ReceiptDocumentListResult.UnauthenticatedSession, repo.listPaymentReceipts(fx.bizId, fx.confirmedPayId))
                assertEquals(0, coordinator.activeOperationCount)
                assertEquals(0, fx.sessionStore.activeMutationLeaseCount())

                // 2. Concurrent CLEARED / REPLACED before executeWithVerifiedLease via paused dispatcher
                suspend fun verifyPreLeaseInvalidation(
                    action: () -> Unit,
                    expectedIssue: IssueReceiptResult,
                    expectedRead: ReceiptDocumentReadResult,
                    expectedList: ReceiptDocumentListResult
                ) {
                    suspend fun <R> runPaused(call: suspend (ReceiptDocumentRepositoryImpl) -> R): R {
                        fx.switchToOwner()
                        val entered = CompletableDeferred<Unit>()
                        val pending = AtomicReference<Runnable?>(null)
                        val pausedRepo = ReceiptDocumentRepositoryImpl(
                            database = db,
                            sessionStore = fx.sessionStore,
                            documentNumberSequenceAllocator = DocumentNumberSequenceAllocator(db),
                            databaseOperationCoordinator = coordinator,
                            ioDispatcher = object : CoroutineDispatcher() {
                                override fun dispatch(context: CoroutineContext, block: Runnable) {
                                    pending.set(block)
                                    entered.complete(Unit)
                                }
                            },
                            utcTimeProvider = { fx.clock.get() }
                        )
                        val deferred = async(start = CoroutineStart.UNDISPATCHED) { call(pausedRepo) }
                        entered.await()
                        action()
                        pending.get()?.run()
                        val res = deferred.await()
                        assertEquals(0, coordinator.activeOperationCount)
                        assertEquals(0, fx.sessionStore.activeMutationLeaseCount())
                        return res
                    }

                    assertEquals(expectedIssue, runPaused { it.issueOrderReceipt(fx.bizId, fx.orderId) })
                    assertEquals(expectedIssue, runPaused { it.issuePaymentReceipt(fx.bizId, fx.confirmedPayId) })
                    assertEquals(expectedRead, runPaused { it.getReceiptForReprint(fx.bizId, issuedByOwner.id) })
                    assertEquals(expectedList, runPaused { it.listOrderReceipts(fx.bizId, fx.orderId) })
                    assertEquals(expectedList, runPaused { it.listPaymentReceipts(fx.bizId, fx.confirmedPayId) })
                }

                verifyPreLeaseInvalidation(
                    action = { fx.sessionStore.clear() },
                    expectedIssue = IssueReceiptResult.UnauthenticatedSession,
                    expectedRead = ReceiptDocumentReadResult.UnauthenticatedSession,
                    expectedList = ReceiptDocumentListResult.UnauthenticatedSession
                )
                verifyPreLeaseInvalidation(
                    action = { fx.switchToOwner() },
                    expectedIssue = IssueReceiptResult.InvalidSession,
                    expectedRead = ReceiptDocumentReadResult.InvalidSession,
                    expectedList = ReceiptDocumentListResult.InvalidSession
                )

                // 3. Employee permissions + single payment receipt rule + owner-only reprint/history
                fx.switchToEmployee()
                // Without ORDER_CREATE / PAYMENT_RECEIVE -> PermissionDenied
                assertEquals(IssueReceiptResult.PermissionDenied, repo.issueOrderReceipt(fx.bizId, fx.orderId))
                assertEquals(IssueReceiptResult.PermissionDenied, repo.issuePaymentReceipt(fx.bizId, fx.confirmedPayId))
                // Grant ORDER_CREATE & PAYMENT_RECEIVE
                db.userPermissionDao().upsertPermissionAtomicallySync(
                    id = UUID.randomUUID().toString(),
                    businessId = fx.bizId,
                    userId = fx.empId,
                    permissionCode = PermissionCode.ORDER_CREATE.name,
                    isAllowed = 1,
                    nowUtcMillis = fx.clock.get()
                )
                db.userPermissionDao().upsertPermissionAtomicallySync(
                    id = UUID.randomUUID().toString(),
                    businessId = fx.bizId,
                    userId = fx.empId,
                    permissionCode = PermissionCode.PAYMENT_RECEIVE.name,
                    isAllowed = 1,
                    nowUtcMillis = fx.clock.get()
                )
                assertTrue(repo.issueOrderReceipt(fx.bizId, fx.orderId) is IssueReceiptResult.Success)
                assertTrue(repo.issuePaymentReceipt(fx.bizId, fx.confirmedPayId) is IssueReceiptResult.Success)
                // Second payment receipt attempt by employee is denied
                assertEquals(IssueReceiptResult.PermissionDenied, repo.issuePaymentReceipt(fx.bizId, fx.confirmedPayId))
                // Reprint/history remain OWNER-only
                assertEquals(ReceiptDocumentReadResult.PermissionDenied, repo.getReceiptForReprint(fx.bizId, issuedByOwner.id))
                assertEquals(ReceiptDocumentListResult.PermissionDenied, repo.listOrderReceipts(fx.bizId, fx.orderId))
                assertEquals(ReceiptDocumentListResult.PermissionDenied, repo.listPaymentReceipts(fx.bizId, fx.confirmedPayId))

                // 4. Archived attachment & unconfirmed payment rules preserved
                fx.switchToOwner()
                assertEquals(
                    IssueReceiptResult.AttachmentNotActiveOrNotFound,
                    repo.issueOrderReceipt(fx.bizId, fx.orderId, fileAttachmentId = fx.archivedAttachmentId)
                )
                assertEquals(
                    IssueReceiptResult.PaymentNotConfirmed,
                    repo.issuePaymentReceipt(fx.bizId, fx.pendingPayId)
                )

                // 5. Tenant mismatch (Owner B calling against bizA, and Owner A calling against otherBizId)
                fx.switchToOwnerB()
                assertEquals(IssueReceiptResult.TenantMismatch, repo.issueOrderReceipt(fx.bizId, fx.orderId))
                assertEquals(IssueReceiptResult.TenantMismatch, repo.issuePaymentReceipt(fx.bizId, fx.confirmedPayId))
                assertEquals(ReceiptDocumentReadResult.TenantMismatch, repo.getReceiptForReprint(fx.bizId, issuedByOwner.id))
                assertEquals(ReceiptDocumentListResult.TenantMismatch, repo.listOrderReceipts(fx.bizId, fx.orderId))
                assertEquals(ReceiptDocumentListResult.TenantMismatch, repo.listPaymentReceipts(fx.bizId, fx.confirmedPayId))

                // 6. Locked DB session (with locked_at set per SQLite trigger) -> InvalidSession across all 5 ops
                fx.switchToOwner()
                db.openHelper.writableDatabase.execSQL(
                    "UPDATE user_sessions SET status = ?, locked_at = ? WHERE id = ?",
                    arrayOf<Any>(UserSessionStatus.LOCKED.name, fx.clock.get() + 1_000L, fx.ownerSessId)
                )
                assertEquals(IssueReceiptResult.InvalidSession, repo.issueOrderReceipt(fx.bizId, fx.orderId))
                assertEquals(IssueReceiptResult.InvalidSession, repo.issuePaymentReceipt(fx.bizId, fx.confirmedPayId))
                assertEquals(ReceiptDocumentReadResult.InvalidSession, repo.getReceiptForReprint(fx.bizId, issuedByOwner.id))
                assertEquals(ReceiptDocumentListResult.InvalidSession, repo.listOrderReceipts(fx.bizId, fx.orderId))
                assertEquals(ReceiptDocumentListResult.InvalidSession, repo.listPaymentReceipts(fx.bizId, fx.confirmedPayId))
                assertEquals(0, coordinator.activeOperationCount)
                assertEquals(0, fx.sessionStore.activeMutationLeaseCount())
            } finally {
                db.close()
            }
        }
    }

    private data class SeededReceiptFixture(
        val bizId: String,
        val ownerId: String,
        val ownerDevId: String,
        val ownerSessId: String,
        val empId: String,
        val empDevId: String,
        val empSessId: String,
        val otherBizId: String,
        val otherOwnerId: String,
        val otherDevId: String,
        val otherSessId: String,
        val orderId: String,
        val confirmedPayId: String,
        val pendingPayId: String,
        val activeAttachmentId: String,
        val archivedAttachmentId: String,
        val sessionStore: ProcessAuthSessionStore,
        val clock: AtomicLong
    ) {
        fun switchToOwner() {
            sessionStore.markAuthenticated(bizId, ownerId, UserRole.OWNER, ownerSessId, ownerDevId)
        }

        fun switchToEmployee() {
            sessionStore.markAuthenticated(bizId, empId, UserRole.EMPLOYEE, empSessId, empDevId)
        }

        fun switchToOwnerB() {
            sessionStore.markAuthenticated(otherBizId, otherOwnerId, UserRole.OWNER, otherSessId, otherDevId)
        }
    }

    private suspend fun seedReceiptFixture(db: AppDatabase): SeededReceiptFixture {
        val clock = AtomicLong(baseClock)
        val now = clock.get()
        val hasher = PinHasher.createForTesting(defaultIterations = 10_000, minAllowedIterations = 10_000)
        val onboardingRepo = OnboardingRepositoryImpl(
            database = db,
            pinHasher = hasher,
            ioDispatcher = Dispatchers.IO,
            utcTimeProvider = { clock.get() },
            databaseOperationCoordinator = DatabaseOperationCoordinator(isMainThread = { false })
        )
        val setup = onboardingRepo.submitInitialSetup(
            InitialSetupInput(
                businessName = "Zamira Coordinator",
                businessAddress = "Jl. Melati No. 10",
                ownerName = "Ibu Zamira",
                ownerPhone = "08123456789",
                pin = "123456",
                confirmPin = "123456"
            )
        ) as InitialSetupResult.Success

        val bizId = setup.outcome.business.id
        val ownerId = setup.outcome.owner.id
        val empId = "emp-${UUID.randomUUID()}"
        val ownerDevId = "dev-o-${UUID.randomUUID()}"
        val empDevId = "dev-e-${UUID.randomUUID()}"
        val ownerSessId = "sess-o-${UUID.randomUUID()}"
        val empSessId = "sess-e-${UUID.randomUUID()}"
        val otherBizId = "biz-b-${UUID.randomUUID()}"
        val otherOwnerId = "owner-b-${UUID.randomUUID()}"
        val otherDevId = "dev-b-${UUID.randomUUID()}"
        val otherSessId = "sess-b-${UUID.randomUUID()}"
        val pinHash = hasher.hashPin("654321")

        val custId = "cust-${UUID.randomUUID()}"
        val orderId = "ord-${UUID.randomUUID()}"
        val accId = "acc-${UUID.randomUUID()}"
        val pmId = "pm-${UUID.randomUUID()}"
        val stlId = "stl-${UUID.randomUUID()}"
        val confirmedPayId = "pay-ok-${UUID.randomUUID()}"
        val pendingPayId = "pay-wait-${UUID.randomUUID()}"
        val activeAttId = "att-active-${UUID.randomUUID()}"
        val archivedAttId = "att-arch-${UUID.randomUUID()}"

        db.withTransaction {
            db.userDao().insertSync(
                UserEntity(
                    id = empId,
                    businessId = bizId,
                    displayName = "Kasir Sari",
                    phone = "0812000111",
                    pinHash = pinHash.pinHash,
                    pinSalt = pinHash.pinSalt,
                    role = UserRole.EMPLOYEE.name,
                    status = UserStatus.ACTIVE.name,
                    createdAt = now,
                    lastLoginAt = now,
                    mustChangePin = 0
                )
            )
            db.registeredDeviceDao().insertSync(
                RegisteredDeviceEntity(
                    id = ownerDevId,
                    businessId = bizId,
                    deviceName = "Owner Tablet",
                    deviceType = DeviceType.TABLET.name,
                    appInstallationId = "inst-$ownerDevId",
                    centralDeviceId = null,
                    isPrimary = 1,
                    status = DeviceStatus.ACTIVE.name,
                    registeredAt = now,
                    lastSeenAt = now
                )
            )
            db.registeredDeviceDao().insertSync(
                RegisteredDeviceEntity(
                    id = empDevId,
                    businessId = bizId,
                    deviceName = "Kasir Phone",
                    deviceType = DeviceType.PHONE.name,
                    appInstallationId = "inst-$empDevId",
                    centralDeviceId = null,
                    isPrimary = 0,
                    status = DeviceStatus.ACTIVE.name,
                    registeredAt = now,
                    lastSeenAt = now
                )
            )
            db.userSessionDao().insertSync(
                UserSessionEntity(
                    id = ownerSessId,
                    businessId = bizId,
                    userId = ownerId,
                    deviceId = ownerDevId,
                    startedAt = now,
                    lastActivityAt = now,
                    lockedAt = null,
                    endedAt = null,
                    status = UserSessionStatus.ACTIVE.name
                )
            )
            db.userSessionDao().insertSync(
                UserSessionEntity(
                    id = empSessId,
                    businessId = bizId,
                    userId = empId,
                    deviceId = empDevId,
                    startedAt = now,
                    lastActivityAt = now,
                    lockedAt = null,
                    endedAt = null,
                    status = UserSessionStatus.ACTIVE.name
                )
            )

            // Seed second tenant
            db.businessDao().insert(
                BusinessEntity(
                    id = otherBizId,
                    businessName = "Zamira B",
                    ownerName = "Owner B",
                    ownerPhone = "0822222222",
                    businessStatus = "ACTIVE",
                    registrationStatus = "LOCAL_ONLY",
                    createdAt = now,
                    updatedAt = now
                )
            )
            db.userDao().insertSync(
                UserEntity(
                    id = otherOwnerId,
                    businessId = otherBizId,
                    displayName = "Owner B",
                    phone = "0822222222",
                    pinHash = pinHash.pinHash,
                    pinSalt = pinHash.pinSalt,
                    role = UserRole.OWNER.name,
                    status = UserStatus.ACTIVE.name,
                    createdAt = now,
                    lastLoginAt = now,
                    mustChangePin = 0
                )
            )
            db.registeredDeviceDao().insertSync(
                RegisteredDeviceEntity(
                    id = otherDevId,
                    businessId = otherBizId,
                    deviceName = "Tab B",
                    deviceType = DeviceType.TABLET.name,
                    appInstallationId = "inst-$otherDevId",
                    centralDeviceId = null,
                    isPrimary = 1,
                    status = DeviceStatus.ACTIVE.name,
                    registeredAt = now,
                    lastSeenAt = now
                )
            )
            db.userSessionDao().insertSync(
                UserSessionEntity(
                    id = otherSessId,
                    businessId = otherBizId,
                    userId = otherOwnerId,
                    deviceId = otherDevId,
                    startedAt = now,
                    lastActivityAt = now,
                    lockedAt = null,
                    endedAt = null,
                    status = UserSessionStatus.ACTIVE.name
                )
            )
        }

        val sqlite = db.openHelper.writableDatabase
        sqlite.execSQL(
            """
            INSERT INTO attachments (
                id, business_id, file_name, mime_type, file_size_bytes, storage_path,
                checksum_sha256, attachment_type, status, created_by_user_id, created_at
            ) VALUES (?, ?, 'nota-active.pdf', 'application/pdf', 1024, 'receipts/nota-active.pdf', ?, ?, ?, ?, ?)
            """.trimIndent(),
            arrayOf<Any?>(activeAttId, bizId, validSha, AttachmentType.DOCUMENT.name, AttachmentStatus.ACTIVE.name, ownerId, now)
        )
        sqlite.execSQL(
            """
            INSERT INTO attachments (
                id, business_id, file_name, mime_type, file_size_bytes, storage_path,
                checksum_sha256, attachment_type, status, created_by_user_id, created_at
            ) VALUES (?, ?, 'nota-archived.pdf', 'application/pdf', 1024, 'receipts/nota-archived.pdf', ?, ?, ?, ?, ?)
            """.trimIndent(),
            arrayOf<Any?>(archivedAttId, bizId, validSha, AttachmentType.DOCUMENT.name, AttachmentStatus.DELETED.name, ownerId, now)
        )
        sqlite.execSQL(
            """
            INSERT INTO customers (
                id, business_id, customer_number, name, normalized_name,
                phone, normalized_phone, address, notes, status, credit_limit_amount, created_at, updated_at
            ) VALUES (?, ?, 'PEL-00001', 'Budi Awal', 'budi awal', '081999111', '081999111', NULL, NULL, 'ACTIVE', 0, ?, ?)
            """.trimIndent(),
            arrayOf<Any?>(custId, bizId, now, now)
        )
        sqlite.execSQL(
            """
            INSERT INTO orders (
                id, business_id, customer_id, order_number, idempotency_key, payload_hash,
                order_status, payment_status, subtotal, discount_total, additional_fee_total, grand_total,
                estimated_completion_at, actual_completed_at, handed_over_at, notes,
                created_by_user_id, created_at, updated_at
            ) VALUES (?, ?, ?, 'ORD-202612-000101', ?, ?, ?, 'PARTIAL', 50000, 5000, 2000, 47000, NULL, NULL, NULL, 'Catatan', ?, ?, ?)
            """.trimIndent(),
            arrayOf<Any?>(orderId, bizId, custId, "idem-$orderId", validSha, OrderStatus.RECEIVED.name, ownerId, now, now)
        )
        sqlite.execSQL(
            """
            INSERT INTO financial_accounts (
                id, business_id, account_code, account_name, account_type,
                provider_name, account_number_masked, opening_balance, is_default, status, created_at, updated_at
            ) VALUES (?, ?, 'CASH', 'Kas Utama', 'CASH', NULL, NULL, 0, 1, 'ACTIVE', ?, ?)
            """.trimIndent(),
            arrayOf<Any?>(accId, bizId, now, now)
        )
        sqlite.execSQL(
            """
            INSERT INTO payment_methods (
                id, business_id, method_code, method_name, method_type,
                requires_manual_confirmation, default_account_id, status, created_at, updated_at
            ) VALUES (?, ?, 'CASH', 'Tunai Kasir', 'CASH', 0, ?, 'ACTIVE', ?, ?)
            """.trimIndent(),
            arrayOf<Any?>(pmId, bizId, accId, now, now)
        )
        sqlite.execSQL(
            """
            INSERT INTO payment_settlements (
                id, business_id, settlement_number, idempotency_key, payload_hash,
                settlement_status, created_by_user_id, completed_by_user_id, completed_at, notes, created_at
            ) VALUES (?, ?, 'STL-000001', ?, ?, 'OPEN', ?, NULL, NULL, NULL, ?)
            """.trimIndent(),
            arrayOf<Any?>(stlId, bizId, "idem-$stlId", validSha, ownerId, now)
        )
        sqlite.execSQL(
            """
            INSERT INTO payments (
                id, business_id, payment_number, idempotency_key, payload_hash,
                settlement_id, payer_customer_id, payment_method_id, financial_account_id,
                payer_name, payer_type, received_amount, change_amount, net_received_amount,
                payment_status, reference_number, confirmed_by_user_id, confirmed_at,
                received_by_user_id, received_at, notes
            ) VALUES (?, ?, 'PAY-OK-001', ?, ?, ?, ?, ?, ?, 'Budi Awal', 'CUSTOMER', 50000, 3000, 47000, 'PENDING', 'REF-1', NULL, NULL, ?, ?, NULL)
            """.trimIndent(),
            arrayOf<Any?>(confirmedPayId, bizId, "idem-$confirmedPayId", validSha, stlId, custId, pmId, accId, ownerId, now)
        )
        sqlite.execSQL(
            """
            INSERT INTO financial_transactions (
                id, business_id, transaction_type, payment_id, expense_payment_allocation_id,
                refund_id, supplier_payment_id, account_transfer_id, account_adjustment_id,
                owner_funding_transaction_id, amount, direction, status, idempotency_key, created_at
            ) VALUES (?, ?, 'PAYMENT', ?, NULL, NULL, NULL, NULL, NULL, NULL, 47000, 'IN', 'POSTED', ?, ?)
            """.trimIndent(),
            arrayOf<Any?>("ft-$confirmedPayId", bizId, confirmedPayId, "idem-ft-$confirmedPayId", now)
        )
        sqlite.execSQL(
            """
            INSERT INTO account_transactions (
                id, business_id, financial_transaction_id, financial_account_id,
                direction, amount, balance_after, created_at
            ) VALUES (?, ?, ?, ?, 'IN', 47000, NULL, ?)
            """.trimIndent(),
            arrayOf<Any?>("at-$confirmedPayId", bizId, "ft-$confirmedPayId", accId, now)
        )
        sqlite.execSQL(
            """
            UPDATE payments
            SET payment_status = 'CONFIRMED', confirmed_by_user_id = ?, confirmed_at = ?
            WHERE id = ?
            """.trimIndent(),
            arrayOf<Any?>(ownerId, now, confirmedPayId)
        )
        sqlite.execSQL(
            """
            INSERT INTO payments (
                id, business_id, payment_number, idempotency_key, payload_hash,
                settlement_id, payer_customer_id, payment_method_id, financial_account_id,
                payer_name, payer_type, received_amount, change_amount, net_received_amount,
                payment_status, reference_number, confirmed_by_user_id, confirmed_at,
                received_by_user_id, received_at, notes
            ) VALUES (?, ?, 'PAY-WAIT-001', ?, ?, ?, ?, ?, ?, 'Budi Awal', 'CUSTOMER', 20000, 0, 20000, 'PENDING', 'REF-2', NULL, NULL, ?, ?, NULL)
            """.trimIndent(),
            arrayOf<Any?>(pendingPayId, bizId, "idem-$pendingPayId", validSha, stlId, custId, pmId, accId, ownerId, now)
        )

        val sessionStore = ProcessAuthSessionStore()
        val fx = SeededReceiptFixture(
            bizId = bizId,
            ownerId = ownerId,
            ownerDevId = ownerDevId,
            ownerSessId = ownerSessId,
            empId = empId,
            empDevId = empDevId,
            empSessId = empSessId,
            otherBizId = otherBizId,
            otherOwnerId = otherOwnerId,
            otherDevId = otherDevId,
            otherSessId = otherSessId,
            orderId = orderId,
            confirmedPayId = confirmedPayId,
            pendingPayId = pendingPayId,
            activeAttachmentId = activeAttId,
            archivedAttachmentId = archivedAttId,
            sessionStore = sessionStore,
            clock = clock
        )
        fx.switchToOwner()
        return fx
    }

    private fun isIgnoredRoomNoise(upperSql: String): Boolean {
        return upperSql.contains("ROOM_TABLE_MODIFICATION_LOG") || upperSql == "BEGIN IMMEDIATE"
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
