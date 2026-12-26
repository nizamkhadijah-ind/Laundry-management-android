package com.nizamkhadijah.laundrymanagement.data.local.dao

import androidx.room.ColumnInfo
import androidx.room.Dao
import androidx.room.Query
import com.nizamkhadijah.laundrymanagement.data.local.entity.CustomerEntity
import com.nizamkhadijah.laundrymanagement.data.local.entity.OrderEntity
import com.nizamkhadijah.laundrymanagement.data.local.entity.PaymentEntity

data class StatusCountTuple(
    @ColumnInfo(name = "status")
    val status: String,
    @ColumnInfo(name = "count")
    val count: Int
)

/**
 * Tenant-scoped read-only aggregation & paginated export queries for M6-04.
 * Does not modify schema or expose write primitives.
 */
@Dao
interface ReportReadDao {

    // -------------------------------------------------------------------------
    // Operational Report (Domain B/C)
    // -------------------------------------------------------------------------

    @Query(
        """
        SELECT COUNT(*) FROM orders
        WHERE business_id = :businessId
          AND created_at >= :startUtcMillis
          AND created_at < :endUtcMillis
        """
    )
    fun countOrdersInRangeSync(
        businessId: String,
        startUtcMillis: Long,
        endUtcMillis: Long
    ): Int

    @Query(
        """
        SELECT order_status AS status, COUNT(*) AS count
        FROM orders
        WHERE business_id = :businessId
          AND created_at >= :startUtcMillis
          AND created_at < :endUtcMillis
        GROUP BY order_status
        ORDER BY order_status ASC
        """
    )
    fun getOrderStatusDistributionInRangeSync(
        businessId: String,
        startUtcMillis: Long,
        endUtcMillis: Long
    ): List<StatusCountTuple>

    @Query(
        """
        SELECT COALESCE(SUM(grand_total), 0)
        FROM orders
        WHERE business_id = :businessId
          AND order_status != 'CANCELLED'
          AND created_at >= :startUtcMillis
          AND created_at < :endUtcMillis
        """
    )
    fun sumActiveOrderGrandTotalInRangeSync(
        businessId: String,
        startUtcMillis: Long,
        endUtcMillis: Long
    ): Long

    @Query(
        """
        SELECT s.status AS status, COUNT(*) AS count
        FROM order_item_production_stages s
        INNER JOIN orders o
            ON o.business_id = s.business_id
           AND o.id = s.order_id
        WHERE s.business_id = :businessId
          AND o.created_at >= :startUtcMillis
          AND o.created_at < :endUtcMillis
        GROUP BY s.status
        ORDER BY s.status ASC
        """
    )
    fun getProductionStageSummaryInRangeSync(
        businessId: String,
        startUtcMillis: Long,
        endUtcMillis: Long
    ): List<StatusCountTuple>

    @Query(
        """
        SELECT handover_status AS status, COUNT(*) AS count
        FROM order_handovers
        WHERE business_id = :businessId
          AND handed_over_at >= :startUtcMillis
          AND handed_over_at < :endUtcMillis
        GROUP BY handover_status
        ORDER BY handover_status ASC
        """
    )
    fun getHandoverSummaryInRangeSync(
        businessId: String,
        startUtcMillis: Long,
        endUtcMillis: Long
    ): List<StatusCountTuple>

    // -------------------------------------------------------------------------
    // Financial Report (Domain D — 8 separated metrics)
    // -------------------------------------------------------------------------

    @Query(
        """
        SELECT COALESCE(SUM(net_received_amount), 0)
        FROM payments
        WHERE business_id = :businessId
          AND payment_status = 'PENDING'
          AND received_at >= :startUtcMillis
          AND received_at < :endUtcMillis
        """
    )
    fun sumPendingPaymentsInRangeSync(
        businessId: String,
        startUtcMillis: Long,
        endUtcMillis: Long
    ): Long

    @Query(
        """
        SELECT COALESCE(SUM(amount), 0)
        FROM customer_deposit_transactions
        WHERE business_id = :businessId
          AND transaction_type = 'PAYMENT'
          AND direction = 'OUT'
          AND created_at >= :startUtcMillis
          AND created_at < :endUtcMillis
        """
    )
    fun sumDepositUsageInRangeSync(
        businessId: String,
        startUtcMillis: Long,
        endUtcMillis: Long
    ): Long

