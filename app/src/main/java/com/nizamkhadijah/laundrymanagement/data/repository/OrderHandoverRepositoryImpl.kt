package com.nizamkhadijah.laundrymanagement.data.repository

import android.database.sqlite.SQLiteException
import com.nizamkhadijah.laundrymanagement.data.local.dao.RepositoryOnlyDomainCDaoWrite
import com.nizamkhadijah.laundrymanagement.data.local.dao.RepositoryOnlyDomainCOrderStatusWrite
import com.nizamkhadijah.laundrymanagement.data.local.database.AppDatabase
import com.nizamkhadijah.laundrymanagement.data.local.database.DatabaseMaintenanceInProgressException
import com.nizamkhadijah.laundrymanagement.data.local.database.DatabaseOperationCoordinator
import com.nizamkhadijah.laundrymanagement.data.local.entity.OrderEntity
import com.nizamkhadijah.laundrymanagement.data.local.entity.OrderHandoverCancellationEntity
import com.nizamkhadijah.laundrymanagement.data.local.entity.OrderHandoverEntity
import com.nizamkhadijah.laundrymanagement.data.local.entity.OrderHandoverItemEntity
import com.nizamkhadijah.laundrymanagement.data.local.entity.OrderItemEntity
import com.nizamkhadijah.laundrymanagement.data.local.entity.ProductionStageEventEntity
import com.nizamkhadijah.laundrymanagement.domain.model.AuditAction
import com.nizamkhadijah.laundrymanagement.domain.model.AuditEntityType
import com.nizamkhadijah.laundrymanagement.domain.model.PermissionCode
import com.nizamkhadijah.laundrymanagement.domain.model.ServiceUnitCode
import com.nizamkhadijah.laundrymanagement.domain.order.OrderStatus
import com.nizamkhadijah.laundrymanagement.domain.order.PaymentStatus
import com.nizamkhadijah.laundrymanagement.domain.production.CancelOrderHandoverRequest
import com.nizamkhadijah.laundrymanagement.domain.production.DomainCCanonicalPayloadHasher
import com.nizamkhadijah.laundrymanagement.domain.production.ExecuteOrderHandoverRequest
import com.nizamkhadijah.laundrymanagement.domain.production.HandoverPolicyStore
import com.nizamkhadijah.laundrymanagement.domain.production.OrderHandoverCancelResult
import com.nizamkhadijah.laundrymanagement.domain.production.OrderHandoverExecuteResult
import com.nizamkhadijah.laundrymanagement.domain.production.OrderHandoverListResult
import com.nizamkhadijah.laundrymanagement.domain.production.OrderHandoverRepository
import com.nizamkhadijah.laundrymanagement.domain.production.OrderHandoverStatus
import com.nizamkhadijah.laundrymanagement.domain.production.OrderItemHandoverRemaining
import com.nizamkhadijah.laundrymanagement.domain.production.OrderItemStageStatus
import com.nizamkhadijah.laundrymanagement.domain.production.ProductionAuthFailureReason
import com.nizamkhadijah.laundrymanagement.domain.production.ProductionStageEventType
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

internal enum class HandoverCancelCheckpoint {
    BEFORE_VERIFIED_LEASE,
    BEFORE_C16_INSERT,
    AFTER_C16_INSERT,
    AFTER_C11_UPDATE,
    AFTER_ORDER_UPDATE,
    AFTER_AUDIT_INSERT
}

internal fun interface HandoverCancelFailureInjectionHook {
    fun onCheckpoint(checkpoint: HandoverCancelCheckpoint)
}

