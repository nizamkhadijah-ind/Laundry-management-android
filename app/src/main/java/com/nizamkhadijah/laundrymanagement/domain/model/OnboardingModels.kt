package com.nizamkhadijah.laundrymanagement.domain.model

enum class SetupValidationField {
    BUSINESS_NAME,
    BUSINESS_TIMEZONE,
    OWNER_NAME,
    PIN,
    CONFIRM_PIN
}

class InitialSetupInput(
    val businessName: String,
    val businessAddress: String? = null,
    val businessTimezone: String = DEFAULT_BUSINESS_TIMEZONE,
    val ownerName: String,
    val ownerPhone: String? = null,
    val pin: String,
    val confirmPin: String
) {
    override fun toString(): String {
        return "InitialSetupInput(" +
            "businessName='$businessName', " +
            "businessTimezone='$businessTimezone', " +
            "ownerName='$ownerName', " +
            "pin='***', " +
            "confirmPin='***'" +
            ")"
    }
}

class CompleteOwnerSetupInput(
    val pin: String,
    val confirmPin: String
) {
    override fun toString(): String {
        return "CompleteOwnerSetupInput(pin='***', confirmPin='***')"
    }
}

data class InitialSetupOutcome(
    val business: Business,
    val owner: User
)

sealed interface StartupSetupStatus {
    data object NeedsFullSetup : StartupSetupStatus
    data class NeedsOwnerSetup(val existingBusiness: Business) : StartupSetupStatus
    data class Completed(val business: Business, val owner: User) : StartupSetupStatus
    data class DatabaseError(val message: String, val cause: Throwable? = null) : StartupSetupStatus
}

sealed interface InitialSetupResult {
    data class Success(val outcome: InitialSetupOutcome) : InitialSetupResult
    data class ValidationError(val field: SetupValidationField, val message: String) : InitialSetupResult
    data object BusinessAlreadyExists : InitialSetupResult
    data object OwnerAlreadyExists : InitialSetupResult
    data object PrimaryBusinessNotFound : InitialSetupResult
    data class DatabaseError(val message: String, val cause: Throwable? = null) : InitialSetupResult
}

sealed interface OwnerPinAuthResult {
    data class Verified(val business: Business, val owner: User) : OwnerPinAuthResult
    data object InvalidPinFormat : OwnerPinAuthResult
    data object InvalidCredentials : OwnerPinAuthResult
    data object PrimaryBusinessNotFound : OwnerPinAuthResult
    data object ActiveOwnerNotFound : OwnerPinAuthResult
    data object UserInactive : OwnerPinAuthResult
    data object ReauthenticationUpgradeRequired : OwnerPinAuthResult
    data object UnrecognizedHashFormat : OwnerPinAuthResult
    data class DatabaseError(val message: String, val cause: Throwable? = null) : OwnerPinAuthResult
}
