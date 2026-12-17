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
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.Clear
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.outlined.Lock
import androidx.compose.material.icons.outlined.Person
import androidx.compose.material.icons.outlined.Remove
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.nizamkhadijah.laundrymanagement.R
import com.nizamkhadijah.laundrymanagement.domain.model.FeeApplicationMode
import com.nizamkhadijah.laundrymanagement.domain.model.ServiceAdditionalFee
import com.nizamkhadijah.laundrymanagement.domain.model.ServiceItem
import com.nizamkhadijah.laundrymanagement.domain.model.ServicePricingMode
import com.nizamkhadijah.laundrymanagement.domain.model.ServiceUnitCode
import com.nizamkhadijah.laundrymanagement.domain.model.ServiceVariant
import com.nizamkhadijah.laundrymanagement.domain.order.CalculatedOrderItemPlan
import com.nizamkhadijah.laundrymanagement.ui.components.EmptyStateCard
import com.nizamkhadijah.laundrymanagement.ui.components.ErrorStateCard
import com.nizamkhadijah.laundrymanagement.ui.components.StatusIndicator
import com.nizamkhadijah.laundrymanagement.ui.components.StatusTone
import com.nizamkhadijah.laundrymanagement.ui.navigation.OrderCreationUiActions
import com.nizamkhadijah.laundrymanagement.ui.theme.LaundryTheme
import com.nizamkhadijah.laundrymanagement.ui.util.M2Formatting
import com.nizamkhadijah.laundrymanagement.ui.viewmodel.OrderCreationUiState
import com.nizamkhadijah.laundrymanagement.ui.viewmodel.OrderDraftItemUiState