    @Query(
        """
        SELECT COALESCE(SUM(amount), 0)
        FROM customer_credit_transactions
        WHERE business_id = :businessId
          AND transaction_type = 'PAYMENT'
          AND direction = 'OUT'
          AND created_at >= :startUtcMillis
          AND created_at < :endUtcMillis
        """
    )
    fun sumCreditUsageInRangeSync(
        businessId: String,
        startUtcMillis: Long,
        endUtcMillis: Long
    ): Long

    @Query(
        """
        SELECT COALESCE(SUM(outstanding_amount), 0)
        FROM receivables
        WHERE business_id = :businessId
          AND status IN ('OPEN', 'PARTIAL')
          AND outstanding_amount > 0
        """
    )
    fun sumOpenReceivablesSync(businessId: String): Long

    @Query(
        """
        SELECT COALESCE(SUM(refund_amount), 0)
        FROM refunds
        WHERE business_id = :businessId
          AND refund_status = 'PAID'
          AND paid_at IS NOT NULL
          AND paid_at >= :startUtcMillis
          AND paid_at < :endUtcMillis
        """
    )
    fun sumRealizedRefundsInRangeSync(
        businessId: String,
        startUtcMillis: Long,
        endUtcMillis: Long
    ): Long

    // -------------------------------------------------------------------------
    // Customer Report (Domain B)
    // -------------------------------------------------------------------------

    @Query(
        """
        SELECT COUNT(*)
        FROM customers
        WHERE business_id = :businessId
          AND created_at >= :startUtcMillis
          AND created_at < :endUtcMillis
        """
    )
    fun countNewCustomersInRangeSync(
        businessId: String,
        startUtcMillis: Long,
        endUtcMillis: Long
    ): Int

    @Query(
        """
        SELECT COUNT(DISTINCT customer_id)
        FROM orders
        WHERE business_id = :businessId
          AND created_at >= :startUtcMillis
          AND created_at < :endUtcMillis
        """
    )
    fun countCustomersWithOrdersInRangeSync(
        businessId: String,
        startUtcMillis: Long,
        endUtcMillis: Long
    ): Int

    @Query(
        """
        SELECT COUNT(*) FROM (
            SELECT customer_id
            FROM orders
            WHERE business_id = :businessId
              AND created_at >= :startUtcMillis
              AND created_at < :endUtcMillis
            GROUP BY customer_id
            HAVING COUNT(*) > 1
        )
        """
    )
    fun countRepeatCustomersInRangeSync(
        businessId: String,
        startUtcMillis: Long,
        endUtcMillis: Long
    ): Int

    @Query(
        """
        SELECT COUNT(*)
        FROM customers
        WHERE business_id = :businessId
          AND status = 'ACTIVE'
        """
    )
    fun countActiveCustomersSync(businessId: String): Int

    // -------------------------------------------------------------------------
    // Paginated Queries for Background Export
    // -------------------------------------------------------------------------

    @Query(
        """
        SELECT * FROM orders
        WHERE business_id = :businessId
          AND created_at >= :startUtcMillis
          AND created_at < :endUtcMillis
        ORDER BY created_at ASC, id ASC
        LIMIT :limit OFFSET :offset
        """
    )
    fun listOrdersInRangePagedSync(
        businessId: String,
        startUtcMillis: Long,
        endUtcMillis: Long,
        limit: Int,
        offset: Int
    ): List<OrderEntity>

    @Query(
        """
        SELECT * FROM payments
        WHERE business_id = :businessId
          AND received_at >= :startUtcMillis
          AND received_at < :endUtcMillis
        ORDER BY received_at ASC, id ASC
        LIMIT :limit OFFSET :offset
        """
    )
    fun listPaymentsInRangePagedSync(
        businessId: String,
        startUtcMillis: Long,
        endUtcMillis: Long,
        limit: Int,
        offset: Int
    ): List<PaymentEntity>

    @Query(
        """
        SELECT * FROM customers
        WHERE business_id = :businessId
          AND created_at >= :startUtcMillis
          AND created_at < :endUtcMillis
        ORDER BY created_at ASC, id ASC
        LIMIT :limit OFFSET :offset
        """
    )
    fun listCustomersInRangePagedSync(
        businessId: String,
        startUtcMillis: Long,
        endUtcMillis: Long,
        limit: Int,
        offset: Int
    ): List<CustomerEntity>
}
