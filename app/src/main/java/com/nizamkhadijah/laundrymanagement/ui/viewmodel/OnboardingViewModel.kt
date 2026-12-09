package com.nizamkhadijah.laundrymanagement.ui.viewmodel

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.nizamkhadijah.laundrymanagement.data.repository.OnboardingRepository
import com.nizamkhadijah.laundrymanagement.domain.model.CompleteOwnerSetupInput
import com.nizamkhadijah.laundrymanagement.domain.model.DEFAULT_BUSINESS_TIMEZONE
import com.nizamkhadijah.laundrymanagement.domain.model.InitialSetupInput
import com.nizamkhadijah.laundrymanagement.domain.model.InitialSetupResult
import com.nizamkhadijah.laundrymanagement.domain.model.OwnerPinAuthResult
import com.nizamkhadijah.laundrymanagement.domain.model.SetupValidationField
import com.nizamkhadijah.laundrymanagement.domain.model.StartupSetupStatus
import com.nizamkhadijah.laundrymanagement.domain.security.PinHasher
import com.nizamkhadijah.laundrymanagement.domain.security.ProcessAuthSessionStore
import java.time.ZoneId
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

class OnboardingViewModel(
    private val onboardingRepository: OnboardingRepository,
    private val sessionStore: ProcessAuthSessionStore = ProcessAuthSessionStore(),
    autoLoad: Boolean = true
) : ViewModel() {

    private val _startupState = MutableStateFlow<StartupUiState>(StartupUiState.Loading)
    val startupState: StateFlow<StartupUiState> = _startupState.asStateFlow()

    @Volatile
    private var submissionInFlight: Boolean = false

    @Volatile
    private var loginVerifyingInFlight: Boolean = false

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
                    sessionStore.clear()
                    _startupState.value = StartupUiState.NeedsFullSetup(
                        form = SetupFormState(submitErrorMessage = bannerError)
                    )
                }
                is StartupSetupStatus.NeedsOwnerSetup -> {
                    sessionStore.clear()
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
                    if (sessionStore.isAuthenticatedFor(status.business.id, status.owner.id)) {
                        _startupState.value = StartupUiState.Ready(
                            business = status.business,
                            owner = status.owner
                        )
                    } else {
                        sessionStore.clear()
                        _startupState.value = StartupUiState.NeedsPinLogin(
                            business = status.business,
                            owner = status.owner
                        )
                    }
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

    fun onLoginPinDigitPressed(digit: Char) {
        if (digit !in '0'..'9') return
        updateLoginState { login ->
            if (login.isVerifying || login.pin.length >= PinHasher.PIN_LENGTH) {
                login
            } else {
                login.copy(
                    pin = login.pin + digit,
                    errorType = null,
                    errorMessageOverride = null
                )
            }
        }
    }

    fun onLoginPinBackspace() {
        updateLoginState { login ->
            if (login.isVerifying || login.pin.isEmpty()) {
                login
            } else {
                login.copy(
                    pin = login.pin.dropLast(1),
                    errorType = null,
                    errorMessageOverride = null
                )
            }
        }
    }

    fun onLoginPinClear() {
        updateLoginState { login ->
            if (login.isVerifying) {
                login
            } else {
                login.copy(
                    pin = "",
                    errorType = null,
                    errorMessageOverride = null
                )
            }
        }
    }

    fun onLoginPinChanged(rawPin: String) {
        updateLoginState { login ->
            if (login.isVerifying) {
                login
            } else {
                login.copy(
                    pin = rawPin.take(PinHasher.PIN_LENGTH),
                    errorType = null,
                    errorMessageOverride = null
                )
            }
        }
    }

    fun submitPinLogin() {
        val currentState = _startupState.value as? StartupUiState.NeedsPinLogin ?: return
        val currentLogin = currentState.loginState

        if (loginVerifyingInFlight || currentLogin.isVerifying) {
            return
        }

        if (!isValidSixDigitAsciiPin(currentLogin.pin)) {
            updateLoginState { login ->
                login.copy(
                    errorType = PinLoginErrorType.INVALID_PIN_FORMAT,
                    errorMessageOverride = null
                )
            }
            return
        }

        val pinToVerify = currentLogin.pin
        loginVerifyingInFlight = true
        updateLoginState { login ->
            login.copy(
                isVerifying = true,
                errorType = null,
                errorMessageOverride = null
            )
        }

        viewModelScope.launch {
            try {
                handlePinLoginResult(onboardingRepository.verifyActiveOwnerPin(pinToVerify))
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                updateLoginState { login ->
                    login.copy(
                        pin = "",
                        isVerifying = false,
                        errorType = PinLoginErrorType.DATABASE_ERROR,
                        errorMessageOverride = e.message
                    )
                }
            } finally {
                loginVerifyingInFlight = false
            }
        }
    }

    private suspend fun handlePinLoginResult(result: OwnerPinAuthResult) {
        when (result) {
            is OwnerPinAuthResult.Verified -> {
                sessionStore.markAuthenticated(
                    businessId = result.business.id,
                    ownerId = result.owner.id
                )
                _startupState.value = StartupUiState.Ready(
                    business = result.business,
                    owner = result.owner
                )
            }
            OwnerPinAuthResult.InvalidPinFormat -> {
                updateLoginState { login ->
                    login.copy(
                        pin = "",
                        isVerifying = false,
                        errorType = PinLoginErrorType.INVALID_PIN_FORMAT,
                        errorMessageOverride = null
                    )
                }
            }
            OwnerPinAuthResult.InvalidCredentials -> {
                updateLoginState { login ->
                    login.copy(
                        pin = "",
                        isVerifying = false,
                        errorType = PinLoginErrorType.INVALID_CREDENTIALS,
                        errorMessageOverride = null
                    )
                }
            }
            OwnerPinAuthResult.UserInactive -> {
                updateLoginState { login ->
                    login.copy(
                        pin = "",
                        isVerifying = false,
                        errorType = PinLoginErrorType.USER_INACTIVE,
                        errorMessageOverride = null
                    )
                }
            }
            OwnerPinAuthResult.ReauthenticationUpgradeRequired -> {
                updateLoginState { login ->
                    login.copy(
                        pin = "",
                        isVerifying = false,
                        errorType = PinLoginErrorType.REAUTHENTICATION_UPGRADE_REQUIRED,
                        errorMessageOverride = null
                    )
                }
            }
            OwnerPinAuthResult.UnrecognizedHashFormat -> {
                updateLoginState { login ->
                    login.copy(
                        pin = "",
                        isVerifying = false,
                        errorType = PinLoginErrorType.UNRECOGNIZED_HASH_FORMAT,
                        errorMessageOverride = null
                    )
                }
            }
            OwnerPinAuthResult.PrimaryBusinessNotFound,
            OwnerPinAuthResult.ActiveOwnerNotFound -> {
                sessionStore.clear()
                refreshStartupStatus()
            }
            is OwnerPinAuthResult.DatabaseError -> {
                updateLoginState { login ->
                    login.copy(
                        pin = "",
                        isVerifying = false,
                        errorType = PinLoginErrorType.DATABASE_ERROR,
                        errorMessageOverride = result.message
                    )
                }
            }
        }
    }

    private suspend fun handleSetupResult(result: InitialSetupResult) {
        when (result) {
            is InitialSetupResult.Success -> {
                sessionStore.markAuthenticated(
                    businessId = result.outcome.business.id,
                    ownerId = result.outcome.owner.id
                )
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

    private fun updateLoginState(transform: (PinLoginFormState) -> PinLoginFormState) {
        _startupState.update { state ->
            when (state) {
                is StartupUiState.NeedsPinLogin -> state.copy(loginState = transform(state.loginState))
                else -> state
            }
        }
    }

    class Factory(
        private val onboardingRepositoryProvider: () -> OnboardingRepository,
        private val sessionStoreProvider: () -> ProcessAuthSessionStore
    ) : ViewModelProvider.Factory {
        @Suppress("UNCHECKED_CAST")
        override fun <T : ViewModel> create(modelClass: Class<T>): T {
            if (modelClass.isAssignableFrom(OnboardingViewModel::class.java)) {
                return OnboardingViewModel(
                    onboardingRepository = onboardingRepositoryProvider(),
                    sessionStore = sessionStoreProvider()
                ) as T
            }
            throw IllegalArgumentException("Unknown ViewModel class: ${modelClass.name}")
        }
    }
}
