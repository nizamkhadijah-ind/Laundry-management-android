package com.nizamkhadijah.laundrymanagement.data.repository

import android.database.sqlite.SQLiteException
import com.nizamkhadijah.laundrymanagement.data.local.dao.RepositoryOnlyDomainCDaoWrite
import com.nizamkhadijah.laundrymanagement.data.local.database.AppDatabase
import com.nizamkhadijah.laundrymanagement.data.local.database.DatabaseOperationCoordinator
import com.nizamkhadijah.laundrymanagement.data.local.entity.TaskAssigneeEntity
import com.nizamkhadijah.laundrymanagement.data.local.entity.TaskEntity
import com.nizamkhadijah.laundrymanagement.domain.model.AuditAction
import com.nizamkhadijah.laundrymanagement.domain.model.AuditEntityType
import com.nizamkhadijah.laundrymanagement.domain.model.PermissionCode
import com.nizamkhadijah.laundrymanagement.domain.model.UserStatus
import com.nizamkhadijah.laundrymanagement.domain.production.AssignTaskUserRequest
import com.nizamkhadijah.laundrymanagement.domain.production.ChangeTaskStatusRequest
import com.nizamkhadijah.laundrymanagement.domain.production.CreateProductionTaskRequest
import com.nizamkhadijah.laundrymanagement.domain.production.DomainCCanonicalPayloadHasher
import com.nizamkhadijah.laundrymanagement.domain.production.ProductionAuthFailureReason
import com.nizamkhadijah.laundrymanagement.domain.production.ProductionTaskModel
import com.nizamkhadijah.laundrymanagement.domain.production.ProductionTaskRepository
import com.nizamkhadijah.laundrymanagement.domain.production.ProductionTaskScope
import com.nizamkhadijah.laundrymanagement.domain.production.ProductionTaskStatus
import com.nizamkhadijah.laundrymanagement.domain.production.RemoveTaskAssigneeRequest
import com.nizamkhadijah.laundrymanagement.domain.production.TaskAssigneeStatus
import com.nizamkhadijah.laundrymanagement.domain.production.TaskCreateResult
import com.nizamkhadijah.laundrymanagement.domain.production.TaskListResult
import com.nizamkhadijah.laundrymanagement.domain.production.TaskMutationResult
import com.nizamkhadijah.laundrymanagement.domain.production.UpdateTaskDetailsRequest
import com.nizamkhadijah.laundrymanagement.domain.security.LeaseExecutionResult
import com.nizamkhadijah.laundrymanagement.domain.security.ProcessAuthSessionStore
import com.nizamkhadijah.laundrymanagement.domain.security.SessionInvalidationReason
import java.util.UUID
import java.util.concurrent.Callable
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

/**
 * Room-backed [ProductionTaskRepository] coordinated via [DatabaseOperationCoordinator].
 *
 * Lock ordering contract:
 * - Read ([getTask], [listTasks], [listTasksForAssignee]):
 *   session lease -> IO dispatcher -> DB lease -> session verification -> Room transaction.
 * - Mutation ([createTask], [updateTaskDetails], [changeTaskStatus], [assignUser], [removeAssignee]):
 *   session lease -> IO dispatcher -> DB lease -> [writeMutex] -> session verification -> Room transaction.
 *
 * In [createTask], CPU-intensive RFC 8785 JCS + SHA-256 payload hashing via [payloadHasher]
 * runs on [ioDispatcher] outside any DB lease or [writeMutex], followed by full transactional
 * re-validation of actor/permission, idempotency key, target references, and assignee status before commit.
 */
