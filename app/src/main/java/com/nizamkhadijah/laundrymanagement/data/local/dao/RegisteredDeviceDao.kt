package com.nizamkhadijah.laundrymanagement.data.local.dao

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import com.nizamkhadijah.laundrymanagement.data.local.entity.RegisteredDeviceEntity
import kotlinx.coroutines.flow.Flow

@Dao
interface RegisteredDeviceDao {

    @Query("SELECT * FROM registered_devices WHERE id = :deviceId LIMIT 1")
    suspend fun getDeviceById(deviceId: String): RegisteredDeviceEntity?

    @Query("SELECT * FROM registered_devices WHERE id = :deviceId LIMIT 1")
    fun getDeviceByIdSync(deviceId: String): RegisteredDeviceEntity?

    @Query(
        "SELECT * FROM registered_devices WHERE business_id = :businessId AND app_installation_id = :appInstallationId LIMIT 1"
    )
    suspend fun getDeviceByInstallationId(
        businessId: String,
        appInstallationId: String
    ): RegisteredDeviceEntity?

    @Query(
        "SELECT * FROM registered_devices WHERE business_id = :businessId AND app_installation_id = :appInstallationId LIMIT 1"
    )
    fun getDeviceByInstallationIdSync(
        businessId: String,
        appInstallationId: String
    ): RegisteredDeviceEntity?

    @Query(
        "SELECT * FROM registered_devices WHERE business_id = :businessId AND is_primary = 1 AND status = 'ACTIVE' ORDER BY registered_at ASC LIMIT 1"
    )
    suspend fun getPrimaryActiveDevice(businessId: String): RegisteredDeviceEntity?

    @Query(
        "SELECT * FROM registered_devices WHERE business_id = :businessId AND is_primary = 1 AND status = 'ACTIVE' ORDER BY registered_at ASC LIMIT 1"
    )
    fun getPrimaryActiveDeviceSync(businessId: String): RegisteredDeviceEntity?

    @Query("SELECT * FROM registered_devices WHERE business_id = :businessId ORDER BY registered_at ASC")
    fun observeDevicesByBusiness(businessId: String): Flow<List<RegisteredDeviceEntity>>

    @Query("SELECT COUNT(*) FROM registered_devices")
    suspend fun countAll(): Int

    @Query("SELECT COUNT(*) FROM registered_devices WHERE business_id = :businessId AND is_primary = 1 AND status = 'ACTIVE'")
    suspend fun countPrimaryActiveForBusiness(businessId: String): Int

    @Insert(onConflict = OnConflictStrategy.ABORT)
    suspend fun insert(entity: RegisteredDeviceEntity)

    @Insert(onConflict = OnConflictStrategy.ABORT)
    fun insertSync(entity: RegisteredDeviceEntity)

    @Query(
        """
        UPDATE registered_devices
        SET last_seen_at = :lastSeenAt
        WHERE id = :deviceId AND business_id = :businessId
        """
    )
    suspend fun updateLastSeen(deviceId: String, businessId: String, lastSeenAt: Long): Int

    @Query(
        """
        UPDATE registered_devices
        SET last_seen_at = :lastSeenAt
        WHERE id = :deviceId AND business_id = :businessId
        """
    )
    fun updateLastSeenSync(deviceId: String, businessId: String, lastSeenAt: Long): Int

    @Query(
        """
        UPDATE registered_devices
        SET device_name = :deviceName,
            device_type = :deviceType,
            last_seen_at = :lastSeenAt
        WHERE id = :deviceId AND business_id = :businessId AND status = 'ACTIVE'
        """
    )
    fun updateActiveDeviceMetadataSync(
        deviceId: String,
        businessId: String,
        deviceName: String,
        deviceType: String,
        lastSeenAt: Long
    ): Int
}
