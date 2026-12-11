package com.nizamkhadijah.laundrymanagement.ui.viewmodel

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.nizamkhadijah.laundrymanagement.data.repository.UserPermissionRepository
import com.nizamkhadijah.laundrymanagement.data.repository.UserRepository
import com.nizamkhadijah.laundrymanagement.domain.model.EmployeeCreationResult
import com.nizamkhadijah.laundrymanagement.domain.model.EmployeeListResult
import com.nizamkhadijah.laundrymanagement.domain.model.EmployeePinResetResult
import com.nizamkhadijah.laundrymanagement.domain.model.EmployeeStatusUpdateResult
import com.nizamkhadijah.laundrymanagement.domain.model.PermissionCode
import com.nizamkhadijah.laundrymanagement.domain.model.PermissionListResult
import com.nizamkhadijah.laundrymanagement.domain.model.PermissionMutationResult
import com.nizamkhadijah.laundrymanagement.domain.model.User
import com.nizamkhadijah.laundrymanagement.domain.model.UserRole
import com.nizamkhadijah.laundrymanagement.domain.model.UserStatus
import java.util.concurrent.atomic.AtomicLong
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

data class EmployeeProfileUiState(
    val employee: User,
    val permissions: Map<PermissionCode, Boolean> = emptyMap(),
    val isPermissionsLoading: Boolean = false,
    val permissionsErrorMessage: String? = null,
    val mutatingPermissionCode: PermissionCode? = null,
    val isResetPinConfirmationVisible: Boolean = false,
    val isResettingPin: Boolean = false,
    val resetPinErrorMessage: String? = null,
    val resetPinTemporaryPin: String? = null,
    val resetPinRevokedSessionsCount: Int? = null
) {
    override fun toString(): String {
        val pinMask = if (resetPinTemporaryPin != null) "'***'" else "null"
        return "EmployeeProfileUiState(" +
            "employeeId=${employee.id}, " +
            "isPermissionsLoading=$isPermissionsLoading, " +
            "mutatingPermissionCode=$mutatingPermissionCode, " +
            "isResettingPin=$isResettingPin, " +
            "resetPinTemporaryPin=$pinMask" +
            ")"
    }
}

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
    val feedbackErrorMessage: String? = null,
    val selectedProfile: EmployeeProfileUiState? = null
) {
    override fun toString(): String {
        val pinMask = if (revealedTemporaryPin != null) "'***'" else "null"
        return "EmployeeManagementUiState(" +
            "isOpen=$isOpen, " +
            "employeesCount=${employees.size}, " +
            "isLoading=$isLoading, " +
            "isCreating=$isCreating, " +
            "updatingEmployeeId=$updatingEmployeeId, " +
            "revealedTemporaryPin=$pinMask, " +
            "selectedProfile=$selectedProfile" +
            ")"
    }
}