@OptIn(RepositoryOnlyDomainCDaoWrite::class, RepositoryOnlyDomainCOrderStatusWrite::class)
class OrderHandoverRepositoryImpl internal constructor(
    private val database: AppDatabase,
    private val sessionStore: ProcessAuthSessionStore,
    private val handoverPolicyStore: HandoverPolicyStore,
    private val databaseOperationCoordinator: DatabaseOperationCoordinator,
    private val payloadHasher: DomainCCanonicalPayloadHasher = DomainCCanonicalPayloadHasher(),
    private val ioDispatcher: CoroutineDispatcher = Dispatchers.IO,
    private val utcTimeProvider: () -> Long = { System.currentTimeMillis() },
    private val uuidGenerator: () -> String = { UUID.randomUUID().toString() },
    private val cancelFailureHook: HandoverCancelFailureInjectionHook = HandoverCancelFailureInjectionHook {}
) : OrderHandoverRepository {

    constructor(
        database: AppDatabase,
        sessionStore: ProcessAuthSessionStore,
        handoverPolicyStore: HandoverPolicyStore,
        databaseOperationCoordinator: DatabaseOperationCoordinator,
        payloadHasher: DomainCCanonicalPayloadHasher = DomainCCanonicalPayloadHasher(),
        ioDispatcher: CoroutineDispatcher = Dispatchers.IO,
        utcTimeProvider: () -> Long = { System.currentTimeMillis() },
        uuidGenerator: () -> String = { UUID.randomUUID().toString() }
    ) : this(
        database = database,
        sessionStore = sessionStore,
        handoverPolicyStore = handoverPolicyStore,
        databaseOperationCoordinator = databaseOperationCoordinator,
        payloadHasher = payloadHasher,
        ioDispatcher = ioDispatcher,
        utcTimeProvider = utcTimeProvider,
        uuidGenerator = uuidGenerator,
        cancelFailureHook = HandoverCancelFailureInjectionHook {}
    )

    private val orderDao = database.orderDao()
    private val handoverDao = database.orderHandoverDao()
    private val handoverItemDao = database.orderHandoverItemDao()
    private val handoverCancellationDao = database.orderHandoverCancellationDao()
    private val itemStageDao = database.orderItemProductionStageDao()
    private val stageEventDao = database.productionStageEventDao()
    private val writeMutex = Mutex()

    override suspend fun executeHandover(request: ExecuteOrderHandoverRequest): OrderHandoverExecuteResult {
        val orderId = request.orderId.trim()
        val idempotencyKey = request.idempotencyKey.trim()
        if (orderId.isEmpty()) {
            return OrderHandoverExecuteResult.ValidationFailure("order_id", "ID pesanan wajib diisi.")
        }
        if (idempotencyKey.isEmpty()) {
            return OrderHandoverExecuteResult.ValidationFailure("idempotency_key", "Idempotency key serah terima wajib diisi.")
        }
        if (request.items.isEmpty()) {
            return OrderHandoverExecuteResult.ValidationFailure("items", "Minimal satu item serah terima wajib diisi.")
        }
        val seenItemIds = HashSet<String>(request.items.size)
        for ((index, itemInput) in request.items.withIndex()) {
            val itemId = itemInput.orderItemId.trim()
            if (itemId.isEmpty()) {
                return OrderHandoverExecuteResult.ValidationFailure("items[$index].order_item_id", "ID item pesanan wajib diisi.")
            }
            if (!seenItemIds.add(itemId)) {
                return OrderHandoverExecuteResult.ValidationFailure("items[$index].order_item_id", "Item pesanan duplikat dalam permintaan serah terima.")
            }
            if (itemInput.quantityHandedOver <= 0) {
                return OrderHandoverExecuteResult.ValidationFailure(
                    "items[$index].quantity_handed_over",
                    "Kuantitas serah terima harus lebih dari 0."
                )
            }
        }
        val cleanOverrideReason = if (request.paymentOverrideUsed) {
            request.overrideReason?.trim()?.takeIf { it.isNotEmpty() }
                ?: return OrderHandoverExecuteResult.ValidationFailure(
                    "override_reason",
                    "Alasan override pembayaran oleh Owner wajib diisi."
                )
        } else {
            null
        }
        val recipientName = request.recipientName?.trim()?.takeIf { it.isNotEmpty() }
        val recipientRelation = request.recipientRelation?.trim()?.takeIf { it.isNotEmpty() }
        val notes = request.notes?.trim()?.takeIf { it.isNotEmpty() }

        val lease = sessionStore.acquireMutationLease()
            ?: return OrderHandoverExecuteResult.AuthorizationFailure(
                ProductionAuthFailureReason.UNAUTHENTICATED_SESSION,
                "Sesi pengguna tidak ditemukan."
            )

        return try {
            val session = lease.session
            if (DomainCRepositorySupport.isInvalidSessionShape(session)) {
                return OrderHandoverExecuteResult.AuthorizationFailure(
                    ProductionAuthFailureReason.INVALID_SESSION,
                    "Sesi pengguna tidak valid."
                )
            }

            withContext(ioDispatcher) {
                coroutineContext.ensureActive()
                lease.invalidationReasonOrNull()?.let { reason ->
                    return@withContext OrderHandoverExecuteResult.AuthorizationFailure(
                        reason = mapInvalidationReason(reason),
                        message = "Sesi berakhir atau digantikan sebelum serah terima disimpan."
                    )
                }

                val precomputedBusinessId = session.businessId.trim()
                val partialHandoverEnabled: Boolean
                val payloadHash: String
                try {
                    partialHandoverEnabled = handoverPolicyStore.isPartialHandoverEnabled(precomputedBusinessId)
                    payloadHash = payloadHasher.hashHandoverPayload(
                        businessId = precomputedBusinessId,
                        orderId = orderId,
                        items = request.items,
                        recipientName = recipientName,
                        recipientRelation = recipientRelation,
                        paymentOverrideUsed = request.paymentOverrideUsed,
                        overrideReason = cleanOverrideReason,
                        notes = notes
                    )
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    return@withContext OrderHandoverExecuteResult.DatabaseError(
                        "Terjadi kesalahan saat menyiapkan data serah terima.",
                        e
                    )
                }
                coroutineContext.ensureActive()

                databaseOperationCoordinator.withDatabaseOperation {
                    coroutineContext.ensureActive()
                    writeMutex.withLock {
                        coroutineContext.ensureActive()
                        lease.invalidationReasonOrNull()?.let { reason ->
                            return@withLock OrderHandoverExecuteResult.AuthorizationFailure(
                                reason = mapInvalidationReason(reason),
                                message = "Sesi berakhir atau digantikan sebelum serah terima disimpan."
                            )
                        }
                        try {
                            val execution = sessionStore.executeWithVerifiedLease(lease) {
                                database.runInTransaction(
                                    Callable {
                                        val auth = DomainCRepositorySupport.validateActorAndPermissionInTxSync(
                                            database = database,
                                            session = session,
                                            requiredAnyOfPermissions = if (request.paymentOverrideUsed) {
                                                setOf(PermissionCode.HANDOVER_EXECUTE, PermissionCode.PRODUCTION_HANDOVER_PAYMENT_OVERRIDE)
                                            } else {
                                                setOf(PermissionCode.HANDOVER_EXECUTE)
                                            },
                                            requireActiveOwner = request.paymentOverrideUsed
                                        )
                                        if (auth is DomainCActorAuthResult.Denied) {
                                            return@Callable OrderHandoverExecuteResult.AuthorizationFailure(auth.reason, auth.message)
                                        }
                                        val authorized = auth as DomainCActorAuthResult.Authorized
                                        val businessId = authorized.business.id

                                        // Enforce BOTH HANDOVER_EXECUTE and HANDOVER_PAYMENT_OVERRIDE when override is requested.
                                        if (request.paymentOverrideUsed) {
                                            val overrideAuth = DomainCRepositorySupport.validateActorAndPermissionInTxSync(
                                                database = database,
                                                session = session,
                                                requiredAnyOfPermissions = setOf(PermissionCode.PRODUCTION_HANDOVER_PAYMENT_OVERRIDE),
                                                requireActiveOwner = true
                                            )
                                            if (overrideAuth is DomainCActorAuthResult.Denied) {
                                                return@Callable OrderHandoverExecuteResult.AuthorizationFailure(
                                                    overrideAuth.reason,
                                                    overrideAuth.message
                                                )
                                            }
                                        }

                                        val existing = handoverDao.getByIdempotencyKeySync(businessId, idempotencyKey)
                                        if (existing != null) {
                                            return@Callable if (existing.payloadHash == payloadHash) {
                                                val currentOrder = orderDao.getByIdInBusinessSync(businessId, existing.orderId)
                                                val existingItems = handoverItemDao.listByHandoverSync(businessId, existing.id)
                                                OrderHandoverExecuteResult.IdempotentReplay(
                                                    handover = existing.toDomain(existingItems),
                                                    currentOrderStatus = currentOrder?.let { OrderStatus.fromStorage(it.orderStatus) }
                                                        ?: OrderStatus.READY_FOR_HANDOVER
                                                )
                                            } else {
                                                OrderHandoverExecuteResult.IdempotencyConflict(
                                                    existingHandoverId = existing.id,
                                                    message = "Idempotency key serah terima sudah digunakan untuk payload berbeda."
                                                )
                                            }
                                        }

                                        val order = orderDao.getByIdInBusinessSync(businessId, orderId)
                                            ?: return@Callable OrderHandoverExecuteResult.ValidationFailure(
                                                "order_id",
                                                "Pesanan tidak ditemukan pada usaha ini."
                                            )
                                        val prevOrderStatus = OrderStatus.fromStorage(order.orderStatus)
                                        if (prevOrderStatus == OrderStatus.CANCELLED) {
                                            return@Callable OrderHandoverExecuteResult.GateRejected(
                                                message = "Pesanan yang dibatalkan tidak dapat diserahkan."
                                            )
                                        }
                                        if (prevOrderStatus == OrderStatus.HANDED_OVER) {
                                            return@Callable OrderHandoverExecuteResult.GateRejected(
                                                message = "Seluruh item pesanan sudah diserahkan sebelumnya."
                                            )
                                        }
                                        if (prevOrderStatus != OrderStatus.READY_FOR_HANDOVER &&
                                            prevOrderStatus != OrderStatus.PARTIALLY_HANDED_OVER
                                        ) {
                                            return@Callable OrderHandoverExecuteResult.GateRejected(
                                                message = "Pesanan harus berstatus READY_FOR_HANDOVER atau PARTIALLY_HANDED_OVER sebelum diserahkan."
                                            )
                                        }

                                        val orderItems = orderDao.listItemsByOrderSync(businessId, order.id)
                                        val blockers = DomainCRepositorySupport.evaluatePackingReadinessGateInActiveTx(
                                            database = database,
                                            businessId = businessId,
                                            order = order,
                                            items = orderItems,
                                            allowPartiallyHandedOverOrderStatus = true
                                        )
                                        if (blockers.isNotEmpty()) {
                                            return@Callable OrderHandoverExecuteResult.GateRejected(
                                                message = blockers.joinToString(separator = " ") { it.detail },
                                                blockers = blockers
                                            )
                                        }

                                        // Payment gate: FAIL CLOSED unless PAID or active-OWNER override with reason.
                                        val paymentStatus = runCatching {
                                            PaymentStatus.fromStorage(order.paymentStatus)
                                        }.getOrNull()
                                        if (!request.paymentOverrideUsed && paymentStatus != PaymentStatus.PAID) {
                                            return@Callable OrderHandoverExecuteResult.PaymentRequired(
                                                "Pesanan belum berstatus PAID (${order.paymentStatus}). Gunakan pelunasan atau override Owner aktif dengan alasan."
                                            )
                                        }

                                        // Write-locked active aggregate validation inside transaction
                                        val orderItemsById = orderItems.associateBy { it.id }
                                        val activeTotals = handoverItemDao
                                            .listActiveHandedOverTotalsByOrderSync(businessId, order.id)
                                            .associate { it.orderItemId to it.totalHandedOver.toInt() }

                                        val requestedByItemId = LinkedHashMap<String, Int>(request.items.size)
                                        for ((idx, itemInput) in request.items.withIndex()) {
                                            val cleanItemId = itemInput.orderItemId.trim()
                                            val orderItem = orderItemsById[cleanItemId]
                                                ?: return@Callable OrderHandoverExecuteResult.ValidationFailure(
                                                    "items[$idx].order_item_id",
                                                    "Item pesanan '$cleanItemId' bukan milik pesanan ini."
                                                )
                                            val totalOrdered = DomainCRepositorySupport.totalOrderedMeasure(orderItem)
                                            val priorHanded = activeTotals[cleanItemId] ?: 0
                                            val remaining = totalOrdered - priorHanded
                                            if (remaining <= 0) {
                                                return@Callable OrderHandoverExecuteResult.ValidationFailure(
                                                    "items[$idx].order_item_id",
                                                    "Item '${orderItem.serviceNameSnapshot}' sudah diserahkan seluruhnya."
                                                )
                                            }
                                            if (itemInput.quantityHandedOver > remaining) {
                                                return@Callable OrderHandoverExecuteResult.ValidationFailure(
                                                    "items[$idx].quantity_handed_over",
                                                    "Kuantitas serah terima (${itemInput.quantityHandedOver}) melebihi sisa ($remaining) untuk '${orderItem.serviceNameSnapshot}'."
                                                )
                                            }
                                            requestedByItemId[cleanItemId] = itemInput.quantityHandedOver
                                        }

                                        // Compute post-handover remaining across ALL items in the order
                                        val postRemaining = orderItems.map { item ->
                                            val totalOrdered = DomainCRepositorySupport.totalOrderedMeasure(item)
                                            val newTotal = (activeTotals[item.id] ?: 0) + (requestedByItemId[item.id] ?: 0)
                                            OrderItemHandoverRemaining(
                                                orderItemId = item.id,
                                                serviceNameSnapshot = item.serviceNameSnapshot,
                                                unitCodeSnapshot = ServiceUnitCode.fromStorage(item.unitCodeSnapshot),
                                                totalOrderedQuantity = totalOrdered,
                                                totalHandedOverQuantity = newTotal,
                                                remainingQuantity = (totalOrdered - newTotal).coerceAtLeast(0)
                                            )
                                        }
                                        val isPartialAfterHandover = postRemaining.any { it.remainingQuantity > 0 }
                                        if (isPartialAfterHandover && !partialHandoverEnabled) {
                                            return@Callable OrderHandoverExecuteResult.PartialHandoverDisabled(
                                                "Serah terima parsial dinonaktifkan. Seluruh sisa kuantitas pesanan wajib diserahkan sekaligus."
                                            )
                                        }

                                        val now = utcTimeProvider()
                                        val handoverNumber = (handoverDao.getMaxHandoverNumberSync(businessId, order.id) ?: 0L) + 1L
                                        val handoverEntity = OrderHandoverEntity(
                                            id = uuidGenerator(),
                                            businessId = businessId,
                                            orderId = order.id,
                                            handoverNumber = handoverNumber,
                                            idempotencyKey = idempotencyKey,
                                            payloadHash = payloadHash,
                                            handoverStatus = OrderHandoverStatus.COMPLETED.name,
                                            recipientName = recipientName,
                                            recipientRelation = recipientRelation,
                                            paymentOverrideUsed = if (request.paymentOverrideUsed) 1 else 0,
                                            overrideReason = cleanOverrideReason,
                                            handedOverByUserId = authorized.actor.id,
                                            handedOverAt = now,
                                            notes = notes,
                                            createdAt = now
                                        )
                                        handoverDao.insertSync(OrderHandoverWriteAccess, handoverEntity)

                                        val handoverItemEntities = requestedByItemId.map { (itemId, qty) ->
                                            OrderHandoverItemEntity(
                                                id = uuidGenerator(),
                                                businessId = businessId,
                                                orderId = order.id,
                                                handoverId = handoverEntity.id,
                                                orderItemId = itemId,
                                                quantityHandedOver = qty.toLong(),
                                                createdAt = now
                                            )
                                        }
                                        handoverItemDao.insertAllSync(OrderHandoverWriteAccess, handoverItemEntities)

                                        // DEC-150: Advance system-managed HANDED_OVER stage per item atomically
                                        val postRemainingByItemId = postRemaining.associateBy { it.orderItemId }
                                        for (itemId in requestedByItemId.keys) {
                                            val stage = itemStageDao.getHandedOverStageForItemSync(
                                                businessId = businessId,
                                                orderId = order.id,
                                                orderItemId = itemId
                                            ) ?: continue
                                            val itemFullyHandedOver = postRemainingByItemId[itemId]?.remainingQuantity == 0
                                            var curStatus = OrderItemStageStatus.fromStorage(stage.status)
                                            var curStartedAt = stage.startedAt

                                            if (curStatus == OrderItemStageStatus.PENDING) {
                                                val startTs = now
                                                itemStageDao.updateStageLifecycleSync(
                                                    access = OrderHandoverWriteAccess,
                                                    businessId = businessId,
                                                    stageId = stage.id,
                                                    status = OrderItemStageStatus.IN_PROGRESS.name,
                                                    startedAt = startTs,
                                                    completedAt = null,
                                                    updatedAt = now
                                                )
                                                stageEventDao.insertSync(
                                                    OrderHandoverWriteAccess,
                                                    ProductionStageEventEntity(
                                                        id = uuidGenerator(),
                                                        businessId = businessId,
                                                        orderId = order.id,
                                                        orderItemId = itemId,
                                                        orderItemProductionStageId = stage.id,
                                                        eventType = ProductionStageEventType.STARTED.name,
                                                        previousStatus = OrderItemStageStatus.PENDING.name,
                                                        newStatus = OrderItemStageStatus.IN_PROGRESS.name,
                                                        performedByUserId = authorized.actor.id,
                                                        notes = "Serah terima #$handoverNumber dimulai",
                                                        createdAt = now
                                                    )
                                                )
                                                curStatus = OrderItemStageStatus.IN_PROGRESS
                                                curStartedAt = startTs
                                            }

                                            if (itemFullyHandedOver && curStatus == OrderItemStageStatus.IN_PROGRESS) {
                                                val startTs = curStartedAt ?: now
                                                val completeTs = maxOf(now, startTs)
                                                itemStageDao.updateStageLifecycleSync(
                                                    access = OrderHandoverWriteAccess,
                                                    businessId = businessId,
                                                    stageId = stage.id,
                                                    status = OrderItemStageStatus.COMPLETED.name,
                                                    startedAt = startTs,
                                                    completedAt = completeTs,
                                                    updatedAt = completeTs
                                                )
                                                stageEventDao.insertSync(
                                                    OrderHandoverWriteAccess,
                                                    ProductionStageEventEntity(
                                                        id = uuidGenerator(),
                                                        businessId = businessId,
                                                        orderId = order.id,
                                                        orderItemId = itemId,
                                                        orderItemProductionStageId = stage.id,
                                                        eventType = ProductionStageEventType.COMPLETED.name,
                                                        previousStatus = OrderItemStageStatus.IN_PROGRESS.name,
                                                        newStatus = OrderItemStageStatus.COMPLETED.name,
                                                        performedByUserId = authorized.actor.id,
                                                        notes = "Serah terima #$handoverNumber selesai",
                                                        createdAt = completeTs
                                                    )
                                                )
                                            }
                                        }

                                        val newOrderStatus = if (!isPartialAfterHandover) {
                                            OrderStatus.HANDED_OVER
                                        } else {
                                            OrderStatus.PARTIALLY_HANDED_OVER
                                        }
                                        val orderHandedOverAt = if (newOrderStatus == OrderStatus.HANDED_OVER) now else null
                                        orderDao.updateOrderStatusAndCompletionSync(
                                            access = OrderHandoverOrderStatusAccess,
                                            businessId = businessId,
                                            orderId = order.id,
                                            orderStatus = newOrderStatus.name,
                                            actualCompletedAt = order.actualCompletedAt,
                                            handedOverAt = orderHandedOverAt,
                                            updatedAt = maxOf(now, order.updatedAt)
                                        )

                                        DomainCRepositorySupport.insertAuditLogSync(
                                            database = database,
                                            businessId = businessId,
                                            actorUserId = authorized.actor.id,
                                            action = AuditAction.HANDOVER_EXECUTED,
                                            entityType = AuditEntityType.ORDER_HANDOVER,
                                            entityId = handoverEntity.id,
                                            afterFields = mapOf(
                                                "order_id" to order.id,
                                                "handover_number" to handoverEntity.handoverNumber,
                                                "handover_status" to handoverEntity.handoverStatus,
                                                "payment_override_used" to request.paymentOverrideUsed,
                                                "previous_order_status" to prevOrderStatus.name,
                                                "new_order_status" to newOrderStatus.name,
                                                "item_count" to handoverItemEntities.size,
                                                "idempotency_key" to handoverEntity.idempotencyKey,
                                                "payload_hash" to handoverEntity.payloadHash
                                            ),
                                            reason = cleanOverrideReason ?: notes,
                                            deviceId = authorized.deviceId,
                                            correlationId = idempotencyKey,
                                            createdAtUtcMillis = now,
                                            uuidGenerator = uuidGenerator
                                        )

                                        if (request.paymentOverrideUsed) {
                                            DomainCRepositorySupport.insertAuditLogSync(
                                                database = database,
                                                businessId = businessId,
                                                actorUserId = authorized.actor.id,
                                                action = AuditAction.HANDOVER_PAYMENT_OVERRIDDEN,
                                                entityType = AuditEntityType.ORDER_HANDOVER,
                                                entityId = handoverEntity.id,
                                                afterFields = mapOf(
                                                    "order_id" to order.id,
                                                    "handover_id" to handoverEntity.id,
                                                    "handover_number" to handoverEntity.handoverNumber,
                                                    "payment_status" to order.paymentStatus,
                                                    "grand_total" to order.grandTotal
                                                ),
                                                reason = cleanOverrideReason,
                                                deviceId = authorized.deviceId,
                                                correlationId = idempotencyKey,
                                                createdAtUtcMillis = now,
                                                uuidGenerator = uuidGenerator
                                            )
                                        }

                                        OrderHandoverExecuteResult.Executed(
                                            handover = handoverEntity.toDomain(handoverItemEntities),
                                            updatedOrderStatus = newOrderStatus,
                                            paymentStatus = paymentStatus ?: PaymentStatus.UNPAID,
                                            itemRemaining = postRemaining
                                        )
                                    }
                                )
                            }
                            when (execution) {
                                is LeaseExecutionResult.Executed -> execution.value
                                is LeaseExecutionResult.Invalidated -> OrderHandoverExecuteResult.AuthorizationFailure(
                                    reason = mapInvalidationReason(execution.reason),
                                    message = "Sesi berakhir atau digantikan sebelum serah terima disimpan."
                                )
                            }
                        } catch (e: CancellationException) {
                            throw e
                        } catch (e: DatabaseMaintenanceInProgressException) {
                            throw e
                        } catch (e: SQLiteException) {
                            OrderHandoverExecuteResult.DatabaseError("Gagal menyimpan transaksi serah terima.", e)
                        } catch (e: Exception) {
                            OrderHandoverExecuteResult.DatabaseError("Terjadi kesalahan saat menjalankan serah terima.", e)
                        }
                    }
                }
            }
        } finally {
            lease.close()
        }
    }

    override suspend fun cancelHandover(request: CancelOrderHandoverRequest): OrderHandoverCancelResult {
        val handoverId = request.handoverId.trim()
        val idempotencyKey = request.idempotencyKey.trim()
        val reason = request.reason.trim()
        if (handoverId.isEmpty()) {
            return OrderHandoverCancelResult.ValidationFailure("handover_id", "ID serah terima wajib diisi.")
        }
        if (idempotencyKey.isEmpty()) {
            return OrderHandoverCancelResult.ValidationFailure("idempotency_key", "Idempotency key pembatalan serah terima wajib diisi.")
        }
        if (reason.isEmpty()) {
            return OrderHandoverCancelResult.ValidationFailure("reason", "Alasan pembatalan serah terima wajib diisi.")
        }

        val lease = sessionStore.acquireMutationLease()
            ?: return OrderHandoverCancelResult.AuthorizationFailure(
                ProductionAuthFailureReason.UNAUTHENTICATED_SESSION,
                "Sesi pengguna tidak ditemukan."
            )

        return try {
            val session = lease.session
            if (DomainCRepositorySupport.isInvalidSessionShape(session)) {
                return OrderHandoverCancelResult.AuthorizationFailure(
                    ProductionAuthFailureReason.INVALID_SESSION,
                    "Sesi pengguna tidak valid."
                )
            }

            withContext(ioDispatcher) {
                coroutineContext.ensureActive()
                lease.invalidationReasonOrNull()?.let { invalidReason ->
                    return@withContext OrderHandoverCancelResult.AuthorizationFailure(
                        reason = mapInvalidationReason(invalidReason),
                        message = "Sesi berakhir atau digantikan sebelum pembatalan serah terima disimpan."
                    )
                }

                val payloadHash = try {
                    payloadHasher.hashHandoverCancellationPayload(
                        businessId = session.businessId.trim(),
                        handoverId = handoverId,
                        reason = reason
                    )
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    return@withContext OrderHandoverCancelResult.DatabaseError(
                        "Terjadi kesalahan saat menyiapkan pembatalan serah terima.",
                        e
                    )
                }
                coroutineContext.ensureActive()

                databaseOperationCoordinator.withDatabaseOperation {
                    coroutineContext.ensureActive()
                    writeMutex.withLock {
                        coroutineContext.ensureActive()
                        lease.invalidationReasonOrNull()?.let { invalidReason ->
                            return@withLock OrderHandoverCancelResult.AuthorizationFailure(
                                reason = mapInvalidationReason(invalidReason),
                                message = "Sesi berakhir atau digantikan sebelum pembatalan serah terima disimpan."
                            )
                        }
                        try {
                            cancelFailureHook.onCheckpoint(HandoverCancelCheckpoint.BEFORE_VERIFIED_LEASE)
                            when (
                                val execution = sessionStore.executeWithVerifiedLease(lease) {
                                    database.runInTransaction(
                                        Callable {
                                            val auth = DomainCRepositorySupport.validateActorAndPermissionInTxSync(
                                                database = database,
                                                session = session,
                                                requiredAnyOfPermissions = setOf(PermissionCode.HANDOVER_CANCEL)
                                            )
                                            if (auth is DomainCActorAuthResult.Denied) {
                                                return@Callable OrderHandoverCancelResult.AuthorizationFailure(auth.reason, auth.message)
                                            }
                                            val authorized = auth as DomainCActorAuthResult.Authorized
                                            val businessId = authorized.business.id

                                            val existingCancellation = handoverCancellationDao.getByIdempotencyKeySync(
                                                businessId = businessId,
                                                idempotencyKey = idempotencyKey
                                            )
                                        if (existingCancellation != null) {
                                            return@Callable if (existingCancellation.payloadHash == payloadHash) {
                                                val replayedHandover = handoverDao.getByIdSync(businessId, existingCancellation.handoverId)
                                                    ?: return@Callable OrderHandoverCancelResult.NotFound
                                                val replayedOrder = orderDao.getByIdInBusinessSync(businessId, replayedHandover.orderId)
                                                    ?: return@Callable OrderHandoverCancelResult.StateConflict(
                                                        "Pesanan induk serah terima tidak ditemukan."
                                                    )
                                                val orderItems = orderDao.listItemsByOrderSync(businessId, replayedOrder.id)
                                                val items = handoverItemDao.listByHandoverSync(businessId, replayedHandover.id)
                                                val remaining = computeRemainingList(businessId, replayedOrder, orderItems)
                                                OrderHandoverCancelResult.IdempotentReplay(
                                                    cancellationId = existingCancellation.id,
                                                    handover = replayedHandover.toDomain(items),
                                                    updatedOrderStatus = OrderStatus.fromStorage(replayedOrder.orderStatus),
                                                    itemRemaining = remaining
                                                )
                                            } else {
                                                OrderHandoverCancelResult.IdempotencyConflict(
                                                    existingCancellationId = existingCancellation.id,
                                                    existingHandoverId = existingCancellation.handoverId,
                                                    message = "Idempotency key pembatalan serah terima sudah digunakan untuk payload berbeda."
                                                )
                                            }
                                        }

                                        val handover = handoverDao.getByIdSync(businessId, handoverId)
                                            ?: return@Callable OrderHandoverCancelResult.NotFound
                                        val order = orderDao.getByIdInBusinessSync(businessId, handover.orderId)
                                            ?: return@Callable OrderHandoverCancelResult.StateConflict(
                                                "Pesanan induk serah terima tidak ditemukan."
                                            )
                                        val orderItems = orderDao.listItemsByOrderSync(businessId, order.id)

                                        val currentHandoverStatus = OrderHandoverStatus.fromStorage(handover.handoverStatus)
                                        val existingHandoverCancel = handoverCancellationDao.getByHandoverIdSync(businessId, handover.id)
                                        if (currentHandoverStatus == OrderHandoverStatus.CANCELLED || existingHandoverCancel != null) {
                                            return@Callable OrderHandoverCancelResult.StateConflict(
                                                "Serah terima sudah dibatalkan sebelumnya."
                                            )
                                        }

                                        val prevOrderStatus = OrderStatus.fromStorage(order.orderStatus)
                                        if (prevOrderStatus == OrderStatus.CANCELLED) {
                                            return@Callable OrderHandoverCancelResult.StateConflict(
                                                "Pesanan induk sudah dibatalkan."
                                            )
                                        }

                                        val now = utcTimeProvider()
                                        cancelFailureHook.onCheckpoint(HandoverCancelCheckpoint.BEFORE_C16_INSERT)
                                        val cancellationEntity = OrderHandoverCancellationEntity(
                                            id = uuidGenerator(),
                                            businessId = businessId,
                                            handoverId = handover.id,
                                            idempotencyKey = idempotencyKey,
                                            payloadHash = payloadHash,
                                            reason = reason,
                                            cancelledByUserId = authorized.actor.id,
                                            createdAt = now
                                        )
                                        handoverCancellationDao.insertSync(OrderHandoverWriteAccess, cancellationEntity)
                                        cancelFailureHook.onCheckpoint(HandoverCancelCheckpoint.AFTER_C16_INSERT)

                                        val updatedHandoverRows = handoverDao.updateHandoverStatusSync(
                                            access = OrderHandoverWriteAccess,
                                            businessId = businessId,
                                            handoverId = handover.id,
                                            handoverStatus = OrderHandoverStatus.CANCELLED.name
                                        )
                                        check(updatedHandoverRows == 1) {
                                            "Gagal memperbarui status handover ke CANCELLED."
                                        }
                                        cancelFailureHook.onCheckpoint(HandoverCancelCheckpoint.AFTER_C11_UPDATE)

                                        val remaining = computeRemainingList(businessId, order, orderItems)
                                        val remainingByItemId = remaining.associateBy { it.orderItemId }

                                        // DEC-150 / DEC-151: Reopen completed HANDED_OVER stages when active qty falls below full ordered qty
                                        for (item in orderItems) {
                                            val rem = remainingByItemId[item.id] ?: continue
                                            if (rem.remainingQuantity > 0) {
                                                val stage = itemStageDao.getHandedOverStageForItemSync(
                                                    businessId = businessId,
                                                    orderId = order.id,
                                                    orderItemId = item.id
                                                ) ?: continue
                                                if (stage.status == OrderItemStageStatus.COMPLETED.name) {
                                                    val startTs = stage.startedAt ?: now
                                                    val updatedStageRows = itemStageDao.updateStageLifecycleSync(
                                                        access = OrderHandoverWriteAccess,
                                                        businessId = businessId,
                                                        stageId = stage.id,
                                                        status = OrderItemStageStatus.IN_PROGRESS.name,
                                                        startedAt = startTs,
                                                        completedAt = null,
                                                        updatedAt = now
                                                    )
                                                    check(updatedStageRows == 1) {
                                                        "Gagal membuka kembali tahap HANDED_OVER ke IN_PROGRESS."
                                                    }
                                                    stageEventDao.insertSync(
                                                        OrderHandoverWriteAccess,
                                                        ProductionStageEventEntity(
                                                            id = uuidGenerator(),
                                                            businessId = businessId,
                                                            orderId = order.id,
                                                            orderItemId = item.id,
                                                            orderItemProductionStageId = stage.id,
                                                            eventType = ProductionStageEventType.REOPENED.name,
                                                            previousStatus = OrderItemStageStatus.COMPLETED.name,
                                                            newStatus = OrderItemStageStatus.IN_PROGRESS.name,
                                                            performedByUserId = authorized.actor.id,
                                                            notes = reason,
                                                            createdAt = now
                                                        )
                                                    )
                                                }
                                            }
                                        }

                                        val allFullyHandedOver = remaining.isNotEmpty() && remaining.all { it.remainingQuantity == 0 }
                                        val anyActiveHandoverRemaining = remaining.any { it.totalHandedOverQuantity > 0 }
                                        val newOrderStatus = when {
                                            allFullyHandedOver -> OrderStatus.HANDED_OVER
                                            anyActiveHandoverRemaining -> OrderStatus.PARTIALLY_HANDED_OVER
                                            else -> OrderStatus.READY_FOR_HANDOVER
                                        }
                                        val newHandedOverAt = if (newOrderStatus == OrderStatus.HANDED_OVER) {
                                            order.handedOverAt ?: now
                                        } else {
                                            null
                                        }
                                        val updatedOrderRows = orderDao.updateOrderStatusAndCompletionSync(
                                            access = OrderHandoverOrderStatusAccess,
                                            businessId = businessId,
                                            orderId = order.id,
                                            orderStatus = newOrderStatus.name,
                                            actualCompletedAt = order.actualCompletedAt,
                                            handedOverAt = newHandedOverAt,
                                            updatedAt = maxOf(now, order.updatedAt)
                                        )
                                        check(updatedOrderRows == 1) {
                                            "Gagal memperbarui status pesanan saat pembatalan serah terima."
                                        }
                                        cancelFailureHook.onCheckpoint(HandoverCancelCheckpoint.AFTER_ORDER_UPDATE)

                                        DomainCRepositorySupport.insertAuditLogSync(
                                            database = database,
                                            businessId = businessId,
                                            actorUserId = authorized.actor.id,
                                            action = AuditAction.HANDOVER_CANCELLED,
                                            entityType = AuditEntityType.ORDER_HANDOVER,
                                            entityId = handover.id,
                                            afterFields = mapOf(
                                                "cancellation_id" to cancellationEntity.id,
                                                "order_id" to order.id,
                                                "handover_number" to handover.handoverNumber,
                                                "previous_handover_status" to currentHandoverStatus.name,
                                                "new_handover_status" to OrderHandoverStatus.CANCELLED.name,
                                                "previous_order_status" to prevOrderStatus.name,
                                                "new_order_status" to newOrderStatus.name,
                                                "idempotency_key" to idempotencyKey,
                                                "payload_hash" to payloadHash
                                            ),
                                            reason = reason,
                                            deviceId = authorized.deviceId,
                                            correlationId = idempotencyKey,
                                            createdAtUtcMillis = now,
                                            uuidGenerator = uuidGenerator
                                        )
                                        cancelFailureHook.onCheckpoint(HandoverCancelCheckpoint.AFTER_AUDIT_INSERT)

                                        val reloadedHandover = handoverDao.getByIdSync(businessId, handover.id)!!
                                        val items = handoverItemDao.listByHandoverSync(businessId, handover.id)
                                        OrderHandoverCancelResult.Cancelled(
                                            handover = reloadedHandover.toDomain(items),
                                            updatedOrderStatus = newOrderStatus,
                                            itemRemaining = remaining
                                        )
                                    }
                                )
                            }
                        ) {
                            is LeaseExecutionResult.Executed -> execution.value
                            is LeaseExecutionResult.Invalidated -> OrderHandoverCancelResult.AuthorizationFailure(
                                reason = mapInvalidationReason(execution.reason),
                                message = "Sesi berakhir atau digantikan sebelum pembatalan serah terima disimpan."
                            )
                        }
                        } catch (e: CancellationException) {
                            throw e
                        } catch (e: DatabaseMaintenanceInProgressException) {
                            throw e
                        } catch (e: SQLiteException) {
                            OrderHandoverCancelResult.DatabaseError("Gagal membatalkan serah terima.", e)
                        } catch (e: Exception) {
                            OrderHandoverCancelResult.DatabaseError("Terjadi kesalahan saat membatalkan serah terima.", e)
                        }
                    }
                }
            }
        } finally {
            lease.close()
        }
    }

    override suspend fun getOrderHandoverSummary(orderId: String): OrderHandoverListResult {
        val trimmedOrderId = orderId.trim()
        if (trimmedOrderId.isEmpty()) return OrderHandoverListResult.OrderNotFound

        val lease = sessionStore.acquireMutationLease()
            ?: return OrderHandoverListResult.AuthorizationFailure(
                ProductionAuthFailureReason.UNAUTHENTICATED_SESSION,
                "Sesi pengguna tidak ditemukan."
            )
        return try {
            val session = lease.session
            if (DomainCRepositorySupport.isInvalidSessionShape(session)) {
                return OrderHandoverListResult.AuthorizationFailure(
                    ProductionAuthFailureReason.INVALID_SESSION,
                    "Sesi pengguna tidak valid."
                )
            }
            withContext(ioDispatcher) {
                coroutineContext.ensureActive()
                lease.invalidationReasonOrNull()?.let { invalidReason ->
                    return@withContext OrderHandoverListResult.AuthorizationFailure(
                        reason = mapInvalidationReason(invalidReason),
                        message = "Sesi berakhir atau digantikan."
                    )
                }
                databaseOperationCoordinator.withDatabaseOperation {
                    coroutineContext.ensureActive()
                    lease.invalidationReasonOrNull()?.let { invalidReason ->
                        return@withDatabaseOperation OrderHandoverListResult.AuthorizationFailure(
                            reason = mapInvalidationReason(invalidReason),
                            message = "Sesi berakhir atau digantikan."
                        )
                    }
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
                                            return@Callable OrderHandoverListResult.AuthorizationFailure(auth.reason, auth.message)
                                        }
                                        val businessId = (auth as DomainCActorAuthResult.Authorized).business.id
                                        val order = orderDao.getByIdInBusinessSync(businessId, trimmedOrderId)
                                            ?: return@Callable OrderHandoverListResult.OrderNotFound
                                        val orderItems = orderDao.listItemsByOrderSync(businessId, order.id)
                                        val handovers = handoverDao.listByOrderSync(businessId, order.id).map { header ->
                                            val items = handoverItemDao.listByHandoverSync(businessId, header.id)
                                            header.toDomain(items)
                                        }
                                        val remaining = computeRemainingList(businessId, order, orderItems)
                                        OrderHandoverListResult.Success(
                                            handovers = handovers,
                                            itemRemaining = remaining
                                        )
                                    }
                                )
                            }
                        ) {
                            is LeaseExecutionResult.Executed -> execution.value
                            is LeaseExecutionResult.Invalidated -> OrderHandoverListResult.AuthorizationFailure(
                                reason = mapInvalidationReason(execution.reason),
                                message = "Sesi berakhir atau digantikan."
                            )
                        }
                    } catch (e: CancellationException) {
                        throw e
                    } catch (e: DatabaseMaintenanceInProgressException) {
                        throw e
                    } catch (e: Exception) {
                        OrderHandoverListResult.DatabaseError("Gagal memuat ringkasan serah terima pesanan.", e)
                    }
                }
            }
        } finally {
            lease.close()
        }
    }

    private fun computeRemainingList(
        businessId: String,
        order: OrderEntity,
        orderItems: List<OrderItemEntity>
    ): List<OrderItemHandoverRemaining> {
        val activeTotals = handoverItemDao
            .listActiveHandedOverTotalsByOrderSync(businessId, order.id)
            .associate { it.orderItemId to it.totalHandedOver.toInt() }
        return orderItems.map { item ->
            val totalOrdered = DomainCRepositorySupport.totalOrderedMeasure(item)
            val totalHandedOver = activeTotals[item.id] ?: 0
            OrderItemHandoverRemaining(
                orderItemId = item.id,
                serviceNameSnapshot = item.serviceNameSnapshot,
                unitCodeSnapshot = ServiceUnitCode.fromStorage(item.unitCodeSnapshot),
                totalOrderedQuantity = totalOrdered,
                totalHandedOverQuantity = totalHandedOver,
                remainingQuantity = (totalOrdered - totalHandedOver).coerceAtLeast(0)
            )
        }
    }

    private fun mapInvalidationReason(reason: SessionInvalidationReason): ProductionAuthFailureReason =
        when (reason) {
            SessionInvalidationReason.CLEARED -> ProductionAuthFailureReason.UNAUTHENTICATED_SESSION
            SessionInvalidationReason.REPLACED -> ProductionAuthFailureReason.INVALID_SESSION
        }
}
