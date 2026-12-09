package com.nizamkhadijah.laundrymanagement.ui.viewmodel

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.nizamkhadijah.laundrymanagement.data.repository.OnboardingRepository
import com.nizamkhadijah.laundrymanagement.domain.model.Business
import com.nizamkhadijah.laundrymanagement.domain.model.CompleteOwnerSetupInput
import com.nizamkhadijah.laundrymanagement.domain.model.DEFAULT_BUSINESS_TIMEZONE
import com.nizamkhadijah.laundrymanagement.domain.model.InitialSetupInput
import com.nizamkhadijah.laundrymanagement.domain.model.InitialSetupResult
import com.nizamkhadijah.laundrymanagement.domain.model.SetupValidationField
import com.nizamkhadijah.laundrymanagement.domain.model.StartupSetupStatus
import com.nizamkhadijah.laundrymanagement.domain.model.User
import com.nizamkhadijah.laundrymanagement.domain.security.PinHasher
import java.time.ZoneId
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

enum class SetupFieldError {
    BUSINESS_NAME_REQUIRED,
    BUSINESS_TIMEZONE_INVALID,
    OWNER_NAME_REQUIRED,
    PIN_INVALID_FORMAT,
    CONFIRM_PIN_MISMATCH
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

sealed interface StartupUiState {
    data object Loading : StartupUiState
    data class NeedsFullSetup(val form: SetupFormState = SetupFormState()) : StartupUiState
    data class NeedsOwnerSetup(
        val existingBusiness: Business,
        val form: SetupFormState
    ) : StartupUiState
    data class Ready(
        val business: Business,
        val owner: User
    ) : StartupUiState
    data class Error(val message: String) : StartupUiState
}

class OnboardingViewModel(
    private val onboardingRepository: OnboardingRepository,
    autoLoad: Boolean = true
) : ViewModel() {

    private val _startupState = MutableStateFlow<StartupUiState>(StartupUiState.Loading)
    val startupState: StateFlow<StartupUiState> = _startupState.asStateFlow()

    @Volatile
    private var submissionInFlight: Boolean = false

    init {
        if (autoLoad) {
            loadStartupStatus()
        }
    }

    fun loadStartupStatus() {
        _startupState.value = StartupUiState.Loading
        viewModelScope.launch {
            refreshStartupStatus()
        }
    }

    private suspend fun refreshStartupStatus(bannerError: String? = null) {
        try {
            when (val status = onboardingRepository.checkStartupStatus()) {
                StartupSetupStatus.NeedsFullSetup -> {
                    _startupState.value = StartupUiState.NeedsFullSetup(
                        form = SetupFormState(submitErrorMessage = bannerError)
                    )
                }
                is StartupSetupStatus.NeedsOwnerSetup -> {
                    _startupState.value = StartupUiState.NeedsOwnerSetup(
                        existingBusiness = status.existingBusiness,
                        form = SetupFormState(
                            businessName = status.existingBusiness.businessName,
                            businessAddress = status.existingBusiness.businessAddress.orEmpty(),
                            businessTimezone = status.existingBusiness.businessTimezone,
                            ownerName = status.existingBusiness.ownerName,
                            ownerPhone = status.existingBusiness.ownerPhone.orEmpty(),
                            submitErrorMessage = bannerError
                        )
                    )
                }
                is StartupSetupStatus.Completed -> {
                    _startupState.value = StartupUiState.Ready(
                        business = status.business,
                        owner = status.owner
                    )
                }
                is StartupSetupStatus.DatabaseError -> {
                    _startupState.value = StartupUiState.Error(status.message)
                }
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            _startupState.value = StartupUiState.Error(
                e.message ?: "Gagal memeriksa kondisi database lokal"
            )
        }
    }

    fun onBusinessNameChanged(value: String) {
        updateFormState { form ->
            form.copy(
                businessName = value,
                businessNameError = null,
                submitErrorMessage = null
            )
        }
    }

    fun onBusinessAddressChanged(value: String) {
        updateFormState { form ->
            form.copy(
                businessAddress = value,
                submitErrorMessage = null
            )
        }
    }

    fun onBusinessTimezoneChanged(value: String) {
        updateFormState { form ->
            form.copy(
                businessTimezone = value,
                businessTimezoneError = null,
                submitErrorMessage = null
            )
        }
    }

    fun onOwnerNameChanged(value: String) {
        updateFormState { form ->
            form.copy(
                ownerName = value,
                ownerNameError = null,
                submitErrorMessage = null
            )
        }
    }

    fun onOwnerPhoneChanged(value: String) {
        updateFormState { form ->
            form.copy(
                ownerPhone = value,
                submitErrorMessage = null
            )
        }
    }

    fun onPinChanged(value: String) {
        updateFormState { form ->
            form.copy(
                pin = value,
                pinError = null,
                confirmPinError = if (form.confirmPin.isNotEmpty() && form.confirmPin == value) {
                    null
                } else {
                    form.confirmPinError
                },
                submitErrorMessage = null
            )
        }
    }

    fun onConfirmPinChanged(value: String) {
        updateFormState { form ->
            form.copy(
                confirmPin = value,
                confirmPinError = null,
                submitErrorMessage = null
            )
        }
    }

    fun submitSetup() {
        val currentState = _startupState.value
        val currentForm = when (currentState) {
            is StartupUiState.NeedsFullSetup -> currentState.form
            is StartupUiState.NeedsOwnerSetup -> currentState.form
            else -> return
        }

        if (submissionInFlight || currentForm.isSubmitting) {
            return
        }

        val isOwnerOnlyMode = currentState is StartupUiState.NeedsOwnerSetup
        val validatedForm = validateFormLocally(currentForm, isOwnerOnlyMode = isOwnerOnlyMode)
        if (validatedForm != null) {
            setFormState(validatedForm.copy(isSubmitting = false, submitErrorMessage = null))
            return
        }

        submissionInFlight = true
        setFormState(
            currentForm.copy(
                businessNameError = null,
                businessTimezoneError = null,
                ownerNameError = null,
                pinError = null,
                confirmPinError = null,
                submitErrorMessage = null,
                isSubmitting = true
            )
        )

        viewModelScope.launch {
            try {
                val result = if (isOwnerOnlyMode) {
                    onboardingRepository.completeOwnerSetupForExistingBusiness(
                        CompleteOwnerSetupInput(
                            pin = currentForm.pin,
                            confirmPin = currentForm.confirmPin
                        )
                    )
                } else {
                    onboardingRepository.submitInitialSetup(
                        InitialSetupInput(
                            businessName = currentForm.businessName,
                            businessAddress = currentForm.businessAddress,
                            businessTimezone = currentForm.businessTimezone,
                            ownerName = currentForm.ownerName,
                            ownerPhone = currentForm.ownerPhone,
                            pin = currentForm.pin,
                            confirmPin = currentForm.confirmPin
                        )
                    )
                }
                handleSetupResult(result)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                updateFormState { form ->
                    form.copy(
                        isSubmitting = false,
                        submitErrorMessage = e.message ?: "Gagal menyimpan setup awal"
                    )
                }
            } finally {
                submissionInFlight = false
            }
        }
    }

    private suspend fun handleSetupResult(result: InitialSetupResult) {
        when (result) {
            is InitialSetupResult.Success -> {
                _startupState.value = StartupUiState.Ready(
                    business = result.outcome.business,
                    owner = result.outcome.owner
                )
            }
            is InitialSetupResult.ValidationError -> {
                updateFormState { form ->
                    when (result.field) {
                        SetupValidationField.BUSINESS_NAME -> form.copy(
                            isSubmitting = false,
                            businessNameError = SetupFieldError.BUSINESS_NAME_REQUIRED
                        )
                        SetupValidationField.BUSINESS_TIMEZONE -> form.copy(
                            isSubmitting = false,
                            businessTimezoneError = SetupFieldError.BUSINESS_TIMEZONE_INVALID
                        )
                        SetupValidationField.OWNER_NAME -> form.copy(
                            isSubmitting = false,
                            ownerNameError = SetupFieldError.OWNER_NAME_REQUIRED
                        )
                        SetupValidationField.PIN -> form.copy(
                            isSubmitting = false,
                            pinError = SetupFieldError.PIN_INVALID_FORMAT
                        )
                        SetupValidationField.CONFIRM_PIN -> form.copy(
                            isSubmitting = false,
                            confirmPinError = SetupFieldError.CONFIRM_PIN_MISMATCH
                        )
                    }
                }
            }
            InitialSetupResult.BusinessAlreadyExists,
            InitialSetupResult.OwnerAlreadyExists,
            InitialSetupResult.PrimaryBusinessNotFound -> {
                refreshStartupStatus()
            }
            is InitialSetupResult.DatabaseError -> {
                updateFormState { form ->
                    form.copy(
                        isSubmitting = false,
                        submitErrorMessage = result.message
                    )
                }
            }
        }
    }

    private fun validateFormLocally(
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

    private fun isTimezoneValid(rawTimezone: String): Boolean {
        val candidate = rawTimezone.trim().ifEmpty { DEFAULT_BUSINESS_TIMEZONE }
        return runCatching {
            ZoneId.of(candidate)
            true
        }.getOrDefault(false)
    }

    private fun isValidSixDigitAsciiPin(pin: String): Boolean {
        return pin.length == PinHasher.PIN_LENGTH && pin.all { it in '0'..'9' }
    }

    private fun updateFormState(transform: (SetupFormState) -> SetupFormState) {
        _startupState.update { state ->
            when (state) {
                is StartupUiState.NeedsFullSetup -> state.copy(form = transform(state.form))
                is StartupUiState.NeedsOwnerSetup -> state.copy(form = transform(state.form))
                else -> state
            }
        }
    }

    private fun setFormState(newForm: SetupFormState) {
        _startupState.update { state ->
            when (state) {
                is StartupUiState.NeedsFullSetup -> state.copy(form = newForm)
                is StartupUiState.NeedsOwnerSetup -> state.copy(form = newForm)
                else -> state
            }
        }
    }

    class Factory(
        private val onboardingRepositoryProvider: () -> OnboardingRepository
    ) : ViewModelProvider.Factory {
        @Suppress("UNCHECKED_CAST")
        override fun <T : ViewModel> create(modelClass: Class<T>): T {
            if (modelClass.isAssignableFrom(OnboardingViewModel::class.java)) {
                return OnboardingViewModel(onboardingRepositoryProvider()) as T
            }
            throw IllegalArgumentException("Unknown ViewModel class: ${modelClass.name}")
        }
    }
}