@Composable
fun OrderCreationFormScreen(
    uiState: OrderCreationUiState,
    actions: OrderCreationUiActions,
    modifier: Modifier = Modifier
) {
    BackHandler(enabled = uiState.isCreatingOrder) {
        if (!uiState.isSubmitting) {
            actions.onCloseCreateOrder()
        }
    }

    BoxWithConstraints(
        modifier = modifier
            .fillMaxSize()
            .testTag("order_create_screen"),
        contentAlignment = Alignment.TopCenter
    ) {
        val isWideTablet = maxWidth >= 840.dp
        val horizontalPadding = if (isWideTablet) 24.dp else 16.dp

        val successState = uiState.submissionSuccess
        if (successState != null) {
            LazyColumn(
                modifier = Modifier
                    .fillMaxSize()
                    .widthIn(max = 780.dp),
                contentPadding = PaddingValues(horizontal = horizontalPadding, vertical = 18.dp),
                verticalArrangement = Arrangement.spacedBy(16.dp)
            ) {
                item(key = "order_success_header") {
                    OrderCreationHeader(
                        canNavigateBack = !uiState.isSubmitting,
                        onBack = actions.onCloseCreateOrder
                    )
                }
                item(key = "order_success_card") {
                    OrderCreationSuccessCard(
                        success = successState,
                        onBackToList = actions.onCloseCreateOrder,
                        onCreateAnother = actions.onStartAnotherOrder
                    )
                }
            }
            return@BoxWithConstraints
        }

        if (isWideTablet) {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .widthIn(max = 1120.dp)
                    .padding(horizontal = horizontalPadding, vertical = 16.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                OrderCreationHeader(
                    canNavigateBack = !uiState.isSubmitting,
                    onBack = actions.onCloseCreateOrder
                )
                Row(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(18.dp),
                    verticalAlignment = Alignment.Top
                ) {
                    LazyColumn(
                        modifier = Modifier
                            .weight(1.35f)
                            .fillMaxHeight(),
                        contentPadding = PaddingValues(bottom = 24.dp),
                        verticalArrangement = Arrangement.spacedBy(14.dp)
                    ) {
                        orderFormSections(
                            uiState = uiState,
                            actions = actions
                        )
                    }
                    Column(
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxHeight()
                            .verticalScroll(rememberScrollState())
                            .padding(bottom = 24.dp)
                    ) {
                        OrderSummaryAndSubmitCard(
                            uiState = uiState,
                            actions = actions
                        )
                    }
                }
            }
        } else {
            LazyColumn(
                modifier = Modifier
                    .fillMaxSize()
                    .widthIn(max = 760.dp),
                contentPadding = PaddingValues(horizontal = horizontalPadding, vertical = 16.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                item(key = "order_create_header") {
                    OrderCreationHeader(
                        canNavigateBack = !uiState.isSubmitting,
                        onBack = actions.onCloseCreateOrder
                    )
                }
                orderFormSections(
                    uiState = uiState,
                    actions = actions
                )
                item(key = "order_summary_section") {
                    OrderSummaryAndSubmitCard(
                        uiState = uiState,
                        actions = actions
                    )
                }
                item(key = "order_bottom_spacer") {
                    Spacer(modifier = Modifier.height(12.dp))
                }
            }
        }
    }
}

@Composable
private fun OrderCreationHeader(
    canNavigateBack: Boolean,
    onBack: () -> Unit
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        IconButton(
            onClick = onBack,
            enabled = canNavigateBack,
            modifier = Modifier
                .minimumInteractiveComponentSize()
                .testTag("order_create_back_button")
        ) {
            Icon(
                imageVector = Icons.AutoMirrored.Outlined.ArrowBack,
                contentDescription = stringResource(R.string.order_create_back_cd)
            )
        }
        Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(
                text = stringResource(R.string.order_create_title),
                style = MaterialTheme.typography.headlineSmall,
                color = MaterialTheme.colorScheme.onBackground
            )
            Text(
                text = stringResource(R.string.order_create_subtitle),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}

private fun LazyListScope.orderFormSections(
    uiState: OrderCreationUiState,
    actions: OrderCreationUiActions
) {
    item(key = "order_customer_section") {
        OrderCustomerSelectionCard(
            uiState = uiState,
            actions = actions
        )
    }

    item(key = "order_items_header") {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = stringResource(R.string.order_section_items_title),
                style = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.onBackground
            )
            OutlinedButton(
                onClick = actions.onAddDraftItem,
                enabled = !uiState.isSubmitting && !uiState.isCatalogLoading && uiState.activeServices.isNotEmpty(),
                shape = LaundryTheme.shapes.button,
                modifier = Modifier
                    .heightIn(min = 48.dp)
                    .testTag("order_add_item_button")
            ) {
                Icon(
                    imageVector = Icons.Outlined.Add,
                    contentDescription = null,
                    modifier = Modifier.size(18.dp)
                )
                Spacer(modifier = Modifier.width(6.dp))
                Text(stringResource(R.string.order_add_item))
            }
        }
    }

    if (uiState.isCatalogLoading) {
        item(key = "order_catalog_loading") {
            Card(
                modifier = Modifier.fillMaxWidth(),
                shape = LaundryTheme.shapes.card,
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(LaundryTheme.spacing.md),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    CircularProgressIndicator(modifier = Modifier.size(22.dp), strokeWidth = 2.5.dp)
                    Text(
                        text = stringResource(R.string.order_catalog_loading),
                        style = MaterialTheme.typography.bodyMedium
                    )
                }
            }
        }
    } else if (uiState.catalogErrorMessage != null) {
        item(key = "order_catalog_error") {
            ErrorStateCard(
                title = stringResource(R.string.state_error_title),
                description = uiState.catalogErrorMessage,
                retryLabel = stringResource(R.string.state_error_retry),
                onRetry = actions.onRetryCatalog
            )
        }
    } else if (uiState.activeServices.isEmpty()) {
        item(key = "order_catalog_empty") {
            EmptyStateCard(
                title = stringResource(R.string.catalog_services_empty_title),
                description = stringResource(R.string.order_catalog_empty)
            )
        }
    } else {
        itemsIndexed(
            items = uiState.draftItems,
            key = { _, item -> item.lineId }
        ) { index, draftItem ->
            val previewItem = uiState.previewPlan?.items?.getOrNull(index)
                ?.takeIf { it.serviceId == draftItem.serviceId }
            val selectedService = uiState.activeServices.firstOrNull { it.id == draftItem.serviceId }
            val serviceVariants = selectedService?.let {
                uiState.activeVariantsByServiceId[it.id].orEmpty()
            }.orEmpty()
            val serviceItemFees = selectedService?.let {
                uiState.activeItemFeesByServiceId[it.id].orEmpty()
            }.orEmpty()

            OrderDraftItemCard(
                index = index,
                draftItem = draftItem,
                canRemove = uiState.draftItems.size > 1,
                isSubmitting = uiState.isSubmitting,
                activeServices = uiState.activeServices,
                selectedService = selectedService,
                variants = serviceVariants,
                itemFees = serviceItemFees,
                previewItem = previewItem,
                actions = actions
            )
        }
    }

    if (uiState.activeOrderFees.isNotEmpty()) {
        item(key = "order_fees_section") {
            OrderLevelFeesCard(
                fees = uiState.activeOrderFees,
                selectedManualFeeIds = uiState.selectedManualOrderFeeIds,
                excludedOptionalAutoFeeIds = uiState.excludedOptionalAutoOrderFeeIds,
                isSubmitting = uiState.isSubmitting,
                onToggleFee = actions.onToggleOrderFee
            )
        }
    }

    item(key = "order_notes_section") {
        Card(
            modifier = Modifier.fillMaxWidth(),
            shape = LaundryTheme.shapes.card,
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
            border = BorderStroke(1.dp, LaundryTheme.colors.divider)
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(LaundryTheme.spacing.md),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Text(
                    text = stringResource(R.string.order_section_notes_title),
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.onSurface
                )
                OutlinedTextField(
                    value = uiState.notesInput,
                    onValueChange = actions.onNotesChange,
                    enabled = !uiState.isSubmitting,
                    label = { Text(stringResource(R.string.order_notes_label)) },
                    placeholder = { Text(stringResource(R.string.order_notes_placeholder)) },
                    minLines = 2,
                    maxLines = 4,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("order_notes_input")
                )
            }
        }
    }
}

