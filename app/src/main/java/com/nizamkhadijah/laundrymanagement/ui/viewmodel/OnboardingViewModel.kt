package com.nizamkhadijah.laundrymanagement.ui.viewmodel

import android.os.Build
import android.os.SystemClock
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.nizamkhadijah.laundrymanagement.data.backup.StartupHealthCheckResult
import com.nizamkhadijah.laundrymanagement.data.local.database.DatabaseStartupDiagnostics
import com.nizamkhadijah.laundrymanagement.data.repository.DeviceRepository
import com.nizamkhadijah.laundrymanagement.data.repository.OnboardingRepository
import com.nizamkhadijah.laundrymanagement.data.repository.SecuritySettingsRepository
import com.nizamkhadijah.laundrymanagement.data.repository.UserRepository
import com.nizamkhadijah.laundrymanagement.data.repository.UserSessionRepository
import com.nizamkhadijah.laundrymanagement.domain.backup.RestoreActivationJournal
import com.nizamkhadijah.laundrymanagement.domain.backup.RestoreActivationState
import com.nizamkhadijah.laundrymanagement.domain.backup.RestoreJournalReadResult
import com.nizamkhadijah.laundrymanagement.domain.model.FirstLoginPinChangeResult
import com.nizamkhadijah.laundrymanagement.domain.model.AutoLockDurationOption
import com.nizamkhadijah.laundrymanagement.domain.model.AutoLockSettings
import com.nizamkhadijah.laundrymanagement.domain.model.AutoLockSettingsResult
import com.nizamkhadijah.laundrymanagement.domain.model.Business
import com.nizamkhadijah.laundrymanagement.domain.model.CompleteOwnerSetupInput
import com.nizamkhadijah.laundrymanagement.domain.model.DeviceRegistrationResult
import com.nizamkhadijah.laundrymanagement.domain.model.DeviceType
import com.nizamkhadijah.laundrymanagement.domain.model.InitialSetupInput
import com.nizamkhadijah.laundrymanagement.domain.model.InitialSetupResult
import com.nizamkhadijah.laundrymanagement.domain.model.OwnerPinAuthResult
import com.nizamkhadijah.laundrymanagement.domain.model.RegisteredDevice
import com.nizamkhadijah.laundrymanagement.domain.model.SessionActionResult
import com.nizamkhadijah.laundrymanagement.domain.model.SetupValidationField
import com.nizamkhadijah.laundrymanagement.domain.model.StartupSetupStatus
import com.nizamkhadijah.laundrymanagement.domain.model.User
import com.nizamkhadijah.laundrymanagement.domain.model.UserSession
import com.nizamkhadijah.laundrymanagement.domain.model.UserSessionStatus
import com.nizamkhadijah.laundrymanagement.domain.security.AppLockCoordinator
import com.nizamkhadijah.laundrymanagement.domain.security.AutoLockTriggerReason
import com.nizamkhadijah.laundrymanagement.domain.security.IdleTimerScheduler
import com.nizamkhadijah.laundrymanagement.domain.security.PinHasher
import com.nizamkhadijah.laundrymanagement.domain.security.ProcessAuthSessionStore
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

