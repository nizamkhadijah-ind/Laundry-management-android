package com.nizamkhadijah.laundrymanagement.data.local.dao

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import com.nizamkhadijah.laundrymanagement.data.local.entity.OrderAdjustmentEntity
import com.nizamkhadijah.laundrymanagement.data.local.entity.OrderEntity
import com.nizamkhadijah.laundrymanagement.data.local.entity.OrderItemEntity
import com.nizamkhadijah.laundrymanagement.data.repository.B10OrderDaoWriteAccess
import com.nizamkhadijah.laundrymanagement.data.repository.DomainCOrderStatusWriteAccess
import com.nizamkhadijah.laundrymanagement.data.repository.DomainDOrderPaymentStatusWriteAccess
import com.nizamkhadijah.laundrymanagement.data.repository.OrderCreationRepositoryImpl
import com.nizamkhadijah.laundrymanagement.data.repository.PaymentRepositoryImpl
import com.nizamkhadijah.laundrymanagement.domain.order.PaymentStatus

/**
 * Room DAO for B10 `orders`, B11 `order_items`, and B12 `order_adjustments`.
 *
 * Raw `@Insert` primitives are `protected`, and repository mutations require BOTH
 * `@OptIn(RepositoryOnlyOrderDaoWrite::class)` and the package-sealed [B10OrderDaoWriteAccess]
 * witness owned privately by [OrderCreationRepositoryImpl].
 */
@Dao
abstract class OrderDao {

    @Insert(onConflict = OnConflictStrategy.ABORT)
    protected abstract fun insertOrderRawSync(entity: OrderEntity)

    @Insert(onConflict = OnConflictStrategy.ABORT)
    protected abstract fun insertOrderItemsRawSync(entities: List<OrderItemEntity>)

    @Insert(onConflict = OnConflictStrategy.ABORT)
    protected abstract fun insertOrderAdjustmentsRawSync(entities: List<OrderAdjustmentEntity>)

    @Query(
        """
        UPDATE orders
        SET order_status = :orderStatus,
            actual_completed_at = :actualCompletedAt,
            handed_over_at = :handedOverAt,
            updated_at = :updatedAt
        WHERE business_id = :businessId
          AND id = :orderId
        """
    )
    protected abstract fun updateOrderStatusAndCompletionRawSync(
        businessId: String,
        orderId: String,
        orderStatus: String,
        actualCompletedAt: Long?,
        handedOverAt: Long?,
        updatedAt: Long
    ): Int

    @Query(
        """
        UPDATE orders
        SET payment_status = :paymentStatus,
            updated_at = :updatedAt
        WHERE business_id = :businessId
          AND id = :orderId
        """
    )
    protected abstract fun updateOrderPaymentStatusRawSync(
        businessId: String,
        orderId: String,
        paymentStatus: String,
        updatedAt: Long
    ): Int

    @RepositoryOnlyOrderDaoWrite
    @OptIn(RepositoryOnlyOrderDaoWrite::class)
    internal fun insertOrderSync(
        access: B10OrderDaoWriteAccess,
        entity: OrderEntity
    ) {
        check(OrderCreationRepositoryImpl.isAuthorizedWriteAccess(access)) {
            "Unauthorized direct call to OrderDao.insertOrderSync."
        }
        insertOrderRawSync(entity)
    }

    @RepositoryOnlyOrderDaoWrite
    @OptIn(RepositoryOnlyOrderDaoWrite::class)
    internal fun insertOrderItemsSync(
        access: B10OrderDaoWriteAccess,
        entities: List<OrderItemEntity>
    ) {
        check(OrderCreationRepositoryImpl.isAuthorizedWriteAccess(access)) {
            "Unauthorized direct call to OrderDao.insertOrderItemsSync."
        }
        require(entities.isNotEmpty()) { "Order must contain at least one order item." }
        insertOrderItemsRawSync(entities)
    }

    @RepositoryOnlyOrderDaoWrite
    @OptIn(RepositoryOnlyOrderDaoWrite::class)
    internal fun insertOrderAdjustmentsSync(
        access: B10OrderDaoWriteAccess,
        entities: List<OrderAdjustmentEntity>
    ) {
        check(OrderCreationRepositoryImpl.isAuthorizedWriteAccess(access)) {
            "Unauthorized direct call to OrderDao.insertOrderAdjustmentsSync."
        }
        if (entities.isEmpty()) return
        insertOrderAdjustmentsRawSync(entities)
    }

    @RepositoryOnlyDomainCOrderStatusWrite
    @OptIn(RepositoryOnlyDomainCOrderStatusWrite::class)
    internal fun updateOrderStatusAndCompletionSync(
        @Suppress("UNUSED_PARAMETER") access: DomainCOrderStatusWriteAccess,
        businessId: String,
        orderId: String,
        orderStatus: String,
        actualCompletedAt: Long?,
        handedOverAt: Long?,
        updatedAt: Long
    ): Int {
        return updateOrderStatusAndCompletionRawSync(
            businessId = businessId,
            orderId = orderId,
            orderStatus = orderStatus,
            actualCompletedAt = actualCompletedAt,
            handedOverAt = handedOverAt,
            updatedAt = updatedAt
        )
    }

