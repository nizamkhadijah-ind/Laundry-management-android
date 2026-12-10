package com.nizamkhadijah.laundrymanagement.ui.viewmodel

import com.nizamkhadijah.laundrymanagement.domain.model.DEFAULT_BUSINESS_TIMEZONE
import com.nizamkhadijah.laundrymanagement.domain.security.PinHasher
import java.time.ZoneId

internal object SetupFormValidator {

    fun validateFormLocally(
        form: SetupFormState,
        isOwnerOnlyMode: Boolean
    ): SetupFormState? {
        val businessNameError = if (!isOwnerOnlyMode && form.businessName.trim().isEmpty()) {
            SetupFieldError.BUSINESS_NAME_REQUIRED
        } else {
            null
        }
        val ownerNameError = if (!isOwnerOnlyMode && form.ownerName.trim().isEmpty()) {
            SetupFieldError.OWNER_NAME_REQUIRED
        } else {
            null
        }
        val businessTimezoneError = if (!isOwnerOnlyMode && !isTimezoneValid(form.businessTimezone)) {
            SetupFieldError.BUSINESS_TIMEZONE_INVALID
        } else {
            null
        }
        val pinError = if (!isValidSixDigitAsciiPin(form.pin)) {
            SetupFieldError.PIN_INVALID_FORMAT
        } else {
            null
        }
        val confirmPinError = if (form.pin != form.confirmPin) {
            SetupFieldError.CONFIRM_PIN_MISMATCH
        } else {
            null
        }

        val hasAnyError = businessNameError != null ||
            ownerNameError != null ||
            businessTimezoneError != null ||
            pinError != null ||
            confirmPinError != null

        return if (hasAnyError) {
            form.copy(
                businessNameError = businessNameError,
                ownerNameError = ownerNameError,
                businessTimezoneError = businessTimezoneError,
                pinError = pinError,
                confirmPinError = confirmPinError
            )
        } else {
            null
        }
    }

    fun isValidSixDigitAsciiPin(pin: String): Boolean {
        return pin.length == PinHasher.PIN_LENGTH && pin.all { it in '0'..'9' }
    }

    private fun isTimezoneValid(rawTimezone: String): Boolean {
        val candidate = rawTimezone.trim().ifEmpty { DEFAULT_BUSINESS_TIMEZONE }
        return runCatching {
            ZoneId.of(candidate)
            true
        }.getOrDefault(false)
    }
}
