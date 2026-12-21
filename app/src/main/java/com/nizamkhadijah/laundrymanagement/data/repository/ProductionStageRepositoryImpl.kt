package com.nizamkhadijah.laundrymanagement.data.repository

import android.database.sqlite.SQLiteException
import com.nizamkhadijah.laundrymanagement.data.local.dao.RepositoryOnlyDomainCDaoWrite
import com.nizamkhadijah.laundrymanagement.data.local.dao.RepositoryOnlyDomainCOrderStatusWrite
import com.nizamkhadijah.laundrymanagement.data.local.database.AppDatabase
import com.nizamkhadijah.laundrymanagement.data.local.database.DatabaseOperationCoordinator
import com.nizamkhadijah.laundrymanagement.data.local.entity.ProductionStageEventEntity
import com.nizamkhadijah.laundrymanagement.domain.model.AuditAction
import com.nizamkhadijah.laundrymanagement.domain.model.AuditEntityType
import com.nizamkhadijah.laundrymanagement.domain.model.PermissionCode
import com.nizamkhadijah.laundrymanagement.domain.order.OrderStatus
import com.nizamkhadijah.laundrymanagement.domain.production.CanonicalMediumStage
import com.nizamkhadijah.laundrymanagement.domain.production.OrderItemStageStatus
import com.nizamkhadijah.laundrymanagement.domain.production.OrderProductionDetailResult
import com.nizamkhadijah.laundrymanagement.domain.production.ProductionAuthFailureReason
import com.nizamkhadijah.laundrymanagement.domain.production.ProductionQueueResult
import com.nizamkhadijah.laundrymanagement.domain.production.ProductionStageEventType
import com.nizamkhadijah.laundrymanagement.domain.production.ProductionStageRepository
import com.nizamkhadijah.laundrymanagement.domain.production.ReopenStageRequest
import com.nizamkhadijah.laundrymanagement.domain.production.StageTransitionRequest
import com.nizamkhadijah.laundrymanagement.domain.production.StageTransitionResult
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

