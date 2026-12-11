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
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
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
import com.nizamkhadijah.laundrymanagement.domain.model.FeeApplicabilityScope
import com.nizamkhadijah.laundrymanagement.domain.model.FeeApplicationMode
import com.nizamkhadijah.laundrymanagement.domain.model.FeeCalculationType
import com.nizamkhadijah.laundrymanagement.domain.model.ServiceCategory
import com.nizamkhadijah.laundrymanagement.domain.model.ServiceItem
import com.nizamkhadijah.laundrymanagement.domain.model.ServicePricingMode
import com.nizamkhadijah.laundrymanagement.domain.model.ServiceUnitCode
import com.nizamkhadijah.laundrymanagement.domain.model.VariantAdjustmentType
import com.nizamkhadijah.laundrymanagement.domain.model.VariantPricingMode
import com.nizamkhadijah.laundrymanagement.domain.model.WeightRoundingMode
import com.nizamkhadijah.laundrymanagement.ui.viewmodel.AdditionalFeeFormDialogState
import com.nizamkhadijah.laundrymanagement.ui.viewmodel.CategoryFormDialogState
import com.nizamkhadijah.laundrymanagement.ui.viewmodel.ServiceFormDialogState
import com.nizamkhadijah.laundrymanagement.ui.viewmodel.VariantFormDialogState

