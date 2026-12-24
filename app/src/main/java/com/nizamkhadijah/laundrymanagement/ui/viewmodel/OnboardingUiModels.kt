package com.nizamkhadijah.laundrymanagement.ui.viewmodel

import com.nizamkhadijah.laundrymanagement.domain.backup.RestoreActivationJournal
import com.nizamkhadijah.laundrymanagement.domain.model.AutoLockSettings
import com.nizamkhadijah.laundrymanagement.domain.model.Business
import com.nizamkhadijah.laundrymanagement.domain.model.DEFAULT_BUSINESS_TIMEZONE
import com.nizamkhadijah.laundrymanagement.domain.model.RegisteredDevice
import com.nizamkhadijah.laundrymanagement.domain.model.User
import com.nizamkhadijah.laundrymanagement.domain.model.UserSession
import com.nizamkhadijah.laundrymanagement.domain.security.PinHasher

enum class SetupFieldError {
    BUSINESS_NAME_REQUIRED,
    BUSINESS_TIMEZONE_INVALID,
    OWNER_NAME_REQUIRED,
    PIN_INVALID_FORMAT,
    CONFIRM_PIN_MISMATCH
}

enum class PinLoginErrorType {
    INVALID_PIN_FORMAT,
    INVALID_CREDENTIALS,
    USER_INACTIVE,
    REAUTHENTICATION_UPGRADE_REQUIRED,
    UNRECOGNIZED_HASH_FORMAT,
    DEVICE_REVOKED,
    DEVICE_REPLACED,
    SESSION_ENDED,
    DATABASE_ERROR
}

enum class PinLockMode {
    COLD_START,
    MANUAL_LOCK,
    IDLE_TIMEOUT,
    BACKGROUND_TIMEOUT,
    SWITCH_USER,
    LOGGED_OUT,
    SESSION_ERROR
}

class PinLoginFormState(
    val pin: String = "",
    val isVerifying: Boolean = false,
    val errorType: PinLoginErrorType? = null,
    val errorMessageOverride: String? = null
) {
    val isConfirmEnabled: Boolean
        get() = !isVerifying &&
            pin.length == PinHasher.PIN_LENGTH &&
            pin.all { it in '0'..'9' }

    fun copy(
        pin: String = this.pin,
        isVerifying: Boolean = this.isVerifying,
        errorType: PinLoginErrorType? = this.errorType,
        errorMessageOverride: String? = this.errorMessageOverride
    ): PinLoginFormState {
        return PinLoginFormState(
            pin = pin,
            isVerifying = isVerifying,
            errorType = errorType,
            errorMessageOverride = errorMessageOverride
        )
    }

    override fun equals(other: Any?): Boolean {
        if (this === other) return true
        if (other !is PinLoginFormState) return false
        return pin == other.pin &&
            isVerifying == other.isVerifying &&
            errorType == other.errorType &&
            errorMessageOverride == other.errorMessageOverride
    }

    override fun hashCode(): Int {
        var result = pin.hashCode()
        result = 31 * result + isVerifying.hashCode()
        result = 31 * result + (errorType?.hashCode() ?: 0)
        result = 31 * result + (errorMessageOverride?.hashCode() ?: 0)
        return result
    }

    override fun toString(): String {
        return "PinLoginFormState(" +
            "pinLength=${pin.length}, " +
            "pin='***', " +
            "isVerifying=$isVerifying, " +
            "errorType=$errorType" +
            ")"
    }
}

class SetupFormState(
    val businessName: String = "",
    val businessAddress: String = "",
    val businessTimezone: String = DEFAULT_BUSINESS_TIMEZONE,
    val ownerName: String = "",
    val ownerPhone: String = "",
    val pin: String = "",
    val confirmPin: String = "",
    val businessNameError: SetupFieldError? = null,
    val businessTimezoneError: SetupFieldError? = null,
    val ownerNameError: SetupFieldError? = null,
    val pinError: SetupFieldError? = null,
    val confirmPinError: SetupFieldError? = null,
    val submitErrorMessage: String? = null,
    val isSubmitting: Boolean = false
) {
    fun copy(
        businessName: String = this.businessName,
        businessAddress: String = this.businessAddress,
        businessTimezone: String = this.businessTimezone,
        ownerName: String = this.ownerName,
        ownerPhone: String = this.ownerPhone,
        pin: String = this.pin,
        confirmPin: String = this.confirmPin,
        businessNameError: SetupFieldError? = this.businessNameError,
        businessTimezoneError: SetupFieldError? = this.businessTimezoneError,
        ownerNameError: SetupFieldError? = this.ownerNameError,
        pinError: SetupFieldError? = this.pinError,
        confirmPinError: SetupFieldError? = this.confirmPinError,
        submitErrorMessage: String? = this.submitErrorMessage,
        isSubmitting: Boolean = this.isSubmitting
    ): SetupFormState {
        return SetupFormState(
            businessName = businessName,
            businessAddress = businessAddress,
            businessTimezone = businessTimezone,
            ownerName = ownerName,
            ownerPhone = ownerPhone,
            pin = pin,
            confirmPin = confirmPin,
            businessNameError = businessNameError,
            businessTimezoneError = businessTimezoneError,
            ownerNameError = ownerNameError,
            pinError = pinError,
            confirmPinError = confirmPinError,
            submitErrorMessage = submitErrorMessage,
            isSubmitting = isSubmitting
        )
    }

    override fun equals(other: Any?): Boolean {
        if (this === other) return true
        if (other !is SetupFormState) return false
        return businessName == other.businessName &&
            businessAddress == other.businessAddress &&
            businessTimezone == other.businessTimezone &&
            ownerName == other.ownerName &&
            ownerPhone == other.ownerPhone &&
            pin == other.pin &&
            confirmPin == other.confirmPin &&
            businessNameError == other.businessNameError &&
            businessTimezoneError == other.businessTimezoneError &&
            ownerNameError == other.ownerNameError &&
            pinError == other.pinError &&
            confirmPinError == other.confirmPinError &&
            submitErrorMessage == other.submitErrorMessage &&
            isSubmitting == other.isSubmitting
    }

    override fun hashCode(): Int {
        var result = businessName.hashCode()
        result = 31 * result + businessAddress.hashCode()
        result = 31 * result + businessTimezone.hashCode()
        result = 31 * result + ownerName.hashCode()
        result = 31 * result + ownerPhone.hashCode()
        result = 31 * result + pin.hashCode()
        result = 31 * result + confirmPin.hashCode()
        result = 31 * result + (businessNameError?.hashCode() ?: 0)
        result = 31 * result + (businessTimezoneError?.hashCode() ?: 0)
        result = 31 * result + (ownerNameError?.hashCode() ?: 0)
        result = 31 * result + (pinError?.hashCode() ?: 0)
        result = 31 * result + (confirmPinError?.hashCode() ?: 0)
        result = 31 * result + (submitErrorMessage?.hashCode() ?: 0)
        result = 31 * result + isSubmitting.hashCode()
        return result
    }

    override fun toString(): String {
        return "SetupFormState(" +
            "businessName='$businessName', " +
            "businessTimezone='$businessTimezone', " +
            "ownerName='$ownerName', " +
            "pin='***', " +
            "confirmPin='***', " +
            "isSubmitting=$isSubmitting" +
            ")"
    }
}