@Composable
private fun OrderCustomerSelectionCard(
    uiState: OrderCreationUiState,
    actions: OrderCreationUiActions
) {
    val semantic = LaundryTheme.colors
    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = LaundryTheme.shapes.card,
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        border = BorderStroke(1.dp, semantic.divider)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(LaundryTheme.spacing.md),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = stringResource(R.string.order_section_customer_title),
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.onSurface
                )
                if (uiState.selectedCustomer != null && !uiState.isCustomerPickerExpanded) {
                    TextButton(
                        onClick = { actions.onToggleCustomerPicker(true) },
                        enabled = !uiState.isSubmitting,
                        modifier = Modifier
                            .minimumInteractiveComponentSize()
                            .testTag("order_change_customer_button")
                    ) {
                        Text(stringResource(R.string.order_customer_change))
                    }
                }
            }

            uiState.selectedCustomer?.let { selected ->
                Card(
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("order_selected_customer_card"),
                    shape = LaundryTheme.shapes.button,
                    colors = CardDefaults.cardColors(
                        containerColor = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.45f)
                    ),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.35f))
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 12.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.Person,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary
                        )
                        Column(
                            modifier = Modifier.weight(1f),
                            verticalArrangement = Arrangement.spacedBy(2.dp)
                        ) {
                            Text(
                                text = selected.name,
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.SemiBold,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                            Text(
                                text = "${selected.customerNumber} • ${selected.phone ?: stringResource(R.string.order_customer_no_phone)}",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        StatusIndicator(
                            label = stringResource(R.string.customers_status_active),
                            tone = StatusTone.SUCCESS
                        )
                    }
                }
            }

            if (uiState.selectedCustomer == null || uiState.isCustomerPickerExpanded) {
                OutlinedTextField(
                    value = uiState.customerSearchQuery,
                    onValueChange = actions.onCustomerSearchChange,
                    enabled = !uiState.isSubmitting,
                    singleLine = true,
                    label = { Text(stringResource(R.string.order_customer_search_label)) },
                    placeholder = { Text(stringResource(R.string.order_customer_search_placeholder)) },
                    leadingIcon = {
                        Icon(
                            imageVector = Icons.Outlined.Search,
                            contentDescription = null
                        )
                    },
                    trailingIcon = {
                        if (uiState.customerSearchQuery.isNotEmpty()) {
                            IconButton(
                                onClick = { actions.onCustomerSearchChange("") },
                                modifier = Modifier.minimumInteractiveComponentSize()
                            ) {
                                Icon(
                                    imageVector = Icons.Outlined.Clear,
                                    contentDescription = stringResource(R.string.cd_clear_search)
                                )
                            }
                        }
                    },
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("order_customer_search_input")
                )

                when {
                    uiState.customerSearchQuery.isBlank() -> {
                        Text(
                            text = stringResource(R.string.order_customer_search_prompt),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.testTag("order_customer_search_prompt")
                        )
                    }
                    uiState.isCustomersLoading -> {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            CircularProgressIndicator(modifier = Modifier.size(18.dp), strokeWidth = 2.dp)
                            Text(
                                text = stringResource(R.string.order_customer_loading),
                                style = MaterialTheme.typography.bodySmall
                            )
                        }
                    }
                    uiState.isCustomerPermissionDenied -> {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Outlined.Lock,
                                contentDescription = null,
                                tint = semantic.error
                            )
                            Text(
                                text = uiState.customersErrorMessage
                                    ?: stringResource(R.string.customers_permission_denied_desc),
                                style = MaterialTheme.typography.bodySmall,
                                color = semantic.error
                            )
                        }
                    }
                    uiState.customersErrorMessage != null -> {
                        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            Text(
                                text = uiState.customersErrorMessage,
                                style = MaterialTheme.typography.bodySmall,
                                color = semantic.error
                            )
                            OutlinedButton(
                                onClick = actions.onRetryCustomers,
                                modifier = Modifier.heightIn(min = 48.dp)
                            ) {
                                Text(stringResource(R.string.state_error_retry))
                            }
                        }
                    }
                    uiState.customers.isEmpty() -> {
                        Text(
                            text = stringResource(R.string.order_customer_empty),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.testTag("order_customer_not_found")
                        )
                    }
                    else -> {
                        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            uiState.customers.forEach { customer ->
                                val isSelected = uiState.selectedCustomer?.id == customer.id
                                Card(
                                    onClick = { actions.onSelectCustomer(customer) },
                                    enabled = !uiState.isSubmitting,
                                    shape = LaundryTheme.shapes.button,
                                    colors = CardDefaults.cardColors(
                                        containerColor = if (isSelected) {
                                            MaterialTheme.colorScheme.secondaryContainer
                                        } else {
                                            MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f)
                                        }
                                    ),
                                    border = BorderStroke(
                                        width = 1.dp,
                                        color = if (isSelected) {
                                            MaterialTheme.colorScheme.primary
                                        } else {
                                            semantic.border
                                        }
                                    ),
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .heightIn(min = 48.dp)
                                        .testTag("order_customer_item_${customer.id}")
                                ) {
                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .padding(horizontal = 12.dp, vertical = 10.dp),
                                        horizontalArrangement = Arrangement.SpaceBetween,
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Column(
                                            modifier = Modifier.weight(1f),
                                            verticalArrangement = Arrangement.spacedBy(2.dp)
                                        ) {
                                            Text(
                                                text = customer.name,
                                                style = MaterialTheme.typography.titleSmall,
                                                color = MaterialTheme.colorScheme.onSurface
                                            )
                                            Text(
                                                text = "${customer.customerNumber} • ${customer.phone ?: stringResource(R.string.order_customer_no_phone)}",
                                                style = MaterialTheme.typography.bodySmall,
                                                color = MaterialTheme.colorScheme.onSurfaceVariant
                                            )
                                        }
                                        StatusIndicator(
                                            label = customer.customerNumber,
                                            tone = if (isSelected) StatusTone.INFO else StatusTone.NEUTRAL
                                        )
                                    }
                                }
                            }

                            if (uiState.hasMoreCustomers) {
                                OutlinedButton(
                                    onClick = actions.onLoadMoreCustomers,
                                    enabled = !uiState.isCustomersLoadingMore && !uiState.isSubmitting,
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .heightIn(min = 48.dp)
                                        .testTag("order_customer_load_more_button")
                                ) {
                                    Text(stringResource(R.string.order_customer_load_more))
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun OrderDraftItemCard(
    index: Int,
    draftItem: OrderDraftItemUiState,
    canRemove: Boolean,
    isSubmitting: Boolean,
    activeServices: List<ServiceItem>,
    selectedService: ServiceItem?,
    variants: List<ServiceVariant>,
    itemFees: List<ServiceAdditionalFee>,
    previewItem: CalculatedOrderItemPlan?,
    actions: OrderCreationUiActions
) {
    val semantic = LaundryTheme.colors
    Card(
        modifier = Modifier
            .fillMaxWidth()
            .testTag("order_item_card_$index"),
        shape = LaundryTheme.shapes.card,
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        border = BorderStroke(1.dp, semantic.divider)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(LaundryTheme.spacing.md),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = stringResource(R.string.order_item_header, index + 1),
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.onSurface
                )
                if (canRemove) {
                    IconButton(
                        onClick = { actions.onRemoveDraftItem(draftItem.lineId) },
                        enabled = !isSubmitting,
                        modifier = Modifier
                            .minimumInteractiveComponentSize()
                            .testTag("order_item_${index}_remove_button")
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.DeleteOutline,
                            contentDescription = stringResource(R.string.order_remove_item),
                            tint = semantic.error
                        )
                    }
                }
            }

            Text(
                text = stringResource(R.string.order_select_service_label),
                style = MaterialTheme.typography.labelLarge,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )

            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                activeServices.forEach { service ->
                    val isSelected = draftItem.serviceId == service.id
                    FilterChip(
                        selected = isSelected,
                        onClick = { actions.onSelectItemService(draftItem.lineId, service.id) },
                        enabled = !isSubmitting,
                        label = {
                            Text(
                                "${service.name} (${M2Formatting.formatRupiah(service.basePrice)}/${service.unitCode.labelId})"
                            )
                        },
                        modifier = Modifier
                            .heightIn(min = 48.dp)
                            .testTag("order_item_${index}_service_${service.id}")
                    )
                }
            }

            if (selectedService != null && variants.isNotEmpty()) {
                Text(
                    text = stringResource(R.string.order_select_variant_label),
                    style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    FilterChip(
                        selected = draftItem.variantId == null,
                        onClick = { actions.onSelectItemVariant(draftItem.lineId, null) },
                        enabled = !isSubmitting,
                        label = { Text(stringResource(R.string.order_variant_none)) },
                        modifier = Modifier
                            .heightIn(min = 48.dp)
                            .testTag("order_item_${index}_variant_none")
                    )
                    variants.forEach { variant ->
                        FilterChip(
                            selected = draftItem.variantId == variant.id,
                            onClick = { actions.onSelectItemVariant(draftItem.lineId, variant.id) },
                            enabled = !isSubmitting,
                            label = { Text(variant.name) },
                            modifier = Modifier
                                .heightIn(min = 48.dp)
                                .testTag("order_item_${index}_variant_${variant.id}")
                        )
                    }
                }
            }

            if (selectedService != null) {
                if (selectedService.unitCode == ServiceUnitCode.KG) {
                    val billableHint = previewItem?.billableWeightGrams?.let {
                        stringResource(R.string.order_item_preview_billable, formatGramsAsKg(it.toLong()))
                    }
                    OutlinedTextField(
                        value = draftItem.weightKgInput,
                        onValueChange = { actions.onItemWeightKgChange(draftItem.lineId, it) },
                        enabled = !isSubmitting,
                        singleLine = true,
                        isError = draftItem.inputErrorMessage != null,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                        label = { Text(stringResource(R.string.order_weight_input_label)) },
                        placeholder = { Text(stringResource(R.string.order_weight_input_placeholder)) },
                        supportingText = {
                            val support = draftItem.inputErrorMessage ?: billableHint
                            if (support != null) {
                                Text(support)
                            }
                        },
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("order_item_${index}_weight_input")
                    )
                } else {
                    val isFixedMode = selectedService.pricingMode == ServicePricingMode.FIXED
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        if (!isFixedMode) {
                            IconButton(
                                onClick = { actions.onStepItemQuantity(draftItem.lineId, -1) },
                                enabled = !isSubmitting,
                                modifier = Modifier
                                    .minimumInteractiveComponentSize()
                                    .testTag("order_item_${index}_qty_dec")
                            ) {
                                Icon(
                                    imageVector = Icons.Outlined.Remove,
                                    contentDescription = stringResource(R.string.order_qty_dec_cd)
                                )
                            }
                        }
                        OutlinedTextField(
                            value = if (isFixedMode) "1" else draftItem.quantityInput,
                            onValueChange = { actions.onItemQuantityChange(draftItem.lineId, it) },
                            enabled = !isSubmitting && !isFixedMode,
                            readOnly = isFixedMode,
                            singleLine = true,
                            isError = draftItem.inputErrorMessage != null,
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                            label = {
                                Text(stringResource(R.string.order_qty_input_label, selectedService.unitCode.labelId))
                            },
                            supportingText = {
                                val msg = draftItem.inputErrorMessage
                                    ?: if (isFixedMode) stringResource(R.string.order_qty_fixed_hint) else null
                                if (msg != null) {
                                    Text(msg)
                                }
                            },
                            modifier = Modifier
                                .weight(1f)
                                .testTag("order_item_${index}_qty_input")
                        )
                        if (!isFixedMode) {
                            IconButton(
                                onClick = { actions.onStepItemQuantity(draftItem.lineId, 1) },
                                enabled = !isSubmitting,
                                modifier = Modifier
                                    .minimumInteractiveComponentSize()
                                    .testTag("order_item_${index}_qty_inc")
                            ) {
                                Icon(
                                    imageVector = Icons.Outlined.Add,
                                    contentDescription = stringResource(R.string.order_qty_inc_cd)
                                )
                            }
                        }
                    }
                }
            }

            if (selectedService != null && itemFees.isNotEmpty()) {
                Text(
                    text = stringResource(R.string.order_item_fees_label),
                    style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                FeeSelectionChipGroup(
                    fees = itemFees,
                    selectedManualFeeIds = draftItem.selectedManualFeeIds,
                    excludedOptionalAutoFeeIds = draftItem.excludedOptionalAutoFeeIds,
                    isSubmitting = isSubmitting,
                    testTagPrefix = "order_item_${index}_fee",
                    onToggleFee = { feeId -> actions.onToggleItemFee(draftItem.lineId, feeId) }
                )
            }

            if (previewItem != null) {
                HorizontalDivider(color = semantic.divider)
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = stringResource(
                            R.string.order_item_preview_line_total,
                            M2Formatting.formatRupiah(previewItem.lineTotal)
                        ),
                        style = MaterialTheme.typography.labelLarge,
                        fontWeight = FontWeight.SemiBold,
                        color = MaterialTheme.colorScheme.primary
                    )
                    Text(
                        text = "${M2Formatting.formatRupiah(previewItem.unitPrice)} / ${previewItem.unitCodeSnapshot.labelId}",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        }
    }
}