@OptIn(RepositoryOnlyDomainCDaoWrite::class, RepositoryOnlyDomainCOrderStatusWrite::class)
class ProductionStageRepositoryImpl(
    private val database: AppDatabase,
    private val sessionStore: ProcessAuthSessionStore,
    private val databaseOperationCoordinator: DatabaseOperationCoordinator,
    private val ioDispatcher: CoroutineDispatcher = Dispatchers.IO,
    private val utcTimeProvider: () -> Long = { System.currentTimeMillis() },
    private val uuidGenerator: () -> String = { UUID.randomUUID().toString() }
) : ProductionStageRepository {

    private val stageDao = database.orderItemProductionStageDao()
    private val stageEventDao = database.productionStageEventDao()
    private val orderDao = database.orderDao()
    private val writeMutex = Mutex()

    override suspend fun listProductionQueue(
        statusFilter: OrderItemStageStatus?,
        stageCodeFilter: String?,
        limit: Int,
        offset: Int
    ): ProductionQueueResult {
        val lease = sessionStore.acquireMutationLease()
            ?: return ProductionQueueResult.AuthorizationFailure(
                ProductionAuthFailureReason.UNAUTHENTICATED_SESSION,
                "Sesi pengguna tidak ditemukan."
            )
        return try {
            val session = lease.session
            if (DomainCRepositorySupport.isInvalidSessionShape(session)) {
                return ProductionQueueResult.AuthorizationFailure(
                    ProductionAuthFailureReason.INVALID_SESSION,
                    "Sesi pengguna tidak valid."
                )
            }
            val safeLimit = limit.coerceIn(1, 200)
            val safeOffset = offset.coerceAtLeast(0)
            val normalizedStageFilter = stageCodeFilter?.trim()?.takeIf { it.isNotEmpty() }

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
                                            return@Callable ProductionQueueResult.AuthorizationFailure(auth.reason, auth.message)
                                        }
                                        val businessId = (auth as DomainCActorAuthResult.Authorized).business.id
                                        val rows = stageDao.listQueueSync(
                                            businessId = businessId,
                                            statusFilter = statusFilter?.name,
                                            stageCodeFilter = normalizedStageFilter,
                                            limit = safeLimit,
                                            offset = safeOffset
                                        )
                                        ProductionQueueResult.Success(rows.map { it.toDomain() })
                                    }
                                )
                            }
                        ) {
                            is LeaseExecutionResult.Executed -> execution.value
                            is LeaseExecutionResult.Invalidated -> ProductionQueueResult.AuthorizationFailure(
                                reason = mapInvalidationReason(execution.reason),
                                message = "Sesi berakhir atau digantikan."
                            )
                        }
                    } catch (e: CancellationException) {
                        throw e
                    } catch (e: Exception) {
                        ProductionQueueResult.DatabaseError("Gagal memuat antrean tahapan produksi.", e)
                    }
                }
            }
        } finally {
            lease.close()
        }
    }

    override suspend fun getOrderProductionDetail(orderId: String): OrderProductionDetailResult {
        val trimmedOrderId = orderId.trim()
        if (trimmedOrderId.isEmpty()) return OrderProductionDetailResult.NotFound

        val lease = sessionStore.acquireMutationLease()
            ?: return OrderProductionDetailResult.AuthorizationFailure(
                ProductionAuthFailureReason.UNAUTHENTICATED_SESSION,
                "Sesi pengguna tidak ditemukan."
            )
        return try {
            val session = lease.session
            if (DomainCRepositorySupport.isInvalidSessionShape(session)) {
                return OrderProductionDetailResult.AuthorizationFailure(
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
                                            return@Callable OrderProductionDetailResult.AuthorizationFailure(auth.reason, auth.message)
                                        }
                                        val businessId = (auth as DomainCActorAuthResult.Authorized).business.id
                                        val order = orderDao.getByIdInBusinessSync(businessId, trimmedOrderId)
                                            ?: return@Callable OrderProductionDetailResult.NotFound
                                        val stages = stageDao.listByOrderSync(businessId, trimmedOrderId).map { it.toDomain() }
                                        val events = stageEventDao.listByOrderSync(businessId, trimmedOrderId)
                                            .map { it.toDomain() }
                                            .groupBy { it.orderItemProductionStageId }
                                        OrderProductionDetailResult.Success(
                                            orderId = order.id,
                                            orderStatus = OrderStatus.fromStorage(order.orderStatus),
                                            stages = stages,
                                            eventsByStageId = events
                                        )
                                    }
                                )
                            }
                        ) {
                            is LeaseExecutionResult.Executed -> execution.value
                            is LeaseExecutionResult.Invalidated -> OrderProductionDetailResult.AuthorizationFailure(
                                reason = mapInvalidationReason(execution.reason),
                                message = "Sesi berakhir atau digantikan."
                            )
                        }
                    } catch (e: CancellationException) {
                        throw e
                    } catch (e: Exception) {
                        OrderProductionDetailResult.DatabaseError("Gagal memuat detail tahapan produksi pesanan.", e)
                    }
                }
            }
        } finally {
            lease.close()
        }
    }

    override suspend fun startStage(request: StageTransitionRequest): StageTransitionResult {
        return executeStageTransition(
            stageId = request.orderItemProductionStageId,
            targetTransition = TransitionMode.START,
            notesOrReason = request.notes
        )
    }

    override suspend fun completeStage(request: StageTransitionRequest): StageTransitionResult {
        return executeStageTransition(
            stageId = request.orderItemProductionStageId,
            targetTransition = TransitionMode.COMPLETE,
            notesOrReason = request.notes
        )
    }

    override suspend fun reopenStage(request: ReopenStageRequest): StageTransitionResult {
        val trimmedReason = request.reason.trim()
        if (trimmedReason.isEmpty()) {
            return StageTransitionResult.ValidationFailure(
                field = "reason",
                message = "Alasan pembukaan kembali tahapan wajib diisi."
            )
        }
        return executeStageTransition(
            stageId = request.orderItemProductionStageId,
            targetTransition = TransitionMode.REOPEN,
            notesOrReason = trimmedReason
        )
    }

    private enum class TransitionMode {
        START,
        COMPLETE,
        REOPEN
    }

    private suspend fun executeStageTransition(
        stageId: String,
        targetTransition: TransitionMode,
        notesOrReason: String?
    ): StageTransitionResult {
        val trimmedStageId = stageId.trim()
        if (trimmedStageId.isEmpty()) {
            return StageTransitionResult.ValidationFailure(
                field = "order_item_production_stage_id",
                message = "ID tahapan produksi wajib diisi."
            )
        }
        val cleanNotes = notesOrReason?.trim()?.takeIf { it.isNotEmpty() }

        val lease = sessionStore.acquireMutationLease()
            ?: return StageTransitionResult.AuthorizationFailure(
                ProductionAuthFailureReason.UNAUTHENTICATED_SESSION,
                "Sesi pengguna tidak ditemukan."
            )

        return try {
            val session = lease.session
            if (DomainCRepositorySupport.isInvalidSessionShape(session)) {
                return StageTransitionResult.AuthorizationFailure(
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
                            val execution = sessionStore.executeWithVerifiedLease(lease) {
                                database.runInTransaction(
                                    Callable {
                                        val requiredPerm = if (targetTransition == TransitionMode.REOPEN) {
                                            PermissionCode.PRODUCTION_STAGE_REOPEN
                                        } else {
                                            PermissionCode.PRODUCTION_STAGE_UPDATE
                                        }
                                        val auth = DomainCRepositorySupport.validateActorAndPermissionInTxSync(
                                            database = database,
                                            session = session,
                                            requiredAnyOfPermissions = setOf(requiredPerm)
                                        )
                                        if (auth is DomainCActorAuthResult.Denied) {
                                            return@Callable StageTransitionResult.AuthorizationFailure(auth.reason, auth.message)
                                        }
                                        val authorized = auth as DomainCActorAuthResult.Authorized
                                        val businessId = authorized.business.id

                                        val stage = stageDao.getByIdSync(businessId, trimmedStageId)
                                            ?: return@Callable StageTransitionResult.StateConflict(
                                                "Tahapan produksi tidak ditemukan untuk usaha ini."
                                            )

                                        // DEC-150: HANDED_OVER is system-managed only; manual transition is strictly blocked.
                                        if (stage.stageCodeSnapshot == CanonicalMediumStage.HANDED_OVER_CODE) {
                                            return@Callable StageTransitionResult.ValidationFailure(
                                                field = "order_item_production_stage_id",
                                                message = "Tahapan HANDED_OVER dikelola sistem melalui proses serah terima dan tidak dapat diubah secara manual."
                                            )
                                        }

                                        val order = orderDao.getByIdInBusinessSync(businessId, stage.orderId)
                                            ?: return@Callable StageTransitionResult.StateConflict(
                                                "Pesanan induk untuk tahapan ini tidak ditemukan."
                                            )
                                        val currentOrderStatus = OrderStatus.fromStorage(order.orderStatus)
                                        if (currentOrderStatus == OrderStatus.CANCELLED ||
                                            currentOrderStatus == OrderStatus.HANDED_OVER
                                        ) {
                                            return@Callable StageTransitionResult.StateConflict(
                                                "Tahapan tidak dapat diubah karena status pesanan sudah ${currentOrderStatus.name}."
                                            )
                                        }

                                        val currentStatus = OrderItemStageStatus.fromStorage(stage.status)
                                        val now = utcTimeProvider()

                                        val (newStatus, eventType, newStartedAt, newCompletedAt) = when (targetTransition) {
                                            TransitionMode.START -> {
                                                if (currentStatus != OrderItemStageStatus.PENDING) {
                                                    return@Callable StageTransitionResult.StateConflict(
                                                        "Tahapan hanya dapat dimulai dari status PENDING (status saat ini: ${currentStatus.name})."
                                                    )
                                                }
                                                // Enforce sequential progression: prior pre-handover stages on the item must be COMPLETED.
                                                val itemStages = stageDao.listByOrderItemSync(businessId, stage.orderItemId)
                                                val incompletePredecessor = itemStages.firstOrNull {
                                                    it.sequenceNumber < stage.sequenceNumber &&
                                                        it.isRequiredSnapshot == 1 &&
                                                        it.status != OrderItemStageStatus.COMPLETED.name
                                                }
                                                if (incompletePredecessor != null) {
                                                    return@Callable StageTransitionResult.StateConflict(
                                                        "Tahapan sebelumnya '${incompletePredecessor.stageNameSnapshot}' harus diselesaikan terlebih dahulu."
                                                    )
                                                }
                                                Quad(
                                                    OrderItemStageStatus.IN_PROGRESS,
                                                    ProductionStageEventType.STARTED,
                                                    now,
                                                    null
                                                )
                                            }
                                            TransitionMode.COMPLETE -> {
                                                if (currentStatus != OrderItemStageStatus.IN_PROGRESS) {
                                                    return@Callable StageTransitionResult.StateConflict(
                                                        "Tahapan hanya dapat diselesaikan dari status IN_PROGRESS (status saat ini: ${currentStatus.name})."
                                                    )
                                                }
                                                val startTs = stage.startedAt ?: now
                                                val completeTs = maxOf(now, startTs)
                                                Quad(
                                                    OrderItemStageStatus.COMPLETED,
                                                    ProductionStageEventType.COMPLETED,
                                                    startTs,
                                                    completeTs
                                                )
                                            }
                                            TransitionMode.REOPEN -> {
                                                if (currentStatus != OrderItemStageStatus.COMPLETED) {
                                                    return@Callable StageTransitionResult.StateConflict(
                                                        "Hanya tahapan berstatus COMPLETED yang dapat dibuka kembali (status saat ini: ${currentStatus.name})."
                                                    )
                                                }
                                                val startTs = stage.startedAt ?: now
                                                Quad(
                                                    OrderItemStageStatus.IN_PROGRESS,
                                                    ProductionStageEventType.REOPENED,
                                                    startTs,
                                                    null
                                                )
                                            }
                                        }

                                        stageDao.updateStageLifecycleSync(
                                            access = ProductionStageWriteAccess,
                                            businessId = businessId,
                                            stageId = stage.id,
                                            status = newStatus.name,
                                            startedAt = newStartedAt,
                                            completedAt = newCompletedAt,
                                            updatedAt = now
                                        )

                                        val eventEntity = ProductionStageEventEntity(
                                            id = uuidGenerator(),
                                            businessId = businessId,
                                            orderId = stage.orderId,
                                            orderItemId = stage.orderItemId,
                                            orderItemProductionStageId = stage.id,
                                            eventType = eventType.name,
                                            previousStatus = currentStatus.name,
                                            newStatus = newStatus.name,
                                            performedByUserId = authorized.actor.id,
                                            notes = cleanNotes,
                                            createdAt = now
                                        )
                                        stageEventDao.insertSync(ProductionStageWriteAccess, eventEntity)

                                        var updatedOrderStatus = currentOrderStatus
                                        if (targetTransition == TransitionMode.START &&
                                            currentOrderStatus == OrderStatus.RECEIVED
                                        ) {
                                            updatedOrderStatus = OrderStatus.IN_PROGRESS
                                            orderDao.updateOrderStatusAndCompletionSync(
                                                access = ProductionStageOrderStatusAccess,
                                                businessId = businessId,
                                                orderId = order.id,
                                                orderStatus = updatedOrderStatus.name,
                                                actualCompletedAt = order.actualCompletedAt,
                                                handedOverAt = order.handedOverAt,
                                                updatedAt = maxOf(now, order.updatedAt)
                                            )
                                        } else if (targetTransition == TransitionMode.REOPEN) {
                                            if (currentOrderStatus == OrderStatus.READY_FOR_HANDOVER) {
                                                updatedOrderStatus = OrderStatus.IN_PROGRESS
                                                orderDao.updateOrderStatusAndCompletionSync(
                                                    access = ProductionStageOrderStatusAccess,
                                                    businessId = businessId,
                                                    orderId = order.id,
                                                    orderStatus = updatedOrderStatus.name,
                                                    actualCompletedAt = null,
                                                    handedOverAt = order.handedOverAt,
                                                    updatedAt = maxOf(now, order.updatedAt)
                                                )
                                            }
                                            DomainCRepositorySupport.insertAuditLogSync(
                                                database = database,
                                                businessId = businessId,
                                                actorUserId = authorized.actor.id,
                                                action = AuditAction.PRODUCTION_STAGE_REOPENED,
                                                entityType = AuditEntityType.ORDER_ITEM_STAGE,
                                                entityId = stage.id,
                                                afterFields = mapOf(
                                                    "order_id" to stage.orderId,
                                                    "order_item_id" to stage.orderItemId,
                                                    "stage_code" to stage.stageCodeSnapshot,
                                                    "previous_status" to currentStatus.name,
                                                    "new_status" to newStatus.name,
                                                    "previous_order_status" to currentOrderStatus.name,
                                                    "new_order_status" to updatedOrderStatus.name
                                                ),
                                                reason = cleanNotes,
                                                deviceId = authorized.deviceId,
                                                createdAtUtcMillis = now,
                                                uuidGenerator = uuidGenerator
                                            )
                                        }

                                        val reloadedStage = stageDao.getByIdSync(businessId, stage.id)!!
                                        StageTransitionResult.Success(
                                            stage = reloadedStage.toDomain(),
                                            event = eventEntity.toDomain(),
                                            updatedOrderStatus = updatedOrderStatus
                                        )
                                    }
                                )
                            }
                        when (execution) {
                            is LeaseExecutionResult.Executed -> execution.value
                            is LeaseExecutionResult.Invalidated -> StageTransitionResult.AuthorizationFailure(
                                reason = mapInvalidationReason(execution.reason),
                                message = "Sesi berakhir atau digantikan sebelum menyimpan transisi tahapan."
                            )
                        }
                        } catch (e: CancellationException) {
                            throw e
                        } catch (e: SQLiteException) {
                            StageTransitionResult.DatabaseError("Gagal memperbarui tahapan produksi.", e)
                        } catch (e: Exception) {
                            StageTransitionResult.DatabaseError("Terjadi kesalahan saat mengubah status tahapan.", e)
                        }
                    }
                }
            }
        } finally {
            lease.close()
        }
    }

    private data class Quad<A, B, C, D>(
        val first: A,
        val second: B,
        val third: C,
        val fourth: D
    )

    private fun mapInvalidationReason(reason: SessionInvalidationReason): ProductionAuthFailureReason =
        when (reason) {
            SessionInvalidationReason.CLEARED -> ProductionAuthFailureReason.UNAUTHENTICATED_SESSION
            SessionInvalidationReason.REPLACED -> ProductionAuthFailureReason.INVALID_SESSION
        }
}
