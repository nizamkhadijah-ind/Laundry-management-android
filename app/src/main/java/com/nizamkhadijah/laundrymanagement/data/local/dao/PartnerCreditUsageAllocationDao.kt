package com.nizamkhadijah.laundrymanagement.data.local.dao

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import com.nizamkhadijah.laundrymanagement.data.local.entity.PartnerCreditUsageAllocationEntity

/**
 * Append-only DAO for E15 `partner_credit_usage_allocations`.
 * Intentionally provides insert and read queries only (no update or delete methods).
 */
@Dao
interface PartnerCreditUsageAllocationDao {

    @Insert(onConflict = OnConflictStrategy.ABORT)
    fun insertSync(entity: PartnerCreditUsageAllocationEntity)

    @Query("SELECT * FROM partner_credit_usage_allocations WHERE id = :id LIMIT 1")
    fun getByIdSync(id: String): PartnerCreditUsageAllocationEntity?

    @Query(
        """
        SELECT * FROM partner_credit_usage_allocations
        WHERE business_id = :businessId
          AND order_id = :orderId
        LIMIT 1
        """
    )
    fun getByOrderSync(
        businessId: String,
        orderId: String
    ): PartnerCreditUsageAllocationEntity?

    @Query(
        """
        SELECT * FROM partner_credit_usage_allocations
        WHERE business_id = :businessId
          AND credit_transaction_id = :creditTransactionId
        LIMIT 1
        """
    )
    fun getByTransactionSync(
        businessId: String,
        creditTransactionId: String
    ): PartnerCreditUsageAllocationEntity?

    @Query(
        """
        SELECT COALESCE(SUM(credits_used), 0) FROM partner_credit_usage_allocations
        WHERE business_id = :businessId
          AND credit_lot_id = :creditLotId
        """
    )
    fun sumAllocatedCreditsForLotSync(
        businessId: String,
        creditLotId: String
    ): Long

    @Query("SELECT COUNT(*) FROM partner_credit_usage_allocations")
    suspend fun countAll(): Int

    @Query("SELECT COUNT(*) FROM partner_credit_usage_allocations WHERE business_id = :businessId")
    fun countByBusinessSync(businessId: String): Int
}