enum class ForcePinChangeErrorType {
    INVALID_PIN_FORMAT,
    CONFIRM_PIN_MISMATCH,
    SAME_AS_TEMPORARY_PIN,
    UNAUTHENTICATED_OR_INVALID_SESSION,
    USER_INACTIVE,
    DATABASE_ERROR
}

class ForcePinChangeFormState(
    val newPin: String = "",
    val confirmPin: String = "",
    val isSubmitting: Boolean = false,
    val errorType: ForcePinChangeErrorType? = null,
    val errorMessageOverride: String? = null
) {
    fun copy(
        newPin: String = this.newPin,
        confirmPin: String = this.confirmPin,
        isSubmitting: Boolean = this.isSubmitting,
        errorType: ForcePinChangeErrorType? = this.errorType,
        errorMessageOverride: String? = this.errorMessageOverride
    ): ForcePinChangeFormState {
        return ForcePinChangeFormState(
            newPin = newPin,
            confirmPin = confirmPin,
            isSubmitting = isSubmitting,
            errorType = errorType,
            errorMessageOverride = errorMessageOverride
        )
    }

    override fun equals(other: Any?): Boolean {
        if (this === other) return true
        if (other !is ForcePinChangeFormState) return false
        return newPin == other.newPin &&
            confirmPin == other.confirmPin &&
            isSubmitting == other.isSubmitting &&
            errorType == other.errorType &&
            errorMessageOverride == other.errorMessageOverride
    }

    override fun hashCode(): Int {
        var result = newPin.hashCode()
        result = 31 * result + confirmPin.hashCode()
        result = 31 * result + isSubmitting.hashCode()
        result = 31 * result + (errorType?.hashCode() ?: 0)
        result = 31 * result + (errorMessageOverride?.hashCode() ?: 0)
        return result
    }

    override fun toString(): String {
        return "ForcePinChangeFormState(" +
            "newPin='***', " +
            "confirmPin='***', " +
            "isSubmitting=$isSubmitting, " +
            "errorType=$errorType" +
            ")"
    }
}

sealed interface StartupUiState {
    data object Loading : StartupUiState
    data class NeedsFullSetup(val form: SetupFormState = SetupFormState()) : StartupUiState
    data class NeedsOwnerSetup(
        val existingBusiness: Business,
        val form: SetupFormState
    ) : StartupUiState
    data class NeedsPinLogin(
        val business: Business,
        val owner: User,
        val loginState: PinLoginFormState = PinLoginFormState(),
        val availableUsers: List<User> = listOf(owner),
        val lockMode: PinLockMode = PinLockMode.COLD_START,
        val lockedSessionId: String? = null
    ) : StartupUiState
    data class MustChangePin(
        val business: Business,
        val user: User,
        val currentSession: UserSession? = null,
        val currentDevice: RegisteredDevice? = null,
        val autoLockSettings: AutoLockSettings = AutoLockSettings(),
        val form: ForcePinChangeFormState = ForcePinChangeFormState()
    ) : StartupUiState
    data class Ready(
        val business: Business,
        val owner: User,
        val currentSession: UserSession? = null,
        val currentDevice: RegisteredDevice? = null,
        val autoLockSettings: AutoLockSettings = AutoLockSettings(),
        val settingsFeedbackMessage: String? = null
    ) : StartupUiState {
        val activeUser: User get() = owner
    }
    data class PendingRestoreRestart(
        val journal: RestoreActivationJournal,
        val isCancelling: Boolean = false,
        val errorMessage: String? = null
    ) : StartupUiState
    data class Error(val message: String) : StartupUiState
}
