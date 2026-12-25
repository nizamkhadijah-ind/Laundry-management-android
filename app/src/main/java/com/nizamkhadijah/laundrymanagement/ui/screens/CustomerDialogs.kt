package com.nizamkhadijah.laundrymanagement.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Check
import androidx.compose.material.icons.outlined.WarningAmber
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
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
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.nizamkhadijah.laundrymanagement.R
import com.nizamkhadijah.laundrymanagement.domain.customer.FinishingPreferenceOption
import com.nizamkhadijah.laundrymanagement.domain.customer.FragrancePreferenceOption
import com.nizamkhadijah.laundrymanagement.domain.customer.WashHandlingPreferenceOption
import com.nizamkhadijah.laundrymanagement.domain.model.CustomerAssignableStaff
import com.nizamkhadijah.laundrymanagement.domain.model.CustomerDuplicateCandidate
import com.nizamkhadijah.laundrymanagement.domain.model.CustomerFollowUpType
import com.nizamkhadijah.laundrymanagement.domain.model.CustomerNoteType
import com.nizamkhadijah.laundrymanagement.domain.model.CustomerStatus
import com.nizamkhadijah.laundrymanagement.domain.model.DuplicateMatchReason
import com.nizamkhadijah.laundrymanagement.ui.theme.LaundryTheme
import com.nizamkhadijah.laundrymanagement.ui.viewmodel.CreditLimitDialogState
import com.nizamkhadijah.laundrymanagement.ui.viewmodel.CreditLimitMode
import com.nizamkhadijah.laundrymanagement.ui.viewmodel.CustomerFollowUpFormState
import com.nizamkhadijah.laundrymanagement.ui.viewmodel.CustomerFormDialogState
import com.nizamkhadijah.laundrymanagement.ui.viewmodel.CustomerNoteDeleteConfirmState
import com.nizamkhadijah.laundrymanagement.ui.viewmodel.CustomerNoteFormState
import com.nizamkhadijah.laundrymanagement.ui.viewmodel.CustomerPreferenceFormState
import com.nizamkhadijah.laundrymanagement.ui.viewmodel.CustomerStatusConfirmState
import com.nizamkhadijah.laundrymanagement.ui.viewmodel.FollowUpDuePreset

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun CustomerFormDialog(
    state: CustomerFormDialogState,
    onNameChange: (String) -> Unit,
    onPhoneChange: (String) -> Unit,
    onAddressChange: (String) -> Unit,
    onNotesChange: (String) -> Unit,
    onCreditModeChange: (CreditLimitMode) -> Unit,
    onCreditAmountChange: (String) -> Unit,
    onCreditReasonChange: (String) -> Unit,
    onOpenDuplicate: (String) -> Unit,
    onSubmit: () -> Unit,
    onDismiss: () -> Unit
) {
    if (!state.isVisible) return

    val isCreate = state.editingCustomerId == null
    AlertDialog(
        onDismissRequest = onDismiss,
        modifier = Modifier.testTag("customer_form_dialog"),
        title = {
            Text(
                text = stringResource(
                    if (isCreate) R.string.customer_form_create_title else R.string.customer_form_edit_title
                ),
                style = MaterialTheme.typography.titleLarge
            )
        },
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(max = 460.dp)
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                if (isCreate) {
                    Text(
                        text = stringResource(R.string.customer_form_number_hint),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }

                OutlinedTextField(
                    value = state.name,
                    onValueChange = onNameChange,
                    label = { Text(stringResource(R.string.customer_form_name_label)) },
                    placeholder = { Text(stringResource(R.string.customer_form_name_placeholder)) },
                    singleLine = true,
                    enabled = !state.isSubmitting,
                    keyboardOptions = KeyboardOptions(
                        capitalization = KeyboardCapitalization.Words,
                        imeAction = ImeAction.Next
                    ),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("customer_form_name_input")
                )

                OutlinedTextField(
                    value = state.phone,
                    onValueChange = onPhoneChange,
                    label = { Text(stringResource(R.string.customer_form_phone_label)) },
                    placeholder = { Text(stringResource(R.string.customer_form_phone_placeholder)) },
                    singleLine = true,
                    enabled = !state.isSubmitting,
                    keyboardOptions = KeyboardOptions(
                        keyboardType = KeyboardType.Phone,
                        imeAction = ImeAction.Next
                    ),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("customer_form_phone_input")
                )

                if (state.duplicateWarnings.isNotEmpty()) {
                    AdvisoryDuplicateWarningBox(
                        candidates = state.duplicateWarnings,
                        onOpenDuplicate = onOpenDuplicate
                    )
                }

                OutlinedTextField(
                    value = state.address,
                    onValueChange = onAddressChange,
                    label = { Text(stringResource(R.string.customer_form_address_label)) },
                    placeholder = { Text(stringResource(R.string.customer_form_address_placeholder)) },
                    maxLines = 2,
                    enabled = !state.isSubmitting,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("customer_form_address_input")
                )

                OutlinedTextField(
                    value = state.notes,
                    onValueChange = onNotesChange,
                    label = { Text(stringResource(R.string.customer_form_notes_label)) },
                    placeholder = { Text(stringResource(R.string.customer_form_notes_placeholder)) },
                    maxLines = 3,
                    enabled = !state.isSubmitting,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("customer_form_notes_input")
                )

                if (isCreate && state.canSetInitialCreditLimit) {
                    Text(
                        text = stringResource(R.string.customer_form_credit_section),
                        style = MaterialTheme.typography.titleSmall,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        FilterChip(
                            selected = state.creditLimitMode == CreditLimitMode.NO_FACILITY,
                            onClick = { onCreditModeChange(CreditLimitMode.NO_FACILITY) },
                            label = { Text(stringResource(R.string.credit_limit_mode_none)) },
                            enabled = !state.isSubmitting,
                            modifier = Modifier.minimumInteractiveComponentSize()
                        )
                        FilterChip(
                            selected = state.creditLimitMode == CreditLimitMode.UNLIMITED,
                            onClick = { onCreditModeChange(CreditLimitMode.UNLIMITED) },
                            label = { Text(stringResource(R.string.credit_limit_mode_unlimited)) },
                            enabled = !state.isSubmitting,
                            modifier = Modifier.minimumInteractiveComponentSize()
                        )
                        FilterChip(
                            selected = state.creditLimitMode == CreditLimitMode.CUSTOM_LIMIT,
                            onClick = { onCreditModeChange(CreditLimitMode.CUSTOM_LIMIT) },
                            label = { Text(stringResource(R.string.credit_limit_mode_custom)) },
                            enabled = !state.isSubmitting,
                            modifier = Modifier.minimumInteractiveComponentSize()
                        )
                    }

                    if (state.creditLimitMode == CreditLimitMode.CUSTOM_LIMIT) {
                        OutlinedTextField(
                            value = state.creditLimitCustomInput,
                            onValueChange = onCreditAmountChange,
                            label = { Text(stringResource(R.string.credit_limit_amount_label)) },
                            singleLine = true,
                            enabled = !state.isSubmitting,
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                            modifier = Modifier.fillMaxWidth()
                        )
                    }

                    if (state.creditLimitMode != CreditLimitMode.NO_FACILITY) {
                        OutlinedTextField(
                            value = state.creditLimitReason,
                            onValueChange = onCreditReasonChange,
                            label = { Text(stringResource(R.string.customer_form_credit_reason_label)) },
                            placeholder = { Text(stringResource(R.string.customer_form_credit_reason_placeholder)) },
                            singleLine = true,
                            enabled = !state.isSubmitting,
                            modifier = Modifier.fillMaxWidth()
                        )
                    }
                }

                if (!state.formError.isNullOrBlank()) {
                    DialogErrorBanner(message = state.formError)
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
                    .testTag("customer_form_submit_button")
            ) {
                if (state.isSubmitting) {
                    CircularProgressIndicator(
                        modifier = Modifier.size(16.dp),
                        strokeWidth = 2.dp,
                        color = MaterialTheme.colorScheme.onPrimary
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(stringResource(R.string.customer_form_saving))
                } else {
                    Text(stringResource(R.string.customer_form_save))
                }
            }
        },
        dismissButton = {
            TextButton(
                onClick = onDismiss,
                enabled = !state.isSubmitting,
                modifier = Modifier
                    .heightIn(min = 48.dp)
                    .minimumInteractiveComponentSize()
                    .testTag("customer_form_cancel_button")
            ) {
                Text(stringResource(R.string.customer_form_cancel))
            }
        }
    )
}

@Composable
internal fun AdvisoryDuplicateWarningBox(
    candidates: List<CustomerDuplicateCandidate>,
    onOpenDuplicate: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    val semantic = LaundryTheme.colors
    Card(
        modifier = modifier
            .fillMaxWidth()
            .testTag("customer_form_duplicate_warning"),
        shape = LaundryTheme.shapes.button,
        colors = CardDefaults.cardColors(containerColor = semantic.warningContainer),
        border = BorderStroke(1.dp, semantic.warning.copy(alpha = 0.45f))
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Icon(
                    imageVector = Icons.Outlined.WarningAmber,
                    contentDescription = stringResource(R.string.cd_state_icon),
                    tint = semantic.onWarningContainer,
                    modifier = Modifier.size(18.dp)
                )
                Text(
                    text = stringResource(R.string.customer_duplicate_warning_title),
                    style = MaterialTheme.typography.labelLarge,
                    color = semantic.onWarningContainer
                )
            }
            Text(
                text = stringResource(R.string.customer_duplicate_warning_desc),
                style = MaterialTheme.typography.bodySmall,
                color = semantic.onWarningContainer
            )
            candidates.take(3).forEach { candidate ->
                val reasonLabel = when (candidate.matchReason) {
                    DuplicateMatchReason.BOTH -> stringResource(R.string.customer_duplicate_reason_both)
                    DuplicateMatchReason.SAME_NAME -> stringResource(R.string.customer_duplicate_reason_name)
                    DuplicateMatchReason.SAME_PHONE -> stringResource(R.string.customer_duplicate_reason_phone)
                }
                Surface(
                    color = MaterialTheme.colorScheme.surface,
                    shape = LaundryTheme.shapes.button,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 10.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Column(
                            modifier = Modifier.weight(1f),
                            verticalArrangement = Arrangement.spacedBy(2.dp)
                        ) {
                            Text(
                                text = "${candidate.customer.name} (${candidate.customer.customerNumber})",
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                            Text(
                                text = "${candidate.customer.phone ?: "-"} • $reasonLabel",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        TextButton(
                            onClick = { onOpenDuplicate(candidate.customer.id) },
                            modifier = Modifier
                                .minimumInteractiveComponentSize()
                                .testTag("customer_duplicate_open_${candidate.customer.id}")
                        ) {
                            Text(stringResource(R.string.customer_duplicate_open))
                        }
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun CreditLimitEditDialog(
    state: CreditLimitDialogState,
    onModeChange: (CreditLimitMode) -> Unit,
    onAmountChange: (String) -> Unit,
    onReasonChange: (String) -> Unit,
    onSubmit: () -> Unit,
    onDismiss: () -> Unit
) {
    if (!state.isVisible) return

    AlertDialog(
        onDismissRequest = onDismiss,
        modifier = Modifier.testTag("credit_limit_dialog"),
        title = {
            Text(
                text = stringResource(R.string.credit_limit_dialog_title),
                style = MaterialTheme.typography.titleLarge
            )
        },
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Text(
                    text = state.customerName,
                    style = MaterialTheme.typography.titleSmall,
                    color = MaterialTheme.colorScheme.onSurface
                )

                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    FilterChip(
                        selected = state.mode == CreditLimitMode.NO_FACILITY,
                        onClick = { onModeChange(CreditLimitMode.NO_FACILITY) },
                        label = { Text(stringResource(R.string.credit_limit_mode_none)) },
                        enabled = !state.isSubmitting,
                        modifier = Modifier
                            .minimumInteractiveComponentSize()
                            .testTag("credit_limit_mode_none")
                    )
                    FilterChip(
                        selected = state.mode == CreditLimitMode.UNLIMITED,
                        onClick = { onModeChange(CreditLimitMode.UNLIMITED) },
                        label = { Text(stringResource(R.string.credit_limit_mode_unlimited)) },
                        enabled = !state.isSubmitting,
                        modifier = Modifier
                            .minimumInteractiveComponentSize()
                            .testTag("credit_limit_mode_unlimited")
                    )
                    FilterChip(
                        selected = state.mode == CreditLimitMode.CUSTOM_LIMIT,
                        onClick = { onModeChange(CreditLimitMode.CUSTOM_LIMIT) },
                        label = { Text(stringResource(R.string.credit_limit_mode_custom)) },
                        enabled = !state.isSubmitting,
                        modifier = Modifier
                            .minimumInteractiveComponentSize()
                            .testTag("credit_limit_mode_custom")
                    )
                }

                if (state.mode == CreditLimitMode.CUSTOM_LIMIT) {
                    OutlinedTextField(
                        value = state.customAmountInput,
                        onValueChange = onAmountChange,
                        label = { Text(stringResource(R.string.credit_limit_amount_label)) },
                        singleLine = true,
                        enabled = !state.isSubmitting,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("credit_limit_amount_input")
                    )
                }

                OutlinedTextField(
                    value = state.reason,
                    onValueChange = onReasonChange,
                    label = { Text(stringResource(R.string.credit_limit_reason_label)) },
                    placeholder = { Text(stringResource(R.string.credit_limit_reason_placeholder)) },
                    maxLines = 2,
                    enabled = !state.isSubmitting,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("credit_limit_reason_input")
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
                    .testTag("credit_limit_submit_button")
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

@Composable
internal fun CustomerStatusConfirmDialog(
    state: CustomerStatusConfirmState,
    onConfirm: () -> Unit,
    onDismiss: () -> Unit
) {
    if (!state.isVisible) return

    val isArchive = state.targetStatus == CustomerStatus.ARCHIVED
    AlertDialog(
        onDismissRequest = onDismiss,
        modifier = Modifier.testTag("customer_status_confirm_dialog"),
        title = {
            Text(
                text = stringResource(
                    if (isArchive) R.string.customer_detail_archive_confirm_title
                    else R.string.customer_detail_reactivate_confirm_title
                )
            )
        },
        text = {
            Text(
                text = stringResource(
                    if (isArchive) R.string.customer_detail_archive_confirm_desc
                    else R.string.customer_detail_reactivate_confirm_desc,
                    state.customerName
                )
            )
        },
        confirmButton = {
            Button(
                onClick = onConfirm,
                enabled = !state.isSubmitting,
                modifier = Modifier
                    .heightIn(min = 48.dp)
                    .minimumInteractiveComponentSize()
                    .testTag("customer_status_confirm_button")
            ) {
                Text(
                    text = stringResource(
                        if (isArchive) R.string.customer_detail_archive
                        else R.string.customer_detail_reactivate
                    )
                )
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

@Composable
internal fun CustomerNoteDeleteConfirmDialog(
    state: CustomerNoteDeleteConfirmState,
    onConfirm: () -> Unit,
    onDismiss: () -> Unit
) {
    if (!state.isVisible || state.note == null) return

    AlertDialog(
        onDismissRequest = { if (!state.isSubmitting) onDismiss() },
        modifier = Modifier.testTag("customer_note_delete_confirm_dialog"),
        title = {
            Text(text = stringResource(R.string.customer_note_delete_confirm_title))
        },
        text = {
            Text(text = stringResource(R.string.customer_note_delete_confirm_desc))
        },
        confirmButton = {
            Button(
                onClick = onConfirm,
                enabled = !state.isSubmitting,
                colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.error),
                modifier = Modifier
                    .heightIn(min = 48.dp)
                    .minimumInteractiveComponentSize()
                    .testTag("customer_note_delete_confirm_button")
            ) {
                Text(
                    text = stringResource(R.string.customer_note_delete_confirm_action),
                    color = MaterialTheme.colorScheme.onError
                )
            }
        },
        dismissButton = {
            TextButton(
                onClick = onDismiss,
                enabled = !state.isSubmitting,
                modifier = Modifier
                    .heightIn(min = 48.dp)
                    .minimumInteractiveComponentSize()
                    .testTag("customer_note_delete_cancel_button")
            ) {
                Text(stringResource(R.string.customer_form_cancel))
            }
        }
    )
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun CustomerNoteFormDialog(
    state: CustomerNoteFormState,
    onTypeChange: (CustomerNoteType) -> Unit,
    onContentChange: (String) -> Unit,
    onSubmit: () -> Unit,
    onDismiss: () -> Unit
) {
    if (!state.isVisible) return

    AlertDialog(
        onDismissRequest = onDismiss,
        modifier = Modifier.testTag("note_form_dialog"),
        title = {
            Text(
                text = stringResource(
                    if (state.editingNoteId == null) R.string.customer_note_form_add_title
                    else R.string.customer_note_form_edit_title
                )
            )
        },
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    CustomerNoteType.entries.forEach { noteType ->
                        FilterChip(
                            selected = state.noteType == noteType,
                            onClick = { onTypeChange(noteType) },
                            label = { Text(noteTypeLabel(noteType)) },
                            enabled = !state.isSubmitting,
                            modifier = Modifier
                                .minimumInteractiveComponentSize()
                                .testTag("note_type_${noteType.name.lowercase()}")
                        )
                    }
                }

                OutlinedTextField(
                    value = state.content,
                    onValueChange = onContentChange,
                    label = { Text(stringResource(R.string.customer_note_content_label)) },
                    minLines = 3,
                    maxLines = 5,
                    enabled = !state.isSubmitting,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("note_form_content_input")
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
                    .testTag("note_form_submit_button")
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
internal fun CustomerPreferenceFormDialog(
    state: CustomerPreferenceFormState,
    onSelectAroma: (FragrancePreferenceOption) -> Unit,
    onToggleWashHandling: (WashHandlingPreferenceOption) -> Unit,
    onSelectFinishing: (FinishingPreferenceOption) -> Unit,
    onSpecialNotesChange: (String) -> Unit,
    onSubmit: () -> Unit,
    onDismiss: () -> Unit
) {
    if (!state.isVisible) return

    AlertDialog(
        onDismissRequest = { if (!state.isSubmitting) onDismiss() },
        modifier = Modifier.testTag("preference_form_dialog"),
        title = { Text(stringResource(R.string.customer_pref_form_title)) },
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(max = 480.dp)
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text(
                        text = stringResource(R.string.customer_pref_group_aroma),
                        style = MaterialTheme.typography.titleSmall,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        FragrancePreferenceOption.entries.forEach { option ->
                            FilterChip(
                                selected = state.aroma == option,
                                onClick = { onSelectAroma(option) },
                                label = { Text(option.labelId) },
                                enabled = !state.isSubmitting,
                                modifier = Modifier
                                    .minimumInteractiveComponentSize()
                                    .testTag("pref_aroma_${option.name.lowercase()}")
                            )
                        }
                    }
                }

                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text(
                        text = stringResource(R.string.customer_pref_group_wash),
                        style = MaterialTheme.typography.titleSmall,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    Text(
                        text = stringResource(R.string.customer_pref_group_wash_hint),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        WashHandlingPreferenceOption.entries.forEach { option ->
                            val isSelected = option in state.washHandlings
                            FilterChip(
                                selected = isSelected,
                                onClick = { onToggleWashHandling(option) },
                                leadingIcon = if (isSelected) {
                                    {
                                        Icon(
                                            imageVector = Icons.Outlined.Check,
                                            contentDescription = null,
                                            modifier = Modifier.size(16.dp)
                                        )
                                    }
                                } else {
                                    null
                                },
                                label = { Text(option.labelId) },
                                enabled = !state.isSubmitting,
                                modifier = Modifier
                                    .minimumInteractiveComponentSize()
                                    .testTag("pref_wash_${option.name.lowercase()}")
                            )
                        }
                    }
                }

                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text(
                        text = stringResource(R.string.customer_pref_group_finishing),
                        style = MaterialTheme.typography.titleSmall,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        FinishingPreferenceOption.entries.forEach { option ->
                            FilterChip(
                                selected = state.finishing == option,
                                onClick = { onSelectFinishing(option) },
                                label = { Text(option.labelId) },
                                enabled = !state.isSubmitting,
                                modifier = Modifier
                                    .minimumInteractiveComponentSize()
                                    .testTag("pref_finishing_${option.name.lowercase()}")
                            )
                        }
                    }
                }

                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text(
                        text = stringResource(R.string.customer_pref_group_notes),
                        style = MaterialTheme.typography.titleSmall,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    OutlinedTextField(
                        value = state.specialNotes,
                        onValueChange = onSpecialNotesChange,
                        label = { Text(stringResource(R.string.customer_pref_notes_label)) },
                        placeholder = { Text(stringResource(R.string.customer_pref_notes_placeholder)) },
                        minLines = 2,
                        maxLines = 4,
                        enabled = !state.isSubmitting,
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("preference_form_notes_input")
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
                    .testTag("preference_form_submit_button")
            ) {
                if (state.isSubmitting) {
                    CircularProgressIndicator(
                        modifier = Modifier.size(16.dp),
                        strokeWidth = 2.dp,
                        color = MaterialTheme.colorScheme.onPrimary
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(stringResource(R.string.customer_form_saving))
                } else {
                    Text(stringResource(R.string.customer_form_save))
                }
            }
        },
        dismissButton = {
            TextButton(
                onClick = onDismiss,
                enabled = !state.isSubmitting,
                modifier = Modifier
                    .heightIn(min = 48.dp)
                    .minimumInteractiveComponentSize()
                    .testTag("preference_form_cancel_button")
            ) {
                Text(stringResource(R.string.customer_form_cancel))
            }
        }
    )
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun CustomerFollowUpFormDialog(
    state: CustomerFollowUpFormState,
    assignableStaff: List<CustomerAssignableStaff>,
    onTypeChange: (CustomerFollowUpType) -> Unit,
    onDescriptionChange: (String) -> Unit,
    onDuePresetChange: (FollowUpDuePreset) -> Unit,
    onAssigneeChange: (String?) -> Unit,
    onSubmit: () -> Unit,
    onDismiss: () -> Unit
) {
    if (!state.isVisible) return

    AlertDialog(
        onDismissRequest = onDismiss,
        modifier = Modifier.testTag("followup_form_dialog"),
        title = { Text(stringResource(R.string.customer_followup_form_title)) },
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(max = 460.dp)
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    CustomerFollowUpType.entries.forEach { followUpType ->
                        FilterChip(
                            selected = state.followUpType == followUpType,
                            onClick = { onTypeChange(followUpType) },
                            label = { Text(followUpTypeLabel(followUpType)) },
                            enabled = !state.isSubmitting,
                            modifier = Modifier
                                .minimumInteractiveComponentSize()
                                .testTag("followup_type_${followUpType.name.lowercase()}")
                        )
                    }
                }

                OutlinedTextField(
                    value = state.description,
                    onValueChange = onDescriptionChange,
                    label = { Text(stringResource(R.string.customer_followup_desc_label)) },
                    minLines = 2,
                    maxLines = 4,
                    enabled = !state.isSubmitting,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("followup_form_desc_input")
                )

                Text(
                    text = stringResource(R.string.customer_followup_due_label),
                    style = MaterialTheme.typography.labelLarge
                )
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    FollowUpDuePreset.entries.forEach { preset ->
                        FilterChip(
                            selected = state.duePreset == preset,
                            onClick = { onDuePresetChange(preset) },
                            label = { Text(duePresetLabel(preset)) },
                            enabled = !state.isSubmitting,
                            modifier = Modifier.minimumInteractiveComponentSize()
                        )
                    }
                }

                if (assignableStaff.isNotEmpty()) {
                    Text(
                        text = stringResource(R.string.customer_followup_assignee_label),
                        style = MaterialTheme.typography.labelLarge
                    )
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        FilterChip(
                            selected = state.assignedUserId == null,
                            onClick = { onAssigneeChange(null) },
                            label = { Text(stringResource(R.string.customer_followup_assignee_none)) },
                            enabled = !state.isSubmitting,
                            modifier = Modifier.minimumInteractiveComponentSize()
                        )
                        assignableStaff.forEach { staff ->
                            FilterChip(
                                selected = state.assignedUserId == staff.userId,
                                onClick = { onAssigneeChange(staff.userId) },
                                label = { Text(staff.displayName) },
                                enabled = !state.isSubmitting,
                                modifier = Modifier.minimumInteractiveComponentSize()
                            )
                        }
                    }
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
                    .testTag("followup_form_submit_button")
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

@Composable
internal fun DialogErrorBanner(
    message: String,
    modifier: Modifier = Modifier
) {
    Surface(
        color = LaundryTheme.colors.errorContainer,
        shape = LaundryTheme.shapes.button,
        modifier = modifier.fillMaxWidth()
    ) {
        Text(
            text = message,
            style = MaterialTheme.typography.bodySmall,
            color = LaundryTheme.colors.onErrorContainer,
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp)
        )
    }
}

@Composable
internal fun noteTypeLabel(type: CustomerNoteType): String {
    return when (type) {
        CustomerNoteType.GENERAL -> stringResource(R.string.customer_note_type_general)
        CustomerNoteType.SERVICE -> stringResource(R.string.customer_note_type_service)
        CustomerNoteType.COMPLAINT -> stringResource(R.string.customer_note_type_complaint)
        CustomerNoteType.OTHER -> stringResource(R.string.customer_note_type_other)
    }
}

@Composable
internal fun followUpTypeLabel(type: CustomerFollowUpType): String {
    return when (type) {
        CustomerFollowUpType.SERVICE -> stringResource(R.string.customer_followup_type_service)
        CustomerFollowUpType.COMPLAINT -> stringResource(R.string.customer_followup_type_complaint)
        CustomerFollowUpType.PAYMENT -> stringResource(R.string.customer_followup_type_payment)
        CustomerFollowUpType.DELIVERY -> stringResource(R.string.customer_followup_type_delivery)
        CustomerFollowUpType.OTHER -> stringResource(R.string.customer_followup_type_other)
    }
}

@Composable
internal fun duePresetLabel(preset: FollowUpDuePreset): String {
    return when (preset) {
        FollowUpDuePreset.NONE -> stringResource(R.string.customer_followup_due_none)
        FollowUpDuePreset.TODAY_4H -> stringResource(R.string.customer_followup_due_today)
        FollowUpDuePreset.TOMORROW -> stringResource(R.string.customer_followup_due_tomorrow)
        FollowUpDuePreset.NEXT_WEEK -> stringResource(R.string.customer_followup_due_week)
    }
}
