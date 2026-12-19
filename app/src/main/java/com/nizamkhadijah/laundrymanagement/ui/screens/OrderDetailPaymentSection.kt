package com.nizamkhadijah.laundrymanagement.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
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
import androidx.compose.material.icons.outlined.CheckCircle
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.ErrorOutline
import androidx.compose.material.icons.outlined.Payments
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Surface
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
import com.nizamkhadijah.laundrymanagement.domain.order.OrderDetail
import com.nizamkhadijah.laundrymanagement.domain.order.OrderStatus
import com.nizamkhadijah.laundrymanagement.domain.order.PaymentStatus
import com.nizamkhadijah.laundrymanagement.ui.components.ErrorStateCard
import com.nizamkhadijah.laundrymanagement.ui.components.LoadingStateCard
import com.nizamkhadijah.laundrymanagement.ui.components.StatusIndicator
import com.nizamkhadijah.laundrymanagement.ui.components.StatusTone
import com.nizamkhadijah.laundrymanagement.ui.navigation.OrderCreationUiActions
import com.nizamkhadijah.laundrymanagement.ui.theme.LaundryTheme
import com.nizamkhadijah.laundrymanagement.ui.util.M2Formatting
import com.nizamkhadijah.laundrymanagement.ui.viewmodel.OrderCreationUiState
import com.nizamkhadijah.laundrymanagement.ui.viewmodel.ReceiveCashPaymentDialogState

@Composable
internal fun OrderPaymentSummaryCard(
    detail: OrderDetail,
    uiState: OrderCreationUiState,
    actions: OrderCreationUiActions
) {
    val semantic = LaundryTheme.colors
    DetailSectionCard(
        title = stringResource(R.string.order_detail_payment_section_title),
        icon = Icons.Outlined.Payments,
        modifier = Modifier.testTag("order_detail_payment_summary_card")
    ) {
        uiState.paymentActionSuccessMessage?.let { msg ->
            PaymentFeedbackBanner(
                message = msg,
                isError = false,
                onDismiss = actions.onDismissPaymentFeedback,
                modifier = Modifier.testTag("order_detail_payment_success_banner")
            )
        }

        uiState.paymentActionError?.let { msg ->
            PaymentFeedbackBanner(
                message = msg,
                isError = true,
                onDismiss = actions.onDismissPaymentFeedback,
                modifier = Modifier.testTag("order_detail_payment_error_banner")
            )
        }

        when {
            uiState.isPaymentSummaryLoading && uiState.orderPaymentSummary == null -> {
                LoadingStateCard(
                    message = stringResource(R.string.order_detail_payment_loading),
                    modifier = Modifier.testTag("order_detail_payment_summary_loading")
                )
            }
            uiState.isPaymentPermissionDenied -> {
                Text(
                    text = stringResource(R.string.order_detail_payment_permission_note),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.testTag("order_detail_payment_permission_note")
                )
            }
            uiState.paymentSummaryLoadError != null && uiState.orderPaymentSummary == null -> {
                ErrorStateCard(
                    title = stringResource(R.string.order_detail_payment_error_title),
                    description = uiState.paymentSummaryLoadError,
                    retryLabel = stringResource(R.string.state_error_retry),
                    onRetry = actions.onRetryOrderPaymentSummary,
                    modifier = Modifier.testTag("order_detail_payment_summary_error")
                )
            }
            uiState.orderPaymentSummary != null -> {
                val summary = uiState.orderPaymentSummary
                SummaryAmountRow(
                    label = stringResource(R.string.order_detail_payment_grand_total_label),
                    value = M2Formatting.formatRupiah(summary.grandTotal)
                )
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = stringResource(R.string.order_detail_payment_net_paid_label),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Text(
                        text = M2Formatting.formatRupiah(summary.netPaidAmount),
                        style = MaterialTheme.typography.bodyMedium,
                        fontWeight = FontWeight.Medium,
                        color = MaterialTheme.colorScheme.onSurface,
                        modifier = Modifier.testTag("order_detail_payment_net_paid")
                    )
                }
                if (summary.activeReservedAmount > 0L &&
                    summary.activeReservedAmount != summary.netPaidAmount
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = stringResource(R.string.order_detail_payment_reserved_label),
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Text(
                            text = M2Formatting.formatRupiah(summary.activeReservedAmount),
                            style = MaterialTheme.typography.bodyMedium,
                            fontWeight = FontWeight.Medium,
                            color = MaterialTheme.colorScheme.onSurface,
                            modifier = Modifier.testTag("order_detail_payment_reserved")
                        )
                    }
                }
                if (summary.paidRefundsAmount > 0L) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = stringResource(R.string.order_detail_payment_refunded_label),
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Text(
                            text = M2Formatting.formatRupiah(summary.paidRefundsAmount),
                            style = MaterialTheme.typography.bodyMedium,
                            fontWeight = FontWeight.Medium,
                            color = semantic.warning,
                            modifier = Modifier.testTag("order_detail_payment_refunded")
                        )
                    }
                }
                HorizontalDivider(color = semantic.divider)
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = stringResource(R.string.order_detail_payment_outstanding_label),
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    Text(
                        text = M2Formatting.formatRupiah(summary.outstandingAmount),
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold,
                        color = if (summary.outstandingAmount > 0L) {
                            MaterialTheme.colorScheme.primary
                        } else {
                            semantic.success
                        },
                        modifier = Modifier.testTag("order_detail_payment_outstanding")
                    )
                }

                when {
                    detail.orderStatus == OrderStatus.CANCELLED ||
                        summary.orderStatus == OrderStatus.CANCELLED -> {
                        Text(
                            text = stringResource(R.string.order_detail_payment_cancelled_badge),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.error
                        )
                    }
                    detail.paymentStatus == PaymentStatus.PAID ||
                        summary.paymentStatus == PaymentStatus.PAID ||
                        summary.outstandingAmount <= 0L -> {
                        Text(
                            text = stringResource(R.string.order_detail_payment_paid_badge),
                            style = MaterialTheme.typography.bodySmall,
                            fontWeight = FontWeight.Medium,
                            color = semantic.success
                        )
                    }
                }

                if (uiState.canShowReceivePaymentButton) {
                    Button(
                        onClick = actions.onOpenReceiveCashPaymentDialog,
                        enabled = !uiState.isSubmittingPayment,
                        shape = LaundryTheme.shapes.button,
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 48.dp)
                            .minimumInteractiveComponentSize()
                            .testTag("order_detail_receive_payment_button")
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.Payments,
                            contentDescription = null,
                            modifier = Modifier.size(18.dp)
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(stringResource(R.string.order_detail_payment_receive_cta))
                    }
                }
            }
        }
    }
}

