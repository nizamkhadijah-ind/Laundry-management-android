package com.nizamkhadijah.laundrymanagement.data.local.dao

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Update
import com.nizamkhadijah.laundrymanagement.data.local.entity.ServiceCategoryEntity

@Dao
interface ServiceCategoryDao {

    @Insert(onConflict = OnConflictStrategy.ABORT)
    fun insertSync(entity: ServiceCategoryEntity)

    @Update
    fun updateSync(entity: ServiceCategoryEntity): Int

    @Query(
        """
        SELECT * FROM service_categories
        WHERE business_id = :businessId AND id = :categoryId
        LIMIT 1
        """
    )
    fun getByIdSync(businessId: String, categoryId: String): ServiceCategoryEntity?

    @Query(
        """
        SELECT * FROM service_categories
        WHERE business_id = :businessId AND code = :code
        LIMIT 1
        """
    )
    fun getByCodeSync(businessId: String, code: String): ServiceCategoryEntity?

    @Query(
        """
        SELECT * FROM service_categories
        WHERE business_id = :businessId
          AND (:statusFilter IS NULL OR status = :statusFilter)
        ORDER BY sort_order ASC, name ASC, id ASC
        """
    )
    fun listByBusinessSync(
        businessId: String,
        statusFilter: String?
    ): List<ServiceCategoryEntity>

    @Query(
        """
        SELECT COUNT(*) FROM services
        WHERE business_id = :businessId AND category_id = :categoryId
        """
    )
    fun countServicesUsingCategorySync(businessId: String, categoryId: String): Int

    @Query(
        """
        DELETE FROM service_categories
        WHERE business_id = :businessId AND id = :categoryId
        """
    )
    fun deleteUnusedByIdSync(businessId: String, categoryId: String): Int

    @Query("SELECT COUNT(*) FROM service_categories")
    suspend fun countAll(): Int
}
