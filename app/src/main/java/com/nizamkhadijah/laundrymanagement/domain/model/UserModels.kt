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
    val lastLoginAt: Long?,
    val mustChangePin: Boolean = false
)

enum class EmployeeFormField {
    DISPLAY_NAME,
    PHONE
}

data class CreatedEmployeeOutcome(
    val user: User,
    val temporaryPin: String
) {
    override fun toString(): String {
        return "CreatedEmployeeOutcome(user=$user, temporaryPin='***')"
    }
}

sealed interface EmployeeCreationResult {
    data class Created(val outcome: CreatedEmployeeOutcome) : EmployeeCreationResult
    data class ValidationError(val field: EmployeeFormField, val message: String) : EmployeeCreationResult
    data object UnauthenticatedSession : EmployeeCreationResult
    data object InvalidSession : EmployeeCreationResult
    data object ActorNotActiveOwner : EmployeeCreationResult
    data class DatabaseError(val message: String, val cause: Throwable? = null) : EmployeeCreationResult
}

sealed interface EmployeeStatusUpdateResult {
    data class Updated(val user: User) : EmployeeStatusUpdateResult
    data object UnauthenticatedSession : EmployeeStatusUpdateResult
    data object InvalidSession : EmployeeStatusUpdateResult
    data object ActorNotActiveOwner : EmployeeStatusUpdateResult
    data object TargetUserNotFound : EmployeeStatusUpdateResult
    data object TargetNotEmployee : EmployeeStatusUpdateResult
    data object TenantMismatch : EmployeeStatusUpdateResult
    data class DatabaseError(val message: String, val cause: Throwable? = null) : EmployeeStatusUpdateResult
}

sealed interface EmployeeUpdateResult {
    data class Updated(val user: User) : EmployeeUpdateResult
    data class ValidationError(val field: EmployeeFormField, val message: String) : EmployeeUpdateResult
    data object UnauthenticatedSession : EmployeeUpdateResult
    data object InvalidSession : EmployeeUpdateResult
    data object ActorNotActiveOwner : EmployeeUpdateResult
    data object TargetUserNotFound : EmployeeUpdateResult
    data object TargetNotEmployee : EmployeeUpdateResult
    data object TenantMismatch : EmployeeUpdateResult
    data class DatabaseError(val message: String, val cause: Throwable? = null) : EmployeeUpdateResult
}

data class EmployeePinResetOutcome(
    val user: User,
    val temporaryPin: String,
    val revokedSessionsCount: Int
) {
    override fun toString(): String {
        return "EmployeePinResetOutcome(user=$user, temporaryPin='***', revokedSessionsCount=$revokedSessionsCount)"
    }
}

sealed interface EmployeePinResetResult {
    data class Reset(val outcome: EmployeePinResetOutcome) : EmployeePinResetResult
    data object UnauthenticatedSession : EmployeePinResetResult
    data object InvalidSession : EmployeePinResetResult
    data object ActorNotActiveOwner : EmployeePinResetResult
    data object TargetUserNotFound : EmployeePinResetResult
    data object TargetNotEmployee : EmployeePinResetResult
    data object TenantMismatch : EmployeePinResetResult
    data class DatabaseError(val message: String, val cause: Throwable? = null) : EmployeePinResetResult
}

sealed interface EmployeeListResult {
    data class Success(val employees: List<User>) : EmployeeListResult
    data object UnauthenticatedSession : EmployeeListResult
    data object InvalidSession : EmployeeListResult
    data object ActorNotActiveOwner : EmployeeListResult
    data class DatabaseError(val message: String, val cause: Throwable? = null) : EmployeeListResult
}

sealed interface FirstLoginPinChangeResult {
    data class Success(val user: User) : FirstLoginPinChangeResult
    data object InvalidPinFormat : FirstLoginPinChangeResult
    data object ConfirmPinMismatch : FirstLoginPinChangeResult
    data object SameAsTemporaryPin : FirstLoginPinChangeResult
    data object MustChangePinNotRequired : FirstLoginPinChangeResult
    data object UnauthenticatedSession : FirstLoginPinChangeResult
    data object InvalidSession : FirstLoginPinChangeResult
    data object UserNotFound : FirstLoginPinChangeResult
    data object UserInactive : FirstLoginPinChangeResult
    data class DatabaseError(val message: String, val cause: Throwable? = null) : FirstLoginPinChangeResult
}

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