    @RepositoryOnlyDomainDOrderPaymentStatusWrite
    @OptIn(RepositoryOnlyDomainDOrderPaymentStatusWrite::class)
    internal fun updateOrderPaymentStatusSync(
        access: DomainDOrderPaymentStatusWriteAccess,
        businessId: String,
        orderId: String,
        paymentStatus: PaymentStatus,
        updatedAt: Long
    ): Int {
        check(PaymentRepositoryImpl.isAuthorizedOrderPaymentStatusWriteAccess(access)) {
            "Unauthorized direct call to OrderDao.updateOrderPaymentStatusSync."
        }
        return updateOrderPaymentStatusRawSync(
            businessId = businessId,
            orderId = orderId,
            paymentStatus = paymentStatus.name,
            updatedAt = updatedAt
        )
    }

    @Query("SELECT * FROM orders WHERE id = :orderId LIMIT 1")
    abstract fun getByIdSync(orderId: String): OrderEntity?

    @Query("SELECT * FROM orders WHERE business_id = :businessId AND id = :orderId LIMIT 1")
    abstract fun getByIdInBusinessSync(businessId: String, orderId: String): OrderEntity?

    @Query(
        """
        SELECT * FROM orders
        WHERE business_id = :businessId
          AND idempotency_key = :idempotencyKey
        LIMIT 1
        """
    )
    abstract fun getByIdempotencyKeySync(
        businessId: String,
        idempotencyKey: String
    ): OrderEntity?

    @Query(
        """
        SELECT * FROM orders
        WHERE business_id = :businessId
          AND order_number = :orderNumber
        LIMIT 1
        """
    )
    abstract fun getByOrderNumberSync(
        businessId: String,
        orderNumber: String
    ): OrderEntity?

    @Query(
        """
        SELECT * FROM orders
        WHERE business_id = :businessId
        ORDER BY created_at DESC, id ASC
        LIMIT :limit OFFSET :offset
        """
    )
    abstract fun listByBusinessSync(
        businessId: String,
        limit: Int = 100,
        offset: Int = 0
    ): List<OrderEntity>

    @Query(
        """
        SELECT * FROM orders
        WHERE business_id = :businessId
          AND order_status NOT IN ('HANDED_OVER', 'CANCELLED')
        ORDER BY CASE WHEN estimated_completion_at IS NULL THEN 1 ELSE 0 END ASC,
                 estimated_completion_at ASC,
                 updated_at ASC,
                 id ASC
        LIMIT :limit
        """
    )
    abstract fun listActiveForRemindersSync(
        businessId: String,
        limit: Int = 200
    ): List<OrderEntity>

    @Query(
        """
        SELECT * FROM orders
        WHERE business_id = :businessId
          AND order_status NOT IN ('HANDED_OVER', 'CANCELLED')
          AND (:afterId = '' OR id > :afterId)
        ORDER BY id ASC
        LIMIT :limit
        """
    )
    abstract fun listActiveForRemindersAfterIdSync(
        businessId: String,
        afterId: String,
        limit: Int
    ): List<OrderEntity>

    @Query(
        """
        SELECT * FROM order_items
        WHERE business_id = :businessId
          AND order_id = :orderId
        ORDER BY created_at ASC, id ASC
        """
    )
    abstract fun listItemsByOrderSync(
        businessId: String,
        orderId: String
    ): List<OrderItemEntity>

    @Query(
        """
        SELECT * FROM order_items
        WHERE business_id = :businessId
          AND id = :orderItemId
        LIMIT 1
        """
    )
    abstract fun getOrderItemByIdSync(
        businessId: String,
        orderItemId: String
    ): OrderItemEntity?

    fun getItemByIdSync(
        businessId: String,
        orderItemId: String
    ): OrderItemEntity? = getOrderItemByIdSync(businessId, orderItemId)

    @Query(
        """
        SELECT * FROM order_adjustments
        WHERE business_id = :businessId
          AND order_id = :orderId
        ORDER BY created_at ASC, id ASC
        """
    )
    abstract fun listAdjustmentsByOrderSync(
        businessId: String,
        orderId: String
    ): List<OrderAdjustmentEntity>

    @Query("SELECT COUNT(*) FROM orders WHERE business_id = :businessId")
    abstract fun countByBusinessSync(businessId: String): Int

    @Query(
        """
        SELECT COUNT(*) FROM orders
        WHERE business_id = :businessId
          AND created_at >= :startUtcMillis
          AND created_at < :endUtcMillis
        """
    )
    abstract fun countCreatedInRangeSync(
        businessId: String,
        startUtcMillis: Long,
        endUtcMillis: Long
    ): Int

    @Query("SELECT COUNT(*) FROM orders")
    abstract suspend fun countAll(): Int
}
