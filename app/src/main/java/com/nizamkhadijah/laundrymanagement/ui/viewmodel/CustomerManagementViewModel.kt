package com.nizamkhadijah.laundrymanagement.ui.viewmodel

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.nizamkhadijah.laundrymanagement.data.repository.CustomerRepository
import com.nizamkhadijah.laundrymanagement.domain.customer.FinishingPreferenceOption
import com.nizamkhadijah.laundrymanagement.domain.customer.FragrancePreferenceOption
import com.nizamkhadijah.laundrymanagement.domain.customer.OperationalCustomerPreferences
import com.nizamkhadijah.laundrymanagement.domain.customer.WashHandlingPreferenceOption
import com.nizamkhadijah.laundrymanagement.domain.model.Customer
import com.nizamkhadijah.laundrymanagement.domain.model.CustomerDetail
import com.nizamkhadijah.laundrymanagement.domain.model.CustomerDetailResult
import com.nizamkhadijah.laundrymanagement.domain.model.CustomerDuplicateCandidate
import com.nizamkhadijah.laundrymanagement.domain.model.CustomerDuplicateCheckResult
import com.nizamkhadijah.laundrymanagement.domain.model.CustomerFollowUp
import com.nizamkhadijah.laundrymanagement.domain.model.CustomerFollowUpMutationResult
import com.nizamkhadijah.laundrymanagement.domain.model.CustomerFollowUpType
import com.nizamkhadijah.laundrymanagement.domain.model.CustomerMutationResult
import com.nizamkhadijah.laundrymanagement.domain.model.CustomerNote
import com.nizamkhadijah.laundrymanagement.domain.model.CustomerNoteMutationResult
import com.nizamkhadijah.laundrymanagement.domain.model.CustomerNoteType
import com.nizamkhadijah.laundrymanagement.domain.model.CustomerPageResult
import com.nizamkhadijah.laundrymanagement.domain.model.CustomerPreference
import com.nizamkhadijah.laundrymanagement.domain.model.CustomerPreferenceDeleteResult
import com.nizamkhadijah.laundrymanagement.domain.model.CustomerStatus
import com.nizamkhadijah.laundrymanagement.domain.model.CustomerStatusFilter
import com.nizamkhadijah.laundrymanagement.domain.model.OperationalPreferencesSaveResult
import com.nizamkhadijah.laundrymanagement.domain.model.User
import com.nizamkhadijah.laundrymanagement.domain.model.UserRole
import com.nizamkhadijah.laundrymanagement.domain.model.UserStatus
import java.util.concurrent.atomic.AtomicLong
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

enum class CustomerCrmTab {
    NOTES,
    PREFERENCES,
    FOLLOW_UPS
}

enum class CreditLimitMode {
    NO_FACILITY,
    UNLIMITED,
    CUSTOM_LIMIT
}

enum class FollowUpDuePreset(val offsetMillis: Long?) {
    NONE(null),
    TODAY_4H(4L * 60L * 60L * 1000L),
    TOMORROW(24L * 60L * 60L * 1000L),
    NEXT_WEEK(7L * 24L * 60L * 60L * 1000L)
}

data class CustomerFormDialogState(
    val isVisible: Boolean = false,
    val editingCustomerId: String? = null,
    val name: String = "",
    val phone: String = "",
    val address: String = "",
    val notes: String = "",
    val canSetInitialCreditLimit: Boolean = false,
    val creditLimitMode: CreditLimitMode = CreditLimitMode.NO_FACILITY,
    val creditLimitCustomInput: String = "",
    val creditLimitReason: String = "",
    val duplicateWarnings: List<CustomerDuplicateCandidate> = emptyList(),
    val isCheckingDuplicates: Boolean = false,
    val isSubmitting: Boolean = false,
    val formError: String? = null
)

data class CreditLimitDialogState(
    val isVisible: Boolean = false,
    val customerId: String = "",
    val customerName: String = "",
    val mode: CreditLimitMode = CreditLimitMode.NO_FACILITY,
    val customAmountInput: String = "",
    val reason: String = "",
    val isSubmitting: Boolean = false,
    val error: String? = null
)

data class CustomerStatusConfirmState(
    val isVisible: Boolean = false,
    val customerId: String = "",
    val customerName: String = "",
    val targetStatus: CustomerStatus = CustomerStatus.ARCHIVED,
    val isSubmitting: Boolean = false
)

data class CustomerNoteDeleteConfirmState(
    val isVisible: Boolean = false,
    val note: CustomerNote? = null,
    val isSubmitting: Boolean = false
)

data class CustomerNoteFormState(
    val isVisible: Boolean = false,
    val customerId: String = "",
    val editingNoteId: String? = null,
    val noteType: CustomerNoteType = CustomerNoteType.GENERAL,
    val content: String = "",
    val isSubmitting: Boolean = false,
    val error: String? = null
)

data class CustomerPreferenceFormState(
    val isVisible: Boolean = false,
    val customerId: String = "",
    val aroma: FragrancePreferenceOption? = null,
    val washHandlings: Set<WashHandlingPreferenceOption> = emptySet(),
    val finishing: FinishingPreferenceOption? = null,
    val specialNotes: String = "",
    val hasExistingOperationalPreferences: Boolean = false,
    val isSubmitting: Boolean = false,
    val error: String? = null
)

data class CustomerFollowUpFormState(
    val isVisible: Boolean = false,
    val customerId: String = "",
    val followUpType: CustomerFollowUpType = CustomerFollowUpType.SERVICE,
    val description: String = "",
    val duePreset: FollowUpDuePreset = FollowUpDuePreset.NONE,
    val assignedUserId: String? = null,
    val isSubmitting: Boolean = false,
    val error: String? = null
)

data class CustomerManagementUiState(
    val query: String = "",
    val statusFilter: CustomerStatusFilter = CustomerStatusFilter.ACTIVE,
    val customers: List<Customer> = emptyList(),
    val currentPage: Int = 0,
    val hasMore: Boolean = false,
    val totalInBusiness: Int = 0,
    val isLoading: Boolean = false,
    val isLoadingMore: Boolean = false,
    val hasLoadedOnce: Boolean = false,
    val isPermissionDenied: Boolean = false,
    val errorMessage: String? = null,
    val selectedCustomerId: String? = null,
    val selectedDetail: CustomerDetail? = null,
    val isDetailLoading: Boolean = false,
    val detailErrorMessage: String? = null,
    val activeCrmTab: CustomerCrmTab = CustomerCrmTab.NOTES,
    val mutatingNoteId: String? = null,
    val mutatingPreferenceId: String? = null,
    val mutatingFollowUpId: String? = null,
    val customerForm: CustomerFormDialogState = CustomerFormDialogState(),
    val creditLimitDialog: CreditLimitDialogState = CreditLimitDialogState(),
    val statusConfirmDialog: CustomerStatusConfirmState = CustomerStatusConfirmState(),
    val noteForm: CustomerNoteFormState = CustomerNoteFormState(),
    val noteDeleteDialog: CustomerNoteDeleteConfirmState = CustomerNoteDeleteConfirmState(),
    val preferenceForm: CustomerPreferenceFormState = CustomerPreferenceFormState(),
    val followUpForm: CustomerFollowUpFormState = CustomerFollowUpFormState(),
    val feedbackMessage: String? = null,
    val isFeedbackError: Boolean = false,
    val postCreateDuplicateWarnings: List<CustomerDuplicateCandidate> = emptyList()
)

