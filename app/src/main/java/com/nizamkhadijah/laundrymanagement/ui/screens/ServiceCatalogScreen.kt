package com.nizamkhadijah.laundrymanagement.ui.screens

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.Calculate
import androidx.compose.material.icons.outlined.Category
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material.icons.outlined.LocalOffer
import androidx.compose.material.icons.outlined.Lock
import androidx.compose.material.icons.outlined.Receipt
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.nizamkhadijah.laundrymanagement.R
import com.nizamkhadijah.laundrymanagement.domain.catalog.ServicePricingCalculator
import com.nizamkhadijah.laundrymanagement.domain.model.CatalogStatus
import com.nizamkhadijah.laundrymanagement.domain.model.FeeApplicabilityScope
import com.nizamkhadijah.laundrymanagement.domain.model.FeeApplicationMode
import com.nizamkhadijah.laundrymanagement.domain.model.FeeCalculationType
import com.nizamkhadijah.laundrymanagement.domain.model.ServiceAdditionalFee
import com.nizamkhadijah.laundrymanagement.domain.model.ServiceCatalogSnapshot
import com.nizamkhadijah.laundrymanagement.domain.model.ServiceCategory
import com.nizamkhadijah.laundrymanagement.domain.model.ServiceItem
import com.nizamkhadijah.laundrymanagement.domain.model.ServicePricingMode
import com.nizamkhadijah.laundrymanagement.domain.model.ServiceUnitCode
import com.nizamkhadijah.laundrymanagement.domain.model.ServiceVariant
import com.nizamkhadijah.laundrymanagement.domain.model.VariantAdjustmentType
import com.nizamkhadijah.laundrymanagement.domain.model.VariantPricingMode
import com.nizamkhadijah.laundrymanagement.domain.model.WeightRoundingMode
import com.nizamkhadijah.laundrymanagement.ui.components.EmptyStateCard
import com.nizamkhadijah.laundrymanagement.ui.components.ErrorStateCard
import com.nizamkhadijah.laundrymanagement.ui.components.LoadingStateCard
import com.nizamkhadijah.laundrymanagement.ui.components.StatusIndicator
import com.nizamkhadijah.laundrymanagement.ui.components.StatusTone
import com.nizamkhadijah.laundrymanagement.ui.theme.LaundryTheme
import com.nizamkhadijah.laundrymanagement.ui.util.M2Formatting
import com.nizamkhadijah.laundrymanagement.ui.viewmodel.PriceSimulatorUiState
import com.nizamkhadijah.laundrymanagement.ui.viewmodel.ServiceCatalogTab
import com.nizamkhadijah.laundrymanagement.ui.viewmodel.ServiceCatalogUiState

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun ServiceCatalogScreen(
    uiState: ServiceCatalogUiState,
    onClose: () -> Unit,
    onRefresh: () -> Unit,
    onSelectTab: (ServiceCatalogTab) -> Unit,
    onSelectCategoryFilter: (String?) -> Unit,
    onDismissFeedback: () -> Unit,
    onOpenAddCategory: () -> Unit,
    onOpenEditCategory: (ServiceCategory) -> Unit,
    onCategoryCodeChange: (String) -> Unit,
    onCategoryNameChange: (String) -> Unit,
    onCategoryDescriptionChange: (String) -> Unit,
    onCategorySortOrderChange: (String) -> Unit,
    onSubmitCategory: () -> Unit,
    onDismissCategory: () -> Unit,
    onToggleCategoryStatus: (ServiceCategory) -> Unit,
    onDeleteCategory: (ServiceCategory) -> Unit,
    onOpenAddService: () -> Unit,
    onOpenEditService: (ServiceItem) -> Unit,
    onServiceCategoryChange: (String) -> Unit,
    onServiceCodeChange: (String) -> Unit,
    onServiceNameChange: (String) -> Unit,
    onServiceUnitChange: (ServiceUnitCode) -> Unit,
    onServicePricingModeChange: (ServicePricingMode) -> Unit,
    onServiceBasePriceChange: (String) -> Unit,
    onServiceDurationChange: (String) -> Unit,
    onServiceDescriptionChange: (String) -> Unit,
    onSubmitService: () -> Unit,
    onDismissService: () -> Unit,
    onToggleServiceStatus: (ServiceItem) -> Unit,
    onDeleteService: (ServiceItem) -> Unit,
    onOpenAddVariant: (ServiceItem) -> Unit,
    onOpenEditVariant: (ServiceItem, ServiceVariant) -> Unit,
    onVariantCodeChange: (String) -> Unit,
    onVariantNameChange: (String) -> Unit,
    onVariantPricingModeChange: (VariantPricingMode) -> Unit,
    onVariantFixedPriceChange: (String) -> Unit,
    onVariantAdjustmentTypeChange: (VariantAdjustmentType) -> Unit,
    onVariantAdjustmentValueChange: (String) -> Unit,
    onVariantRoundingModeChange: (WeightRoundingMode) -> Unit,
    onVariantRoundingIncrementChange: (String) -> Unit,
    onVariantMinWeightChange: (String) -> Unit,
    onVariantMinFeeChange: (String) -> Unit,
    onVariantCutoffTimeChange: (String) -> Unit,
    onSubmitVariant: () -> Unit,
    onDismissVariant: () -> Unit,
    onToggleVariantStatus: (ServiceVariant) -> Unit,
    onDeleteVariant: (ServiceVariant) -> Unit,
    onOpenAddFee: () -> Unit,
    onOpenEditFee: (ServiceAdditionalFee) -> Unit,
    onFeeScopeChange: (FeeApplicabilityScope) -> Unit,
    onFeeServiceChange: (String?) -> Unit,
    onFeeCodeChange: (String) -> Unit,
    onFeeNameChange: (String) -> Unit,
    onFeeCalcTypeChange: (FeeCalculationType) -> Unit,
    onFeeAmountChange: (String) -> Unit,
    onFeePercentageChange: (String) -> Unit,
    onFeeModeChange: (FeeApplicationMode) -> Unit,
    onFeeOptionalChange: (Boolean) -> Unit,
    onFeeDescriptionChange: (String) -> Unit,
    onSubmitFee: () -> Unit,
    onDismissFee: () -> Unit,
    onToggleFeeStatus: (ServiceAdditionalFee) -> Unit,
    onDeleteFee: (ServiceAdditionalFee) -> Unit,
    onSimSelectService: (String) -> Unit,
    onSimSelectVariant: (String?) -> Unit,
    onSimWeightChange: (String) -> Unit,
    onSimQuantityChange: (String) -> Unit,
    onSimToggleFee: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    BackHandler(enabled = true) {
        onClose()
    }

    val snapshot = uiState.snapshot
    val canManage = snapshot?.canManageCatalog == true

    CategoryFormDialog(
        state = uiState.categoryForm,
        onCodeChange = onCategoryCodeChange,
        onNameChange = onCategoryNameChange,
        onDescriptionChange = onCategoryDescriptionChange,
        onSortOrderChange = onCategorySortOrderChange,
        onSubmit = onSubmitCategory,
        onDismiss = onDismissCategory
    )

    ServiceFormDialog(
        state = uiState.serviceForm,
        categories = snapshot?.categories.orEmpty(),
        onCategoryChange = onServiceCategoryChange,
        onCodeChange = onServiceCodeChange,
        onNameChange = onServiceNameChange,
        onUnitChange = onServiceUnitChange,
        onPricingModeChange = onServicePricingModeChange,
        onBasePriceChange = onServiceBasePriceChange,
        onDurationChange = onServiceDurationChange,
        onDescriptionChange = onServiceDescriptionChange,
        onSubmit = onSubmitService,
        onDismiss = onDismissService
    )

    VariantFormDialog(
        state = uiState.variantForm,
        onCodeChange = onVariantCodeChange,
        onNameChange = onVariantNameChange,
        onPricingModeChange = onVariantPricingModeChange,
        onFixedPriceChange = onVariantFixedPriceChange,
        onAdjustmentTypeChange = onVariantAdjustmentTypeChange,
        onAdjustmentValueChange = onVariantAdjustmentValueChange,
        onRoundingModeChange = onVariantRoundingModeChange,
        onRoundingIncrementChange = onVariantRoundingIncrementChange,
        onMinWeightChange = onVariantMinWeightChange,
        onMinFeeChange = onVariantMinFeeChange,
        onCutoffTimeChange = onVariantCutoffTimeChange,
        onSubmit = onSubmitVariant,
        onDismiss = onDismissVariant
    )

    AdditionalFeeFormDialog(
        state = uiState.feeForm,
        services = snapshot?.services.orEmpty(),
        onScopeChange = onFeeScopeChange,
        onServiceChange = onFeeServiceChange,
        onCodeChange = onFeeCodeChange,
        onNameChange = onFeeNameChange,
        onCalcTypeChange = onFeeCalcTypeChange,
        onAmountChange = onFeeAmountChange,
        onPercentageChange = onFeePercentageChange,
        onModeChange = onFeeModeChange,
        onOptionalChange = onFeeOptionalChange,
        onDescriptionChange = onFeeDescriptionChange,
        onSubmit = onSubmitFee,
        onDismiss = onDismissFee
    )

    BoxWithConstraints(
        modifier = modifier
            .fillMaxSize()
            .testTag("service_catalog_screen"),
        contentAlignment = Alignment.TopCenter
    ) {
        val isWideTablet = maxWidth >= 840.dp

        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .widthIn(max = 1040.dp),
            contentPadding = PaddingValues(
                horizontal = if (isWideTablet) 24.dp else 16.dp,
                vertical = 18.dp
            ),
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            item(key = "catalog_header") {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    IconButton(
                        onClick = onClose,
                        modifier = Modifier
                            .minimumInteractiveComponentSize()
                            .testTag("catalog_back_button")
                    ) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Outlined.ArrowBack,
                            contentDescription = stringResource(R.string.catalog_back_cd)
                        )
                    }
                    Column(
                        modifier = Modifier.weight(1f),
                        verticalArrangement = Arrangement.spacedBy(2.dp)
                    ) {
                        Text(
                            text = stringResource(R.string.catalog_title),
                            style = MaterialTheme.typography.headlineSmall,
                            color = MaterialTheme.colorScheme.onBackground
                        )
                        Text(
                            text = stringResource(R.string.catalog_subtitle),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }

            if (!uiState.feedbackMessage.isNullOrBlank()) {
                item(key = "catalog_feedback") {
                    val semantic = LaundryTheme.colors
                    Surface(
                        color = if (uiState.isFeedbackError) semantic.errorContainer else semantic.successContainer,
                        shape = LaundryTheme.shapes.button,
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("catalog_feedback_banner")
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 12.dp, vertical = 10.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = uiState.feedbackMessage,
                                style = MaterialTheme.typography.bodySmall,
                                color = if (uiState.isFeedbackError) semantic.onErrorContainer else semantic.onSuccessContainer,
                                modifier = Modifier.weight(1f)
                            )
                            TextButton(
                                onClick = onDismissFeedback,
                                modifier = Modifier.minimumInteractiveComponentSize()
                            ) {
                                Text(stringResource(R.string.dialog_close))
                            }
                        }
                    }
                }
            }

            if (uiState.isLoading && snapshot == null) {
                item(key = "catalog_loading") {
                    LoadingStateCard(message = stringResource(R.string.catalog_loading_title))
                }
                return@LazyColumn
            }

            if (!uiState.errorMessage.isNullOrBlank() && snapshot == null) {
                item(key = "catalog_error") {
                    ErrorStateCard(
                        title = stringResource(R.string.state_error_title),
                        description = uiState.errorMessage,
                        retryLabel = stringResource(R.string.state_error_retry),
                        onRetry = onRefresh
                    )
                }
                return@LazyColumn
            }

            val loadedSnapshot = snapshot ?: return@LazyColumn

            if (!canManage) {
                item(key = "catalog_readonly_notice") {
                    Surface(
                        color = MaterialTheme.colorScheme.surfaceVariant,
                        shape = LaundryTheme.shapes.button,
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("catalog_readonly_notice")
                    ) {
                        Row(
                            modifier = Modifier.padding(12.dp),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(
                                imageVector = Icons.Outlined.Lock,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.size(18.dp)
                            )
                            Text(
                                text = stringResource(R.string.catalog_readonly_notice),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }
            }

            item(key = "catalog_tabs") {
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    FilterChip(
                        selected = uiState.activeTab == ServiceCatalogTab.SERVICES,
                        onClick = { onSelectTab(ServiceCatalogTab.SERVICES) },
                        label = {
                            Text("${stringResource(R.string.catalog_tab_services)} (${loadedSnapshot.services.size})")
                        },
                        modifier = Modifier
                            .minimumInteractiveComponentSize()
                            .testTag("catalog_tab_services")
                    )
                    FilterChip(
                        selected = uiState.activeTab == ServiceCatalogTab.CATEGORIES,
                        onClick = { onSelectTab(ServiceCatalogTab.CATEGORIES) },
                        label = {
                            Text("${stringResource(R.string.catalog_tab_categories)} (${loadedSnapshot.categories.size})")
                        },
                        modifier = Modifier
                            .minimumInteractiveComponentSize()
                            .testTag("catalog_tab_categories")
                    )
                    FilterChip(
                        selected = uiState.activeTab == ServiceCatalogTab.FEES,
                        onClick = { onSelectTab(ServiceCatalogTab.FEES) },
                        label = {
                            Text("${stringResource(R.string.catalog_tab_fees)} (${loadedSnapshot.additionalFees.size})")
                        },
                        modifier = Modifier
                            .minimumInteractiveComponentSize()
                            .testTag("catalog_tab_fees")
                    )
                    FilterChip(
                        selected = uiState.activeTab == ServiceCatalogTab.SIMULATOR,
                        onClick = { onSelectTab(ServiceCatalogTab.SIMULATOR) },
                        label = { Text(stringResource(R.string.catalog_tab_simulator)) },
                        modifier = Modifier
                            .minimumInteractiveComponentSize()
                            .testTag("catalog_tab_simulator")
                    )
                }
            }

            when (uiState.activeTab) {
                ServiceCatalogTab.SERVICES -> {
                    if (loadedSnapshot.categories.isNotEmpty()) {
                        item(key = "catalog_category_filter") {
                            FlowRow(
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                verticalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                FilterChip(
                                    selected = uiState.selectedCategoryFilterId == null,
                                    onClick = { onSelectCategoryFilter(null) },
                                    label = { Text(stringResource(R.string.customers_filter_all)) },
                                    modifier = Modifier.minimumInteractiveComponentSize()
                                )
                                loadedSnapshot.categories.forEach { cat ->
                                    FilterChip(
                                        selected = uiState.selectedCategoryFilterId == cat.id,
                                        onClick = { onSelectCategoryFilter(cat.id) },
                                        label = { Text(cat.name) },
                                        modifier = Modifier.minimumInteractiveComponentSize()
                                    )
                                }
                            }
                        }
                    }

                    if (canManage) {
                        item(key = "catalog_add_service_row") {
                            if (loadedSnapshot.categories.isEmpty()) {
                                Surface(
                                    color = LaundryTheme.colors.warningContainer,
                                    shape = LaundryTheme.shapes.button,
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    Text(
                                        text = stringResource(R.string.catalog_need_category_hint),
                                        style = MaterialTheme.typography.bodySmall,
                                        color = LaundryTheme.colors.onWarningContainer,
                                        modifier = Modifier.padding(12.dp)
                                    )
                                }
                            } else {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.End
                                ) {
                                    Button(
                                        onClick = onOpenAddService,
                                        shape = LaundryTheme.shapes.button,
                                        modifier = Modifier
                                            .heightIn(min = 48.dp)
                                            .minimumInteractiveComponentSize()
                                            .testTag("catalog_add_service_button")
                                    ) {
                                        Icon(
                                            imageVector = Icons.Outlined.Add,
                                            contentDescription = null,
                                            modifier = Modifier.size(18.dp)
                                        )
                                        Spacer(modifier = Modifier.width(6.dp))
                                        Text(stringResource(R.string.catalog_add_service))
                                    }
                                }
                            }
                        }
                    }

                    val filteredServices = loadedSnapshot.services.filter { svc ->
                        uiState.selectedCategoryFilterId == null || svc.categoryId == uiState.selectedCategoryFilterId
                    }
                    if (filteredServices.isEmpty()) {
                        item(key = "catalog_services_empty") {
                            EmptyStateCard(
                                title = stringResource(R.string.catalog_services_empty_title),
                                description = stringResource(R.string.catalog_services_empty_desc),
                                icon = Icons.Outlined.LocalOffer
                            )
                        }
                    } else {
                        val categoriesById = loadedSnapshot.categories.associateBy { it.id }
                        items(items = filteredServices, key = { "svc_${it.id}" }) { service ->
                            ServiceWithVariantsCard(
                                service = service,
                                categoryName = categoriesById[service.categoryId]?.name ?: "-",
                                variants = loadedSnapshot.variantsByServiceId[service.id].orEmpty(),
                                canManage = canManage,
                                isMutating = uiState.mutatingItemId == service.id,
                                mutatingVariantId = uiState.mutatingItemId,
                                onEditService = { onOpenEditService(service) },
                                onToggleServiceStatus = { onToggleServiceStatus(service) },
                                onDeleteService = { onDeleteService(service) },
                                onAddVariant = { onOpenAddVariant(service) },
                                onEditVariant = { variant -> onOpenEditVariant(service, variant) },
                                onToggleVariantStatus = onToggleVariantStatus,
                                onDeleteVariant = onDeleteVariant
                            )
                        }
                    }
                }

                ServiceCatalogTab.CATEGORIES -> {
                    if (canManage) {
                        item(key = "catalog_add_category_row") {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.End
                            ) {
                                Button(
                                    onClick = onOpenAddCategory,
                                    shape = LaundryTheme.shapes.button,
                                    modifier = Modifier
                                        .heightIn(min = 48.dp)
                                        .minimumInteractiveComponentSize()
                                        .testTag("catalog_add_category_button")
                                ) {
                                    Icon(
                                        imageVector = Icons.Outlined.Add,
                                        contentDescription = null,
                                        modifier = Modifier.size(18.dp)
                                    )
                                    Spacer(modifier = Modifier.width(6.dp))
                                    Text(stringResource(R.string.catalog_add_category))
                                }
                            }
                        }
                    }

                    if (loadedSnapshot.categories.isEmpty()) {
                        item(key = "catalog_categories_empty") {
                            EmptyStateCard(
                                title = stringResource(R.string.catalog_categories_empty_title),
                                description = stringResource(R.string.catalog_categories_empty_desc),
                                icon = Icons.Outlined.Category
                            )
                        }
                    } else {
                        items(items = loadedSnapshot.categories, key = { "cat_${it.id}" }) { category ->
                            CategoryCard(
                                category = category,
                                canManage = canManage,
                                isMutating = uiState.mutatingItemId == category.id,
                                onEdit = { onOpenEditCategory(category) },
                                onToggleStatus = { onToggleCategoryStatus(category) },
                                onDelete = { onDeleteCategory(category) }
                            )
                        }
                    }
                }

                ServiceCatalogTab.FEES -> {
                    if (canManage) {
                        item(key = "catalog_add_fee_row") {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.End
                            ) {
                                Button(
                                    onClick = onOpenAddFee,
                                    shape = LaundryTheme.shapes.button,
                                    modifier = Modifier
                                        .heightIn(min = 48.dp)
                                        .minimumInteractiveComponentSize()
                                        .testTag("catalog_add_fee_button")
                                ) {
                                    Icon(
                                        imageVector = Icons.Outlined.Add,
                                        contentDescription = null,
                                        modifier = Modifier.size(18.dp)
                                    )
                                    Spacer(modifier = Modifier.width(6.dp))
                                    Text(stringResource(R.string.catalog_add_fee))
                                }
                            }
                        }
                    }

                    if (loadedSnapshot.additionalFees.isEmpty()) {
                        item(key = "catalog_fees_empty") {
                            EmptyStateCard(
                                title = stringResource(R.string.catalog_fees_empty_title),
                                description = stringResource(R.string.catalog_fees_empty_desc),
                                icon = Icons.Outlined.Receipt
                            )
                        }
                    } else {
                        val servicesById = loadedSnapshot.services.associateBy { it.id }
                        items(items = loadedSnapshot.additionalFees, key = { "fee_${it.id}" }) { fee ->
                            AdditionalFeeCard(
                                fee = fee,
                                serviceName = fee.serviceId?.let { servicesById[it]?.name },
                                canManage = canManage,
                                isMutating = uiState.mutatingItemId == fee.id,
                                onEdit = { onOpenEditFee(fee) },
                                onToggleStatus = { onToggleFeeStatus(fee) },
                                onDelete = { onDeleteFee(fee) }
                            )
                        }
                    }
                }

                ServiceCatalogTab.SIMULATOR -> {
                    item(key = "catalog_simulator_panel") {
                        PriceSimulatorCard(
                            snapshot = loadedSnapshot,
                            simulator = uiState.simulator,
                            onSelectService = onSimSelectService,
                            onSelectVariant = onSimSelectVariant,
                            onWeightChange = onSimWeightChange,
                            onQuantityChange = onSimQuantityChange,
                            onToggleFee = onSimToggleFee
                        )
                    }
                }
            }

            item(key = "catalog_spacer") {
                Spacer(modifier = Modifier.height(12.dp))
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun CategoryCard(
    category: ServiceCategory,
    canManage: Boolean,
    isMutating: Boolean,
    onEdit: () -> Unit,
    onToggleStatus: () -> Unit,
    onDelete: () -> Unit
) {
    val isActive = category.status == CatalogStatus.ACTIVE
    Card(
        modifier = Modifier
            .fillMaxWidth()
            .testTag("catalog_category_card_${category.id}"),
        shape = LaundryTheme.shapes.card,
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        border = BorderStroke(1.dp, LaundryTheme.colors.border)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    StatusIndicator(label = category.code, tone = StatusTone.INFO)
                    StatusIndicator(label = "Urutan ${category.sortOrder}", tone = StatusTone.NEUTRAL)
                }
                StatusIndicator(
                    label = stringResource(
                        if (isActive) R.string.catalog_status_active else R.string.catalog_status_inactive
                    ),
                    tone = if (isActive) StatusTone.SUCCESS else StatusTone.NEUTRAL
                )
            }
            Text(
                text = category.name,
                style = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.onSurface
            )
            if (!category.description.isNullOrBlank()) {
                Text(
                    text = category.description,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            if (canManage) {
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    TextButton(
                        onClick = onEdit,
                        enabled = !isMutating,
                        modifier = Modifier.minimumInteractiveComponentSize()
                    ) {
                        Text(stringResource(R.string.catalog_action_edit))
                    }
                    TextButton(
                        onClick = onToggleStatus,
                        enabled = !isMutating,
                        modifier = Modifier.minimumInteractiveComponentSize()
                    ) {
                        Text(
                            stringResource(
                                if (isActive) R.string.catalog_action_deactivate else R.string.catalog_action_activate
                            )
                        )
                    }
                    TextButton(
                        onClick = onDelete,
                        enabled = !isMutating,
                        modifier = Modifier
                            .minimumInteractiveComponentSize()
                            .testTag("catalog_category_delete_${category.id}")
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.DeleteOutline,
                            contentDescription = null,
                            modifier = Modifier.size(16.dp)
                        )
                        Spacer(modifier = Modifier.width(4.dp))
                        Text(stringResource(R.string.catalog_action_delete))
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ServiceWithVariantsCard(
    service: ServiceItem,
    categoryName: String,
    variants: List<ServiceVariant>,
    canManage: Boolean,
    isMutating: Boolean,
    mutatingVariantId: String?,
    onEditService: () -> Unit,
    onToggleServiceStatus: () -> Unit,
    onDeleteService: () -> Unit,
    onAddVariant: () -> Unit,
    onEditVariant: (ServiceVariant) -> Unit,
    onToggleVariantStatus: (ServiceVariant) -> Unit,
    onDeleteVariant: (ServiceVariant) -> Unit
) {
    val isActive = service.status == CatalogStatus.ACTIVE
    Card(
        modifier = Modifier
            .fillMaxWidth()
            .testTag("catalog_service_card_${service.id}"),
        shape = LaundryTheme.shapes.card,
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        border = BorderStroke(1.dp, LaundryTheme.colors.border)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    StatusIndicator(label = service.serviceCode, tone = StatusTone.INFO)
                    StatusIndicator(label = categoryName, tone = StatusTone.NEUTRAL)
                }
                StatusIndicator(
                    label = stringResource(
                        if (isActive) R.string.catalog_status_active else R.string.catalog_status_inactive
                    ),
                    tone = if (isActive) StatusTone.SUCCESS else StatusTone.NEUTRAL
                )
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.Top
            ) {
                Column(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(2.dp)
                ) {
                    Text(
                        text = service.name,
                        style = MaterialTheme.typography.titleMedium,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    Text(
                        text = "${service.unitCode.labelId} • ${service.pricingMode.labelId}",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                Text(
                    text = M2Formatting.formatRupiah(service.basePrice),
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.primary
                )
            }

            if (service.estimatedDurationMinutes != null) {
                Text(
                    text = "Estimasi durasi: ${service.estimatedDurationMinutes} menit",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }

            if (canManage) {
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    FilledTonalButton(
                        onClick = onAddVariant,
                        enabled = !isMutating,
                        shape = LaundryTheme.shapes.button,
                        modifier = Modifier
                            .heightIn(min = 48.dp)
                            .minimumInteractiveComponentSize()
                            .testTag("catalog_add_variant_${service.id}")
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.Add,
                            contentDescription = null,
                            modifier = Modifier.size(16.dp)
                        )
                        Spacer(modifier = Modifier.width(4.dp))
                        Text(stringResource(R.string.catalog_add_variant))
                    }
                    TextButton(
                        onClick = onEditService,
                        enabled = !isMutating,
                        modifier = Modifier.minimumInteractiveComponentSize()
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.Edit,
                            contentDescription = null,
                            modifier = Modifier.size(16.dp)
                        )
                        Spacer(modifier = Modifier.width(4.dp))
                        Text(stringResource(R.string.catalog_action_edit))
                    }
                    TextButton(
                        onClick = onToggleServiceStatus,
                        enabled = !isMutating,
                        modifier = Modifier.minimumInteractiveComponentSize()
                    ) {
                        Text(
                            stringResource(
                                if (isActive) R.string.catalog_action_deactivate else R.string.catalog_action_activate
                            )
                        )
                    }
                    TextButton(
                        onClick = onDeleteService,
                        enabled = !isMutating,
                        modifier = Modifier
                            .minimumInteractiveComponentSize()
                            .testTag("catalog_service_delete_${service.id}")
                    ) {
                        Text(stringResource(R.string.catalog_action_delete))
                    }
                }
            }

            if (variants.isNotEmpty()) {
                HorizontalDivider(color = LaundryTheme.colors.divider)
                Text(
                    text = "Varian (${variants.size})",
                    style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                variants.forEach { variant ->
                    VariantSummaryRow(
                        variant = variant,
                        canManage = canManage,
                        isMutating = mutatingVariantId == variant.id,
                        onEdit = { onEditVariant(variant) },
                        onToggleStatus = { onToggleVariantStatus(variant) },
                        onDelete = { onDeleteVariant(variant) }
                    )
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun VariantSummaryRow(
    variant: ServiceVariant,
    canManage: Boolean,
    isMutating: Boolean,
    onEdit: () -> Unit,
    onToggleStatus: () -> Unit,
    onDelete: () -> Unit
) {
    val isActive = variant.status == CatalogStatus.ACTIVE
    val priceSummary = when (variant.pricingMode) {
        VariantPricingMode.FIXED_PRICE ->
            "Tetap ${M2Formatting.formatRupiah(variant.fixedPrice ?: 0L)}"
        VariantPricingMode.PRICE_ADJUSTMENT -> {
            val adjVal = variant.adjustmentValue ?: 0L
            when (variant.adjustmentType) {
                VariantAdjustmentType.FIXED_AMOUNT -> M2Formatting.formatSignedRupiah(adjVal)
                VariantAdjustmentType.PERCENTAGE -> M2Formatting.formatBasisPointsPercent(adjVal)
                null -> "-"
            }
        }
    }
    val ruleParts = buildList {
        if (variant.weightRoundingMode != WeightRoundingMode.NONE && variant.weightRoundingIncrementGrams != null) {
            add("${weightRoundingLabel(variant.weightRoundingMode)} ${variant.weightRoundingIncrementGrams}g")
        }
        if (variant.minimumWeightGrams != null) {
            add("Min ${ServicePricingCalculator.formatGramsAsKilograms(variant.minimumWeightGrams)}")
        }
        if (variant.minimumFee != null) {
            add("Min ${M2Formatting.formatRupiah(variant.minimumFee)}")
        }
        if (!variant.cutoffTime.isNullOrBlank()) {
            add("Cutoff ${variant.cutoffTime}")
        }
    }

    Surface(
        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.65f),
        shape = LaundryTheme.shapes.button,
        modifier = Modifier
            .fillMaxWidth()
            .testTag("catalog_variant_row_${variant.id}")
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(10.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "${variant.name} (${variant.variantCode})",
                    style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.onSurface,
                    modifier = Modifier.weight(1f)
                )
                StatusIndicator(
                    label = stringResource(
                        if (isActive) R.string.catalog_status_active else R.string.catalog_status_inactive
                    ),
                    tone = if (isActive) StatusTone.SUCCESS else StatusTone.NEUTRAL
                )
            }
            Text(
                text = priceSummary,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.primary
            )
            if (ruleParts.isNotEmpty()) {
                Text(
                    text = ruleParts.joinToString(" • "),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            if (canManage) {
                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    TextButton(
                        onClick = onEdit,
                        enabled = !isMutating,
                        modifier = Modifier.minimumInteractiveComponentSize()
                    ) {
                        Text(stringResource(R.string.catalog_action_edit))
                    }
                    TextButton(
                        onClick = onToggleStatus,
                        enabled = !isMutating,
                        modifier = Modifier.minimumInteractiveComponentSize()
                    ) {
                        Text(
                            stringResource(
                                if (isActive) R.string.catalog_action_deactivate else R.string.catalog_action_activate
                            )
                        )
                    }
                    TextButton(
                        onClick = onDelete,
                        enabled = !isMutating,
                        modifier = Modifier.minimumInteractiveComponentSize()
                    ) {
                        Text(stringResource(R.string.catalog_action_delete))
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun AdditionalFeeCard(
    fee: ServiceAdditionalFee,
    serviceName: String?,
    canManage: Boolean,
    isMutating: Boolean,
    onEdit: () -> Unit,
    onToggleStatus: () -> Unit,
    onDelete: () -> Unit
) {
    val isActive = fee.status == CatalogStatus.ACTIVE
    val valueText = when (fee.calculationType) {
        FeeCalculationType.FIXED -> M2Formatting.formatRupiah(fee.amount ?: 0L)
        FeeCalculationType.PER_UNIT -> "${M2Formatting.formatRupiah(fee.amount ?: 0L)} / unit"
        FeeCalculationType.PERCENTAGE -> M2Formatting.formatBasisPointsPercent(fee.percentageBasisPoints ?: 0L)
    }
    val scopeText = when (fee.applicabilityScope) {
        FeeApplicabilityScope.ORDER -> stringResource(R.string.catalog_fee_scope_order)
        FeeApplicabilityScope.SERVICE_ITEM ->
            serviceName?.let { "Item: $it" } ?: stringResource(R.string.catalog_fee_service_all)
    }

    Card(
        modifier = Modifier
            .fillMaxWidth()
            .testTag("catalog_fee_card_${fee.id}"),
        shape = LaundryTheme.shapes.card,
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        border = BorderStroke(1.dp, LaundryTheme.colors.border)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    StatusIndicator(label = fee.feeCode, tone = StatusTone.INFO)
                    StatusIndicator(
                        label = if (fee.applicationMode == FeeApplicationMode.AUTOMATIC) {
                            stringResource(R.string.catalog_fee_mode_auto)
                        } else {
                            stringResource(R.string.catalog_fee_mode_manual)
                        },
                        tone = StatusTone.NEUTRAL
                    )
                }
                StatusIndicator(
                    label = stringResource(
                        if (isActive) R.string.catalog_status_active else R.string.catalog_status_inactive
                    ),
                    tone = if (isActive) StatusTone.SUCCESS else StatusTone.NEUTRAL
                )
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.Top
            ) {
                Column(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(2.dp)
                ) {
                    Text(
                        text = fee.name,
                        style = MaterialTheme.typography.titleMedium
                    )
                    Text(
                        text = "$scopeText • ${if (fee.isOptional) "Opsional" else "Wajib"}",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                Text(
                    text = valueText,
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.primary
                )
            }

            if (canManage) {
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    TextButton(
                        onClick = onEdit,
                        enabled = !isMutating,
                        modifier = Modifier.minimumInteractiveComponentSize()
                    ) {
                        Text(stringResource(R.string.catalog_action_edit))
                    }
                    TextButton(
                        onClick = onToggleStatus,
                        enabled = !isMutating,
                        modifier = Modifier.minimumInteractiveComponentSize()
                    ) {
                        Text(
                            stringResource(
                                if (isActive) R.string.catalog_action_deactivate else R.string.catalog_action_activate
                            )
                        )
                    }
                    TextButton(
                        onClick = onDelete,
                        enabled = !isMutating,
                        modifier = Modifier.minimumInteractiveComponentSize()
                    ) {
                        Text(stringResource(R.string.catalog_action_delete))
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun PriceSimulatorCard(
    snapshot: ServiceCatalogSnapshot,
    simulator: PriceSimulatorUiState,
    onSelectService: (String) -> Unit,
    onSelectVariant: (String?) -> Unit,
    onWeightChange: (String) -> Unit,
    onQuantityChange: (String) -> Unit,
    onToggleFee: (String) -> Unit
) {
    if (snapshot.services.isEmpty()) {
        EmptyStateCard(
            title = stringResource(R.string.catalog_services_empty_title),
            description = stringResource(R.string.catalog_services_empty_desc),
            icon = Icons.Outlined.Calculate
        )
        return
    }

    val activeServices = snapshot.services.filter { it.status == CatalogStatus.ACTIVE }
        .ifEmpty { snapshot.services }
    val selectedService = activeServices.firstOrNull { it.id == simulator.selectedServiceId }
        ?: activeServices.first()
    val variants = snapshot.variantsByServiceId[selectedService.id].orEmpty()
    val isWeightBased = selectedService.unitCode == ServiceUnitCode.KG &&
        selectedService.pricingMode == ServicePricingMode.PER_WEIGHT
    val applicableFees = snapshot.additionalFees.filter { fee ->
        fee.status == CatalogStatus.ACTIVE &&
            (fee.applicabilityScope == FeeApplicabilityScope.ORDER ||
                fee.serviceId == null ||
                fee.serviceId == selectedService.id)
    }

    Card(
        modifier = Modifier
            .fillMaxWidth()
            .testTag("catalog_simulator_card"),
        shape = LaundryTheme.shapes.card,
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        border = BorderStroke(1.dp, LaundryTheme.colors.border)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Text(
                text = stringResource(R.string.catalog_sim_title),
                style = MaterialTheme.typography.titleMedium
            )
            Text(
                text = stringResource(R.string.catalog_sim_subtitle),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )

            Text(
                text = stringResource(R.string.catalog_sim_select_service),
                style = MaterialTheme.typography.labelLarge
            )
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                activeServices.forEach { svc ->
                    FilterChip(
                        selected = svc.id == selectedService.id,
                        onClick = { onSelectService(svc.id) },
                        label = { Text(svc.name) },
                        modifier = Modifier
                            .minimumInteractiveComponentSize()
                            .testTag("sim_service_${svc.id}")
                    )
                }
            }

            if (variants.isNotEmpty()) {
                Text(
                    text = stringResource(R.string.catalog_sim_select_variant),
                    style = MaterialTheme.typography.labelLarge
                )
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    FilterChip(
                        selected = simulator.selectedVariantId == null,
                        onClick = { onSelectVariant(null) },
                        label = { Text(stringResource(R.string.catalog_sim_no_variant)) },
                        modifier = Modifier.minimumInteractiveComponentSize()
                    )
                    variants.forEach { variant ->
                        FilterChip(
                            selected = simulator.selectedVariantId == variant.id,
                            onClick = { onSelectVariant(variant.id) },
                            label = { Text(variant.name) },
                            modifier = Modifier
                                .minimumInteractiveComponentSize()
                                .testTag("sim_variant_${variant.id}")
                        )
                    }
                }
            }

            if (isWeightBased) {
                OutlinedTextField(
                    value = simulator.weightKgInput,
                    onValueChange = onWeightChange,
                    label = { Text(stringResource(R.string.catalog_sim_weight_label)) },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("catalog_sim_weight_input")
                )
            } else {
                OutlinedTextField(
                    value = simulator.quantityInput,
                    onValueChange = onQuantityChange,
                    label = { Text(stringResource(R.string.catalog_sim_qty_label)) },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("catalog_sim_qty_input")
                )
            }

            if (applicableFees.isNotEmpty()) {
                Text(
                    text = stringResource(R.string.catalog_sim_fees_label),
                    style = MaterialTheme.typography.labelLarge
                )
                applicableFees.forEach { fee ->
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Checkbox(
                            checked = fee.id in simulator.selectedFeeIds,
                            onCheckedChange = { onToggleFee(fee.id) },
                            modifier = Modifier.testTag("sim_fee_${fee.id}")
                        )
                        Text(
                            text = fee.name,
                            style = MaterialTheme.typography.bodyMedium,
                            modifier = Modifier.weight(1f)
                        )
                    }
                }
            }

            if (!simulator.errorMessage.isNullOrBlank()) {
                DialogErrorBanner(message = simulator.errorMessage)
            }

            simulator.breakdown?.let { breakdown ->
                HorizontalDivider(color = LaundryTheme.colors.divider)
                Text(
                    text = stringResource(R.string.catalog_sim_result_title),
                    style = MaterialTheme.typography.titleSmall
                )
                Surface(
                    color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f),
                    shape = LaundryTheme.shapes.button,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(12.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        if (breakdown.billableWeightGrams != null && breakdown.roundedWeightGrams != null) {
                            SimBreakdownRow(
                                label = "Berat dibulatkan",
                                value = ServicePricingCalculator.formatGramsAsKilograms(breakdown.roundedWeightGrams)
                            )
                            SimBreakdownRow(
                                label = "Berat ditagihkan",
                                value = ServicePricingCalculator.formatGramsAsKilograms(breakdown.billableWeightGrams) +
                                    if (breakdown.minimumWeightApplied) " (Min. berat)" else ""
                            )
                        }
                        SimBreakdownRow(
                            label = "Tarif efektif satuan",
                            value = M2Formatting.formatRupiah(breakdown.effectiveUnitPrice)
                        )
                        SimBreakdownRow(
                            label = "Subtotal layanan",
                            value = M2Formatting.formatRupiah(breakdown.lineSubtotalAfterVariant) +
                                if (breakdown.minimumFeeApplied) " (Min. tarif)" else ""
                        )
                        breakdown.serviceFeeBreakdowns.forEach { feeItem ->
                            SimBreakdownRow(
                                label = "Biaya item: ${feeItem.fee.name}",
                                value = M2Formatting.formatRupiah(feeItem.calculatedAmount)
                            )
                        }
                        breakdown.orderFeeBreakdowns.forEach { feeItem ->
                            SimBreakdownRow(
                                label = "Biaya order: ${feeItem.fee.name}",
                                value = M2Formatting.formatRupiah(feeItem.calculatedAmount)
                            )
                        }
                        HorizontalDivider(color = LaundryTheme.colors.divider)
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = stringResource(R.string.catalog_sim_total_label),
                                style = MaterialTheme.typography.titleMedium
                            )
                            Text(
                                text = M2Formatting.formatRupiah(breakdown.finalTotal),
                                style = MaterialTheme.typography.titleLarge,
                                color = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.testTag("catalog_sim_total_value")
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun SimBreakdownRow(
    label: String,
    value: String
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        Text(
            text = value,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurface
        )
    }
}
