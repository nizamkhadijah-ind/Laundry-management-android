package com.nizamkhadijah.laundrymanagement.ui.viewmodel

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.nizamkhadijah.laundrymanagement.data.repository.UserRepository
import com.nizamkhadijah.laundrymanagement.domain.model.EmployeeCreationResult
import com.nizamkhadijah.laundrymanagement.domain.model.EmployeeListResult
import com.nizamkhadijah.laundrymanagement.domain.model.EmployeeStatusUpdateResult
import com.nizamkhadijah.laundrymanagement.domain.model.User
import com.nizamkhadijah.laundrymanagement.domain.model.UserRole
import com.nizamkhadijah.laundrymanagement.domain.model.UserStatus
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

data class EmployeeManagementUiState(
    val isOpen: Boolean = false,
    val employees: List<User> = emptyList(),
    val isLoading: Boolean = false,
    val displayName: String = "",
    val phone: String = "",
    val nameError: String? = null,
    val isCreating: Boolean = false,
    val updatingEmployeeId: String? = null,
    val revealedEmployeeName: String? = null,
    val revealedTemporaryPin: String? = null,
    val feedbackErrorMessage: String? = null
) {
    override fun toString(): String {
        val pinMask = if (revealedTemporaryPin != null) "'***'" else "null"
        return "EmployeeManagementUiState(" +
            "isOpen=$isOpen, " +
            "employeesCount=${employees.size}, " +
            "isLoading=$isLoading, " +
            "isCreating=$isCreating, " +
            "updatingEmployeeId=$updatingEmployeeId, " +
            "revealedTemporaryPin=$pinMask" +
            ")"
    }
}