@OptIn(RepositoryOnlyDomainCDaoWrite::class)
class ProductionTaskRepositoryImpl(
    private val database: AppDatabase,
    private val sessionStore: ProcessAuthSessionStore,
    private val databaseOperationCoordinator: DatabaseOperationCoordinator,
    private val payloadHasher: DomainCCanonicalPayloadHasher = DomainCCanonicalPayloadHasher(),
    private val ioDispatcher: CoroutineDispatcher = Dispatchers.IO,
    private val utcTimeProvider: () -> Long = { System.currentTimeMillis() },
    private val uuidGenerator: () -> String = { UUID.randomUUID().toString() }
) : ProductionTaskRepository {

    private val taskDao = database.taskDao()
    private val assigneeDao = database.taskAssigneeDao()
    private val orderDao = database.orderDao()
    private val stageDao = database.orderItemProductionStageDao()
    private val incidentDao = database.incidentDao()
    private val userDao = database.userDao()
    private val writeMutex = Mutex()

    override suspend fun createTask(request: CreateProductionTaskRequest): TaskCreateResult {
        val idempotencyKey = request.idempotencyKey.trim()
        if (idempotencyKey.isEmpty()) {
            return TaskCreateResult.ValidationFailure("idempotency_key", "Idempotency key tugas wajib diisi.")
        }
        val title = request.title.trim()
        if (title.isEmpty()) {
            return TaskCreateResult.ValidationFailure("title", "Judul tugas wajib diisi.")
        }
        val description = request.description?.trim()?.takeIf { it.isNotEmpty() }
        val orderId = request.orderId?.trim()?.takeIf { it.isNotEmpty() }
        val orderItemId = request.orderItemId?.trim()?.takeIf { it.isNotEmpty() }
        val stageId = request.orderItemProductionStageId?.trim()?.takeIf { it.isNotEmpty() }
        val incidentId = request.incidentId?.trim()?.takeIf { it.isNotEmpty() }
        val initialAssigneeId = request.initialAssigneeUserId?.trim()?.takeIf { it.isNotEmpty() }

        val scopeValidationError = validateExclusiveScopeTargets(
            scope = request.taskScope,
            orderId = orderId,
            orderItemId = orderItemId,
            stageId = stageId,
            incidentId = incidentId
        )
        if (scopeValidationError != null) {
            return scopeValidationError
        }
        if (request.dueAtUtcMillis != null && request.dueAtUtcMillis < 0L) {
            return TaskCreateResult.ValidationFailure("due_at", "Batas waktu tugas tidak valid.")
        }

        val lease = sessionStore.acquireMutationLease()
            ?: return TaskCreateResult.AuthorizationFailure(
                ProductionAuthFailureReason.UNAUTHENTICATED_SESSION,
                "Sesi pengguna tidak ditemukan."
            )

        return try {
            val session = lease.session
            if (DomainCRepositorySupport.isInvalidSessionShape(session)) {
                return TaskCreateResult.AuthorizationFailure(
                    ProductionAuthFailureReason.INVALID_SESSION,
                    "Sesi pengguna tidak valid."
                )
            }

            withContext(ioDispatcher) {
                coroutineContext.ensureActive()
                val hashedBusinessId = session.businessId.trim()
                val payloadHash = try {
                    payloadHasher.hashTaskPayload(
                        businessId = hashedBusinessId,
                        taskType = request.taskType,
                        taskScope = request.taskScope,
                        orderId = orderId,
                        orderItemId = orderItemId,
                        orderItemProductionStageId = stageId,
                        incidentId = incidentId,
                        title = title,
                        description = description,
                        priority = request.priority,
                        dueAtUtcMillis = request.dueAtUtcMillis,
                        initialAssigneeUserId = initialAssigneeId
                    )
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    return@withContext TaskCreateResult.DatabaseError(
                        "Terjadi kesalahan saat membuat tugas produksi.",
                        e
                    )
                }
                coroutineContext.ensureActive()

                databaseOperationCoordinator.withDatabaseOperation {
                    coroutineContext.ensureActive()
                    writeMutex.withLock {
                        coroutineContext.ensureActive()
                        try {
                            when (
                                val execution = sessionStore.executeWithVerifiedLease(lease) {
                                    database.runInTransaction(
                                        Callable {
                                            val auth = DomainCRepositorySupport.validateActorAndPermissionInTxSync(
                                                database = database,
                                                session = session,
                                                requiredAnyOfPermissions = setOf(PermissionCode.PRODUCTION_TASK_MANAGE)
                                            )
                                            if (auth is DomainCActorAuthResult.Denied) {
                                                return@Callable TaskCreateResult.AuthorizationFailure(auth.reason, auth.message)
                                            }
                                            val authorized = auth as DomainCActorAuthResult.Authorized
                                            val businessId = authorized.business.id
                                            val effectivePayloadHash = if (businessId == hashedBusinessId) {
                                                payloadHash
                                            } else {
                                                payloadHasher.hashTaskPayload(
                                                    businessId = businessId,
                                                    taskType = request.taskType,
                                                    taskScope = request.taskScope,
                                                    orderId = orderId,
                                                    orderItemId = orderItemId,
                                                    orderItemProductionStageId = stageId,
                                                    incidentId = incidentId,
                                                    title = title,
                                                    description = description,
                                                    priority = request.priority,
                                                    dueAtUtcMillis = request.dueAtUtcMillis,
                                                    initialAssigneeUserId = initialAssigneeId
                                                )
                                            }

                                            val existing = taskDao.getByIdempotencyKeySync(businessId, idempotencyKey)
                                            if (existing != null) {
                                                return@Callable if (existing.payloadHash == effectivePayloadHash) {
                                                    val assignees = assigneeDao.listByTaskSync(businessId, existing.id)
                                                    TaskCreateResult.IdempotentReplay(existing.toDomain(assignees))
                                                } else {
                                                    TaskCreateResult.IdempotencyConflict(
                                                        existingTaskId = existing.id,
                                                        message = "Idempotency key tugas sudah digunakan untuk payload berbeda."
                                                    )
                                                }
                                            }

                                        // Verify target reference belongs to the active business
                                        when (request.taskScope) {
                                            ProductionTaskScope.GENERAL -> Unit
                                            ProductionTaskScope.ORDER -> {
                                                if (orderDao.getByIdInBusinessSync(businessId, orderId!!) == null) {
                                                    return@Callable TaskCreateResult.ValidationFailure(
                                                        "order_id",
                                                        "Pesanan target tidak ditemukan pada usaha ini."
                                                    )
                                                }
                                            }
                                            ProductionTaskScope.ORDER_ITEM -> {
                                                val item = orderDao.getOrderItemByIdSync(businessId, orderItemId!!)
                                                    ?: return@Callable TaskCreateResult.ValidationFailure(
                                                        "order_item_id",
                                                        "Item pesanan target tidak ditemukan pada usaha ini."
                                                    )
                                                if (orderId != null && item.orderId != orderId) {
                                                    return@Callable TaskCreateResult.ValidationFailure(
                                                        "order_id",
                                                        "order_id tidak cocok dengan order_item_id target."
                                                    )
                                                }
                                            }
                                            ProductionTaskScope.PRODUCTION_STAGE -> {
                                                val stage = stageDao.getByIdSync(businessId, stageId!!)
                                                    ?: return@Callable TaskCreateResult.ValidationFailure(
                                                        "order_item_production_stage_id",
                                                        "Tahapan produksi target tidak ditemukan pada usaha ini."
                                                    )
                                                if ((orderId != null && stage.orderId != orderId) ||
                                                    (orderItemId != null && stage.orderItemId != orderItemId)
                                                ) {
                                                    return@Callable TaskCreateResult.ValidationFailure(
                                                        "order_item_production_stage_id",
                                                        "Referensi order/item tidak cocok dengan tahapan target."
                                                    )
                                                }
                                            }
                                            ProductionTaskScope.INCIDENT -> {
                                                if (incidentDao.getByIdSync(businessId, incidentId!!) == null) {
                                                    return@Callable TaskCreateResult.ValidationFailure(
                                                        "incident_id",
                                                        "Insiden target tidak ditemukan pada usaha ini."
                                                    )
                                                }
                                            }
                                        }

                                        if (initialAssigneeId != null) {
                                            val assigneeUser = userDao.getUserByIdSync(initialAssigneeId)
                                            if (assigneeUser == null ||
                                                assigneeUser.businessId != businessId ||
                                                assigneeUser.status != UserStatus.ACTIVE.name
                                            ) {
                                                return@Callable TaskCreateResult.ValidationFailure(
                                                    "initial_assignee_user_id",
                                                    "Staf penerima tugas harus berstatus ACTIVE pada usaha ini."
                                                )
                                            }
                                        }

                                        val now = utcTimeProvider()
                                        val taskCode = DomainCRepositorySupport.allocateSequentialPrefixCode(
                                            existingCodes = taskDao.listTaskCodesByBusinessSync(businessId),
                                            prefix = TASK_CODE_PREFIX
                                        )
                                        val taskEntity = TaskEntity(
                                            id = uuidGenerator(),
                                            businessId = businessId,
                                            taskCode = taskCode,
                                            idempotencyKey = idempotencyKey,
                                            payloadHash = effectivePayloadHash,
                                            taskType = request.taskType.name,
                                            taskScope = request.taskScope.name,
                                            orderId = if (request.taskScope == ProductionTaskScope.ORDER) orderId else null,
                                            orderItemId = if (request.taskScope == ProductionTaskScope.ORDER_ITEM) orderItemId else null,
                                            orderItemProductionStageId = if (request.taskScope == ProductionTaskScope.PRODUCTION_STAGE) stageId else null,
                                            incidentId = if (request.taskScope == ProductionTaskScope.INCIDENT) incidentId else null,
                                            title = title,
                                            description = description,
                                            priority = request.priority.name,
                                            status = ProductionTaskStatus.PENDING.name,
                                            dueAt = request.dueAtUtcMillis,
                                            completedAt = null,
                                            createdByUserId = authorized.actor.id,
                                            createdAt = now,
                                            updatedAt = now
                                        )
                                        taskDao.insertSync(ProductionTaskWriteAccess, taskEntity)

                                        val createdAssignees = mutableListOf<TaskAssigneeEntity>()
                                        if (initialAssigneeId != null) {
                                            val assigneeEntity = TaskAssigneeEntity(
                                                id = uuidGenerator(),
                                                businessId = businessId,
                                                taskId = taskEntity.id,
                                                userId = initialAssigneeId,
                                                assignedByUserId = authorized.actor.id,
                                                assignedAt = now,
                                                unassignedAt = null,
                                                status = TaskAssigneeStatus.ACTIVE.name
                                            )
                                            assigneeDao.insertSync(ProductionTaskWriteAccess, assigneeEntity)
                                            createdAssignees += assigneeEntity

                                            DomainCRepositorySupport.insertAuditLogSync(
                                                database = database,
                                                businessId = businessId,
                                                actorUserId = authorized.actor.id,
                                                action = AuditAction.TASK_ASSIGNED,
                                                entityType = AuditEntityType.TASK,
                                                entityId = taskEntity.id,
                                                afterFields = mapOf(
                                                    "task_id" to taskEntity.id,
                                                    "user_id" to initialAssigneeId,
                                                    "previous_assignee_user_id" to null,
                                                    "status" to TaskAssigneeStatus.ACTIVE.name
                                                ),
                                                deviceId = authorized.deviceId,
                                                correlationId = idempotencyKey,
                                                createdAtUtcMillis = now,
                                                uuidGenerator = uuidGenerator
                                            )
                                        }

                                        DomainCRepositorySupport.insertAuditLogSync(
                                            database = database,
                                            businessId = businessId,
                                            actorUserId = authorized.actor.id,
                                            action = AuditAction.TASK_CREATED,
                                            entityType = AuditEntityType.TASK,
                                            entityId = taskEntity.id,
                                            afterFields = mapOf(
                                                "task_code" to taskEntity.taskCode,
                                                "task_type" to taskEntity.taskType,
                                                "task_scope" to taskEntity.taskScope,
                                                "priority" to taskEntity.priority,
                                                "status" to taskEntity.status,
                                                "idempotency_key" to taskEntity.idempotencyKey,
                                                "payload_hash" to taskEntity.payloadHash
                                            ),
                                            deviceId = authorized.deviceId,
                                            correlationId = idempotencyKey,
                                            createdAtUtcMillis = now,
                                            uuidGenerator = uuidGenerator
                                        )

                                        TaskCreateResult.Created(taskEntity.toDomain(createdAssignees))
                                    }
                                )
                            }
                        ) {
                            is LeaseExecutionResult.Executed -> execution.value
                            is LeaseExecutionResult.Invalidated -> TaskCreateResult.AuthorizationFailure(
                                reason = mapInvalidationReason(execution.reason),
                                message = "Sesi berakhir atau digantikan sebelum tugas dibuat."
                            )
                        }
                        } catch (e: CancellationException) {
                            throw e
                        } catch (e: SQLiteException) {
                            TaskCreateResult.DatabaseError("Gagal menyimpan tugas produksi baru.", e)
                        } catch (e: Exception) {
                            TaskCreateResult.DatabaseError("Terjadi kesalahan saat membuat tugas produksi.", e)
                        }
                    }
                }
            }
        } finally {
            lease.close()
        }
    }

    override suspend fun getTask(taskId: String): TaskMutationResult {
        val trimmedTaskId = taskId.trim()
        if (trimmedTaskId.isEmpty()) return TaskMutationResult.NotFound
        val lease = sessionStore.acquireMutationLease()
            ?: return TaskMutationResult.AuthorizationFailure(
                ProductionAuthFailureReason.UNAUTHENTICATED_SESSION,
                "Sesi pengguna tidak ditemukan."
            )
        return try {
            val session = lease.session
            if (DomainCRepositorySupport.isInvalidSessionShape(session)) {
                return TaskMutationResult.AuthorizationFailure(
                    ProductionAuthFailureReason.INVALID_SESSION,
                    "Sesi pengguna tidak valid."
                )
            }
            withContext(ioDispatcher) {
                coroutineContext.ensureActive()
                databaseOperationCoordinator.withDatabaseOperation {
                    coroutineContext.ensureActive()
                    try {
                        when (
                            val execution = sessionStore.executeWithVerifiedLease(lease) {
                                database.runInTransaction(
                                    Callable {
                                        val auth = DomainCRepositorySupport.validateActorAndPermissionInTxSync(
                                            database = database,
                                            session = session,
                                            requiredAnyOfPermissions = setOf(PermissionCode.PRODUCTION_QUEUE_VIEW)
                                        )
                                        if (auth is DomainCActorAuthResult.Denied) {
                                            return@Callable TaskMutationResult.AuthorizationFailure(auth.reason, auth.message)
                                        }
                                        val businessId = (auth as DomainCActorAuthResult.Authorized).business.id
                                        val task = taskDao.getByIdSync(businessId, trimmedTaskId)
                                            ?: return@Callable TaskMutationResult.NotFound
                                        TaskMutationResult.Success(loadTaskModelSync(businessId, task))
                                    }
                                )
                            }
                        ) {
                            is LeaseExecutionResult.Executed -> execution.value
                            is LeaseExecutionResult.Invalidated -> TaskMutationResult.AuthorizationFailure(
                                reason = mapInvalidationReason(execution.reason),
                                message = "Sesi berakhir atau digantikan."
                            )
                        }
                    } catch (e: CancellationException) {
                        throw e
                    } catch (e: Exception) {
                        TaskMutationResult.DatabaseError("Gagal memuat detail tugas.", e)
                    }
                }
            }
        } finally {
            lease.close()
        }
    }

    override suspend fun listTasks(
        statusFilter: ProductionTaskStatus?,
        orderIdFilter: String?,
        limit: Int,
        offset: Int
    ): TaskListResult {
        val lease = sessionStore.acquireMutationLease()
            ?: return TaskListResult.AuthorizationFailure(
                ProductionAuthFailureReason.UNAUTHENTICATED_SESSION,
                "Sesi pengguna tidak ditemukan."
            )
        return try {
            val session = lease.session
            if (DomainCRepositorySupport.isInvalidSessionShape(session)) {
                return TaskListResult.AuthorizationFailure(
                    ProductionAuthFailureReason.INVALID_SESSION,
                    "Sesi pengguna tidak valid."
                )
            }
            val safeLimit = limit.coerceIn(1, 200)
            val safeOffset = offset.coerceAtLeast(0)
            val normalizedOrderId = orderIdFilter?.trim()?.takeIf { it.isNotEmpty() }

            withContext(ioDispatcher) {
                coroutineContext.ensureActive()
                databaseOperationCoordinator.withDatabaseOperation {
                    coroutineContext.ensureActive()
                    try {
                        when (
                            val execution = sessionStore.executeWithVerifiedLease(lease) {
                                database.runInTransaction(
                                    Callable {
                                        val auth = DomainCRepositorySupport.validateActorAndPermissionInTxSync(
                                            database = database,
                                            session = session,
                                            requiredAnyOfPermissions = setOf(PermissionCode.PRODUCTION_QUEUE_VIEW)
                                        )
                                        if (auth is DomainCActorAuthResult.Denied) {
                                            return@Callable TaskListResult.AuthorizationFailure(auth.reason, auth.message)
                                        }
                                        val businessId = (auth as DomainCActorAuthResult.Authorized).business.id
                                        val entities = if (normalizedOrderId != null) {
                                            taskDao.listByOrderSync(businessId, normalizedOrderId)
                                                .filter { statusFilter == null || it.status == statusFilter.name }
                                        } else {
                                            taskDao.listByBusinessSync(
                                                businessId = businessId,
                                                statusFilter = statusFilter?.name,
                                                scopeFilter = null,
                                                limit = safeLimit,
                                                offset = safeOffset
                                            )
                                        }
                                        TaskListResult.Success(entities.map { loadTaskModelSync(businessId, it) })
                                    }
                                )
                            }
                        ) {
                            is LeaseExecutionResult.Executed -> execution.value
                            is LeaseExecutionResult.Invalidated -> TaskListResult.AuthorizationFailure(
                                reason = mapInvalidationReason(execution.reason),
                                message = "Sesi berakhir atau digantikan."
                            )
                        }
                    } catch (e: CancellationException) {
                        throw e
                    } catch (e: Exception) {
                        TaskListResult.DatabaseError("Gagal memuat daftar tugas produksi.", e)
                    }
                }
            }
        } finally {
            lease.close()
        }
    }

    override suspend fun listTasksForAssignee(
        assigneeUserId: String,
        limit: Int,
        offset: Int
    ): TaskListResult {
        val targetUserId = assigneeUserId.trim()
        val lease = sessionStore.acquireMutationLease()
            ?: return TaskListResult.AuthorizationFailure(
                ProductionAuthFailureReason.UNAUTHENTICATED_SESSION,
                "Sesi pengguna tidak ditemukan."
            )
        return try {
            val session = lease.session
            if (DomainCRepositorySupport.isInvalidSessionShape(session)) {
                return TaskListResult.AuthorizationFailure(
                    ProductionAuthFailureReason.INVALID_SESSION,
                    "Sesi pengguna tidak valid."
                )
            }
            if (targetUserId.isEmpty()) return TaskListResult.Success(emptyList())
            val safeLimit = limit.coerceIn(1, 200)
            val safeOffset = offset.coerceAtLeast(0)

            withContext(ioDispatcher) {
                coroutineContext.ensureActive()
                databaseOperationCoordinator.withDatabaseOperation {
                    coroutineContext.ensureActive()
                    try {
                        when (
                            val execution = sessionStore.executeWithVerifiedLease(lease) {
                                database.runInTransaction(
                                    Callable {
                                        val auth = DomainCRepositorySupport.validateActorAndPermissionInTxSync(
                                            database = database,
                                            session = session,
                                            requiredAnyOfPermissions = setOf(PermissionCode.PRODUCTION_QUEUE_VIEW)
                                        )
                                        if (auth is DomainCActorAuthResult.Denied) {
                                            return@Callable TaskListResult.AuthorizationFailure(auth.reason, auth.message)
                                        }
                                        val businessId = (auth as DomainCActorAuthResult.Authorized).business.id
                                        val taskIds = assigneeDao.listActiveByUserSync(businessId, targetUserId)
                                            .map { it.taskId }
                                            .distinct()
                                            .drop(safeOffset)
                                            .take(safeLimit)
                                        val tasks = taskIds.mapNotNull { id ->
                                            taskDao.getByIdSync(businessId, id)?.let { loadTaskModelSync(businessId, it) }
                                        }
                                        TaskListResult.Success(tasks)
                                    }
                                )
                            }
                        ) {
                            is LeaseExecutionResult.Executed -> execution.value
                            is LeaseExecutionResult.Invalidated -> TaskListResult.AuthorizationFailure(
                                reason = mapInvalidationReason(execution.reason),
                                message = "Sesi berakhir atau digantikan."
                            )
                        }
                    } catch (e: CancellationException) {
                        throw e
                    } catch (e: Exception) {
                        TaskListResult.DatabaseError("Gagal memuat daftar tugas staf.", e)
                    }
                }
            }
        } finally {
            lease.close()
        }
    }

    override suspend fun updateTaskDetails(request: UpdateTaskDetailsRequest): TaskMutationResult {
        val taskId = request.taskId.trim()
        val title = request.title.trim()
        if (taskId.isEmpty()) return TaskMutationResult.NotFound
        if (title.isEmpty()) {
            return TaskMutationResult.ValidationFailure("title", "Judul tugas wajib diisi.")
        }
        if (request.dueAtUtcMillis != null && request.dueAtUtcMillis < 0L) {
            return TaskMutationResult.ValidationFailure("due_at", "Batas waktu tugas tidak valid.")
        }
        val description = request.description?.trim()?.takeIf { it.isNotEmpty() }

        return runTaskMutation(taskId) { authorized, existing, now ->
            val currentStatus = ProductionTaskStatus.fromStorage(existing.status)
            if (currentStatus.isTerminal) {
                return@runTaskMutation TaskMutationResult.StateConflict(
                    "Tugas yang sudah berstatus ${currentStatus.name} tidak dapat diubah."
                )
            }
            taskDao.updateTaskSync(
                access = ProductionTaskWriteAccess,
                businessId = authorized.business.id,
                taskId = existing.id,
                title = title,
                description = description,
                priority = request.priority.name,
                status = existing.status,
                dueAt = request.dueAtUtcMillis,
                completedAt = existing.completedAt,
                updatedAt = maxOf(now, existing.createdAt)
            )
            val updated = taskDao.getByIdSync(authorized.business.id, existing.id)!!
            TaskMutationResult.Success(loadTaskModelSync(authorized.business.id, updated))
        }
    }

    override suspend fun changeTaskStatus(request: ChangeTaskStatusRequest): TaskMutationResult {
        val taskId = request.taskId.trim()
        if (taskId.isEmpty()) return TaskMutationResult.NotFound

        return runTaskMutation(taskId) { authorized, existing, now ->
            val businessId = authorized.business.id
            val currentStatus = ProductionTaskStatus.fromStorage(existing.status)
            if (currentStatus.isTerminal && request.newStatus != currentStatus) {
                return@runTaskMutation TaskMutationResult.StateConflict(
                    "Tugas yang sudah berstatus ${currentStatus.name} tidak dapat dibuka kembali."
                )
            }
            if (request.newStatus == currentStatus) {
                return@runTaskMutation TaskMutationResult.Success(loadTaskModelSync(businessId, existing))
            }

            val safeNow = maxOf(now, existing.createdAt)
            val completedAt = if (request.newStatus == ProductionTaskStatus.COMPLETED) safeNow else null
            taskDao.updateTaskSync(
                access = ProductionTaskWriteAccess,
                businessId = businessId,
                taskId = existing.id,
                title = existing.title,
                description = existing.description,
                priority = existing.priority,
                status = request.newStatus.name,
                dueAt = existing.dueAt,
                completedAt = completedAt,
                updatedAt = safeNow
            )

            if (request.newStatus.isTerminal) {
                val targetAssigneeStatus = if (request.newStatus == ProductionTaskStatus.COMPLETED) {
                    TaskAssigneeStatus.COMPLETED
                } else {
                    TaskAssigneeStatus.REMOVED
                }
                val activeAssignees = assigneeDao.listActiveByTaskSync(businessId, existing.id)
                for (assignee in activeAssignees) {
                    assigneeDao.updateStatusSync(
                        access = ProductionTaskWriteAccess,
                        businessId = businessId,
                        assigneeId = assignee.id,
                        status = targetAssigneeStatus.name,
                        unassignedAt = maxOf(safeNow, assignee.assignedAt)
                    )
                }
            }

            DomainCRepositorySupport.insertAuditLogSync(
                database = database,
                businessId = businessId,
                actorUserId = authorized.actor.id,
                action = AuditAction.TASK_STATUS_CHANGED,
                entityType = AuditEntityType.TASK,
                entityId = existing.id,
                afterFields = mapOf(
                    "task_code" to existing.taskCode,
                    "previous_status" to currentStatus.name,
                    "new_status" to request.newStatus.name,
                    "completed_at" to completedAt
                ),
                deviceId = authorized.deviceId,
                createdAtUtcMillis = safeNow,
                uuidGenerator = uuidGenerator
            )

            val updated = taskDao.getByIdSync(businessId, existing.id)!!
            TaskMutationResult.Success(loadTaskModelSync(businessId, updated))
        }
    }

    override suspend fun assignUser(request: AssignTaskUserRequest): TaskMutationResult {
        val taskId = request.taskId.trim()
        val assigneeUserId = request.assigneeUserId.trim()
        if (taskId.isEmpty()) return TaskMutationResult.NotFound
        if (assigneeUserId.isEmpty()) {
            return TaskMutationResult.ValidationFailure("assignee_user_id", "ID staf penerima tugas wajib diisi.")
        }

        return runTaskMutation(taskId) { authorized, existing, now ->
            val businessId = authorized.business.id
            val currentStatus = ProductionTaskStatus.fromStorage(existing.status)
            if (currentStatus.isTerminal) {
                return@runTaskMutation TaskMutationResult.StateConflict(
                    "Tidak dapat menugaskan staf pada tugas berstatus ${currentStatus.name}."
                )
            }

            val targetUser = userDao.getUserByIdSync(assigneeUserId)
            if (targetUser == null ||
                targetUser.businessId != businessId ||
                targetUser.status != UserStatus.ACTIVE.name
            ) {
                return@runTaskMutation TaskMutationResult.ValidationFailure(
                    "assignee_user_id",
                    "Hanya staf berstatus ACTIVE pada usaha ini yang dapat menerima tugas."
                )
            }

            val existingActiveForUser = assigneeDao.getActiveAssignmentSync(businessId, existing.id, assigneeUserId)
            if (existingActiveForUser != null) {
                return@runTaskMutation TaskMutationResult.StateConflict(
                    "Staf ini sudah aktif ditugaskan pada tugas tersebut."
                )
            }

            var previousUserId: String? = null
            if (request.replaceExistingActiveAssignments) {
                val activeList = assigneeDao.listActiveByTaskSync(businessId, existing.id)
                previousUserId = activeList.lastOrNull()?.userId
                for (prev in activeList) {
                    assigneeDao.updateStatusSync(
                        access = ProductionTaskWriteAccess,
                        businessId = businessId,
                        assigneeId = prev.id,
                        status = TaskAssigneeStatus.REMOVED.name,
                        unassignedAt = maxOf(now, prev.assignedAt)
                    )
                }
            }

            val newAssignee = TaskAssigneeEntity(
                id = uuidGenerator(),
                businessId = businessId,
                taskId = existing.id,
                userId = assigneeUserId,
                assignedByUserId = authorized.actor.id,
                assignedAt = now,
                unassignedAt = null,
                status = TaskAssigneeStatus.ACTIVE.name
            )
            assigneeDao.insertSync(ProductionTaskWriteAccess, newAssignee)

            DomainCRepositorySupport.insertAuditLogSync(
                database = database,
                businessId = businessId,
                actorUserId = authorized.actor.id,
                action = AuditAction.TASK_ASSIGNED,
                entityType = AuditEntityType.TASK,
                entityId = existing.id,
                afterFields = mapOf(
                    "task_id" to existing.id,
                    "user_id" to assigneeUserId,
                    "previous_assignee_user_id" to previousUserId,
                    "status" to TaskAssigneeStatus.ACTIVE.name
                ),
                deviceId = authorized.deviceId,
                createdAtUtcMillis = now,
                uuidGenerator = uuidGenerator
            )

            TaskMutationResult.Success(loadTaskModelSync(businessId, existing))
        }
    }

    override suspend fun removeAssignee(request: RemoveTaskAssigneeRequest): TaskMutationResult {
        val taskId = request.taskId.trim()
        val userId = request.userId.trim()
        if (taskId.isEmpty()) return TaskMutationResult.NotFound
        if (userId.isEmpty()) {
            return TaskMutationResult.ValidationFailure("user_id", "ID staf wajib diisi.")
        }

        return runTaskMutation(taskId) { authorized, existing, now ->
            val businessId = authorized.business.id
            val activeAssignment = assigneeDao.getActiveAssignmentSync(businessId, existing.id, userId)
                ?: return@runTaskMutation TaskMutationResult.StateConflict(
                    "Penugasan aktif staf pada tugas ini tidak ditemukan."
                )

            assigneeDao.updateStatusSync(
                access = ProductionTaskWriteAccess,
                businessId = businessId,
                assigneeId = activeAssignment.id,
                status = TaskAssigneeStatus.REMOVED.name,
                unassignedAt = maxOf(now, activeAssignment.assignedAt)
            )
            TaskMutationResult.Success(loadTaskModelSync(businessId, existing))
        }
    }

    private suspend fun runTaskMutation(
        taskId: String,
        action: (DomainCActorAuthResult.Authorized, TaskEntity, Long) -> TaskMutationResult
    ): TaskMutationResult {
        val lease = sessionStore.acquireMutationLease()
            ?: return TaskMutationResult.AuthorizationFailure(
                ProductionAuthFailureReason.UNAUTHENTICATED_SESSION,
                "Sesi pengguna tidak ditemukan."
            )
        return try {
            val session = lease.session
            if (DomainCRepositorySupport.isInvalidSessionShape(session)) {
                return TaskMutationResult.AuthorizationFailure(
                    ProductionAuthFailureReason.INVALID_SESSION,
                    "Sesi pengguna tidak valid."
                )
            }
            withContext(ioDispatcher) {
                coroutineContext.ensureActive()
                databaseOperationCoordinator.withDatabaseOperation {
                    coroutineContext.ensureActive()
                    writeMutex.withLock {
                        coroutineContext.ensureActive()
                        try {
                            when (
                                val execution = sessionStore.executeWithVerifiedLease(lease) {
                                    database.runInTransaction(
                                        Callable {
                                            val auth = DomainCRepositorySupport.validateActorAndPermissionInTxSync(
                                                database = database,
                                                session = session,
                                                requiredAnyOfPermissions = setOf(PermissionCode.PRODUCTION_TASK_MANAGE)
                                            )
                                            if (auth is DomainCActorAuthResult.Denied) {
                                                return@Callable TaskMutationResult.AuthorizationFailure(auth.reason, auth.message)
                                            }
                                            val authorized = auth as DomainCActorAuthResult.Authorized
                                            val task = taskDao.getByIdSync(authorized.business.id, taskId)
                                                ?: return@Callable TaskMutationResult.NotFound
                                            action(authorized, task, utcTimeProvider())
                                        }
                                    )
                                }
                            ) {
                                is LeaseExecutionResult.Executed -> execution.value
                                is LeaseExecutionResult.Invalidated -> TaskMutationResult.AuthorizationFailure(
                                    reason = mapInvalidationReason(execution.reason),
                                    message = "Sesi berakhir atau digantikan sebelum perubahan tugas disimpan."
                                )
                            }
                        } catch (e: CancellationException) {
                            throw e
                        } catch (e: SQLiteException) {
                            TaskMutationResult.DatabaseError("Gagal memperbarui tugas produksi.", e)
                        } catch (e: Exception) {
                            TaskMutationResult.DatabaseError("Terjadi kesalahan saat memperbarui tugas produksi.", e)
                        }
                    }
                }
            }
        } finally {
            lease.close()
        }
    }

    private fun loadTaskModelSync(businessId: String, entity: TaskEntity): ProductionTaskModel {
        val assignees = assigneeDao.listByTaskSync(businessId, entity.id)
        return entity.toDomain(assignees)
    }

    private fun validateExclusiveScopeTargets(
        scope: ProductionTaskScope,
        orderId: String?,
        orderItemId: String?,
        stageId: String?,
        incidentId: String?
    ): TaskCreateResult.ValidationFailure? {
        val valid = when (scope) {
            ProductionTaskScope.GENERAL ->
                orderId == null && orderItemId == null && stageId == null && incidentId == null
            ProductionTaskScope.ORDER ->
                orderId != null && orderItemId == null && stageId == null && incidentId == null
            ProductionTaskScope.ORDER_ITEM ->
                orderItemId != null && stageId == null && incidentId == null
            ProductionTaskScope.PRODUCTION_STAGE ->
                stageId != null && incidentId == null
            ProductionTaskScope.INCIDENT ->
                incidentId != null && orderId == null && orderItemId == null && stageId == null
        }
        return if (!valid) {
            TaskCreateResult.ValidationFailure(
                field = "task_scope",
                message = "Target referensi harus eksklusif sesuai cakupan tugas (${scope.name})."
            )
        } else {
            null
        }
    }

    private fun mapInvalidationReason(reason: SessionInvalidationReason): ProductionAuthFailureReason =
        when (reason) {
            SessionInvalidationReason.CLEARED -> ProductionAuthFailureReason.UNAUTHENTICATED_SESSION
            SessionInvalidationReason.REPLACED -> ProductionAuthFailureReason.INVALID_SESSION
        }

    companion object {
        private const val TASK_CODE_PREFIX = "TSK-"
    }
}
