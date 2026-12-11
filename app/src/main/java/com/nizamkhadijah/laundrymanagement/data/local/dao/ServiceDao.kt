package com.nizamkhadijah.laundrymanagement.data.local.dao

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Update
import com.nizamkhadijah.laundrymanagement.data.local.entity.ServiceEntity

@Dao
interface ServiceDao {

    @Insert(onConflict = OnConflictStrategy.ABORT)
    fun insertSync(entity: ServiceEntity)

    @Update
    fun updateSync(entity: ServiceEntity): Int

    @Query(
        """
        SELECT * FROM services
        WHERE business_id = :businessId AND id = :serviceId
        LIMIT 1
        """
    )
    fun getByIdSync(businessId: String, serviceId: String): ServiceEntity?

    @Query(
        """
        SELECT * FROM services
        WHERE business_id = :businessId AND service_code = :serviceCode
        LIMIT 1
        """
    )
    fun getByCodeSync(businessId: String, serviceCode: String): ServiceEntity?

    @Query(
        """
        SELECT * FROM services
        WHERE business_id = :businessId
          AND (:categoryId IS NULL OR category_id = :categoryId)
          AND (:statusFilter IS NULL OR status = :statusFilter)
        ORDER BY name ASC, id ASC
        """
    )
    fun listByBusinessSync(
        businessId: String,
        categoryId: String?,
        statusFilter: String?
    ): List<ServiceEntity>

    @Query(
        """
        DELETE FROM services
        WHERE business_id = :businessId AND id = :serviceId
        """
    )
    fun deleteUnusedByIdSync(businessId: String, serviceId: String): Int

    @Query("SELECT COUNT(*) FROM services")
    suspend fun countAll(): Int
}
