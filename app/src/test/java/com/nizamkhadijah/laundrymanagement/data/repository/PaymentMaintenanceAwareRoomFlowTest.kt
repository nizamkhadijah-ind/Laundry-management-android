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
import com.nizamkhadijah.laundrymanagement.data.repository.PaymentTestFixture.seedBusiness
import com.nizamkhadijah.laundrymanagement.data.repository.PaymentTestFixture.seedFinancialAccount
import com.nizamkhadijah.laundrymanagement.data.repository.PaymentTestFixture.seedPaymentMethod
import com.nizamkhadijah.laundrymanagement.data.repository.PaymentTestFixture.seedSession
import com.nizamkhadijah.laundrymanagement.data.repository.PaymentTestFixture.seedStandardPaymentTenant
import com.nizamkhadijah.laundrymanagement.data.repository.PaymentTestFixture.seedUser
import com.nizamkhadijah.laundrymanagement.domain.model.UserRole
import com.nizamkhadijah.laundrymanagement.domain.model.UserStatus
import com.nizamkhadijah.laundrymanagement.domain.numbering.DocumentNumberSequenceAllocator
import com.nizamkhadijah.laundrymanagement.domain.payment.FinancialAccountSummary
import com.nizamkhadijah.laundrymanagement.domain.payment.PaymentAuthFailureReason
import com.nizamkhadijah.laundrymanagement.domain.payment.PaymentMethodSummary
import com.nizamkhadijah.laundrymanagement.domain.payment.PaymentReadResult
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
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class PaymentMaintenanceAwareRoomFlowTest {

    private lateinit var context: Context
    private lateinit var coordinator: DatabaseOperationCoordinator
    private lateinit var sessionStore: ProcessAuthSessionStore
    private lateinit var db: AppDatabase
    private lateinit var repo: PaymentRepositoryImpl

    private val captureSql = AtomicBoolean(false)
    private val pauseNextPaymentMethodSelectQuery = AtomicBoolean(false)
    private val selectQueryEntered = CountDownLatch(1)
    private val allowSelectQueryFinish = CountDownLatch(1)
    private val recordedPaymentSelects = Collections.synchronizedList(mutableListOf<SqlObservation>())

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
        repo = PaymentRepositoryImpl(
            database = db,
            sessionStore = sessionStore,
            documentNumberSequenceAllocator = DocumentNumberSequenceAllocator(db),
            databaseOperationCoordinator = coordinator,
            ioDispatcher = Dispatchers.IO,
            utcTimeProvider = { PaymentTestFixture.DEFAULT_TIME_MS + 10_000L }
        )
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
        if (isPaymentFlowObservedSelect(upper)) {
            if (captureSql.get()) {
                recordedPaymentSelects.add(
                    SqlObservation(
                        sql = upper,
                        activeLeases = coordinator.activeOperationCount,
                        phase = coordinator.maintenanceState.value.phase
                    )
                )
            }
            if (upper.contains("FROM PAYMENT_METHODS") &&
                pauseNextPaymentMethodSelectQuery.compareAndSet(true, false)
            ) {
                selectQueryEntered.countDown()
                check(allowSelectQueryFinish.await(5, TimeUnit.SECONDS)) {
                    "Timed out waiting for payment SQL query gate"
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
    fun `1_2_and_3_both_payment_flows_emit_initial_data_empty_behavior_and_requery_under_active_lease`() = runBlocking {
        withTimeout(15_000L) {
            val emptyBizId = "biz-empty-${UUID.randomUUID()}"
            val emptyOwnerId = "usr-empty-${UUID.randomUUID()}"
            val emptySessId = "sess-empty-${UUID.randomUUID()}"
            seedBusiness(db, emptyBizId)
            seedUser(db, emptyOwnerId, emptyBizId, UserRole.OWNER, UserStatus.ACTIVE)
            seedSession(db, emptySessId, emptyBizId, emptyOwnerId)
            sessionStore.markAuthenticated(emptyBizId, emptyOwnerId, UserRole.OWNER, emptySessId)

            val emptyMethods = repo.observeActivePaymentMethods().first()
            assertTrue(emptyMethods is PaymentReadResult.Success && emptyMethods.data.isEmpty())
            val emptyAccounts = repo.observeActivePaymentAccounts().first()
            assertTrue(emptyAccounts is PaymentReadResult.Success && emptyAccounts.data.isEmpty())
            assertEquals(0, coordinator.activeOperationCount)
            assertEquals(0, sessionStore.activeMutationLeaseCount())

            val t = seedStandardPaymentTenant(db, suffix = "flow-init")
            // Seed INACTIVE rows that must always be excluded
            seedFinancialAccount(
                db = db,
                accountId = "acc-inactive-${t.businessId}",
                businessId = t.businessId,
                accountCode = "ACC_INACTIVE",
                accountName = "Rekening Nonaktif",
                accountType = "BANK",
                status = "INACTIVE"
            )
            seedPaymentMethod(
                db = db,
                methodId = "pm-inactive-${t.businessId}",
                businessId = t.businessId,
                methodCode = "OLD_METHOD",
                methodName = "Metode Nonaktif",
                methodType = "TRANSFER",
                requiresManualConfirmation = 1,
                defaultAccountId = t.bankAccountId,
                status = "INACTIVE"
            )
            sessionStore.markAuthenticated(t.businessId, t.cashierUserId, UserRole.EMPLOYEE, t.cashierSessionId)

            captureSql.set(true)
            recordedPaymentSelects.clear()

            val methodsEmissions = Collections.synchronizedList(mutableListOf<List<PaymentMethodSummary>>())
            val accountsEmissions = Collections.synchronizedList(mutableListOf<List<FinancialAccountSummary>>())

            val initialMethodsReady = CompletableDeferred<Unit>()
            val updatedMethodsReady = CompletableDeferred<Unit>()
            val initialAccountsReady = CompletableDeferred<Unit>()
            val updatedAccountsReady = CompletableDeferred<Unit>()

            val j1 = launch(Dispatchers.Default) {
                repo.observeActivePaymentMethods().collect { result ->
                    assertTrue("Expected Success, got $result", result is PaymentReadResult.Success)
                    val list = (result as PaymentReadResult.Success).data
                    methodsEmissions.add(list)
                    if (list.size == 3) initialMethodsReady.complete(Unit)
                    if (list.size == 4 && list.any { it.methodCode == "EWALLET_NEW" }) {
                        updatedMethodsReady.complete(Unit)
                    }
                }
            }
            val j2 = launch(Dispatchers.Default) {
                repo.observeActivePaymentAccounts().collect { result ->
                    assertTrue("Expected Success, got $result", result is PaymentReadResult.Success)
                    val list = (result as PaymentReadResult.Success).data
                    accountsEmissions.add(list)
                    if (list.size == 2) initialAccountsReady.complete(Unit)
                    if (list.size == 3 && list.any { it.accountCode == "OVO_MERCHANT" }) {
                        updatedAccountsReady.complete(Unit)
                    }
                }
            }

            initialMethodsReady.await()
            initialAccountsReady.await()
            assertEquals(2, coordinator.activeOperationCount)
            assertEquals(2, sessionStore.activeMutationLeaseCount())

            // Verify initial ordering & active-only filtering:
            // Payment methods: CASH first, then method_name ASC ("QRIS", "Transfer Bank")
            assertEquals(listOf("CASH", "QRIS", "TRANSFER"), methodsEmissions.first().map { it.methodCode })
            // Financial accounts: is_default DESC, then account_name ASC ("Kas Utama", "Bank BCA")
            assertEquals(listOf("CASH_MAIN", "BANK_BCA"), accountsEmissions.first().map { it.accountCode })

            // Trigger Room invalidation on both tables during IDLE
            db.runInTransaction {
                seedFinancialAccount(
                    db = db,
                    accountId = "acc-ovo-${t.businessId}",
                    businessId = t.businessId,
                    accountCode = "OVO_MERCHANT",
                    accountName = "Dompet OVO",
                    accountType = "EWALLET"
                )
                seedPaymentMethod(
                    db = db,
                    methodId = "pm-ewallet-${t.businessId}",
                    businessId = t.businessId,
                    methodCode = "EWALLET_NEW",
                    methodName = "E-Wallet Baru",
                    methodType = "EWALLET",
                    requiresManualConfirmation = 1,
                    defaultAccountId = "acc-ovo-${t.businessId}"
                )
            }

            updatedMethodsReady.await()
            updatedAccountsReady.await()
            captureSql.set(false)

            assertEquals(listOf("CASH", "EWALLET_NEW", "QRIS", "TRANSFER"), methodsEmissions.last().map { it.methodCode })
            assertEquals(listOf("CASH_MAIN", "BANK_BCA", "OVO_MERCHANT"), accountsEmissions.last().map { it.accountCode })

            assertTrue(
                "Expected SQL queries for both payment_methods and financial_accounts: $recordedPaymentSelects",
                recordedPaymentSelects.any { it.sql.contains("FROM PAYMENT_METHODS") } &&
                    recordedPaymentSelects.any { it.sql.contains("FROM FINANCIAL_ACCOUNTS") }
            )
            assertTrue(
                "Every Room Flow query/re-query must hold active coordinator lease during IDLE: $recordedPaymentSelects",
                recordedPaymentSelects.all { it.activeLeases >= 1 && it.phase == DatabaseMaintenancePhase.IDLE }
            )

            j1.cancel()
            j2.cancel()
            j1.join()
            j2.join()
            assertEquals(0, coordinator.activeOperationCount)
            assertEquals(0, sessionStore.activeMutationLeaseCount())
        }
    }

    @Test
    fun `4_5_and_6_maintenance_waits_for_active_query_suppresses_queries_during_maintenance_and_resubscribes_after`() = runBlocking {
        withTimeout(15_000L) {
            val t = seedStandardPaymentTenant(db, suffix = "maint")
            sessionStore.markAuthenticated(t.businessId, t.ownerId, UserRole.OWNER, t.ownerSessionId)

            val methodCodesEmissions = Collections.synchronizedList(mutableListOf<List<String>>())
            val accountCodesEmissions = Collections.synchronizedList(mutableListOf<List<String>>())

            val initialReady = CountDownLatch(2)
            val afterMaintReady = CountDownLatch(2)

            val j1 = launch(Dispatchers.Default) {
                repo.observeActivePaymentMethods().collect { result ->
                    assertTrue("Expected Success, got $result", result is PaymentReadResult.Success)
                    val codes = (result as PaymentReadResult.Success).data.map { it.methodCode }
                    methodCodesEmissions.add(codes)
                    if (codes.size == 3) initialReady.countDown()
                    if (codes.contains("POST_MAINT_METHOD")) afterMaintReady.countDown()
                }
            }
            val j2 = launch(Dispatchers.Default) {
                repo.observeActivePaymentAccounts().collect { result ->
                    assertTrue("Expected Success, got $result", result is PaymentReadResult.Success)
                    val codes = (result as PaymentReadResult.Success).data.map { it.accountCode }
                    accountCodesEmissions.add(codes)
                    if (codes.size == 2) initialReady.countDown()
                    if (codes.contains("POST_MAINT_ACC")) afterMaintReady.countDown()
                }
            }

            assertTrue(initialReady.await(5, TimeUnit.SECONDS))
            assertEquals(2, coordinator.activeOperationCount)

            // Arm the SQL pause gate and mutate payment_methods inside a Room transaction so Room
            // InvalidationTracker triggers a Flow re-query that pauses mid-SQL.
            pauseNextPaymentMethodSelectQuery.set(true)
            db.runInTransaction {
                seedPaymentMethod(
                    db = db,
                    methodId = "pm-stale-drain-${t.businessId}",
                    businessId = t.businessId,
                    methodCode = "STALE_DURING_DRAIN",
                    methodName = "Stale Drain",
                    methodType = "EWALLET",
                    requiresManualConfirmation = 1,
                    defaultAccountId = t.bankAccountId
                )
            }
            assertTrue(selectQueryEntered.await(5, TimeUnit.SECONDS))

            // Request maintenance while Room SELECT query is in-flight!
            val maintEntered = CompletableDeferred<Unit>()
            val releaseMaint = CompletableDeferred<Unit>()
            val selectsDuringMaintenance = AtomicInteger(0)
            val maintJob = launch(start = CoroutineStart.UNDISPATCHED) {
                coordinator.withMaintenance(timeoutMillis = 5_000L) {
                    assertEquals(0, coordinator.activeOperationCount)
                    assertEquals(DatabaseMaintenancePhase.MAINTENANCE_ACTIVE, coordinator.maintenanceState.value.phase)
                    captureSql.set(true)
                    recordedPaymentSelects.clear()
                    maintEntered.complete(Unit)
                    releaseMaint.await()
                    selectsDuringMaintenance.set(recordedPaymentSelects.size)
                    captureSql.set(false)
                }
            }

            // Coordinator MUST stay in DRAINING while in-flight SELECT is still blocked!
            delay(60)
            assertEquals(DatabaseMaintenancePhase.DRAINING, coordinator.maintenanceState.value.phase)
            assertFalse(maintEntered.isCompleted)

            // Unblock SQL query -> stale query unwinds without emitting -> maintenance becomes MAINTENANCE_ACTIVE.
            allowSelectQueryFinish.countDown()
            maintEntered.await()

            // Start a third collector during MAINTENANCE_ACTIVE -> must NOT query SQLite until IDLE.
            val deferredFlowDuringMaint = CompletableDeferred<List<String>>()
            val j3 = launch(Dispatchers.Default) {
                val res = repo.observeActivePaymentAccounts().first()
                assertTrue(res is PaymentReadResult.Success)
                deferredFlowDuringMaint.complete((res as PaymentReadResult.Success).data.map { it.accountCode })
            }

            // Mutate both tables inside Room transaction during MAINTENANCE_ACTIVE (zero Room Flow queries may execute!).
            db.runInTransaction {
                seedFinancialAccount(
                    db = db,
                    accountId = "acc-post-maint-${t.businessId}",
                    businessId = t.businessId,
                    accountCode = "POST_MAINT_ACC",
                    accountName = "Akun Pasca Maintenance",
                    accountType = "EWALLET"
                )
                seedPaymentMethod(
                    db = db,
                    methodId = "pm-post-maint-${t.businessId}",
                    businessId = t.businessId,
                    methodCode = "POST_MAINT_METHOD",
                    methodName = "Metode Pasca Maintenance",
                    methodType = "EWALLET",
                    requiresManualConfirmation = 1,
                    defaultAccountId = "acc-post-maint-${t.businessId}"
                )
            }

            delay(60)
            assertFalse(deferredFlowDuringMaint.isCompleted)
            releaseMaint.complete(Unit)
            maintJob.join()
            assertEquals(0, selectsDuringMaintenance.get())

            // After maintenance finishes, Flows automatically re-subscribe and receive post-maintenance state.
            assertTrue(afterMaintReady.await(5, TimeUnit.SECONDS))
            val deferredResult = deferredFlowDuringMaint.await()
            assertTrue(deferredResult.contains("POST_MAINT_ACC"))
            j3.join()

            assertFalse(
                "Stale in-flight result must not be emitted downstream after drain started: $methodCodesEmissions",
                methodCodesEmissions.any { it.contains("STALE_DURING_DRAIN") && !it.contains("POST_MAINT_METHOD") }
            )
            assertTrue(methodCodesEmissions.last().contains("POST_MAINT_METHOD"))
            assertTrue(accountCodesEmissions.last().contains("POST_MAINT_ACC"))

            j1.cancel()
            j2.cancel()
            j1.join()
            j2.join()
            assertEquals(0, coordinator.activeOperationCount)
            assertEquals(0, sessionStore.activeMutationLeaseCount())
        }
    }

    @Test
    fun `7_tenant_isolation_holds_across_mutations_and_maintenance`() = runBlocking {
        withTimeout(15_000L) {
            val tenantA = seedStandardPaymentTenant(db, suffix = "tenant-a")
            val tenantB = seedStandardPaymentTenant(db, suffix = "tenant-b")
            sessionStore.markAuthenticated(
                tenantA.businessId,
                tenantA.cashierUserId,
                UserRole.EMPLOYEE,
                tenantA.cashierSessionId
            )

            val tenantAMethods = Collections.synchronizedList(mutableListOf<List<PaymentMethodSummary>>())
            val tenantAAccounts = Collections.synchronizedList(mutableListOf<List<FinancialAccountSummary>>())
            val initialReady = CountDownLatch(2)

            val j1 = launch(Dispatchers.Default) {
                repo.observeActivePaymentMethods().collect { res ->
                    assertTrue(res is PaymentReadResult.Success)
                    tenantAMethods.add((res as PaymentReadResult.Success).data)
                    initialReady.countDown()
                }
            }
            val j2 = launch(Dispatchers.Default) {
                repo.observeActivePaymentAccounts().collect { res ->
                    assertTrue(res is PaymentReadResult.Success)
                    tenantAAccounts.add((res as PaymentReadResult.Success).data)
                    initialReady.countDown()
                }
            }

            assertTrue(initialReady.await(5, TimeUnit.SECONDS))

            // Cross-tenant requestedBusinessId must be rejected immediately with TENANT_MISMATCH
            val crossMethods = repo.observeActivePaymentMethods(requestedBusinessId = tenantB.businessId).first()
            assertTrue(crossMethods is PaymentReadResult.AuthorizationFailure)
            assertEquals(
                PaymentAuthFailureReason.TENANT_MISMATCH,
                (crossMethods as PaymentReadResult.AuthorizationFailure).reason
            )
            val crossAccounts = repo.observeActivePaymentAccounts(requestedBusinessId = tenantB.businessId).first()
            assertTrue(crossAccounts is PaymentReadResult.AuthorizationFailure)
            assertEquals(
                PaymentAuthFailureReason.TENANT_MISMATCH,
                (crossAccounts as PaymentReadResult.AuthorizationFailure).reason
            )

            // Mutate Tenant B exclusively during maintenance -> Tenant A flows resubscribe without Tenant B leakage
            coordinator.withMaintenance(timeoutMillis = 5_000L) {
                db.runInTransaction {
                    seedFinancialAccount(
                        db = db,
                        accountId = "acc-b-secret-${tenantB.businessId}",
                        businessId = tenantB.businessId,
                        accountCode = "TENANT_B_SECRET_ACC",
                        accountName = "Rahasia Tenant B",
                        accountType = "BANK"
                    )
                    seedPaymentMethod(
                        db = db,
                        methodId = "pm-b-secret-${tenantB.businessId}",
                        businessId = tenantB.businessId,
                        methodCode = "TENANT_B_SECRET_PM",
                        methodName = "Metode Rahasia Tenant B",
                        methodType = "TRANSFER",
                        requiresManualConfirmation = 1,
                        defaultAccountId = "acc-b-secret-${tenantB.businessId}"
                    )
                }
            }

            delay(150)
            assertTrue(tenantAMethods.isNotEmpty())
            assertTrue(tenantAAccounts.isNotEmpty())
            assertTrue(
                tenantAMethods.flatten().all { it.businessId == tenantA.businessId } &&
                    tenantAMethods.flatten().none { it.methodCode == "TENANT_B_SECRET_PM" }
            )
            assertTrue(
                tenantAAccounts.flatten().all { it.businessId == tenantA.businessId } &&
                    tenantAAccounts.flatten().none { it.accountCode == "TENANT_B_SECRET_ACC" }
            )

            j1.cancel()
            j2.cancel()
            j1.join()
            j2.join()
            assertEquals(0, coordinator.activeOperationCount)
            assertEquals(0, sessionStore.activeMutationLeaseCount())
        }
    }

    @Test
    fun `8_and_9_cancellation_and_appContainer_concurrent_payment_flows_release_leases_without_deadlock`() = runBlocking {
        withTimeout(15_000L) {
            // Part A: Cancellation during active maintenance waiting releases coordinator & session leases cleanly.
            val t = seedStandardPaymentTenant(db, suffix = "cancel")
            sessionStore.markAuthenticated(t.businessId, t.ownerId, UserRole.OWNER, t.ownerSessionId)

            val maintEntered = CompletableDeferred<Unit>()
            val releaseMaint = CompletableDeferred<Unit>()
            val maintJob = launch(start = CoroutineStart.UNDISPATCHED) {
                coordinator.withMaintenance(timeoutMillis = 5_000L) {
                    maintEntered.complete(Unit)
                    releaseMaint.await()
                }
            }
            maintEntered.await()

            val waitingMethodsJob = launch(Dispatchers.Default) {
                repo.observeActivePaymentMethods().collect {}
            }
            val waitingAccountsJob = launch(Dispatchers.Default) {
                repo.observeActivePaymentAccounts().collect {}
            }
            delay(50)
            waitingMethodsJob.cancel()
            waitingAccountsJob.cancel()
            waitingMethodsJob.join()
            waitingAccountsJob.join()
            assertEquals(0, coordinator.activeOperationCount)
            assertEquals(0, sessionStore.activeMutationLeaseCount())

            releaseMaint.complete(Unit)
            maintJob.join()
            assertEquals(DatabaseMaintenancePhase.IDLE, coordinator.maintenanceState.value.phase)

            // Part A2: Upstream exception during Flow mapping emits DatabaseFailure and releases both leases.
            val failingRepo = PaymentRepositoryImpl(
                database = db,
                sessionStore = sessionStore,
                documentNumberSequenceAllocator = DocumentNumberSequenceAllocator(db),
                databaseOperationCoordinator = coordinator,
                ioDispatcher = Dispatchers.IO,
                observationCheckpointHook = PaymentObservationCheckpointHook {
                    throw IllegalStateException("injected-payment-flow-error")
                }
            )
            val failureResult = failingRepo.observeActivePaymentMethods().first()
            assertTrue("Expected DatabaseFailure, got $failureResult", failureResult is PaymentReadResult.DatabaseFailure)
            assertEquals(0, coordinator.activeOperationCount)
            assertEquals(0, sessionStore.activeMutationLeaseCount())

            // Part B: Concurrent collection on AppContainer singleton PaymentRepository + DatabaseOperationCoordinator
            val app = context as ZamiraWashApplication
            val container = app.appContainer
            val containerDb = container.database
            val containerSessionStore = container.processAuthSessionStore
            val containerCoordinator = container.databaseOperationCoordinator
            val suffix = UUID.randomUUID().toString().take(8)
            val appTenant = seedStandardPaymentTenant(containerDb, suffix = "app-$suffix")
            containerSessionStore.markAuthenticated(
                appTenant.businessId,
                appTenant.cashierUserId,
                UserRole.EMPLOYEE,
                appTenant.cashierSessionId
            )

            val initialMethodsCounter = AtomicInteger(0)
            val initialAccountsCounter = AtomicInteger(0)
            val allInitialReady = CompletableDeferred<Unit>()

            val jobs = listOf(
                launch(Dispatchers.IO) {
                    container.paymentRepository.observeActivePaymentMethods().collect { res ->
                        if (res is PaymentReadResult.Success &&
                            initialMethodsCounter.incrementAndGet() >= 3 &&
                            initialAccountsCounter.get() >= 3
                        ) {
                            allInitialReady.complete(Unit)
                        }
                    }
                },
                launch(Dispatchers.IO) {
                    container.paymentRepository.observeActivePaymentMethods().collect { res ->
                        if (res is PaymentReadResult.Success &&
                            initialMethodsCounter.incrementAndGet() >= 3 &&
                            initialAccountsCounter.get() >= 3
                        ) {
                            allInitialReady.complete(Unit)
                        }
                    }
                },
                launch(Dispatchers.IO) {
                    container.paymentRepository.observeActivePaymentMethods().collect { res ->
                        if (res is PaymentReadResult.Success &&
                            initialMethodsCounter.incrementAndGet() >= 3 &&
                            initialAccountsCounter.get() >= 3
                        ) {
                            allInitialReady.complete(Unit)
                        }
                    }
                },
                launch(Dispatchers.IO) {
                    container.paymentRepository.observeActivePaymentAccounts().collect { res ->
                        if (res is PaymentReadResult.Success &&
                            initialAccountsCounter.incrementAndGet() >= 3 &&
                            initialMethodsCounter.get() >= 3
                        ) {
                            allInitialReady.complete(Unit)
                        }
                    }
                },
                launch(Dispatchers.IO) {
                    container.paymentRepository.observeActivePaymentAccounts().collect { res ->
                        if (res is PaymentReadResult.Success &&
                            initialAccountsCounter.incrementAndGet() >= 3 &&
                            initialMethodsCounter.get() >= 3
                        ) {
                            allInitialReady.complete(Unit)
                        }
                    }
                },
                launch(Dispatchers.IO) {
                    container.paymentRepository.observeActivePaymentAccounts().collect { res ->
                        if (res is PaymentReadResult.Success &&
                            initialAccountsCounter.incrementAndGet() >= 3 &&
                            initialMethodsCounter.get() >= 3
                        ) {
                            allInitialReady.complete(Unit)
                        }
                    }
                }
            )

            allInitialReady.await()
            val methodsSnapshot = container.paymentRepository.observeActivePaymentMethods().first()
            val accountsSnapshot = container.paymentRepository.observeActivePaymentAccounts().first()
            assertTrue(methodsSnapshot is PaymentReadResult.Success && methodsSnapshot.data.size == 3)
            assertTrue(accountsSnapshot is PaymentReadResult.Success && accountsSnapshot.data.size == 2)

            repeat(3) {
                containerCoordinator.withMaintenance(timeoutMillis = 5_000L) {
                    assertEquals(0, containerCoordinator.activeOperationCount)
                    assertEquals(
                        DatabaseMaintenancePhase.MAINTENANCE_ACTIVE,
                        containerCoordinator.maintenanceState.value.phase
                    )
                }
            }

            jobs.forEach { it.cancel() }
            jobs.forEach { it.join() }
            containerSessionStore.clear()
            assertEquals(0, containerCoordinator.activeOperationCount)
            assertEquals(0, containerSessionStore.activeMutationLeaseCount())
            assertEquals(DatabaseMaintenancePhase.IDLE, containerCoordinator.maintenanceState.value.phase)
        }
    }

    private fun isPaymentFlowObservedSelect(upperSql: String): Boolean {
        if (!upperSql.startsWith("SELECT")) return false
        return upperSql.contains("FROM PAYMENT_METHODS") ||
            upperSql.contains("FROM FINANCIAL_ACCOUNTS")
    }
}
