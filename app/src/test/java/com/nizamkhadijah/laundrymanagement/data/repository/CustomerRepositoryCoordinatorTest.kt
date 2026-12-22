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
import com.nizamkhadijah.laundrymanagement.data.local.entity.RegisteredDeviceEntity
import com.nizamkhadijah.laundrymanagement.data.local.entity.UserEntity
import com.nizamkhadijah.laundrymanagement.data.local.entity.UserPermissionEntity
import com.nizamkhadijah.laundrymanagement.data.local.entity.UserSessionEntity
import com.nizamkhadijah.laundrymanagement.domain.customer.FinishingPreferenceOption
import com.nizamkhadijah.laundrymanagement.domain.customer.FragrancePreferenceOption
import com.nizamkhadijah.laundrymanagement.domain.customer.WashHandlingPreferenceOption
import com.nizamkhadijah.laundrymanagement.domain.model.AuditAction
import com.nizamkhadijah.laundrymanagement.domain.model.AuditEntityType
import com.nizamkhadijah.laundrymanagement.domain.model.BusinessStatus
import com.nizamkhadijah.laundrymanagement.domain.model.CustomerDetailResult
import com.nizamkhadijah.laundrymanagement.domain.model.CustomerDuplicateCheckResult
import com.nizamkhadijah.laundrymanagement.domain.model.CustomerFollowUpMutationResult
import com.nizamkhadijah.laundrymanagement.domain.model.CustomerFollowUpStatus
import com.nizamkhadijah.laundrymanagement.domain.model.CustomerFollowUpType
import com.nizamkhadijah.laundrymanagement.domain.model.CustomerMutationResult
import com.nizamkhadijah.laundrymanagement.domain.model.CustomerNoteMutationResult
import com.nizamkhadijah.laundrymanagement.domain.model.CustomerNoteStatus
import com.nizamkhadijah.laundrymanagement.domain.model.CustomerNoteType
import com.nizamkhadijah.laundrymanagement.domain.model.CustomerPageResult
import com.nizamkhadijah.laundrymanagement.domain.model.CustomerPreferenceDeleteResult
import com.nizamkhadijah.laundrymanagement.domain.model.CustomerPreferenceMutationResult
import com.nizamkhadijah.laundrymanagement.domain.model.CustomerPreferenceValueType
import com.nizamkhadijah.laundrymanagement.domain.model.CustomerStatus
import com.nizamkhadijah.laundrymanagement.domain.model.CustomerStatusFilter
import com.nizamkhadijah.laundrymanagement.domain.model.DeviceStatus
import com.nizamkhadijah.laundrymanagement.domain.model.DeviceType
import com.nizamkhadijah.laundrymanagement.domain.model.DuplicateMatchReason
import com.nizamkhadijah.laundrymanagement.domain.model.OperationalPreferencesSaveResult
import com.nizamkhadijah.laundrymanagement.domain.model.PendingFollowUpListResult
import com.nizamkhadijah.laundrymanagement.domain.model.PermissionCode
import com.nizamkhadijah.laundrymanagement.domain.model.RegistrationStatus
import com.nizamkhadijah.laundrymanagement.domain.model.UserRole
import com.nizamkhadijah.laundrymanagement.domain.model.UserSessionStatus
import com.nizamkhadijah.laundrymanagement.domain.model.UserStatus
import com.nizamkhadijah.laundrymanagement.domain.security.ProcessAuthSessionStore
import java.lang.reflect.InvocationTargetException
import java.util.Collections
import java.util.UUID
import java.util.concurrent.Executor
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
import kotlinx.coroutines.delay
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
class CustomerRepositoryCoordinatorTest {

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
    fun `M6_01B_19_constructor_requires_explicit_databaseOperationCoordinator_without_default`() {
        val nonSyntheticConstructors = CustomerRepositoryImpl::class.java.declaredConstructors
            .filterNot { it.isSynthetic }
        assertEquals(
            "Expected exactly one non-synthetic constructor on CustomerRepositoryImpl",
            1,
            nonSyntheticConstructors.size
        )
        val primaryConstructor = nonSyntheticConstructors.single()
        assertTrue(
            "Primary constructor must require DatabaseOperationCoordinator",
            primaryConstructor.parameterTypes.contains(DatabaseOperationCoordinator::class.java)
        )
        assertFalse(
            "No constructor overload may omit DatabaseOperationCoordinator",
            nonSyntheticConstructors.any { !it.parameterTypes.contains(DatabaseOperationCoordinator::class.java) }
        )

        val syntheticBridge = CustomerRepositoryImpl::class.java.declaredConstructors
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
            // Omit coordinator while defaulting trailing optional args (mask bits for trailing params only).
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
        } finally {
            db.close()
        }
    }

    @Test
    fun `M6_01B_19_appContainer_injects_singleton_coordinator_into_customerRepository`() = runBlocking {
        withTimeout(15_000L) {
            val app = context as ZamiraWashApplication
            val container = app.appContainer
            container.processAuthSessionStore.markAuthenticated(
                businessId = "biz-singleton-cust",
                userId = "owner-singleton-cust",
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

                val repo = container.customerRepository
                assertThrowsMaintenanceInProgress { repo.listCustomers() }
                assertThrowsMaintenanceInProgress { repo.getCustomerDetail("cust-1") }
                assertThrowsMaintenanceInProgress { repo.findDuplicateCandidates("Budi", "08123456789") }
                assertThrowsMaintenanceInProgress {
                    repo.createCustomer("Budi", "08123456789", null, null)
                }
                assertThrowsMaintenanceInProgress { repo.listPendingFollowUps() }
                assertEquals(0, container.processAuthSessionStore.activeMutationLeaseCount())

                // Same singleton coordinator gates previously integrated repositories
                assertThrowsMaintenanceInProgress { container.businessRepository.hasPrimaryBusiness() }
                assertThrowsMaintenanceInProgress { container.receiptTemplateRepository.listTemplates("biz-singleton-cust") }
                assertThrowsMaintenanceInProgress { container.attachmentRepository.openVerifiedAttachment("biz-singleton-cust", "att-1") }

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
    fun `M6_01B_19_all_19_public_methods_run_sql_under_db_lease_and_reject_during_maintenance_active_and_draining`() = runBlocking {
        withTimeout(20_000L) {
            val coordinator = DatabaseOperationCoordinator(isMainThread = { false })
            val captureSql = AtomicBoolean(false)
            val observedLeaseCounts = Collections.synchronizedList(mutableListOf<Pair<String, Int>>())

            val db = createInMemoryDb { sqlQuery ->
                if (captureSql.get() && isCustomerRepoSql(sqlQuery)) {
                    observedLeaseCounts.add(sqlQuery to coordinator.activeOperationCount)
                }
            }
            try {
                val clock = AtomicLong(1_760_900_000_000L)
                val sessionStore = ProcessAuthSessionStore()
                val fixture = seedActiveFixture(db, sessionStore, now = clock.get())
                val repo = CustomerRepositoryImpl(
                    database = db,
                    sessionStore = sessionStore,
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

                // 1-19: Exercise every public method under captureSql = true
                captureSql.set(true)

                // 1. createCustomer
                val created = (repo.createCustomer("Budi Santoso", "0812-1111-2222", "Jl. Mawar", "VIP") as CustomerMutationResult.Success).customer
                assertAllSqlUnderLease("createCustomer")

                // 2. listCustomers
                assertTrue(repo.listCustomers(query = "Budi", statusFilter = CustomerStatusFilter.ACTIVE, page = 0, pageSize = 10) is CustomerPageResult.Success)
                assertAllSqlUnderLease("listCustomers")

                // 3. getCustomerDetail
                assertTrue(repo.getCustomerDetail(created.id, includeArchivedNotes = true) is CustomerDetailResult.Success)
                assertAllSqlUnderLease("getCustomerDetail")

                // 4. findDuplicateCandidates
                assertTrue(repo.findDuplicateCandidates("Budi", "081211112222") is CustomerDuplicateCheckResult.Success)
                assertAllSqlUnderLease("findDuplicateCandidates")

                // 5. updateCustomer
                assertTrue(repo.updateCustomer(created.id, "Budi Updated", "081211113333", "Jl. Baru", "Catatan") is CustomerMutationResult.Success)
                assertAllSqlUnderLease("updateCustomer")

                // 6. archiveCustomer
                assertTrue(repo.archiveCustomer(created.id, "Tidak aktif") is CustomerMutationResult.Success)
                assertAllSqlUnderLease("archiveCustomer")

                // 7. reactivateCustomer
                assertTrue(repo.reactivateCustomer(created.id, "Aktif kembali") is CustomerMutationResult.Success)
                assertAllSqlUnderLease("reactivateCustomer")

                // 8. updateCreditLimit
                assertTrue(repo.updateCreditLimit(created.id, 150_000L, "Korporat") is CustomerMutationResult.Success)
                assertAllSqlUnderLease("updateCreditLimit")

                // 9. addNote
                val note = (repo.addNote(created.id, CustomerNoteType.COMPLAINT, "Jangan pakai pemutih") as CustomerNoteMutationResult.Success).note
                assertAllSqlUnderLease("addNote")

                // 10. updateNote
                assertTrue(repo.updateNote(note.id, CustomerNoteType.SERVICE, "Gunakan pewangi lembut") is CustomerNoteMutationResult.Success)
                assertAllSqlUnderLease("updateNote")

                // 11. archiveNote
                assertTrue(repo.archiveNote(note.id) is CustomerNoteMutationResult.Success)
                assertAllSqlUnderLease("archiveNote")

                // 12. deleteNote
                assertTrue(repo.deleteNote(note.id) is CustomerNoteMutationResult.Success)
                assertAllSqlUnderLease("deleteNote")

                // 13. upsertPreference
                val pref = (repo.upsertPreference(created.id, "suhu", "hangat", CustomerPreferenceValueType.STRING) as CustomerPreferenceMutationResult.Success).preference
                assertAllSqlUnderLease("upsertPreference")

                // 14. saveOperationalPreferences
                assertTrue(
                    repo.saveOperationalPreferences(
                        customerId = created.id,
                        aroma = FragrancePreferenceOption.FRESH,
                        washHandlings = setOf(WashHandlingPreferenceOption.PISAH_WARNA),
                        finishing = FinishingPreferenceOption.LIPAT,
                        specialNotes = "Lipat rapi"
                    ) is OperationalPreferencesSaveResult.Success
                )
                assertAllSqlUnderLease("saveOperationalPreferences")

                // 15. deletePreference
                assertTrue(repo.deletePreference(pref.id) is CustomerPreferenceDeleteResult.Deleted)
                assertAllSqlUnderLease("deletePreference")

                // 16. createFollowUp
                val fu1 = (repo.createFollowUp(created.id, CustomerFollowUpType.PAYMENT, "Tagih invoice 1", clock.get() + 60_000L, fixture.employeeId) as CustomerFollowUpMutationResult.Success).followUp
                assertAllSqlUnderLease("createFollowUp #1")
                val fu2 = (repo.createFollowUp(created.id, CustomerFollowUpType.SERVICE, "Konfirmasi ambil", clock.get() + 120_000L, fixture.employeeId) as CustomerFollowUpMutationResult.Success).followUp
                assertAllSqlUnderLease("createFollowUp #2")

                // 17. completeFollowUp
                assertTrue(repo.completeFollowUp(fu1.id) is CustomerFollowUpMutationResult.Success)
                assertAllSqlUnderLease("completeFollowUp")

                // 18. cancelFollowUp
                assertTrue(repo.cancelFollowUp(fu2.id) is CustomerFollowUpMutationResult.Success)
                assertAllSqlUnderLease("cancelFollowUp")

                // 19. listPendingFollowUps
                assertTrue(repo.listPendingFollowUps(limit = 20, offset = 0) is PendingFollowUpListResult.Success)
                assertAllSqlUnderLease("listPendingFollowUps")

                suspend fun verifyAll19MethodsRejectedWithZeroSql(phaseLabel: String) {
                    observedLeaseCounts.clear()
                    assertThrowsMaintenanceInProgress { repo.listCustomers() }
                    assertThrowsMaintenanceInProgress { repo.getCustomerDetail(created.id) }
                    assertThrowsMaintenanceInProgress { repo.findDuplicateCandidates("Budi", "081211113333") }
                    assertThrowsMaintenanceInProgress { repo.createCustomer("Baru", "0812999888", null, null) }
                    assertThrowsMaintenanceInProgress { repo.updateCustomer(created.id, "Nama", null, null, null) }
                    assertThrowsMaintenanceInProgress { repo.archiveCustomer(created.id, "Arsip") }
                    assertThrowsMaintenanceInProgress { repo.reactivateCustomer(created.id, "Aktif") }
                    assertThrowsMaintenanceInProgress { repo.updateCreditLimit(created.id, 10_000L, "Limit") }
                    assertThrowsMaintenanceInProgress { repo.addNote(created.id, CustomerNoteType.GENERAL, "Catatan") }
                    assertThrowsMaintenanceInProgress { repo.updateNote("note-x", CustomerNoteType.GENERAL, "Edit") }
                    assertThrowsMaintenanceInProgress { repo.archiveNote("note-x") }
                    assertThrowsMaintenanceInProgress { repo.deleteNote("note-x") }
                    assertThrowsMaintenanceInProgress { repo.upsertPreference(created.id, "k", "v", CustomerPreferenceValueType.STRING) }
                    assertThrowsMaintenanceInProgress {
                        repo.saveOperationalPreferences(created.id, FragrancePreferenceOption.FRESH, emptySet(), null, "Catatan")
                    }
                    assertThrowsMaintenanceInProgress { repo.deletePreference("pref-x") }
                    assertThrowsMaintenanceInProgress {
                        repo.createFollowUp(created.id, CustomerFollowUpType.SERVICE, "Follow up", null, null)
                    }
                    assertThrowsMaintenanceInProgress { repo.completeFollowUp("fu-x") }
                    assertThrowsMaintenanceInProgress { repo.cancelFollowUp("fu-x") }
                    assertThrowsMaintenanceInProgress { repo.listPendingFollowUps() }

                    assertTrue(
                        "Expected 0 SQL queries during $phaseLabel, got $observedLeaseCounts",
                        observedLeaseCounts.isEmpty()
                    )
                    assertEquals(0, sessionStore.activeMutationLeaseCount())
                }

                // MAINTENANCE_ACTIVE rejects all 19 methods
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
                verifyAll19MethodsRejectedWithZeroSql("MAINTENANCE_ACTIVE")
                releaseActive.complete(Unit)
                activeMaintJob.join()

                // DRAINING rejects all 19 methods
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
                verifyAll19MethodsRejectedWithZeroSql("DRAINING")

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
    fun `M6_01B_19_maintenance_waits_for_active_repo_op_and_concurrent_mutation_fails_fast_without_writeMutex_block`() = runBlocking {
        withTimeout(15_000L) {
            val coordinator = DatabaseOperationCoordinator(isMainThread = { false })
            val db = createInMemoryDb()
            try {
                val clock = AtomicLong(1_760_910_000_000L)
                val sessionStore = ProcessAuthSessionStore()
                seedActiveFixture(db, sessionStore, now = clock.get())

                val pauseGate = CompletableDeferred<Unit>()
                val opInsideDbLeaseAndMutex = CompletableDeferred<Unit>()
                val pausedOnce = AtomicBoolean(false)

                val repo = CustomerRepositoryImpl(
                    database = db,
                    sessionStore = sessionStore,
                    databaseOperationCoordinator = coordinator,
                    ioDispatcher = Dispatchers.IO,
                    utcTimeProvider = {
                        if (pausedOnce.compareAndSet(false, true)) {
                            opInsideDbLeaseAndMutex.complete(Unit)
                            runBlocking { pauseGate.await() }
                        }
                        clock.addAndGet(1_000L)
                    }
                )

                val inFlightMutation = async(Dispatchers.IO) {
                    repo.createCustomer("Pelanggan Aktif", "0812000111", null, null)
                }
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
                assertFalse("Maintenance must wait while active CustomerRepository op holds DB lease", maintEntered.isCompleted)

                // A concurrent mutation while Operation 1 holds writeMutex must fail fast on DB lease
                // BEFORE trying to acquire writeMutex.
                val concurrentAttempt = withTimeout(2_000L) {
                    runCatching {
                        repo.createCustomer("Pelanggan Kedua", "0812000222", null, null)
                    }.exceptionOrNull()
                }
                assertTrue(
                    "Expected DatabaseMaintenanceInProgressException without blocking on writeMutex, got $concurrentAttempt",
                    concurrentAttempt is DatabaseMaintenanceInProgressException
                )
                assertFalse(maintEntered.isCompleted)

                pauseGate.complete(Unit)
                val opResult = inFlightMutation.await()
                assertTrue("Expected in-flight op to succeed, got $opResult", opResult is CustomerMutationResult.Success)

                maintJob.join()
                assertTrue(maintEntered.isCompleted)
                assertEquals(DatabaseMaintenancePhase.IDLE, coordinator.maintenanceState.value.phase)
                assertEquals(0, coordinator.activeOperationCount)
                assertEquals(0, sessionStore.activeMutationLeaseCount())
            } finally {
                db.close()
            }
        }
    }

    @Test
    fun `M6_01B_19_cancellation_and_db_exception_release_leases_and_writeMutex`() = runBlocking {
        withTimeout(15_000L) {
            val coordinator = DatabaseOperationCoordinator(isMainThread = { false })
            val db = createInMemoryDb()
            try {
                val clock = AtomicLong(1_760_920_000_000L)
                val sessionStore = ProcessAuthSessionStore()
                seedActiveFixture(db, sessionStore, now = clock.get())

                // 1. Pre-dispatch cancellation on paused dispatcher cleans up session lease without acquiring DB lease
                val queuedTasks = mutableListOf<Runnable>()
                val pausedDispatcher = object : CoroutineDispatcher() {
                    override fun dispatch(context: CoroutineContext, block: Runnable) {
                        queuedTasks.add(block)
                    }
                }
                val pausedRepo = CustomerRepositoryImpl(
                    database = db,
                    sessionStore = sessionStore,
                    databaseOperationCoordinator = coordinator,
                    ioDispatcher = pausedDispatcher,
                    utcTimeProvider = { clock.addAndGet(1_000L) }
                )
                val cancelledBeforeDispatch = async(start = CoroutineStart.UNDISPATCHED) {
                    runCatching {
                        pausedRepo.createCustomer("Pre Cancel", "08121234", null, null)
                    }
                }
                assertEquals(1, sessionStore.activeMutationLeaseCount())
                assertEquals(0, coordinator.activeOperationCount)
                cancelledBeforeDispatch.cancel()
                queuedTasks.forEach { it.run() }
                val cancelledPreResult = runCatching { cancelledBeforeDispatch.await() }.exceptionOrNull()
                assertTrue(cancelledPreResult is CancellationException)
                assertEquals(0, sessionStore.activeMutationLeaseCount())
                assertEquals(0, coordinator.activeOperationCount)

                // 2. Cancellation & exception inside writeMutex/DB lease unlock cleanly
                val mode = AtomicInteger(0) // 1 = block until cancelled, 2 = throw RuntimeException, 0 = normal
                val enteredWrite = CompletableDeferred<Unit>()
                val releaseBlocked = CompletableDeferred<Unit>()
                val repo = CustomerRepositoryImpl(
                    database = db,
                    sessionStore = sessionStore,
                    databaseOperationCoordinator = coordinator,
                    ioDispatcher = Dispatchers.IO,
                    utcTimeProvider = {
                        when (mode.get()) {
                            1 -> {
                                enteredWrite.complete(Unit)
                                while (!releaseBlocked.isCompleted) {
                                    Thread.sleep(10L)
                                }
                                throw CancellationException("In-flight cancellation")
                            }
                            2 -> throw IllegalStateException("Transient failure inside write")
                            else -> clock.addAndGet(1_000L)
                        }
                    }
                )

                mode.set(1)
                val inFlight = async(Dispatchers.IO) {
                    repo.createCustomer("Cancelled Op", "0812000333", null, null)
                }
                enteredWrite.await()
                assertEquals(1, coordinator.activeOperationCount)

                // Maintenance begins draining while cancelled op is still in-flight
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
                val cancelOutcome = runCatching { inFlight.await() }.exceptionOrNull()
                assertTrue("Expected CancellationException, got $cancelOutcome", cancelOutcome is CancellationException)

                maintJob.join()
                assertTrue(maintDone.isCompleted)
                assertEquals(0, coordinator.activeOperationCount)
                assertEquals(0, sessionStore.activeMutationLeaseCount())

                // 3. In-flight RuntimeException inside writeMutex returns DatabaseError & releases writeMutex + leases
                mode.set(2)
                val failRes = repo.createCustomer("Failure Op", "0812000444", null, null)
                assertTrue("Expected DatabaseError on exception, got $failRes", failRes is CustomerMutationResult.DatabaseError)
                assertEquals(0, coordinator.activeOperationCount)
                assertEquals(0, sessionStore.activeMutationLeaseCount())

                // Prove writeMutex was released: next write on same repo succeeds immediately
                mode.set(0)
                val recoverRes = withTimeout(2_000L) {
                    repo.createCustomer("Recovered", "0812000555", null, null)
                }
                assertTrue("Expected writeMutex & leases clean after cancellation/exception, got $recoverRes", recoverRes is CustomerMutationResult.Success)
                assertEquals(0, coordinator.activeOperationCount)
                assertEquals(0, sessionStore.activeMutationLeaseCount())

                // 4. Closed AppDatabase triggers real SQLite/Room failure on read & write without leaking leases
                db.close()
                val closedRead = repo.listCustomers()
                assertTrue("Expected DatabaseError on closed DB read, got $closedRead", closedRead is CustomerPageResult.DatabaseError)
                val closedWrite = repo.createCustomer("Closed DB", "0812000666", null, null)
                assertTrue("Expected DatabaseError on closed DB write, got $closedWrite", closedWrite is CustomerMutationResult.DatabaseError)
                assertEquals(0, coordinator.activeOperationCount)
                assertEquals(0, sessionStore.activeMutationLeaseCount())
            } finally {
                if (db.isOpen) db.close()
            }
        }
    }

    @Test
    fun `M6_01B_19_regression_auth_tenant_isolation_audit_atomicity_pagination_and_duplicates`() = runBlocking {
        withTimeout(15_000L) {
            val coordinator = DatabaseOperationCoordinator(isMainThread = { false })
            val db = createInMemoryDb()
            try {
                val clock = AtomicLong(1_760_930_000_000L)
                val sessionStore = ProcessAuthSessionStore()
                val fixtureA = seedActiveFixture(db, sessionStore, now = clock.get())

                // Seed tenant B
                val bizB = "biz-b-${UUID.randomUUID()}"
                val ownerB = "owner-b-${UUID.randomUUID()}"
                val sessB = "sess-b-${UUID.randomUUID()}"
                val devB = "dev-b-${UUID.randomUUID()}"
                db.businessDao().insert(
                    BusinessEntity(
                        id = bizB,
                        centralBusinessId = null,
                        businessName = "Laundry B",
                        ownerName = "Pemilik B",
                        ownerPhone = "08139990001",
                        businessAddress = "Jl. Melati",
                        businessStatus = BusinessStatus.ACTIVE.name,
                        registrationStatus = RegistrationStatus.LOCAL_ONLY.name,
                        identityVerifiedAt = null,
                        businessTimezone = "Asia/Jakarta",
                        createdAt = clock.get(),
                        updatedAt = clock.get()
                    )
                )
                db.userDao().insert(
                    UserEntity(
                        id = ownerB,
                        businessId = bizB,
                        displayName = "Pemilik B",
                        phone = "08139990001",
                        role = UserRole.OWNER.name,
                        pinHash = "h",
                        pinSalt = "s",
                        status = UserStatus.ACTIVE.name,
                        createdAt = clock.get(),
                        lastLoginAt = clock.get(),
                        mustChangePin = 0
                    )
                )
                db.registeredDeviceDao().insertSync(
                    RegisteredDeviceEntity(
                        id = devB,
                        businessId = bizB,
                        deviceName = "Dev B",
                        deviceType = DeviceType.PHONE.name,
                        appInstallationId = UUID.randomUUID().toString(),
                        centralDeviceId = null,
                        isPrimary = 1,
                        status = DeviceStatus.ACTIVE.name,
                        registeredAt = clock.get(),
                        lastSeenAt = clock.get()
                    )
                )
                db.userSessionDao().insertSync(
                    UserSessionEntity(
                        id = sessB,
                        businessId = bizB,
                        userId = ownerB,
                        deviceId = devB,
                        startedAt = clock.get(),
                        lastActivityAt = clock.get(),
                        lockedAt = null,
                        endedAt = null,
                        status = UserSessionStatus.ACTIVE.name
                    )
                )

                val repo = CustomerRepositoryImpl(
                    database = db,
                    sessionStore = sessionStore,
                    databaseOperationCoordinator = coordinator,
                    ioDispatcher = Dispatchers.IO,
                    utcTimeProvider = { clock.addAndGet(1_000L) }
                )

                // 1. Pagination & duplicate detection as Owner A
                val c1 = (repo.createCustomer("Andi Wijaya", "0812-2222-3333", null, null) as CustomerMutationResult.Success).customer
                val c2 = (repo.createCustomer("  ANDI   Wijaya ", "0812 2222 3333", null, null) as CustomerMutationResult.Success)
                assertEquals(1, c2.duplicateWarnings.size)
                assertEquals(DuplicateMatchReason.BOTH, c2.duplicateWarnings[0].matchReason)
                val c3 = (repo.createCustomer("Citra Lestari", "081244445555", null, null) as CustomerMutationResult.Success).customer

                val dupCheck = (repo.findDuplicateCandidates("Andi Wijaya", "081222223333", excludeCustomerId = c1.id) as CustomerDuplicateCheckResult.Success).candidates
                assertEquals(listOf(c2.customer.id), dupCheck.map { it.customer.id })

                val p0 = (repo.listCustomers(statusFilter = CustomerStatusFilter.ACTIVE, page = 0, pageSize = 2) as CustomerPageResult.Success).page
                assertEquals(2, p0.items.size)
                assertTrue(p0.hasMore)
                assertEquals(3, p0.totalInBusiness)
                val p1 = (repo.listCustomers(statusFilter = CustomerStatusFilter.ACTIVE, page = 1, pageSize = 2) as CustomerPageResult.Success).page
                assertEquals(1, p1.items.size)
                assertFalse(p1.hasMore)

                val note = (repo.addNote(c1.id, CustomerNoteType.GENERAL, "Catatan A") as CustomerNoteMutationResult.Success).note
                val fu = (repo.createFollowUp(c1.id, CustomerFollowUpType.SERVICE, "Ambil besok", clock.get() + 50_000L, fixtureA.employeeId) as CustomerFollowUpMutationResult.Success).followUp

                // 2. Tenant isolation: Owner B cannot access or mutate Tenant A records
                sessionStore.markAuthenticated(bizB, ownerB, UserRole.OWNER, userSessionId = sessB, deviceId = devB)
                val listB = (repo.listCustomers(statusFilter = CustomerStatusFilter.ALL) as CustomerPageResult.Success).page
                assertEquals(0, listB.totalInBusiness)
                assertEquals(CustomerDetailResult.NotFound, repo.getCustomerDetail(c1.id))
                assertEquals(CustomerMutationResult.NotFound, repo.updateCustomer(c1.id, "Hack", null, null, null))
                assertEquals(CustomerNoteMutationResult.NotFound, repo.archiveNote(note.id))
                assertEquals(CustomerFollowUpMutationResult.NotFound, repo.completeFollowUp(fu.id))
                assertTrue((repo.listPendingFollowUps() as PendingFollowUpListResult.Success).followUps.isEmpty())

                // 3. Employee permission gating & OWNER credit limit restriction
                sessionStore.markAuthenticated(fixtureA.businessId, fixtureA.employeeId, UserRole.EMPLOYEE, userSessionId = fixtureA.employeeSessionId, deviceId = fixtureA.employeeDeviceId)
                assertEquals(CustomerPageResult.PermissionDenied, repo.listCustomers())
                assertEquals(CustomerDetailResult.PermissionDenied, repo.getCustomerDetail(c1.id))
                assertEquals(CustomerMutationResult.PermissionDenied, repo.createCustomer("Emp", null, null, null))

                db.userPermissionDao().upsertPermissionAtomically(
                    id = UUID.randomUUID().toString(),
                    businessId = fixtureA.businessId,
                    userId = fixtureA.employeeId,
                    permissionCode = PermissionCode.CUSTOMER_VIEW.name,
                    isAllowed = 1,
                    nowUtcMillis = clock.addAndGet(1_000L)
                )
                assertTrue(repo.listCustomers() is CustomerPageResult.Success)
                assertEquals(
                    CustomerMutationResult.OwnerRequiredForCreditLimit,
                    repo.updateCreditLimit(c3.id, 50_000L, "Limit")
                )
                assertEquals(
                    CustomerMutationResult.OwnerRequiredForCreditLimit,
                    repo.createCustomer("Emp Credit", null, null, null, creditLimitAmount = 50_000L, creditLimitReason = "VIP")
                )

                // 4. Audit + data atomicity: if audit insertion fails mid-transaction, customer insert rolls back cleanly
                sessionStore.markAuthenticated(fixtureA.businessId, fixtureA.ownerId, UserRole.OWNER, userSessionId = fixtureA.ownerSessionId, deviceId = fixtureA.deviceId)
                val countBeforeAtomicFail = db.customerDao().countByBusinessSync(fixtureA.businessId)
                val auditsBeforeAtomicFail = db.auditLogDao().getByBusinessId(fixtureA.businessId, limit = 50).size
                val uuidSeq = AtomicInteger(0)
                val atomicFailRepo = CustomerRepositoryImpl(
                    database = db,
                    sessionStore = sessionStore,
                    databaseOperationCoordinator = coordinator,
                    ioDispatcher = Dispatchers.IO,
                    utcTimeProvider = { clock.addAndGet(1_000L) },
                    uuidGenerator = {
                        val n = uuidSeq.incrementAndGet()
                        if (n == 2) throw IllegalStateException("Injected audit insert failure")
                        "atomic-uuid-$n"
                    }
                )
                val failAtomic = atomicFailRepo.createCustomer("Rollback User", "081900001111", null, null)
                assertTrue("Expected DatabaseError when audit fails, got $failAtomic", failAtomic is CustomerMutationResult.DatabaseError)
                assertEquals(countBeforeAtomicFail, db.customerDao().countByBusinessSync(fixtureA.businessId))
                assertEquals(auditsBeforeAtomicFail, db.auditLogDao().getByBusinessId(fixtureA.businessId, limit = 50).size)

                // Note: Audit log exists for committed ops and active counts are zero
                val noteLogs = db.auditLogDao().getByEntity(fixtureA.businessId, AuditEntityType.CUSTOMER_NOTE, note.id)
                assertTrue(noteLogs.any { it.action == AuditAction.CUSTOMER_NOTE_CREATED })
                assertEquals(0, coordinator.activeOperationCount)
                assertEquals(0, sessionStore.activeMutationLeaseCount())
            } finally {
                db.close()
            }
        }
    }

    private data class SeededFixture(
        val businessId: String,
        val ownerId: String,
        val employeeId: String,
        val deviceId: String,
        val employeeDeviceId: String,
        val ownerSessionId: String,
        val employeeSessionId: String
    )

    private suspend fun seedActiveFixture(
        db: AppDatabase,
        sessionStore: ProcessAuthSessionStore,
        now: Long
    ): SeededFixture {
        val businessId = "biz-${UUID.randomUUID()}"
        val ownerId = "owner-${UUID.randomUUID()}"
        val employeeId = "emp-${UUID.randomUUID()}"
        val deviceId = "dev-owner-${UUID.randomUUID()}"
        val employeeDeviceId = "dev-emp-${UUID.randomUUID()}"
        val ownerSessionId = "sess-owner-${UUID.randomUUID()}"
        val employeeSessionId = "sess-emp-${UUID.randomUUID()}"

        db.businessDao().insert(
            BusinessEntity(
                id = businessId,
                centralBusinessId = null,
                businessName = "Zamira Wash",
                ownerName = "Pemilik",
                ownerPhone = "081234567890",
                businessAddress = "Jl. Mawar No. 1",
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
                displayName = "Pemilik",
                phone = "081200000001",
                role = UserRole.OWNER.name,
                pinHash = "hash-owner",
                pinSalt = "salt-owner",
                status = UserStatus.ACTIVE.name,
                createdAt = now,
                lastLoginAt = now,
                mustChangePin = 0
            )
        )
        db.userDao().insert(
            UserEntity(
                id = employeeId,
                businessId = businessId,
                displayName = "Kasir",
                phone = "081200000002",
                role = UserRole.EMPLOYEE.name,
                pinHash = "hash-emp",
                pinSalt = "salt-emp",
                status = UserStatus.ACTIVE.name,
                createdAt = now,
                lastLoginAt = now,
                mustChangePin = 0
            )
        )
        db.registeredDeviceDao().insertSync(
            RegisteredDeviceEntity(
                id = deviceId,
                businessId = businessId,
                deviceName = "Perangkat Kasir",
                deviceType = DeviceType.PHONE.name,
                appInstallationId = UUID.randomUUID().toString(),
                centralDeviceId = null,
                isPrimary = 1,
                status = DeviceStatus.ACTIVE.name,
                registeredAt = now,
                lastSeenAt = now
            )
        )
        db.registeredDeviceDao().insertSync(
            RegisteredDeviceEntity(
                id = employeeDeviceId,
                businessId = businessId,
                deviceName = "Perangkat Kasir Cadangan",
                deviceType = DeviceType.PHONE.name,
                appInstallationId = UUID.randomUUID().toString(),
                centralDeviceId = null,
                isPrimary = 0,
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
        db.userSessionDao().insertSync(
            UserSessionEntity(
                id = employeeSessionId,
                businessId = businessId,
                userId = employeeId,
                deviceId = employeeDeviceId,
                startedAt = now,
                lastActivityAt = now,
                lockedAt = null,
                endedAt = null,
                status = UserSessionStatus.ACTIVE.name
            )
        )
        sessionStore.markAuthenticated(
            businessId = businessId,
            userId = ownerId,
            role = UserRole.OWNER,
            userSessionId = ownerSessionId,
            deviceId = deviceId
        )
        return SeededFixture(businessId, ownerId, employeeId, deviceId, employeeDeviceId, ownerSessionId, employeeSessionId)
    }

    private fun createInMemoryDb(onSql: ((String) -> Unit)? = null): AppDatabase {
        val builder = Room.inMemoryDatabaseBuilder(context, AppDatabase::class.java)
            .addCallback(AppDatabase.constraintCallback)
            .allowMainThreadQueries()
        if (onSql != null) {
            builder.setQueryCallback(
                { sqlQuery, _ -> onSql(sqlQuery) },
                Executor { it.run() }
            )
        }
        return builder.build()
    }

    private fun isCustomerRepoSql(sqlQuery: String): Boolean {
        val upper = sqlQuery.uppercase()
        return upper.contains("CUSTOMERS") ||
            upper.contains("CUSTOMER_NOTES") ||
            upper.contains("CUSTOMER_PREFERENCES") ||
            upper.contains("CUSTOMER_FOLLOW_UPS") ||
            upper.contains("ORDERS") ||
            upper.contains("AUDIT_LOGS") ||
            upper.contains("BUSINESSES") ||
            upper.contains("USERS") ||
            upper.contains("USER_PERMISSIONS") ||
            upper.contains("USER_SESSIONS") ||
            upper.contains("REGISTERED_DEVICES")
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
