package com.nizamkhadijah.laundrymanagement.data.repository

import android.database.sqlite.SQLiteException
import com.nizamkhadijah.laundrymanagement.data.local.database.AppDatabase
import com.nizamkhadijah.laundrymanagement.data.local.database.DatabaseOperationCoordinator
import com.nizamkhadijah.laundrymanagement.domain.model.BusinessStatus
import com.nizamkhadijah.laundrymanagement.domain.model.ServiceUnitCode
import com.nizamkhadijah.laundrymanagement.domain.model.UserRole
import com.nizamkhadijah.laundrymanagement.domain.model.UserSessionStatus
import com.nizamkhadijah.laundrymanagement.domain.model.UserStatus
import com.nizamkhadijah.laundrymanagement.domain.order.OrderAdjustmentCalculationType
import com.nizamkhadijah.laundrymanagement.domain.order.OrderAdjustmentDirection
import com.nizamkhadijah.laundrymanagement.domain.order.OrderAdjustmentType
import com.nizamkhadijah.laundrymanagement.domain.order.OrderDetail
import com.nizamkhadijah.laundrymanagement.domain.order.OrderDetailAdjustment
import com.nizamkhadijah.laundrymanagement.domain.order.OrderDetailItem
import com.nizamkhadijah.laundrymanagement.domain.order.OrderDetailResult
import com.nizamkhadijah.laundrymanagement.domain.order.OrderListResult
import com.nizamkhadijah.laundrymanagement.domain.order.OrderReadRepository
import com.nizamkhadijah.laundrymanagement.domain.order.OrderStatus
import com.nizamkhadijah.laundrymanagement.domain.order.OrderSummaryItem
import com.nizamkhadijah.laundrymanagement.domain.order.PaymentStatus
import com.nizamkhadijah.laundrymanagement.domain.security.AuthenticatedOwnerSession
import com.nizamkhadijah.laundrymanagement.domain.security.LeaseExecutionResult
import com.nizamkhadijah.laundrymanagement.domain.security.ProcessAuthSessionStore
import com.nizamkhadijah.laundrymanagement.domain.security.SessionInvalidationReason
import java.util.concurrent.Callable
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext

/**
 * Room-backed [OrderReadRepository] implementation (M6-01B-12).
 *
 * Lock ordering contract in [listOrders] and [getOrderDetail]:
 * `sessionStore.acquireMutationLease() -> in-memory session/input check -> ioDispatcher ->`
 * `ensureActive -> databaseOperationCoordinator.withDatabaseOperation ->`
 * `sessionStore.executeWithVerifiedLease -> single AppDatabase.runInTransaction`
 * (`lease.close()` in `finally`).
 */
