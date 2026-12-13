package com.nizamkhadijah.laundrymanagement.data.local.dao

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Update
import com.nizamkhadijah.laundrymanagement.data.local.entity.LicenseCacheEntity

@Dao
interface LicenseCacheDao {

    @Insert(onConflict = OnConflictStrategy.ABORT)
    fun insertSync(entity: LicenseCacheEntity)

    @Update
    fun updateSync(entity: LicenseCacheEntity): Int

    @Query("SELECT * FROM license_cache WHERE id = :id LIMIT 1")
    fun getByIdSync(id: String): LicenseCacheEntity?

    @Query(
        """
        SELECT * FROM license_cache
        WHERE business_id = :businessId
          AND central_license_id = :centralLicenseId
        LIMIT 1
        """
    )
    fun getByCentralLicenseIdSync(
        businessId: String,
        centralLicenseId: String
    ): LicenseCacheEntity?

    @Query(
        """
        SELECT * FROM license_cache
        WHERE business_id = :businessId
          AND license_status = 'ACTIVE'
        ORDER BY license_version DESC, updated_at DESC, id ASC
        LIMIT 1
        """
    )
    fun getActiveLatestByBusinessSync(businessId: String): LicenseCacheEntity?

    @Query("SELECT COUNT(*) FROM license_cache")
    suspend fun countAll(): Int

    @Query("SELECT COUNT(*) FROM license_cache WHERE business_id = :businessId")
    fun countByBusinessSync(businessId: String): Int
}
