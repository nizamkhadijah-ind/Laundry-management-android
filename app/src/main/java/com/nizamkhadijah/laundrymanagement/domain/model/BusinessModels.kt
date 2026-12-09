package com.nizamkhadijah.laundrymanagement.domain.model

const val DEFAULT_BUSINESS_TIMEZONE = "Asia/Jakarta"

enum class BusinessStatus {
    ACTIVE,
    INACTIVE,
    SUSPENDED;

    companion object {
        fun fromStorage(value: String): BusinessStatus {
            return entries.firstOrNull { it.name == value }
                ?: throw IllegalArgumentException("Status usaha tidak dikenali: $value")
        }
    }
}

enum class RegistrationStatus {
    LOCAL_ONLY,
    PENDING,
    VERIFIED,
    REJECTED;

    companion object {
        fun fromStorage(value: String): RegistrationStatus {
            return entries.firstOrNull { it.name == value }
                ?: throw IllegalArgumentException("Status registrasi tidak dikenali: $value")
        }
    }
}

data class Business(
    val id: String,
    val centralBusinessId: String?,
    val businessName: String,
    val ownerName: String,
    val ownerPhone: String?,
    val businessAddress: String?,
    val businessStatus: BusinessStatus,
    val registrationStatus: RegistrationStatus,
    val identityVerifiedAt: Long?,
    val businessTimezone: String = DEFAULT_BUSINESS_TIMEZONE,
    val createdAt: Long,
    val updatedAt: Long
)

data class CreateBusinessInput(
    val businessName: String,
    val ownerName: String,
    val ownerPhone: String? = null,
    val businessAddress: String? = null,
    val businessTimezone: String = DEFAULT_BUSINESS_TIMEZONE
)

data class UpdateBusinessProfileInput(
    val businessName: String,
    val ownerName: String,
    val ownerPhone: String? = null,
    val businessAddress: String? = null,
    val businessTimezone: String = DEFAULT_BUSINESS_TIMEZONE
)

sealed interface BusinessResult<out T> {
    data class Success<T>(val data: T) : BusinessResult<T>
    data class ValidationError(val field: String, val message: String) : BusinessResult<Nothing>
    data object BusinessAlreadyExists : BusinessResult<Nothing>
    data object BusinessNotFound : BusinessResult<Nothing>
    data class DatabaseError(val message: String, val cause: Throwable? = null) : BusinessResult<Nothing>
}

sealed interface PrimaryBusinessCheckResult {
    data object Found : PrimaryBusinessCheckResult
    data object NotFound : PrimaryBusinessCheckResult
    data class DatabaseError(val message: String, val cause: Throwable? = null) : PrimaryBusinessCheckResult
}