@Composable
internal fun ReceiveCashPaymentDialog(
    dialog: ReceiveCashPaymentDialogState,
    isSubmitting: Boolean,
    actions: OrderCreationUiActions
) {
    val semantic = LaundryTheme.colors
    AlertDialog(
        onDismissRequest = { if (!isSubmitting) actions.onDismissReceiveCashPaymentDialog() },
        modifier = Modifier.testTag("receive_payment_dialog"),
        title = {
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text(
                    text = stringResource(R.string.receive_payment_dialog_title),
                    style = MaterialTheme.typography.titleLarge
                )
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Text(
                        text = dialog.orderNumber,
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.primary
                    )
                    StatusIndicator(
                        label = stringResource(R.string.receive_payment_cash_only_badge),
                        tone = StatusTone.INFO,
                        modifier = Modifier.testTag("receive_payment_cash_only_badge")
                    )
                }
            }
        },
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Surface(
                    modifier = Modifier.fillMaxWidth(),
                    shape = LaundryTheme.shapes.card,
                    color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f),
                    border = BorderStroke(1.dp, semantic.divider)
                ) {
                    Column(
                        modifier = Modifier.padding(10.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        Text(
                            text = stringResource(
                                R.string.receive_payment_outstanding_info,
                                M2Formatting.formatRupiah(dialog.outstandingAmount)
                            ),
                            style = MaterialTheme.typography.bodyMedium,
                            fontWeight = FontWeight.SemiBold,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        Text(
                            text = stringResource(R.string.receive_payment_cash_only_notice),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }

                when {
                    dialog.isOptionsLoading -> {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            CircularProgressIndicator(modifier = Modifier.size(20.dp), strokeWidth = 2.dp)
                            Text(
                                text = stringResource(R.string.receive_payment_options_loading),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                    dialog.optionsErrorMessage != null -> {
                        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            Text(
                                text = dialog.optionsErrorMessage,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.error,
                                modifier = Modifier.testTag("receive_payment_options_error")
                            )
                            OutlinedButton(
                                onClick = actions.onRetryLoadCashPaymentOptions,
                                enabled = !isSubmitting,
                                modifier = Modifier
                                    .heightIn(min = 48.dp)
                                    .testTag("receive_payment_retry_options_button")
                            ) {
                                Text(stringResource(R.string.receive_payment_retry_options))
                            }
                        }
                    }
                    else -> {
                        Text(
                            text = stringResource(R.string.receive_payment_method_label),
                            style = MaterialTheme.typography.labelLarge,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        dialog.cashMethods.forEach { method ->
                            SelectableOptionRow(
                                label = method.methodName,
                                selected = method.id == dialog.selectedMethodId,
                                enabled = !isSubmitting,
                                onClick = { actions.onSelectPaymentMethod(method.id) },
                                modifier = Modifier.testTag("receive_payment_method_${method.id}")
                            )
                        }

                        Text(
                            text = stringResource(R.string.receive_payment_account_label),
                            style = MaterialTheme.typography.labelLarge,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        dialog.compatibleAccounts.forEach { account ->
                            SelectableOptionRow(
                                label = account.accountName,
                                selected = account.id == dialog.selectedAccountId,
                                enabled = !isSubmitting,
                                onClick = { actions.onSelectPaymentAccount(account.id) },
                                modifier = Modifier.testTag("receive_payment_account_${account.id}")
                            )
                        }

                        OutlinedTextField(
                            value = dialog.receivedAmountInput,
                            onValueChange = actions.onUpdatePaymentReceivedAmount,
                            enabled = !isSubmitting,
                            singleLine = true,
                            label = { Text(stringResource(R.string.receive_payment_amount_label)) },
                            placeholder = { Text(stringResource(R.string.receive_payment_amount_placeholder)) },
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("receive_payment_amount_input")
                        )

                        OutlinedTextField(
                            value = dialog.changeAmountInput,
                            onValueChange = actions.onUpdatePaymentChangeAmount,
                            enabled = !isSubmitting,
                            singleLine = true,
                            label = { Text(stringResource(R.string.receive_payment_change_label)) },
                            placeholder = { Text(stringResource(R.string.receive_payment_change_placeholder)) },
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("receive_payment_change_input")
                        )

                        dialog.computedNetAllocatedAmount?.let { netAllocated ->
                            val change = dialog.parsedChangeAmount ?: 0L
                            val remainingAfter = (dialog.outstandingAmount - netAllocated).coerceAtLeast(0L)
                            Surface(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .testTag("receive_payment_net_preview"),
                                shape = LaundryTheme.shapes.card,
                                color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.25f),
                                border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.35f))
                            ) {
                                Column(
                                    modifier = Modifier.padding(10.dp),
                                    verticalArrangement = Arrangement.spacedBy(4.dp)
                                ) {
                                    Text(
                                        text = stringResource(R.string.receive_payment_preview_title),
                                        style = MaterialTheme.typography.labelLarge,
                                        color = MaterialTheme.colorScheme.onSurface
                                    )
                                    SummaryAmountRow(
                                        label = stringResource(R.string.receive_payment_preview_net_allocated),
                                        value = M2Formatting.formatRupiah(netAllocated)
                                    )
                                    if (change > 0L) {
                                        SummaryAmountRow(
                                            label = stringResource(R.string.receive_payment_preview_change),
                                            value = M2Formatting.formatRupiah(change)
                                        )
                                    }
                                    if (netAllocated <= dialog.outstandingAmount) {
                                        SummaryAmountRow(
                                            label = stringResource(R.string.receive_payment_preview_remaining),
                                            value = M2Formatting.formatRupiah(remainingAfter)
                                        )
                                    }
                                }
                            }
                        }

                        OutlinedTextField(
                            value = dialog.notesInput,
                            onValueChange = actions.onUpdatePaymentNotes,
                            enabled = !isSubmitting,
                            minLines = 2,
                            maxLines = 3,
                            label = { Text(stringResource(R.string.receive_payment_notes_label)) },
                            placeholder = { Text(stringResource(R.string.receive_payment_notes_placeholder)) },
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("receive_payment_notes_input")
                        )
                    }
                }

                val activeError = dialog.submitErrorMessage ?: dialog.validationErrorMessage
                if (!dialog.isOptionsLoading && activeError != null) {
                    Text(
                        text = activeError,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.error,
                        modifier = Modifier.testTag("receive_payment_error_banner")
                    )
                }

                if (dialog.isIdempotencyConflict) {
                    OutlinedButton(
                        onClick = actions.onRegeneratePaymentIdempotencyKey,
                        enabled = !isSubmitting,
                        modifier = Modifier
                            .heightIn(min = 48.dp)
                            .testTag("receive_payment_regen_key_button")
                    ) {
                        Text(stringResource(R.string.receive_payment_regen_key))
                    }
                }
            }
        },
        dismissButton = {
            TextButton(
                onClick = actions.onDismissReceiveCashPaymentDialog,
                enabled = !isSubmitting,
                modifier = Modifier
                    .heightIn(min = 48.dp)
                    .minimumInteractiveComponentSize()
                    .testTag("receive_payment_cancel_button")
            ) {
                Text(stringResource(R.string.receive_payment_cancel_cta))
            }
        },
        confirmButton = {
            Button(
                onClick = actions.onSubmitCashPayment,
                enabled = !isSubmitting && dialog.canSubmit,
                modifier = Modifier
                    .heightIn(min = 48.dp)
                    .minimumInteractiveComponentSize()
                    .testTag("receive_payment_submit_button")
            ) {
                if (isSubmitting) {
                    CircularProgressIndicator(
                        modifier = Modifier.size(16.dp),
                        strokeWidth = 2.dp,
                        color = MaterialTheme.colorScheme.onPrimary
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(stringResource(R.string.receive_payment_submitting))
                } else {
                    Text(stringResource(R.string.receive_payment_submit_cta))
                }
            }
        }
    )
}

@Composable
private fun SelectableOptionRow(
    label: String,
    selected: Boolean,
    enabled: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val semantic = LaundryTheme.colors
    Surface(
        modifier = modifier
            .fillMaxWidth()
            .heightIn(min = 48.dp)
            .clickable(enabled = enabled, onClick = onClick),
        shape = LaundryTheme.shapes.card,
        color = if (selected) {
            MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.25f)
        } else {
            MaterialTheme.colorScheme.surface
        },
        border = BorderStroke(
            width = 1.dp,
            color = if (selected) MaterialTheme.colorScheme.primary else semantic.divider
        )
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 8.dp, vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            RadioButton(
                selected = selected,
                onClick = null,
                enabled = enabled
            )
            Spacer(modifier = Modifier.width(6.dp))
            Text(
                text = label,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurface
            )
        }
    }
}