class OnboardingViewModel(
    private val onboardingRepository: OnboardingRepository,
    private val sessionStore: ProcessAuthSessionStore = ProcessAuthSessionStore(),
    autoLoad: Boolean = true,
    private val deviceRepository: DeviceRepository? = null,
    private val userSessionRepository: UserSessionRepository? = null,
    private val securitySettingsRepository: SecuritySettingsRepository? = null,
    private val appLockCoordinator: AppLockCoordinator? = null,
    private val idleTimerScheduler: IdleTimerScheduler? = null,
    private val deviceNameProvider: () -> String = { defaultDeviceDisplayName() },
    private val deviceTypeProvider: () -> DeviceType = { DeviceType.PHONE },
    private val activityThrottleClockMillis: () -> Long = { SystemClock.elapsedRealtime() },
    private val userRepository: UserRepository? = null,
    private val pendingRestoreJournalProvider: () -> RestoreActivationJournal? = { null },
    private val postDatabaseOpenHealthCheck: (suspend () -> StartupHealthCheckResult)? = null,
    private val markRestoreRollbackOnStartupDbError: ((String) -> Unit)? = null,
    private val cancelScheduledRestoreProvider: (suspend () -> Boolean)? = null,
    private val postRestoreOutcomeRefreshedHook: (() -> Unit)? = null,
    private val pendingRestoreJournalResultProvider: () -> RestoreJournalReadResult = {
        pendingRestoreJournalProvider()?.let { RestoreJournalReadResult.Valid(it) }
            ?: RestoreJournalReadResult.Absent
    }
) : ViewModel() {

    private val _startupState = MutableStateFlow<StartupUiState>(StartupUiState.Loading)
    val startupState: StateFlow<StartupUiState> = _startupState.asStateFlow()

    private val sessionTransitionMutex = Mutex()
    private val autoLockSettingsUpdateMutex = Mutex()
    private var startupLoadJob: Job? = null

    @Volatile
    private var submissionInFlight: Boolean = false

    @Volatile
    private var loginVerifyingInFlight: Boolean = false

    @Volatile
    private var sessionActionInFlight: Boolean = false

    @Volatile
    private var forcePinSubmittingInFlight: Boolean = false

    @Volatile
    private var lastDbActivityTouchMillis: Long = 0L

    init {
        if (appLockCoordinator != null) {
            viewModelScope.launch {
                appLockCoordinator.lockTriggers.collect { trigger ->
                    handleAutoLockTrigger(trigger)
                }
            }
        }
        if (autoLoad) {
            loadStartupStatus()
        }
    }

    override fun onCleared() {
        startupLoadJob?.cancel()
        idleTimerScheduler?.cancel()
        super.onCleared()
    }

    fun loadStartupStatus() {
        startupLoadJob?.cancel()
        _startupState.value = StartupUiState.Loading
        startupLoadJob = viewModelScope.launch {
            refreshStartupStatus()
        }
    }

    private suspend fun refreshStartupStatus(bannerError: String? = null) {
        try {
            when (val journalResult = pendingRestoreJournalResultProvider()) {
                is RestoreJournalReadResult.Corrupt -> {
                    idleTimerScheduler?.cancel()
                    appLockCoordinator?.onSessionCleared()
                    sessionStore.clear()
                    _startupState.value = StartupUiState.Error(
                        "Jurnal pemulihan backup rusak (${journalResult.reason}). Mulai ulang aplikasi untuk pemulihan aman."
                    )
                    DatabaseStartupDiagnostics.logStartupStatusResult(result = "BlockedCorruptRestoreJournal")
                    return
                }
                is RestoreJournalReadResult.Valid -> {
                    val pendingJournal = journalResult.journal
                    if (pendingJournal.state == RestoreActivationState.STAGED_AWAITING_COLD_START) {
                        idleTimerScheduler?.cancel()
                        appLockCoordinator?.onSessionCleared()
                        sessionStore.clear()
                        _startupState.value = StartupUiState.PendingRestoreRestart(journal = pendingJournal)
                        DatabaseStartupDiagnostics.logStartupStatusResult(result = "PendingRestoreRestart")
                        return
                    }
                    if (pendingJournal.state != RestoreActivationState.AWAITING_STARTUP_HEALTH_CHECK) {
                        idleTimerScheduler?.cancel()
                        appLockCoordinator?.onSessionCleared()
                        sessionStore.clear()
                        _startupState.value = StartupUiState.Error(
                            "Proses pemulihan atau rollback (${pendingJournal.state.name}) masih tertunda. Tutup dan buka ulang aplikasi untuk menyelesaikan pemulihan."
                        )
                        DatabaseStartupDiagnostics.logStartupStatusResult(result = "BlockedIncompleteRestoreState")
                        return
                    }
                }
                RestoreJournalReadResult.Absent -> Unit
            }

            when (val status = onboardingRepository.checkStartupStatus()) {
                StartupSetupStatus.NeedsFullSetup -> {
                    val healthResult = postDatabaseOpenHealthCheck?.invoke()
                    if (healthResult is StartupHealthCheckResult.FailedRollbackScheduled) {
                        idleTimerScheduler?.cancel()
                        appLockCoordinator?.onSessionCleared()
                        sessionStore.clear()
                        _startupState.value = StartupUiState.Error(healthResult.message)
                        return
                    }
                    if (healthResult is StartupHealthCheckResult.Committed) {
                        postRestoreOutcomeRefreshedHook?.invoke()
                    }
                    idleTimerScheduler?.cancel()
                    appLockCoordinator?.onSessionCleared()
                    sessionStore.clear()
                    _startupState.value = StartupUiState.NeedsFullSetup(
                        form = SetupFormState(submitErrorMessage = bannerError)
                    )
                    DatabaseStartupDiagnostics.logStartupStatusResult(result = "NeedsFullSetup")
                }
                is StartupSetupStatus.NeedsOwnerSetup -> {
                    val healthResult = postDatabaseOpenHealthCheck?.invoke()
                    if (healthResult is StartupHealthCheckResult.FailedRollbackScheduled) {
                        idleTimerScheduler?.cancel()
                        appLockCoordinator?.onSessionCleared()
                        sessionStore.clear()
                        _startupState.value = StartupUiState.Error(healthResult.message)
                        return
                    }
                    if (healthResult is StartupHealthCheckResult.Committed) {
                        postRestoreOutcomeRefreshedHook?.invoke()
                    }
                    idleTimerScheduler?.cancel()
                    appLockCoordinator?.onSessionCleared()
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
                    DatabaseStartupDiagnostics.logStartupStatusResult(result = "NeedsOwnerSetup")
                }
                is StartupSetupStatus.Completed -> {
                    val healthResult = postDatabaseOpenHealthCheck?.invoke()
                    if (healthResult is StartupHealthCheckResult.FailedRollbackScheduled) {
                        idleTimerScheduler?.cancel()
                        appLockCoordinator?.onSessionCleared()
                        sessionStore.clear()
                        _startupState.value = StartupUiState.Error(healthResult.message)
                        return
                    }
                    if (healthResult is StartupHealthCheckResult.Committed) {
                        postRestoreOutcomeRefreshedHook?.invoke()
                    }
                    handleCompletedStartup(status.business, status.owner)
                    val resolvedName = _startupState.value::class.java.simpleName
                    DatabaseStartupDiagnostics.logStartupStatusResult(result = "Completed->$resolvedName")
                }
                is StartupSetupStatus.DatabaseError -> {
                    markRestoreRollbackOnStartupDbError?.invoke(status.message)
                    idleTimerScheduler?.cancel()
                    val cause = status.cause
                    val failedStage = DatabaseStartupDiagnostics.resolveLastKnownFailureStage()
                        ?: cause?.let { DatabaseStartupDiagnostics.classifyOpenOrQueryFailure(it) }
                        ?: DatabaseStartupDiagnostics.Stage.STARTUP_QUERY
                    if (cause != null) {
                        DatabaseStartupDiagnostics.logFailureIfNeeded(
                            stage = failedStage,
                            throwable = cause,
                            extraContext = "origin=OnboardingViewModel.refreshStartupStatus"
                        )
                    }
                    DatabaseStartupDiagnostics.logStartupStatusResult(
                        result = "DatabaseError",
                        errorStage = failedStage,
                        errorClass = cause?.javaClass?.name
                    )
                    _startupState.value = StartupUiState.Error(status.message)
                }
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            idleTimerScheduler?.cancel()
            DatabaseStartupDiagnostics.logFailure(
                stage = DatabaseStartupDiagnostics.Stage.STARTUP_STATUS_RESULT,
                throwable = e,
                extraContext = "origin=OnboardingViewModel.refreshStartupStatus_unexpected"
            )
            DatabaseStartupDiagnostics.logStartupStatusResult(
                result = "Error",
                errorStage = DatabaseStartupDiagnostics.Stage.STARTUP_STATUS_RESULT,
                errorClass = e::class.java.name
            )
            _startupState.value = StartupUiState.Error(
                e.message ?: "Gagal memeriksa kondisi database lokal"
            )
        }
    }

    fun cancelPendingRestoreBeforeRestart() {
        val pendingState = _startupState.value as? StartupUiState.PendingRestoreRestart ?: return
        if (pendingState.isCancelling) return
        val provider = cancelScheduledRestoreProvider ?: return
        _startupState.value = pendingState.copy(isCancelling = true, errorMessage = null)
        viewModelScope.launch {
            try {
                val cancelled = provider()
                if (cancelled) {
                    postRestoreOutcomeRefreshedHook?.invoke()
                    refreshStartupStatus()
                } else {
                    _startupState.value = pendingState.copy(
                        isCancelling = false,
                        errorMessage = "Aktivasi sudah berjalan dan tidak dapat dibatalkan."
                    )
                }
            } catch (e: CancellationException) {
                throw e
            } catch (t: Throwable) {
                _startupState.value = pendingState.copy(
                    isCancelling = false,
                    errorMessage = t.message ?: "Gagal membatalkan jadwal aktivasi restore."
                )
            }
        }
    }

    private suspend fun handleCompletedStartup(business: Business, fallbackOwner: User) {
        val devRepo = deviceRepository
        val sessRepo = userSessionRepository
        if (devRepo == null || sessRepo == null) {
            if (sessionStore.isAuthenticatedFor(business.id, fallbackOwner.id)) {
                _startupState.value = StartupUiState.Ready(business = business, owner = fallbackOwner)
            } else {
                sessionStore.clear()
                _startupState.value = StartupUiState.NeedsPinLogin(business = business, owner = fallbackOwner)
            }
            return
        }

        when (val deviceReg = devRepo.ensureCurrentDeviceRegistered(business.id, deviceNameProvider(), deviceTypeProvider())) {
            is DeviceRegistrationResult.Success -> {
                val device = deviceReg.device
                val activeUsers = sessRepo.getActiveUsersForBusiness(business.id).ifEmpty { listOf(fallbackOwner) }
                val autoLockSettings = securitySettingsRepository?.getAutoLockSettings(business.id) ?: AutoLockSettings()
                appLockCoordinator?.updateSettings(autoLockSettings)

                val memSession = sessionStore.getAuthenticatedSession()
                if (memSession != null && memSession.businessId == business.id) {
                    val activeUser = activeUsers.firstOrNull { it.id == memSession.ownerId }
                    val memUserSessionId = memSession.userSessionId
                    val activeDbSession = if (memUserSessionId != null) {
                        sessRepo.getSessionById(memUserSessionId)
                    } else {
                        sessRepo.getActiveSessionOnDevice(business.id, device.id)
                    }
                    val validIntegrity = activeUser != null && activeDbSession != null &&
                        sessRepo.validateCurrentSessionIntegrity(business.id, activeUser.id, device.id, activeDbSession.id)
                    if (validIntegrity) {
                        enterReadyState(business, activeUser!!, activeDbSession, device, autoLockSettings)
                        return
                    }
                    sessionStore.clear()
                }

                // Cold start or invalid in-memory session: reconcile any lingering ACTIVE DB session to LOCKED.
                sessRepo.reconcileColdStartSessions(business.id)
                val latestNonEnded = sessRepo.getLatestNonEndedSession(business.id, device.id)
                val selectedUser = latestNonEnded?.let { s ->
                    activeUsers.firstOrNull { it.id == s.userId }
                } ?: activeUsers.firstOrNull { it.id == fallbackOwner.id } ?: activeUsers.first()

                idleTimerScheduler?.cancel()
                appLockCoordinator?.onSessionCleared()
                _startupState.value = StartupUiState.NeedsPinLogin(
                    business = business,
                    owner = selectedUser,
                    availableUsers = activeUsers,
                    lockMode = PinLockMode.COLD_START,
                    lockedSessionId = latestNonEnded?.takeIf { it.status == UserSessionStatus.LOCKED }?.id
                )
            }
            DeviceRegistrationResult.DeviceRevoked -> {
                sessionStore.clear()
                _startupState.value = StartupUiState.Error("Perangkat ini telah dicabut aksesnya.")
            }
            DeviceRegistrationResult.DeviceReplaced -> {
                sessionStore.clear()
                _startupState.value = StartupUiState.Error("Perangkat ini telah digantikan oleh perangkat lain.")
            }
            DeviceRegistrationResult.PrimaryDeviceAlreadyExists -> {
                sessionStore.clear()
                _startupState.value = StartupUiState.Error("Usaha ini sudah terdaftar pada perangkat utama lain.")
            }
            is DeviceRegistrationResult.DatabaseError -> {
                _startupState.value = StartupUiState.Error(deviceReg.message)
            }
            else -> {
                _startupState.value = StartupUiState.Error("Gagal memverifikasi perangkat lokal.")
            }
        }
    }

    fun onBusinessNameChanged(value: String) {
        updateFormState { it.copy(businessName = value, businessNameError = null, submitErrorMessage = null) }
    }

    fun onBusinessAddressChanged(value: String) {
        updateFormState { it.copy(businessAddress = value, submitErrorMessage = null) }
    }

    fun onBusinessTimezoneChanged(value: String) {
        updateFormState { it.copy(businessTimezone = value, businessTimezoneError = null, submitErrorMessage = null) }
    }

    fun onOwnerNameChanged(value: String) {
        updateFormState { it.copy(ownerName = value, ownerNameError = null, submitErrorMessage = null) }
    }

    fun onOwnerPhoneChanged(value: String) {
        updateFormState { it.copy(ownerPhone = value, submitErrorMessage = null) }
    }

    fun onPinChanged(value: String) {
        updateFormState { form ->
            form.copy(
                pin = value,
                pinError = null,
                confirmPinError = if (form.confirmPin.isNotEmpty() && form.confirmPin == value) null else form.confirmPinError,
                submitErrorMessage = null
            )
        }
    }

    fun onConfirmPinChanged(value: String) {
        updateFormState { it.copy(confirmPin = value, confirmPinError = null, submitErrorMessage = null) }
    }

    fun submitSetup() {
        val currentState = _startupState.value
        val currentForm = when (currentState) {
            is StartupUiState.NeedsFullSetup -> currentState.form
            is StartupUiState.NeedsOwnerSetup -> currentState.form
            else -> return
        }
        if (submissionInFlight || currentForm.isSubmitting) return

        val isOwnerOnlyMode = currentState is StartupUiState.NeedsOwnerSetup
        val validatedForm = SetupFormValidator.validateFormLocally(currentForm, isOwnerOnlyMode)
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
                        CompleteOwnerSetupInput(pin = currentForm.pin, confirmPin = currentForm.confirmPin)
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
                updateFormState { it.copy(isSubmitting = false, submitErrorMessage = e.message ?: "Gagal menyimpan setup awal") }
            } finally {
                submissionInFlight = false
            }
        }
    }

    fun selectPinLoginUser(userId: String) {
        _startupState.update { state ->
            if (state !is StartupUiState.NeedsPinLogin || state.loginState.isVerifying) {
                state
            } else {
                val chosen = state.availableUsers.firstOrNull { it.id == userId } ?: return@update state
                state.copy(
                    owner = chosen,
                    loginState = state.loginState.copy(pin = "", errorType = null, errorMessageOverride = null)
                )
            }
        }
    }

    fun onLoginPinDigitPressed(digit: Char) {
        if (digit !in '0'..'9') return
        updateLoginState { login ->
            if (login.isVerifying || login.pin.length >= PinHasher.PIN_LENGTH) login
            else login.copy(pin = login.pin + digit, errorType = null, errorMessageOverride = null)
        }
    }

    fun onLoginPinBackspace() {
        updateLoginState { login ->
            if (login.isVerifying || login.pin.isEmpty()) login
            else login.copy(pin = login.pin.dropLast(1), errorType = null, errorMessageOverride = null)
        }
    }

    fun onLoginPinClear() {
        updateLoginState { login ->
            if (login.isVerifying) login
            else login.copy(pin = "", errorType = null, errorMessageOverride = null)
        }
    }

    fun onLoginPinChanged(rawPin: String) {
        updateLoginState { login ->
            if (login.isVerifying) login
            else login.copy(pin = rawPin.take(PinHasher.PIN_LENGTH), errorType = null, errorMessageOverride = null)
        }
    }

    fun submitPinLogin() {
        val currentState = _startupState.value as? StartupUiState.NeedsPinLogin ?: return
        val currentLogin = currentState.loginState
        if (loginVerifyingInFlight || currentLogin.isVerifying) return

        if (!SetupFormValidator.isValidSixDigitAsciiPin(currentLogin.pin)) {
            updateLoginState { it.copy(errorType = PinLoginErrorType.INVALID_PIN_FORMAT, errorMessageOverride = null) }
            return
        }

        val pinToVerify = currentLogin.pin
        loginVerifyingInFlight = true
        updateLoginState { it.copy(isVerifying = true, errorType = null, errorMessageOverride = null) }

        viewModelScope.launch {
            try {
                val devRepo = deviceRepository
                val sessRepo = userSessionRepository
                if (devRepo == null || sessRepo == null) {
                    handleLegacyPinLoginResult(onboardingRepository.verifyActiveOwnerPin(pinToVerify))
                } else {
                    performSessionAwarePinAuth(currentState, pinToVerify, devRepo, sessRepo)
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                updateLoginState {
                    it.copy(pin = "", isVerifying = false, errorType = PinLoginErrorType.DATABASE_ERROR, errorMessageOverride = e.message)
                }
            } finally {
                loginVerifyingInFlight = false
            }
        }
    }

    private suspend fun performSessionAwarePinAuth(
        loginUiState: StartupUiState.NeedsPinLogin,
        pin: String,
        devRepo: DeviceRepository,
        sessRepo: UserSessionRepository
    ) {
        val deviceResult = devRepo.ensureCurrentDeviceRegistered(
            businessId = loginUiState.business.id,
            deviceName = deviceNameProvider(),
            deviceType = deviceTypeProvider()
        )
        val device = when (deviceResult) {
            is DeviceRegistrationResult.Success -> deviceResult.device
            DeviceRegistrationResult.DeviceRevoked -> {
                updateLoginError(PinLoginErrorType.DEVICE_REVOKED)
                return
            }
            DeviceRegistrationResult.DeviceReplaced -> {
                updateLoginError(PinLoginErrorType.DEVICE_REPLACED)
                return
            }
            is DeviceRegistrationResult.DatabaseError -> {
                updateLoginError(PinLoginErrorType.DATABASE_ERROR, deviceResult.message)
                return
            }
            else -> {
                updateLoginError(PinLoginErrorType.DATABASE_ERROR)
                return
            }
        }

        val lockedId = loginUiState.lockedSessionId
        val targetUser = loginUiState.owner
        val existingLocked = if (lockedId != null) sessRepo.getSessionById(lockedId) else null

        val sessionResult = if (
            existingLocked != null &&
            existingLocked.userId == targetUser.id &&
            existingLocked.status == UserSessionStatus.LOCKED &&
            loginUiState.lockMode != PinLockMode.SWITCH_USER &&
            loginUiState.lockMode != PinLockMode.LOGGED_OUT &&
            loginUiState.lockMode != PinLockMode.SESSION_ERROR
        ) {
            sessRepo.resumeLockedSession(
                sessionId = existingLocked.id,
                businessId = loginUiState.business.id,
                deviceId = device.id,
                pin = pin
            )
        } else if (
            loginUiState.lockMode == PinLockMode.SWITCH_USER ||
            (existingLocked != null &&
                existingLocked.userId != targetUser.id &&
                loginUiState.lockMode != PinLockMode.LOGGED_OUT &&
                loginUiState.lockMode != PinLockMode.SESSION_ERROR)
        ) {
            sessRepo.switchUser(
                businessId = loginUiState.business.id,
                deviceId = device.id,
                targetUserId = targetUser.id,
                pin = pin
            )
        } else {
            sessRepo.authenticateAndStartSession(
                businessId = loginUiState.business.id,
                userId = targetUser.id,
                deviceId = device.id,
                pin = pin
            )
        }

        handleSessionAuthResult(loginUiState.business, sessionResult)
    }

    private suspend fun handleSessionAuthResult(business: Business, result: SessionActionResult) {
        when (result) {
            is SessionActionResult.Active -> {
                val settings = securitySettingsRepository?.getAutoLockSettings(business.id) ?: AutoLockSettings()
                enterReadyState(business, result.user, result.session, result.device, settings)
            }
            SessionActionResult.InvalidPinFormat -> updateLoginError(PinLoginErrorType.INVALID_PIN_FORMAT)
            SessionActionResult.InvalidCredentials -> updateLoginError(PinLoginErrorType.INVALID_CREDENTIALS)
            SessionActionResult.UserInactive -> updateLoginError(PinLoginErrorType.USER_INACTIVE)
            SessionActionResult.ReauthenticationUpgradeRequired -> updateLoginError(PinLoginErrorType.REAUTHENTICATION_UPGRADE_REQUIRED)
            SessionActionResult.UnrecognizedHashFormat -> updateLoginError(PinLoginErrorType.UNRECOGNIZED_HASH_FORMAT)
            SessionActionResult.DeviceNotActive -> updateLoginError(PinLoginErrorType.DEVICE_REVOKED)
            SessionActionResult.SessionAlreadyEnded -> {
                _startupState.update { state ->
                    if (state is StartupUiState.NeedsPinLogin) {
                        state.copy(
                            lockedSessionId = null,
                            lockMode = PinLockMode.LOGGED_OUT,
                            loginState = state.loginState.copy(
                                pin = "",
                                isVerifying = false,
                                errorType = PinLoginErrorType.SESSION_ENDED,
                                errorMessageOverride = null
                            )
                        )
                    } else {
                        state
                    }
                }
            }
            is SessionActionResult.DatabaseError -> updateLoginError(PinLoginErrorType.DATABASE_ERROR, result.message)
            else -> updateLoginError(PinLoginErrorType.DATABASE_ERROR)
        }
    }

    fun lockCurrentSession() {
        transitionFromReadyToPinScreen(PinLockMode.MANUAL_LOCK, isLogout = false)
    }

    fun initiateSwitchUser() {
        transitionFromReadyToPinScreen(PinLockMode.SWITCH_USER, isLogout = false)
    }

    fun logoutCurrentSession() {
        transitionFromReadyToPinScreen(PinLockMode.LOGGED_OUT, isLogout = true)
    }

    private fun transitionFromReadyToPinScreen(lockMode: PinLockMode, isLogout: Boolean) {
        val readyState = _startupState.value as? StartupUiState.Ready ?: return
        if (sessionActionInFlight) return
        sessionActionInFlight = true
        idleTimerScheduler?.cancel()
        appLockCoordinator?.onSessionCleared()
        sessionStore.clear()

        viewModelScope.launch {
            sessionTransitionMutex.withLock {
                try {
                    if (_startupState.value !is StartupUiState.Ready) return@withLock
                    val sessRepo = userSessionRepository
                    var lockedSessionId: String? = null
                    var resolvedLockMode = lockMode
                    var transitionError: Pair<PinLoginErrorType, String?>? = null
                    val currentDbSession = readyState.currentSession

                    if (sessRepo != null) {
                        if (isLogout) {
                            var lookupFailure: String? = null
                            val targetSession = currentDbSession ?: readyState.currentDevice?.let { dev ->
                                try {
                                    sessRepo.getActiveSessionOnDevice(readyState.business.id, dev.id)
                                } catch (e: CancellationException) {
                                    throw e
                                } catch (e: Exception) {
                                    lookupFailure = e.message ?: "Gagal membaca sesi aktif dari database lokal"
                                    null
                                }
                            }
                            if (lookupFailure != null) {
                                resolvedLockMode = PinLockMode.SESSION_ERROR
                                transitionError = PinLoginErrorType.DATABASE_ERROR to lookupFailure
                            } else if (targetSession != null) {
                                val res = try {
                                    sessRepo.logoutSession(targetSession.id, readyState.business.id)
                                } catch (e: CancellationException) {
                                    throw e
                                } catch (e: Exception) {
                                    SessionActionResult.DatabaseError(
                                        message = e.message ?: "Gagal mengakhiri sesi di database lokal",
                                        cause = e
                                    )
                                }
                                when (res) {
                                    is SessionActionResult.Ended -> {
                                        resolvedLockMode = PinLockMode.LOGGED_OUT
                                    }
                                    is SessionActionResult.DatabaseError -> {
                                        resolvedLockMode = PinLockMode.SESSION_ERROR
                                        transitionError = PinLoginErrorType.DATABASE_ERROR to res.message
                                    }
                                    else -> {
                                        resolvedLockMode = PinLockMode.SESSION_ERROR
                                        transitionError = PinLoginErrorType.DATABASE_ERROR to
                                            "Gagal mengonfirmasi pengakhiran sesi pada database lokal."
                                    }
                                }
                            }
                        } else {
                            val res = try {
                                if (currentDbSession != null) {
                                    sessRepo.lockSession(currentDbSession.id, readyState.business.id)
                                } else if (readyState.currentDevice != null) {
                                    sessRepo.lockActiveSessionOnDevice(
                                        readyState.business.id,
                                        readyState.currentDevice.id
                                    )
                                } else {
                                    null
                                }
                            } catch (e: CancellationException) {
                                throw e
                            } catch (e: Exception) {
                                SessionActionResult.DatabaseError(
                                    message = e.message ?: "Gagal mengunci sesi di database lokal",
                                    cause = e
                                )
                            }

                            when (res) {
                                is SessionActionResult.Locked -> {
                                    if (lockMode != PinLockMode.SWITCH_USER) {
                                        lockedSessionId = res.session.id
                                    }
                                }
                                SessionActionResult.SessionAlreadyEnded -> {
                                    resolvedLockMode = PinLockMode.LOGGED_OUT
                                    transitionError = PinLoginErrorType.SESSION_ENDED to null
                                }
                                is SessionActionResult.DatabaseError -> {
                                    resolvedLockMode = PinLockMode.SESSION_ERROR
                                    transitionError = PinLoginErrorType.DATABASE_ERROR to res.message
                                }
                                null -> Unit
                                else -> {
                                    resolvedLockMode = PinLockMode.SESSION_ERROR
                                    transitionError = PinLoginErrorType.DATABASE_ERROR to
                                        "Status penguncian sesi pada database lokal tidak dapat dipastikan."
                                }
                            }
                        }
                    }

                    val activeUsers = if (sessRepo != null) {
                        try {
                            sessRepo.getActiveUsersForBusiness(readyState.business.id)
                                .takeIf { it.isNotEmpty() }
                                ?: listOf(readyState.activeUser)
                        } catch (e: CancellationException) {
                            throw e
                        } catch (_: Exception) {
                            listOf(readyState.activeUser)
                        }
                    } else {
                        listOf(readyState.activeUser)
                    }

                    val defaultSelectedUser = if (resolvedLockMode == PinLockMode.SWITCH_USER) {
                        activeUsers.firstOrNull { it.id != readyState.activeUser.id } ?: readyState.activeUser
                    } else {
                        activeUsers.firstOrNull { it.id == readyState.activeUser.id } ?: activeUsers.first()
                    }

                    _startupState.value = StartupUiState.NeedsPinLogin(
                        business = readyState.business,
                        owner = defaultSelectedUser,
                        availableUsers = activeUsers,
                        lockMode = resolvedLockMode,
                        lockedSessionId = lockedSessionId,
                        loginState = PinLoginFormState(
                            errorType = transitionError?.first,
                            errorMessageOverride = transitionError?.second
                        )
                    )
                } finally {
                    sessionActionInFlight = false
                }
            }
        }
    }

    private suspend fun handleAutoLockTrigger(reason: AutoLockTriggerReason) {
        if (_startupState.value !is StartupUiState.Ready) return
        sessionTransitionMutex.withLock {
            val currentReady = _startupState.value as? StartupUiState.Ready ?: return
            idleTimerScheduler?.cancel()
            appLockCoordinator?.onSessionCleared()
            sessionStore.clear()

            val sessRepo = userSessionRepository
            var lockedSessionId: String? = null
            var resolvedLockMode = when (reason) {
                AutoLockTriggerReason.IDLE_TIMEOUT -> PinLockMode.IDLE_TIMEOUT
                AutoLockTriggerReason.BACKGROUND_TIMEOUT -> PinLockMode.BACKGROUND_TIMEOUT
            }
            var transitionError: Pair<PinLoginErrorType, String?>? = null

            if (sessRepo != null) {
                val res = try {
                    currentReady.currentSession?.let { sess ->
                        sessRepo.lockSession(sess.id, currentReady.business.id)
                    } ?: currentReady.currentDevice?.let { dev ->
                        sessRepo.lockActiveSessionOnDevice(currentReady.business.id, dev.id)
                    }
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    SessionActionResult.DatabaseError(
                        message = e.message ?: "Gagal mengunci sesi otomatis di database lokal",
                        cause = e
                    )
                }

                when (res) {
                    is SessionActionResult.Locked -> {
                        lockedSessionId = res.session.id
                    }
                    SessionActionResult.SessionAlreadyEnded -> {
                        resolvedLockMode = PinLockMode.LOGGED_OUT
                        transitionError = PinLoginErrorType.SESSION_ENDED to null
                    }
                    is SessionActionResult.DatabaseError -> {
                        resolvedLockMode = PinLockMode.SESSION_ERROR
                        transitionError = PinLoginErrorType.DATABASE_ERROR to res.message
                    }
                    null -> Unit
                    else -> {
                        resolvedLockMode = PinLockMode.SESSION_ERROR
                        transitionError = PinLoginErrorType.DATABASE_ERROR to
                            "Status penguncian sesi otomatis tidak dapat dipastikan."
                    }
                }
            }

            val activeUsers = if (sessRepo != null) {
                try {
                    sessRepo.getActiveUsersForBusiness(currentReady.business.id)
                        .takeIf { it.isNotEmpty() }
                        ?: listOf(currentReady.activeUser)
                } catch (e: CancellationException) {
                    throw e
                } catch (_: Exception) {
                    listOf(currentReady.activeUser)
                }
            } else {
                listOf(currentReady.activeUser)
            }

            _startupState.value = StartupUiState.NeedsPinLogin(
                business = currentReady.business,
                owner = currentReady.activeUser,
                availableUsers = activeUsers,
                lockMode = resolvedLockMode,
                lockedSessionId = lockedSessionId,
                loginState = PinLoginFormState(
                    errorType = transitionError?.first,
                    errorMessageOverride = transitionError?.second
                )
            )
        }
    }

    fun onUserInteraction() {
        val readyState = _startupState.value as? StartupUiState.Ready ?: return
        appLockCoordinator?.onUserActivity()
        scheduleNextIdleEvaluation()

        val session = readyState.currentSession ?: return
        val sessRepo = userSessionRepository ?: return
        val now = activityThrottleClockMillis()
        if (now - lastDbActivityTouchMillis >= ACTIVITY_TOUCH_THROTTLE_MS) {
            lastDbActivityTouchMillis = now
            viewModelScope.launch {
                sessRepo.recordUserActivity(session.id, readyState.business.id)
            }
        }
    }

    fun checkIdleTimeoutNow() {
        appLockCoordinator?.evaluateIdleTimeout()
    }

    fun updateIdleAutoLockOption(option: AutoLockDurationOption) {
        updateAutoLockSetting { repo, businessId -> repo.updateIdleAutoLock(businessId, option) }
    }

    fun updateBackgroundAutoLockOption(option: AutoLockDurationOption) {
        updateAutoLockSetting { repo, businessId -> repo.updateBackgroundAutoLock(businessId, option) }
    }

    private fun updateAutoLockSetting(
        block: suspend (SecuritySettingsRepository, String) -> AutoLockSettingsResult
    ) {
        if (_startupState.value !is StartupUiState.Ready) return
        val settingsRepo = securitySettingsRepository ?: return
        viewModelScope.launch {
            autoLockSettingsUpdateMutex.withLock {
                val readyState = _startupState.value as? StartupUiState.Ready ?: return@withLock
                when (val result = block(settingsRepo, readyState.business.id)) {
                    is AutoLockSettingsResult.Success -> {
                        appLockCoordinator?.updateSettings(result.settings)
                        _startupState.update { current ->
                            if (current is StartupUiState.Ready) {
                                current.copy(autoLockSettings = result.settings, settingsFeedbackMessage = null)
                            } else {
                                current
                            }
                        }
                        scheduleNextIdleEvaluation()
                    }
                    AutoLockSettingsResult.ActorNotActiveOwner -> {
                        setReadyFeedback("Hanya akun OWNER aktif yang dapat mengubah pengaturan auto-lock.")
                    }
                    AutoLockSettingsResult.UnauthenticatedSession,
                    AutoLockSettingsResult.InvalidSession -> {
                        lockCurrentSession()
                    }
                    is AutoLockSettingsResult.StorageError -> {
                        setReadyFeedback(result.message)
                    }
                    else -> {
                        setReadyFeedback("Pengaturan auto-lock tidak dapat diperbarui.")
                    }
                }
            }
        }
    }

    private fun setReadyFeedback(message: String) {
        _startupState.update { current ->
            if (current is StartupUiState.Ready) current.copy(settingsFeedbackMessage = message) else current
        }
    }

    fun onForceNewPinChanged(rawPin: String) {
        _startupState.update { state ->
            if (state !is StartupUiState.MustChangePin || state.form.isSubmitting) {
                state
            } else {
                state.copy(
                    form = state.form.copy(
                        newPin = rawPin.take(PinHasher.PIN_LENGTH),
                        errorType = null,
                        errorMessageOverride = null
                    )
                )
            }
        }
    }

    fun onForceConfirmPinChanged(rawConfirmPin: String) {
        _startupState.update { state ->
            if (state !is StartupUiState.MustChangePin || state.form.isSubmitting) {
                state
            } else {
                state.copy(
                    form = state.form.copy(
                        confirmPin = rawConfirmPin.take(PinHasher.PIN_LENGTH),
                        errorType = null,
                        errorMessageOverride = null
                    )
                )
            }
        }
    }

    fun submitForcePinChange() {
        val currentState = _startupState.value as? StartupUiState.MustChangePin ?: return
        val currentForm = currentState.form
        if (forcePinSubmittingInFlight || currentForm.isSubmitting) return

        if (!SetupFormValidator.isValidSixDigitAsciiPin(currentForm.newPin)) {
            updateForcePinForm {
                it.copy(
                    errorType = ForcePinChangeErrorType.INVALID_PIN_FORMAT,
                    errorMessageOverride = null
                )
            }
            return
        }
        if (currentForm.newPin != currentForm.confirmPin) {
            updateForcePinForm {
                it.copy(
                    errorType = ForcePinChangeErrorType.CONFIRM_PIN_MISMATCH,
                    errorMessageOverride = null
                )
            }
            return
        }

        val repo = userRepository
        if (repo == null) {
            updateForcePinForm {
                it.copy(
                    errorType = ForcePinChangeErrorType.DATABASE_ERROR,
                    errorMessageOverride = "Layanan pengguna lokal tidak tersedia."
                )
            }
            return
        }

        forcePinSubmittingInFlight = true
        updateForcePinForm {
            it.copy(
                isSubmitting = true,
                errorType = null,
                errorMessageOverride = null
            )
        }

        viewModelScope.launch {
            try {
                when (
                    val result = repo.changeTemporaryPinOnFirstLogin(
                        newPin = currentForm.newPin,
                        confirmPin = currentForm.confirmPin
                    )
                ) {
                    is FirstLoginPinChangeResult.Success -> {
                        if (result.user.mustChangePin) {
                            updateForcePinForm {
                                it.copy(
                                    isSubmitting = false,
                                    errorType = ForcePinChangeErrorType.DATABASE_ERROR,
                                    errorMessageOverride = null
                                )
                            }
                        } else {
                            enterReadyState(
                                business = currentState.business,
                                user = result.user,
                                session = currentState.currentSession,
                                device = currentState.currentDevice,
                                settings = currentState.autoLockSettings
                            )
                        }
                    }
                    FirstLoginPinChangeResult.InvalidPinFormat -> {
                        updateForcePinForm {
                            it.copy(
                                isSubmitting = false,
                                errorType = ForcePinChangeErrorType.INVALID_PIN_FORMAT,
                                errorMessageOverride = null
                            )
                        }
                    }
                    FirstLoginPinChangeResult.ConfirmPinMismatch -> {
                        updateForcePinForm {
                            it.copy(
                                isSubmitting = false,
                                errorType = ForcePinChangeErrorType.CONFIRM_PIN_MISMATCH,
                                errorMessageOverride = null
                            )
                        }
                    }
                    FirstLoginPinChangeResult.SameAsTemporaryPin -> {
                        updateForcePinForm {
                            it.copy(
                                isSubmitting = false,
                                errorType = ForcePinChangeErrorType.SAME_AS_TEMPORARY_PIN,
                                errorMessageOverride = null
                            )
                        }
                    }
                    FirstLoginPinChangeResult.MustChangePinNotRequired -> {
                        val refreshedUser = (repo.getUserById(currentState.user.id) as? com.nizamkhadijah.laundrymanagement.domain.model.UserResult.Success)?.data
                        if (refreshedUser != null && !refreshedUser.mustChangePin) {
                            enterReadyState(
                                business = currentState.business,
                                user = refreshedUser,
                                session = currentState.currentSession,
                                device = currentState.currentDevice,
                                settings = currentState.autoLockSettings
                            )
                        } else {
                            updateForcePinForm {
                                it.copy(
                                    isSubmitting = false,
                                    errorType = ForcePinChangeErrorType.DATABASE_ERROR,
                                    errorMessageOverride = null
                                )
                            }
                        }
                    }
                    FirstLoginPinChangeResult.UnauthenticatedSession,
                    FirstLoginPinChangeResult.InvalidSession -> {
                        sessionStore.clear()
                        refreshStartupStatus()
                    }
                    FirstLoginPinChangeResult.UserInactive -> {
                        sessionStore.clear()
                        refreshStartupStatus()
                    }
                    FirstLoginPinChangeResult.UserNotFound -> {
                        sessionStore.clear()
                        refreshStartupStatus()
                    }
                    is FirstLoginPinChangeResult.DatabaseError -> {
                        updateForcePinForm {
                            it.copy(
                                isSubmitting = false,
                                errorType = ForcePinChangeErrorType.DATABASE_ERROR,
                                errorMessageOverride = result.message
                            )
                        }
                    }
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                updateForcePinForm {
                    it.copy(
                        isSubmitting = false,
                        errorType = ForcePinChangeErrorType.DATABASE_ERROR,
                        errorMessageOverride = e.message
                    )
                }
            } finally {
                forcePinSubmittingInFlight = false
            }
        }
    }

    fun logoutFromForcePinChange() {
        val currentState = _startupState.value as? StartupUiState.MustChangePin ?: return
        if (sessionActionInFlight || currentState.form.isSubmitting) return
        sessionActionInFlight = true
        idleTimerScheduler?.cancel()
        appLockCoordinator?.onSessionCleared()
        sessionStore.clear()

        viewModelScope.launch {
            sessionTransitionMutex.withLock {
                try {
                    val sessRepo = userSessionRepository
                    val targetSession = currentState.currentSession
                    if (sessRepo != null && targetSession != null) {
                        try {
                            sessRepo.logoutSession(targetSession.id, currentState.business.id)
                        } catch (e: CancellationException) {
                            throw e
                        } catch (_: Exception) {
                            // Fail-closed: memory session already cleared; reload startup login state
                        }
                    }
                    val activeUsers = if (sessRepo != null) {
                        try {
                            sessRepo.getActiveUsersForBusiness(currentState.business.id)
                                .takeIf { it.isNotEmpty() }
                                ?: listOf(currentState.user)
                        } catch (e: CancellationException) {
                            throw e
                        } catch (_: Exception) {
                            listOf(currentState.user)
                        }
                    } else {
                        listOf(currentState.user)
                    }
                    _startupState.value = StartupUiState.NeedsPinLogin(
                        business = currentState.business,
                        owner = activeUsers.firstOrNull { it.id == currentState.user.id } ?: activeUsers.first(),
                        availableUsers = activeUsers,
                        lockMode = PinLockMode.LOGGED_OUT,
                        lockedSessionId = null
                    )
                } finally {
                    sessionActionInFlight = false
                }
            }
        }
    }

    private fun updateForcePinForm(transform: (ForcePinChangeFormState) -> ForcePinChangeFormState) {
        _startupState.update { state ->
            if (state is StartupUiState.MustChangePin) {
                state.copy(form = transform(state.form))
            } else {
                state
            }
        }
    }

    private fun enterReadyState(
        business: Business,
        user: User,
        session: UserSession?,
        device: RegisteredDevice?,
        settings: AutoLockSettings
    ) {
        if (user.mustChangePin) {
            idleTimerScheduler?.cancel()
            appLockCoordinator?.onSessionCleared()
            _startupState.value = StartupUiState.MustChangePin(
                business = business,
                user = user,
                currentSession = session,
                currentDevice = device,
                autoLockSettings = settings
            )
            return
        }
        appLockCoordinator?.updateSettings(settings)
        appLockCoordinator?.onSessionActivated()
        _startupState.value = StartupUiState.Ready(
            business = business,
            owner = user,
            currentSession = session,
            currentDevice = device,
            autoLockSettings = settings
        )
        scheduleNextIdleEvaluation()
    }

    private fun scheduleNextIdleEvaluation() {
        val scheduler = idleTimerScheduler ?: return
        val coordinator = appLockCoordinator ?: return
        if (_startupState.value !is StartupUiState.Ready) {
            scheduler.cancel()
            return
        }
        val remaining = coordinator.remainingIdleMillis()
        if (remaining == null) {
            scheduler.cancel()
            return
        }
        scheduler.schedule(remaining) {
            coordinator.evaluateIdleTimeout()
        }
    }

    private suspend fun handleLegacyPinLoginResult(result: OwnerPinAuthResult) {
        when (result) {
            is OwnerPinAuthResult.Verified -> {
                sessionStore.markAuthenticated(businessId = result.business.id, ownerId = result.owner.id)
                _startupState.value = StartupUiState.Ready(business = result.business, owner = result.owner)
            }
            OwnerPinAuthResult.InvalidPinFormat -> updateLoginError(PinLoginErrorType.INVALID_PIN_FORMAT)
            OwnerPinAuthResult.InvalidCredentials -> updateLoginError(PinLoginErrorType.INVALID_CREDENTIALS)
            OwnerPinAuthResult.UserInactive -> updateLoginError(PinLoginErrorType.USER_INACTIVE)
            OwnerPinAuthResult.ReauthenticationUpgradeRequired -> updateLoginError(PinLoginErrorType.REAUTHENTICATION_UPGRADE_REQUIRED)
            OwnerPinAuthResult.UnrecognizedHashFormat -> updateLoginError(PinLoginErrorType.UNRECOGNIZED_HASH_FORMAT)
            OwnerPinAuthResult.PrimaryBusinessNotFound,
            OwnerPinAuthResult.ActiveOwnerNotFound -> {
                sessionStore.clear()
                refreshStartupStatus()
            }
            is OwnerPinAuthResult.DatabaseError -> updateLoginError(PinLoginErrorType.DATABASE_ERROR, result.message)
        }
    }

    private suspend fun handleSetupResult(result: InitialSetupResult) {
        when (result) {
            is InitialSetupResult.Success -> {
                val devRepo = deviceRepository
                val sessRepo = userSessionRepository
                if (devRepo != null && sessRepo != null) {
                    val devReg = devRepo.ensureCurrentDeviceRegistered(
                        businessId = result.outcome.business.id,
                        deviceName = deviceNameProvider(),
                        deviceType = deviceTypeProvider()
                    )
                    if (devReg is DeviceRegistrationResult.Success) {
                        val sessRes = sessRepo.startSessionAfterSetup(
                            businessId = result.outcome.business.id,
                            userId = result.outcome.owner.id,
                            deviceId = devReg.device.id
                        )
                        if (sessRes is SessionActionResult.Active) {
                            val settings = securitySettingsRepository?.getAutoLockSettings(result.outcome.business.id) ?: AutoLockSettings()
                            enterReadyState(result.outcome.business, sessRes.user, sessRes.session, sessRes.device, settings)
                            return
                        }
                    }
                }
                sessionStore.markAuthenticated(businessId = result.outcome.business.id, ownerId = result.outcome.owner.id)
                _startupState.value = StartupUiState.Ready(business = result.outcome.business, owner = result.outcome.owner)
            }
            is InitialSetupResult.ValidationError -> {
                updateFormState { form ->
                    when (result.field) {
                        SetupValidationField.BUSINESS_NAME -> form.copy(isSubmitting = false, businessNameError = SetupFieldError.BUSINESS_NAME_REQUIRED)
                        SetupValidationField.BUSINESS_TIMEZONE -> form.copy(isSubmitting = false, businessTimezoneError = SetupFieldError.BUSINESS_TIMEZONE_INVALID)
                        SetupValidationField.OWNER_NAME -> form.copy(isSubmitting = false, ownerNameError = SetupFieldError.OWNER_NAME_REQUIRED)
                        SetupValidationField.PIN -> form.copy(isSubmitting = false, pinError = SetupFieldError.PIN_INVALID_FORMAT)
                        SetupValidationField.CONFIRM_PIN -> form.copy(isSubmitting = false, confirmPinError = SetupFieldError.CONFIRM_PIN_MISMATCH)
                    }
                }
            }
            InitialSetupResult.BusinessAlreadyExists,
            InitialSetupResult.OwnerAlreadyExists,
            InitialSetupResult.PrimaryBusinessNotFound -> refreshStartupStatus()
            is InitialSetupResult.DatabaseError -> {
                updateFormState { it.copy(isSubmitting = false, submitErrorMessage = result.message) }
            }
        }
    }

    private fun updateLoginError(errorType: PinLoginErrorType, messageOverride: String? = null) {
        updateLoginState {
            it.copy(pin = "", isVerifying = false, errorType = errorType, errorMessageOverride = messageOverride)
        }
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
            if (state is StartupUiState.NeedsPinLogin) state.copy(loginState = transform(state.loginState)) else state
        }
    }

    class Factory(
        private val onboardingRepositoryProvider: () -> OnboardingRepository,
        private val sessionStoreProvider: () -> ProcessAuthSessionStore,
        private val deviceRepositoryProvider: () -> DeviceRepository? = { null },
        private val userSessionRepositoryProvider: () -> UserSessionRepository? = { null },
        private val securitySettingsRepositoryProvider: () -> SecuritySettingsRepository? = { null },
        private val appLockCoordinatorProvider: () -> AppLockCoordinator? = { null },
        private val idleTimerSchedulerProvider: () -> IdleTimerScheduler? = { null },
        private val deviceTypeProvider: () -> DeviceType = { DeviceType.PHONE },
        private val userRepositoryProvider: () -> UserRepository? = { null },
        private val pendingRestoreJournalProvider: () -> RestoreActivationJournal? = { null },
        private val postDatabaseOpenHealthCheck: (suspend () -> StartupHealthCheckResult)? = null,
        private val markRestoreRollbackOnStartupDbError: ((String) -> Unit)? = null,
        private val cancelScheduledRestoreProvider: (suspend () -> Boolean)? = null,
        private val postRestoreOutcomeRefreshedHook: (() -> Unit)? = null,
        private val pendingRestoreJournalResultProvider: () -> RestoreJournalReadResult = {
            pendingRestoreJournalProvider()?.let { RestoreJournalReadResult.Valid(it) }
                ?: RestoreJournalReadResult.Absent
        }
    ) : ViewModelProvider.Factory {
        @Suppress("UNCHECKED_CAST")
        override fun <T : ViewModel> create(modelClass: Class<T>): T {
            if (modelClass.isAssignableFrom(OnboardingViewModel::class.java)) {
                return OnboardingViewModel(
                    onboardingRepository = onboardingRepositoryProvider(),
                    sessionStore = sessionStoreProvider(),
                    deviceRepository = deviceRepositoryProvider(),
                    userSessionRepository = userSessionRepositoryProvider(),
                    securitySettingsRepository = securitySettingsRepositoryProvider(),
                    appLockCoordinator = appLockCoordinatorProvider(),
                    idleTimerScheduler = idleTimerSchedulerProvider(),
                    deviceTypeProvider = deviceTypeProvider,
                    userRepository = userRepositoryProvider(),
                    pendingRestoreJournalProvider = pendingRestoreJournalProvider,
                    postDatabaseOpenHealthCheck = postDatabaseOpenHealthCheck,
                    markRestoreRollbackOnStartupDbError = markRestoreRollbackOnStartupDbError,
                    cancelScheduledRestoreProvider = cancelScheduledRestoreProvider,
                    postRestoreOutcomeRefreshedHook = postRestoreOutcomeRefreshedHook,
                    pendingRestoreJournalResultProvider = pendingRestoreJournalResultProvider
                ) as T
            }
            throw IllegalArgumentException("Unknown ViewModel class: ${modelClass.name}")
        }
    }

    companion object {
        private const val ACTIVITY_TOUCH_THROTTLE_MS = 15_000L

        internal fun defaultDeviceDisplayName(): String {
            val manufacturer = Build.MANUFACTURER.orEmpty().trim()
            val model = Build.MODEL.orEmpty().trim()
            val combined = listOf(manufacturer, model).filter { it.isNotEmpty() }.joinToString(" ")
            return combined.ifEmpty { "Perangkat Android" }
        }
    }
}
