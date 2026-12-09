package com.nizamkhadijah.laundrymanagement.domain.model

enum class UserRole {
    OWNER,
    EMPLOYEE;

    companion object {
        fun fromStorage(value: String): UserRole {
            return entries.firstOrNull { it.name == value }
                ?: throw IllegalArgumentException("Peran pengguna tidak dikenali: $value")
        }
    }
}

enum class UserStatus {
    ACTIVE,
    INACTIVE;

    companion object {
        fun fromStorage(value: String): UserStatus {
            return entries.firstOrNull { it.name == value }
                ?: throw IllegalArgumentException("Status pengguna tidak dikenali: $value")
        }
    }
}

data class User(
    val id: String,
    val businessId: String,
    val displayName: String,
    val phone: String?,
    val role: UserRole,
    val status: UserStatus,
    val createdAt: Long,
    val lastLoginAt: Long?
)

sealed interface UserResult<out T> {
    data class Success<T>(val data: T) : UserResult<T>
    data class ValidationError(val field: String, val message: String) : UserResult<Nothing>
    data object PrimaryBusinessNotFound : UserResult<Nothing>
    data object OwnerAlreadyExists : UserResult<Nothing>
    data class DatabaseError(val message: String, val cause: Throwable? = null) : UserResult<Nothing>
}

sealed interface PinVerificationResult {
    data class Verified(val user: User) : PinVerificationResult
    data object InvalidPinFormat : PinVerificationResult
    data object InvalidCredentials : PinVerificationResult
    data object UserNotFound : PinVerificationResult
    data object UserInactive : PinVerificationResult
    data object ReauthenticationUpgradeRequired : PinVerificationResult
    data object UnrecognizedHashFormat : PinVerificationResult
    data class DatabaseError(val message: String, val cause: Throwable? = null) : PinVerificationResult
}
