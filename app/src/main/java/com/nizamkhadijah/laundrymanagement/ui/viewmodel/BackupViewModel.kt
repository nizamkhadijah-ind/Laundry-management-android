package com.nizamkhadijah.laundrymanagement.ui.viewmodel

import android.net.Uri
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.nizamkhadijah.laundrymanagement.data.local.database.DatabaseMaintenanceState
import com.nizamkhadijah.laundrymanagement.data.local.database.DatabaseOperationCoordinator
import com.nizamkhadijah.laundrymanagement.domain.backup.BackupExecutionResult
import com.nizamkhadijah.laundrymanagement.domain.backup.BackupJobRecord
import com.nizamkhadijah.laundrymanagement.domain.backup.BackupKdfBenchmark
import com.nizamkhadijah.laundrymanagement.domain.backup.BackupKdfParameters
import com.nizamkhadijah.laundrymanagement.domain.backup.BackupProgress
import com.nizamkhadijah.laundrymanagement.domain.backup.BackupStage
import com.nizamkhadijah.laundrymanagement.domain.backup.EncryptedBackupArchiveCodec
import com.nizamkhadijah.laundrymanagement.domain.backup.FullBackupRepository
import com.nizamkhadijah.laundrymanagement.domain.backup.KdfCalibrationReport
import com.nizamkhadijah.laundrymanagement.domain.backup.PostStartupRestoreOutcome
import com.nizamkhadijah.laundrymanagement.domain.backup.RestoreConfirmationResult
import com.nizamkhadijah.laundrymanagement.domain.backup.RestorePreparationResult
import com.nizamkhadijah.laundrymanagement.domain.backup.RestoreProgress
import com.nizamkhadijah.laundrymanagement.domain.backup.RestoreRepository
import com.nizamkhadijah.laundrymanagement.domain.backup.RestoreStage
import com.nizamkhadijah.laundrymanagement.domain.backup.RestoreSummaryPreview
import com.nizamkhadijah.laundrymanagement.domain.backup.SafVerificationStatus
import com.nizamkhadijah.laundrymanagement.domain.model.User
import com.nizamkhadijah.laundrymanagement.domain.model.UserRole
import com.nizamkhadijah.laundrymanagement.domain.model.UserStatus
import java.text.SimpleDateFormat
import java.util.Arrays
import java.util.Date
import java.util.Locale
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

data class BackupSuccessFeedback(
    val archiveSizeBytes: Long,
    val attachmentCount: Int,
    val completedAtUtcMillis: Long,
    val safVerificationStatus: SafVerificationStatus = SafVerificationStatus.VERIFIED_RE_READ,
    val safVerificationDetail: String? = null
)

data class RestoreUiState(
    val passwordInput: String = "",
    val isPreparing: Boolean = false,
    val isConfirming: Boolean = false,
    val progress: RestoreProgress = RestoreProgress(),
    val preparedSummary: RestoreSummaryPreview? = null,
    val hasPendingActivation: Boolean = false,
    val postStartupOutcome: PostStartupRestoreOutcome? = null,
    val validationError: String? = null,
    val feedbackError: String? = null,
    val wasSafPickerCancelled: Boolean = false
) {
    val isBusy: Boolean
        get() = isPreparing || isConfirming || progress.isInProgress
}

data class BackupUiState(
    val isOpen: Boolean = false,
    val passwordInput: String = "",
    val confirmPasswordInput: String = "",
    val isRunning: Boolean = false,
    val progress: BackupProgress = BackupProgress(),
    val maintenanceState: DatabaseMaintenanceState = DatabaseMaintenanceState(),
    val lastJobRecord: BackupJobRecord? = null,
    val lastCompletedAtUtcMillis: Long? = null,
    val validationError: String? = null,
    val feedbackSuccess: BackupSuccessFeedback? = null,
    val feedbackError: String? = null,
    val wasSafPickerCancelled: Boolean = false,
    val isKdfBenchmarkRunning: Boolean = false,
    val kdfBenchmarkReport: KdfCalibrationReport? = null,
    val kdfBenchmarkError: String? = null,
    val activeKdfIterations: Int = BackupKdfParameters.DEFAULT_PBKDF2_ITERATIONS,
    val restoreState: RestoreUiState = RestoreUiState()
) {
    val isAnyTransferBusy: Boolean
        get() = isRunning || restoreState.isBusy || restoreState.hasPendingActivation
}