class EmployeeManagementViewModel(
    private val userRepository: UserRepository,
    private val userPermissionRepository: UserPermissionRepository? = null
) : ViewModel() {

    private val _uiState = MutableStateFlow(EmployeeManagementUiState())
    val uiState: StateFlow<EmployeeManagementUiState> = _uiState.asStateFlow()

    @Volatile
    private var createInFlight: Boolean = false

    @Volatile
    private var statusUpdateInFlight: Boolean = false

    @Volatile
    private var permissionMutationInFlight: Boolean = false

    @Volatile
    private var resetPinInFlight: Boolean = false

    private val profileSelectionVersion = AtomicLong(0L)

    fun openManagement(activeUser: User?) {
        if (activeUser?.role != UserRole.OWNER || activeUser.status != UserStatus.ACTIVE) {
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
        profileSelectionVersion.incrementAndGet()
        _uiState.update {
            it.copy(
                isOpen = false,
                revealedEmployeeName = null,
                revealedTemporaryPin = null,
                feedbackErrorMessage = null,
                nameError = null,
                selectedProfile = null
            )
        }
    }

    fun resetForSessionChange() {
        profileSelectionVersion.incrementAndGet()
        createInFlight = false
        statusUpdateInFlight = false
        permissionMutationInFlight = false
        resetPinInFlight = false
        _uiState.value = EmployeeManagementUiState()
    }

    fun selectEmployee(employee: User) {
        val selectionVersion = profileSelectionVersion.incrementAndGet()
        _uiState.update { state ->
            val latestEmployee = state.employees.firstOrNull { it.id == employee.id } ?: employee
            state.copy(
                revealedEmployeeName = null,
                revealedTemporaryPin = null,
                feedbackErrorMessage = null,
                selectedProfile = EmployeeProfileUiState(
                    employee = latestEmployee,
                    permissions = PermissionCode.entries.associateWith { false },
                    isPermissionsLoading = true,
                    permissionsErrorMessage = null
                )
            )
        }
        loadPermissionsForProfile(employee = employee, selectionVersion = selectionVersion)
    }

    fun closeEmployeeProfile() {
        profileSelectionVersion.incrementAndGet()
        _uiState.update { state ->
            state.copy(selectedProfile = null)
        }
    }

    fun retryLoadSelectedEmployeePermissions() {
        val currentProfile = _uiState.value.selectedProfile ?: return
        val selectionVersion = profileSelectionVersion.get()
        _uiState.update { state ->
            val profile = state.selectedProfile ?: return@update state
            state.copy(
                selectedProfile = profile.copy(
                    isPermissionsLoading = true,
                    permissionsErrorMessage = null
                )
            )
        }
        loadPermissionsForProfile(employee = currentProfile.employee, selectionVersion = selectionVersion)
    }

    private fun loadPermissionsForProfile(
        employee: User,
        selectionVersion: Long
    ) {
        val permissionRepo = userPermissionRepository
        if (permissionRepo == null) {
            _uiState.update { state ->
                if (profileSelectionVersion.get() != selectionVersion) return@update state
                val profile = state.selectedProfile ?: return@update state
                if (profile.employee.id != employee.id) return@update state
                state.copy(
                    selectedProfile = profile.copy(
                        isPermissionsLoading = false,
                        permissionsErrorMessage = "Repositori izin pegawai belum tersedia."
                    )
                )
            }
            return
        }

        viewModelScope.launch {
            try {
                val result = permissionRepo.getPermissionsForUser(
                    businessId = employee.businessId,
                    userId = employee.id
                )
                _uiState.update { state ->
                    if (profileSelectionVersion.get() != selectionVersion) return@update state
                    val profile = state.selectedProfile ?: return@update state
                    if (profile.employee.id != employee.id) return@update state

                    when (result) {
                        is PermissionListResult.Success -> {
                            val byCode = result.permissions.associateBy { it.permissionCode }
                            val mapped = PermissionCode.entries.associateWith { code ->
                                byCode[code]?.isAllowed ?: false
                            }
                            state.copy(
                                selectedProfile = profile.copy(
                                    permissions = mapped,
                                    isPermissionsLoading = false,
                                    permissionsErrorMessage = null
                                )
                            )
                        }
                        PermissionListResult.UnauthenticatedSession,
                        PermissionListResult.InvalidSession -> {
                            state.copy(
                                selectedProfile = profile.copy(
                                    isPermissionsLoading = false,
                                    permissionsErrorMessage = "Sesi OWNER tidak valid atau sudah berakhir. Silakan masuk ulang."
                                )
                            )
                        }
                        PermissionListResult.ActorNotActiveOwner -> {
                            state.copy(
                                selectedProfile = profile.copy(
                                    isPermissionsLoading = false,
                                    permissionsErrorMessage = "Hanya akun OWNER aktif yang dapat melihat dan mengatur izin karyawan."
                                )
                            )
                        }
                        PermissionListResult.UserNotFound,
                        PermissionListResult.TenantMismatch,
                        PermissionListResult.InvalidInput -> {
                            state.copy(
                                selectedProfile = profile.copy(
                                    isPermissionsLoading = false,
                                    permissionsErrorMessage = "Data izin karyawan tidak ditemukan untuk usaha aktif."
                                )
                            )
                        }
                        is PermissionListResult.DatabaseError -> {
                            state.copy(
                                selectedProfile = profile.copy(
                                    isPermissionsLoading = false,
                                    permissionsErrorMessage = result.message
                                )
                            )
                        }
                    }
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                _uiState.update { state ->
                    if (profileSelectionVersion.get() != selectionVersion) return@update state
                    val profile = state.selectedProfile ?: return@update state
                    if (profile.employee.id != employee.id) return@update state
                    state.copy(
                        selectedProfile = profile.copy(
                            isPermissionsLoading = false,
                            permissionsErrorMessage = e.message ?: "Gagal memuat izin karyawan."
                        )
                    )
                }
            }
        }
    }

    fun toggleEmployeePermission(
        permissionCode: PermissionCode,
        isAllowed: Boolean
    ) {
        val profile = _uiState.value.selectedProfile ?: return
        if (permissionMutationInFlight || profile.mutatingPermissionCode != null || profile.isPermissionsLoading) {
            return
        }

        val permissionRepo = userPermissionRepository
        if (permissionRepo == null) {
            _uiState.update { state ->
                val current = state.selectedProfile ?: return@update state
                state.copy(
                    selectedProfile = current.copy(
                        permissionsErrorMessage = "Repositori izin pegawai belum tersedia."
                    )
                )
            }
            return
        }

        val targetEmployee = profile.employee
        val selectionVersion = profileSelectionVersion.get()
        permissionMutationInFlight = true
        _uiState.update { state ->
            val current = state.selectedProfile ?: return@update state
            state.copy(
                selectedProfile = current.copy(
                    mutatingPermissionCode = permissionCode,
                    permissionsErrorMessage = null
                )
            )
        }

        viewModelScope.launch {
            try {
                val result = if (isAllowed) {
                    permissionRepo.setPermission(
                        businessId = targetEmployee.businessId,
                        targetUserId = targetEmployee.id,
                        permissionCode = permissionCode,
                        isAllowed = true
                    )
                } else {
                    permissionRepo.revokePermission(
                        businessId = targetEmployee.businessId,
                        targetUserId = targetEmployee.id,
                        permissionCode = permissionCode
                    )
                }

                _uiState.update { state ->
                    if (profileSelectionVersion.get() != selectionVersion) return@update state
                    val current = state.selectedProfile ?: return@update state
                    if (current.employee.id != targetEmployee.id) return@update state

                    when (result) {
                        is PermissionMutationResult.Updated -> {
                            state.copy(
                                selectedProfile = current.copy(
                                    permissions = current.permissions + (result.permission.permissionCode to result.permission.isAllowed),
                                    mutatingPermissionCode = null,
                                    permissionsErrorMessage = null
                                )
                            )
                        }
                        is PermissionMutationResult.Revoked -> {
                            val actualAllowed = result.permission?.isAllowed ?: false
                            state.copy(
                                selectedProfile = current.copy(
                                    permissions = current.permissions + (permissionCode to actualAllowed),
                                    mutatingPermissionCode = null,
                                    permissionsErrorMessage = null
                                )
                            )
                        }
                        PermissionMutationResult.TargetUserInactive -> {
                            state.copy(
                                selectedProfile = current.copy(
                                    mutatingPermissionCode = null,
                                    permissionsErrorMessage = "Karyawan berstatus nonaktif. Pemberian atau perubahan izin ditolak hingga akun diaktifkan kembali."
                                )
                            )
                        }
                        PermissionMutationResult.ActorNotActiveOwner -> {
                            state.copy(
                                selectedProfile = current.copy(
                                    mutatingPermissionCode = null,
                                    permissionsErrorMessage = "Hanya akun OWNER aktif yang dapat mengubah izin karyawan."
                                )
                            )
                        }
                        PermissionMutationResult.UnauthenticatedSession,
                        PermissionMutationResult.InvalidSession,
                        PermissionMutationResult.ActorNotFound -> {
                            state.copy(
                                selectedProfile = current.copy(
                                    mutatingPermissionCode = null,
                                    permissionsErrorMessage = "Sesi OWNER tidak valid atau sudah berakhir. Silakan masuk ulang."
                                )
                            )
                        }
                        PermissionMutationResult.TargetUserNotFound,
                        PermissionMutationResult.TargetNotEmployee,
                        PermissionMutationResult.TenantMismatch,
                        PermissionMutationResult.SelfGrantForbidden,
                        PermissionMutationResult.UnknownPermissionCode,
                        PermissionMutationResult.InvalidInput -> {
                            state.copy(
                                selectedProfile = current.copy(
                                    mutatingPermissionCode = null,
                                    permissionsErrorMessage = "Izin tidak dapat diperbarui untuk akun karyawan ini."
                                )
                            )
                        }
                        is PermissionMutationResult.DatabaseError -> {
                            state.copy(
                                selectedProfile = current.copy(
                                    mutatingPermissionCode = null,
                                    permissionsErrorMessage = result.message
                                )
                            )
                        }
                    }
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                _uiState.update { state ->
                    if (profileSelectionVersion.get() != selectionVersion) return@update state
                    val current = state.selectedProfile ?: return@update state
                    if (current.employee.id != targetEmployee.id) return@update state
                    state.copy(
                        selectedProfile = current.copy(
                            mutatingPermissionCode = null,
                            permissionsErrorMessage = e.message ?: "Gagal memperbarui izin karyawan."
                        )
                    )
                }
            } finally {
                permissionMutationInFlight = false
            }
        }
    }

    fun requestResetEmployeePin() {
        _uiState.update { state ->
            val current = state.selectedProfile ?: return@update state
            if (current.isResettingPin || resetPinInFlight) return@update state
            state.copy(
                selectedProfile = current.copy(
                    isResetPinConfirmationVisible = true,
                    resetPinErrorMessage = null
                )
            )
        }
    }

    fun dismissResetEmployeePinDialog() {
        _uiState.update { state ->
            val current = state.selectedProfile ?: return@update state
            state.copy(
                selectedProfile = current.copy(isResetPinConfirmationVisible = false)
            )
        }
    }

    fun dismissResetTemporaryPin() {
        _uiState.update { state ->
            val current = state.selectedProfile ?: return@update state
            state.copy(
                selectedProfile = current.copy(
                    resetPinTemporaryPin = null,
                    resetPinRevokedSessionsCount = null
                )
            )
        }
    }

    fun confirmResetEmployeePin() {
        val currentProfile = _uiState.value.selectedProfile ?: return
        if (resetPinInFlight || currentProfile.isResettingPin) return

        val targetEmployee = currentProfile.employee
        val selectionVersion = profileSelectionVersion.get()
        resetPinInFlight = true
        _uiState.update { state ->
            val current = state.selectedProfile ?: return@update state
            state.copy(
                selectedProfile = current.copy(
                    isResetPinConfirmationVisible = false,
                    isResettingPin = true,
                    resetPinErrorMessage = null,
                    resetPinTemporaryPin = null,
                    resetPinRevokedSessionsCount = null
                )
            )
        }

        viewModelScope.launch {
            try {
                when (val result = userRepository.resetEmployeePin(targetEmployee.id)) {
                    is EmployeePinResetResult.Reset -> {
                        val updatedUser = result.outcome.user
                        _uiState.update { state ->
                            val updatedEmployees = state.employees.map { existing ->
                                if (existing.id == updatedUser.id) updatedUser else existing
                            }
                            val updatedProfile = if (profileSelectionVersion.get() == selectionVersion &&
                                state.selectedProfile?.employee?.id == updatedUser.id
                            ) {
                                state.selectedProfile.copy(
                                    employee = updatedUser,
                                    isResettingPin = false,
                                    resetPinErrorMessage = null,
                                    resetPinTemporaryPin = result.outcome.temporaryPin,
                                    resetPinRevokedSessionsCount = result.outcome.revokedSessionsCount
                                )
                            } else {
                                state.selectedProfile
                            }
                            state.copy(
                                employees = updatedEmployees,
                                selectedProfile = updatedProfile
                            )
                        }
                    }
                    EmployeePinResetResult.ActorNotActiveOwner -> {
                        updateResetPinFailure(
                            selectionVersion = selectionVersion,
                            targetEmployeeId = targetEmployee.id,
                            message = "Hanya akun OWNER aktif yang dapat mereset PIN karyawan."
                        )
                    }
                    EmployeePinResetResult.UnauthenticatedSession,
                    EmployeePinResetResult.InvalidSession -> {
                        updateResetPinFailure(
                            selectionVersion = selectionVersion,
                            targetEmployeeId = targetEmployee.id,
                            message = "Sesi OWNER tidak valid atau sudah berakhir. Silakan masuk ulang."
                        )
                    }
                    EmployeePinResetResult.TargetUserNotFound,
                    EmployeePinResetResult.TargetNotEmployee,
                    EmployeePinResetResult.TenantMismatch -> {
                        updateResetPinFailure(
                            selectionVersion = selectionVersion,
                            targetEmployeeId = targetEmployee.id,
                            message = "Akun karyawan tidak valid untuk reset PIN."
                        )
                    }
                    is EmployeePinResetResult.DatabaseError -> {
                        updateResetPinFailure(
                            selectionVersion = selectionVersion,
                            targetEmployeeId = targetEmployee.id,
                            message = result.message
                        )
                    }
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                updateResetPinFailure(
                    selectionVersion = selectionVersion,
                    targetEmployeeId = targetEmployee.id,
                    message = e.message ?: "Gagal mereset PIN karyawan."
                )
            } finally {
                resetPinInFlight = false
            }
        }
    }

    private fun updateResetPinFailure(
        selectionVersion: Long,
        targetEmployeeId: String,
        message: String
    ) {
        _uiState.update { state ->
            if (profileSelectionVersion.get() != selectionVersion) return@update state
            val current = state.selectedProfile ?: return@update state
            if (current.employee.id != targetEmployeeId) return@update state
            state.copy(
                selectedProfile = current.copy(
                    isResettingPin = false,
                    resetPinErrorMessage = message,
                    resetPinTemporaryPin = null,
                    resetPinRevokedSessionsCount = null
                )
            )
        }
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
                        _uiState.update { state ->
                            val updatedProfile = state.selectedProfile?.let { currentProfile ->
                                val freshEmployee = result.employees.firstOrNull {
                                    it.id == currentProfile.employee.id
                                }
                                if (freshEmployee != null) {
                                    currentProfile.copy(employee = freshEmployee)
                                } else {
                                    currentProfile
                                }
                            }
                            state.copy(
                                isLoading = false,
                                employees = result.employees,
                                feedbackErrorMessage = null,
                                selectedProfile = updatedProfile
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
                            val updatedProfile = if (state.selectedProfile?.employee?.id == result.user.id) {
                                state.selectedProfile.copy(
                                    employee = result.user,
                                    permissionsErrorMessage = if (result.user.status == UserStatus.ACTIVE) {
                                        null
                                    } else {
                                        state.selectedProfile.permissionsErrorMessage
                                    }
                                )
                            } else {
                                state.selectedProfile
                            }
                            state.copy(
                                updatingEmployeeId = null,
                                employees = state.employees.map { existing ->
                                    if (existing.id == result.user.id) result.user else existing
                                },
                                selectedProfile = updatedProfile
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
        private val userRepositoryProvider: () -> UserRepository,
        private val userPermissionRepositoryProvider: () -> UserPermissionRepository? = { null }
    ) : ViewModelProvider.Factory {
        @Suppress("UNCHECKED_CAST")
        override fun <T : ViewModel> create(modelClass: Class<T>): T {
            if (modelClass.isAssignableFrom(EmployeeManagementViewModel::class.java)) {
                return EmployeeManagementViewModel(
                    userRepository = userRepositoryProvider(),
                    userPermissionRepository = userPermissionRepositoryProvider()
                ) as T
            }
            throw IllegalArgumentException("Unknown ViewModel class: ${modelClass.name}")
        }
    }
}
