package com.nizamkhadijah.laundrymanagement.data.local.dao

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import com.nizamkhadijah.laundrymanagement.data.local.entity.PartnerCreditTransactionEntity

/**
 * Append-only DAO for E14 `partner_credit_transactions`.
 * Intentionally provides insert and read queries only (no update or delete methods).
 */
@Dao
interface PartnerCreditTransactionDao {

    @Insert(onConflict = OnConflictStrategy.ABORT)
    fun insertSync(entity: PartnerCreditTransactionEntity)

    @Query("SELECT * FROM partner_credit_transactions WHERE id = :id LIMIT 1")
    fun getByIdSync(id: String): PartnerCreditTransactionEntity?

    @Query(
        """
        SELECT * FROM partner_credit_transactions
        WHERE business_id = :businessId
          AND source_order_id = :sourceOrderId
          AND transaction_type = 'USE'
        LIMIT 1
        """
    )
    fun getUseByOrderSync(
        businessId: String,
        sourceOrderId: String
    ): PartnerCreditTransactionEntity?

    @Query(
        """
        SELECT * FROM partner_credit_transactions
        WHERE business_id = :businessId
          AND partner_profile_id = :partnerProfileId
        ORDER BY created_at DESC, id DESC
        """
    )
    fun listByPartnerSync(
        businessId: String,
        partnerProfileId: String
    ): List<PartnerCreditTransactionEntity>

    @Query("SELECT COUNT(*) FROM partner_credit_transactions")
    suspend fun countAll(): Int

    @Query("SELECT COUNT(*) FROM partner_credit_transactions WHERE business_id = :businessId")
    fun countByBusinessSync(businessId: String): Int
}
