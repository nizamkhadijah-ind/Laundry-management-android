package com.nizamkhadijah.laundrymanagement.data.repository

import android.database.sqlite.SQLiteException
import com.nizamkhadijah.laundrymanagement.data.local.database.AppDatabase
import com.nizamkhadijah.laundrymanagement.domain.model.BusinessStatus
import com.nizamkhadijah.laundrymanagement.domain.model.UserRole
import com.nizamkhadijah.laundrymanagement.domain.model.UserSessionStatus
import com.nizamkhadijah.laundrymanagement.domain.model.UserStatus
import com.nizamkhadijah.laundrymanagement.domain.order.OrderListResult
import com.nizamkhadijah.laundrymanagement.domain.order.OrderReadRepository
import com.nizamkhadijah.laundrymanagement.domain.order.OrderStatus
import com.nizamkhadijah.laundrymanagement.domain.order.OrderSummaryItem
import com.nizamkhadijah.laundrymanagement.domain.order.PaymentStatus
import com.nizamkhadijah.laundrymanagement.domain.security.LeaseExecutionResult
import com.nizamkhadijah.laundrymanagement.domain.security.ProcessAuthSessionStore
import com.nizamkhadijah.laundrymanagement.domain.security.SessionInvalidationReason
import java.util.concurrent.Callable
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext

class OrderReadRepositoryImpl(
    private val database: AppDatabase,
    private val sessionStore: ProcessAuthSessionStore,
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
                try {
                    when (
                        val execution = sessionStore.executeWithVerifiedLease(lease) {
                            database.runInTransaction(
                                Callable {
                                    val business = businessDao.getBusinessByIdSync(businessId)
                                        ?: return@Callable OrderListResult.InvalidSession
                                    val businessStatus = runCatching {
                                        BusinessStatus.fromStorage(business.businessStatus)
                                    }.getOrNull()
                                    if (businessStatus != BusinessStatus.ACTIVE) {
                                        return@Callable OrderListResult.InvalidSession
                                    }

                                    val actor = userDao.getUserByIdSync(actorId)
                                        ?: return@Callable OrderListResult.InvalidSession
                                    if (actor.businessId != business.id) {
                                        return@Callable OrderListResult.InvalidSession
                                    }
                                    val actorStatus = runCatching {
                                        UserStatus.fromStorage(actor.status)
                                    }.getOrNull()
                                    val actorRole = runCatching {
                                        UserRole.fromStorage(actor.role)
                                    }.getOrNull()
                                    if (actorStatus != UserStatus.ACTIVE || actorRole == null) {
                                        return@Callable OrderListResult.InvalidSession
                                    }

                                    val boundSessionId = session.userSessionId?.trim()?.takeIf { it.isNotEmpty() }
                                    if (boundSessionId != null) {
                                        val storedSession = userSessionDao.getSessionByIdSync(boundSessionId)
                                            ?: return@Callable OrderListResult.InvalidSession
                                        val storedStatus = runCatching {
                                            UserSessionStatus.fromStorage(storedSession.status)
                                        }.getOrNull()
                                        if (storedSession.businessId != business.id ||
                                            storedSession.userId != actor.id ||
                                            storedStatus != UserSessionStatus.ACTIVE
                                        ) {
                                            return@Callable OrderListResult.InvalidSession
                                        }
                                    }

                                    val orderEntities = orderDao.listByBusinessSync(
                                        businessId = business.id,
                                        limit = safeLimit,
                                        offset = safeOffset
                                    )
                                    val customerCache = HashMap<String, Pair<String?, String?>>()
                                    val summaries = orderEntities.map { entity ->
                                        val (customerName, customerNumber) = customerCache.getOrPut(entity.customerId) {
                                            val customer = customerDao.getByIdSync(business.id, entity.customerId)
                                            customer?.name to customer?.customerNumber
                                        }
                                        val itemCount = orderDao.listItemsByOrderSync(business.id, entity.id).size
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
        } finally {
            lease.close()
        }
    }
}