class OrderReadRepositoryImpl(
    private val database: AppDatabase,
    private val sessionStore: ProcessAuthSessionStore,
    private val databaseOperationCoordinator: DatabaseOperationCoordinator,
    private val ioDispatcher: CoroutineDispatcher = Dispatchers.IO
) : OrderReadRepository {

    private val businessDao = database.businessDao()
    private val userDao = database.userDao()
    private val userSessionDao = database.userSessionDao()
    private val customerDao = database.customerDao()
    private val orderDao = database.orderDao()

    override suspend fun listOrders(limit: Int, offset: Int): OrderListResult {
        val lease = sessionStore.acquireMutationLease()
            ?: return OrderListResult.UnauthenticatedSession

        return try {
            val session = lease.session
            val businessId = session.businessId.trim()
            val actorId = session.ownerId.trim()
            if (businessId.isEmpty() || actorId.isEmpty()) {
                return OrderListResult.InvalidSession
            }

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
                                        val validBusinessId = validateSessionInActiveTransaction(
                                            session = session,
                                            businessId = businessId,
                                            actorId = actorId
                                        ) ?: return@Callable OrderListResult.InvalidSession

                                        val orderEntities = orderDao.listByBusinessSync(
                                            businessId = validBusinessId,
                                            limit = safeLimit,
                                            offset = safeOffset
                                        )
                                        val customerCache = HashMap<String, Pair<String?, String?>>()
                                        val summaries = orderEntities.map { entity ->
                                            val (customerName, customerNumber) = customerCache.getOrPut(entity.customerId) {
                                                val customer = customerDao.getByIdSync(validBusinessId, entity.customerId)
                                                customer?.name to customer?.customerNumber
                                            }
                                            val itemCount = orderDao.listItemsByOrderSync(validBusinessId, entity.id).size
                                            OrderSummaryItem(
                                                id = entity.id,
                                                businessId = entity.businessId,
                                                customerId = entity.customerId,
                                                customerName = customerName,
                                                customerNumber = customerNumber,
                                                orderNumber = entity.orderNumber,
                                                orderStatus = OrderStatus.fromStorage(entity.orderStatus),
                                                paymentStatus = PaymentStatus.fromStorage(entity.paymentStatus),
                                                itemCount = itemCount,
                                                subtotal = entity.subtotal,
                                                discountTotal = entity.discountTotal,
                                                additionalFeeTotal = entity.additionalFeeTotal,
                                                grandTotal = entity.grandTotal,
                                                notes = entity.notes,
                                                createdAt = entity.createdAt
                                            )
                                        }
                                        OrderListResult.Success(summaries)
                                    }
                                )
                            }
                        ) {
                            is LeaseExecutionResult.Executed -> execution.value
                            is LeaseExecutionResult.Invalidated -> when (execution.reason) {
                                SessionInvalidationReason.CLEARED -> OrderListResult.UnauthenticatedSession
                                SessionInvalidationReason.REPLACED -> OrderListResult.InvalidSession
                            }
                        }
                    } catch (e: CancellationException) {
                        throw e
                    } catch (e: SQLiteException) {
                        OrderListResult.DatabaseError(
                            message = "Gagal memuat daftar pesanan dari basis data lokal.",
                            cause = e
                        )
                    } catch (e: IllegalArgumentException) {
                        OrderListResult.DatabaseError(
                            message = "Data status pesanan tidak valid pada basis data lokal.",
                            cause = e
                        )
                    } catch (e: Exception) {
                        OrderListResult.DatabaseError(
                            message = "Gagal memuat daftar pesanan.",
                            cause = e
                        )
                    }
                }
            }
        } finally {
            lease.close()
        }
    }

    override suspend fun getOrderDetail(orderId: String): OrderDetailResult {
        val lease = sessionStore.acquireMutationLease()
            ?: return OrderDetailResult.UnauthenticatedSession

        return try {
            val session = lease.session
            val businessId = session.businessId.trim()
            val actorId = session.ownerId.trim()
            if (businessId.isEmpty() || actorId.isEmpty()) {
                return OrderDetailResult.InvalidSession
            }

            val targetOrderId = orderId.trim()

            withContext(ioDispatcher) {
                coroutineContext.ensureActive()
                databaseOperationCoordinator.withDatabaseOperation {
                    coroutineContext.ensureActive()
                    try {
                        when (
                            val execution = sessionStore.executeWithVerifiedLease(lease) {
                                database.runInTransaction(
                                    Callable {
                                        val validBusinessId = validateSessionInActiveTransaction(
                                            session = session,
                                            businessId = businessId,
                                            actorId = actorId
                                        ) ?: return@Callable OrderDetailResult.InvalidSession

                                        if (targetOrderId.isEmpty()) {
                                            return@Callable OrderDetailResult.OrderNotFound
                                        }

                                        val order = orderDao.getByIdInBusinessSync(
                                            businessId = validBusinessId,
                                            orderId = targetOrderId
                                        ) ?: return@Callable OrderDetailResult.OrderNotFound

                                        val itemEntities = orderDao.listItemsByOrderSync(
                                            businessId = validBusinessId,
                                            orderId = order.id
                                        )
                                        val adjustmentEntities = orderDao.listAdjustmentsByOrderSync(
                                            businessId = validBusinessId,
                                            orderId = order.id
                                        )
                                        val customer = customerDao.getByIdSync(
                                            businessId = validBusinessId,
                                            customerId = order.customerId
                                        )

                                        val detailItems = itemEntities.map { item ->
                                            OrderDetailItem(
                                                id = item.id,
                                                serviceId = item.serviceId,
                                                serviceNameSnapshot = item.serviceNameSnapshot,
                                                serviceCodeSnapshot = item.serviceCodeSnapshot,
                                                unitCodeSnapshot = ServiceUnitCode.fromStorage(item.unitCodeSnapshot),
                                                variantId = item.variantId,
                                                variantNameSnapshot = item.variantNameSnapshot,
                                                quantity = item.quantity,
                                                actualWeightGrams = item.actualWeightGrams,
                                                billableWeightGrams = item.billableWeightGrams,
                                                unitPrice = item.unitPrice,
                                                basePriceSnapshot = item.basePriceSnapshot,
                                                lineSubtotal = item.lineSubtotal,
                                                lineDiscount = item.lineDiscount,
                                                lineAdditionalFee = item.lineAdditionalFee,
                                                lineTotal = item.lineTotal,
                                                createdAt = item.createdAt
                                            )
                                        }

                                        val detailAdjustments = adjustmentEntities.map { adj ->
                                            val type = OrderAdjustmentType.fromStorage(adj.adjustmentType)
                                            val calcType = OrderAdjustmentCalculationType.fromStorage(adj.calculationType)
                                            val direction = adj.adjustmentDirection
                                                ?.trim()
                                                ?.takeIf { it.isNotEmpty() }
                                                ?.let { OrderAdjustmentDirection.fromStorage(it) }
                                                ?: when (type) {
                                                    OrderAdjustmentType.DISCOUNT -> OrderAdjustmentDirection.DEDUCT
                                                    OrderAdjustmentType.ADDITIONAL_FEE,
                                                    OrderAdjustmentType.PRICE_CORRECTION -> OrderAdjustmentDirection.ADD
                                                }
                                            OrderDetailAdjustment(
                                                id = adj.id,
                                                orderItemId = adj.orderItemId,
                                                adjustmentType = type,
                                                calculationType = calcType,
                                                calculationValue = adj.calculationValue,
                                                calculatedAmount = adj.calculatedAmount,
                                                adjustmentDirection = direction,
                                                serviceAdditionalFeeId = adj.serviceAdditionalFeeId,
                                                feeCodeSnapshot = adj.feeCodeSnapshot,
                                                feeNameSnapshot = adj.feeNameSnapshot,
                                                calculationTypeSnapshot = adj.calculationTypeSnapshot,
                                                calculationValueSnapshot = adj.calculationValueSnapshot,
                                                calculationBaseAmountSnapshot = adj.calculationBaseAmountSnapshot,
                                                reason = adj.reason,
                                                approvedByUserId = adj.approvedByUserId,
                                                createdByUserId = adj.createdByUserId,
                                                createdAt = adj.createdAt
                                            )
                                        }

                                        OrderDetailResult.Success(
                                            OrderDetail(
                                                id = order.id,
                                                businessId = order.businessId,
                                                orderNumber = order.orderNumber,
                                                orderStatus = OrderStatus.fromStorage(order.orderStatus),
                                                paymentStatus = PaymentStatus.fromStorage(order.paymentStatus),
                                                createdAt = order.createdAt,
                                                estimatedCompletionAt = order.estimatedCompletionAt,
                                                actualCompletedAt = order.actualCompletedAt,
                                                handedOverAt = order.handedOverAt,
                                                notes = order.notes,
                                                customerId = order.customerId,
                                                customerName = customer?.name,
                                                customerNumber = customer?.customerNumber,
                                                subtotal = order.subtotal,
                                                discountTotal = order.discountTotal,
                                                additionalFeeTotal = order.additionalFeeTotal,
                                                grandTotal = order.grandTotal,
                                                items = detailItems,
                                                adjustments = detailAdjustments
                                            )
                                        )
                                    }
                                )
                            }
                        ) {
                            is LeaseExecutionResult.Executed -> execution.value
                            is LeaseExecutionResult.Invalidated -> when (execution.reason) {
                                SessionInvalidationReason.CLEARED -> OrderDetailResult.UnauthenticatedSession
                                SessionInvalidationReason.REPLACED -> OrderDetailResult.InvalidSession
                            }
                        }
                    } catch (e: CancellationException) {
                        throw e
                    } catch (e: SQLiteException) {
                        OrderDetailResult.DatabaseError(
                            message = "Gagal memuat detail pesanan dari basis data lokal.",
                            cause = e
                        )
                    } catch (e: IllegalArgumentException) {
                        OrderDetailResult.DatabaseError(
                            message = "Data detail pesanan tidak valid pada basis data lokal.",
                            cause = e
                        )
                    } catch (e: Exception) {
                        OrderDetailResult.DatabaseError(
                            message = "Gagal memuat detail pesanan.",
                            cause = e
                        )
                    }
                }
            }
        } finally {
            lease.close()
        }
    }

    private fun validateSessionInActiveTransaction(
        session: AuthenticatedOwnerSession,
        businessId: String,
        actorId: String
    ): String? {
        val business = businessDao.getBusinessByIdSync(businessId) ?: return null
        val businessStatus = runCatching {
            BusinessStatus.fromStorage(business.businessStatus)
        }.getOrNull()
        if (businessStatus != BusinessStatus.ACTIVE) {
            return null
        }

        val actor = userDao.getUserByIdSync(actorId) ?: return null
        if (actor.businessId != business.id) {
            return null
        }
        val actorStatus = runCatching {
            UserStatus.fromStorage(actor.status)
        }.getOrNull()
        val actorRole = runCatching {
            UserRole.fromStorage(actor.role)
        }.getOrNull()
        if (actorStatus != UserStatus.ACTIVE || actorRole == null) {
            return null
        }

        val boundSessionId = session.userSessionId?.trim()?.takeIf { it.isNotEmpty() }
        if (boundSessionId != null) {
            val storedSession = userSessionDao.getSessionByIdSync(boundSessionId) ?: return null
            val storedStatus = runCatching {
                UserSessionStatus.fromStorage(storedSession.status)
            }.getOrNull()
            if (storedSession.businessId != business.id ||
                storedSession.userId != actor.id ||
                storedStatus != UserSessionStatus.ACTIVE
            ) {
                return null
            }
        }

        return business.id
    }
}
