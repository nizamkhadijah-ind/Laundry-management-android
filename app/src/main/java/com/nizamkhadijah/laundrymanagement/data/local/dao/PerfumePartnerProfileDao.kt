package com.nizamkhadijah.laundrymanagement.data.local.dao

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Update
import com.nizamkhadijah.laundrymanagement.data.local.entity.PerfumePartnerProfileEntity

@Dao
interface PerfumePartnerProfileDao {

    @Insert(onConflict = OnConflictStrategy.ABORT)
    fun insertSync(entity: PerfumePartnerProfileEntity)

    @Update
    fun updateSync(entity: PerfumePartnerProfileEntity): Int

    @Query("SELECT * FROM perfume_partner_profiles WHERE id = :id LIMIT 1")
    fun getByIdSync(id: String): PerfumePartnerProfileEntity?

    @Query(
        """
        SELECT * FROM perfume_partner_profiles
        WHERE business_id = :businessId
          AND id = :id
        LIMIT 1
        """
    )
    fun getByIdInBusinessSync(
        businessId: String,
        id: String
    ): PerfumePartnerProfileEntity?

    @Query(
        """
        SELECT * FROM perfume_partner_profiles
        WHERE business_id = :businessId
          AND partner_status = 'ACTIVE'
        LIMIT 1
        """
    )
    fun getActiveByBusinessSync(businessId: String): PerfumePartnerProfileEntity?

    @Query(
        """
        SELECT * FROM perfume_partner_profiles
        WHERE business_id = :businessId
          AND partner_status = 'ACTIVE'
        ORDER BY created_at ASC, id ASC
        """
    )
    fun listActiveByBusinessSync(businessId: String): List<PerfumePartnerProfileEntity>

    @Query(
        """
        SELECT * FROM perfume_partner_profiles
        WHERE business_id = :businessId
          AND partner_code = :partnerCode
        LIMIT 1
        """
    )
    fun getByPartnerCodeSync(
        businessId: String,
        partnerCode: String
    ): PerfumePartnerProfileEntity?

    @Query(
        """
        SELECT * FROM perfume_partner_profiles
        WHERE business_id = :businessId
        ORDER BY created_at ASC, id ASC
        """
    )
    fun listByBusinessSync(businessId: String): List<PerfumePartnerProfileEntity>

    @Query("SELECT COUNT(*) FROM perfume_partner_profiles")
    suspend fun countAll(): Int

    @Query("SELECT COUNT(*) FROM perfume_partner_profiles WHERE business_id = :businessId")
    fun countByBusinessSync(businessId: String): Int
}