@Composable
private fun PaymentFeedbackBanner(
    message: String,
    isError: Boolean,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier
) {
    val semantic = LaundryTheme.colors
    val containerColor = if (isError) {
        MaterialTheme.colorScheme.errorContainer.copy(alpha = 0.55f)
    } else {
        semantic.success.copy(alpha = 0.12f)
    }
    val contentColor = if (isError) {
        MaterialTheme.colorScheme.onErrorContainer
    } else {
        semantic.success
    }
    Surface(
        modifier = modifier.fillMaxWidth(),
        shape = LaundryTheme.shapes.card,
        color = containerColor,
        border = BorderStroke(1.dp, contentColor.copy(alpha = 0.35f))
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = 12.dp, top = 6.dp, bottom = 6.dp, end = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Icon(
                imageVector = if (isError) Icons.Outlined.ErrorOutline else Icons.Outlined.CheckCircle,
                contentDescription = null,
                tint = contentColor,
                modifier = Modifier.size(18.dp)
            )
            Text(
                text = message,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurface,
                modifier = Modifier.weight(1f)
            )
            IconButton(
                onClick = onDismiss,
                modifier = Modifier.minimumInteractiveComponentSize()
            ) {
                Icon(
                    imageVector = Icons.Outlined.Close,
                    contentDescription = stringResource(R.string.order_detail_payment_dismiss_feedback),
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(18.dp)
                )
            }
        }
    }
}