class CustomerManagementViewModel(
    private val customerRepository: CustomerRepository
) : ViewModel() {

    private val _uiState = MutableStateFlow(CustomerManagementUiState())
    val uiState: StateFlow<CustomerManagementUiState> = _uiState.asStateFlow()

    private val listRequestVersion = AtomicLong(0L)
    private val detailRequestVersion = AtomicLong(0L)
    private val duplicateCheckVersion = AtomicLong(0L)

    private var listJob: Job? = null
    private var detailJob: Job? = null
    private var duplicateCheckJob: Job? = null

    @Volatile
    private var mutationInFlight: Boolean = false

    fun ensureLoaded() {
        val current = _uiState.value
        if (!current.hasLoadedOnce && !current.isLoading) {
            loadCustomersPage(page = 0, append = false)
        }
    }

    fun refreshCustomers() {
        loadCustomersPage(page = 0, append = false)
        val selectedId = _uiState.value.selectedCustomerId
        if (selectedId != null) {
            loadCustomerDetail(selectedId)
        }
    }

    fun onSearchQueryChanged(query: String) {
        if (_uiState.value.query == query && _uiState.value.hasLoadedOnce) return
        _uiState.update {
            it.copy(
                query = query,
                errorMessage = null
            )
        }
        loadCustomersPage(page = 0, append = false)
    }

    fun onStatusFilterSelected(filter: CustomerStatusFilter) {
        if (_uiState.value.statusFilter == filter && _uiState.value.hasLoadedOnce) return
        _uiState.update {
            it.copy(
                statusFilter = filter,
                errorMessage = null
            )
        }
        loadCustomersPage(page = 0, append = false)
    }

    fun loadMoreCustomers() {
        val current = _uiState.value
        if (current.isLoading || current.isLoadingMore || !current.hasMore) return
        loadCustomersPage(page = current.currentPage + 1, append = true)
    }

    fun selectCustomer(customerId: String) {
        _uiState.update {
            it.copy(
                selectedCustomerId = customerId,
                isDetailLoading = true,
                detailErrorMessage = null,
                feedbackMessage = null
            )
        }
        loadCustomerDetail(customerId)
    }

    fun closeCustomerDetail() {
        detailRequestVersion.incrementAndGet()
        detailJob?.cancel()
        _uiState.update {
            it.copy(
                selectedCustomerId = null,
                selectedDetail = null,
                isDetailLoading = false,
                detailErrorMessage = null
            )
        }
    }

    fun retryCustomerDetail() {
        val id = _uiState.value.selectedCustomerId ?: return
        loadCustomerDetail(id)
    }

    fun selectCrmTab(tab: CustomerCrmTab) {
        _uiState.update { it.copy(activeCrmTab = tab) }
    }

    fun dismissFeedback() {
        _uiState.update {
            it.copy(
                feedbackMessage = null,
                isFeedbackError = false,
                postCreateDuplicateWarnings = emptyList()
            )
        }
    }

    fun openCreateCustomerDialog(activeUser: User?) {
        val canSetCredit = activeUser?.role == UserRole.OWNER && activeUser.status == UserStatus.ACTIVE
        duplicateCheckVersion.incrementAndGet()
        duplicateCheckJob?.cancel()
        _uiState.update {
            it.copy(
                customerForm = CustomerFormDialogState(
                    isVisible = true,
                    editingCustomerId = null,
                    canSetInitialCreditLimit = canSetCredit
                ),
                feedbackMessage = null,
                postCreateDuplicateWarnings = emptyList()
            )
        }
    }

    fun openEditCustomerDialog(customer: Customer) {
        duplicateCheckVersion.incrementAndGet()
        duplicateCheckJob?.cancel()
        _uiState.update {
            it.copy(
                customerForm = CustomerFormDialogState(
                    isVisible = true,
                    editingCustomerId = customer.id,
                    name = customer.name,
                    phone = customer.phone.orEmpty(),
                    address = customer.address.orEmpty(),
                    notes = customer.notes.orEmpty(),
                    canSetInitialCreditLimit = false
                ),
                feedbackMessage = null
            )
        }
        scheduleDuplicateCheck()
    }

    fun dismissCustomerFormDialog() {
        if (_uiState.value.customerForm.isSubmitting) return
        duplicateCheckVersion.incrementAndGet()
        duplicateCheckJob?.cancel()
        _uiState.update { it.copy(customerForm = CustomerFormDialogState()) }
    }

    fun onCustomerFormNameChange(value: String) {
        _uiState.update { state ->
            if (state.customerForm.isSubmitting) return@update state
            state.copy(
                customerForm = state.customerForm.copy(
                    name = value,
                    formError = null
                )
            )
        }
        scheduleDuplicateCheck()
    }

    fun onCustomerFormPhoneChange(value: String) {
        _uiState.update { state ->
            if (state.customerForm.isSubmitting) return@update state
            state.copy(
                customerForm = state.customerForm.copy(
                    phone = value,
                    formError = null
                )
            )
        }
        scheduleDuplicateCheck()
    }

    fun onCustomerFormAddressChange(value: String) {
        _uiState.update { state ->
            if (state.customerForm.isSubmitting) return@update state
            state.copy(customerForm = state.customerForm.copy(address = value, formError = null))
        }
    }

    fun onCustomerFormNotesChange(value: String) {
        _uiState.update { state ->
            if (state.customerForm.isSubmitting) return@update state
            state.copy(customerForm = state.customerForm.copy(notes = value, formError = null))
        }
    }

    fun onCustomerFormCreditModeChange(mode: CreditLimitMode) {
        _uiState.update { state ->
            if (state.customerForm.isSubmitting) return@update state
            state.copy(
                customerForm = state.customerForm.copy(
                    creditLimitMode = mode,
                    formError = null
                )
            )
        }
    }

    fun onCustomerFormCreditAmountChange(value: String) {
        val digitsOnly = value.filter { it.isDigit() }
        _uiState.update { state ->
            if (state.customerForm.isSubmitting) return@update state
            state.copy(
                customerForm = state.customerForm.copy(
                    creditLimitCustomInput = digitsOnly,
                    formError = null
                )
            )
        }
    }

    fun onCustomerFormCreditReasonChange(value: String) {
        _uiState.update { state ->
            if (state.customerForm.isSubmitting) return@update state
            state.copy(customerForm = state.customerForm.copy(creditLimitReason = value, formError = null))
        }
    }

    fun openDuplicateCandidateProfile(customerId: String) {
        duplicateCheckVersion.incrementAndGet()
        duplicateCheckJob?.cancel()
        _uiState.update { it.copy(customerForm = CustomerFormDialogState()) }
        selectCustomer(customerId)
    }

    fun submitCustomerForm() {
        val form = _uiState.value.customerForm
        if (mutationInFlight || form.isSubmitting) return
        val trimmedName = form.name.trim()
        if (trimmedName.isEmpty()) {
            _uiState.update {
                it.copy(customerForm = form.copy(formError = "Nama pelanggan wajib diisi."))
            }
            return
        }

        val initialLimitAmount: Long? = if (form.editingCustomerId == null && form.canSetInitialCreditLimit) {
            when (form.creditLimitMode) {
                CreditLimitMode.NO_FACILITY -> 0L
                CreditLimitMode.UNLIMITED -> null
                CreditLimitMode.CUSTOM_LIMIT -> {
                    val parsed = form.creditLimitCustomInput.trim().toLongOrNull()
                    if (parsed == null || parsed <= 0L) {
                        _uiState.update {
                            it.copy(
                                customerForm = form.copy(
                                    formError = "Nominal limit kredit harus berupa angka bulat > 0."
                                )
                            )
                        }
                        return
                    }
                    parsed
                }
            }
        } else {
            0L
        }

        val requiresCreditReason = form.editingCustomerId == null &&
            form.canSetInitialCreditLimit &&
            initialLimitAmount != 0L
        if (requiresCreditReason && form.creditLimitReason.trim().isEmpty()) {
            _uiState.update {
                it.copy(
                    customerForm = form.copy(
                        formError = "Alasan penetapan limit kredit wajib diisi."
                    )
                )
            }
            return
        }

        mutationInFlight = true
        _uiState.update {
            it.copy(customerForm = form.copy(isSubmitting = true, formError = null))
        }

        viewModelScope.launch {
            try {
                val result = if (form.editingCustomerId == null) {
                    customerRepository.createCustomer(
                        name = trimmedName,
                        phone = form.phone.trim().ifEmpty { null },
                        address = form.address.trim().ifEmpty { null },
                        notes = form.notes.trim().ifEmpty { null },
                        creditLimitAmount = initialLimitAmount,
                        creditLimitReason = form.creditLimitReason.trim().ifEmpty { null }
                    )
                } else {
                    customerRepository.updateCustomer(
                        customerId = form.editingCustomerId,
                        name = trimmedName,
                        phone = form.phone.trim().ifEmpty { null },
                        address = form.address.trim().ifEmpty { null },
                        notes = form.notes.trim().ifEmpty { null }
                    )
                }

                when (result) {
                    is CustomerMutationResult.Success -> {
                        val saved = result.customer
                        val feedback = if (form.editingCustomerId == null) {
                            "Pelanggan ${saved.name} (${saved.customerNumber}) berhasil ditambahkan."
                        } else {
                            "Profil ${saved.name} berhasil diperbarui."
                        }
                        _uiState.update { state ->
                            state.copy(
                                customerForm = CustomerFormDialogState(),
                                selectedCustomerId = saved.id,
                                feedbackMessage = feedback,
                                isFeedbackError = false,
                                postCreateDuplicateWarnings = result.duplicateWarnings
                            )
                        }
                        loadCustomersPage(page = 0, append = false)
                        loadCustomerDetail(saved.id)
                    }
                    is CustomerMutationResult.InvalidInput -> {
                        _uiState.update {
                            it.copy(
                                customerForm = form.copy(
                                    isSubmitting = false,
                                    formError = result.message
                                )
                            )
                        }
                    }
                    CustomerMutationResult.ReasonRequired -> {
                        _uiState.update {
                            it.copy(
                                customerForm = form.copy(
                                    isSubmitting = false,
                                    formError = "Alasan penetapan limit kredit wajib diisi."
                                )
                            )
                        }
                    }
                    CustomerMutationResult.OwnerRequiredForCreditLimit -> {
                        _uiState.update {
                            it.copy(
                                customerForm = form.copy(
                                    isSubmitting = false,
                                    formError = "Hanya OWNER aktif yang dapat mengatur limit kredit."
                                )
                            )
                        }
                    }
                    CustomerMutationResult.PermissionDenied -> {
                        _uiState.update {
                            it.copy(
                                customerForm = form.copy(
                                    isSubmitting = false,
                                    formError = "Akses pelanggan ditolak untuk akun ini."
                                )
                            )
                        }
                    }
                    CustomerMutationResult.UnauthenticatedSession,
                    CustomerMutationResult.InvalidSession -> {
                        _uiState.update {
                            it.copy(
                                customerForm = form.copy(
                                    isSubmitting = false,
                                    formError = "Sesi aktif tidak valid. Silakan login ulang."
                                )
                            )
                        }
                    }
                    CustomerMutationResult.NotFound -> {
                        _uiState.update {
                            it.copy(
                                customerForm = form.copy(
                                    isSubmitting = false,
                                    formError = "Data pelanggan tidak ditemukan."
                                )
                            )
                        }
                    }
                    is CustomerMutationResult.DatabaseError -> {
                        _uiState.update {
                            it.copy(
                                customerForm = form.copy(
                                    isSubmitting = false,
                                    formError = result.message
                                )
                            )
                        }
                    }
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                _uiState.update {
                    it.copy(
                        customerForm = form.copy(
                            isSubmitting = false,
                            formError = e.message ?: "Gagal menyimpan data pelanggan."
                        )
                    )
                }
            } finally {
                mutationInFlight = false
            }
        }
    }

    fun requestArchiveOrReactivate(customer: Customer) {
        val targetStatus = if (customer.status == CustomerStatus.ACTIVE) {
            CustomerStatus.ARCHIVED
        } else {
            CustomerStatus.ACTIVE
        }
        _uiState.update {
            it.copy(
                statusConfirmDialog = CustomerStatusConfirmState(
                    isVisible = true,
                    customerId = customer.id,
                    customerName = customer.name,
                    targetStatus = targetStatus
                )
            )
        }
    }

    fun dismissStatusConfirmDialog() {
        if (_uiState.value.statusConfirmDialog.isSubmitting) return
        _uiState.update { it.copy(statusConfirmDialog = CustomerStatusConfirmState()) }
    }

    fun confirmStatusChange() {
        val dialog = _uiState.value.statusConfirmDialog
        if (mutationInFlight || dialog.isSubmitting || !dialog.isVisible) return

        mutationInFlight = true
        _uiState.update {
            it.copy(statusConfirmDialog = dialog.copy(isSubmitting = true))
        }

        viewModelScope.launch {
            try {
                val result = if (dialog.targetStatus == CustomerStatus.ARCHIVED) {
                    customerRepository.archiveCustomer(dialog.customerId)
                } else {
                    customerRepository.reactivateCustomer(dialog.customerId)
                }

                when (result) {
                    is CustomerMutationResult.Success -> {
                        val verb = if (result.customer.status == CustomerStatus.ARCHIVED) {
                            "diarsipkan"
                        } else {
                            "diaktifkan kembali"
                        }
                        _uiState.update {
                            it.copy(
                                statusConfirmDialog = CustomerStatusConfirmState(),
                                feedbackMessage = "Pelanggan ${result.customer.name} berhasil $verb.",
                                isFeedbackError = false
                            )
                        }
                        loadCustomersPage(page = 0, append = false)
                        if (_uiState.value.selectedCustomerId == result.customer.id) {
                            loadCustomerDetail(result.customer.id)
                        }
                    }
                    else -> {
                        val msg = mapMutationFailure(result)
                        _uiState.update {
                            it.copy(
                                statusConfirmDialog = CustomerStatusConfirmState(),
                                feedbackMessage = msg,
                                isFeedbackError = true
                            )
                        }
                    }
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                _uiState.update {
                    it.copy(
                        statusConfirmDialog = CustomerStatusConfirmState(),
                        feedbackMessage = e.message ?: "Gagal memperbarui status pelanggan.",
                        isFeedbackError = true
                    )
                }
            } finally {
                mutationInFlight = false
            }
        }
    }

    fun openCreditLimitDialog(customer: Customer) {
        val initialMode = when (val limit = customer.creditLimitAmount) {
            null -> CreditLimitMode.UNLIMITED
            0L -> CreditLimitMode.NO_FACILITY
            else -> CreditLimitMode.CUSTOM_LIMIT
        }
        val initialInput = customer.creditLimitAmount?.takeIf { it > 0L }?.toString().orEmpty()
        _uiState.update {
            it.copy(
                creditLimitDialog = CreditLimitDialogState(
                    isVisible = true,
                    customerId = customer.id,
                    customerName = customer.name,
                    mode = initialMode,
                    customAmountInput = initialInput,
                    reason = ""
                )
            )
        }
    }

    fun dismissCreditLimitDialog() {
        if (_uiState.value.creditLimitDialog.isSubmitting) return
        _uiState.update { it.copy(creditLimitDialog = CreditLimitDialogState()) }
    }

    fun onCreditLimitModeChange(mode: CreditLimitMode) {
        _uiState.update { state ->
            if (state.creditLimitDialog.isSubmitting) return@update state
            state.copy(creditLimitDialog = state.creditLimitDialog.copy(mode = mode, error = null))
        }
    }

    fun onCreditLimitAmountChange(value: String) {
        val digitsOnly = value.filter { it.isDigit() }
        _uiState.update { state ->
            if (state.creditLimitDialog.isSubmitting) return@update state
            state.copy(
                creditLimitDialog = state.creditLimitDialog.copy(
                    customAmountInput = digitsOnly,
                    error = null
                )
            )
        }
    }

    fun onCreditLimitReasonChange(value: String) {
        _uiState.update { state ->
            if (state.creditLimitDialog.isSubmitting) return@update state
            state.copy(creditLimitDialog = state.creditLimitDialog.copy(reason = value, error = null))
        }
    }

    fun submitCreditLimitChange() {
        val dialog = _uiState.value.creditLimitDialog
        if (mutationInFlight || dialog.isSubmitting || !dialog.isVisible) return

        val newLimit: Long? = when (dialog.mode) {
            CreditLimitMode.NO_FACILITY -> 0L
            CreditLimitMode.UNLIMITED -> null
            CreditLimitMode.CUSTOM_LIMIT -> {
                val parsed = dialog.customAmountInput.trim().toLongOrNull()
                if (parsed == null || parsed <= 0L) {
                    _uiState.update {
                        it.copy(
                            creditLimitDialog = dialog.copy(
                                error = "Nominal limit kredit harus > 0."
                            )
                        )
                    }
                    return
                }
                parsed
            }
        }
        val trimmedReason = dialog.reason.trim()
        if (trimmedReason.isEmpty()) {
            _uiState.update {
                it.copy(
                    creditLimitDialog = dialog.copy(
                        error = "Alasan perubahan limit kredit wajib diisi."
                    )
                )
            }
            return
        }

        mutationInFlight = true
        _uiState.update {
            it.copy(creditLimitDialog = dialog.copy(isSubmitting = true, error = null))
        }

        viewModelScope.launch {
            try {
                when (
                    val result = customerRepository.updateCreditLimit(
                        customerId = dialog.customerId,
                        newCreditLimitAmount = newLimit,
                        reason = trimmedReason
                    )
                ) {
                    is CustomerMutationResult.Success -> {
                        _uiState.update {
                            it.copy(
                                creditLimitDialog = CreditLimitDialogState(),
                                feedbackMessage = "Limit kredit ${result.customer.name} berhasil diperbarui.",
                                isFeedbackError = false
                            )
                        }
                        loadCustomersPage(page = 0, append = false)
                        loadCustomerDetail(dialog.customerId)
                    }
                    else -> {
                        val msg = mapMutationFailure(result)
                        _uiState.update {
                            it.copy(
                                creditLimitDialog = dialog.copy(
                                    isSubmitting = false,
                                    error = msg
                                )
                            )
                        }
                    }
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                _uiState.update {
                    it.copy(
                        creditLimitDialog = dialog.copy(
                            isSubmitting = false,
                            error = e.message ?: "Gagal memperbarui limit kredit."
                        )
                    )
                }
            } finally {
                mutationInFlight = false
            }
        }
    }

    fun openAddNoteDialog(customerId: String) {
        _uiState.update {
            it.copy(
                noteForm = CustomerNoteFormState(
                    isVisible = true,
                    customerId = customerId,
                    editingNoteId = null
                )
            )
        }
    }

    fun openEditNoteDialog(note: CustomerNote) {
        _uiState.update {
            it.copy(
                noteForm = CustomerNoteFormState(
                    isVisible = true,
                    customerId = note.customerId,
                    editingNoteId = note.id,
                    noteType = note.noteType,
                    content = note.content
                )
            )
        }
    }

    fun dismissNoteDialog() {
        if (_uiState.value.noteForm.isSubmitting) return
        _uiState.update { it.copy(noteForm = CustomerNoteFormState()) }
    }

    fun onNoteTypeChange(noteType: CustomerNoteType) {
        _uiState.update { state ->
            if (state.noteForm.isSubmitting) return@update state
            state.copy(noteForm = state.noteForm.copy(noteType = noteType, error = null))
        }
    }

    fun onNoteContentChange(value: String) {
        _uiState.update { state ->
            if (state.noteForm.isSubmitting) return@update state
            state.copy(noteForm = state.noteForm.copy(content = value, error = null))
        }
    }

    fun submitNoteForm() {
        val form = _uiState.value.noteForm
        if (mutationInFlight || form.isSubmitting || !form.isVisible) return
        val trimmedContent = form.content.trim()
        if (trimmedContent.isEmpty()) {
            _uiState.update {
                it.copy(noteForm = form.copy(error = "Isi catatan wajib diisi."))
            }
            return
        }

        mutationInFlight = true
        _uiState.update { it.copy(noteForm = form.copy(isSubmitting = true, error = null)) }

        viewModelScope.launch {
            try {
                val result = if (form.editingNoteId == null) {
                    customerRepository.addNote(
                        customerId = form.customerId,
                        noteType = form.noteType,
                        content = trimmedContent
                    )
                } else {
                    customerRepository.updateNote(
                        noteId = form.editingNoteId,
                        noteType = form.noteType,
                        content = trimmedContent
                    )
                }
                when (result) {
                    is CustomerNoteMutationResult.Success -> {
                        _uiState.update {
                            it.copy(
                                noteForm = CustomerNoteFormState(),
                                feedbackMessage = "Catatan pelanggan berhasil disimpan.",
                                isFeedbackError = false
                            )
                        }
                        loadCustomerDetail(form.customerId)
                    }
                    is CustomerNoteMutationResult.InvalidInput -> {
                        _uiState.update {
                            it.copy(noteForm = form.copy(isSubmitting = false, error = result.message))
                        }
                    }
                    CustomerNoteMutationResult.PermissionDenied -> {
                        _uiState.update {
                            it.copy(
                                noteForm = form.copy(
                                    isSubmitting = false,
                                    error = "Akses catatan pelanggan ditolak."
                                )
                            )
                        }
                    }
                    CustomerNoteMutationResult.UnauthenticatedSession,
                    CustomerNoteMutationResult.InvalidSession -> {
                        _uiState.update {
                            it.copy(
                                noteForm = form.copy(
                                    isSubmitting = false,
                                    error = "Sesi aktif tidak valid. Silakan login ulang."
                                )
                            )
                        }
                    }
                    CustomerNoteMutationResult.NotFound -> {
                        _uiState.update {
                            it.copy(
                                noteForm = form.copy(
                                    isSubmitting = false,
                                    error = "Catatan atau pelanggan tidak ditemukan."
                                )
                            )
                        }
                    }
                    is CustomerNoteMutationResult.DatabaseError -> {
                        _uiState.update {
                            it.copy(noteForm = form.copy(isSubmitting = false, error = result.message))
                        }
                    }
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                _uiState.update {
                    it.copy(
                        noteForm = form.copy(
                            isSubmitting = false,
                            error = e.message ?: "Gagal menyimpan catatan."
                        )
                    )
                }
            } finally {
                mutationInFlight = false
            }
        }
    }

    fun archiveNote(note: CustomerNote) {
        if (mutationInFlight || _uiState.value.mutatingNoteId != null) return
        mutationInFlight = true
        _uiState.update { it.copy(mutatingNoteId = note.id) }
        viewModelScope.launch {
            try {
                when (val result = customerRepository.archiveNote(note.id)) {
                    is CustomerNoteMutationResult.Success -> {
                        _uiState.update {
                            it.copy(
                                mutatingNoteId = null,
                                feedbackMessage = "Catatan diarsipkan.",
                                isFeedbackError = false
                            )
                        }
                        loadCustomerDetail(note.customerId)
                    }
                    else -> {
                        val msg = when (result) {
                            is CustomerNoteMutationResult.InvalidInput -> result.message
                            is CustomerNoteMutationResult.DatabaseError -> result.message
                            CustomerNoteMutationResult.PermissionDenied -> "Akses ditolak."
                            else -> "Gagal mengarsipkan catatan."
                        }
                        _uiState.update {
                            it.copy(
                                mutatingNoteId = null,
                                feedbackMessage = msg,
                                isFeedbackError = true
                            )
                        }
                    }
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                _uiState.update {
                    it.copy(
                        mutatingNoteId = null,
                        feedbackMessage = e.message ?: "Gagal mengarsipkan catatan.",
                        isFeedbackError = true
                    )
                }
            } finally {
                mutationInFlight = false
            }
        }
    }

    fun requestDeleteNote(note: CustomerNote) {
        if (mutationInFlight || _uiState.value.mutatingNoteId != null) return
        _uiState.update {
            it.copy(
                noteDeleteDialog = CustomerNoteDeleteConfirmState(
                    isVisible = true,
                    note = note,
                    isSubmitting = false
                )
            )
        }
    }

    fun dismissDeleteNoteDialog() {
        if (_uiState.value.noteDeleteDialog.isSubmitting) return
        _uiState.update {
            it.copy(noteDeleteDialog = CustomerNoteDeleteConfirmState())
        }
    }

    fun confirmDeleteNote() {
        val dialog = _uiState.value.noteDeleteDialog
        if (!dialog.isVisible || dialog.note == null || dialog.isSubmitting || mutationInFlight) return
        deleteNoteInternal(dialog.note)
    }

    fun deleteNote(note: CustomerNote) {
        if (mutationInFlight || _uiState.value.mutatingNoteId != null) return
        deleteNoteInternal(note)
    }

    private fun deleteNoteInternal(note: CustomerNote) {
        mutationInFlight = true
        _uiState.update {
            it.copy(
                noteDeleteDialog = it.noteDeleteDialog.copy(isSubmitting = true),
                mutatingNoteId = note.id
            )
        }
        viewModelScope.launch {
            try {
                when (val result = customerRepository.deleteNote(note.id)) {
                    is CustomerNoteMutationResult.Success -> {
                        _uiState.update {
                            it.copy(
                                noteDeleteDialog = CustomerNoteDeleteConfirmState(),
                                mutatingNoteId = null,
                                feedbackMessage = "Catatan berhasil dihapus permanen.",
                                isFeedbackError = false
                            )
                        }
                        loadCustomerDetail(note.customerId)
                    }
                    else -> {
                        val msg = when (result) {
                            is CustomerNoteMutationResult.InvalidInput -> result.message
                            is CustomerNoteMutationResult.DatabaseError -> result.message
                            CustomerNoteMutationResult.PermissionDenied -> "Akses ditolak."
                            CustomerNoteMutationResult.NotFound -> "Catatan tidak ditemukan."
                            else -> "Gagal menghapus catatan."
                        }
                        _uiState.update {
                            it.copy(
                                noteDeleteDialog = CustomerNoteDeleteConfirmState(),
                                mutatingNoteId = null,
                                feedbackMessage = msg,
                                isFeedbackError = true
                            )
                        }
                    }
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                _uiState.update {
                    it.copy(
                        noteDeleteDialog = CustomerNoteDeleteConfirmState(),
                        mutatingNoteId = null,
                        feedbackMessage = e.message ?: "Gagal menghapus catatan.",
                        isFeedbackError = true
                    )
                }
            } finally {
                mutationInFlight = false
            }
        }
    }
    fun openOperationalPreferencesDialog(customerId: String) {
        val currentPrefs = _uiState.value.selectedDetail
            ?.takeIf { it.customer.id == customerId }
            ?.preferences
            .orEmpty()
        val parsed = OperationalCustomerPreferences.parse(currentPrefs)
        _uiState.update {
            it.copy(
                preferenceForm = CustomerPreferenceFormState(
                    isVisible = true,
                    customerId = customerId,
                    aroma = parsed.aroma,
                    washHandlings = parsed.washHandlings,
                    finishing = parsed.finishing,
                    specialNotes = parsed.specialNotes,
                    hasExistingOperationalPreferences = parsed.hasAnyCanonicalOperationalRow ||
                        parsed.hasAnyOperationalPreference
                )
            )
        }
    }

    fun dismissPreferenceDialog() {
        if (_uiState.value.preferenceForm.isSubmitting) return
        _uiState.update { it.copy(preferenceForm = CustomerPreferenceFormState()) }
    }

    fun onSelectAromaPreference(option: FragrancePreferenceOption) {
        _uiState.update { state ->
            if (state.preferenceForm.isSubmitting) return@update state
            val next = if (state.preferenceForm.aroma == option) null else option
            state.copy(preferenceForm = state.preferenceForm.copy(aroma = next, error = null))
        }
    }

    fun onToggleWashHandlingPreference(option: WashHandlingPreferenceOption) {
        _uiState.update { state ->
            if (state.preferenceForm.isSubmitting) return@update state
            val current = state.preferenceForm.washHandlings
            val next = if (option in current) current - option else current + option
            state.copy(preferenceForm = state.preferenceForm.copy(washHandlings = next, error = null))
        }
    }

    fun onSelectFinishingPreference(option: FinishingPreferenceOption) {
        _uiState.update { state ->
            if (state.preferenceForm.isSubmitting) return@update state
            val next = if (state.preferenceForm.finishing == option) null else option
            state.copy(preferenceForm = state.preferenceForm.copy(finishing = next, error = null))
        }
    }

    fun onSpecialNotesPreferenceChange(value: String) {
        _uiState.update { state ->
            if (state.preferenceForm.isSubmitting) return@update state
            state.copy(preferenceForm = state.preferenceForm.copy(specialNotes = value, error = null))
        }
    }

    fun submitPreferenceForm() {
        val form = _uiState.value.preferenceForm
        if (mutationInFlight || form.isSubmitting || !form.isVisible) return

        val hasSelection = form.aroma != null ||
            form.washHandlings.isNotEmpty() ||
            form.finishing != null ||
            form.specialNotes.trim().isNotEmpty()

        if (!hasSelection && !form.hasExistingOperationalPreferences) {
            _uiState.update {
                it.copy(
                    preferenceForm = form.copy(
                        error = "Pilih minimal satu preferensi atau isi catatan khusus."
                    )
                )
            }
            return
        }

        mutationInFlight = true
        _uiState.update { it.copy(preferenceForm = form.copy(isSubmitting = true, error = null)) }

        viewModelScope.launch {
            try {
                when (
                    val result = customerRepository.saveOperationalPreferences(
                        customerId = form.customerId,
                        aroma = form.aroma,
                        washHandlings = form.washHandlings,
                        finishing = form.finishing,
                        specialNotes = form.specialNotes
                    )
                ) {
                    is OperationalPreferencesSaveResult.Success -> {
                        _uiState.update {
                            it.copy(
                                preferenceForm = CustomerPreferenceFormState(),
                                feedbackMessage = "Preferensi pelanggan berhasil disimpan.",
                                isFeedbackError = false
                            )
                        }
                        loadCustomerDetail(form.customerId)
                    }
                    is OperationalPreferencesSaveResult.InvalidInput -> {
                        _uiState.update {
                            it.copy(preferenceForm = form.copy(isSubmitting = false, error = result.message))
                        }
                    }
                    OperationalPreferencesSaveResult.PermissionDenied -> {
                        _uiState.update {
                            it.copy(
                                preferenceForm = form.copy(
                                    isSubmitting = false,
                                    error = "Akses preferensi pelanggan ditolak."
                                )
                            )
                        }
                    }
                    OperationalPreferencesSaveResult.UnauthenticatedSession,
                    OperationalPreferencesSaveResult.InvalidSession -> {
                        _uiState.update {
                            it.copy(
                                preferenceForm = form.copy(
                                    isSubmitting = false,
                                    error = "Sesi aktif tidak valid. Silakan login ulang."
                                )
                            )
                        }
                    }
                    OperationalPreferencesSaveResult.NotFound -> {
                        _uiState.update {
                            it.copy(
                                preferenceForm = form.copy(
                                    isSubmitting = false,
                                    error = "Pelanggan tidak ditemukan."
                                )
                            )
                        }
                    }
                    is OperationalPreferencesSaveResult.DatabaseError -> {
                        _uiState.update {
                            it.copy(preferenceForm = form.copy(isSubmitting = false, error = result.message))
                        }
                    }
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                _uiState.update {
                    it.copy(
                        preferenceForm = form.copy(
                            isSubmitting = false,
                            error = e.message ?: "Gagal menyimpan preferensi."
                        )
                    )
                }
            } finally {
                mutationInFlight = false
            }
        }
    }

    fun deletePreference(preference: CustomerPreference) {
        if (mutationInFlight || _uiState.value.mutatingPreferenceId != null) return
        mutationInFlight = true
        _uiState.update { it.copy(mutatingPreferenceId = preference.id) }
        viewModelScope.launch {
            try {
                when (val result = customerRepository.deletePreference(preference.id)) {
                    CustomerPreferenceDeleteResult.Deleted -> {
                        _uiState.update {
                            it.copy(
                                mutatingPreferenceId = null,
                                feedbackMessage = "Preferensi ${preference.preferenceKey} dihapus.",
                                isFeedbackError = false
                            )
                        }
                        loadCustomerDetail(preference.customerId)
                    }
                    else -> {
                        val msg = when (result) {
                            is CustomerPreferenceDeleteResult.DatabaseError -> result.message
                            CustomerPreferenceDeleteResult.PermissionDenied -> "Akses ditolak."
                            else -> "Gagal menghapus preferensi."
                        }
                        _uiState.update {
                            it.copy(
                                mutatingPreferenceId = null,
                                feedbackMessage = msg,
                                isFeedbackError = true
                            )
                        }
                    }
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                _uiState.update {
                    it.copy(
                        mutatingPreferenceId = null,
                        feedbackMessage = e.message ?: "Gagal menghapus preferensi.",
                        isFeedbackError = true
                    )
                }
            } finally {
                mutationInFlight = false
            }
        }
    }

    fun openAddFollowUpDialog(customerId: String) {
        _uiState.update {
            it.copy(
                followUpForm = CustomerFollowUpFormState(
                    isVisible = true,
                    customerId = customerId
                )
            )
        }
    }

    fun dismissFollowUpDialog() {
        if (_uiState.value.followUpForm.isSubmitting) return
        _uiState.update { it.copy(followUpForm = CustomerFollowUpFormState()) }
    }

    fun onFollowUpTypeChange(type: CustomerFollowUpType) {
        _uiState.update { state ->
            if (state.followUpForm.isSubmitting) return@update state
            state.copy(followUpForm = state.followUpForm.copy(followUpType = type, error = null))
        }
    }

    fun onFollowUpDescriptionChange(value: String) {
        _uiState.update { state ->
            if (state.followUpForm.isSubmitting) return@update state
            state.copy(followUpForm = state.followUpForm.copy(description = value, error = null))
        }
    }

    fun onFollowUpDuePresetChange(preset: FollowUpDuePreset) {
        _uiState.update { state ->
            if (state.followUpForm.isSubmitting) return@update state
            state.copy(followUpForm = state.followUpForm.copy(duePreset = preset, error = null))
        }
    }

    fun onFollowUpAssigneeChange(userId: String?) {
        _uiState.update { state ->
            if (state.followUpForm.isSubmitting) return@update state
            state.copy(followUpForm = state.followUpForm.copy(assignedUserId = userId, error = null))
        }
    }

    fun submitFollowUpForm() {
        val form = _uiState.value.followUpForm
        if (mutationInFlight || form.isSubmitting || !form.isVisible) return
        val trimmedDesc = form.description.trim()
        if (trimmedDesc.isEmpty()) {
            _uiState.update {
                it.copy(followUpForm = form.copy(error = "Deskripsi tindak lanjut wajib diisi."))
            }
            return
        }

        val dueAtMillis = form.duePreset.offsetMillis?.let { offset ->
            System.currentTimeMillis() + offset
        }

        mutationInFlight = true
        _uiState.update { it.copy(followUpForm = form.copy(isSubmitting = true, error = null)) }

        viewModelScope.launch {
            try {
                when (
                    val result = customerRepository.createFollowUp(
                        customerId = form.customerId,
                        followUpType = form.followUpType,
                        description = trimmedDesc,
                        dueAt = dueAtMillis,
                        assignedUserId = form.assignedUserId
                    )
                ) {
                    is CustomerFollowUpMutationResult.Success -> {
                        _uiState.update {
                            it.copy(
                                followUpForm = CustomerFollowUpFormState(),
                                feedbackMessage = "Tindak lanjut baru berhasil dijadwalkan.",
                                isFeedbackError = false
                            )
                        }
                        loadCustomerDetail(form.customerId)
                    }
                    is CustomerFollowUpMutationResult.InvalidInput -> {
                        _uiState.update {
                            it.copy(followUpForm = form.copy(isSubmitting = false, error = result.message))
                        }
                    }
                    CustomerFollowUpMutationResult.AssignedUserNotFound -> {
                        _uiState.update {
                            it.copy(
                                followUpForm = form.copy(
                                    isSubmitting = false,
                                    error = "Petugas yang dipilih tidak aktif atau tidak ditemukan."
                                )
                            )
                        }
                    }
                    CustomerFollowUpMutationResult.PermissionDenied -> {
                        _uiState.update {
                            it.copy(
                                followUpForm = form.copy(
                                    isSubmitting = false,
                                    error = "Akses tindak lanjut ditolak."
                                )
                            )
                        }
                    }
                    CustomerFollowUpMutationResult.UnauthenticatedSession,
                    CustomerFollowUpMutationResult.InvalidSession -> {
                        _uiState.update {
                            it.copy(
                                followUpForm = form.copy(
                                    isSubmitting = false,
                                    error = "Sesi aktif tidak valid. Silakan login ulang."
                                )
                            )
                        }
                    }
                    CustomerFollowUpMutationResult.InvalidTransition,
                    CustomerFollowUpMutationResult.NotFound -> {
                        _uiState.update {
                            it.copy(
                                followUpForm = form.copy(
                                    isSubmitting = false,
                                    error = "Pelanggan tidak ditemukan atau status tidak valid."
                                )
                            )
                        }
                    }
                    is CustomerFollowUpMutationResult.DatabaseError -> {
                        _uiState.update {
                            it.copy(followUpForm = form.copy(isSubmitting = false, error = result.message))
                        }
                    }
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                _uiState.update {
                    it.copy(
                        followUpForm = form.copy(
                            isSubmitting = false,
                            error = e.message ?: "Gagal menyimpan tindak lanjut."
                        )
                    )
                }
            } finally {
                mutationInFlight = false
            }
        }
    }

    fun completeFollowUp(followUp: CustomerFollowUp) {
        transitionFollowUp(followUp, complete = true)
    }

    fun cancelFollowUp(followUp: CustomerFollowUp) {
        transitionFollowUp(followUp, complete = false)
    }

    private fun transitionFollowUp(followUp: CustomerFollowUp, complete: Boolean) {
        if (mutationInFlight || _uiState.value.mutatingFollowUpId != null) return
        mutationInFlight = true
        _uiState.update { it.copy(mutatingFollowUpId = followUp.id) }
        viewModelScope.launch {
            try {
                val result = if (complete) {
                    customerRepository.completeFollowUp(followUp.id)
                } else {
                    customerRepository.cancelFollowUp(followUp.id)
                }
                when (result) {
                    is CustomerFollowUpMutationResult.Success -> {
                        val verb = if (complete) "diselesaikan" else "dibatalkan"
                        _uiState.update {
                            it.copy(
                                mutatingFollowUpId = null,
                                feedbackMessage = "Tindak lanjut berhasil $verb.",
                                isFeedbackError = false
                            )
                        }
                        loadCustomerDetail(followUp.customerId)
                    }
                    else -> {
                        val msg = when (result) {
                            CustomerFollowUpMutationResult.InvalidTransition ->
                                "Tindak lanjut sudah berstatus final dan tidak dapat diubah lagi."
                            CustomerFollowUpMutationResult.PermissionDenied -> "Akses ditolak."
                            is CustomerFollowUpMutationResult.DatabaseError -> result.message
                            else -> "Gagal memperbarui status tindak lanjut."
                        }
                        _uiState.update {
                            it.copy(
                                mutatingFollowUpId = null,
                                feedbackMessage = msg,
                                isFeedbackError = true
                            )
                        }
                    }
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                _uiState.update {
                    it.copy(
                        mutatingFollowUpId = null,
                        feedbackMessage = e.message ?: "Gagal memperbarui tindak lanjut.",
                        isFeedbackError = true
                    )
                }
            } finally {
                mutationInFlight = false
            }
        }
    }

    fun resetForSessionChange() {
        listRequestVersion.incrementAndGet()
        detailRequestVersion.incrementAndGet()
        duplicateCheckVersion.incrementAndGet()
        listJob?.cancel()
        detailJob?.cancel()
        duplicateCheckJob?.cancel()
        mutationInFlight = false
        _uiState.value = CustomerManagementUiState()
    }

    private fun loadCustomersPage(page: Int, append: Boolean) {
        val version = listRequestVersion.incrementAndGet()
        listJob?.cancel()
        val querySnapshot = _uiState.value.query
        val filterSnapshot = _uiState.value.statusFilter

        _uiState.update { state ->
            state.copy(
                isLoading = !append,
                isLoadingMore = append,
                errorMessage = null,
                isPermissionDenied = false
            )
        }

        listJob = viewModelScope.launch {
            try {
                when (
                    val result = customerRepository.listCustomers(
                        query = querySnapshot,
                        statusFilter = filterSnapshot,
                        page = page,
                        pageSize = CustomerRepository.DEFAULT_PAGE_SIZE
                    )
                ) {
                    is CustomerPageResult.Success -> {
                        _uiState.update { state ->
                            if (listRequestVersion.get() != version) return@update state
                            val merged = if (append) {
                                (state.customers + result.page.items).distinctBy { it.id }
                            } else {
                                result.page.items
                            }
                            state.copy(
                                customers = merged,
                                currentPage = result.page.page,
                                hasMore = result.page.hasMore,
                                totalInBusiness = result.page.totalInBusiness,
                                isLoading = false,
                                isLoadingMore = false,
                                hasLoadedOnce = true,
                                isPermissionDenied = false,
                                errorMessage = null
                            )
                        }
                    }
                    CustomerPageResult.PermissionDenied -> {
                        _uiState.update { state ->
                            if (listRequestVersion.get() != version) return@update state
                            state.copy(
                                customers = emptyList(),
                                isLoading = false,
                                isLoadingMore = false,
                                hasLoadedOnce = true,
                                isPermissionDenied = true,
                                errorMessage = null
                            )
                        }
                    }
                    CustomerPageResult.UnauthenticatedSession,
                    CustomerPageResult.InvalidSession -> {
                        _uiState.update { state ->
                            if (listRequestVersion.get() != version) return@update state
                            state.copy(
                                customers = emptyList(),
                                isLoading = false,
                                isLoadingMore = false,
                                hasLoadedOnce = true,
                                isPermissionDenied = false,
                                errorMessage = "Sesi aktif tidak valid atau sudah berakhir. Silakan login ulang."
                            )
                        }
                    }
                    is CustomerPageResult.DatabaseError -> {
                        _uiState.update { state ->
                            if (listRequestVersion.get() != version) return@update state
                            state.copy(
                                isLoading = false,
                                isLoadingMore = false,
                                hasLoadedOnce = true,
                                errorMessage = result.message
                            )
                        }
                    }
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                _uiState.update { state ->
                    if (listRequestVersion.get() != version) return@update state
                    state.copy(
                        isLoading = false,
                        isLoadingMore = false,
                        hasLoadedOnce = true,
                        errorMessage = e.message ?: "Gagal memuat daftar pelanggan."
                    )
                }
            }
        }
    }

    private fun loadCustomerDetail(customerId: String) {
        val version = detailRequestVersion.incrementAndGet()
        detailJob?.cancel()
        detailJob = viewModelScope.launch {
            try {
                when (val result = customerRepository.getCustomerDetail(customerId)) {
                    is CustomerDetailResult.Success -> {
                        _uiState.update { state ->
                            if (detailRequestVersion.get() != version) return@update state
                            state.copy(
                                selectedDetail = result.detail,
                                isDetailLoading = false,
                                detailErrorMessage = null
                            )
                        }
                    }
                    CustomerDetailResult.NotFound -> {
                        _uiState.update { state ->
                            if (detailRequestVersion.get() != version) return@update state
                            state.copy(
                                selectedDetail = null,
                                isDetailLoading = false,
                                detailErrorMessage = "Profil pelanggan tidak ditemukan."
                            )
                        }
                    }
                    CustomerDetailResult.PermissionDenied -> {
                        _uiState.update { state ->
                            if (detailRequestVersion.get() != version) return@update state
                            state.copy(
                                selectedDetail = null,
                                isDetailLoading = false,
                                detailErrorMessage = "Akun tidak memiliki izin Lihat Data Pelanggan (CUSTOMER_VIEW)."
                            )
                        }
                    }
                    CustomerDetailResult.UnauthenticatedSession,
                    CustomerDetailResult.InvalidSession -> {
                        _uiState.update { state ->
                            if (detailRequestVersion.get() != version) return@update state
                            state.copy(
                                selectedDetail = null,
                                isDetailLoading = false,
                                detailErrorMessage = "Sesi aktif tidak valid. Silakan login ulang."
                            )
                        }
                    }
                    is CustomerDetailResult.DatabaseError -> {
                        _uiState.update { state ->
                            if (detailRequestVersion.get() != version) return@update state
                            state.copy(
                                isDetailLoading = false,
                                detailErrorMessage = result.message
                            )
                        }
                    }
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                _uiState.update { state ->
                    if (detailRequestVersion.get() != version) return@update state
                    state.copy(
                        isDetailLoading = false,
                        detailErrorMessage = e.message ?: "Gagal memuat detail pelanggan."
                    )
                }
            }
        }
    }

    private fun scheduleDuplicateCheck() {
        val version = duplicateCheckVersion.incrementAndGet()
        duplicateCheckJob?.cancel()
        val form = _uiState.value.customerForm
        if (!form.isVisible) return
        val nameTrimmed = form.name.trim()
        val phoneTrimmed = form.phone.trim()
        if (nameTrimmed.isEmpty() && phoneTrimmed.isEmpty()) {
            _uiState.update {
                it.copy(
                    customerForm = it.customerForm.copy(
                        duplicateWarnings = emptyList(),
                        isCheckingDuplicates = false
                    )
                )
            }
            return
        }

        _uiState.update {
            it.copy(customerForm = it.customerForm.copy(isCheckingDuplicates = true))
        }

        duplicateCheckJob = viewModelScope.launch {
            delay(180)
            try {
                when (
                    val result = customerRepository.findDuplicateCandidates(
                        name = nameTrimmed,
                        phone = phoneTrimmed.ifEmpty { null },
                        excludeCustomerId = form.editingCustomerId
                    )
                ) {
                    is CustomerDuplicateCheckResult.Success -> {
                        _uiState.update { state ->
                            if (duplicateCheckVersion.get() != version || !state.customerForm.isVisible) {
                                return@update state
                            }
                            state.copy(
                                customerForm = state.customerForm.copy(
                                    duplicateWarnings = result.candidates,
                                    isCheckingDuplicates = false
                                )
                            )
                        }
                    }
                    else -> {
                        _uiState.update { state ->
                            if (duplicateCheckVersion.get() != version || !state.customerForm.isVisible) {
                                return@update state
                            }
                            state.copy(
                                customerForm = state.customerForm.copy(isCheckingDuplicates = false)
                            )
                        }
                    }
                }
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                _uiState.update { state ->
                    if (duplicateCheckVersion.get() != version) return@update state
                    state.copy(customerForm = state.customerForm.copy(isCheckingDuplicates = false))
                }
            }
        }
    }

    private fun mapMutationFailure(result: CustomerMutationResult): String {
        return when (result) {
            is CustomerMutationResult.InvalidInput -> result.message
            CustomerMutationResult.OwnerRequiredForCreditLimit ->
                "Hanya akun OWNER aktif yang dapat mengubah limit kredit."
            CustomerMutationResult.ReasonRequired ->
                "Alasan perubahan wajib diisi."
            CustomerMutationResult.PermissionDenied ->
                "Akun tidak memiliki izin untuk aksi pelanggan ini."
            CustomerMutationResult.UnauthenticatedSession,
            CustomerMutationResult.InvalidSession ->
                "Sesi aktif tidak valid. Silakan login ulang."
            CustomerMutationResult.NotFound ->
                "Pelanggan tidak ditemukan."
            is CustomerMutationResult.DatabaseError -> result.message
            is CustomerMutationResult.Success -> ""
        }
    }

    class Factory(
        private val customerRepositoryProvider: () -> CustomerRepository
    ) : ViewModelProvider.Factory {
        @Suppress("UNCHECKED_CAST")
        override fun <T : ViewModel> create(modelClass: Class<T>): T {
            if (modelClass.isAssignableFrom(CustomerManagementViewModel::class.java)) {
                return CustomerManagementViewModel(
                    customerRepository = customerRepositoryProvider()
                ) as T
            }
            throw IllegalArgumentException("Unknown ViewModel class: ${modelClass.name}")
        }
    }
}
