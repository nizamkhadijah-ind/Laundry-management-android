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
    val activeKdfIterations: Int = BackupKdfParameters.DEFAULT_PBKDF2_ITERATIONS
)

class BackupViewModel(
    private val fullBackupRepositoryProvider: () -> FullBackupRepository?,
    private val databaseOperationCoordinatorProvider: () -> DatabaseOperationCoordinator? = { null },
    private val kdfBenchmarkRunner: () -> KdfCalibrationReport = { BackupKdfBenchmark.calibrate() },
    private val benchmarkDispatcher: CoroutineDispatcher = Dispatchers.Default
) : ViewModel() {

    private val _uiState = MutableStateFlow(BackupUiState())
    val uiState: StateFlow<BackupUiState> = _uiState.asStateFlow()

    private var activeBackupJob: Job? = null
    private var activeBenchmarkJob: Job? = null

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
    }

    fun openScreen(activeUser: User?) {
        val isActiveOwner = activeUser?.role == UserRole.OWNER && activeUser.status == UserStatus.ACTIVE
        if (!isActiveOwner) return
        _uiState.update {
            it.copy(
                isOpen = true,
                validationError = null,
                wasSafPickerCancelled = false
            )
        }
    }

    fun closeScreen() {
        if (_uiState.value.isRunning) return
        _uiState.update {
            it.copy(
                isOpen = false,
                passwordInput = "",
                confirmPasswordInput = "",
                validationError = null,
                wasSafPickerCancelled = false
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
        if (current.isRunning) return false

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
        if (_uiState.value.isKdfBenchmarkRunning || _uiState.value.isRunning) return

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
                kdfBenchmarkError = null
            )
        }
    }

    class Factory(
        private val fullBackupRepositoryProvider: () -> FullBackupRepository?,
        private val databaseOperationCoordinatorProvider: () -> DatabaseOperationCoordinator? = { null }
    ) : ViewModelProvider.Factory {
        @Suppress("UNCHECKED_CAST")
        override fun <T : ViewModel> create(modelClass: Class<T>): T {
            return BackupViewModel(
                fullBackupRepositoryProvider = fullBackupRepositoryProvider,
                databaseOperationCoordinatorProvider = databaseOperationCoordinatorProvider
            ) as T
        }
    }
}
