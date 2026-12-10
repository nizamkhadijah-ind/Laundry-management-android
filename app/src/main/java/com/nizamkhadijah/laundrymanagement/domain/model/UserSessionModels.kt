package com.nizamkhadijah.laundrymanagement.domain.model

enum class UserSessionStatus {
    ACTIVE,
    LOCKED,
    ENDED;

    companion object {
        fun fromStorage(value: String): UserSessionStatus {
            return entries.firstOrNull { it.name == value }
                ?: throw IllegalArgumentException("Status sesi tidak dikenali: $value")
        }
    }
}

data class UserSession(
    val id: String,
    val businessId: String,
    val userId: String,
    val deviceId: String,
    val startedAt: Long,
    val lastActivityAt: Long,
    val lockedAt: Long?,
    val endedAt: Long?,
    val status: UserSessionStatus
)

sealed interface SessionActionResult {
    data class Active(
        val session: UserSession,
        val user: User,
        val device: RegisteredDevice
    ) : SessionActionResult

    data class Locked(val session: UserSession) : SessionActionResult
    data class Ended(val session: UserSession) : SessionActionResult
    data object InvalidInput : SessionActionResult
    data object BusinessNotFound : SessionActionResult
    data object BusinessInactive : SessionActionResult
    data object DeviceNotFound : SessionActionResult
    data object DeviceNotActive : SessionActionResult
    data object UserNotFound : SessionActionResult
    data object UserInactive : SessionActionResult
    data object TenantOrDeviceMismatch : SessionActionResult
    data object InvalidPinFormat : SessionActionResult
    data object InvalidCredentials : SessionActionResult
    data object ReauthenticationUpgradeRequired : SessionActionResult
    data object UnrecognizedHashFormat : SessionActionResult
    data object SessionNotFound : SessionActionResult
    data object SessionAlreadyEnded : SessionActionResult
    data object ActiveSessionConflict : SessionActionResult
    data class DatabaseError(val message: String, val cause: Throwable? = null) : SessionActionResult
}
