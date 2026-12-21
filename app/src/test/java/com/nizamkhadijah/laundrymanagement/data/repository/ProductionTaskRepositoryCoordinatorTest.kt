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
import com.nizamkhadijah.laundrymanagement.domain.model.UserSessionStatus
import com.nizamkhadijah.laundrymanagement.domain.partner.E13TestSigningFixture
import com.nizamkhadijah.laundrymanagement.domain.production.AssignTaskUserRequest
import com.nizamkhadijah.laundrymanagement.domain.production.ChangeTaskStatusRequest
import com.nizamkhadijah.laundrymanagement.domain.production.CreateProductionTaskRequest
import com.nizamkhadijah.laundrymanagement.domain.production.DomainCCanonicalPayloadHasher
import com.nizamkhadijah.laundrymanagement.domain.production.InMemoryHandoverPolicyStore
import com.nizamkhadijah.laundrymanagement.domain.production.ProductionAuthFailureReason
import com.nizamkhadijah.laundrymanagement.domain.production.ProductionTaskPriority
import com.nizamkhadijah.laundrymanagement.domain.production.ProductionTaskScope
import com.nizamkhadijah.laundrymanagement.domain.production.ProductionTaskStatus
import com.nizamkhadijah.laundrymanagement.domain.production.ProductionTaskType
import com.nizamkhadijah.laundrymanagement.domain.production.RemoveTaskAssigneeRequest
import com.nizamkhadijah.laundrymanagement.domain.production.TaskAssigneeStatus
import com.nizamkhadijah.laundrymanagement.domain.production.TaskCreateResult
import com.nizamkhadijah.laundrymanagement.domain.production.TaskListResult
import com.nizamkhadijah.laundrymanagement.domain.production.TaskMutationResult
import com.nizamkhadijah.laundrymanagement.domain.production.UpdateTaskDetailsRequest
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
class ProductionTaskRepositoryCoordinatorTest {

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
    fun `M6_01B_17_constructor_requires_explicit_databaseOperationCoordinator_without_default`() {
        val nonSyntheticConstructors = ProductionTaskRepositoryImpl::class.java.declaredConstructors
            .filterNot { it.isSynthetic }
        assertEquals(
            "Expected exactly one non-synthetic constructor on ProductionTaskRepositoryImpl",
            1,
            nonSyntheticConstructors.size
        )
        val primaryConstructor = nonSyntheticConstructors.single()
        assertTrue(
            "Primary constructor must require DatabaseOperationCoordinator",
            primaryConstructor.parameterTypes.contains(DatabaseOperationCoordinator::class.java)
        )

        val syntheticBridge = ProductionTaskRepositoryImpl::class.java.declaredConstructors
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
    fun `M6_01B_17_appContainer_injects_singleton_coordinator_into_productionTaskRepository`() = runBlocking {
        withTimeout(10_000L) {
            val app = context as ZamiraWashApplication
            val container = app.appContainer
            container.processAuthSessionStore.markAuthenticated(
                businessId = "biz-singleton-task",
                userId = "owner-singleton-task",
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

                assertThrowsMaintenanceInProgress { container.productionTaskRepository.createTask(validCreateRequest("k-single")) }
                assertThrowsMaintenanceInProgress { container.productionTaskRepository.getTask("task-1") }
                assertThrowsMaintenanceInProgress { container.productionTaskRepository.listTasks() }
                assertThrowsMaintenanceInProgress { container.productionTaskRepository.listTasksForAssignee("emp-1") }
                assertThrowsMaintenanceInProgress {
                    container.productionTaskRepository.updateTaskDetails(
                        UpdateTaskDetailsRequest("task-1", "Judul", null, ProductionTaskPriority.NORMAL, null)
                    )
                }
                assertThrowsMaintenanceInProgress {
                    container.productionTaskRepository.changeTaskStatus(
                        ChangeTaskStatusRequest("task-1", ProductionTaskStatus.IN_PROGRESS)
                    )
                }
                assertThrowsMaintenanceInProgress {
                    container.productionTaskRepository.assignUser(
                        AssignTaskUserRequest("task-1", "emp-1")
                    )
                }
                assertThrowsMaintenanceInProgress {
                    container.productionTaskRepository.removeAssignee(
                        RemoveTaskAssigneeRequest("task-1", "emp-1")
                    )
                }
                assertEquals(0, container.processAuthSessionStore.activeMutationLeaseCount())

                // Same singleton coordinator gates previously integrated repositories
                assertThrowsMaintenanceInProgress { container.productionWorkflowRepository.getActiveDefaultWorkflow() }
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
    fun `M6_01B_17_all_8_operations_run_sql_inside_db_lease_and_hashing_runs_outside_lease`() = runBlocking {
        withTimeout(15_000L) {
            val coordinator = DatabaseOperationCoordinator(isMainThread = { false })
            val captureSql = AtomicBoolean(false)
            val observedSql = Collections.synchronizedList(mutableListOf<Pair<String, Int>>())
            val hashInTransactionFlags = Collections.synchronizedList(mutableListOf<Boolean>())
            val hashLeaseCounts = Collections.synchronizedList(mutableListOf<Int>())

            val db = createInMemoryDb { sql ->
                if (captureSql.get()) {
                    val upper = sql.trim().uppercase()
                    if (!isIgnoredRoomNoise(upper)) {
                        observedSql.add(sql to coordinator.activeOperationCount)
                    }
                }
            }
            createHarness(db).use { h ->
                h.seedStandardTenants()
                val order = h.createMixedOrder("ord-lease-8")

                val spyJcs = object : H2JcsCanonicalizer {
                    private val delegate = Rfc8785JcsCanonicalizer()
                    override fun canonicalize(rawJson: String): H2VerificationResult<ByteArray> {
                        hashLeaseCounts.add(coordinator.activeOperationCount)
                        hashInTransactionFlags.add(db.inTransaction())
                        return delegate.canonicalize(rawJson)
                    }

                    override fun canonicalizeToString(rawJson: String): H2VerificationResult<String> {
                        hashLeaseCounts.add(coordinator.activeOperationCount)
                        hashInTransactionFlags.add(db.inTransaction())
                        return delegate.canonicalizeToString(rawJson)
                    }
                }
                val repo = ProductionTaskRepositoryImpl(
                    database = db,
                    sessionStore = h.sessionStore,
                    databaseOperationCoordinator = coordinator,
                    payloadHasher = DomainCCanonicalPayloadHasher(spyJcs),
                    ioDispatcher = Dispatchers.IO,
                    utcTimeProvider = { h.clockMillis.get() }
                )

                captureSql.set(true)

                // 1. createTask
                val created = repo.createTask(
                    CreateProductionTaskRequest(
                        idempotencyKey = "k-8-1",
                        taskType = ProductionTaskType.PRODUCTION,
                        taskScope = ProductionTaskScope.ORDER,
                        orderId = order.id,
                        title = "Cek Cuci",
                        initialAssigneeUserId = h.productionEmpId
                    )
                ) as TaskCreateResult.Created
                assertTrue("Expected hashing to run at least once", hashLeaseCounts.isNotEmpty())
                assertTrue("Payload hashing must run outside DB lease, got $hashLeaseCounts", hashLeaseCounts.all { it == 0 })
                assertTrue("Payload hashing must run outside transaction", hashInTransactionFlags.all { !it })

                // 1b. createTask replay
                val replay = repo.createTask(
                    CreateProductionTaskRequest(
                        idempotencyKey = "k-8-1",
                        taskType = ProductionTaskType.PRODUCTION,
                        taskScope = ProductionTaskScope.ORDER,
                        orderId = order.id,
                        title = "Cek Cuci",
                        initialAssigneeUserId = h.productionEmpId
                    )
                )
                assertTrue(replay is TaskCreateResult.IdempotentReplay)

                // 2. getTask
                assertTrue(repo.getTask(created.task.id) is TaskMutationResult.Success)

                // 3. listTasks (business and order filter)
                assertTrue(repo.listTasks() is TaskListResult.Success)
                assertTrue(repo.listTasks(orderIdFilter = order.id, statusFilter = ProductionTaskStatus.PENDING) is TaskListResult.Success)

                // 4. listTasksForAssignee
                val forAssignee = repo.listTasksForAssignee(h.productionEmpId) as TaskListResult.Success
                assertEquals(1, forAssignee.tasks.size)

                // 5. updateTaskDetails
                assertTrue(
                    repo.updateTaskDetails(
                        UpdateTaskDetailsRequest(
                            taskId = created.task.id,
                            title = "Cek Cuci Updated",
                            description = "Detail",
                            priority = ProductionTaskPriority.HIGH,
                            dueAtUtcMillis = h.clockMillis.get() + 60_000L
                        )
                    ) is TaskMutationResult.Success
                )

                // 6. assignUser
                assertTrue(
                    repo.assignUser(
                        AssignTaskUserRequest(
                            taskId = created.task.id,
                            assigneeUserId = h.cashierEmpId,
                            replaceExistingActiveAssignments = true
                        )
                    ) is TaskMutationResult.Success
                )

                // 7. removeAssignee
                assertTrue(
                    repo.removeAssignee(
                        RemoveTaskAssigneeRequest(
                            taskId = created.task.id,
                            userId = h.cashierEmpId
                        )
                    ) is TaskMutationResult.Success
                )

                // 8. changeTaskStatus
                assertTrue(
                    repo.changeTaskStatus(
                        ChangeTaskStatusRequest(
                            taskId = created.task.id,
                            newStatus = ProductionTaskStatus.COMPLETED
                        )
                    ) is TaskMutationResult.Success
                )

                captureSql.set(false)
                assertTrue("Expected SQL statements across 8 operations", observedSql.size >= 15)
                val leaks = observedSql.filter { it.second < 1 }
                assertTrue("SQL executed without active DB lease: $leaks", leaks.isEmpty())
                assertEquals(0, coordinator.activeOperationCount)
                assertEquals(0, h.sessionStore.activeMutationLeaseCount())
            }
        }
    }

    @Test
    fun `M6_01B_17_maintenance_active_rejects_all_8_operations_with_zero_sql_then_resumes`() = runBlocking {
        withTimeout(15_000L) {
            val coordinator = DatabaseOperationCoordinator(isMainThread = { false })
            val captureSql = AtomicBoolean(false)
            val sqlDuringMaintenance = Collections.synchronizedList(mutableListOf<String>())

            val db = createInMemoryDb { sql ->
                if (captureSql.get()) {
                    val upper = sql.trim().uppercase()
                    if (!isIgnoredRoomNoise(upper)) {
                        sqlDuringMaintenance.add(sql)
                    }
                }
            }
            createHarness(db).use { h ->
                h.seedStandardTenants()
                val repo = ProductionTaskRepositoryImpl(
                    database = db,
                    sessionStore = h.sessionStore,
                    databaseOperationCoordinator = coordinator,
                    payloadHasher = h.payloadHasher,
                    ioDispatcher = Dispatchers.IO,
                    utcTimeProvider = { h.clockMillis.get() }
                )
                val seeded = repo.createTask(
                    CreateProductionTaskRequest(
                        idempotencyKey = "k-maint-seed",
                        taskType = ProductionTaskType.OTHER,
                        taskScope = ProductionTaskScope.GENERAL,
                        title = "Seed Task",
                        initialAssigneeUserId = h.productionEmpId
                    )
                ) as TaskCreateResult.Created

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
                assertThrowsMaintenanceInProgress { repo.createTask(validCreateRequest("k-maint-blocked")) }
                assertThrowsMaintenanceInProgress { repo.getTask(seeded.task.id) }
                assertThrowsMaintenanceInProgress { repo.listTasks() }
                assertThrowsMaintenanceInProgress { repo.listTasksForAssignee(h.productionEmpId) }
                assertThrowsMaintenanceInProgress {
                    repo.updateTaskDetails(
                        UpdateTaskDetailsRequest(seeded.task.id, "Blocked", null, ProductionTaskPriority.LOW, null)
                    )
                }
                assertThrowsMaintenanceInProgress {
                    repo.changeTaskStatus(ChangeTaskStatusRequest(seeded.task.id, ProductionTaskStatus.IN_PROGRESS))
                }
                assertThrowsMaintenanceInProgress {
                    repo.assignUser(AssignTaskUserRequest(seeded.task.id, h.cashierEmpId))
                }
                assertThrowsMaintenanceInProgress {
                    repo.removeAssignee(RemoveTaskAssigneeRequest(seeded.task.id, h.productionEmpId))
                }
                captureSql.set(false)

                assertTrue("Expected zero SQL during MAINTENANCE_ACTIVE, got $sqlDuringMaintenance", sqlDuringMaintenance.isEmpty())
                assertEquals(0, coordinator.activeOperationCount)
                assertEquals(0, h.sessionStore.activeMutationLeaseCount())

                releaseMaint.complete(Unit)
                maintJob.join()
                assertEquals(DatabaseMaintenancePhase.IDLE, coordinator.maintenanceState.value.phase)

                // Resumes cleanly
                assertTrue(repo.getTask(seeded.task.id) is TaskMutationResult.Success)
                assertTrue(repo.listTasks() is TaskListResult.Success)
                assertTrue(repo.listTasksForAssignee(h.productionEmpId) is TaskListResult.Success)
                assertTrue(repo.createTask(validCreateRequest("k-maint-after")) is TaskCreateResult.Created)
                assertTrue(
                    repo.updateTaskDetails(
                        UpdateTaskDetailsRequest(seeded.task.id, "Resumed", null, ProductionTaskPriority.HIGH, null)
                    ) is TaskMutationResult.Success
                )
                assertTrue(
                    repo.assignUser(AssignTaskUserRequest(seeded.task.id, h.cashierEmpId, true)) is TaskMutationResult.Success
                )
                assertTrue(
                    repo.removeAssignee(RemoveTaskAssigneeRequest(seeded.task.id, h.cashierEmpId)) is TaskMutationResult.Success
                )
                assertTrue(
                    repo.changeTaskStatus(ChangeTaskStatusRequest(seeded.task.id, ProductionTaskStatus.COMPLETED)) is TaskMutationResult.Success
                )
            }
        }
    }

    @Test
    fun `M6_01B_17_draining_waits_for_active_read_and_mutation_and_rejects_incoming_before_writeMutex`() = runBlocking {
        withTimeout(20_000L) {
            // Part A: Active read paused inside SQL transaction keeps maintenance in DRAINING and rejects incoming reads/mutations
            run {
                val coordinator = DatabaseOperationCoordinator(isMainThread = { false })
                val readPaused = CountDownLatch(1)
                val releaseRead = CountDownLatch(1)
                val armSqlPause = AtomicBoolean(false)
                val rejectSql = Collections.synchronizedList(mutableListOf<String>())
                val trackRejectSql = AtomicBoolean(false)

                val db = createInMemoryDb { sql ->
                    val upper = sql.trim().uppercase()
                    if (armSqlPause.get() && upper.startsWith("SELECT * FROM TASKS WHERE BUSINESS_ID = ? AND ID = ?")) {
                        if (armSqlPause.compareAndSet(true, false)) {
                            readPaused.countDown()
                            check(releaseRead.await(10, TimeUnit.SECONDS)) { "Timed out in paused getTask SQL" }
                        }
                    } else if (trackRejectSql.get() && !isIgnoredRoomNoise(upper)) {
                        rejectSql.add(sql)
                    }
                }
                createHarness(db).use { h ->
                    h.seedStandardTenants()
                    val repo = ProductionTaskRepositoryImpl(
                        database = db,
                        sessionStore = h.sessionStore,
                        databaseOperationCoordinator = coordinator,
                        payloadHasher = h.payloadHasher,
                        ioDispatcher = Dispatchers.IO,
                        utcTimeProvider = { h.clockMillis.get() }
                    )
                    val incomingSession = ProcessAuthSessionStore().apply {
                        markAuthenticated(h.bizAId, h.ownerAId, UserRole.OWNER)
                    }
                    val incomingRepo = ProductionTaskRepositoryImpl(
                        database = db,
                        sessionStore = incomingSession,
                        databaseOperationCoordinator = coordinator,
                        payloadHasher = h.payloadHasher,
                        ioDispatcher = Dispatchers.IO,
                        utcTimeProvider = { h.clockMillis.get() }
                    )
                    val task = (repo.createTask(validCreateRequest("k-drain-read")) as TaskCreateResult.Created).task

                    armSqlPause.set(true)
                    val activeRead = async(Dispatchers.IO) { repo.getTask(task.id) }
                    try {
                        assertTrue(readPaused.await(10, TimeUnit.SECONDS))
                        assertEquals(1, coordinator.activeOperationCount)

                        val maintEntered = CompletableDeferred<Unit>()
                        val releaseMaint = CompletableDeferred<Unit>()
                        val maintJob = launch(start = CoroutineStart.UNDISPATCHED) {
                            coordinator.withMaintenance(timeoutMillis = 10_000L) {
                                assertEquals(0, coordinator.activeOperationCount)
                                maintEntered.complete(Unit)
                                releaseMaint.await()
                            }
                        }
                        assertEquals(DatabaseMaintenancePhase.DRAINING, coordinator.maintenanceState.value.phase)
                        assertFalse(maintEntered.isCompleted)

                        trackRejectSql.set(true)
                        assertThrowsMaintenanceInProgress { incomingRepo.listTasks() }
                        assertThrowsMaintenanceInProgress { incomingRepo.getTask(task.id) }
                        assertThrowsMaintenanceInProgress { incomingRepo.listTasksForAssignee(h.productionEmpId) }
                        assertThrowsMaintenanceInProgress { incomingRepo.createTask(validCreateRequest("k-drain-read-2")) }
                        trackRejectSql.set(false)
                        assertTrue("Rejected ops during DRAINING must not emit SQL: $rejectSql", rejectSql.isEmpty())
                        assertEquals(0, incomingSession.activeMutationLeaseCount())

                        releaseRead.countDown()
                        assertTrue(activeRead.await() is TaskMutationResult.Success)
                        maintEntered.await()
                        releaseMaint.complete(Unit)
                        maintJob.join()
                    } finally {
                        armSqlPause.set(false)
                        trackRejectSql.set(false)
                        releaseRead.countDown()
                        incomingSession.clear()
                    }
                }
            }

            // Part B: Active mutation holding writeMutex keeps maintenance in DRAINING,
            // and incoming mutations are rejected immediately at withDatabaseOperation BEFORE writeMutex
            val mutTypes = listOf("createTask", "updateTaskDetails", "changeTaskStatus", "assignUser", "removeAssignee")
            for (mutLabel in mutTypes) {
                val coordinator = DatabaseOperationCoordinator(isMainThread = { false })
                val mutEntered = CountDownLatch(1)
                val releaseMut = CountDownLatch(1)
                val pauseMut = AtomicBoolean(false)
                val db = createInMemoryDb()
                createHarness(db).use { h ->
                    h.seedStandardTenants()
                    val repo = ProductionTaskRepositoryImpl(
                        database = db,
                        sessionStore = h.sessionStore,
                        databaseOperationCoordinator = coordinator,
                        payloadHasher = h.payloadHasher,
                        ioDispatcher = Dispatchers.IO,
                        utcTimeProvider = {
                            if (pauseMut.compareAndSet(true, false)) {
                                mutEntered.countDown()
                                check(releaseMut.await(10, TimeUnit.SECONDS)) { "Timed out in $mutLabel" }
                            }
                            h.clockMillis.get()
                        }
                    )
                    val incomingSession = ProcessAuthSessionStore().apply {
                        markAuthenticated(h.bizAId, h.ownerAId, UserRole.OWNER)
                    }
                    val incomingRepo = ProductionTaskRepositoryImpl(
                        database = db,
                        sessionStore = incomingSession,
                        databaseOperationCoordinator = coordinator,
                        payloadHasher = h.payloadHasher,
                        ioDispatcher = Dispatchers.IO,
                        utcTimeProvider = { h.clockMillis.get() }
                    )
                    val seed = (repo.createTask(
                        CreateProductionTaskRequest(
                            idempotencyKey = "k-mut-$mutLabel",
                            taskType = ProductionTaskType.PRODUCTION,
                            taskScope = ProductionTaskScope.GENERAL,
                            title = "Task $mutLabel",
                            initialAssigneeUserId = h.productionEmpId
                        )
                    ) as TaskCreateResult.Created).task

                    pauseMut.set(true)
                    val activeJob = async(Dispatchers.IO) {
                        when (mutLabel) {
                            "createTask" -> repo.createTask(validCreateRequest("k-mut-active-$mutLabel"))
                            "updateTaskDetails" -> repo.updateTaskDetails(
                                UpdateTaskDetailsRequest(seed.id, "Upd", null, ProductionTaskPriority.HIGH, null)
                            )
                            "changeTaskStatus" -> repo.changeTaskStatus(
                                ChangeTaskStatusRequest(seed.id, ProductionTaskStatus.IN_PROGRESS)
                            )
                            "assignUser" -> repo.assignUser(
                                AssignTaskUserRequest(seed.id, h.cashierEmpId, replaceExistingActiveAssignments = true)
                            )
                            else -> repo.removeAssignee(RemoveTaskAssigneeRequest(seed.id, h.productionEmpId))
                        }
                    }

                    try {
                        assertTrue("Expected $mutLabel to pause", mutEntered.await(10, TimeUnit.SECONDS))
                        assertEquals(1, coordinator.activeOperationCount)

                        val maintEntered = CompletableDeferred<Unit>()
                        val releaseMaint = CompletableDeferred<Unit>()
                        val maintJob = launch(start = CoroutineStart.UNDISPATCHED) {
                            coordinator.withMaintenance(timeoutMillis = 10_000L) {
                                assertEquals(0, coordinator.activeOperationCount)
                                maintEntered.complete(Unit)
                                releaseMaint.await()
                            }
                        }
                        assertEquals(DatabaseMaintenancePhase.DRAINING, coordinator.maintenanceState.value.phase)
                        assertFalse(maintEntered.isCompleted)

                        // Must reject immediately during DRAINING without blocking on writeMutex
                        assertThrowsMaintenanceInProgress { incomingRepo.createTask(validCreateRequest("k-draining-reject-$mutLabel")) }
                        assertThrowsMaintenanceInProgress {
                            incomingRepo.updateTaskDetails(
                                UpdateTaskDetailsRequest(seed.id, "Rejected", null, ProductionTaskPriority.LOW, null)
                            )
                        }
                        assertThrowsMaintenanceInProgress {
                            incomingRepo.changeTaskStatus(ChangeTaskStatusRequest(seed.id, ProductionTaskStatus.COMPLETED))
                        }
                        assertThrowsMaintenanceInProgress {
                            incomingRepo.assignUser(AssignTaskUserRequest(seed.id, h.cashierEmpId))
                        }
                        assertThrowsMaintenanceInProgress {
                            incomingRepo.removeAssignee(RemoveTaskAssigneeRequest(seed.id, h.productionEmpId))
                        }
                        assertThrowsMaintenanceInProgress { incomingRepo.getTask(seed.id) }
                        assertEquals(0, incomingSession.activeMutationLeaseCount())

                        releaseMut.countDown()
                        val res = activeJob.await()
                        assertTrue(
                            "Expected $mutLabel to succeed, got $res",
                            res is TaskCreateResult.Created || res is TaskMutationResult.Success
                        )
                        maintEntered.await()
                        releaseMaint.complete(Unit)
                        maintJob.join()
                        assertEquals(0, coordinator.activeOperationCount)
                        assertEquals(0, h.sessionStore.activeMutationLeaseCount())
                    } finally {
                        pauseMut.set(false)
                        releaseMut.countDown()
                        incomingSession.clear()
                    }
                }
            }
        }
    }

    @Test
    fun `M6_01B_17_lock_ordering_db_lease_acquired_before_writeMutex_for_all_5_mutations`() = runBlocking {
        withTimeout(20_000L) {
            val mutations = listOf("createTask", "updateTaskDetails", "changeTaskStatus", "assignUser", "removeAssignee")
            for (mutLabel in mutations) {
                val coordinator = DatabaseOperationCoordinator(isMainThread = { false })
                val op1Entered = CountDownLatch(1)
                val releaseOp1 = CountDownLatch(1)
                val pauseOp1 = AtomicBoolean(false)
                val db = createInMemoryDb()
                createHarness(db).use { h ->
                    h.seedStandardTenants()
                    val interceptOp2Dispatch = AtomicBoolean(false)
                    val op2DispatchEntered = CompletableDeferred<Unit>()
                    val op2Runnable = AtomicReference<Runnable?>(null)

                    val repo = ProductionTaskRepositoryImpl(
                        database = db,
                        sessionStore = h.sessionStore,
                        databaseOperationCoordinator = coordinator,
                        payloadHasher = h.payloadHasher,
                        ioDispatcher = object : CoroutineDispatcher() {
                            override fun dispatch(context: CoroutineContext, block: Runnable) {
                                if (interceptOp2Dispatch.compareAndSet(true, false)) {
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
                                check(releaseOp1.await(10, TimeUnit.SECONDS)) { "Timed out in $mutLabel op1" }
                            }
                            h.clockMillis.get()
                        }
                    )

                    val seed = (repo.createTask(
                        CreateProductionTaskRequest(
                            idempotencyKey = "k-order-$mutLabel",
                            taskType = ProductionTaskType.PRODUCTION,
                            taskScope = ProductionTaskScope.GENERAL,
                            title = "Seed $mutLabel",
                            initialAssigneeUserId = h.productionEmpId
                        )
                    ) as TaskCreateResult.Created).task
                    interceptOp2Dispatch.set(true)

                    // op2 starts and pauses at ioDispatcher (after acquiring session lease)
                    val op2Job = async(Dispatchers.IO) {
                        when (mutLabel) {
                            "createTask" -> repo.createTask(validCreateRequest("k-order-op2-$mutLabel"))
                            "updateTaskDetails" -> repo.updateTaskDetails(
                                UpdateTaskDetailsRequest(seed.id, "Op2", null, ProductionTaskPriority.LOW, null)
                            )
                            "changeTaskStatus" -> repo.changeTaskStatus(
                                ChangeTaskStatusRequest(seed.id, ProductionTaskStatus.IN_PROGRESS)
                            )
                            "assignUser" -> repo.assignUser(
                                AssignTaskUserRequest(seed.id, h.cashierEmpId, replaceExistingActiveAssignments = false)
                            )
                            else -> repo.removeAssignee(RemoveTaskAssigneeRequest(seed.id, h.cashierEmpId))
                        }
                    }
                    op2DispatchEntered.await()
                    assertEquals("DB lease must NOT be held before ioDispatcher on $mutLabel", 0, coordinator.activeOperationCount)

                    // op1 acquires DB lease #1 + writeMutex and pauses inside transaction
                    pauseOp1.set(true)
                    val op1Job = async(Dispatchers.IO) {
                        when (mutLabel) {
                            "createTask" -> repo.createTask(validCreateRequest("k-order-op1-$mutLabel"))
                            "updateTaskDetails" -> repo.updateTaskDetails(
                                UpdateTaskDetailsRequest(seed.id, "Op1", null, ProductionTaskPriority.HIGH, null)
                            )
                            "changeTaskStatus" -> repo.changeTaskStatus(
                                ChangeTaskStatusRequest(seed.id, ProductionTaskStatus.IN_PROGRESS)
                            )
                            "assignUser" -> repo.assignUser(
                                AssignTaskUserRequest(seed.id, h.cashierEmpId, replaceExistingActiveAssignments = false)
                            )
                            else -> repo.assignUser(
                                AssignTaskUserRequest(seed.id, h.cashierEmpId, replaceExistingActiveAssignments = false)
                            )
                        }
                    }

                    val leaseTwoAcquired = CompletableDeferred<Unit>()
                    val observerJob = launch(start = CoroutineStart.UNDISPATCHED) {
                        coordinator.maintenanceState.collect { st ->
                            if (st.activeOperationCount == 2) leaseTwoAcquired.complete(Unit)
                        }
                    }
                    try {
                        assertTrue(op1Entered.await(10, TimeUnit.SECONDS))
                        assertEquals(1, coordinator.activeOperationCount)

                        // Resume op2 onto Dispatchers.IO -> it MUST acquire DB lease #2 BEFORE blocking on writeMutex!
                        Dispatchers.IO.dispatch(EmptyCoroutineContext, op2Runnable.get()!!)
                        leaseTwoAcquired.await()
                        assertEquals(
                            "Op2 on $mutLabel must acquire DB lease #2 before suspending on writeMutex",
                            2,
                            coordinator.activeOperationCount
                        )

                        releaseOp1.countDown()
                        op1Job.await()
                        op2Job.await()
                        assertEquals(0, coordinator.activeOperationCount)
                        assertEquals(0, h.sessionStore.activeMutationLeaseCount())
                    } finally {
                        observerJob.cancel()
                        pauseOp1.set(false)
                        releaseOp1.countDown()
                    }
                }
            }
        }
    }

    @Test
    fun `M6_01B_17_cancellation_pre_io_writeMutex_queue_and_mid_transaction_releases_all_leases_and_rolls_back`() = runBlocking {
        withTimeout(25_000L) {
            // 1. Pre-IO cancellation on ALL 8 operations releases session lease with 0 DB leases and 0 SQL
            run {
                val sqlCount = AtomicInteger(0)
                val db = createInMemoryDb { sql ->
                    if (!isIgnoredRoomNoise(sql.trim().uppercase())) sqlCount.incrementAndGet()
                }
                createHarness(db).use { h ->
                    h.seedStandardTenants()
                    suspend fun verifyPreIoCancel(label: String, block: suspend (ProductionTaskRepositoryImpl) -> Unit) {
                        val dispatchEntered = CompletableDeferred<Unit>()
                        val pendingDispatch = AtomicReference<Runnable?>(null)
                        val pausedDispatcher = object : CoroutineDispatcher() {
                            override fun dispatch(context: CoroutineContext, block: Runnable) {
                                pendingDispatch.set(block)
                                dispatchEntered.complete(Unit)
                            }
                        }
                        val coord = DatabaseOperationCoordinator(isMainThread = { false })
                        val repo = ProductionTaskRepositoryImpl(
                            database = db,
                            sessionStore = h.sessionStore,
                            databaseOperationCoordinator = coord,
                            payloadHasher = h.payloadHasher,
                            ioDispatcher = pausedDispatcher
                        )
                        val beforeSql = sqlCount.get()
                        val job = launch(start = CoroutineStart.UNDISPATCHED) { block(repo) }
                        dispatchEntered.await()
                        assertEquals("Session lease must be held pre-IO for $label", 1, h.sessionStore.activeMutationLeaseCount())
                        assertEquals("DB lease must not be acquired pre-IO for $label", 0, coord.activeOperationCount)

                        job.cancel()
                        pendingDispatch.get()?.run()
                        job.join()
                        assertTrue("$label should be cancelled", job.isCancelled)
                        assertEquals("Session lease leaked for $label", 0, h.sessionStore.activeMutationLeaseCount())
                        assertEquals("DB lease leaked for $label", 0, coord.activeOperationCount)
                        assertEquals("Zero SQL expected for cancelled $label", beforeSql, sqlCount.get())
                    }

                    verifyPreIoCancel("createTask") { it.createTask(validCreateRequest("k-pre-io")) }
                    verifyPreIoCancel("getTask") { it.getTask("task-x") }
                    verifyPreIoCancel("listTasks") { it.listTasks() }
                    verifyPreIoCancel("listTasksForAssignee") { it.listTasksForAssignee(h.productionEmpId) }
                    verifyPreIoCancel("updateTaskDetails") {
                        it.updateTaskDetails(UpdateTaskDetailsRequest("task-x", "T", null, ProductionTaskPriority.NORMAL, null))
                    }
                    verifyPreIoCancel("changeTaskStatus") {
                        it.changeTaskStatus(ChangeTaskStatusRequest("task-x", ProductionTaskStatus.IN_PROGRESS))
                    }
                    verifyPreIoCancel("assignUser") {
                        it.assignUser(AssignTaskUserRequest("task-x", h.productionEmpId))
                    }
                    verifyPreIoCancel("removeAssignee") {
                        it.removeAssignee(RemoveTaskAssigneeRequest("task-x", h.productionEmpId))
                    }
                }
            }

            // 2. Cancellation while queued on writeMutex releases op2's DB lease immediately without blocking op1
            run {
                val coord = DatabaseOperationCoordinator(isMainThread = { false })
                val op1Entered = CountDownLatch(1)
                val releaseOp1 = CountDownLatch(1)
                val pauseOp1 = AtomicBoolean(false)
                val db = createInMemoryDb()
                createHarness(db).use { h ->
                    h.seedStandardTenants()
                    val dispatchCounter = AtomicInteger(0)
                    val op2DispatchEntered = CompletableDeferred<Unit>()
                    val op2Runnable = AtomicReference<Runnable?>(null)

                    val sharedRepo = ProductionTaskRepositoryImpl(
                        database = db,
                        sessionStore = h.sessionStore,
                        databaseOperationCoordinator = coord,
                        payloadHasher = h.payloadHasher,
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
                        sharedRepo.createTask(validCreateRequest("k-cancel-queue"))
                    }
                    op2DispatchEntered.await()

                    pauseOp1.set(true)
                    val op1Job = async(Dispatchers.IO) {
                        sharedRepo.createTask(validCreateRequest("k-op1-holds-mutex"))
                    }
                    val leaseTwoAcquired = CompletableDeferred<Unit>()
                    val leaseTwoReleased = CompletableDeferred<Unit>()
                    val observerJob = launch(start = CoroutineStart.UNDISPATCHED) {
                        coord.maintenanceState.collect { st ->
                            if (st.activeOperationCount == 2) {
                                leaseTwoAcquired.complete(Unit)
                            } else if (leaseTwoAcquired.isCompleted && st.activeOperationCount == 1) {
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
                        assertTrue(op1Job.await() is TaskCreateResult.Created)
                        op2Job.join()
                        assertTrue(op2Job.isCancelled)
                        assertEquals(null, db.taskDao().getByIdempotencyKeySync(h.bizAId, "k-cancel-queue"))
                        assertEquals(0, coord.activeOperationCount)
                        assertEquals(0, h.sessionStore.activeMutationLeaseCount())
                    } finally {
                        observerJob.cancel()
                        pauseOp1.set(false)
                        releaseOp1.countDown()
                    }
                }
            }

            // 3. Mid-transaction cancellation during createTask (after task + assignee inserts, before TASK_CREATED audit)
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
                    val repo = ProductionTaskRepositoryImpl(
                        database = db,
                        sessionStore = h.sessionStore,
                        databaseOperationCoordinator = coord,
                        payloadHasher = h.payloadHasher,
                        ioDispatcher = Dispatchers.IO,
                        utcTimeProvider = { h.clockMillis.get() },
                        uuidGenerator = {
                            // 1 = taskId, 2 = assigneeId, 3 = TASK_ASSIGNED audit, 4 = TASK_CREATED audit
                            if (pauseOnAuditUuid.get() && uuidStep.incrementAndGet() == 4) {
                                pauseOnAuditUuid.set(false)
                                uuidEntered.countDown()
                                check(releaseUuid.await(15, TimeUnit.SECONDS)) { "Timed out in createTask mid-tx" }
                                if (opJobRef.get()?.isCancelled == true) {
                                    throw CancellationException("cancel-mid-createTask")
                                }
                            }
                            UUID.randomUUID().toString()
                        }
                    )

                    val auditsBefore = db.auditLogDao().countByBusinessIdSync(h.bizAId)
                    uuidStep.set(0)
                    pauseOnAuditUuid.set(true)
                    val opJob = launch(Dispatchers.IO) {
                        repo.createTask(
                            CreateProductionTaskRequest(
                                idempotencyKey = "k-mid-tx-cancel",
                                taskType = ProductionTaskType.PRODUCTION,
                                taskScope = ProductionTaskScope.GENERAL,
                                title = "Cancelled Mid Tx",
                                initialAssigneeUserId = h.productionEmpId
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

                        // Full rollback verified
                        assertEquals(null, db.taskDao().getByIdempotencyKeySync(h.bizAId, "k-mid-tx-cancel"))
                        assertTrue(db.taskAssigneeDao().listActiveByUserSync(h.bizAId, h.productionEmpId).isEmpty())
                        assertEquals(auditsBefore, db.auditLogDao().countByBusinessIdSync(h.bizAId))

                        // Subsequent write with same idempotencyKey succeeds cleanly
                        val followUp = repo.createTask(validCreateRequest("k-mid-tx-cancel"))
                        assertTrue("Expected followUp Created, got $followUp", followUp is TaskCreateResult.Created)
                    } finally {
                        pauseOnAuditUuid.set(false)
                        releaseUuid.countDown()
                    }
                }
            }
        }
    }

    @Test
    fun `M6_01B_17_database_and_runtime_errors_map_to_DatabaseError_and_release_all_leases_and_mutex`() = runBlocking {
        withTimeout(15_000L) {
            // Closed DB maps reads & mutations to DatabaseError and releases all leases/mutex
            val coord = DatabaseOperationCoordinator(isMainThread = { false })
            val closedDb = createInMemoryDb()
            val closedSession = ProcessAuthSessionStore().apply {
                markAuthenticated("biz-err", "owner-err", role = UserRole.OWNER)
            }
            closedDb.close()
            val closedRepo = ProductionTaskRepositoryImpl(
                database = closedDb,
                sessionStore = closedSession,
                databaseOperationCoordinator = coord,
                ioDispatcher = Dispatchers.IO
            )
            assertTrue(closedRepo.createTask(validCreateRequest("k-err-1")) is TaskCreateResult.DatabaseError)
            assertTrue(closedRepo.getTask("t-1") is TaskMutationResult.DatabaseError)
            assertTrue(closedRepo.listTasks() is TaskListResult.DatabaseError)
            assertTrue(closedRepo.listTasksForAssignee("u-1") is TaskListResult.DatabaseError)
            assertTrue(
                closedRepo.updateTaskDetails(UpdateTaskDetailsRequest("t-1", "T", null, ProductionTaskPriority.NORMAL, null))
                    is TaskMutationResult.DatabaseError
            )
            assertTrue(
                closedRepo.changeTaskStatus(ChangeTaskStatusRequest("t-1", ProductionTaskStatus.IN_PROGRESS))
                    is TaskMutationResult.DatabaseError
            )
            assertTrue(
                closedRepo.assignUser(AssignTaskUserRequest("t-1", "u-1")) is TaskMutationResult.DatabaseError
            )
            assertTrue(
                closedRepo.removeAssignee(RemoveTaskAssigneeRequest("t-1", "u-1")) is TaskMutationResult.DatabaseError
            )
            assertEquals(0, coord.activeOperationCount)
            assertEquals(0, closedSession.activeMutationLeaseCount())

            // Hashing exception outside DB lease maps to DatabaseError without leaking session lease
            val throwHashDb = createInMemoryDb()
            createHarness(throwHashDb).use { h ->
                h.seedStandardTenants()
                val badJcs = object : H2JcsCanonicalizer {
                    override fun canonicalize(rawJson: String): H2VerificationResult<ByteArray> =
                        error("hash failure")

                    override fun canonicalizeToString(rawJson: String): H2VerificationResult<String> =
                        error("hash failure")
                }
                val hashErrRepo = ProductionTaskRepositoryImpl(
                    database = throwHashDb,
                    sessionStore = h.sessionStore,
                    databaseOperationCoordinator = coord,
                    payloadHasher = DomainCCanonicalPayloadHasher(badJcs),
                    ioDispatcher = Dispatchers.IO
                )
                assertTrue(hashErrRepo.createTask(validCreateRequest("k-hash-err")) is TaskCreateResult.DatabaseError)
                assertEquals(0, coord.activeOperationCount)
                assertEquals(0, h.sessionStore.activeMutationLeaseCount())
            }

            // Runtime exception inside utcTimeProvider during mutation releases writeMutex + DB lease + session lease
            val mutErrDb = createInMemoryDb()
            createHarness(mutErrDb).use { h ->
                h.seedStandardTenants()
                val throwClock = AtomicBoolean(false)
                val repo = ProductionTaskRepositoryImpl(
                    database = mutErrDb,
                    sessionStore = h.sessionStore,
                    databaseOperationCoordinator = coord,
                    payloadHasher = h.payloadHasher,
                    ioDispatcher = Dispatchers.IO,
                    utcTimeProvider = {
                        if (throwClock.compareAndSet(true, false)) {
                            throw IllegalStateException("Simulated clock failure")
                        }
                        h.clockMillis.get()
                    }
                )
                val created = (repo.createTask(validCreateRequest("k-mut-err-seed")) as TaskCreateResult.Created).task

                throwClock.set(true)
                val errCreate = repo.createTask(validCreateRequest("k-mut-err-fail"))
                assertTrue(errCreate is TaskCreateResult.DatabaseError)
                assertEquals(0, coord.activeOperationCount)
                assertEquals(0, h.sessionStore.activeMutationLeaseCount())

                throwClock.set(true)
                val errMut = repo.changeTaskStatus(ChangeTaskStatusRequest(created.id, ProductionTaskStatus.IN_PROGRESS))
                assertTrue(errMut is TaskMutationResult.DatabaseError)
                assertEquals(0, coord.activeOperationCount)
                assertEquals(0, h.sessionStore.activeMutationLeaseCount())

                // Mutex and leases still usable afterwards
                val ok = repo.changeTaskStatus(ChangeTaskStatusRequest(created.id, ProductionTaskStatus.IN_PROGRESS))
                assertTrue(ok is TaskMutationResult.Success)
                assertEquals(ProductionTaskStatus.IN_PROGRESS, (ok as TaskMutationResult.Success).task.status)
            }
        }
    }

    @Test
    fun `M6_01B_17_atomicity_of_task_assignee_and_audit_log_on_mid_transaction_failure`() = runBlocking {
        withTimeout(15_000L) {
            val coordinator = DatabaseOperationCoordinator(isMainThread = { false })
            val db = createInMemoryDb()
            createHarness(db).use { h ->
                h.seedStandardTenants()
                val failOnStep = AtomicInteger(0)
                val uuidStep = AtomicInteger(0)
                val repo = ProductionTaskRepositoryImpl(
                    database = db,
                    sessionStore = h.sessionStore,
                    databaseOperationCoordinator = coordinator,
                    payloadHasher = h.payloadHasher,
                    ioDispatcher = Dispatchers.IO,
                    utcTimeProvider = { h.clockMillis.get() },
                    uuidGenerator = {
                        val step = uuidStep.incrementAndGet()
                        if (failOnStep.get() == step) {
                            throw IllegalStateException("Simulated atomic failure at step $step")
                        }
                        UUID.randomUUID().toString()
                    }
                )

                val auditsBefore = db.auditLogDao().countByBusinessIdSync(h.bizAId)

                // 1. createTask with initialAssignee fails at step 3 (TASK_ASSIGNED audit) -> rolls back task & assignee
                uuidStep.set(0)
                failOnStep.set(3)
                val failCreate1 = repo.createTask(
                    CreateProductionTaskRequest(
                        idempotencyKey = "k-atom-1",
                        taskType = ProductionTaskType.PRODUCTION,
                        taskScope = ProductionTaskScope.GENERAL,
                        title = "Rollback Step 3",
                        initialAssigneeUserId = h.productionEmpId
                    )
                )
                assertTrue(failCreate1 is TaskCreateResult.DatabaseError)
                assertEquals(null, db.taskDao().getByIdempotencyKeySync(h.bizAId, "k-atom-1"))
                assertTrue(db.taskAssigneeDao().listActiveByUserSync(h.bizAId, h.productionEmpId).isEmpty())
                assertEquals(auditsBefore, db.auditLogDao().countByBusinessIdSync(h.bizAId))

                // 2. createTask with initialAssignee fails at step 4 (TASK_CREATED audit) -> rolls back task, assignee, & TASK_ASSIGNED audit
                uuidStep.set(0)
                failOnStep.set(4)
                val failCreate2 = repo.createTask(
                    CreateProductionTaskRequest(
                        idempotencyKey = "k-atom-1",
                        taskType = ProductionTaskType.PRODUCTION,
                        taskScope = ProductionTaskScope.GENERAL,
                        title = "Rollback Step 4",
                        initialAssigneeUserId = h.productionEmpId
                    )
                )
                assertTrue(failCreate2 is TaskCreateResult.DatabaseError)
                assertEquals(null, db.taskDao().getByIdempotencyKeySync(h.bizAId, "k-atom-1"))
                assertTrue(db.taskAssigneeDao().listActiveByUserSync(h.bizAId, h.productionEmpId).isEmpty())
                assertEquals(auditsBefore, db.auditLogDao().countByBusinessIdSync(h.bizAId))

                // Now succeed cleanly
                failOnStep.set(0)
                val created = (repo.createTask(
                    CreateProductionTaskRequest(
                        idempotencyKey = "k-atom-1",
                        taskType = ProductionTaskType.PRODUCTION,
                        taskScope = ProductionTaskScope.GENERAL,
                        title = "Atomic Success",
                        initialAssigneeUserId = h.productionEmpId
                    )
                ) as TaskCreateResult.Created).task
                val auditsAfterCreate = db.auditLogDao().countByBusinessIdSync(h.bizAId)
                assertEquals(auditsBefore + 2, auditsAfterCreate)

                // 3. assignUser(replaceExisting = true) fails at step 2 (TASK_ASSIGNED audit) -> old assignee stays ACTIVE!
                uuidStep.set(0)
                failOnStep.set(2)
                val failAssign = repo.assignUser(
                    AssignTaskUserRequest(created.id, h.cashierEmpId, replaceExistingActiveAssignments = true)
                )
                assertTrue(failAssign is TaskMutationResult.DatabaseError)
                val assigneesAfterFail = db.taskAssigneeDao().listByTaskSync(h.bizAId, created.id)
                assertEquals(1, assigneesAfterFail.size)
                assertEquals(h.productionEmpId, assigneesAfterFail.single().userId)
                assertEquals(TaskAssigneeStatus.ACTIVE.name, assigneesAfterFail.single().status)
                assertEquals(auditsAfterCreate, db.auditLogDao().countByBusinessIdSync(h.bizAId))

                // 4. changeTaskStatus(COMPLETED) fails at step 1 (TASK_STATUS_CHANGED audit) -> status stays PENDING & assignee ACTIVE!
                uuidStep.set(0)
                failOnStep.set(1)
                val failComplete = repo.changeTaskStatus(
                    ChangeTaskStatusRequest(created.id, ProductionTaskStatus.COMPLETED)
                )
                assertTrue(failComplete is TaskMutationResult.DatabaseError)
                assertEquals(ProductionTaskStatus.PENDING.name, db.taskDao().getByIdSync(h.bizAId, created.id)!!.status)
                assertEquals(
                    TaskAssigneeStatus.ACTIVE.name,
                    db.taskAssigneeDao().listByTaskSync(h.bizAId, created.id).single().status
                )
                assertEquals(auditsAfterCreate, db.auditLogDao().countByBusinessIdSync(h.bizAId))
                assertEquals(0, coordinator.activeOperationCount)
                assertEquals(0, h.sessionStore.activeMutationLeaseCount())
            }
        }
    }

    @Test
    fun `M6_01B_17_idempotency_concurrent_duplicates_and_payload_hash_equivalence`() = runBlocking {
        withTimeout(20_000L) {
            val coordinator = DatabaseOperationCoordinator(isMainThread = { false })
            val db = createInMemoryDb()
            createHarness(db).use { h ->
                h.seedStandardTenants()
                val order = h.createMixedOrder("ord-idem-1")
                val item1 = order.items.first()
                val stage1 = db.orderItemProductionStageDao().listByOrderItemSync(h.bizAId, item1.id).first()

                val repo = ProductionTaskRepositoryImpl(
                    database = db,
                    sessionStore = h.sessionStore,
                    databaseOperationCoordinator = coordinator,
                    payloadHasher = h.payloadHasher,
                    ioDispatcher = Dispatchers.IO,
                    utcTimeProvider = { h.clockMillis.get() }
                )

                // 1. Concurrent identical createTask requests -> 1 Created + 1 IdempotentReplay, single DB row & audit
                val sharedReq = CreateProductionTaskRequest(
                    idempotencyKey = "k-concurrent-same",
                    taskType = ProductionTaskType.PRODUCTION,
                    taskScope = ProductionTaskScope.PRODUCTION_STAGE,
                    orderId = order.id,
                    orderItemId = item1.id,
                    orderItemProductionStageId = stage1.id,
                    title = "  Cuci Tahap 1  ",
                    description = "  Catatan  ",
                    priority = ProductionTaskPriority.HIGH,
                    dueAtUtcMillis = h.clockMillis.get() + 3_600_000L,
                    initialAssigneeUserId = " ${h.productionEmpId} "
                )
                val gate = CompletableDeferred<Unit>()
                val d1 = async(Dispatchers.IO) {
                    gate.await()
                    repo.createTask(sharedReq)
                }
                val d2 = async(Dispatchers.IO) {
                    gate.await()
                    repo.createTask(sharedReq)
                }
                gate.complete(Unit)
                val r1 = d1.await()
                val r2 = d2.await()
                val results = listOf(r1, r2)
                assertEquals("Expected 1 Created, got $results", 1, results.count { it is TaskCreateResult.Created })
                assertEquals("Expected 1 IdempotentReplay, got $results", 1, results.count { it is TaskCreateResult.IdempotentReplay })

                val createdTask = (results.first { it is TaskCreateResult.Created } as TaskCreateResult.Created).task
                val replayedTask = (results.first { it is TaskCreateResult.IdempotentReplay } as TaskCreateResult.IdempotentReplay).task
                assertEquals(createdTask.id, replayedTask.id)
                assertEquals(1, db.taskDao().listByBusinessSync(h.bizAId, null, null, 100, 0).size)

                // Verify payloadHash matches pre-change direct invocation byte-for-byte
                val referenceHasher = DomainCCanonicalPayloadHasher(Rfc8785JcsCanonicalizer())
                val expectedHash = referenceHasher.hashTaskPayload(
                    businessId = h.bizAId,
                    taskType = ProductionTaskType.PRODUCTION,
                    taskScope = ProductionTaskScope.PRODUCTION_STAGE,
                    orderId = order.id,
                    orderItemId = item1.id,
                    orderItemProductionStageId = stage1.id,
                    incidentId = null,
                    title = "Cuci Tahap 1",
                    description = "Catatan",
                    priority = ProductionTaskPriority.HIGH,
                    dueAtUtcMillis = h.clockMillis.get() + 3_600_000L,
                    initialAssigneeUserId = h.productionEmpId
                )
                assertEquals(expectedHash, createdTask.payloadHash)
                assertEquals(expectedHash, db.taskDao().getByIdSync(h.bizAId, createdTask.id)!!.payloadHash)

                // 2. Concurrent different payload with same key -> 1 Created + 1 IdempotencyConflict
                val cGate = CompletableDeferred<Unit>()
                val c1 = async(Dispatchers.IO) {
                    cGate.await()
                    repo.createTask(validCreateRequest("k-concurrent-diff").copy(title = "Payload Satu"))
                }
                val c2 = async(Dispatchers.IO) {
                    cGate.await()
                    repo.createTask(validCreateRequest("k-concurrent-diff").copy(title = "Payload Dua"))
                }
                cGate.complete(Unit)
                val cr1 = c1.await()
                val cr2 = c2.await()
                val cResults = listOf(cr1, cr2)
                assertEquals("Expected 1 Created, got $cResults", 1, cResults.count { it is TaskCreateResult.Created })
                assertEquals(
                    "Expected 1 IdempotencyConflict, got $cResults",
                    1,
                    cResults.count { it is TaskCreateResult.IdempotencyConflict }
                )

                // 3. Verify hash equivalence across GENERAL, ORDER, ORDER_ITEM scopes too
                val orderTask = (repo.createTask(
                    CreateProductionTaskRequest(
                        idempotencyKey = "k-hash-order",
                        taskType = ProductionTaskType.HANDOVER,
                        taskScope = ProductionTaskScope.ORDER,
                        orderId = order.id,
                        title = "Siap Serah"
                    )
                ) as TaskCreateResult.Created).task
                assertEquals(
                    referenceHasher.hashTaskPayload(
                        businessId = h.bizAId,
                        taskType = ProductionTaskType.HANDOVER,
                        taskScope = ProductionTaskScope.ORDER,
                        orderId = order.id,
                        orderItemId = null,
                        orderItemProductionStageId = null,
                        incidentId = null,
                        title = "Siap Serah",
                        description = null,
                        priority = ProductionTaskPriority.NORMAL,
                        dueAtUtcMillis = null,
                        initialAssigneeUserId = null
                    ),
                    orderTask.payloadHash
                )
                assertEquals(0, coordinator.activeOperationCount)
                assertEquals(0, h.sessionStore.activeMutationLeaseCount())
            }
        }
    }

    @Test
    fun `M6_01B_17_permissions_session_invalidation_and_tenant_isolation_remain_intact`() = runBlocking {
        withTimeout(15_000L) {
            val coordinator = DatabaseOperationCoordinator(isMainThread = { false })
            val db = createInMemoryDb()
            createHarness(db).use { h ->
                h.seedStandardTenants()
                val repo = ProductionTaskRepositoryImpl(
                    database = db,
                    sessionStore = h.sessionStore,
                    databaseOperationCoordinator = coordinator,
                    payloadHasher = h.payloadHasher,
                    ioDispatcher = Dispatchers.IO,
                    utcTimeProvider = { h.clockMillis.get() }
                )

                val taskA = (repo.createTask(
                    CreateProductionTaskRequest(
                        idempotencyKey = "k-auth-seed",
                        taskType = ProductionTaskType.PRODUCTION,
                        taskScope = ProductionTaskScope.GENERAL,
                        title = "Tenant A Task",
                        initialAssigneeUserId = h.productionEmpId
                    )
                ) as TaskCreateResult.Created).task

                // 1. Cashier preset has PRODUCTION_QUEUE_VIEW (reads succeed) but lacks PRODUCTION_TASK_MANAGE (mutations denied)
                h.switchToCashierEmployee()
                assertTrue(repo.getTask(taskA.id) is TaskMutationResult.Success)
                assertTrue(repo.listTasks() is TaskListResult.Success)
                assertTrue(repo.listTasksForAssignee(h.productionEmpId) is TaskListResult.Success)

                assertEquals(
                    ProductionAuthFailureReason.PERMISSION_DENIED,
                    (repo.createTask(validCreateRequest("k-cashier")) as TaskCreateResult.AuthorizationFailure).reason
                )
                assertEquals(
                    ProductionAuthFailureReason.PERMISSION_DENIED,
                    (repo.updateTaskDetails(
                        UpdateTaskDetailsRequest(taskA.id, "X", null, ProductionTaskPriority.LOW, null)
                    ) as TaskMutationResult.AuthorizationFailure).reason
                )
                assertEquals(
                    ProductionAuthFailureReason.PERMISSION_DENIED,
                    (repo.changeTaskStatus(
                        ChangeTaskStatusRequest(taskA.id, ProductionTaskStatus.IN_PROGRESS)
                    ) as TaskMutationResult.AuthorizationFailure).reason
                )
                assertEquals(
                    ProductionAuthFailureReason.PERMISSION_DENIED,
                    (repo.assignUser(AssignTaskUserRequest(taskA.id, h.productionEmpId)) as TaskMutationResult.AuthorizationFailure).reason
                )
                assertEquals(
                    ProductionAuthFailureReason.PERMISSION_DENIED,
                    (repo.removeAssignee(RemoveTaskAssigneeRequest(taskA.id, h.productionEmpId)) as TaskMutationResult.AuthorizationFailure).reason
                )

                // Revoking PRODUCTION_QUEUE_VIEW denies all 3 read operations with PERMISSION_DENIED
                h.grantPermission(h.cashierEmpId, PermissionCode.PRODUCTION_QUEUE_VIEW, allowed = false)
                assertEquals(
                    ProductionAuthFailureReason.PERMISSION_DENIED,
                    (repo.getTask(taskA.id) as TaskMutationResult.AuthorizationFailure).reason
                )
                assertEquals(
                    ProductionAuthFailureReason.PERMISSION_DENIED,
                    (repo.listTasks() as TaskListResult.AuthorizationFailure).reason
                )
                assertEquals(
                    ProductionAuthFailureReason.PERMISSION_DENIED,
                    (repo.listTasksForAssignee(h.productionEmpId) as TaskListResult.AuthorizationFailure).reason
                )

                // Production employee has PRODUCTION_QUEUE_VIEW & PRODUCTION_TASK_MANAGE via PRODUCTION_PRESET_CODES
                h.switchToProductionEmployee()
                assertTrue(repo.getTask(taskA.id) is TaskMutationResult.Success)
                assertTrue(repo.listTasks() is TaskListResult.Success)
                assertTrue(repo.createTask(validCreateRequest("k-prod-ok")) is TaskCreateResult.Created)

                // 2. Tenant B isolation: Owner B cannot access or mutate Tenant A's task
                h.switchToOwnerB()
                assertTrue(repo.getTask(taskA.id) is TaskMutationResult.NotFound)
                assertTrue((repo.listTasks() as TaskListResult.Success).tasks.isEmpty())
                assertTrue((repo.listTasksForAssignee(h.productionEmpId) as TaskListResult.Success).tasks.isEmpty())
                assertTrue(
                    repo.updateTaskDetails(
                        UpdateTaskDetailsRequest(taskA.id, "Cross", null, ProductionTaskPriority.LOW, null)
                    ) is TaskMutationResult.NotFound
                )
                assertTrue(
                    repo.changeTaskStatus(
                        ChangeTaskStatusRequest(taskA.id, ProductionTaskStatus.COMPLETED)
                    ) is TaskMutationResult.NotFound
                )
                assertTrue(
                    repo.assignUser(AssignTaskUserRequest(taskA.id, h.ownerBId)) is TaskMutationResult.NotFound
                )
                assertTrue(
                    repo.removeAssignee(RemoveTaskAssigneeRequest(taskA.id, h.productionEmpId)) is TaskMutationResult.NotFound
                )

                // 3. Session invalidation pre-IO (CLEARED and REPLACED)
                h.switchToOwnerA()
                suspend fun verifyInvalidated(clearSession: Boolean, call: suspend (ProductionTaskRepositoryImpl) -> Any) {
                    val dispatchEntered = CompletableDeferred<Unit>()
                    val pending = AtomicReference<Runnable?>(null)
                    val pausedRepo = ProductionTaskRepositoryImpl(
                        database = db,
                        sessionStore = h.sessionStore,
                        databaseOperationCoordinator = coordinator,
                        payloadHasher = h.payloadHasher,
                        ioDispatcher = object : CoroutineDispatcher() {
                            override fun dispatch(context: CoroutineContext, block: Runnable) {
                                pending.set(block)
                                dispatchEntered.complete(Unit)
                            }
                        }
                    )
                    val deferred = async(start = CoroutineStart.UNDISPATCHED) { call(pausedRepo) }
                    dispatchEntered.await()
                    if (clearSession) {
                        h.sessionStore.clear()
                    } else {
                        h.switchToOwnerB()
                    }
                    Dispatchers.IO.dispatch(EmptyCoroutineContext, pending.get()!!)
                    val res = deferred.await()
                    val expectedReason = if (clearSession) {
                        ProductionAuthFailureReason.UNAUTHENTICATED_SESSION
                    } else {
                        ProductionAuthFailureReason.INVALID_SESSION
                    }
                    when (res) {
                        is TaskCreateResult.AuthorizationFailure -> assertEquals(expectedReason, res.reason)
                        is TaskMutationResult.AuthorizationFailure -> assertEquals(expectedReason, res.reason)
                        is TaskListResult.AuthorizationFailure -> assertEquals(expectedReason, res.reason)
                        else -> fail("Expected AuthorizationFailure($expectedReason), got $res")
                    }
                    h.switchToOwnerA()
                }
                verifyInvalidated(clearSession = true) { it.getTask(taskA.id) }
                verifyInvalidated(clearSession = false) { it.createTask(validCreateRequest("k-replaced-sess")) }

                // 4. Unauthenticated session & invalid session shape
                h.sessionStore.clear()
                assertEquals(
                    ProductionAuthFailureReason.UNAUTHENTICATED_SESSION,
                    (repo.listTasks() as TaskListResult.AuthorizationFailure).reason
                )
                h.sessionStore.markAuthenticated("   ", h.ownerAId, UserRole.OWNER)
                assertEquals(
                    ProductionAuthFailureReason.INVALID_SESSION,
                    (repo.createTask(validCreateRequest("k-bad-shape")) as TaskCreateResult.AuthorizationFailure).reason
                )
                assertEquals(0, coordinator.activeOperationCount)
                assertEquals(0, h.sessionStore.activeMutationLeaseCount())
            }
        }
    }

    @Test
    fun `M6_01B_17_pagination_bounds_and_input_validation_and_terminal_rules`() = runBlocking {
        withTimeout(15_000L) {
            val coordinator = DatabaseOperationCoordinator(isMainThread = { false })
            val db = createInMemoryDb()
            createHarness(db).use { h ->
                h.seedStandardTenants()
                val order = h.createMixedOrder("ord-page")
                val repo = ProductionTaskRepositoryImpl(
                    database = db,
                    sessionStore = h.sessionStore,
                    databaseOperationCoordinator = coordinator,
                    payloadHasher = h.payloadHasher,
                    ioDispatcher = Dispatchers.IO,
                    utcTimeProvider = { h.clockMillis.addAndGet(1_000L) }
                )

                // Seed 5 tasks assigned to productionEmpId with distinct timestamps
                val createdIds = (1..5).map { idx ->
                    (repo.createTask(
                        CreateProductionTaskRequest(
                            idempotencyKey = "k-page-$idx",
                            taskType = ProductionTaskType.PRODUCTION,
                            taskScope = if (idx <= 2) ProductionTaskScope.ORDER else ProductionTaskScope.GENERAL,
                            orderId = if (idx <= 2) order.id else null,
                            title = "Task $idx",
                            initialAssigneeUserId = h.productionEmpId
                        )
                    ) as TaskCreateResult.Created).task.id
                }

                // Pagination bounds: limit <= 0 coerced to 1, negative offset coerced to 0
                val clampedLow = repo.listTasks(limit = 0, offset = -5) as TaskListResult.Success
                assertEquals(1, clampedLow.tasks.size)

                val page2 = repo.listTasks(limit = 2, offset = 2) as TaskListResult.Success
                assertEquals(2, page2.tasks.size)

                val clampedHigh = repo.listTasks(limit = 999, offset = 0) as TaskListResult.Success
                assertEquals(5, clampedHigh.tasks.size)

                val orderFiltered = repo.listTasks(orderIdFilter = order.id) as TaskListResult.Success
                assertEquals(2, orderFiltered.tasks.size)

                val assigneeBlank = repo.listTasksForAssignee("   ") as TaskListResult.Success
                assertTrue(assigneeBlank.tasks.isEmpty())

                val assigneeClamped = repo.listTasksForAssignee(h.productionEmpId, limit = -1, offset = -3) as TaskListResult.Success
                assertEquals(1, assigneeClamped.tasks.size)

                val assigneePage = repo.listTasksForAssignee(h.productionEmpId, limit = 2, offset = 1) as TaskListResult.Success
                assertEquals(2, assigneePage.tasks.size)

                // Input validations & terminal status rules
                assertTrue(repo.createTask(validCreateRequest("   ")) is TaskCreateResult.ValidationFailure)
                assertTrue(repo.createTask(validCreateRequest("k-blank-t").copy(title = "  ")) is TaskCreateResult.ValidationFailure)
                assertTrue(repo.createTask(validCreateRequest("k-neg-due").copy(dueAtUtcMillis = -1L)) is TaskCreateResult.ValidationFailure)
                assertTrue(repo.getTask("   ") is TaskMutationResult.NotFound)
                assertTrue(
                    repo.updateTaskDetails(
                        UpdateTaskDetailsRequest(createdIds.first(), "  ", null, ProductionTaskPriority.NORMAL, null)
                    ) is TaskMutationResult.ValidationFailure
                )

                // Complete task -> terminal status rejects updateDetails, reopen, assignUser
                val targetId = createdIds.first()
                assertTrue(
                    repo.changeTaskStatus(ChangeTaskStatusRequest(targetId, ProductionTaskStatus.COMPLETED))
                        is TaskMutationResult.Success
                )
                assertTrue(
                    repo.updateTaskDetails(
                        UpdateTaskDetailsRequest(targetId, "Blocked", null, ProductionTaskPriority.HIGH, null)
                    ) is TaskMutationResult.StateConflict
                )
                assertTrue(
                    repo.changeTaskStatus(ChangeTaskStatusRequest(targetId, ProductionTaskStatus.IN_PROGRESS))
                        is TaskMutationResult.StateConflict
                )
                assertTrue(
                    repo.assignUser(AssignTaskUserRequest(targetId, h.cashierEmpId))
                        is TaskMutationResult.StateConflict
                )
                assertEquals(0, coordinator.activeOperationCount)
                assertEquals(0, h.sessionStore.activeMutationLeaseCount())
            }
        }
    }

    @Test
    fun `M6_01B_17_FIX_no_hashing_in_db_lease_or_transaction_and_business_mismatch_rejected`() = runBlocking {
        withTimeout(20_000L) {
            val coordinator = DatabaseOperationCoordinator(isMainThread = { false })
            val db = createInMemoryDb()
            createHarness(db).use { h ->
                h.seedStandardTenants()
                val hashSnapshots = Collections.synchronizedList(mutableListOf<Triple<Int, Boolean, String>>())
                val onHashHook = AtomicReference<(() -> Unit)?>(null)
                val ioThreadNamePrefix = "m6-fix-io-"
                val customIo = Executor { runnable ->
                    Thread(runnable, "$ioThreadNamePrefix${System.nanoTime()}").start()
                }
                val ioDispatcher = object : CoroutineDispatcher() {
                    override fun dispatch(context: CoroutineContext, block: Runnable) {
                        customIo.execute(block)
                    }
                }

                val spyJcs = object : H2JcsCanonicalizer {
                    private val delegate = Rfc8785JcsCanonicalizer()
                    private fun recordAndHook() {
                        hashSnapshots.add(
                            Triple(
                                coordinator.activeOperationCount,
                                db.inTransaction(),
                                Thread.currentThread().name
                            )
                        )
                        onHashHook.getAndSet(null)?.invoke()
                    }

                    override fun canonicalize(rawJson: String): H2VerificationResult<ByteArray> {
                        recordAndHook()
                        return delegate.canonicalize(rawJson)
                    }

                    override fun canonicalizeToString(rawJson: String): H2VerificationResult<String> {
                        recordAndHook()
                        return delegate.canonicalizeToString(rawJson)
                    }
                }

                val repo = ProductionTaskRepositoryImpl(
                    database = db,
                    sessionStore = h.sessionStore,
                    databaseOperationCoordinator = coordinator,
                    payloadHasher = DomainCCanonicalPayloadHasher(spyJcs),
                    ioDispatcher = ioDispatcher,
                    utcTimeProvider = { h.clockMillis.get() }
                )

                // 1. Unvalidated/nonexistent businessId in session -> hashed once outside lease/tx on IO dispatcher,
                // rejected as INVALID_SESSION in tx without rehashing or inserting any row
                h.sessionStore.markAuthenticated("nonexistent-biz", h.ownerAId, UserRole.OWNER)
                hashSnapshots.clear()
                val unknownBizRes = repo.createTask(validCreateRequest("k-fix-unknown-biz"))
                assertEquals(
                    ProductionAuthFailureReason.INVALID_SESSION,
                    (unknownBizRes as TaskCreateResult.AuthorizationFailure).reason
                )
                assertEquals(1, hashSnapshots.size)
                assertEquals(0, hashSnapshots.single().first)
                assertFalse(hashSnapshots.single().second)
                assertTrue(hashSnapshots.single().third.startsWith(ioThreadNamePrefix))
                assertTrue(db.taskDao().listByBusinessSync(h.bizAId, null, null, 100, 0).isEmpty())
                assertTrue(db.taskDao().listByBusinessSync("nonexistent-biz", null, null, 100, 0).isEmpty())

                // 2. Cross-tenant actor mismatch (bizB in session, actor belongs to bizA) -> hashed once outside lease/tx,
                // rejected in tx without rehashing or leaking rows
                h.sessionStore.markAuthenticated(h.bizBId, h.ownerAId, UserRole.OWNER)
                hashSnapshots.clear()
                val crossActorRes = repo.createTask(validCreateRequest("k-fix-cross-actor"))
                assertEquals(
                    ProductionAuthFailureReason.INVALID_SESSION,
                    (crossActorRes as TaskCreateResult.AuthorizationFailure).reason
                )
                assertEquals(1, hashSnapshots.size)
                assertEquals(0, hashSnapshots.single().first)
                assertFalse(hashSnapshots.single().second)
                assertTrue(db.taskDao().listByBusinessSync(h.bizBId, null, null, 100, 0).isEmpty())

                // 3. Session switched from Tenant A to Tenant B during hashing -> never rehashes in tx,
                // returns INVALID_SESSION, and Tenant B's own createTask uses Tenant B's hash (not Tenant A's!)
                h.switchToOwnerA()
                hashSnapshots.clear()
                onHashHook.set { h.switchToOwnerB() }
                val swappedRes = repo.createTask(validCreateRequest("k-fix-swapped").copy(title = "Shared Title"))
                assertEquals(
                    ProductionAuthFailureReason.INVALID_SESSION,
                    (swappedRes as TaskCreateResult.AuthorizationFailure).reason
                )
                assertEquals("Must hash only once outside lease and never rehash in tx", 1, hashSnapshots.size)
                assertEquals(0, hashSnapshots.single().first)
                assertFalse(hashSnapshots.single().second)
                assertTrue(db.taskDao().listByBusinessSync(h.bizAId, null, null, 100, 0).isEmpty())
                assertTrue(db.taskDao().listByBusinessSync(h.bizBId, null, null, 100, 0).isEmpty())

                // Now Owner B legitimately creates with the same key & title -> must store Tenant B's canonical hash
                hashSnapshots.clear()
                val bizBCreated = repo.createTask(validCreateRequest("k-fix-swapped").copy(title = "Shared Title"))
                assertTrue("Expected Created for Owner B, got $bizBCreated", bizBCreated is TaskCreateResult.Created)
                val referenceHasher = DomainCCanonicalPayloadHasher(Rfc8785JcsCanonicalizer())
                val expectedBizBHash = referenceHasher.hashTaskPayload(
                    businessId = h.bizBId,
                    taskType = ProductionTaskType.OTHER,
                    taskScope = ProductionTaskScope.GENERAL,
                    orderId = null,
                    orderItemId = null,
                    orderItemProductionStageId = null,
                    incidentId = null,
                    title = "Shared Title",
                    description = null,
                    priority = ProductionTaskPriority.NORMAL,
                    dueAtUtcMillis = null,
                    initialAssigneeUserId = null
                )
                assertEquals(expectedBizBHash, (bizBCreated as TaskCreateResult.Created).task.payloadHash)
                assertEquals(1, hashSnapshots.size)
                assertEquals(0, hashSnapshots.single().first)
                assertFalse(hashSnapshots.single().second)

                // 4. Tenant A replay & conflict still work accurately and never rehash inside DB lease or tx
                h.switchToOwnerA()
                hashSnapshots.clear()
                val bizACreated = repo.createTask(validCreateRequest("k-fix-swapped").copy(title = "Shared Title")) as TaskCreateResult.Created
                val bizAReplay = repo.createTask(validCreateRequest("k-fix-swapped").copy(title = "Shared Title"))
                val bizAConflict = repo.createTask(validCreateRequest("k-fix-swapped").copy(title = "Different Title"))
                assertTrue(bizAReplay is TaskCreateResult.IdempotentReplay)
                assertEquals(bizACreated.task.id, (bizAReplay as TaskCreateResult.IdempotentReplay).task.id)
                assertTrue(bizAConflict is TaskCreateResult.IdempotencyConflict)
                assertEquals(3, hashSnapshots.size)
                assertTrue(hashSnapshots.all { it.first == 0 && !it.second && it.third.startsWith(ioThreadNamePrefix) })

                // 5. Cancellation during payload hashing releases session lease without acquiring DB lease or writeMutex
                val hashEntered = CountDownLatch(1)
                val releaseHash = CountDownLatch(1)
                val cancelJobRef = AtomicReference<Job?>(null)
                onHashHook.set {
                    hashEntered.countDown()
                    check(releaseHash.await(10, TimeUnit.SECONDS)) { "Timed out paused in payloadHasher" }
                    if (cancelJobRef.get()?.isCancelled == true) {
                        throw CancellationException("cancel-during-hashing")
                    }
                }
                val cancelJob = launch(Dispatchers.IO) {
                    repo.createTask(validCreateRequest("k-fix-cancel-hash"))
                }
                cancelJobRef.set(cancelJob)
                try {
                    assertTrue(hashEntered.await(10, TimeUnit.SECONDS))
                    assertEquals(0, coordinator.activeOperationCount)
                    cancelJob.cancel(CancellationException("cancel-during-hashing"))
                    releaseHash.countDown()
                    cancelJob.join()
                    assertTrue(cancelJob.isCancelled)
                    assertEquals(0, coordinator.activeOperationCount)
                    assertEquals(0, h.sessionStore.activeMutationLeaseCount())
                    assertEquals(null, db.taskDao().getByIdempotencyKeySync(h.bizAId, "k-fix-cancel-hash"))

                    // Mutate right after cancellation to confirm writeMutex and leases are healthy
                    val afterCancel = repo.createTask(validCreateRequest("k-fix-cancel-hash"))
                    assertTrue(afterCancel is TaskCreateResult.Created)
                    assertEquals(0, coordinator.activeOperationCount)
                    assertEquals(0, h.sessionStore.activeMutationLeaseCount())
                } finally {
                    onHashHook.set(null)
                    releaseHash.countDown()
                }
            }
        }
    }

    private fun validCreateRequest(idempotencyKey: String) = CreateProductionTaskRequest(
        idempotencyKey = idempotencyKey,
        taskType = ProductionTaskType.OTHER,
        taskScope = ProductionTaskScope.GENERAL,
        title = "Tugas Produksi $idempotencyKey"
    )

    private fun createInMemoryDb(onSql: ((String) -> Unit)? = null): AppDatabase {
        val builder = Room.inMemoryDatabaseBuilder(context, AppDatabase::class.java)
            .allowMainThreadQueries()
            .setQueryExecutor { it.run() }
            .setTransactionExecutor { it.run() }
            .addCallback(AppDatabase.constraintCallback)
        if (onSql != null) {
            builder.setQueryCallback(
                object : androidx.room.RoomDatabase.QueryCallback {
                    override fun onQuery(sqlQuery: String, bindArgs: List<Any?>) {
                        onSql(sqlQuery)
                    }
                },
                Executor { it.run() }
            )
        }
        return builder.build()
    }

    private fun createHarness(db: AppDatabase): M4DomainCTestHarness = M4DomainCTestHarness(
        db = db,
        sessionStore = ProcessAuthSessionStore(),
        handoverPolicyStore = InMemoryHandoverPolicyStore(),
        clockMillis = AtomicLong(E13TestSigningFixture.utcMillis(2025, 3, 15, 10, 0, 0))
    )

    private fun isIgnoredRoomNoise(upperSql: String): Boolean =
        upperSql.isEmpty() ||
            upperSql.startsWith("PRAGMA") ||
            upperSql.startsWith("SELECT SQLITE_VERSION") ||
            upperSql.contains("ROOM_MASTER_TABLE") ||
            upperSql.contains("SQLITE_MASTER")

    private suspend fun assertThrowsMaintenanceInProgress(block: suspend () -> Any?) {
        try {
            val unexpected = block()
            fail("Expected DatabaseMaintenanceInProgressException, but returned $unexpected")
        } catch (_: DatabaseMaintenanceInProgressException) {
            // expected
        }
    }
}
