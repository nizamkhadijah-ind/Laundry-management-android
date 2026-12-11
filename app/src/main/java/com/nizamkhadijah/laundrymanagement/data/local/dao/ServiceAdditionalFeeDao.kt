package com.nizamkhadijah.laundrymanagement.data.local.dao

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Update
import com.nizamkhadijah.laundrymanagement.data.local.entity.ServiceAdditionalFeeEntity

@Dao
interface ServiceAdditionalFeeDao {

    @Insert(onConflict = OnConflictStrategy.ABORT)
    fun insertSync(entity: ServiceAdditionalFeeEntity)

    @Update
    fun updateSync(entity: ServiceAdditionalFeeEntity): Int

    @Query(
        """
        SELECT * FROM service_additional_fees
        WHERE business_id = :businessId AND id = :feeId
        LIMIT 1
        """
    )
    fun getByIdSync(businessId: String, feeId: String): ServiceAdditionalFeeEntity?

    @Query(
        """
        SELECT * FROM service_additional_fees
        WHERE business_id = :businessId
          AND fee_code = :feeCode
          AND (:serviceId IS NULL AND service_id IS NULL OR service_id = :serviceId)
        LIMIT 1
        """
    )
    fun getByCodeAndServiceSync(
        businessId: String,
        feeCode: String,
        serviceId: String?
    ): ServiceAdditionalFeeEntity?

    @Query(
        """
        SELECT * FROM service_additional_fees
        WHERE business_id = :businessId
          AND (:statusFilter IS NULL OR status = :statusFilter)
          AND (:scopeFilter IS NULL OR applicability_scope = :scopeFilter)
          AND (:serviceId IS NULL OR service_id = :serviceId OR (applicability_scope = 'SERVICE_ITEM' AND service_id IS NULL))
        ORDER BY applicability_scope ASC, name ASC, id ASC
        """
    )
    fun listByBusinessSync(
        businessId: String,
        statusFilter: String?,
        scopeFilter: String?,
        serviceId: String?
    ): List<ServiceAdditionalFeeEntity>

    @Query(
        """
        DELETE FROM service_additional_fees
        WHERE business_id = :businessId AND id = :feeId
        """
    )
    fun deleteUnusedByIdSync(businessId: String, feeId: String): Int

    @Query("SELECT COUNT(*) FROM service_additional_fees")
    suspend fun countAll(): Int
}
