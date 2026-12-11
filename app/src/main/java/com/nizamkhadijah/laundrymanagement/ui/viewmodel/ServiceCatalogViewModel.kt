package com.nizamkhadijah.laundrymanagement.ui.viewmodel

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.nizamkhadijah.laundrymanagement.data.repository.ServiceCatalogRepository
import com.nizamkhadijah.laundrymanagement.domain.catalog.ServicePricingCalculator
import com.nizamkhadijah.laundrymanagement.domain.model.CatalogDeleteResult
import com.nizamkhadijah.laundrymanagement.domain.model.CatalogStatus
import com.nizamkhadijah.laundrymanagement.domain.model.FeeApplicabilityScope
import com.nizamkhadijah.laundrymanagement.domain.model.FeeApplicationMode
import com.nizamkhadijah.laundrymanagement.domain.model.FeeCalculationType
import com.nizamkhadijah.laundrymanagement.domain.model.ServiceAdditionalFee
import com.nizamkhadijah.laundrymanagement.domain.model.ServiceAdditionalFeeMutationResult
import com.nizamkhadijah.laundrymanagement.domain.model.ServiceCatalogQueryResult
import com.nizamkhadijah.laundrymanagement.domain.model.ServiceCatalogSnapshot
import com.nizamkhadijah.laundrymanagement.domain.model.ServiceCategory
import com.nizamkhadijah.laundrymanagement.domain.model.ServiceCategoryMutationResult
import com.nizamkhadijah.laundrymanagement.domain.model.ServiceItem
import com.nizamkhadijah.laundrymanagement.domain.model.ServiceMutationResult
import com.nizamkhadijah.laundrymanagement.domain.model.ServicePricingMode
import com.nizamkhadijah.laundrymanagement.domain.model.ServiceUnitCode
import com.nizamkhadijah.laundrymanagement.domain.model.ServiceVariant
import com.nizamkhadijah.laundrymanagement.domain.model.ServiceVariantMutationResult
import com.nizamkhadijah.laundrymanagement.domain.model.VariantAdjustmentType
import com.nizamkhadijah.laundrymanagement.domain.model.VariantPricingMode
import com.nizamkhadijah.laundrymanagement.domain.model.WeightRoundingMode
import com.nizamkhadijah.laundrymanagement.ui.util.M2Formatting
import java.util.concurrent.atomic.AtomicLong
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

enum class ServiceCatalogTab {
    SERVICES,
    CATEGORIES,
    FEES,
    SIMULATOR
}

data class CategoryFormDialogState(
    val isVisible: Boolean = false,
    val editingCategoryId: String? = null,
    val code: String = "",
    val name: String = "",
    val description: String = "",
    val sortOrderInput: String = "0",
    val isSubmitting: Boolean = false,
    val error: String? = null
)

data class ServiceFormDialogState(
    val isVisible: Boolean = false,
    val editingServiceId: String? = null,
    val categoryId: String = "",
    val serviceCode: String = "",
    val name: String = "",
    val unitCode: ServiceUnitCode = ServiceUnitCode.KG,
    val pricingMode: ServicePricingMode = ServicePricingMode.PER_WEIGHT,
    val basePriceInput: String = "",
    val durationInput: String = "",
    val description: String = "",
    val isSubmitting: Boolean = false,
    val error: String? = null
)

data class VariantFormDialogState(
    val isVisible: Boolean = false,
    val editingVariantId: String? = null,
    val serviceId: String = "",
    val serviceName: String = "",
    val variantCode: String = "",
    val name: String = "",
    val pricingMode: VariantPricingMode = VariantPricingMode.FIXED_PRICE,
    val fixedPriceInput: String = "",
    val adjustmentType: VariantAdjustmentType = VariantAdjustmentType.FIXED_AMOUNT,
    val adjustmentValueInput: String = "",
    val weightRoundingMode: WeightRoundingMode = WeightRoundingMode.NONE,
    val roundingIncrementInput: String = "",
    val minWeightInput: String = "",
    val minFeeInput: String = "",
    val cutoffTimeInput: String = "",
    val isSubmitting: Boolean = false,
    val error: String? = null
)

data class AdditionalFeeFormDialogState(
    val isVisible: Boolean = false,
    val editingFeeId: String? = null,
    val applicabilityScope: FeeApplicabilityScope = FeeApplicabilityScope.SERVICE_ITEM,
    val serviceId: String? = null,
    val feeCode: String = "",
    val name: String = "",
    val calculationType: FeeCalculationType = FeeCalculationType.FIXED,
    val amountInput: String = "",
    val percentageInput: String = "",
    val isOptional: Boolean = true,
    val applicationMode: FeeApplicationMode = FeeApplicationMode.MANUAL,
    val description: String = "",
    val isSubmitting: Boolean = false,
    val error: String? = null
)

data class PriceSimulatorUiState(
    val selectedServiceId: String? = null,
    val selectedVariantId: String? = null,
    val weightKgInput: String = "1",
    val quantityInput: String = "1",
    val selectedFeeIds: Set<String> = emptySet(),
    val breakdown: ServicePricingCalculator.PricePreviewBreakdown? = null,
    val errorMessage: String? = null
)

data class ServiceCatalogUiState(
    val isOpen: Boolean = false,
    val activeTab: ServiceCatalogTab = ServiceCatalogTab.SERVICES,
    val selectedCategoryFilterId: String? = null,
    val isLoading: Boolean = false,
    val errorMessage: String? = null,
    val snapshot: ServiceCatalogSnapshot? = null,
    val mutatingItemId: String? = null,
    val feedbackMessage: String? = null,
    val isFeedbackError: Boolean = false,
    val categoryForm: CategoryFormDialogState = CategoryFormDialogState(),
    val serviceForm: ServiceFormDialogState = ServiceFormDialogState(),
    val variantForm: VariantFormDialogState = VariantFormDialogState(),
    val feeForm: AdditionalFeeFormDialogState = AdditionalFeeFormDialogState(),
    val simulator: PriceSimulatorUiState = PriceSimulatorUiState()
)

