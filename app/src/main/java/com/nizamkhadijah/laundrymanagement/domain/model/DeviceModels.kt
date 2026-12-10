package com.nizamkhadijah.laundrymanagement.domain.model

enum class DeviceType {
    PHONE,
    TABLET,
    OTHER;

    companion object {
        fun fromStorage(value: String): DeviceType {
            return entries.firstOrNull { it.name == value }
                ?: throw IllegalArgumentException("Jenis perangkat tidak dikenali: $value")
        }
    }
}

enum class DeviceStatus {
    ACTIVE,
    REVOKED,
    REPLACED;

    companion object {
        fun fromStorage(value: String): DeviceStatus {
            return entries.firstOrNull { it.name == value }
                ?: throw IllegalArgumentException("Status perangkat tidak dikenali: $value")
        }
    }
}

data class RegisteredDevice(
    val id: String,
    val businessId: String,
    val deviceName: String,
    val deviceType: DeviceType,
    val appInstallationId: String,
    val centralDeviceId: String?,
    val isPrimary: Boolean,
    val status: DeviceStatus,
    val registeredAt: Long,
    val lastSeenAt: Long?
)

sealed interface DeviceRegistrationResult {
    data class Success(val device: RegisteredDevice) : DeviceRegistrationResult
    data object InvalidInput : DeviceRegistrationResult
    data object BusinessNotFound : DeviceRegistrationResult
    data object BusinessInactive : DeviceRegistrationResult
    data object DeviceRevoked : DeviceRegistrationResult
    data object DeviceReplaced : DeviceRegistrationResult
    data object PrimaryDeviceAlreadyExists : DeviceRegistrationResult
    data class DatabaseError(val message: String, val cause: Throwable? = null) : DeviceRegistrationResult
}
