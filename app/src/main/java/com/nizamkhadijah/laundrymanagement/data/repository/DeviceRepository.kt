package com.nizamkhadijah.laundrymanagement.data.repository

import com.nizamkhadijah.laundrymanagement.domain.model.DeviceRegistrationResult
import com.nizamkhadijah.laundrymanagement.domain.model.DeviceType
import com.nizamkhadijah.laundrymanagement.domain.model.RegisteredDevice
import kotlinx.coroutines.flow.Flow

interface DeviceRepository {
    suspend fun ensureCurrentDeviceRegistered(
        businessId: String,
        deviceName: String,
        deviceType: DeviceType
    ): DeviceRegistrationResult

    suspend fun getDeviceById(deviceId: String): RegisteredDevice?

    suspend fun getPrimaryActiveDevice(businessId: String): RegisteredDevice?

    suspend fun touchLastSeen(businessId: String, deviceId: String): Boolean

    fun observeDevices(businessId: String): Flow<List<RegisteredDevice>>
}