class ServiceCatalogViewModel(
    private val serviceCatalogRepository: ServiceCatalogRepository
) : ViewModel() {

    private val _uiState = MutableStateFlow(ServiceCatalogUiState())
    val uiState: StateFlow<ServiceCatalogUiState> = _uiState.asStateFlow()

    private val loadVersion = AtomicLong(0L)
    private var loadJob: Job? = null

    @Volatile
    private var mutationInFlight: Boolean = false

    fun openCatalog() {
        _uiState.update {
            it.copy(
                isOpen = true,
                errorMessage = null,
                feedbackMessage = null
            )
        }
        refreshCatalog()
    }

    fun closeCatalog() {
        loadVersion.incrementAndGet()
        loadJob?.cancel()
        _uiState.update {
            it.copy(
                isOpen = false,
                categoryForm = CategoryFormDialogState(),
                serviceForm = ServiceFormDialogState(),
                variantForm = VariantFormDialogState(),
                feeForm = AdditionalFeeFormDialogState()
            )
        }
    }

    fun selectTab(tab: ServiceCatalogTab) {
        _uiState.update { state ->
            val updated = state.copy(activeTab = tab)
            if (tab == ServiceCatalogTab.SIMULATOR) {
                recalculateSimulatorState(updated)
            } else {
                updated
            }
        }
    }

    fun selectCategoryFilter(categoryId: String?) {
        _uiState.update { it.copy(selectedCategoryFilterId = categoryId) }
    }

    fun dismissFeedback() {
        _uiState.update { it.copy(feedbackMessage = null, isFeedbackError = false) }
    }

    fun refreshCatalog() {
        val version = loadVersion.incrementAndGet()
        loadJob?.cancel()
        _uiState.update { it.copy(isLoading = true, errorMessage = null) }

        loadJob = viewModelScope.launch {
            try {
                when (val result = serviceCatalogRepository.getCatalogSnapshot()) {
                    is ServiceCatalogQueryResult.Success -> {
                        _uiState.update { state ->
                            if (loadVersion.get() != version) return@update state
                            val nextState = state.copy(
                                isLoading = false,
                                errorMessage = null,
                                snapshot = result.snapshot
                            )
                            recalculateSimulatorState(nextState)
                        }
                    }
                    ServiceCatalogQueryResult.UnauthenticatedSession,
                    ServiceCatalogQueryResult.InvalidSession -> {
                        _uiState.update { state ->
                            if (loadVersion.get() != version) return@update state
                            state.copy(
                                isLoading = false,
                                snapshot = null,
                                errorMessage = "Sesi aktif tidak valid atau sudah berakhir. Silakan login ulang."
                            )
                        }
                    }
                    is ServiceCatalogQueryResult.DatabaseError -> {
                        _uiState.update { state ->
                            if (loadVersion.get() != version) return@update state
                            state.copy(
                                isLoading = false,
                                errorMessage = result.message
                            )
                        }
                    }
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                _uiState.update { state ->
                    if (loadVersion.get() != version) return@update state
                    state.copy(
                        isLoading = false,
                        errorMessage = e.message ?: "Gagal memuat katalog layanan."
                    )
                }
            }
        }
    }

    // ---- Categories (B6) ----

    fun openAddCategoryDialog() {
        val nextSortOrder = (_uiState.value.snapshot?.categories?.maxOfOrNull { it.sortOrder } ?: -1) + 1
        _uiState.update {
            it.copy(
                categoryForm = CategoryFormDialogState(
                    isVisible = true,
                    sortOrderInput = nextSortOrder.coerceAtLeast(0).toString()
                )
            )
        }
    }

    fun openEditCategoryDialog(category: ServiceCategory) {
        _uiState.update {
            it.copy(
                categoryForm = CategoryFormDialogState(
                    isVisible = true,
                    editingCategoryId = category.id,
                    code = category.code,
                    name = category.name,
                    description = category.description.orEmpty(),
                    sortOrderInput = category.sortOrder.toString()
                )
            )
        }
    }

    fun dismissCategoryDialog() {
        if (_uiState.value.categoryForm.isSubmitting) return
        _uiState.update { it.copy(categoryForm = CategoryFormDialogState()) }
    }

    fun onCategoryCodeChange(value: String) {
        _uiState.update { state ->
            if (state.categoryForm.isSubmitting) return@update state
            state.copy(categoryForm = state.categoryForm.copy(code = value, error = null))
        }
    }

    fun onCategoryNameChange(value: String) {
        _uiState.update { state ->
            if (state.categoryForm.isSubmitting) return@update state
            state.copy(categoryForm = state.categoryForm.copy(name = value, error = null))
        }
    }

    fun onCategoryDescriptionChange(value: String) {
        _uiState.update { state ->
            if (state.categoryForm.isSubmitting) return@update state
            state.copy(categoryForm = state.categoryForm.copy(description = value, error = null))
        }
    }

    fun onCategorySortOrderChange(value: String) {
        val digits = value.filter { it.isDigit() }
        _uiState.update { state ->
            if (state.categoryForm.isSubmitting) return@update state
            state.copy(categoryForm = state.categoryForm.copy(sortOrderInput = digits, error = null))
        }
    }

    fun submitCategoryForm() {
        val form = _uiState.value.categoryForm
        if (mutationInFlight || form.isSubmitting || !form.isVisible) return

        val sortOrder = form.sortOrderInput.trim().ifEmpty { "0" }.toIntOrNull()
        if (sortOrder == null || sortOrder < 0) {
            _uiState.update {
                it.copy(categoryForm = form.copy(error = "Urutan tampil harus berupa angka ≥ 0."))
            }
            return
        }

        mutationInFlight = true
        _uiState.update { it.copy(categoryForm = form.copy(isSubmitting = true, error = null)) }

        viewModelScope.launch {
            try {
                val result = if (form.editingCategoryId == null) {
                    serviceCatalogRepository.createCategory(
                        code = form.code,
                        name = form.name,
                        description = form.description.trim().ifEmpty { null },
                        sortOrder = sortOrder
                    )
                } else {
                    serviceCatalogRepository.updateCategory(
                        categoryId = form.editingCategoryId,
                        code = form.code,
                        name = form.name,
                        description = form.description.trim().ifEmpty { null },
                        sortOrder = sortOrder
                    )
                }
                when (result) {
                    is ServiceCategoryMutationResult.Success -> {
                        _uiState.update {
                            it.copy(
                                categoryForm = CategoryFormDialogState(),
                                feedbackMessage = "Kategori ${result.category.name} berhasil disimpan.",
                                isFeedbackError = false
                            )
                        }
                        refreshCatalog()
                    }
                    is ServiceCategoryMutationResult.InvalidInput -> {
                        _uiState.update {
                            it.copy(categoryForm = form.copy(isSubmitting = false, error = result.message))
                        }
                    }
                    ServiceCategoryMutationResult.DuplicateCode -> {
                        _uiState.update {
                            it.copy(
                                categoryForm = form.copy(
                                    isSubmitting = false,
                                    error = "Kode kategori sudah digunakan."
                                )
                            )
                        }
                    }
                    ServiceCategoryMutationResult.PermissionDenied -> {
                        _uiState.update {
                            it.copy(
                                categoryForm = form.copy(
                                    isSubmitting = false,
                                    error = "Hanya OWNER atau karyawan berizin Kelola Pengaturan yang dapat mengubah katalog."
                                )
                            )
                        }
                    }
                    ServiceCategoryMutationResult.NotFound -> {
                        _uiState.update {
                            it.copy(
                                categoryForm = form.copy(
                                    isSubmitting = false,
                                    error = "Kategori tidak ditemukan."
                                )
                            )
                        }
                    }
                    ServiceCategoryMutationResult.UnauthenticatedSession,
                    ServiceCategoryMutationResult.InvalidSession -> {
                        _uiState.update {
                            it.copy(
                                categoryForm = form.copy(
                                    isSubmitting = false,
                                    error = "Sesi aktif tidak valid."
                                )
                            )
                        }
                    }
                    is ServiceCategoryMutationResult.DatabaseError -> {
                        _uiState.update {
                            it.copy(categoryForm = form.copy(isSubmitting = false, error = result.message))
                        }
                    }
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                _uiState.update {
                    it.copy(
                        categoryForm = form.copy(
                            isSubmitting = false,
                            error = e.message ?: "Gagal menyimpan kategori."
                        )
                    )
                }
            } finally {
                mutationInFlight = false
            }
        }
    }

    fun toggleCategoryStatus(category: ServiceCategory) {
        if (mutationInFlight || _uiState.value.mutatingItemId != null) return
        val nextStatus = if (category.status == CatalogStatus.ACTIVE) CatalogStatus.INACTIVE else CatalogStatus.ACTIVE
        mutationInFlight = true
        _uiState.update { it.copy(mutatingItemId = category.id) }
        viewModelScope.launch {
            try {
                when (val result = serviceCatalogRepository.setCategoryStatus(category.id, nextStatus)) {
                    is ServiceCategoryMutationResult.Success -> {
                        _uiState.update {
                            it.copy(
                                mutatingItemId = null,
                                feedbackMessage = "Status kategori ${result.category.name} diperbarui.",
                                isFeedbackError = false
                            )
                        }
                        refreshCatalog()
                    }
                    else -> {
                        _uiState.update {
                            it.copy(
                                mutatingItemId = null,
                                feedbackMessage = "Gagal memperbarui status kategori.",
                                isFeedbackError = true
                            )
                        }
                    }
                }
            } finally {
                mutationInFlight = false
            }
        }
    }

    fun deleteUnusedCategory(category: ServiceCategory) {
        runCatalogDelete(category.id, "Kategori ${category.name}") {
            serviceCatalogRepository.deleteUnusedCategory(category.id)
        }
    }

    // ---- Services (B7) ----

    fun openAddServiceDialog() {
        val categories = _uiState.value.snapshot?.categories.orEmpty()
        val defaultCategoryId = _uiState.value.selectedCategoryFilterId
            ?: categories.firstOrNull { it.status == CatalogStatus.ACTIVE }?.id
            ?: categories.firstOrNull()?.id.orEmpty()
        _uiState.update {
            it.copy(
                serviceForm = ServiceFormDialogState(
                    isVisible = true,
                    categoryId = defaultCategoryId
                )
            )
        }
    }

    fun openEditServiceDialog(service: ServiceItem) {
        _uiState.update {
            it.copy(
                serviceForm = ServiceFormDialogState(
                    isVisible = true,
                    editingServiceId = service.id,
                    categoryId = service.categoryId,
                    serviceCode = service.serviceCode,
                    name = service.name,
                    unitCode = service.unitCode,
                    pricingMode = service.pricingMode,
                    basePriceInput = service.basePrice.toString(),
                    durationInput = service.estimatedDurationMinutes?.toString().orEmpty(),
                    description = service.description.orEmpty()
                )
            )
        }
    }

    fun dismissServiceDialog() {
        if (_uiState.value.serviceForm.isSubmitting) return
        _uiState.update { it.copy(serviceForm = ServiceFormDialogState()) }
    }

    fun onServiceCategoryChange(categoryId: String) {
        _uiState.update { state ->
            if (state.serviceForm.isSubmitting) return@update state
            state.copy(serviceForm = state.serviceForm.copy(categoryId = categoryId, error = null))
        }
    }

    fun onServiceCodeChange(value: String) {
        _uiState.update { state ->
            if (state.serviceForm.isSubmitting) return@update state
            state.copy(serviceForm = state.serviceForm.copy(serviceCode = value, error = null))
        }
    }

    fun onServiceNameChange(value: String) {
        _uiState.update { state ->
            if (state.serviceForm.isSubmitting) return@update state
            state.copy(serviceForm = state.serviceForm.copy(name = value, error = null))
        }
    }

    fun onServiceUnitChange(unitCode: ServiceUnitCode) {
        _uiState.update { state ->
            if (state.serviceForm.isSubmitting) return@update state
            val nextMode = if (unitCode != ServiceUnitCode.KG &&
                state.serviceForm.pricingMode == ServicePricingMode.PER_WEIGHT
            ) {
                ServicePricingMode.PER_UNIT
            } else if (unitCode == ServiceUnitCode.KG &&
                state.serviceForm.pricingMode == ServicePricingMode.PER_UNIT
            ) {
                ServicePricingMode.PER_WEIGHT
            } else {
                state.serviceForm.pricingMode
            }
            state.copy(
                serviceForm = state.serviceForm.copy(
                    unitCode = unitCode,
                    pricingMode = nextMode,
                    error = null
                )
            )
        }
    }

    fun onServicePricingModeChange(pricingMode: ServicePricingMode) {
        _uiState.update { state ->
            if (state.serviceForm.isSubmitting) return@update state
            state.copy(serviceForm = state.serviceForm.copy(pricingMode = pricingMode, error = null))
        }
    }

    fun onServiceBasePriceChange(value: String) {
        val digits = value.filter { it.isDigit() }
        _uiState.update { state ->
            if (state.serviceForm.isSubmitting) return@update state
            state.copy(serviceForm = state.serviceForm.copy(basePriceInput = digits, error = null))
        }
    }

    fun onServiceDurationChange(value: String) {
        val digits = value.filter { it.isDigit() }
        _uiState.update { state ->
            if (state.serviceForm.isSubmitting) return@update state
            state.copy(serviceForm = state.serviceForm.copy(durationInput = digits, error = null))
        }
    }

    fun onServiceDescriptionChange(value: String) {
        _uiState.update { state ->
            if (state.serviceForm.isSubmitting) return@update state
            state.copy(serviceForm = state.serviceForm.copy(description = value, error = null))
        }
    }

    fun submitServiceForm() {
        val form = _uiState.value.serviceForm
        if (mutationInFlight || form.isSubmitting || !form.isVisible) return

        val basePrice = form.basePriceInput.trim().toLongOrNull()
        if (basePrice == null || basePrice < 0L) {
            _uiState.update {
                it.copy(serviceForm = form.copy(error = "Harga dasar wajib berupa angka ≥ 0."))
            }
            return
        }
        val duration = if (form.durationInput.trim().isEmpty()) {
            null
        } else {
            val parsed = form.durationInput.trim().toIntOrNull()
            if (parsed == null || parsed <= 0) {
                _uiState.update {
                    it.copy(serviceForm = form.copy(error = "Estimasi durasi harus > 0 menit."))
                }
                return
            }
            parsed
        }

        mutationInFlight = true
        _uiState.update { it.copy(serviceForm = form.copy(isSubmitting = true, error = null)) }

        viewModelScope.launch {
            try {
                val result = if (form.editingServiceId == null) {
                    serviceCatalogRepository.createService(
                        categoryId = form.categoryId,
                        serviceCode = form.serviceCode,
                        name = form.name,
                        unitCode = form.unitCode,
                        pricingMode = form.pricingMode,
                        basePrice = basePrice,
                        estimatedDurationMinutes = duration,
                        description = form.description.trim().ifEmpty { null }
                    )
                } else {
                    serviceCatalogRepository.updateService(
                        serviceId = form.editingServiceId,
                        categoryId = form.categoryId,
                        serviceCode = form.serviceCode,
                        name = form.name,
                        unitCode = form.unitCode,
                        pricingMode = form.pricingMode,
                        basePrice = basePrice,
                        estimatedDurationMinutes = duration,
                        description = form.description.trim().ifEmpty { null }
                    )
                }
                when (result) {
                    is ServiceMutationResult.Success -> {
                        _uiState.update {
                            it.copy(
                                serviceForm = ServiceFormDialogState(),
                                feedbackMessage = "Layanan ${result.service.name} berhasil disimpan.",
                                isFeedbackError = false
                            )
                        }
                        refreshCatalog()
                    }
                    is ServiceMutationResult.InvalidInput -> {
                        _uiState.update {
                            it.copy(serviceForm = form.copy(isSubmitting = false, error = result.message))
                        }
                    }
                    ServiceMutationResult.DuplicateCode -> {
                        _uiState.update {
                            it.copy(
                                serviceForm = form.copy(
                                    isSubmitting = false,
                                    error = "Kode layanan sudah digunakan."
                                )
                            )
                        }
                    }
                    ServiceMutationResult.CategoryNotFound -> {
                        _uiState.update {
                            it.copy(
                                serviceForm = form.copy(
                                    isSubmitting = false,
                                    error = "Kategori layanan tidak ditemukan."
                                )
                            )
                        }
                    }
                    ServiceMutationResult.PermissionDenied -> {
                        _uiState.update {
                            it.copy(
                                serviceForm = form.copy(
                                    isSubmitting = false,
                                    error = "Izin Kelola Pengaturan diperlukan untuk mengubah layanan."
                                )
                            )
                        }
                    }
                    ServiceMutationResult.NotFound -> {
                        _uiState.update {
                            it.copy(
                                serviceForm = form.copy(
                                    isSubmitting = false,
                                    error = "Layanan tidak ditemukan."
                                )
                            )
                        }
                    }
                    ServiceMutationResult.UnauthenticatedSession,
                    ServiceMutationResult.InvalidSession -> {
                        _uiState.update {
                            it.copy(
                                serviceForm = form.copy(
                                    isSubmitting = false,
                                    error = "Sesi aktif tidak valid."
                                )
                            )
                        }
                    }
                    is ServiceMutationResult.DatabaseError -> {
                        _uiState.update {
                            it.copy(serviceForm = form.copy(isSubmitting = false, error = result.message))
                        }
                    }
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                _uiState.update {
                    it.copy(
                        serviceForm = form.copy(
                            isSubmitting = false,
                            error = e.message ?: "Gagal menyimpan layanan."
                        )
                    )
                }
            } finally {
                mutationInFlight = false
            }
        }
    }

    fun toggleServiceStatus(service: ServiceItem) {
        if (mutationInFlight || _uiState.value.mutatingItemId != null) return
        val nextStatus = if (service.status == CatalogStatus.ACTIVE) CatalogStatus.INACTIVE else CatalogStatus.ACTIVE
        mutationInFlight = true
        _uiState.update { it.copy(mutatingItemId = service.id) }
        viewModelScope.launch {
            try {
                when (val result = serviceCatalogRepository.setServiceStatus(service.id, nextStatus)) {
                    is ServiceMutationResult.Success -> {
                        _uiState.update {
                            it.copy(
                                mutatingItemId = null,
                                feedbackMessage = "Status layanan ${result.service.name} diperbarui.",
                                isFeedbackError = false
                            )
                        }
                        refreshCatalog()
                    }
                    else -> {
                        _uiState.update {
                            it.copy(
                                mutatingItemId = null,
                                feedbackMessage = "Gagal memperbarui status layanan.",
                                isFeedbackError = true
                            )
                        }
                    }
                }
            } finally {
                mutationInFlight = false
            }
        }
    }

    fun deleteUnusedService(service: ServiceItem) {
        runCatalogDelete(service.id, "Layanan ${service.name}") {
            serviceCatalogRepository.deleteUnusedService(service.id)
        }
    }

    // ---- Variants (B8) ----

    fun openAddVariantDialog(service: ServiceItem) {
        _uiState.update {
            it.copy(
                variantForm = VariantFormDialogState(
                    isVisible = true,
                    serviceId = service.id,
                    serviceName = service.name
                )
            )
        }
    }

    fun openEditVariantDialog(service: ServiceItem, variant: ServiceVariant) {
        val adjInput = when {
            variant.pricingMode != VariantPricingMode.PRICE_ADJUSTMENT || variant.adjustmentValue == null -> ""
            variant.adjustmentType == VariantAdjustmentType.PERCENTAGE ->
                M2Formatting.formatBasisPointsInput(variant.adjustmentValue)
            else -> variant.adjustmentValue.toString()
        }
        _uiState.update {
            it.copy(
                variantForm = VariantFormDialogState(
                    isVisible = true,
                    editingVariantId = variant.id,
                    serviceId = service.id,
                    serviceName = service.name,
                    variantCode = variant.variantCode,
                    name = variant.name,
                    pricingMode = variant.pricingMode,
                    fixedPriceInput = variant.fixedPrice?.toString().orEmpty(),
                    adjustmentType = variant.adjustmentType ?: VariantAdjustmentType.FIXED_AMOUNT,
                    adjustmentValueInput = adjInput,
                    weightRoundingMode = variant.weightRoundingMode,
                    roundingIncrementInput = variant.weightRoundingIncrementGrams?.toString().orEmpty(),
                    minWeightInput = variant.minimumWeightGrams?.toString().orEmpty(),
                    minFeeInput = variant.minimumFee?.toString().orEmpty(),
                    cutoffTimeInput = variant.cutoffTime.orEmpty()
                )
            )
        }
    }

    fun dismissVariantDialog() {
        if (_uiState.value.variantForm.isSubmitting) return
        _uiState.update { it.copy(variantForm = VariantFormDialogState()) }
    }

    fun onVariantCodeChange(value: String) {
        _uiState.update { state ->
            if (state.variantForm.isSubmitting) return@update state
            state.copy(variantForm = state.variantForm.copy(variantCode = value, error = null))
        }
    }

    fun onVariantNameChange(value: String) {
        _uiState.update { state ->
            if (state.variantForm.isSubmitting) return@update state
            state.copy(variantForm = state.variantForm.copy(name = value, error = null))
        }
    }

    fun onVariantPricingModeChange(mode: VariantPricingMode) {
        _uiState.update { state ->
            if (state.variantForm.isSubmitting) return@update state
            state.copy(variantForm = state.variantForm.copy(pricingMode = mode, error = null))
        }
    }

    fun onVariantFixedPriceChange(value: String) {
        val digits = value.filter { it.isDigit() }
        _uiState.update { state ->
            if (state.variantForm.isSubmitting) return@update state
            state.copy(variantForm = state.variantForm.copy(fixedPriceInput = digits, error = null))
        }
    }

    fun onVariantAdjustmentTypeChange(type: VariantAdjustmentType) {
        _uiState.update { state ->
            if (state.variantForm.isSubmitting) return@update state
            state.copy(variantForm = state.variantForm.copy(adjustmentType = type, error = null))
        }
    }

    fun onVariantAdjustmentValueChange(value: String) {
        _uiState.update { state ->
            if (state.variantForm.isSubmitting) return@update state
            state.copy(variantForm = state.variantForm.copy(adjustmentValueInput = value, error = null))
        }
    }

    fun onVariantRoundingModeChange(mode: WeightRoundingMode) {
        _uiState.update { state ->
            if (state.variantForm.isSubmitting) return@update state
            val nextInc = if (mode == WeightRoundingMode.NONE) {
                ""
            } else {
                state.variantForm.roundingIncrementInput.ifBlank { "500" }
            }
            state.copy(
                variantForm = state.variantForm.copy(
                    weightRoundingMode = mode,
                    roundingIncrementInput = nextInc,
                    error = null
                )
            )
        }
    }

    fun onVariantRoundingIncrementChange(value: String) {
        val digits = value.filter { it.isDigit() }
        _uiState.update { state ->
            if (state.variantForm.isSubmitting) return@update state
            state.copy(variantForm = state.variantForm.copy(roundingIncrementInput = digits, error = null))
        }
    }

    fun onVariantMinWeightChange(value: String) {
        val digits = value.filter { it.isDigit() }
        _uiState.update { state ->
            if (state.variantForm.isSubmitting) return@update state
            state.copy(variantForm = state.variantForm.copy(minWeightInput = digits, error = null))
        }
    }

    fun onVariantMinFeeChange(value: String) {
        val digits = value.filter { it.isDigit() }
        _uiState.update { state ->
            if (state.variantForm.isSubmitting) return@update state
            state.copy(variantForm = state.variantForm.copy(minFeeInput = digits, error = null))
        }
    }

    fun onVariantCutoffTimeChange(value: String) {
        _uiState.update { state ->
            if (state.variantForm.isSubmitting) return@update state
            state.copy(variantForm = state.variantForm.copy(cutoffTimeInput = value, error = null))
        }
    }

    fun submitVariantForm() {
        val form = _uiState.value.variantForm
        if (mutationInFlight || form.isSubmitting || !form.isVisible) return

        val fixedPrice: Long?
        val adjType: VariantAdjustmentType?
        val adjValue: Long?
        when (form.pricingMode) {
            VariantPricingMode.FIXED_PRICE -> {
                fixedPrice = form.fixedPriceInput.trim().toLongOrNull()
                if (fixedPrice == null || fixedPrice < 0L) {
                    _uiState.update {
                        it.copy(variantForm = form.copy(error = "Harga tetap varian wajib diisi (≥ 0)."))
                    }
                    return
                }
                adjType = null
                adjValue = null
            }
            VariantPricingMode.PRICE_ADJUSTMENT -> {
                fixedPrice = null
                adjType = form.adjustmentType
                adjValue = when (adjType) {
                    VariantAdjustmentType.FIXED_AMOUNT -> form.adjustmentValueInput.trim().toLongOrNull()
                    VariantAdjustmentType.PERCENTAGE ->
                        M2Formatting.parsePercentToBasisPointsOrNull(
                            form.adjustmentValueInput,
                            allowNegative = true
                        )
                }
                if (adjValue == null) {
                    _uiState.update {
                        it.copy(
                            variantForm = form.copy(
                                error = "Nilai penyesuaian tidak valid. Masukkan nominal bulat atau persen (mis. 25 atau -10)."
                            )
                        )
                    }
                    return
                }
            }
        }

        val roundingInc = if (form.weightRoundingMode == WeightRoundingMode.NONE) {
            null
        } else {
            val parsed = form.roundingIncrementInput.trim().toLongOrNull()
            if (parsed == null || parsed <= 0L) {
                _uiState.update {
                    it.copy(
                        variantForm = form.copy(
                            error = "Kelipatan pembulatan (gram) wajib diisi (> 0)."
                        )
                    )
                }
                return
            }
            parsed
        }

        val minWeight = form.minWeightInput.trim().takeIf { it.isNotEmpty() }?.let { raw ->
            raw.toLongOrNull()?.takeIf { it > 0L } ?: run {
                _uiState.update {
                    it.copy(variantForm = form.copy(error = "Berat minimum harus > 0 gram."))
                }
                return
            }
        }
        val minFee = form.minFeeInput.trim().takeIf { it.isNotEmpty() }?.let { raw ->
            raw.toLongOrNull()?.takeIf { it >= 0L } ?: run {
                _uiState.update {
                    it.copy(variantForm = form.copy(error = "Tarif minimum harus ≥ 0."))
                }
                return
            }
        }

        mutationInFlight = true
        _uiState.update { it.copy(variantForm = form.copy(isSubmitting = true, error = null)) }

        viewModelScope.launch {
            try {
                val result = if (form.editingVariantId == null) {
                    serviceCatalogRepository.createVariant(
                        serviceId = form.serviceId,
                        variantCode = form.variantCode,
                        name = form.name,
                        pricingMode = form.pricingMode,
                        fixedPrice = fixedPrice,
                        adjustmentType = adjType,
                        adjustmentValue = adjValue,
                        minimumWeightGrams = minWeight,
                        minimumFee = minFee,
                        weightRoundingMode = form.weightRoundingMode,
                        weightRoundingIncrementGrams = roundingInc,
                        estimatedDurationMinutes = null,
                        cutoffTime = form.cutoffTimeInput.trim().ifEmpty { null }
                    )
                } else {
                    serviceCatalogRepository.updateVariant(
                        variantId = form.editingVariantId,
                        variantCode = form.variantCode,
                        name = form.name,
                        pricingMode = form.pricingMode,
                        fixedPrice = fixedPrice,
                        adjustmentType = adjType,
                        adjustmentValue = adjValue,
                        minimumWeightGrams = minWeight,
                        minimumFee = minFee,
                        weightRoundingMode = form.weightRoundingMode,
                        weightRoundingIncrementGrams = roundingInc,
                        estimatedDurationMinutes = null,
                        cutoffTime = form.cutoffTimeInput.trim().ifEmpty { null }
                    )
                }

                when (result) {
                    is ServiceVariantMutationResult.Success -> {
                        _uiState.update {
                            it.copy(
                                variantForm = VariantFormDialogState(),
                                feedbackMessage = "Varian ${result.variant.name} berhasil disimpan.",
                                isFeedbackError = false
                            )
                        }
                        refreshCatalog()
                    }
                    is ServiceVariantMutationResult.InvalidInput -> {
                        _uiState.update {
                            it.copy(variantForm = form.copy(isSubmitting = false, error = result.message))
                        }
                    }
                    ServiceVariantMutationResult.DuplicateCode -> {
                        _uiState.update {
                            it.copy(
                                variantForm = form.copy(
                                    isSubmitting = false,
                                    error = "Kode varian sudah digunakan pada layanan ini."
                                )
                            )
                        }
                    }
                    ServiceVariantMutationResult.PermissionDenied -> {
                        _uiState.update {
                            it.copy(
                                variantForm = form.copy(
                                    isSubmitting = false,
                                    error = "Izin Kelola Pengaturan diperlukan."
                                )
                            )
                        }
                    }
                    ServiceVariantMutationResult.ServiceNotFound,
                    ServiceVariantMutationResult.NotFound -> {
                        _uiState.update {
                            it.copy(
                                variantForm = form.copy(
                                    isSubmitting = false,
                                    error = "Layanan atau varian tidak ditemukan."
                                )
                            )
                        }
                    }
                    ServiceVariantMutationResult.UnauthenticatedSession,
                    ServiceVariantMutationResult.InvalidSession -> {
                        _uiState.update {
                            it.copy(
                                variantForm = form.copy(
                                    isSubmitting = false,
                                    error = "Sesi aktif tidak valid."
                                )
                            )
                        }
                    }
                    is ServiceVariantMutationResult.DatabaseError -> {
                        _uiState.update {
                            it.copy(variantForm = form.copy(isSubmitting = false, error = result.message))
                        }
                    }
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                _uiState.update {
                    it.copy(
                        variantForm = form.copy(
                            isSubmitting = false,
                            error = e.message ?: "Gagal menyimpan varian."
                        )
                    )
                }
            } finally {
                mutationInFlight = false
            }
        }
    }

    fun toggleVariantStatus(variant: ServiceVariant) {
        if (mutationInFlight || _uiState.value.mutatingItemId != null) return
        val nextStatus = if (variant.status == CatalogStatus.ACTIVE) CatalogStatus.INACTIVE else CatalogStatus.ACTIVE
        mutationInFlight = true
        _uiState.update { it.copy(mutatingItemId = variant.id) }
        viewModelScope.launch {
            try {
                when (val result = serviceCatalogRepository.setVariantStatus(variant.id, nextStatus)) {
                    is ServiceVariantMutationResult.Success -> {
                        _uiState.update {
                            it.copy(
                                mutatingItemId = null,
                                feedbackMessage = "Status varian ${result.variant.name} diperbarui.",
                                isFeedbackError = false
                            )
                        }
                        refreshCatalog()
                    }
                    else -> {
                        _uiState.update {
                            it.copy(
                                mutatingItemId = null,
                                feedbackMessage = "Gagal memperbarui status varian.",
                                isFeedbackError = true
                            )
                        }
                    }
                }
            } finally {
                mutationInFlight = false
            }
        }
    }

    fun deleteUnusedVariant(variant: ServiceVariant) {
        runCatalogDelete(variant.id, "Varian ${variant.name}") {
            serviceCatalogRepository.deleteUnusedVariant(variant.id)
        }
    }

    // ---- Additional Fees (B9) ----

    fun openAddFeeDialog() {
        _uiState.update {
            it.copy(feeForm = AdditionalFeeFormDialogState(isVisible = true))
        }
    }

    fun openEditFeeDialog(fee: ServiceAdditionalFee) {
        _uiState.update {
            it.copy(
                feeForm = AdditionalFeeFormDialogState(
                    isVisible = true,
                    editingFeeId = fee.id,
                    applicabilityScope = fee.applicabilityScope,
                    serviceId = fee.serviceId,
                    feeCode = fee.feeCode,
                    name = fee.name,
                    calculationType = fee.calculationType,
                    amountInput = fee.amount?.toString().orEmpty(),
                    percentageInput = fee.percentageBasisPoints?.let { bps ->
                        M2Formatting.formatBasisPointsInput(bps)
                    }.orEmpty(),
                    isOptional = fee.isOptional,
                    applicationMode = fee.applicationMode,
                    description = fee.description.orEmpty()
                )
            )
        }
    }

    fun dismissFeeDialog() {
        if (_uiState.value.feeForm.isSubmitting) return
        _uiState.update { it.copy(feeForm = AdditionalFeeFormDialogState()) }
    }

    fun onFeeScopeChange(scope: FeeApplicabilityScope) {
        _uiState.update { state ->
            if (state.feeForm.isSubmitting) return@update state
            state.copy(
                feeForm = state.feeForm.copy(
                    applicabilityScope = scope,
                    serviceId = if (scope == FeeApplicabilityScope.ORDER) null else state.feeForm.serviceId,
                    error = null
                )
            )
        }
    }

    fun onFeeServiceChange(serviceId: String?) {
        _uiState.update { state ->
            if (state.feeForm.isSubmitting) return@update state
            state.copy(feeForm = state.feeForm.copy(serviceId = serviceId, error = null))
        }
    }

    fun onFeeCodeChange(value: String) {
        _uiState.update { state ->
            if (state.feeForm.isSubmitting) return@update state
            state.copy(feeForm = state.feeForm.copy(feeCode = value, error = null))
        }
    }

    fun onFeeNameChange(value: String) {
        _uiState.update { state ->
            if (state.feeForm.isSubmitting) return@update state
            state.copy(feeForm = state.feeForm.copy(name = value, error = null))
        }
    }

    fun onFeeCalculationTypeChange(type: FeeCalculationType) {
        _uiState.update { state ->
            if (state.feeForm.isSubmitting) return@update state
            state.copy(feeForm = state.feeForm.copy(calculationType = type, error = null))
        }
    }

    fun onFeeAmountChange(value: String) {
        val digits = value.filter { it.isDigit() }
        _uiState.update { state ->
            if (state.feeForm.isSubmitting) return@update state
            state.copy(feeForm = state.feeForm.copy(amountInput = digits, error = null))
        }
    }

    fun onFeePercentageChange(value: String) {
        _uiState.update { state ->
            if (state.feeForm.isSubmitting) return@update state
            state.copy(feeForm = state.feeForm.copy(percentageInput = value, error = null))
        }
    }

    fun onFeeApplicationModeChange(mode: FeeApplicationMode) {
        _uiState.update { state ->
            if (state.feeForm.isSubmitting) return@update state
            state.copy(feeForm = state.feeForm.copy(applicationMode = mode, error = null))
        }
    }

    fun onFeeOptionalChange(isOptional: Boolean) {
        _uiState.update { state ->
            if (state.feeForm.isSubmitting) return@update state
            state.copy(feeForm = state.feeForm.copy(isOptional = isOptional, error = null))
        }
    }

    fun onFeeDescriptionChange(value: String) {
        _uiState.update { state ->
            if (state.feeForm.isSubmitting) return@update state
            state.copy(feeForm = state.feeForm.copy(description = value, error = null))
        }
    }

    fun submitFeeForm() {
        val form = _uiState.value.feeForm
        if (mutationInFlight || form.isSubmitting || !form.isVisible) return

        val amount: Long?
        val pctBps: Long?
        if (form.calculationType == FeeCalculationType.PERCENTAGE) {
            amount = null
            pctBps = M2Formatting.parsePercentToBasisPointsOrNull(
                form.percentageInput,
                allowNegative = false
            )
            if (pctBps == null || pctBps < 0L) {
                _uiState.update {
                    it.copy(
                        feeForm = form.copy(
                            error = "Persentase biaya tidak valid (contoh: 10 atau 2,5)."
                        )
                    )
                }
                return
            }
        } else {
            pctBps = null
            amount = form.amountInput.trim().toLongOrNull()
            if (amount == null || amount < 0L) {
                _uiState.update {
                    it.copy(feeForm = form.copy(error = "Nominal biaya wajib berupa angka ≥ 0."))
                }
                return
            }
        }

        val resolvedServiceId = if (form.applicabilityScope == FeeApplicabilityScope.ORDER) {
            null
        } else {
            form.serviceId
        }

        mutationInFlight = true
        _uiState.update { it.copy(feeForm = form.copy(isSubmitting = true, error = null)) }

        viewModelScope.launch {
            try {
                val result = if (form.editingFeeId == null) {
                    serviceCatalogRepository.createAdditionalFee(
                        serviceId = resolvedServiceId,
                        feeCode = form.feeCode,
                        name = form.name,
                        applicabilityScope = form.applicabilityScope,
                        calculationType = form.calculationType,
                        amount = amount,
                        percentageBasisPoints = pctBps,
                        isOptional = form.isOptional,
                        applicationMode = form.applicationMode,
                        description = form.description.trim().ifEmpty { null }
                    )
                } else {
                    serviceCatalogRepository.updateAdditionalFee(
                        feeId = form.editingFeeId,
                        serviceId = resolvedServiceId,
                        feeCode = form.feeCode,
                        name = form.name,
                        applicabilityScope = form.applicabilityScope,
                        calculationType = form.calculationType,
                        amount = amount,
                        percentageBasisPoints = pctBps,
                        isOptional = form.isOptional,
                        applicationMode = form.applicationMode,
                        description = form.description.trim().ifEmpty { null }
                    )
                }
                when (result) {
                    is ServiceAdditionalFeeMutationResult.Success -> {
                        _uiState.update {
                            it.copy(
                                feeForm = AdditionalFeeFormDialogState(),
                                feedbackMessage = "Biaya tambahan ${result.fee.name} berhasil disimpan.",
                                isFeedbackError = false
                            )
                        }
                        refreshCatalog()
                    }
                    is ServiceAdditionalFeeMutationResult.InvalidInput -> {
                        _uiState.update {
                            it.copy(feeForm = form.copy(isSubmitting = false, error = result.message))
                        }
                    }
                    ServiceAdditionalFeeMutationResult.PermissionDenied -> {
                        _uiState.update {
                            it.copy(
                                feeForm = form.copy(
                                    isSubmitting = false,
                                    error = "Izin Kelola Pengaturan diperlukan."
                                )
                            )
                        }
                    }
                    ServiceAdditionalFeeMutationResult.ServiceNotFound,
                    ServiceAdditionalFeeMutationResult.NotFound -> {
                        _uiState.update {
                            it.copy(
                                feeForm = form.copy(
                                    isSubmitting = false,
                                    error = "Layanan atau biaya tambahan tidak ditemukan."
                                )
                            )
                        }
                    }
                    ServiceAdditionalFeeMutationResult.UnauthenticatedSession,
                    ServiceAdditionalFeeMutationResult.InvalidSession -> {
                        _uiState.update {
                            it.copy(
                                feeForm = form.copy(
                                    isSubmitting = false,
                                    error = "Sesi aktif tidak valid."
                                )
                            )
                        }
                    }
                    is ServiceAdditionalFeeMutationResult.DatabaseError -> {
                        _uiState.update {
                            it.copy(feeForm = form.copy(isSubmitting = false, error = result.message))
                        }
                    }
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                _uiState.update {
                    it.copy(
                        feeForm = form.copy(
                            isSubmitting = false,
                            error = e.message ?: "Gagal menyimpan biaya tambahan."
                        )
                    )
                }
            } finally {
                mutationInFlight = false
            }
        }
    }

    fun toggleFeeStatus(fee: ServiceAdditionalFee) {
        if (mutationInFlight || _uiState.value.mutatingItemId != null) return
        val nextStatus = if (fee.status == CatalogStatus.ACTIVE) CatalogStatus.INACTIVE else CatalogStatus.ACTIVE
        mutationInFlight = true
        _uiState.update { it.copy(mutatingItemId = fee.id) }
        viewModelScope.launch {
            try {
                when (val result = serviceCatalogRepository.setAdditionalFeeStatus(fee.id, nextStatus)) {
                    is ServiceAdditionalFeeMutationResult.Success -> {
                        _uiState.update {
                            it.copy(
                                mutatingItemId = null,
                                feedbackMessage = "Status biaya ${result.fee.name} diperbarui.",
                                isFeedbackError = false
                            )
                        }
                        refreshCatalog()
                    }
                    else -> {
                        _uiState.update {
                            it.copy(
                                mutatingItemId = null,
                                feedbackMessage = "Gagal memperbarui status biaya tambahan.",
                                isFeedbackError = true
                            )
                        }
                    }
                }
            } finally {
                mutationInFlight = false
            }
        }
    }

    fun deleteUnusedFee(fee: ServiceAdditionalFee) {
        runCatalogDelete(fee.id, "Biaya ${fee.name}") {
            serviceCatalogRepository.deleteUnusedAdditionalFee(fee.id)
        }
    }

    // ---- Price Simulator ----

    fun selectSimulatorService(serviceId: String) {
        _uiState.update { state ->
            val snapshot = state.snapshot
            val autoFees = snapshot?.additionalFees.orEmpty()
                .filter { it.status == CatalogStatus.ACTIVE && it.applicationMode == FeeApplicationMode.AUTOMATIC }
                .filter {
                    it.applicabilityScope == FeeApplicabilityScope.ORDER ||
                        it.serviceId == null ||
                        it.serviceId == serviceId
                }
                .map { it.id }
                .toSet()
            val updated = state.copy(
                simulator = state.simulator.copy(
                    selectedServiceId = serviceId,
                    selectedVariantId = null,
                    selectedFeeIds = autoFees
                )
            )
            recalculateSimulatorState(updated)
        }
    }

    fun selectSimulatorVariant(variantId: String?) {
        _uiState.update { state ->
            recalculateSimulatorState(
                state.copy(simulator = state.simulator.copy(selectedVariantId = variantId))
            )
        }
    }

    fun onSimulatorWeightKgChange(value: String) {
        _uiState.update { state ->
            recalculateSimulatorState(
                state.copy(simulator = state.simulator.copy(weightKgInput = value))
            )
        }
    }

    fun onSimulatorQuantityChange(value: String) {
        val digits = value.filter { it.isDigit() }
        _uiState.update { state ->
            recalculateSimulatorState(
                state.copy(simulator = state.simulator.copy(quantityInput = digits))
            )
        }
    }

    fun toggleSimulatorFee(feeId: String) {
        _uiState.update { state ->
            val currentIds = state.simulator.selectedFeeIds
            val nextIds = if (feeId in currentIds) currentIds - feeId else currentIds + feeId
            recalculateSimulatorState(
                state.copy(simulator = state.simulator.copy(selectedFeeIds = nextIds))
            )
        }
    }

    fun resetForSessionChange() {
        loadVersion.incrementAndGet()
        loadJob?.cancel()
        mutationInFlight = false
        _uiState.value = ServiceCatalogUiState()
    }

    private fun recalculateSimulatorState(state: ServiceCatalogUiState): ServiceCatalogUiState {
        val snapshot = state.snapshot
        if (snapshot == null || snapshot.services.isEmpty()) {
            return state.copy(
                simulator = state.simulator.copy(
                    selectedServiceId = null,
                    selectedVariantId = null,
                    breakdown = null,
                    errorMessage = null
                )
            )
        }

        val activeServices = snapshot.services.filter { it.status == CatalogStatus.ACTIVE }
            .ifEmpty { snapshot.services }
        val service = activeServices.firstOrNull { it.id == state.simulator.selectedServiceId }
            ?: activeServices.first()

        val variants = snapshot.variantsByServiceId[service.id].orEmpty()
        val variant = variants.firstOrNull { it.id == state.simulator.selectedVariantId }

        val activeFees = snapshot.additionalFees.filter { it.status == CatalogStatus.ACTIVE }
        val chosenIds = state.simulator.selectedFeeIds
        val validChosenIds = activeFees
            .filter {
                it.id in chosenIds &&
                    (it.applicabilityScope == FeeApplicabilityScope.ORDER ||
                        it.serviceId == null ||
                        it.serviceId == service.id)
            }
            .map { it.id }
            .toSet()

        val serviceFees = activeFees.filter {
            it.id in validChosenIds && it.applicabilityScope == FeeApplicabilityScope.SERVICE_ITEM
        }
        val orderFees = activeFees.filter {
            it.id in validChosenIds && it.applicabilityScope == FeeApplicabilityScope.ORDER
        }

        val isWeightBased = service.unitCode == ServiceUnitCode.KG &&
            service.pricingMode == ServicePricingMode.PER_WEIGHT

        val grams: Long? = if (isWeightBased) {
            val parsed = ServicePricingCalculator.parseKilogramsInputToGramsOrNull(state.simulator.weightKgInput)
            if (parsed == null) {
                return state.copy(
                    simulator = state.simulator.copy(
                        selectedServiceId = service.id,
                        selectedVariantId = variant?.id,
                        selectedFeeIds = validChosenIds,
                        breakdown = null,
                        errorMessage = "Masukkan berat (Kg) yang valid lebih dari 0, misal 2,5."
                    )
                )
            }
            parsed
        } else {
            null
        }

        val quantity: Long = if (isWeightBased) {
            1L
        } else {
            val parsedQty = state.simulator.quantityInput.trim().toLongOrNull()
            if (parsedQty == null || parsedQty <= 0L) {
                return state.copy(
                    simulator = state.simulator.copy(
                        selectedServiceId = service.id,
                        selectedVariantId = variant?.id,
                        selectedFeeIds = validChosenIds,
                        breakdown = null,
                        errorMessage = "Jumlah satuan harus lebih dari 0."
                    )
                )
            }
            parsedQty
        }

        val result = runCatching {
            ServicePricingCalculator.calculatePreview(
                ServicePricingCalculator.PricePreviewInput(
                    service = service,
                    variant = variant,
                    quantity = quantity,
                    actualWeightGrams = grams,
                    selectedServiceFees = serviceFees,
                    selectedOrderFees = orderFees
                )
            )
        }

        return result.fold(
            onSuccess = { breakdown ->
                state.copy(
                    simulator = state.simulator.copy(
                        selectedServiceId = service.id,
                        selectedVariantId = variant?.id,
                        selectedFeeIds = validChosenIds,
                        breakdown = breakdown,
                        errorMessage = null
                    )
                )
            },
            onFailure = { err ->
                state.copy(
                    simulator = state.simulator.copy(
                        selectedServiceId = service.id,
                        selectedVariantId = variant?.id,
                        selectedFeeIds = validChosenIds,
                        breakdown = null,
                        errorMessage = err.message ?: "Gagal menghitung simulasi harga."
                    )
                )
            }
        )
    }

    private fun runCatalogDelete(
        itemId: String,
        label: String,
        action: suspend () -> CatalogDeleteResult
    ) {
        if (mutationInFlight || _uiState.value.mutatingItemId != null) return
        mutationInFlight = true
        _uiState.update { it.copy(mutatingItemId = itemId) }
        viewModelScope.launch {
            try {
                when (val result = action()) {
                    CatalogDeleteResult.Deleted -> {
                        _uiState.update {
                            it.copy(
                                mutatingItemId = null,
                                feedbackMessage = "$label berhasil dihapus.",
                                isFeedbackError = false
                            )
                        }
                        refreshCatalog()
                    }
                    is CatalogDeleteResult.InUseBlocked -> {
                        _uiState.update {
                            it.copy(
                                mutatingItemId = null,
                                feedbackMessage = result.message,
                                isFeedbackError = true
                            )
                        }
                    }
                    CatalogDeleteResult.PermissionDenied -> {
                        _uiState.update {
                            it.copy(
                                mutatingItemId = null,
                                feedbackMessage = "Izin Kelola Pengaturan diperlukan untuk menghapus data katalog.",
                                isFeedbackError = true
                            )
                        }
                    }
                    CatalogDeleteResult.NotFound -> {
                        _uiState.update {
                            it.copy(
                                mutatingItemId = null,
                                feedbackMessage = "$label tidak ditemukan.",
                                isFeedbackError = true
                            )
                        }
                    }
                    CatalogDeleteResult.UnauthenticatedSession,
                    CatalogDeleteResult.InvalidSession -> {
                        _uiState.update {
                            it.copy(
                                mutatingItemId = null,
                                feedbackMessage = "Sesi aktif tidak valid.",
                                isFeedbackError = true
                            )
                        }
                    }
                    is CatalogDeleteResult.DatabaseError -> {
                        _uiState.update {
                            it.copy(
                                mutatingItemId = null,
                                feedbackMessage = result.message,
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
                        mutatingItemId = null,
                        feedbackMessage = e.message ?: "Gagal menghapus data katalog.",
                        isFeedbackError = true
                    )
                }
            } finally {
                mutationInFlight = false
            }
        }
    }

    class Factory(
        private val serviceCatalogRepositoryProvider: () -> ServiceCatalogRepository
    ) : ViewModelProvider.Factory {
        @Suppress("UNCHECKED_CAST")
        override fun <T : ViewModel> create(modelClass: Class<T>): T {
            if (modelClass.isAssignableFrom(ServiceCatalogViewModel::class.java)) {
                return ServiceCatalogViewModel(
                    serviceCatalogRepository = serviceCatalogRepositoryProvider()
                ) as T
            }
            throw IllegalArgumentException("Unknown ViewModel class: ${modelClass.name}")
        }
    }
}
