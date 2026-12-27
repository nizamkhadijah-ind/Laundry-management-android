package com.nizamkhadijah.laundrymanagement.data.local.dao

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import com.nizamkhadijah.laundrymanagement.data.local.entity.TenantRegistrationRequestEntity
import kotlinx.coroutines.flow.Flow

@Dao
interface TenantRegistrationRequestDao {

    @Query(
        "SELECT * FROM tenant_registration_requests WHERE business_id = :businessId " +
            "ORDER BY created_at DESC, rowid DESC LIMIT 1"
    )
    fun observeLatestForBusiness(businessId: String): Flow<TenantRegistrationRequestEntity?>

    @Query(
        "SELECT * FROM tenant_registration_requests WHERE business_id = :businessId " +
            "ORDER BY created_at DESC, rowid DESC"
    )
    fun observeAllForBusiness(businessId: String): Flow<List<TenantRegistrationRequestEntity>>

    @Query(
        "SELECT * FROM tenant_registration_requests " +
            "WHERE tenant_id = :tenantId AND device_id = :deviceId AND status = 'ACTIVE' " +
            "ORDER BY created_at DESC, rowid DESC LIMIT 1"
    )
    fun getActiveForTenantAndDeviceSync(
        tenantId: String,
        deviceId: String
    ): TenantRegistrationRequestEntity?

    @Query(
        "SELECT * FROM tenant_registration_requests " +
            "WHERE tenant_id = :tenantId AND device_id = :deviceId " +
            "ORDER BY created_at DESC, rowid DESC LIMIT 1"
    )
    fun getLatestForTenantAndDeviceSync(
        tenantId: String,
        deviceId: String
    ): TenantRegistrationRequestEntity?

    @Query("SELECT * FROM tenant_registration_requests WHERE request_id = :requestId LIMIT 1")
    fun getByRequestIdSync(requestId: String): TenantRegistrationRequestEntity?

    @Query(
        "SELECT * FROM tenant_registration_requests WHERE business_id = :businessId " +
            "ORDER BY created_at DESC, rowid DESC"
    )
    fun getAllForBusinessSync(businessId: String): List<TenantRegistrationRequestEntity>

    @Insert(onConflict = OnConflictStrategy.ABORT)
    fun insertSync(entity: TenantRegistrationRequestEntity)

    @Insert(onConflict = OnConflictStrategy.ABORT)
    suspend fun insert(entity: TenantRegistrationRequestEntity)

    @Query(
        "UPDATE tenant_registration_requests SET status = :newStatus, updated_at = :updatedAt " +
            "WHERE request_id = :requestId"
    )
    fun updateStatusSync(requestId: String, newStatus: String, updatedAt: Long): Int

    @Query(
        "UPDATE tenant_registration_requests SET status = :newStatus, updated_at = :updatedAt " +
            "WHERE request_id = :requestId"
    )
    suspend fun updateStatus(requestId: String, newStatus: String, updatedAt: Long): Int
}