class EmployeeManagementViewModel(
    private val userRepository: UserRepository
) : ViewModel() {

    private val _uiState = MutableStateFlow(EmployeeManagementUiState())
    val uiState: StateFlow<EmployeeManagementUiState> = _uiState.asStateFlow()

    @Volatile
    private var createInFlight: Boolean = false

    @Volatile
    private var statusUpdateInFlight: Boolean = false

    fun openManagement(activeUser: User?) {
        if (activeUser?.role != UserRole.OWNER) {
            resetForSessionChange()
            return
        }
        _uiState.update {
            it.copy(
                isOpen = true,
                feedbackErrorMessage = null,
                nameError = null
            )
        }
        refreshEmployees()
    }

    fun closeManagement() {
        _uiState.update {
            it.copy(
                isOpen = false,
                revealedEmployeeName = null,
                revealedTemporaryPin = null,
                feedbackErrorMessage = null,
                nameError = null
            )
        }
    }

    fun resetForSessionChange() {
        _uiState.value = EmployeeManagementUiState()
    }

    fun onDisplayNameChanged(value: String) {
        _uiState.update {
            if (it.isCreating) it
            else it.copy(displayName = value, nameError = null, feedbackErrorMessage = null)
        }
    }

    fun onPhoneChanged(value: String) {
        _uiState.update {
            if (it.isCreating) it
            else it.copy(phone = value, feedbackErrorMessage = null)
        }
    }

    fun dismissTemporaryPin() {
        _uiState.update {
            it.copy(
                revealedEmployeeName = null,
                revealedTemporaryPin = null
            )
        }
    }

    fun refreshEmployees() {
        _uiState.update { it.copy(isLoading = true, feedbackErrorMessage = null) }
        viewModelScope.launch {
            try {
                when (val result = userRepository.getEmployeesForCurrentBusiness()) {
                    is EmployeeListResult.Success -> {
                        _uiState.update {
                            it.copy(
                                isLoading = false,
                                employees = result.employees,
                                feedbackErrorMessage = null
                            )
                        }
                    }
                    EmployeeListResult.ActorNotActiveOwner -> {
                        _uiState.update {
                            it.copy(
                                isLoading = false,
                                employees = emptyList(),
                                feedbackErrorMessage = "Hanya akun OWNER aktif yang dapat melihat daftar karyawan."
                            )
                        }
                    }
                    EmployeeListResult.UnauthenticatedSession,
                    EmployeeListResult.InvalidSession -> {
                        _uiState.update {
                            it.copy(
                                isLoading = false,
                                employees = emptyList(),
                                feedbackErrorMessage = "Sesi aktif tidak valid. Silakan masuk ulang."
                            )
                        }
                    }
                    is EmployeeListResult.DatabaseError -> {
                        _uiState.update {
                            it.copy(
                                isLoading = false,
                                feedbackErrorMessage = result.message
                            )
                        }
                    }
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                _uiState.update {
                    it.copy(
                        isLoading = false,
                        feedbackErrorMessage = e.message ?: "Gagal memuat daftar karyawan."
                    )
                }
            }
        }
    }

    fun createEmployee() {
        val current = _uiState.value
        if (createInFlight || current.isCreating) return

        val trimmedName = current.displayName.trim()
        if (trimmedName.isEmpty()) {
            _uiState.update {
                it.copy(nameError = "Nama karyawan wajib diisi.")
            }
            return
        }

        createInFlight = true
        _uiState.update {
            it.copy(
                isCreating = true,
                nameError = null,
                feedbackErrorMessage = null,
                revealedEmployeeName = null,
                revealedTemporaryPin = null
            )
        }

        viewModelScope.launch {
            try {
                when (val result = userRepository.createEmployee(trimmedName, current.phone)) {
                    is EmployeeCreationResult.Created -> {
                        val updatedList = when (val listResult = userRepository.getEmployeesForCurrentBusiness()) {
                            is EmployeeListResult.Success -> listResult.employees
                            else -> listOf(result.outcome.user) + current.employees.filterNot {
                                it.id == result.outcome.user.id
                            }
                        }
                        _uiState.update {
                            it.copy(
                                isCreating = false,
                                displayName = "",
                                phone = "",
                                nameError = null,
                                feedbackErrorMessage = null,
                                employees = updatedList,
                                revealedEmployeeName = result.outcome.user.displayName,
                                revealedTemporaryPin = result.outcome.temporaryPin
                            )
                        }
                    }
                    is EmployeeCreationResult.ValidationError -> {
                        _uiState.update {
                            it.copy(
                                isCreating = false,
                                nameError = result.message
                            )
                        }
                    }
                    EmployeeCreationResult.ActorNotActiveOwner -> {
                        _uiState.update {
                            it.copy(
                                isCreating = false,
                                feedbackErrorMessage = "Hanya akun OWNER aktif yang dapat mendaftarkan karyawan."
                            )
                        }
                    }
                    EmployeeCreationResult.UnauthenticatedSession,
                    EmployeeCreationResult.InvalidSession -> {
                        _uiState.update {
                            it.copy(
                                isCreating = false,
                                feedbackErrorMessage = "Sesi OWNER tidak valid atau sudah berakhir."
                            )
                        }
                    }
                    is EmployeeCreationResult.DatabaseError -> {
                        _uiState.update {
                            it.copy(
                                isCreating = false,
                                feedbackErrorMessage = result.message
                            )
                        }
                    }
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                _uiState.update {
                    it.copy(
                        isCreating = false,
                        feedbackErrorMessage = e.message ?: "Gagal mendaftarkan karyawan."
                    )
                }
            } finally {
                createInFlight = false
            }
        }
    }

    fun toggleEmployeeStatus(employee: User) {
        if (statusUpdateInFlight || _uiState.value.updatingEmployeeId != null) return
        val nextStatus = if (employee.status == UserStatus.ACTIVE) {
            UserStatus.INACTIVE
        } else {
            UserStatus.ACTIVE
        }

        statusUpdateInFlight = true
        _uiState.update {
            it.copy(
                updatingEmployeeId = employee.id,
                feedbackErrorMessage = null
            )
        }

        viewModelScope.launch {
            try {
                when (val result = userRepository.updateEmployeeStatus(employee.id, nextStatus)) {
                    is EmployeeStatusUpdateResult.Updated -> {
                        _uiState.update { state ->
                            state.copy(
                                updatingEmployeeId = null,
                                employees = state.employees.map { existing ->
                                    if (existing.id == result.user.id) result.user else existing
                                }
                            )
                        }
                    }
                    EmployeeStatusUpdateResult.ActorNotActiveOwner -> {
                        _uiState.update {
                            it.copy(
                                updatingEmployeeId = null,
                                feedbackErrorMessage = "Hanya akun OWNER aktif yang dapat mengubah status karyawan."
                            )
                        }
                    }
                    EmployeeStatusUpdateResult.UnauthenticatedSession,
                    EmployeeStatusUpdateResult.InvalidSession -> {
                        _uiState.update {
                            it.copy(
                                updatingEmployeeId = null,
                                feedbackErrorMessage = "Sesi OWNER tidak valid. Silakan masuk ulang."
                            )
                        }
                    }
                    EmployeeStatusUpdateResult.TargetUserNotFound,
                    EmployeeStatusUpdateResult.TargetNotEmployee,
                    EmployeeStatusUpdateResult.TenantMismatch -> {
                        _uiState.update {
                            it.copy(
                                updatingEmployeeId = null,
                                feedbackErrorMessage = "Akun karyawan tidak dapat diperbarui."
                            )
                        }
                    }
                    is EmployeeStatusUpdateResult.DatabaseError -> {
                        _uiState.update {
                            it.copy(
                                updatingEmployeeId = null,
                                feedbackErrorMessage = result.message
                            )
                        }
                    }
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                _uiState.update {
                    it.copy(
                        updatingEmployeeId = null,
                        feedbackErrorMessage = e.message ?: "Gagal mengubah status karyawan."
                    )
                }
            } finally {
                statusUpdateInFlight = false
            }
        }
    }

    class Factory(
        private val userRepositoryProvider: () -> UserRepository
    ) : ViewModelProvider.Factory {
        @Suppress("UNCHECKED_CAST")
        override fun <T : ViewModel> create(modelClass: Class<T>): T {
            if (modelClass.isAssignableFrom(EmployeeManagementViewModel::class.java)) {
                return EmployeeManagementViewModel(
                    userRepository = userRepositoryProvider()
                ) as T
            }
            throw IllegalArgumentException("Unknown ViewModel class: ${modelClass.name}")
        }
    }
}
