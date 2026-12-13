package com.nizamkhadijah.laundrymanagement.data.local.dao

import androidx.room.Dao
import androidx.room.Query

/**
 * Strictly read-only reference checks against B10-B12 tables for M2 master-data integrity
 * (preventing hard delete once referenced) and schema verification.
 * Order creation/mutation remains disabled in M2 until M1-08/G3 PASS.
 */
@Dao
interface OrderReferenceDao {

    @Query("SELECT EXISTS(SELECT 1 FROM orders WHERE business_id = :businessId AND id = :orderId)")
    fun orderExistsInBusinessSync(businessId: String, orderId: String): Boolean

    @Query("SELECT COUNT(*) FROM orders WHERE business_id = :businessId AND customer_id = :customerId")
    fun countOrdersForCustomerSync(businessId: String, customerId: String): Int

    @Query("SELECT COUNT(*) FROM order_items WHERE business_id = :businessId AND service_id = :serviceId")
    fun countOrderItemsForServiceSync(businessId: String, serviceId: String): Int

    @Query("SELECT COUNT(*) FROM order_items WHERE business_id = :businessId AND service_id = :serviceId AND variant_id = :variantId")
    fun countOrderItemsForVariantSync(businessId: String, serviceId: String, variantId: String): Int

    @Query("SELECT COUNT(*) FROM order_adjustments WHERE business_id = :businessId AND service_additional_fee_id = :feeId")
    fun countAdjustmentsForFeeSync(businessId: String, feeId: String): Int

    @Query("SELECT COUNT(*) FROM orders")
    suspend fun countAllOrders(): Int

    @Query("SELECT COUNT(*) FROM order_items")
    suspend fun countAllOrderItems(): Int

    @Query("SELECT COUNT(*) FROM order_adjustments")
    suspend fun countAllOrderAdjustments(): Int

    @Query("SELECT COUNT(*) FROM order_revisions")
    suspend fun countAllOrderRevisions(): Int
}
