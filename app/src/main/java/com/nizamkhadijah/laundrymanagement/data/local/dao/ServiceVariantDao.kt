package com.nizamkhadijah.laundrymanagement.data.local.dao

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Update
import com.nizamkhadijah.laundrymanagement.data.local.entity.ServiceVariantEntity

@Dao
interface ServiceVariantDao {

    @Insert(onConflict = OnConflictStrategy.ABORT)
    fun insertSync(entity: ServiceVariantEntity)

    @Update
    fun updateSync(entity: ServiceVariantEntity): Int

    @Query(
        """
        SELECT * FROM service_variants
        WHERE business_id = :businessId AND id = :variantId
        LIMIT 1
        """
    )
    fun getByIdSync(businessId: String, variantId: String): ServiceVariantEntity?

    @Query(
        """
        SELECT * FROM service_variants
        WHERE business_id = :businessId
          AND service_id = :serviceId
          AND variant_code = :variantCode
        LIMIT 1
        """
    )
    fun getByServiceAndCodeSync(
        businessId: String,
        serviceId: String,
        variantCode: String
    ): ServiceVariantEntity?

    @Query(
        """
        SELECT * FROM service_variants
        WHERE business_id = :businessId
          AND service_id = :serviceId
          AND (:statusFilter IS NULL OR status = :statusFilter)
        ORDER BY name ASC, id ASC
        """
    )
    fun listByServiceSync(
        businessId: String,
        serviceId: String,
        statusFilter: String?
    ): List<ServiceVariantEntity>

    @Query(
        """
        DELETE FROM service_variants
        WHERE business_id = :businessId AND id = :variantId
        """
    )
    fun deleteUnusedByIdSync(businessId: String, variantId: String): Int

    @Query("SELECT COUNT(*) FROM service_variants")
    suspend fun countAll(): Int
}