@Composable
private fun OrderLevelFeesCard(
    fees: List<ServiceAdditionalFee>,
    selectedManualFeeIds: Set<String>,
    excludedOptionalAutoFeeIds: Set<String>,
    isSubmitting: Boolean,
    onToggleFee: (String) -> Unit
) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = LaundryTheme.shapes.card,
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        border = BorderStroke(1.dp, LaundryTheme.colors.divider)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(LaundryTheme.spacing.md),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Text(
                text = stringResource(R.string.order_section_order_fees_title),
                style = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.onSurface
            )
            Text(
                text = stringResource(R.string.order_section_order_fees_desc),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            FeeSelectionChipGroup(
                fees = fees,
                selectedManualFeeIds = selectedManualFeeIds,
                excludedOptionalAutoFeeIds = excludedOptionalAutoFeeIds,
                isSubmitting = isSubmitting,
                testTagPrefix = "order_fee",
                onToggleFee = onToggleFee
            )
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun FeeSelectionChipGroup(
    fees: List<ServiceAdditionalFee>,
    selectedManualFeeIds: Set<String>,
    excludedOptionalAutoFeeIds: Set<String>,
    isSubmitting: Boolean,
    testTagPrefix: String,
    onToggleFee: (String) -> Unit
) {
    FlowRow(
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        fees.forEach { fee ->
            val isMandatoryAuto = fee.applicationMode == FeeApplicationMode.AUTOMATIC && !fee.isOptional
            val isSelected = when (fee.applicationMode) {
                FeeApplicationMode.AUTOMATIC -> fee.id !in excludedOptionalAutoFeeIds
                FeeApplicationMode.MANUAL -> fee.id in selectedManualFeeIds
            }
            val modeBadge = when {
                isMandatoryAuto -> stringResource(R.string.order_fee_badge_auto_required)
                fee.applicationMode == FeeApplicationMode.AUTOMATIC -> stringResource(R.string.order_fee_badge_auto_optional)
                else -> stringResource(R.string.order_fee_badge_manual)
            }
            FilterChip(
                selected = isSelected,
                onClick = { onToggleFee(fee.id) },
                enabled = !isSubmitting && !isMandatoryAuto,
                leadingIcon = if (isMandatoryAuto) {
                    {
                        Icon(
                            imageVector = Icons.Outlined.Lock,
                            contentDescription = null,
                            modifier = Modifier.size(16.dp)
                        )
                    }
                } else {
                    null
                },
                label = {
                    Text("${fee.name} (${formatFeeValueLabel(fee)}) • $modeBadge")
                },
                modifier = Modifier
                    .heightIn(min = 48.dp)
                    .testTag("${testTagPrefix}_${fee.id}")
            )
        }
    }
}
