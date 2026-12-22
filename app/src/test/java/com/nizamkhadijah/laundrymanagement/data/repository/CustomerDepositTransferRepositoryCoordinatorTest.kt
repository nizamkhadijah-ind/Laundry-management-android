package com.nizamkhadijah.laundrymanagement.data.repository

import android.content.Context
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.test.core.app.ApplicationProvider
import com.nizamkhadijah.laundrymanagement.ZamiraWashApplication
import com.nizamkhadijah.laundrymanagement.data.local.database.AppDatabase
import com.nizamkhadijah.laundrymanagement.data.local.database.DatabaseMaintenanceInProgressException
import com.nizamkhadijah.laundrymanagement.data.local.database.DatabaseMaintenancePhase
import com.nizamkhadijah.laundrymanagement.data.local.database.DatabaseOperationCoordinator
import com.nizamkhadijah.laundrymanagement.data.repository.DepositTransferTestFixture.DEFAULT_CREATED_AT
import com.nizamkhadijah.laundrymanagement.data.repository.DepositTransferTestFixture.deleteDbFiles
import com.nizamkhadijah.laundrymanagement.data.repository.DepositTransferTestFixture.isolatedDbName
import com.nizamkhadijah.laundrymanagement.data.repository.DepositTransferTestFixture.openFileBackedDb
import com.nizamkhadijah.laundrymanagement.data.repository.DepositTransferTestFixture.seedBusiness
import com.nizamkhadijah.laundrymanagement.data.repository.DepositTransferTestFixture.seedCustomer
import com.nizamkhadijah.laundrymanagement.data.repository.DepositTransferTestFixture.seedCustomerDeposit
import com.nizamkhadijah.laundrymanagement.data.repository.DepositTransferTestFixture.seedSession
import com.nizamkhadijah.laundrymanagement.data.repository.DepositTransferTestFixture.seedStandardTenant
import com.nizamkhadijah.laundrymanagement.data.repository.DepositTransferTestFixture.seedUser
import com.nizamkhadijah.laundrymanagement.domain.deposit.CreateCustomerDepositTransferRequest
import com.nizamkhadijah.laundrymanagement.domain.deposit.CreateCustomerDepositTransferResult
import com.nizamkhadijah.laundrymanagement.domain.deposit.CustomerDepositTransferAuthFailureReason
import com.nizamkhadijah.laundrymanagement.domain.deposit.CustomerDepositTransferTransactionFailureReason
import com.nizamkhadijah.laundrymanagement.domain.model.DocumentType
import com.nizamkhadijah.laundrymanagement.domain.model.UserRole
import com.nizamkhadijah.laundrymanagement.domain.numbering.DocumentNumberSequenceAllocator
import com.nizamkhadijah.laundrymanagement.domain.security.ProcessAuthSessionStore
import java.lang.reflect.InvocationTargetException
import java.util.Collections
import java.util.concurrent.CountDownLatch
import java.util.concurrent.Executor
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicInteger
import java.util.concurrent.atomic.AtomicLong
import kotlin.coroutines.CoroutineContext
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Runnable
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class CustomerDepositTransferRepositoryCoordinatorTest {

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
    fun `M6_01B_21_dtr_constructor_requires_explicit_databaseOperationCoordinator_without_default`() {
        val nonSyntheticConstructors = CustomerDepositTransferRepositoryImpl::class.java.declaredConstructors
            .filterNot { it.isSynthetic }
        assertEquals(
            "Expected 2 non-synthetic constructors (public + internal) on CustomerDepositTransferRepositoryImpl",
            2,
            nonSyntheticConstructors.size
        )
        assertTrue(
            "All constructors must require DatabaseOperationCoordinator",
            nonSyntheticConstructors.all { it.parameterTypes.contains(DatabaseOperationCoordinator::class.java) }
        )

        val syntheticBridges = CustomerDepositTransferRepositoryImpl::class.java.declaredConstructors
            .filter { it.isSynthetic }
        assertTrue("Expected synthetic \$default constructor bridges", syntheticBridges.isNotEmpty())

        val db = createInMemoryDb()
        try {
            val sessionStore = ProcessAuthSessionStore()
            val allocator = DocumentNumberSequenceAllocator(db)
            for (syntheticBridge in syntheticBridges) {
                val params = syntheticBridge.parameterTypes
                val coordinatorIndex = params.indexOf(DatabaseOperationCoordinator::class.java)
                assertTrue("Synthetic bridge must include DatabaseOperationCoordinator", coordinatorIndex >= 0)
                val args = arrayOfNulls<Any>(params.size)
                args[0] = db
                args[1] = sessionStore
                args[2] = allocator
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
        } finally {
            db.close()
        }
    }

    @Test
    fun `M6_01B_21_dtr_appContainer_injects_singleton_coordinator`() = runBlocking {
        withTimeout(15_000L) {
            val app = context as ZamiraWashApplication
            val container = app.appContainer
            container.processAuthSessionStore.markAuthenticated(
                businessId = "biz-singleton-dtr",
                userId = "owner-singleton-dtr",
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

                val repo = container.customerDepositTransferRepository
                assertThrowsMaintenanceInProgress { repo.getTransferById("biz-singleton-dtr", "trf-1") }
                assertThrowsMaintenanceInProgress {
                    repo.createTransferHeader(
                        CreateCustomerDepositTransferRequest(
                            businessId = "biz-singleton-dtr",
                            sourceDepositId = "dep-src",
                            destinationDepositId = "dep-dst",
                            amount = 10_000L,
                            reason = "Transfer",
                            idempotencyKey = "idem-dtr-1"
                        )
                    )
                }
                assertEquals(0, container.processAuthSessionStore.activeMutationLeaseCount())

                // Same singleton coordinator gates sibling repositories
                assertThrowsMaintenanceInProgress { container.paymentRepository.listActivePaymentMethods() }
                assertThrowsMaintenanceInProgress { container.orderHandoverRepository.getOrderHandoverSummary("ord-1") }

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
    fun `M6_01B_21_dtr_all_public_methods_run_sql_under_db_lease_and_reject_in_maintenance_active_and_draining`() = runBlocking {
        withTimeout(20_000L) {
            val coordinator = DatabaseOperationCoordinator(isMainThread = { false })
            val captureSql = AtomicBoolean(false)
            val observedLeaseCounts = Collections.synchronizedList(mutableListOf<Pair<String, Int>>())

            val db = createInMemoryDb { sqlQuery, _ ->
                if (captureSql.get() && isDtrRepoSql(sqlQuery)) {
                    observedLeaseCounts.add(sqlQuery to coordinator.activeOperationCount)
                }
            }
            try {
                val clock = AtomicLong(DEFAULT_CREATED_AT + 10_000L)
                val sessionStore = ProcessAuthSessionStore()
                val seed = seedStandardTenant(db)
                sessionStore.markAuthenticated(seed.businessId, seed.ownerId, UserRole.OWNER, seed.sessionId)

                val repo = CustomerDepositTransferRepositoryImpl(
                    database = db,
                    sessionStore = sessionStore,
                    documentNumberSequenceAllocator = DocumentNumberSequenceAllocator(db),
                    databaseOperationCoordinator = coordinator,
                    ioDispatcher = Dispatchers.IO,
                    utcTimeProvider = { clock.addAndGet(1_000L) }
                )

                fun assertAllSqlUnderLease(label: String) {
                    assertTrue("Expected SQL queries during $label", observedLeaseCounts.isNotEmpty())
                    assertTrue(
                        "All SQL in $label must run with activeOperationCount == 1, got $observedLeaseCounts",
                        observedLeaseCounts.all { it.second == 1 }
                    )
                    assertEquals("DB lease leaked after $label", 0, coordinator.activeOperationCount)
                    assertEquals("Session lease leaked after $label", 0, sessionStore.activeMutationLeaseCount())
                    observedLeaseCounts.clear()
                }

                captureSql.set(true)

                // 1. createTransferHeader
                val created = repo.createTransferHeader(
                    CreateCustomerDepositTransferRequest(
                        businessId = seed.businessId,
                        sourceDepositId = seed.sourceDepositId,
                        destinationDepositId = seed.destinationDepositId,
                        amount = 50_000L,
                        reason = "Pindah saldo",
                        idempotencyKey = "idem-dtr-cov-1"
                    )
                ) as CreateCustomerDepositTransferResult.Created
                assertAllSqlUnderLease("createTransferHeader")

                // 2. getTransferById
                val fetched = repo.getTransferById(seed.businessId, created.transfer.id)
                assertNotNull(fetched)
                assertAllSqlUnderLease("getTransferById")

                // Pure validation fails fast before DB lease with 0 SQL
                observedLeaseCounts.clear()
                assertTrue(
                    repo.createTransferHeader(
                        CreateCustomerDepositTransferRequest(
                            businessId = seed.businessId,
                            sourceDepositId = seed.sourceDepositId,
                            destinationDepositId = seed.sourceDepositId,
                            amount = 10_000L,
                            reason = "Same source and dest",
                            idempotencyKey = "idem-invalid"
                        )
                    ) is CreateCustomerDepositTransferResult.ValidationFailure
                )
                assertTrue(observedLeaseCounts.isEmpty())
                assertEquals(0, coordinator.activeOperationCount)

                suspend fun verifyAllMethodsRejectedWithZeroSql(phaseLabel: String) {
                    observedLeaseCounts.clear()
                    assertThrowsMaintenanceInProgress {
                        repo.createTransferHeader(
                            CreateCustomerDepositTransferRequest(
                                businessId = seed.businessId,
                                sourceDepositId = seed.sourceDepositId,
                                destinationDepositId = seed.destinationDepositId,
                                amount = 25_000L,
                                reason = "Maint reject",
                                idempotencyKey = "idem-maint-$phaseLabel"
                            )
                        )
                    }
                    assertThrowsMaintenanceInProgress {
                        repo.getTransferById(seed.businessId, created.transfer.id)
                    }
                    assertTrue(
                        "Expected 0 SQL queries during $phaseLabel, got $observedLeaseCounts",
                        observedLeaseCounts.isEmpty()
                    )
                    assertEquals(0, sessionStore.activeMutationLeaseCount())
                }

                // MAINTENANCE_ACTIVE
                val activeEntered = CompletableDeferred<Unit>()
                val releaseActive = CompletableDeferred<Unit>()
                val activeMaintJob = launch(start = CoroutineStart.UNDISPATCHED) {
                    coordinator.withMaintenance(timeoutMillis = 5_000L) {
                        activeEntered.complete(Unit)
                        releaseActive.await()
                    }
                }
                activeEntered.await()
                assertEquals(DatabaseMaintenancePhase.MAINTENANCE_ACTIVE, coordinator.maintenanceState.value.phase)
                verifyAllMethodsRejectedWithZeroSql("MAINTENANCE_ACTIVE")
                releaseActive.complete(Unit)
                activeMaintJob.join()

                // DRAINING
                val opEntered = CompletableDeferred<Unit>()
                val releaseOp = CompletableDeferred<Unit>()
                val externalOpJob = launch(Dispatchers.IO) {
                    coordinator.withDatabaseOperation {
                        opEntered.complete(Unit)
                        releaseOp.await()
                    }
                }
                opEntered.await()

                val drainingEntered = CompletableDeferred<Unit>()
                val drainingMaintJob = launch(Dispatchers.Default) {
                    coordinator.withMaintenance(timeoutMillis = 5_000L) {
                        drainingEntered.complete(Unit)
                    }
                }
                while (coordinator.maintenanceState.value.phase != DatabaseMaintenancePhase.DRAINING) {
                    delay(5L)
                }
                assertFalse(drainingEntered.isCompleted)
                verifyAllMethodsRejectedWithZeroSql("DRAINING")

                releaseOp.complete(Unit)
                externalOpJob.join()
                drainingMaintJob.join()
                assertEquals(DatabaseMaintenancePhase.IDLE, coordinator.maintenanceState.value.phase)
                assertEquals(0, coordinator.activeOperationCount)
            } finally {
                db.close()
            }
        }
    }

    @Test
    fun `M6_01B_21_dtr_maintenance_waits_for_active_op_and_concurrent_mutation_fails_fast`() = runBlocking {
        withTimeout(15_000L) {
            val coordinator = DatabaseOperationCoordinator(isMainThread = { false })
            val db = createInMemoryDb()
            try {
                val sessionStore = ProcessAuthSessionStore()
                val seed = seedStandardTenant(db)
                sessionStore.markAuthenticated(seed.businessId, seed.ownerId, UserRole.OWNER, seed.sessionId)

                val pauseLatch = CountDownLatch(1)
                val opInsideDbLeaseAndMutex = CompletableDeferred<Unit>()
                val pausedOnce = AtomicBoolean(false)

                val repo = CustomerDepositTransferRepositoryImpl(
                    database = db,
                    sessionStore = sessionStore,
                    documentNumberSequenceAllocator = DocumentNumberSequenceAllocator(db),
                    databaseOperationCoordinator = coordinator,
                    ioDispatcher = Dispatchers.IO,
                    utcTimeProvider = { DEFAULT_CREATED_AT + 10_000L },
                    failureInjectionHook = DepositTransferWriteFailureInjectionHook { cp ->
                        if (cp == DepositTransferWriteCheckpoint.BEFORE_VERIFIED_LEASE && pausedOnce.compareAndSet(false, true)) {
                            opInsideDbLeaseAndMutex.complete(Unit)
                            assertTrue(pauseLatch.await(10, TimeUnit.SECONDS))
                        }
                    }
                )

                val inFlight = async(Dispatchers.IO) {
                    repo.createTransferHeader(
                        CreateCustomerDepositTransferRequest(
                            businessId = seed.businessId,
                            sourceDepositId = seed.sourceDepositId,
                            destinationDepositId = seed.destinationDepositId,
                            amount = 30_000L,
                            reason = "Active op",
                            idempotencyKey = "idem-dtr-wait-1"
                        )
                    )
                }
                try {
                    opInsideDbLeaseAndMutex.await()
                    assertEquals(1, coordinator.activeOperationCount)

                    val maintEntered = CompletableDeferred<Unit>()
                    val maintJob = launch(Dispatchers.Default) {
                        coordinator.withMaintenance(timeoutMillis = 5_000L) {
                            maintEntered.complete(Unit)
                        }
                    }
                    while (coordinator.maintenanceState.value.phase != DatabaseMaintenancePhase.DRAINING) {
                        delay(5L)
                    }
                    assertFalse(maintEntered.isCompleted)

                    val concurrentAttempt = withTimeout(2_000L) {
                        runCatching {
                            repo.createTransferHeader(
                                CreateCustomerDepositTransferRequest(
                                    businessId = seed.businessId,
                                    sourceDepositId = seed.sourceDepositId,
                                    destinationDepositId = seed.destinationDepositId,
                                    amount = 15_000L,
                                    reason = "Concurrent reject",
                                    idempotencyKey = "idem-dtr-wait-2"
                                )
                            )
                        }.exceptionOrNull()
                    }
                    assertTrue(
                        "Expected DatabaseMaintenanceInProgressException without blocking on writeMutex, got $concurrentAttempt",
                        concurrentAttempt is DatabaseMaintenanceInProgressException
                    )
                    assertFalse(maintEntered.isCompleted)

                    pauseLatch.countDown()
                    assertTrue(inFlight.await() is CreateCustomerDepositTransferResult.Created)

                    maintJob.join()
                    assertTrue(maintEntered.isCompleted)
                    assertEquals(DatabaseMaintenancePhase.IDLE, coordinator.maintenanceState.value.phase)
                    assertEquals(0, coordinator.activeOperationCount)
                    assertEquals(0, sessionStore.activeMutationLeaseCount())
                } finally {
                    pauseLatch.countDown()
                }
            } finally {
                db.close()
            }
        }
    }

    @Test
    fun `M6_01B_21_dtr_cancellation_exception_and_closed_db_release_leases_and_writeMutex`() = runBlocking {
        withTimeout(15_000L) {
            val coordinator = DatabaseOperationCoordinator(isMainThread = { false })
            val db = createInMemoryDb()
            try {
                val sessionStore = ProcessAuthSessionStore()
                val seed = seedStandardTenant(db)
                sessionStore.markAuthenticated(seed.businessId, seed.ownerId, UserRole.OWNER, seed.sessionId)

                // 1. Pre-dispatch cancellation
                val queuedTasks = mutableListOf<Runnable>()
                val pausedDispatcher = object : CoroutineDispatcher() {
                    override fun dispatch(context: CoroutineContext, block: Runnable) {
                        queuedTasks.add(block)
                    }
                }
                val pausedRepo = CustomerDepositTransferRepositoryImpl(
                    database = db,
                    sessionStore = sessionStore,
                    documentNumberSequenceAllocator = DocumentNumberSequenceAllocator(db),
                    databaseOperationCoordinator = coordinator,
                    ioDispatcher = pausedDispatcher,
                    utcTimeProvider = { DEFAULT_CREATED_AT + 10_000L }
                )
                val cancelledPre = async(start = CoroutineStart.UNDISPATCHED) {
                    runCatching {
                        pausedRepo.createTransferHeader(
                            CreateCustomerDepositTransferRequest(
                                businessId = seed.businessId,
                                sourceDepositId = seed.sourceDepositId,
                                destinationDepositId = seed.destinationDepositId,
                                amount = 10_000L,
                                reason = "Pre cancel",
                                idempotencyKey = "idem-dtr-pre"
                            )
                        )
                    }
                }
                assertEquals(1, sessionStore.activeMutationLeaseCount())
                assertEquals(0, coordinator.activeOperationCount)
                cancelledPre.cancel()
                queuedTasks.forEach { it.run() }
                assertTrue(runCatching { cancelledPre.await() }.exceptionOrNull() is CancellationException)
                assertEquals(0, sessionStore.activeMutationLeaseCount())
                assertEquals(0, coordinator.activeOperationCount)

                // 2. In-flight CancellationException + RuntimeException + Closed DB
                val mode = AtomicInteger(0) // 1 = cancel, 2 = runtime exception, 0 = normal
                val enteredWrite = CompletableDeferred<Unit>()
                val releaseBlocked = CompletableDeferred<Unit>()
                val repo = CustomerDepositTransferRepositoryImpl(
                    database = db,
                    sessionStore = sessionStore,
                    documentNumberSequenceAllocator = DocumentNumberSequenceAllocator(db),
                    databaseOperationCoordinator = coordinator,
                    ioDispatcher = Dispatchers.IO,
                    utcTimeProvider = { DEFAULT_CREATED_AT + 10_000L },
                    failureInjectionHook = DepositTransferWriteFailureInjectionHook { cp ->
                        if (cp == DepositTransferWriteCheckpoint.AFTER_TRANSFER_INSERT) {
                            when (mode.get()) {
                                1 -> {
                                    enteredWrite.complete(Unit)
                                    while (!releaseBlocked.isCompleted) {
                                        Thread.sleep(10L)
                                    }
                                    throw CancellationException("In-flight DTR cancellation")
                                }
                                2 -> throw IllegalStateException("Injected DTR crash")
                            }
                        }
                    }
                )

                mode.set(1)
                val inFlight = async(Dispatchers.IO) {
                    repo.createTransferHeader(
                        CreateCustomerDepositTransferRequest(
                            businessId = seed.businessId,
                            sourceDepositId = seed.sourceDepositId,
                            destinationDepositId = seed.destinationDepositId,
                            amount = 20_000L,
                            reason = "In-flight cancel",
                            idempotencyKey = "idem-dtr-inflight"
                        )
                    )
                }
                enteredWrite.await()
                assertEquals(1, coordinator.activeOperationCount)

                val maintDone = CompletableDeferred<Unit>()
                val maintJob = launch(Dispatchers.Default) {
                    coordinator.withMaintenance(timeoutMillis = 5_000L) {
                        maintDone.complete(Unit)
                    }
                }
                while (coordinator.maintenanceState.value.phase != DatabaseMaintenancePhase.DRAINING) {
                    delay(5L)
                }
                inFlight.cancel()
                releaseBlocked.complete(Unit)
                assertTrue(runCatching { inFlight.await() }.exceptionOrNull() is CancellationException)

                maintJob.join()
                assertTrue(maintDone.isCompleted)
                assertEquals(0, coordinator.activeOperationCount)
                assertEquals(0, sessionStore.activeMutationLeaseCount())
                assertEquals(0, db.customerDepositTransferDao().countByBusinessSync(seed.businessId))

                // 3. RuntimeException mid-tx rolls back G3 + D17 and releases writeMutex
                mode.set(2)
                val failRes = repo.createTransferHeader(
                    CreateCustomerDepositTransferRequest(
                        businessId = seed.businessId,
                        sourceDepositId = seed.sourceDepositId,
                        destinationDepositId = seed.destinationDepositId,
                        amount = 25_000L,
                        reason = "Mid-tx crash",
                        idempotencyKey = "idem-dtr-crash"
                    )
                )
                assertTrue(failRes is CreateCustomerDepositTransferResult.TransactionFailure)
                assertEquals(0, coordinator.activeOperationCount)
                assertEquals(0, sessionStore.activeMutationLeaseCount())
                assertEquals(0, db.customerDepositTransferDao().countByBusinessSync(seed.businessId))
                assertNull(db.documentNumberSequenceDao().getByKeySync(seed.businessId, DocumentType.DEPOSIT_TRANSFER.name, ""))

                // Subsequent write proves writeMutex is clean and sequence still starts at DTR-000001
                mode.set(0)
                val recover = withTimeout(2_000L) {
                    repo.createTransferHeader(
                        CreateCustomerDepositTransferRequest(
                            businessId = seed.businessId,
                            sourceDepositId = seed.sourceDepositId,
                            destinationDepositId = seed.destinationDepositId,
                            amount = 25_000L,
                            reason = "Recovered",
                            idempotencyKey = "idem-dtr-recover"
                        )
                    )
                } as CreateCustomerDepositTransferResult.Created
                assertEquals("DTR-000001", recover.transfer.transferNumber)
                assertEquals(0, coordinator.activeOperationCount)
                assertEquals(0, sessionStore.activeMutationLeaseCount())

                // 4. Closed AppDatabase cleans up all leases
                db.close()
                val closedWrite = repo.createTransferHeader(
                    CreateCustomerDepositTransferRequest(
                        businessId = seed.businessId,
                        sourceDepositId = seed.sourceDepositId,
                        destinationDepositId = seed.destinationDepositId,
                        amount = 10_000L,
                        reason = "Closed",
                        idempotencyKey = "idem-dtr-closed"
                    )
                )
                assertTrue(closedWrite is CreateCustomerDepositTransferResult.TransactionFailure)
                assertEquals(0, coordinator.activeOperationCount)
                assertEquals(0, sessionStore.activeMutationLeaseCount())
            } finally {
                if (db.isOpen) db.close()
            }
        }
    }

    @Test
    fun `M6_01B_21_dtr_business_invariants_duplicate_prevention_and_tenant_isolation`() = runBlocking {
        withTimeout(15_000L) {
            val dbName = isolatedDbName("m6_dtr_inv")
            try {
                val db = openFileBackedDb(context, dbName)
                try {
                    val coordinator = DatabaseOperationCoordinator(isMainThread = { false })
                    val sessionStore = ProcessAuthSessionStore()
                    val seed = seedStandardTenant(db)

                    // Seed Tenant B + Employee in Tenant A
                    seedBusiness(db, "biz-b-dtr")
                    seedUser(db, "owner-b-dtr", "biz-b-dtr", UserRole.OWNER)
                    seedSession(db, "sess-b-dtr", "biz-b-dtr", "owner-b-dtr")
                    seedCustomer(db, "cust-b-dtr", "biz-b-dtr", "Pelanggan B")
                    seedCustomerDeposit(db, "dep-b-dtr", "biz-b-dtr", "cust-b-dtr", "DEP-B")
                    seedUser(db, "emp-a-dtr", seed.businessId, UserRole.EMPLOYEE)
                    seedSession(db, "sess-emp-a-dtr", seed.businessId, "emp-a-dtr")

                    val repo = CustomerDepositTransferRepositoryImpl(
                        database = db,
                        sessionStore = sessionStore,
                        documentNumberSequenceAllocator = DocumentNumberSequenceAllocator(db),
                        databaseOperationCoordinator = coordinator,
                        ioDispatcher = Dispatchers.IO,
                        utcTimeProvider = { DEFAULT_CREATED_AT + 10_000L }
                    )

                    // Employee rejected (OWNER only)
                    sessionStore.markAuthenticated(seed.businessId, "emp-a-dtr", UserRole.EMPLOYEE, "sess-emp-a-dtr")
                    val empDenied = repo.createTransferHeader(
                        CreateCustomerDepositTransferRequest(
                            businessId = seed.businessId,
                            sourceDepositId = seed.sourceDepositId,
                            destinationDepositId = seed.destinationDepositId,
                            amount = 10_000L,
                            reason = "Kasir",
                            idempotencyKey = "idem-emp"
                        )
                    )
                    assertEquals(
                        CustomerDepositTransferAuthFailureReason.OWNER_ROLE_REQUIRED,
                        (empDenied as CreateCustomerDepositTransferResult.AuthorizationFailure).reason
                    )

                    // Cross-tenant destination rejected
                    sessionStore.markAuthenticated(seed.businessId, seed.ownerId, UserRole.OWNER, seed.sessionId)
                    val crossTenant = repo.createTransferHeader(
                        CreateCustomerDepositTransferRequest(
                            businessId = seed.businessId,
                            sourceDepositId = seed.sourceDepositId,
                            destinationDepositId = "dep-b-dtr",
                            amount = 10_000L,
                            reason = "Cross tenant",
                            idempotencyKey = "idem-cross"
                        )
                    )
                    assertTrue(crossTenant is CreateCustomerDepositTransferResult.DepositNotFound)

                    // Inactive destination rejected
                    seedCustomer(db, "cust-inact-dtr", seed.businessId, "Pelanggan Nonaktif")
                    seedCustomerDeposit(
                        db = db,
                        depositId = "dep-inactive-dtr",
                        businessId = seed.businessId,
                        customerId = "cust-inact-dtr",
                        depositNumber = "DEP-INACT",
                        status = "CLOSED"
                    )
                    val inactiveDest = repo.createTransferHeader(
                        CreateCustomerDepositTransferRequest(
                            businessId = seed.businessId,
                            sourceDepositId = seed.sourceDepositId,
                            destinationDepositId = "dep-inactive-dtr",
                            amount = 10_000L,
                            reason = "Inactive dest",
                            idempotencyKey = "idem-inactive"
                        )
                    )
                    assertTrue(inactiveDest is CreateCustomerDepositTransferResult.DepositInactive)

                    // Concurrent duplicate idempotency keys -> 1 Created + N-1 IdempotentReplay
                    val sharedReq = CreateCustomerDepositTransferRequest(
                        businessId = seed.businessId,
                        sourceDepositId = seed.sourceDepositId,
                        destinationDepositId = seed.destinationDepositId,
                        amount = 75_000L,
                        reason = "Concurrent shared key",
                        idempotencyKey = "idem-dtr-shared"
                    )
                    val gate = CountDownLatch(1)
                    val ready = CountDownLatch(4)
                    val results = (1..4).map {
                        async(Dispatchers.IO) {
                            ready.countDown()
                            assertTrue(gate.await(5, TimeUnit.SECONDS))
                            repo.createTransferHeader(sharedReq)
                        }
                    }
                    assertTrue(ready.await(5, TimeUnit.SECONDS))
                    gate.countDown()
                    val resolved = results.awaitAll()
                    assertEquals(1, resolved.count { it is CreateCustomerDepositTransferResult.Created })
                    assertEquals(3, resolved.count { it is CreateCustomerDepositTransferResult.IdempotentReplay })
                    assertEquals(1, db.customerDepositTransferDao().countByBusinessSync(seed.businessId))

                    // Different payload with same key -> IdempotencyConflict
                    val conflict = repo.createTransferHeader(sharedReq.copy(amount = 80_000L))
                    assertTrue(conflict is CreateCustomerDepositTransferResult.IdempotencyConflict)

                    // Tenant B cannot read Tenant A transfer
                    val createdId = (resolved.first { it is CreateCustomerDepositTransferResult.Created }
                        as CreateCustomerDepositTransferResult.Created).transfer.id
                    sessionStore.markAuthenticated("biz-b-dtr", "owner-b-dtr", UserRole.OWNER, "sess-b-dtr")
                    assertNull(repo.getTransferById(seed.businessId, createdId))
                    assertEquals(0, coordinator.activeOperationCount)
                    assertEquals(0, sessionStore.activeMutationLeaseCount())
                } finally {
                    db.close()
                }
            } finally {
                deleteDbFiles(context, dbName)
            }
        }
    }

    private fun createInMemoryDb(queryCallback: RoomDatabase.QueryCallback? = null): AppDatabase {
        val builder = Room.inMemoryDatabaseBuilder(context, AppDatabase::class.java)
            .addCallback(AppDatabase.constraintCallback)
            .allowMainThreadQueries()
        if (queryCallback != null) {
            builder.setQueryCallback(queryCallback, Executor { it.run() })
        }
        return builder.build()
    }

    private suspend fun assertThrowsMaintenanceInProgress(block: suspend () -> Unit) {
        try {
            block()
            fail("Expected DatabaseMaintenanceInProgressException")
        } catch (_: DatabaseMaintenanceInProgressException) {
            // Expected
        }
    }

    private fun isDtrRepoSql(sql: String): Boolean {
        val normalized = sql.trim().uppercase()
        if (normalized.startsWith("PRAGMA") || normalized.startsWith("BEGIN") ||
            normalized == "COMMIT" || normalized == "END" || normalized == "ROLLBACK"
        ) {
            return false
        }
        val lower = sql.lowercase()
        return lower.contains("customer_deposit") ||
            lower.contains("document_number_sequences") ||
            lower.contains("businesses") ||
            lower.contains("users") ||
            lower.contains("user_sessions")
    }
}
