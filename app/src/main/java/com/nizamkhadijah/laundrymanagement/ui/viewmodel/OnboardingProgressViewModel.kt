package com.nizamkhadijah.laundrymanagement.ui.viewmodel

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.nizamkhadijah.laundrymanagement.data.repository.OnboardingProgressRepository
import com.nizamkhadijah.laundrymanagement.domain.model.OnboardingProgressListResult
import com.nizamkhadijah.laundrymanagement.domain.model.OnboardingProgressSummary
import com.nizamkhadijah.laundrymanagement.domain.model.OnboardingStepCode
import com.nizamkhadijah.laundrymanagement.domain.model.OnboardingStepMutationResult
import com.nizamkhadijah.laundrymanagement.domain.model.User
import com.nizamkhadijah.laundrymanagement.domain.model.UserRole
import com.nizamkhadijah.laundrymanagement.domain.model.UserStatus
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

data class OnboardingProgressUiState(
    val isOpen: Boolean = false,
    val isLoading: Boolean = false,
    val summary: OnboardingProgressSummary? = null,
    val mutatingStep: OnboardingStepCode? = null,
    val pendingSkipStep: OnboardingStepCode? = null,
    val errorMessage: String? = null
)

class OnboardingProgressViewModel(
    private val onboardingProgressRepository: OnboardingProgressRepository
) : ViewModel() {

    private val _uiState = MutableStateFlow(OnboardingProgressUiState())
    val uiState: StateFlow<OnboardingProgressUiState> = _uiState.asStateFlow()

    @Volatile
    private var mutationInFlight: Boolean = false

    fun openProgress(activeUser: User?) {
        if (activeUser?.role != UserRole.OWNER || activeUser.status != UserStatus.ACTIVE) {
            resetForSessionChange()
            return
        }
        _uiState.update {
            it.copy(
                isOpen = true,
                errorMessage = null,
                pendingSkipStep = null
            )
        }
        loadProgress(initializeIfNeeded = true)
    }

    fun closeProgress() {
        _uiState.update {
            it.copy(
                isOpen = false,
                pendingSkipStep = null,
                errorMessage = null
            )
        }
    }

    fun resetForSessionChange() {
        mutationInFlight = false
        _uiState.value = OnboardingProgressUiState()
    }

    fun refresh() {
        loadProgress(initializeIfNeeded = true)
    }

    fun clearError() {
        _uiState.update { it.copy(errorMessage = null) }
    }

    fun startStep(stepCode: OnboardingStepCode) {
        executeStepMutation(stepCode) {
            onboardingProgressRepository.startStep(stepCode)
        }
    }

    fun completeStep(stepCode: OnboardingStepCode) {
        executeStepMutation(stepCode) {
            onboardingProgressRepository.completeStep(stepCode)
        }
    }

    fun requestSkipStep(stepCode: OnboardingStepCode) {
        if (!stepCode.isOptional || mutationInFlight || _uiState.value.mutatingStep != null) return
        _uiState.update {
            it.copy(
                pendingSkipStep = stepCode,
                errorMessage = null
            )
        }
    }

    fun dismissSkipDialog() {
        _uiState.update { it.copy(pendingSkipStep = null) }
    }

    fun confirmSkipStep() {
        val target = _uiState.value.pendingSkipStep ?: return
        _uiState.update { it.copy(pendingSkipStep = null) }
        executeStepMutation(target) {
            onboardingProgressRepository.skipStep(target)
        }
    }

    fun resumeSkippedStep(stepCode: OnboardingStepCode) {
        executeStepMutation(stepCode) {
            onboardingProgressRepository.resumeSkippedStep(stepCode)
        }
    }

    private fun loadProgress(initializeIfNeeded: Boolean) {
        _uiState.update { it.copy(isLoading = true, errorMessage = null) }
        viewModelScope.launch {
            try {
                val result = if (initializeIfNeeded) {
                    onboardingProgressRepository.ensureStepsInitialized()
                } else {
                    onboardingProgressRepository.getProgress()
                }
                applyListResult(result)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                _uiState.update {
                    it.copy(
                        isLoading = false,
                        errorMessage = e.message ?: "Gagal memuat progres pengaturan usaha."
                    )
                }
            }
        }
    }

    private fun executeStepMutation(
        stepCode: OnboardingStepCode,
        action: suspend () -> OnboardingStepMutationResult
    ) {
        if (mutationInFlight || _uiState.value.mutatingStep != null) return
        mutationInFlight = true
        _uiState.update {
            it.copy(
                mutatingStep = stepCode,
                errorMessage = null
            )
        }

        viewModelScope.launch {
            try {
                when (val result = action()) {
                    is OnboardingStepMutationResult.Updated -> {
                        when (val latest = onboardingProgressRepository.getProgress()) {
                            is OnboardingProgressListResult.Success -> {
                                _uiState.update {
                                    it.copy(
                                        mutatingStep = null,
                                        summary = latest.summary,
                                        errorMessage = null
                                    )
                                }
                            }
                            else -> applyListResult(latest, clearMutating = true)
                        }
                    }
                    OnboardingStepMutationResult.UnauthenticatedSession,
                    OnboardingStepMutationResult.InvalidSession -> {
                        _uiState.update {
                            it.copy(
                                mutatingStep = null,
                                errorMessage = "Sesi OWNER tidak valid atau sudah berakhir. Silakan masuk ulang."
                            )
                        }
                    }
                    OnboardingStepMutationResult.ActorNotActiveOwner -> {
                        _uiState.update {
                            it.copy(
                                mutatingStep = null,
                                errorMessage = "Hanya akun OWNER aktif yang dapat memperbarui progres pengaturan usaha."
                            )
                        }
                    }
                    OnboardingStepMutationResult.TenantMismatch -> {
                        _uiState.update {
                            it.copy(
                                mutatingStep = null,
                                errorMessage = "Langkah tidak cocok dengan usaha pada sesi aktif."
                            )
                        }
                    }
                    OnboardingStepMutationResult.StepNotFound -> {
                        _uiState.update {
                            it.copy(
                                mutatingStep = null,
                                errorMessage = "Langkah pengaturan belum diinisialisasi. Muat ulang halaman."
                            )
                        }
                    }
                    OnboardingStepMutationResult.StepNotOptional -> {
                        _uiState.update {
                            it.copy(
                                mutatingStep = null,
                                errorMessage = "Langkah wajib tidak dapat dilewati."
                            )
                        }
                    }
                    OnboardingStepMutationResult.ModuleNotAvailable -> {
                        _uiState.update {
                            it.copy(
                                mutatingStep = null,
                                errorMessage = "Modul untuk langkah ini belum tersedia, sehingga belum dapat ditandai selesai."
                            )
                        }
                    }
                    OnboardingStepMutationResult.PrerequisitesNotMet -> {
                        _uiState.update {
                            it.copy(
                                mutatingStep = null,
                                errorMessage = "Konfigurasi nyata untuk langkah ini belum tersimpan di database."
                            )
                        }
                    }
                    OnboardingStepMutationResult.InvalidTransition,
                    OnboardingStepMutationResult.ConcurrentModification -> {
                        val refreshed = onboardingProgressRepository.getProgress()
                        if (refreshed is OnboardingProgressListResult.Success) {
                            _uiState.update {
                                it.copy(
                                    mutatingStep = null,
                                    summary = refreshed.summary,
                                    errorMessage = "Status langkah berubah atau transisi tidak diizinkan."
                                )
                            }
                        } else {
                            _uiState.update {
                                it.copy(
                                    mutatingStep = null,
                                    errorMessage = "Transisi status langkah tidak diizinkan."
                                )
                            }
                        }
                    }
                    is OnboardingStepMutationResult.DatabaseError -> {
                        _uiState.update {
                            it.copy(
                                mutatingStep = null,
                                errorMessage = result.message
                            )
                        }
                    }
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                _uiState.update {
                    it.copy(
                        mutatingStep = null,
                        errorMessage = e.message ?: "Gagal memperbarui status langkah."
                    )
                }
            } finally {
                mutationInFlight = false
            }
        }
    }

    private fun applyListResult(
        result: OnboardingProgressListResult,
        clearMutating: Boolean = false
    ) {
        when (result) {
            is OnboardingProgressListResult.Success -> {
                _uiState.update {
                    it.copy(
                        isLoading = false,
                        mutatingStep = if (clearMutating) null else it.mutatingStep,
                        summary = result.summary,
                        errorMessage = null
                    )
                }
            }
            OnboardingProgressListResult.UnauthenticatedSession,
            OnboardingProgressListResult.InvalidSession -> {
                _uiState.update {
                    it.copy(
                        isLoading = false,
                        mutatingStep = if (clearMutating) null else it.mutatingStep,
                        summary = null,
                        errorMessage = "Sesi OWNER tidak valid atau sudah berakhir. Silakan masuk ulang."
                    )
                }
            }
            OnboardingProgressListResult.ActorNotActiveOwner -> {
                _uiState.update {
                    it.copy(
                        isLoading = false,
                        mutatingStep = if (clearMutating) null else it.mutatingStep,
                        summary = null,
                        errorMessage = "Hanya akun OWNER aktif yang dapat mengakses progres pengaturan usaha."
                    )
                }
            }
            is OnboardingProgressListResult.DatabaseError -> {
                _uiState.update {
                    it.copy(
                        isLoading = false,
                        mutatingStep = if (clearMutating) null else it.mutatingStep,
                        errorMessage = result.message
                    )
                }
            }
        }
    }

    class Factory(
        private val onboardingProgressRepositoryProvider: () -> OnboardingProgressRepository
    ) : ViewModelProvider.Factory {
        @Suppress("UNCHECKED_CAST")
        override fun <T : ViewModel> create(modelClass: Class<T>): T {
            if (modelClass.isAssignableFrom(OnboardingProgressViewModel::class.java)) {
                return OnboardingProgressViewModel(
                    onboardingProgressRepository = onboardingProgressRepositoryProvider()
                ) as T
            }
            throw IllegalArgumentException("Unknown ViewModel class: ${modelClass.name}")
        }
    }
}
