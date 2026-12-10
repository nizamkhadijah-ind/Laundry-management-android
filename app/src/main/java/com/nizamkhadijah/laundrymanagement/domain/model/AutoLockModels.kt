package com.nizamkhadijah.laundrymanagement.domain.model

enum class AutoLockDurationOption(val durationMinutes: Int?) {
    FIVE_MINUTES(5),
    TEN_MINUTES(10),
    NEVER(null);

    val durationMillis: Long?
        get() = durationMinutes?.let { it * 60_000L }

    companion object {
        fun fromStorage(value: String?): AutoLockDurationOption {
            return entries.firstOrNull { it.name == value } ?: FIVE_MINUTES
        }
    }
}

data class AutoLockSettings(
    val idleTimeout: AutoLockDurationOption = AutoLockDurationOption.FIVE_MINUTES,
    val backgroundTimeout: AutoLockDurationOption = AutoLockDurationOption.FIVE_MINUTES
)

sealed interface AutoLockSettingsResult {
    data class Success(val settings: AutoLockSettings) : AutoLockSettingsResult
    data object InvalidInput : AutoLockSettingsResult
    data object UnauthenticatedSession : AutoLockSettingsResult
    data object InvalidSession : AutoLockSettingsResult
    data object TenantMismatch : AutoLockSettingsResult
    data object ActorNotActiveOwner : AutoLockSettingsResult
    data class StorageError(val message: String, val cause: Throwable? = null) : AutoLockSettingsResult
}
