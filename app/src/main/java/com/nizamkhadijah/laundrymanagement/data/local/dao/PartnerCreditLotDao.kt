package com.nizamkhadijah.laundrymanagement.data.local.dao

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import com.nizamkhadijah.laundrymanagement.data.local.entity.PartnerCreditLotEntity

@Dao
interface PartnerCreditLotDao {

    @Insert(onConflict = OnConflictStrategy.ABORT)
    fun insertSync(entity: PartnerCreditLotEntity)

    @Query("SELECT * FROM partner_credit_lots WHERE id = :id LIMIT 1")
    fun getByIdSync(id: String): PartnerCreditLotEntity?

    @Query(
        """
        SELECT * FROM partner_credit_lots
        WHERE business_id = :businessId
          AND grant_reference_id = :grantReferenceId
        LIMIT 1
        """
    )
    fun getByGrantReferenceSync(
        businessId: String,
        grantReferenceId: String
    ): PartnerCreditLotEntity?

    @Query(
        """
        SELECT * FROM partner_credit_lots
        WHERE business_id = :businessId
          AND partner_profile_id = :partnerProfileId
          AND status = 'ACTIVE'
          AND expires_at > :atUtcMillis
          AND credits_remaining >= 1
        ORDER BY expires_at ASC, granted_at ASC, id ASC
        LIMIT 1
        """
    )
    fun findNextEligibleFefoLotSync(
        businessId: String,
        partnerProfileId: String,
        atUtcMillis: Long
    ): PartnerCreditLotEntity?

    @Query(
        """
        UPDATE partner_credit_lots
        SET credits_remaining = credits_remaining - 1,
            status = CASE WHEN credits_remaining - 1 = 0 THEN 'DEPLETED' ELSE status END
        WHERE business_id = :businessId
          AND id = :lotId
          AND partner_profile_id = :partnerProfileId
          AND status = 'ACTIVE'
          AND expires_at > :atUtcMillis
          AND credits_remaining >= 1
        """
    )
    fun consumeOneCreditSync(
        businessId: String,
        lotId: String,
        partnerProfileId: String,
        atUtcMillis: Long
    ): Int

    @Query("SELECT COUNT(*) FROM partner_credit_lots")
    suspend fun countAll(): Int

    @Query("SELECT COUNT(*) FROM partner_credit_lots WHERE business_id = :businessId")
    fun countByBusinessSync(businessId: String): Int
}