class BackupViewModel(
    private val fullBackupRepositoryProvider: () -> FullBackupRepository?,
    private val databaseOperationCoordinatorProvider: () -> DatabaseOperationCoordinator? = { null },
    private val kdfBenchmarkRunner: () -> KdfCalibrationReport = { BackupKdfBenchmark.calibrate() },
    private val benchmarkDispatcher: CoroutineDispatcher = Dispatchers.Default,
    private val restoreRepositoryProvider: () -> RestoreRepository? = { null }
) : ViewModel() {

    private val _uiState = MutableStateFlow(BackupUiState())
    val uiState: StateFlow<BackupUiState> = _uiState.asStateFlow()

    private var activeBackupJob: Job? = null
    private var activeBenchmarkJob: Job? = null
    private var activeRestoreJob: Job? = null

    init {
        fullBackupRepositoryProvider()?.let { repo ->
            viewModelScope.launch {
                repo.progress.collect { progress ->
                    _uiState.update { current ->
                        current.copy(progress = progress)
                    }
                }
            }
            viewModelScope.launch {
                repo.lastJobRecord.collect { record ->
                    _uiState.update { current ->
                        current.copy(lastJobRecord = record)
                    }
                }
            }
            viewModelScope.launch {
                repo.lastCompletedAtUtcMillis.collect { completedAt ->
                    _uiState.update { current ->
                        current.copy(lastCompletedAtUtcMillis = completedAt)
                    }
                }
            }
        }
        databaseOperationCoordinatorProvider()?.let { coordinator ->
            viewModelScope.launch {
                coordinator.maintenanceState.collect { maintenance ->
                    _uiState.update { current ->
                        current.copy(maintenanceState = maintenance)
                    }
                }
            }
        }
        restoreRepositoryProvider()?.let { restoreRepo ->
            viewModelScope.launch {
                restoreRepo.progress.collect { restoreProgress ->
                    _uiState.update { current ->
                        current.copy(restoreState = current.restoreState.copy(progress = restoreProgress))
                    }
                }
            }
            viewModelScope.launch {
                restoreRepo.preparedSummary.collect { summary ->
                    _uiState.update { current ->
                        current.copy(restoreState = current.restoreState.copy(preparedSummary = summary))
                    }
                }
            }
            viewModelScope.launch {
                restoreRepo.hasPendingActivation.collect { pending ->
                    _uiState.update { current ->
                        current.copy(restoreState = current.restoreState.copy(hasPendingActivation = pending))
                    }
                }
            }
            viewModelScope.launch {
                restoreRepo.postStartupOutcome.collect { outcome ->
                    _uiState.update { current ->
                        current.copy(restoreState = current.restoreState.copy(postStartupOutcome = outcome))
                    }
                }
            }
        }
    }

    fun openScreen(activeUser: User?) {
        val isActiveOwner = activeUser?.role == UserRole.OWNER && activeUser.status == UserStatus.ACTIVE
        if (!isActiveOwner) return
        restoreRepositoryProvider()?.refreshStateFromWorkspace()
        _uiState.update {
            it.copy(
                isOpen = true,
                validationError = null,
                wasSafPickerCancelled = false,
                restoreState = it.restoreState.copy(
                    validationError = null,
                    wasSafPickerCancelled = false
                )
            )
        }
    }

    fun closeScreen() {
        val state = _uiState.value
        if (state.isRunning || state.restoreState.isBusy) return
        viewModelScope.launch {
            if (_uiState.value.restoreState.preparedSummary != null) {
                restoreRepositoryProvider()?.cancelPreparedRestore()
            }
        }
        _uiState.update {
            it.copy(
                isOpen = false,
                passwordInput = "",
                confirmPasswordInput = "",
                validationError = null,
                wasSafPickerCancelled = false,
                restoreState = it.restoreState.copy(
                    passwordInput = "",
                    validationError = null,
                    feedbackError = null,
                    wasSafPickerCancelled = false
                )
            )
        }
    }

    fun onPasswordChanged(value: String) {
        _uiState.update {
            it.copy(
                passwordInput = value,
                validationError = null,
                wasSafPickerCancelled = false
            )
        }
    }

    fun onConfirmPasswordChanged(value: String) {
        _uiState.update {
            it.copy(
                confirmPasswordInput = value,
                validationError = null,
                wasSafPickerCancelled = false
            )
        }
    }

    fun dismissFeedback() {
        _uiState.update {
            it.copy(
                feedbackSuccess = null,
                feedbackError = null,
                validationError = null,
                wasSafPickerCancelled = false
            )
        }
    }

    /**
     * Validates active Owner permission & password inputs BEFORE opening the Android SAF document picker.
     * Never writes password anywhere outside in-memory UI state.
     */
    fun validateReadyForSafPicker(activeUser: User?): Boolean {
        val current = _uiState.value
        if (current.isAnyTransferBusy) return false

        val isActiveOwner = activeUser?.role == UserRole.OWNER && activeUser.status == UserStatus.ACTIVE
        if (!isActiveOwner) {
            _uiState.update {
                it.copy(
                    validationError = "Fitur backup penuh hanya tersedia untuk akun Pemilik (Owner) aktif.",
                    feedbackSuccess = null,
                    feedbackError = null,
                    wasSafPickerCancelled = false
                )
            }
            return false
        }

        val pwd = current.passwordInput
        if (pwd.length < EncryptedBackupArchiveCodec.MIN_PASSWORD_LENGTH || pwd.isBlank()) {
            _uiState.update {
                it.copy(
                    validationError = "Kata sandi backup minimal harus 8 karakter dan tidak boleh hanya spasi.",
                    feedbackSuccess = null,
                    feedbackError = null,
                    wasSafPickerCancelled = false
                )
            }
            return false
        }
        if (pwd != current.confirmPasswordInput) {
            _uiState.update {
                it.copy(
                    validationError = "Konfirmasi kata sandi tidak cocok.",
                    feedbackSuccess = null,
                    feedbackError = null,
                    wasSafPickerCancelled = false
                )
            }
            return false
        }

        _uiState.update {
            it.copy(
                validationError = null,
                feedbackSuccess = null,
                feedbackError = null,
                wasSafPickerCancelled = false
            )
        }
        return true
    }

    fun suggestBackupFileName(nowUtcMillis: Long = System.currentTimeMillis()): String {
        val formatter = SimpleDateFormat("yyyyMMdd-HHmm", Locale.US)
        return "zamira-wash-backup-${formatter.format(Date(nowUtcMillis))}.zmbk"
    }

    fun onSafExportUriResult(targetUri: Uri?, activeUser: User?) {
        if (targetUri == null) {
            _uiState.update {
                it.copy(
                    wasSafPickerCancelled = true,
                    validationError = null,
                    feedbackError = null,
                    feedbackSuccess = null
                )
            }
            return
        }

        if (!validateReadyForSafPicker(activeUser)) {
            return
        }

        val repo = fullBackupRepositoryProvider()
        if (repo == null) {
            _uiState.update {
                it.copy(
                    passwordInput = "",
                    confirmPasswordInput = "",
                    feedbackError = "Layanan backup tidak tersedia pada instance ini."
                )
            }
            return
        }

        val passwordChars = _uiState.value.passwordInput.toCharArray()
        _uiState.update {
            it.copy(
                passwordInput = "",
                confirmPasswordInput = "",
                isRunning = true,
                validationError = null,
                feedbackSuccess = null,
                feedbackError = null,
                wasSafPickerCancelled = false
            )
        }

        activeBackupJob = viewModelScope.launch {
            try {
                when (
                    val result = repo.createAndExportFullBackup(
                        passwordChars = passwordChars,
                        targetUri = targetUri,
                        kdfParameters = BackupKdfParameters(
                            iterations = _uiState.value.activeKdfIterations
                        ),
                        destinationCreatedForThisExport = true
                    )
                ) {
                    is BackupExecutionResult.Success -> {
                        _uiState.update {
                            it.copy(
                                isRunning = false,
                                feedbackSuccess = BackupSuccessFeedback(
                                    archiveSizeBytes = result.archiveSizeBytes,
                                    attachmentCount = result.manifest.attachments.size,
                                    completedAtUtcMillis = result.job.finishedAtUtcMillis
                                        ?: System.currentTimeMillis(),
                                    safVerificationStatus = result.safVerificationStatus,
                                    safVerificationDetail = result.safVerificationDetail
                                ),
                                feedbackError = null
                            )
                        }
                    }
                    is BackupExecutionResult.Failure -> {
                        _uiState.update {
                            it.copy(
                                isRunning = false,
                                feedbackSuccess = null,
                                feedbackError = result.message
                            )
                        }
                    }
                    is BackupExecutionResult.Cancelled -> {
                        _uiState.update {
                            it.copy(
                                isRunning = false,
                                feedbackSuccess = null,
                                wasSafPickerCancelled = true
                            )
                        }
                    }
                }
            } catch (_: CancellationException) {
                _uiState.update {
                    it.copy(
                        isRunning = false,
                        wasSafPickerCancelled = true
                    )
                }
            } finally {
                Arrays.fill(passwordChars, '\u0000')
            }
        }
    }

    // ---- M6-02 Restore Flow ----

    fun onRestorePasswordChanged(value: String) {
        _uiState.update {
            it.copy(
                restoreState = it.restoreState.copy(
                    passwordInput = value,
                    validationError = null,
                    wasSafPickerCancelled = false
                )
            )
        }
    }

    fun dismissRestoreFeedback() {
        _uiState.update {
            it.copy(
                restoreState = it.restoreState.copy(
                    validationError = null,
                    feedbackError = null,
                    wasSafPickerCancelled = false
                )
            )
        }
    }

    fun dismissPostStartupRestoreOutcome() {
        restoreRepositoryProvider()?.dismissPostStartupOutcome()
        _uiState.update {
            it.copy(restoreState = it.restoreState.copy(postStartupOutcome = null))
        }
    }

    fun refreshRestoreStateFromWorkspace() {
        restoreRepositoryProvider()?.refreshStateFromWorkspace()
    }

    fun validateReadyForRestoreSafPicker(activeUser: User?): Boolean {
        val current = _uiState.value
        if (current.isAnyTransferBusy) return false

        val isActiveOwner = activeUser?.role == UserRole.OWNER && activeUser.status == UserStatus.ACTIVE
        if (!isActiveOwner) {
            _uiState.update {
                it.copy(
                    restoreState = it.restoreState.copy(
                        validationError = "Fitur pemulihan backup hanya tersedia untuk akun Pemilik (Owner) aktif.",
                        feedbackError = null,
                        wasSafPickerCancelled = false
                    )
                )
            }
            return false
        }

        val pwd = current.restoreState.passwordInput
        if (pwd.length < EncryptedBackupArchiveCodec.MIN_PASSWORD_LENGTH || pwd.isBlank()) {
            _uiState.update {
                it.copy(
                    restoreState = it.restoreState.copy(
                        validationError = "Kata sandi arsip minimal harus 8 karakter dan tidak boleh hanya spasi.",
                        feedbackError = null,
                        wasSafPickerCancelled = false
                    )
                )
            }
            return false
        }

        _uiState.update {
            it.copy(
                restoreState = it.restoreState.copy(
                    validationError = null,
                    feedbackError = null,
                    wasSafPickerCancelled = false
                )
            )
        }
        return true
    }

    fun onSafRestoreUriResult(archiveUri: Uri?, activeUser: User?) {
        if (archiveUri == null) {
            _uiState.update {
                it.copy(
                    restoreState = it.restoreState.copy(
                        wasSafPickerCancelled = true,
                        validationError = null,
                        feedbackError = null
                    )
                )
            }
            return
        }

        if (!validateReadyForRestoreSafPicker(activeUser)) {
            return
        }

        val restoreRepo = restoreRepositoryProvider()
        if (restoreRepo == null) {
            _uiState.update {
                it.copy(
                    restoreState = it.restoreState.copy(
                        passwordInput = "",
                        feedbackError = "Layanan pemulihan tidak tersedia pada instance ini."
                    )
                )
            }
            return
        }

        val passwordChars = _uiState.value.restoreState.passwordInput.toCharArray()
        _uiState.update {
            it.copy(
                restoreState = it.restoreState.copy(
                    passwordInput = "",
                    isPreparing = true,
                    validationError = null,
                    feedbackError = null,
                    wasSafPickerCancelled = false
                )
            )
        }

        activeRestoreJob = viewModelScope.launch {
            try {
                when (val result = restoreRepo.prepareRestoreFromUri(archiveUri, passwordChars)) {
                    is RestorePreparationResult.ReadyForConfirmation -> {
                        _uiState.update {
                            it.copy(
                                restoreState = it.restoreState.copy(
                                    isPreparing = false,
                                    preparedSummary = result.summary,
                                    feedbackError = null
                                )
                            )
                        }
                    }
                    is RestorePreparationResult.Failure -> {
                        _uiState.update {
                            it.copy(
                                restoreState = it.restoreState.copy(
                                    isPreparing = false,
                                    preparedSummary = null,
                                    feedbackError = result.message
                                )
                            )
                        }
                    }
                    is RestorePreparationResult.Cancelled -> {
                        _uiState.update {
                            it.copy(
                                restoreState = it.restoreState.copy(
                                    isPreparing = false,
                                    preparedSummary = null,
                                    wasSafPickerCancelled = true
                                )
                            )
                        }
                    }
                }
            } catch (_: CancellationException) {
                _uiState.update {
                    it.copy(
                        restoreState = it.restoreState.copy(
                            isPreparing = false,
                            preparedSummary = null,
                            wasSafPickerCancelled = true
                        )
                    )
                }
            } finally {
                Arrays.fill(passwordChars, '\u0000')
            }
        }
    }

    fun cancelRestorePreparation() {
        val job = activeRestoreJob ?: return
        if (!job.isActive) return
        job.cancel()
    }

    fun confirmScheduledRestore(activeUser: User?) {
        val current = _uiState.value
        val summary = current.restoreState.preparedSummary ?: return
        if (current.isRunning || current.restoreState.isPreparing || current.restoreState.isConfirming) return

        val isActiveOwner = activeUser?.role == UserRole.OWNER && activeUser.status == UserStatus.ACTIVE
        if (!isActiveOwner) {
            _uiState.update {
                it.copy(
                    restoreState = it.restoreState.copy(
                        feedbackError = "Hanya akun Pemilik (Owner) aktif yang berhak mengonfirmasi pemulihan."
                    )
                )
            }
            return
        }

        val restoreRepo = restoreRepositoryProvider() ?: return
        _uiState.update {
            it.copy(
                restoreState = it.restoreState.copy(
                    isConfirming = true,
                    feedbackError = null
                )
            )
        }

        activeRestoreJob = viewModelScope.launch {
            try {
                when (val result = restoreRepo.confirmAndScheduleRestore(summary.restoreId)) {
                    is RestoreConfirmationResult.ScheduledAwaitingRestart -> {
                        _uiState.update {
                            it.copy(
                                restoreState = it.restoreState.copy(
                                    isConfirming = false,
                                    preparedSummary = null,
                                    hasPendingActivation = true,
                                    feedbackError = null
                                )
                            )
                        }
                    }
                    is RestoreConfirmationResult.Failure -> {
                        _uiState.update {
                            it.copy(
                                restoreState = it.restoreState.copy(
                                    isConfirming = false,
                                    feedbackError = result.message
                                )
                            )
                        }
                    }
                }
            } catch (ce: CancellationException) {
                _uiState.update {
                    it.copy(restoreState = it.restoreState.copy(isConfirming = false))
                }
                throw ce
            }
        }
    }

    fun cancelPreparedRestore() {
        val current = _uiState.value.restoreState
        if (current.isPreparing || current.isConfirming) return
        val restoreRepo = restoreRepositoryProvider() ?: return
        viewModelScope.launch {
            restoreRepo.cancelPreparedRestore()
            _uiState.update {
                it.copy(
                    restoreState = it.restoreState.copy(
                        preparedSummary = null,
                        wasSafPickerCancelled = true,
                        feedbackError = null
                    )
                )
            }
        }
    }

    fun cancelScheduledRestoreBeforeRestart() {
        val current = _uiState.value.restoreState
        if (current.isPreparing || current.isConfirming) return
        val restoreRepo = restoreRepositoryProvider() ?: return
        viewModelScope.launch {
            val cancelled = restoreRepo.cancelScheduledActivationBeforeRestart()
            if (cancelled) {
                _uiState.update {
                    it.copy(
                        restoreState = it.restoreState.copy(
                            hasPendingActivation = false,
                            wasSafPickerCancelled = true,
                            feedbackError = null
                        )
                    )
                }
            } else {
                _uiState.update {
                    it.copy(
                        restoreState = it.restoreState.copy(
                            feedbackError = "Jadwal aktivasi tidak dapat dibatalkan lagi."
                        )
                    )
                }
            }
        }
    }

    fun runKdfBenchmark(activeUser: User?) {
        val isActiveOwner = activeUser?.role == UserRole.OWNER && activeUser.status == UserStatus.ACTIVE
        if (!isActiveOwner) {
            _uiState.update {
                it.copy(
                    kdfBenchmarkError = "Uji kalibrasi KDF hanya tersedia untuk akun Pemilik (Owner) aktif."
                )
            }
            return
        }
        if (_uiState.value.isKdfBenchmarkRunning || _uiState.value.isAnyTransferBusy) return

        _uiState.update {
            it.copy(
                isKdfBenchmarkRunning = true,
                kdfBenchmarkError = null
            )
        }
        activeBenchmarkJob = viewModelScope.launch {
            try {
                val report = withContext(benchmarkDispatcher) {
                    kdfBenchmarkRunner()
                }
                _uiState.update {
                    it.copy(
                        isKdfBenchmarkRunning = false,
                        kdfBenchmarkReport = report,
                        kdfBenchmarkError = report.abortedError
                    )
                }
            } catch (ce: CancellationException) {
                throw ce
            } catch (t: Throwable) {
                _uiState.update {
                    it.copy(
                        isKdfBenchmarkRunning = false,
                        kdfBenchmarkError = t.message ?: "Gagal menjalankan kalibrasi KDF."
                    )
                }
            }
        }
    }

    fun resetForSessionChange() {
        activeBackupJob?.cancel()
        activeBackupJob = null
        activeBenchmarkJob?.cancel()
        activeBenchmarkJob = null
        activeRestoreJob?.cancel()
        activeRestoreJob = null
        _uiState.update { current ->
            current.copy(
                isOpen = false,
                passwordInput = "",
                confirmPasswordInput = "",
                isRunning = false,
                progress = BackupProgress(stage = BackupStage.IDLE),
                validationError = null,
                feedbackSuccess = null,
                feedbackError = null,
                wasSafPickerCancelled = false,
                isKdfBenchmarkRunning = false,
                kdfBenchmarkReport = null,
                kdfBenchmarkError = null,
                restoreState = RestoreUiState(
                    hasPendingActivation = current.restoreState.hasPendingActivation,
                    postStartupOutcome = current.restoreState.postStartupOutcome,
                    progress = RestoreProgress(stage = RestoreStage.IDLE)
                )
            )
        }
    }

    class Factory(
        private val fullBackupRepositoryProvider: () -> FullBackupRepository?,
        private val databaseOperationCoordinatorProvider: () -> DatabaseOperationCoordinator? = { null },
        private val restoreRepositoryProvider: () -> RestoreRepository? = { null }
    ) : ViewModelProvider.Factory {
        @Suppress("UNCHECKED_CAST")
        override fun <T : ViewModel> create(modelClass: Class<T>): T {
            return BackupViewModel(
                fullBackupRepositoryProvider = fullBackupRepositoryProvider,
                databaseOperationCoordinatorProvider = databaseOperationCoordinatorProvider,
                restoreRepositoryProvider = restoreRepositoryProvider
            ) as T
        }
    }
}
