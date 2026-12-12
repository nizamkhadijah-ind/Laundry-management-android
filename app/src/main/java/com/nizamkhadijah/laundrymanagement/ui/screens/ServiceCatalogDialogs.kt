package com.nizamkhadijah.laundrymanagement.ui.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExposedDropdownMenuBox
import androidx.compose.material3.ExposedDropdownMenuDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.MenuAnchorType
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.nizamkhadijah.laundrymanagement.R
import com.nizamkhadijah.laundrymanagement.domain.catalog.FixedServiceCategory
import com.nizamkhadijah.laundrymanagement.domain.model.FeeApplicabilityScope
import com.nizamkhadijah.laundrymanagement.domain.model.FeeApplicationMode
import com.nizamkhadijah.laundrymanagement.domain.model.FeeCalculationType
import com.nizamkhadijah.laundrymanagement.domain.model.ServiceItem
import com.nizamkhadijah.laundrymanagement.domain.model.ServicePricingMode
import com.nizamkhadijah.laundrymanagement.domain.model.ServiceUnitCode
import com.nizamkhadijah.laundrymanagement.ui.viewmodel.AdditionalFeeFormDialogState
import com.nizamkhadijah.laundrymanagement.ui.viewmodel.ServiceFormDialogState

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun ServiceFormDialog(
    state: ServiceFormDialogState,
    onCategoryChange: (FixedServiceCategory) -> Unit,
    onCodeChange: (String) -> Unit,
    onNameChange: (String) -> Unit,
    onUnitChange: (ServiceUnitCode) -> Unit,
    onPricingModeChange: (ServicePricingMode) -> Unit,
    onBasePriceChange: (String) -> Unit,
    onDurationChange: (String) -> Unit,
    onDescriptionChange: (String) -> Unit,
    onOtherNoteChange: (String) -> Unit = {},
    onSubmit: () -> Unit,
    onDismiss: () -> Unit
) {
    if (!state.isVisible) return

    AlertDialog(
        onDismissRequest = onDismiss,
        modifier = Modifier.testTag("catalog_service_form_dialog"),
        title = {
            Text(
                stringResource(
                    if (state.editingServiceId == null) R.string.catalog_service_form_add
                    else R.string.catalog_service_form_edit
                )
            )
        },
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(max = 460.dp)
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                CatalogDropdownField(
                    label = stringResource(R.string.catalog_service_category_label),
                    selectedLabel = state.selectedFixedCategory.displayName,
                    options = FixedServiceCategory.entries,
                    optionLabel = { it.displayName },
                    optionTestTag = { "catalog_service_category_${it.code.lowercase()}" },
                    dropdownTestTag = "catalog_service_category_dropdown",
                    enabled = !state.isSubmitting,
                    onSelectOption = onCategoryChange
                )

                if (state.selectedFixedCategory == FixedServiceCategory.LAINNYA) {
                    OutlinedTextField(
                        value = state.otherCategoryNote,
                        onValueChange = onOtherNoteChange,
                        label = { Text(stringResource(R.string.catalog_service_other_note_label)) },
                        placeholder = { Text(stringResource(R.string.catalog_service_other_note_placeholder)) },
                        maxLines = 2,
                        enabled = !state.isSubmitting,
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("catalog_service_other_note_input")
                    )
                }

                OutlinedTextField(
                    value = state.serviceCode,
                    onValueChange = onCodeChange,
                    label = { Text(stringResource(R.string.catalog_code_label)) },
                    singleLine = true,
                    enabled = !state.isSubmitting,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("catalog_service_code_input")
                )
                OutlinedTextField(
                    value = state.name,
                    onValueChange = onNameChange,
                    label = { Text(stringResource(R.string.catalog_name_label)) },
                    singleLine = true,
                    enabled = !state.isSubmitting,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("catalog_service_name_input")
                )

                CatalogDropdownField(
                    label = stringResource(R.string.catalog_service_unit_label),
                    selectedLabel = state.unitCode.labelId,
                    options = ServiceUnitCode.entries,
                    optionLabel = { it.labelId },
                    optionTestTag = { "catalog_service_unit_${it.name.lowercase()}" },
                    dropdownTestTag = "catalog_service_unit_dropdown",
                    enabled = !state.isSubmitting,
                    onSelectOption = onUnitChange
                )

                CatalogDropdownField(
                    label = stringResource(R.string.catalog_service_pricing_mode_label),
                    selectedLabel = state.pricingMode.labelId,
                    options = ServicePricingMode.entries,
                    optionLabel = { it.labelId },
                    optionTestTag = { "catalog_service_mode_${it.name.lowercase()}" },
                    dropdownTestTag = "catalog_service_pricing_mode_dropdown",
                    enabled = !state.isSubmitting,
                    onSelectOption = onPricingModeChange
                )

                OutlinedTextField(
                    value = state.basePriceInput,
                    onValueChange = onBasePriceChange,
                    label = { Text(stringResource(R.string.catalog_service_base_price_label)) },
                    singleLine = true,
                    enabled = !state.isSubmitting,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("catalog_service_price_input")
                )
                OutlinedTextField(
                    value = state.durationInput,
                    onValueChange = onDurationChange,
                    label = { Text(stringResource(R.string.catalog_service_duration_label)) },
                    singleLine = true,
                    enabled = !state.isSubmitting,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    modifier = Modifier.fillMaxWidth()
                )
                if (state.selectedFixedCategory != FixedServiceCategory.LAINNYA) {
                    OutlinedTextField(
                        value = state.description,
                        onValueChange = onDescriptionChange,
                        label = { Text(stringResource(R.string.catalog_desc_label)) },
                        maxLines = 2,
                        enabled = !state.isSubmitting,
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("catalog_service_description_input")
                    )
                }

                if (!state.error.isNullOrBlank()) {
                    DialogErrorBanner(message = state.error)
                }
            }
        },
        confirmButton = {
            Button(
                onClick = onSubmit,
                enabled = !state.isSubmitting,
                modifier = Modifier
                    .heightIn(min = 48.dp)
                    .minimumInteractiveComponentSize()
                    .testTag("catalog_service_submit_button")
            ) {
                Text(stringResource(R.string.catalog_service_save))
            }
        },
        dismissButton = {
            TextButton(
                onClick = onDismiss,
                enabled = !state.isSubmitting,
                modifier = Modifier
                    .heightIn(min = 48.dp)
                    .minimumInteractiveComponentSize()
            ) {
                Text(stringResource(R.string.customer_form_cancel))
            }
        }
    )
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun <T> CatalogDropdownField(
    label: String,
    selectedLabel: String,
    options: List<T>,
    optionLabel: (T) -> String,
    optionTestTag: (T) -> String,
    dropdownTestTag: String,
    enabled: Boolean,
    onSelectOption: (T) -> Unit
) {
    var expanded by remember { mutableStateOf(false) }

    ExposedDropdownMenuBox(
        expanded = expanded && enabled,
        onExpandedChange = {
            if (enabled) {
                expanded = !expanded
            }
        },
        modifier = Modifier.fillMaxWidth()
    ) {
        OutlinedTextField(
            value = selectedLabel,
            onValueChange = {},
            readOnly = true,
            enabled = enabled,
            label = { Text(label) },
            trailingIcon = { ExposedDropdownMenuDefaults.TrailingIcon(expanded = expanded && enabled) },
            colors = ExposedDropdownMenuDefaults.outlinedTextFieldColors(),
            modifier = Modifier
                .menuAnchor(MenuAnchorType.PrimaryNotEditable, enabled = enabled)
                .fillMaxWidth()
                .minimumInteractiveComponentSize()
                .testTag(dropdownTestTag)
        )
        ExposedDropdownMenu(
            expanded = expanded && enabled,
            onDismissRequest = { expanded = false }
        ) {
            options.forEach { option ->
                DropdownMenuItem(
                    text = { Text(optionLabel(option)) },
                    onClick = {
                        expanded = false
                        onSelectOption(option)
                    },
                    contentPadding = ExposedDropdownMenuDefaults.ItemContentPadding,
                    modifier = Modifier
                        .minimumInteractiveComponentSize()
                        .testTag(optionTestTag(option))
                )
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun AdditionalFeeFormDialog(
    state: AdditionalFeeFormDialogState,
    services: List<ServiceItem>,
    onScopeChange: (FeeApplicabilityScope) -> Unit,
    onServiceChange: (String?) -> Unit,
    onCodeChange: (String) -> Unit,
    onNameChange: (String) -> Unit,
    onCalcTypeChange: (FeeCalculationType) -> Unit,
    onAmountChange: (String) -> Unit,
    onPercentageChange: (String) -> Unit,
    onModeChange: (FeeApplicationMode) -> Unit,
    onOptionalChange: (Boolean) -> Unit,
    onDescriptionChange: (String) -> Unit,
    onSubmit: () -> Unit,
    onDismiss: () -> Unit
) {
    if (!state.isVisible) return

    AlertDialog(
        onDismissRequest = onDismiss,
        modifier = Modifier.testTag("catalog_fee_form_dialog"),
        title = {
            Text(
                stringResource(
                    if (state.editingFeeId == null) R.string.catalog_fee_form_add
                    else R.string.catalog_fee_form_edit
                )
            )
        },
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(max = 460.dp)
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                OutlinedTextField(
                    value = state.feeCode,
                    onValueChange = onCodeChange,
                    label = { Text(stringResource(R.string.catalog_code_label)) },
                    singleLine = true,
                    enabled = !state.isSubmitting,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("catalog_fee_code_input")
                )
                OutlinedTextField(
                    value = state.name,
                    onValueChange = onNameChange,
                    label = { Text(stringResource(R.string.catalog_name_label)) },
                    singleLine = true,
                    enabled = !state.isSubmitting,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("catalog_fee_name_input")
                )

                Text(
                    text = stringResource(R.string.catalog_fee_scope_label),
                    style = MaterialTheme.typography.labelLarge
                )
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    FilterChip(
                        selected = state.applicabilityScope == FeeApplicabilityScope.SERVICE_ITEM,
                        onClick = { onScopeChange(FeeApplicabilityScope.SERVICE_ITEM) },
                        label = { Text(stringResource(R.string.catalog_fee_scope_item)) },
                        enabled = !state.isSubmitting,
                        modifier = Modifier
                            .minimumInteractiveComponentSize()
                            .testTag("catalog_fee_scope_item")
                    )
                    FilterChip(
                        selected = state.applicabilityScope == FeeApplicabilityScope.ORDER,
                        onClick = { onScopeChange(FeeApplicabilityScope.ORDER) },
                        label = { Text(stringResource(R.string.catalog_fee_scope_order)) },
                        enabled = !state.isSubmitting,
                        modifier = Modifier
                            .minimumInteractiveComponentSize()
                            .testTag("catalog_fee_scope_order")
                    )
                }

                if (state.applicabilityScope == FeeApplicabilityScope.SERVICE_ITEM && services.isNotEmpty()) {
                    Text(
                        text = stringResource(R.string.catalog_fee_service_label),
                        style = MaterialTheme.typography.labelLarge
                    )
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        FilterChip(
                            selected = state.serviceId == null,
                            onClick = { onServiceChange(null) },
                            label = { Text(stringResource(R.string.catalog_fee_service_all)) },
                            enabled = !state.isSubmitting,
                            modifier = Modifier.minimumInteractiveComponentSize()
                        )
                        services.forEach { svc ->
                            FilterChip(
                                selected = state.serviceId == svc.id,
                                onClick = { onServiceChange(svc.id) },
                                label = { Text(svc.name) },
                                enabled = !state.isSubmitting,
                                modifier = Modifier.minimumInteractiveComponentSize()
                            )
                        }
                    }
                }

                Text(
                    text = stringResource(R.string.catalog_fee_calc_type_label),
                    style = MaterialTheme.typography.labelLarge
                )
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    FilterChip(
                        selected = state.calculationType == FeeCalculationType.FIXED,
                        onClick = { onCalcTypeChange(FeeCalculationType.FIXED) },
                        label = { Text(stringResource(R.string.catalog_fee_calc_fixed)) },
                        enabled = !state.isSubmitting,
                        modifier = Modifier
                            .minimumInteractiveComponentSize()
                            .testTag("catalog_fee_calc_fixed")
                    )
                    FilterChip(
                        selected = state.calculationType == FeeCalculationType.PER_UNIT,
                        onClick = { onCalcTypeChange(FeeCalculationType.PER_UNIT) },
                        label = { Text(stringResource(R.string.catalog_fee_calc_per_unit)) },
                        enabled = !state.isSubmitting,
                        modifier = Modifier
                            .minimumInteractiveComponentSize()
                            .testTag("catalog_fee_calc_per_unit")
                    )
                    FilterChip(
                        selected = state.calculationType == FeeCalculationType.PERCENTAGE,
                        onClick = { onCalcTypeChange(FeeCalculationType.PERCENTAGE) },
                        label = { Text(stringResource(R.string.catalog_fee_calc_pct)) },
                        enabled = !state.isSubmitting,
                        modifier = Modifier
                            .minimumInteractiveComponentSize()
                            .testTag("catalog_fee_calc_percentage")
                    )
                }

                if (state.calculationType == FeeCalculationType.PERCENTAGE) {
                    OutlinedTextField(
                        value = state.percentageInput,
                        onValueChange = onPercentageChange,
                        label = { Text(stringResource(R.string.catalog_fee_pct_label)) },
                        singleLine = true,
                        enabled = !state.isSubmitting,
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("catalog_fee_pct_input")
                    )
                } else {
                    OutlinedTextField(
                        value = state.amountInput,
                        onValueChange = onAmountChange,
                        label = { Text(stringResource(R.string.catalog_fee_amount_label)) },
                        singleLine = true,
                        enabled = !state.isSubmitting,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("catalog_fee_amount_input")
                    )
                }

                Text(
                    text = stringResource(R.string.catalog_fee_mode_label),
                    style = MaterialTheme.typography.labelLarge
                )
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    FilterChip(
                        selected = state.applicationMode == FeeApplicationMode.MANUAL,
                        onClick = { onModeChange(FeeApplicationMode.MANUAL) },
                        label = { Text(stringResource(R.string.catalog_fee_mode_manual)) },
                        enabled = !state.isSubmitting,
                        modifier = Modifier.minimumInteractiveComponentSize()
                    )
                    FilterChip(
                        selected = state.applicationMode == FeeApplicationMode.AUTOMATIC,
                        onClick = { onModeChange(FeeApplicationMode.AUTOMATIC) },
                        label = { Text(stringResource(R.string.catalog_fee_mode_auto)) },
                        enabled = !state.isSubmitting,
                        modifier = Modifier.minimumInteractiveComponentSize()
                    )
                }

                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Checkbox(
                        checked = state.isOptional,
                        onCheckedChange = onOptionalChange,
                        enabled = !state.isSubmitting
                    )
                    Text(
                        text = stringResource(R.string.catalog_fee_optional_label),
                        style = MaterialTheme.typography.bodyMedium
                    )
                }

                OutlinedTextField(
                    value = state.description,
                    onValueChange = onDescriptionChange,
                    label = { Text(stringResource(R.string.catalog_desc_label)) },
                    maxLines = 2,
                    enabled = !state.isSubmitting,
                    modifier = Modifier.fillMaxWidth()
                )

                if (!state.error.isNullOrBlank()) {
                    DialogErrorBanner(message = state.error)
                }
            }
        },
        confirmButton = {
            Button(
                onClick = onSubmit,
                enabled = !state.isSubmitting,
                modifier = Modifier
                    .heightIn(min = 48.dp)
                    .minimumInteractiveComponentSize()
                    .testTag("catalog_fee_submit_button")
            ) {
                Text(stringResource(R.string.customer_form_save))
            }
        },
        dismissButton = {
            TextButton(
                onClick = onDismiss,
                enabled = !state.isSubmitting,
                modifier = Modifier
                    .heightIn(min = 48.dp)
                    .minimumInteractiveComponentSize()
            ) {
                Text(stringResource(R.string.customer_form_cancel))
            }
        }
    )
}