@Composable
internal fun CategoryFormDialog(
    state: CategoryFormDialogState,
    onCodeChange: (String) -> Unit,
    onNameChange: (String) -> Unit,
    onDescriptionChange: (String) -> Unit,
    onSortOrderChange: (String) -> Unit,
    onSubmit: () -> Unit,
    onDismiss: () -> Unit
) {
    if (!state.isVisible) return

    AlertDialog(
        onDismissRequest = onDismiss,
        modifier = Modifier.testTag("catalog_category_form_dialog"),
        title = {
            Text(
                stringResource(
                    if (state.editingCategoryId == null) R.string.catalog_category_form_add
                    else R.string.catalog_category_form_edit
                )
            )
        },
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                OutlinedTextField(
                    value = state.code,
                    onValueChange = onCodeChange,
                    label = { Text(stringResource(R.string.catalog_code_label)) },
                    singleLine = true,
                    enabled = !state.isSubmitting,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("catalog_category_code_input")
                )
                OutlinedTextField(
                    value = state.name,
                    onValueChange = onNameChange,
                    label = { Text(stringResource(R.string.catalog_name_label)) },
                    singleLine = true,
                    enabled = !state.isSubmitting,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("catalog_category_name_input")
                )
                OutlinedTextField(
                    value = state.sortOrderInput,
                    onValueChange = onSortOrderChange,
                    label = { Text(stringResource(R.string.catalog_sort_order_label)) },
                    singleLine = true,
                    enabled = !state.isSubmitting,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("catalog_category_sort_input")
                )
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
                    .testTag("catalog_category_submit_button")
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

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun ServiceFormDialog(
    state: ServiceFormDialogState,
    categories: List<ServiceCategory>,
    onCategoryChange: (String) -> Unit,
    onCodeChange: (String) -> Unit,
    onNameChange: (String) -> Unit,
    onUnitChange: (ServiceUnitCode) -> Unit,
    onPricingModeChange: (ServicePricingMode) -> Unit,
    onBasePriceChange: (String) -> Unit,
    onDurationChange: (String) -> Unit,
    onDescriptionChange: (String) -> Unit,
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
                Text(
                    text = stringResource(R.string.catalog_service_category_label),
                    style = MaterialTheme.typography.labelLarge
                )
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    categories.forEach { cat ->
                        FilterChip(
                            selected = state.categoryId == cat.id,
                            onClick = { onCategoryChange(cat.id) },
                            label = { Text(cat.name) },
                            enabled = !state.isSubmitting,
                            modifier = Modifier.minimumInteractiveComponentSize()
                        )
                    }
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

                Text(
                    text = stringResource(R.string.catalog_service_unit_label),
                    style = MaterialTheme.typography.labelLarge
                )
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    ServiceUnitCode.entries.forEach { unit ->
                        FilterChip(
                            selected = state.unitCode == unit,
                            onClick = { onUnitChange(unit) },
                            label = { Text(unit.labelId) },
                            enabled = !state.isSubmitting,
                            modifier = Modifier
                                .minimumInteractiveComponentSize()
                                .testTag("catalog_service_unit_${unit.name.lowercase()}")
                        )
                    }
                }

                Text(
                    text = stringResource(R.string.catalog_service_pricing_mode_label),
                    style = MaterialTheme.typography.labelLarge
                )
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    ServicePricingMode.entries.forEach { mode ->
                        FilterChip(
                            selected = state.pricingMode == mode,
                            onClick = { onPricingModeChange(mode) },
                            label = { Text(mode.labelId) },
                            enabled = !state.isSubmitting,
                            modifier = Modifier
                                .minimumInteractiveComponentSize()
                                .testTag("catalog_service_mode_${mode.name.lowercase()}")
                        )
                    }
                }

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
                    .testTag("catalog_service_submit_button")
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

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun VariantFormDialog(
    state: VariantFormDialogState,
    onCodeChange: (String) -> Unit,
    onNameChange: (String) -> Unit,
    onPricingModeChange: (VariantPricingMode) -> Unit,
    onFixedPriceChange: (String) -> Unit,
    onAdjustmentTypeChange: (VariantAdjustmentType) -> Unit,
    onAdjustmentValueChange: (String) -> Unit,
    onRoundingModeChange: (WeightRoundingMode) -> Unit,
    onRoundingIncrementChange: (String) -> Unit,
    onMinWeightChange: (String) -> Unit,
    onMinFeeChange: (String) -> Unit,
    onCutoffTimeChange: (String) -> Unit,
    onSubmit: () -> Unit,
    onDismiss: () -> Unit
) {
    if (!state.isVisible) return

    AlertDialog(
        onDismissRequest = onDismiss,
        modifier = Modifier.testTag("catalog_variant_form_dialog"),
        title = {
            Text(
                stringResource(
                    if (state.editingVariantId == null) R.string.catalog_variant_form_add
                    else R.string.catalog_variant_form_edit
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
                Text(
                    text = state.serviceName,
                    style = MaterialTheme.typography.titleSmall,
                    color = MaterialTheme.colorScheme.primary
                )
                OutlinedTextField(
                    value = state.variantCode,
                    onValueChange = onCodeChange,
                    label = { Text(stringResource(R.string.catalog_code_label)) },
                    singleLine = true,
                    enabled = !state.isSubmitting,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("catalog_variant_code_input")
                )
                OutlinedTextField(
                    value = state.name,
                    onValueChange = onNameChange,
                    label = { Text(stringResource(R.string.catalog_name_label)) },
                    singleLine = true,
                    enabled = !state.isSubmitting,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("catalog_variant_name_input")
                )

                Text(
                    text = stringResource(R.string.catalog_variant_pricing_mode_label),
                    style = MaterialTheme.typography.labelLarge
                )
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    FilterChip(
                        selected = state.pricingMode == VariantPricingMode.FIXED_PRICE,
                        onClick = { onPricingModeChange(VariantPricingMode.FIXED_PRICE) },
                        label = { Text(stringResource(R.string.catalog_variant_mode_fixed)) },
                        enabled = !state.isSubmitting,
                        modifier = Modifier
                            .minimumInteractiveComponentSize()
                            .testTag("catalog_variant_mode_fixed")
                    )
                    FilterChip(
                        selected = state.pricingMode == VariantPricingMode.PRICE_ADJUSTMENT,
                        onClick = { onPricingModeChange(VariantPricingMode.PRICE_ADJUSTMENT) },
                        label = { Text(stringResource(R.string.catalog_variant_mode_adjustment)) },
                        enabled = !state.isSubmitting,
                        modifier = Modifier
                            .minimumInteractiveComponentSize()
                            .testTag("catalog_variant_mode_adjustment")
                    )
                }

                if (state.pricingMode == VariantPricingMode.FIXED_PRICE) {
                    OutlinedTextField(
                        value = state.fixedPriceInput,
                        onValueChange = onFixedPriceChange,
                        label = { Text(stringResource(R.string.catalog_variant_fixed_price_label)) },
                        singleLine = true,
                        enabled = !state.isSubmitting,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("catalog_variant_fixed_price_input")
                    )
                } else {
                    Text(
                        text = stringResource(R.string.catalog_variant_adj_type_label),
                        style = MaterialTheme.typography.labelLarge
                    )
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        FilterChip(
                            selected = state.adjustmentType == VariantAdjustmentType.FIXED_AMOUNT,
                            onClick = { onAdjustmentTypeChange(VariantAdjustmentType.FIXED_AMOUNT) },
                            label = { Text(stringResource(R.string.catalog_variant_adj_fixed)) },
                            enabled = !state.isSubmitting,
                            modifier = Modifier.minimumInteractiveComponentSize()
                        )
                        FilterChip(
                            selected = state.adjustmentType == VariantAdjustmentType.PERCENTAGE,
                            onClick = { onAdjustmentTypeChange(VariantAdjustmentType.PERCENTAGE) },
                            label = { Text(stringResource(R.string.catalog_variant_adj_pct)) },
                            enabled = !state.isSubmitting,
                            modifier = Modifier.minimumInteractiveComponentSize()
                        )
                    }
                    OutlinedTextField(
                        value = state.adjustmentValueInput,
                        onValueChange = onAdjustmentValueChange,
                        label = { Text(stringResource(R.string.catalog_variant_adj_value_label)) },
                        singleLine = true,
                        enabled = !state.isSubmitting,
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("catalog_variant_adj_value_input")
                    )
                }

                Text(
                    text = stringResource(R.string.catalog_variant_rounding_label),
                    style = MaterialTheme.typography.labelLarge
                )
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    WeightRoundingMode.entries.forEach { rounding ->
                        FilterChip(
                            selected = state.weightRoundingMode == rounding,
                            onClick = { onRoundingModeChange(rounding) },
                            label = { Text(weightRoundingLabel(rounding)) },
                            enabled = !state.isSubmitting,
                            modifier = Modifier
                                .minimumInteractiveComponentSize()
                                .testTag("catalog_variant_rounding_${rounding.name.lowercase()}")
                        )
                    }
                }

                if (state.weightRoundingMode != WeightRoundingMode.NONE) {
                    OutlinedTextField(
                        value = state.roundingIncrementInput,
                        onValueChange = onRoundingIncrementChange,
                        label = { Text(stringResource(R.string.catalog_variant_rounding_inc_label)) },
                        singleLine = true,
                        enabled = !state.isSubmitting,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("catalog_variant_rounding_inc_input")
                    )
                }

                OutlinedTextField(
                    value = state.minWeightInput,
                    onValueChange = onMinWeightChange,
                    label = { Text(stringResource(R.string.catalog_variant_min_weight_label)) },
                    singleLine = true,
                    enabled = !state.isSubmitting,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("catalog_variant_min_weight_input")
                )

                OutlinedTextField(
                    value = state.minFeeInput,
                    onValueChange = onMinFeeChange,
                    label = { Text(stringResource(R.string.catalog_variant_min_fee_label)) },
                    singleLine = true,
                    enabled = !state.isSubmitting,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("catalog_variant_min_fee_input")
                )

                OutlinedTextField(
                    value = state.cutoffTimeInput,
                    onValueChange = onCutoffTimeChange,
                    label = { Text(stringResource(R.string.catalog_variant_cutoff_label)) },
                    placeholder = { Text("14:00") },
                    singleLine = true,
                    enabled = !state.isSubmitting,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("catalog_variant_cutoff_input")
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
                    .testTag("catalog_variant_submit_button")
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

internal fun weightRoundingLabel(mode: WeightRoundingMode): String {
    return when (mode) {
        WeightRoundingMode.NONE -> "Tanpa Pembulatan"
        WeightRoundingMode.UP -> "Bulatkan Naik"
        WeightRoundingMode.DOWN -> "Bulatkan Turun"
        WeightRoundingMode.NEAREST -> "Terdekat"
    }
}
