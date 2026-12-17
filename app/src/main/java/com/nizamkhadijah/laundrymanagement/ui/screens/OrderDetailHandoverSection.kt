package com.nizamkhadijah.laundrymanagement.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.CheckCircle
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.ErrorOutline
import androidx.compose.material.icons.outlined.LocalShipping
import androidx.compose.material.icons.outlined.Lock
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material.icons.outlined.WarningAmber
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.nizamkhadijah.laundrymanagement.R
import com.nizamkhadijah.laundrymanagement.domain.model.ServiceUnitCode
import com.nizamkhadijah.laundrymanagement.domain.order.OrderDetail
import com.nizamkhadijah.laundrymanagement.domain.order.OrderStatus
import com.nizamkhadijah.laundrymanagement.domain.order.PaymentStatus
import com.nizamkhadijah.laundrymanagement.domain.production.OrderHandoverModel
import com.nizamkhadijah.laundrymanagement.domain.production.OrderHandoverStatus
import com.nizamkhadijah.laundrymanagement.domain.production.OrderItemHandoverRemaining
import com.nizamkhadijah.laundrymanagement.ui.components.StatusIndicator
import com.nizamkhadijah.laundrymanagement.ui.components.StatusTone
import com.nizamkhadijah.laundrymanagement.ui.navigation.OrderCreationUiActions
import com.nizamkhadijah.laundrymanagement.ui.theme.LaundryTheme
import com.nizamkhadijah.laundrymanagement.ui.util.M2Formatting
import com.nizamkhadijah.laundrymanagement.ui.viewmodel.CancelHandoverDialogState
import com.nizamkhadijah.laundrymanagement.ui.viewmodel.ExecuteHandoverDialogState
import com.nizamkhadijah.laundrymanagement.ui.viewmodel.OrderCreationUiState

@Composable
internal fun OrderHandoverCard(
    detail: OrderDetail,
    uiState: OrderCreationUiState,
    actions: OrderCreationUiActions
) {
    val semantic = LaundryTheme.colors
    val effectiveOrderStatus = uiState.productionOrderStatus ?: detail.orderStatus
    val isReadyForHandoverStatus = effectiveOrderStatus == OrderStatus.READY_FOR_HANDOVER ||
        effectiveOrderStatus == OrderStatus.PARTIALLY_HANDED_OVER
    val hasRemainingItems = uiState.itemRemaining.any { it.remainingQuantity > 0 } ||
        (uiState.itemRemaining.isEmpty() && detail.items.isNotEmpty() && effectiveOrderStatus != OrderStatus.HANDED_OVER)
    val isMutationBusy = uiState.isExecutingHandover || uiState.cancellingHandoverId != null

    val itemMetaById = remember(detail.items) {
        detail.items.associateBy { it.id }
    }

    DetailSectionCard(
        title = stringResource(R.string.order_detail_section_handover),
        icon = Icons.Outlined.LocalShipping,
        modifier = Modifier.testTag("order_detail_handover_card")
    ) {
        when {
            uiState.isHandoverLoading -> {
                HandoverLoadingBlock()
            }
            uiState.isHandoverPermissionDenied -> {
                HandoverPermissionDeniedBlock()
            }
            uiState.handoverLoadError != null -> {
                HandoverLoadErrorBlock(
                    message = uiState.handoverLoadError,
                    onRetry = actions.onRetryOrderHandoverSummary
                )
            }
            else -> {
                Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    uiState.handoverActionError?.let { errorMsg ->
                        HandoverActionErrorBanner(
                            message = errorMsg,
                            canRetry = uiState.lastFailedHandoverAction != null && !isMutationBusy,
                            onRetry = actions.onRetryFailedHandoverAction,
                            onDismiss = actions.onDismissHandoverFeedback
                        )
                    }
                    uiState.handoverActionSuccessMessage?.let { successMsg ->
                        HandoverActionSuccessBanner(
                            message = successMsg,
                            onDismiss = actions.onDismissHandoverFeedback
                        )
                    }

                    StatusIndicator(
                        label = if (uiState.isPartialHandoverEnabled) {
                            stringResource(R.string.order_detail_handover_policy_partial_on)
                        } else {
                            stringResource(R.string.order_detail_handover_policy_partial_off)
                        },
                        tone = if (uiState.isPartialHandoverEnabled) StatusTone.INFO else StatusTone.NEUTRAL,
                        modifier = Modifier.testTag("order_detail_handover_policy_badge")
                    )

                    if (detail.paymentStatus != PaymentStatus.PAID && hasRemainingItems && effectiveOrderStatus != OrderStatus.CANCELLED) {
                        HandoverPaymentWarningBanner(
                            paymentStatus = detail.paymentStatus,
                            modifier = Modifier.testTag("order_detail_handover_payment_warning")
                        )
                    }

                    Text(
                        text = stringResource(R.string.order_detail_handover_remaining_title),
                        style = MaterialTheme.typography.titleSmall,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    if (uiState.itemRemaining.isEmpty()) {
                        Text(
                            text = stringResource(R.string.order_detail_handover_remaining_empty),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    } else {
                        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            uiState.itemRemaining.forEach { rem ->
                                HandoverRemainingItemRow(item = rem)
                            }
                        }
                    }

                    when {
                        effectiveOrderStatus == OrderStatus.HANDED_OVER || !hasRemainingItems -> {
                            Text(
                                text = stringResource(R.string.order_detail_handover_no_remaining_hint),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.testTag("order_detail_handover_completed_hint")
                            )
                        }
                        !isReadyForHandoverStatus -> {
                            Text(
                                text = stringResource(R.string.order_detail_handover_not_ready_hint),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.testTag("order_detail_handover_not_ready_hint")
                            )
                        }
                        uiState.canExecuteHandover -> {
                            Button(
                                onClick = actions.onOpenExecuteHandoverDialog,
                                enabled = !isMutationBusy && !uiState.isConfirmingPacking,
                                shape = LaundryTheme.shapes.button,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .heightIn(min = 48.dp)
                                    .minimumInteractiveComponentSize()
                                    .testTag("order_detail_handover_execute_button")
                            ) {
                                Icon(
                                    imageVector = Icons.Outlined.LocalShipping,
                                    contentDescription = null,
                                    modifier = Modifier.size(18.dp)
                                )
                                Spacer(modifier = Modifier.width(8.dp))
                                Text(stringResource(R.string.order_detail_handover_execute_cta))
                            }
                        }
                        else -> {
                            Text(
                                text = stringResource(R.string.order_detail_handover_no_permission_hint),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.testTag("order_detail_handover_no_permission")
                            )
                        }
                    }

                    HorizontalDivider(color = semantic.divider)

                    Text(
                        text = stringResource(R.string.order_detail_handover_history_title, uiState.handovers.size),
                        style = MaterialTheme.typography.titleSmall,
                        color = MaterialTheme.colorScheme.onSurface,
                        modifier = Modifier.testTag("order_detail_handover_history_title")
                    )

                    if (uiState.handovers.isEmpty()) {
                        Text(
                            text = stringResource(R.string.order_detail_handover_history_empty),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.testTag("order_detail_handover_history_empty")
                        )
                    } else {
                        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                            uiState.handovers.forEach { handover ->
                                HandoverHistoryItemCard(
                                    handover = handover,
                                    itemNameById = itemMetaById.mapValues { it.value.serviceNameSnapshot },
                                    itemUnitById = itemMetaById.mapValues { it.value.unitCodeSnapshot },
                                    canCancelHandover = uiState.canCancelHandover,
                                    isMutationBusy = isMutationBusy,
                                    isThisCancelling = uiState.cancellingHandoverId == handover.id,
                                    onCancelClick = { actions.onOpenCancelHandoverDialog(handover) }
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun HandoverRemainingItemRow(item: OrderItemHandoverRemaining) {
    val semantic = LaundryTheme.colors
    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .testTag("order_detail_handover_remaining_${item.orderItemId}"),
        shape = LaundryTheme.shapes.card,
        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.25f),
        border = BorderStroke(1.dp, semantic.divider)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(2.dp)
        ) {
            Text(
                text = item.serviceNameSnapshot,
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.SemiBold,
                color = MaterialTheme.colorScheme.onSurface
            )
            Text(
                text = stringResource(
                    R.string.order_detail_handover_remaining_row,
                    formatHandoverMeasure(item.totalHandedOverQuantity, item.unitCodeSnapshot),
                    formatHandoverMeasure(item.totalOrderedQuantity, item.unitCodeSnapshot),
                    formatHandoverMeasure(item.remainingQuantity, item.unitCodeSnapshot)
                ),
                style = MaterialTheme.typography.bodySmall,
                color = if (item.remainingQuantity > 0) {
                    MaterialTheme.colorScheme.onSurfaceVariant
                } else {
                    semantic.success
                }
            )
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun HandoverHistoryItemCard(
    handover: OrderHandoverModel,
    itemNameById: Map<String, String>,
    itemUnitById: Map<String, ServiceUnitCode>,
    canCancelHandover: Boolean,
    isMutationBusy: Boolean,
    isThisCancelling: Boolean,
    onCancelClick: () -> Unit
) {
    val semantic = LaundryTheme.colors
    val isCompleted = handover.handoverStatus == OrderHandoverStatus.COMPLETED
    val recipientText = listOfNotNull(
        handover.recipientName?.takeIf { it.isNotBlank() },
        handover.recipientRelation?.takeIf { it.isNotBlank() }?.let { "($it)" }
    ).joinToString(" ").ifBlank { stringResource(R.string.order_detail_handover_recipient_fallback) }

    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .testTag("order_detail_handover_item_${handover.id}"),
        shape = LaundryTheme.shapes.card,
        color = if (isCompleted) {
            MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.25f)
        } else {
            MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.14f)
        },
        border = BorderStroke(1.dp, semantic.divider)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = stringResource(R.string.order_detail_handover_number_label, handover.handoverNumber),
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.onSurface
                )
                StatusIndicator(
                    label = if (isCompleted) {
                        stringResource(R.string.order_detail_handover_status_completed)
                    } else {
                        stringResource(R.string.order_detail_handover_status_cancelled)
                    },
                    tone = if (isCompleted) StatusTone.SUCCESS else StatusTone.ERROR,
                    modifier = Modifier.testTag("order_detail_handover_status_${handover.id}")
                )
            }

            SummaryAmountRow(
                label = stringResource(R.string.order_detail_handover_time_label),
                value = M2Formatting.formatTimestamp(handover.handedOverAt)
            )
            SummaryAmountRow(
                label = stringResource(R.string.order_detail_handover_recipient_label),
                value = recipientText
            )
            SummaryAmountRow(
                label = stringResource(R.string.order_detail_handover_processor_label),
                value = handover.handedOverByUserId
            )

            if (handover.items.isNotEmpty()) {
                HorizontalDivider(color = semantic.divider)
                handover.items.forEach { hi ->
                    val name = itemNameById[hi.orderItemId] ?: hi.orderItemId
                    val unit = itemUnitById[hi.orderItemId] ?: ServiceUnitCode.PCS
                    SummaryAmountRow(
                        label = name,
                        value = formatHandoverMeasure(hi.quantityHandedOver, unit)
                    )
                }
            }

            handover.notes?.takeIf { it.isNotBlank() }?.let { note ->
                Text(
                    text = stringResource(R.string.order_detail_handover_notes_label, note),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }

            if (handover.paymentOverrideUsed) {
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    StatusIndicator(
                        label = stringResource(R.string.order_detail_handover_override_badge),
                        tone = StatusTone.WARNING,
                        modifier = Modifier.testTag("order_detail_handover_override_badge_${handover.id}")
                    )
                }
                handover.overrideReason?.takeIf { it.isNotBlank() }?.let { reason ->
                    Text(
                        text = stringResource(R.string.order_detail_handover_override_reason_label, reason),
                        style = MaterialTheme.typography.bodySmall,
                        color = semantic.onWarningContainer
                    )
                }
            }

            if (isCompleted && canCancelHandover) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.End
                ) {
                    OutlinedButton(
                        onClick = onCancelClick,
                        enabled = !isMutationBusy,
                        shape = LaundryTheme.shapes.button,
                        colors = ButtonDefaults.outlinedButtonColors(contentColor = semantic.error),
                        modifier = Modifier
                            .heightIn(min = 48.dp)
                            .minimumInteractiveComponentSize()
                            .testTag("order_detail_handover_cancel_${handover.id}")
                    ) {
                        if (isThisCancelling) {
                            CircularProgressIndicator(
                                strokeWidth = 2.dp,
                                color = semantic.error,
                                modifier = Modifier.size(16.dp)
                            )
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(stringResource(R.string.order_detail_handover_cancel_submitting))
                        } else {
                            Text(stringResource(R.string.order_detail_handover_cancel_cta))
                        }
                    }
                }
            }
        }
    }
}

@Composable
internal fun ExecuteHandoverDialog(
    dialog: ExecuteHandoverDialogState,
    isExecuting: Boolean,
    actions: OrderCreationUiActions
) {
    val semantic = LaundryTheme.colors
    AlertDialog(
        onDismissRequest = { if (!isExecuting) actions.onDismissExecuteHandoverDialog() },
        modifier = Modifier.testTag("execute_handover_dialog"),
        title = {
            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(
                    text = if (dialog.isConfirmationStep) {
                        stringResource(R.string.order_detail_handover_dialog_confirm_title)
                    } else {
                        stringResource(R.string.order_detail_handover_dialog_title)
                    },
                    style = MaterialTheme.typography.titleLarge
                )
                Text(
                    text = dialog.orderNumber,
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.primary
                )
            }
        },
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                if (dialog.paymentStatus != PaymentStatus.PAID) {
                    HandoverPaymentWarningBanner(
                        paymentStatus = dialog.paymentStatus,
                        modifier = Modifier.testTag("execute_handover_unpaid_warning")
                    )
                }

                if (!dialog.isConfirmationStep) {
                    if (!dialog.isPartialHandoverEnabled) {
                        Surface(
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("execute_handover_partial_disabled_notice"),
                            shape = LaundryTheme.shapes.card,
                            color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f),
                            border = BorderStroke(1.dp, semantic.divider)
                        ) {
                            Text(
                                text = stringResource(R.string.order_detail_handover_dialog_partial_off_notice),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.padding(10.dp)
                            )
                        }
                    }

                    Text(
                        text = stringResource(R.string.order_detail_handover_dialog_items_label),
                        style = MaterialTheme.typography.titleSmall
                    )

                    dialog.items.forEach { item ->
                        Surface(
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("execute_handover_item_${item.orderItemId}"),
                            shape = LaundryTheme.shapes.card,
                            color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.25f),
                            border = BorderStroke(1.dp, semantic.divider)
                        ) {
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(10.dp),
                                verticalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Checkbox(
                                        checked = item.isSelected,
                                        onCheckedChange = { checked ->
                                            actions.onToggleExecuteHandoverItem(item.orderItemId, checked)
                                        },
                                        enabled = !isExecuting && dialog.isPartialHandoverEnabled,
                                        modifier = Modifier
                                            .minimumInteractiveComponentSize()
                                            .testTag("execute_handover_item_check_${item.orderItemId}")
                                    )
                                    Column(
                                        modifier = Modifier.weight(1f),
                                        verticalArrangement = Arrangement.spacedBy(2.dp)
                                    ) {
                                        Text(
                                            text = item.serviceNameSnapshot,
                                            style = MaterialTheme.typography.titleSmall,
                                            color = MaterialTheme.colorScheme.onSurface
                                        )
                                        Text(
                                            text = "Sisa: ${formatHandoverMeasure(item.remainingQuantity, item.unitCodeSnapshot)}",
                                            style = MaterialTheme.typography.bodySmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                    }
                                }

                                val qtyLabel = if (item.unitCodeSnapshot == ServiceUnitCode.KG) {
                                    stringResource(R.string.order_detail_handover_dialog_qty_grams_label, item.remainingQuantity)
                                } else {
                                    stringResource(
                                        R.string.order_detail_handover_dialog_qty_unit_label,
                                        item.unitCodeSnapshot.labelId,
                                        item.remainingQuantity
                                    )
                                }
                                val parsedQty = item.quantityInput.toLongOrNull()
                                val supportText = if (item.unitCodeSnapshot == ServiceUnitCode.KG && parsedQty != null && parsedQty > 0L) {
                                    stringResource(R.string.order_detail_handover_dialog_qty_kg_preview, formatGramsAsKg(parsedQty))
                                } else {
                                    null
                                }
                                OutlinedTextField(
                                    value = item.quantityInput,
                                    onValueChange = { actions.onUpdateExecuteHandoverItemQuantity(item.orderItemId, it) },
                                    enabled = !isExecuting && dialog.isPartialHandoverEnabled && item.isSelected,
                                    readOnly = !dialog.isPartialHandoverEnabled,
                                    singleLine = true,
                                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                                    label = { Text(qtyLabel) },
                                    supportingText = supportText?.let { txt -> { Text(txt) } },
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .testTag("execute_handover_item_qty_${item.orderItemId}")
                                )
                            }
                        }
                    }

                    OutlinedTextField(
                        value = dialog.recipientNameInput,
                        onValueChange = actions.onUpdateExecuteHandoverRecipientName,
                        enabled = !isExecuting,
                        singleLine = true,
                        label = { Text(stringResource(R.string.order_detail_handover_dialog_recipient_name_label)) },
                        placeholder = { Text(stringResource(R.string.order_detail_handover_dialog_recipient_name_placeholder)) },
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("execute_handover_recipient_name_input")
                    )

                    OutlinedTextField(
                        value = dialog.recipientRelationInput,
                        onValueChange = actions.onUpdateExecuteHandoverRecipientRelation,
                        enabled = !isExecuting,
                        singleLine = true,
                        label = { Text(stringResource(R.string.order_detail_handover_dialog_recipient_rel_label)) },
                        placeholder = { Text(stringResource(R.string.order_detail_handover_dialog_recipient_rel_placeholder)) },
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("execute_handover_recipient_relation_input")
                    )

                    OutlinedTextField(
                        value = dialog.notesInput,
                        onValueChange = actions.onUpdateExecuteHandoverNotes,
                        enabled = !isExecuting,
                        label = { Text(stringResource(R.string.order_detail_handover_dialog_notes_label)) },
                        placeholder = { Text(stringResource(R.string.order_detail_handover_dialog_notes_placeholder)) },
                        maxLines = 3,
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("execute_handover_notes_input")
                    )

                    if (dialog.canUsePaymentOverride && dialog.paymentStatus != PaymentStatus.PAID) {
                        Surface(
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("execute_handover_override_section"),
                            shape = LaundryTheme.shapes.card,
                            color = semantic.warningContainer.copy(alpha = 0.28f),
                            border = BorderStroke(1.dp, semantic.warning.copy(alpha = 0.35f))
                        ) {
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(10.dp),
                                verticalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Text(
                                    text = stringResource(R.string.order_detail_handover_dialog_override_title),
                                    style = MaterialTheme.typography.titleSmall,
                                    color = MaterialTheme.colorScheme.onSurface
                                )
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.SpaceBetween
                                ) {
                                    Text(
                                        text = stringResource(R.string.order_detail_handover_dialog_override_toggle),
                                        style = MaterialTheme.typography.bodySmall,
                                        modifier = Modifier
                                            .weight(1f)
                                            .padding(end = 8.dp)
                                    )
                                    Switch(
                                        checked = dialog.paymentOverrideUsed,
                                        onCheckedChange = actions.onToggleExecuteHandoverPaymentOverride,
                                        enabled = !isExecuting,
                                        modifier = Modifier
                                            .minimumInteractiveComponentSize()
                                            .testTag("execute_handover_override_toggle")
                                    )
                                }
                                if (dialog.paymentOverrideUsed) {
                                    OutlinedTextField(
                                        value = dialog.overrideReasonInput,
                                        onValueChange = actions.onUpdateExecuteHandoverOverrideReason,
                                        enabled = !isExecuting,
                                        label = { Text(stringResource(R.string.order_detail_handover_dialog_override_reason_label)) },
                                        placeholder = { Text(stringResource(R.string.order_detail_handover_dialog_override_reason_placeholder)) },
                                        maxLines = 3,
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .testTag("execute_handover_override_reason_input")
                                    )
                                }
                            }
                        }
                    }
                } else {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("execute_handover_confirm_summary"),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        dialog.items.filter { it.isSelected }.forEach { item ->
                            val qty = item.quantityInput.toIntOrNull() ?: 0
                            SummaryAmountRow(
                                label = item.serviceNameSnapshot,
                                value = formatHandoverMeasure(qty, item.unitCodeSnapshot)
                            )
                        }
                        HorizontalDivider(color = semantic.divider)
                        SummaryAmountRow(
                            label = stringResource(R.string.order_detail_handover_recipient_label),
                            value = listOfNotNull(
                                dialog.recipientNameInput.trim().takeIf { it.isNotEmpty() },
                                dialog.recipientRelationInput.trim().takeIf { it.isNotEmpty() }?.let { "($it)" }
                            ).joinToString(" ").ifBlank { stringResource(R.string.order_detail_handover_recipient_fallback) }
                        )
                        dialog.notesInput.trim().takeIf { it.isNotEmpty() }?.let { note ->
                            SummaryAmountRow(
                                label = "Catatan",
                                value = note
                            )
                        }
                        if (dialog.paymentOverrideUsed) {
                            SummaryAmountRow(
                                label = stringResource(R.string.order_detail_handover_override_badge),
                                value = dialog.overrideReasonInput.trim()
                            )
                        }
                    }
                }

                dialog.validationError?.let { errorMsg ->
                    Surface(
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("execute_handover_validation_error"),
                        shape = LaundryTheme.shapes.card,
                        color = semantic.errorContainer.copy(alpha = 0.55f),
                        border = BorderStroke(1.dp, semantic.error.copy(alpha = 0.30f))
                    ) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(10.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Text(
                                text = errorMsg,
                                style = MaterialTheme.typography.bodySmall,
                                color = semantic.onErrorContainer
                            )
                            if (dialog.isIdempotencyConflict) {
                                OutlinedButton(
                                    onClick = actions.onRegenerateHandoverIdempotencyKey,
                                    enabled = !isExecuting,
                                    shape = LaundryTheme.shapes.button,
                                    modifier = Modifier
                                        .heightIn(min = 48.dp)
                                        .minimumInteractiveComponentSize()
                                        .testTag("execute_handover_regen_key_button")
                                ) {
                                    Text(stringResource(R.string.order_detail_handover_dialog_regen_key))
                                }
                            }
                        }
                    }
                }
            }
        },
        confirmButton = {
            if (!dialog.isConfirmationStep) {
                Button(
                    onClick = actions.onProceedToExecuteHandoverConfirmation,
                    enabled = !isExecuting && !dialog.isIdempotencyConflict,
                    shape = LaundryTheme.shapes.button,
                    modifier = Modifier
                        .heightIn(min = 48.dp)
                        .minimumInteractiveComponentSize()
                        .testTag("execute_handover_next_confirm_button")
                ) {
                    Text(stringResource(R.string.order_detail_handover_dialog_next_confirm))
                }
            } else {
                Button(
                    onClick = actions.onSubmitExecuteHandover,
                    enabled = !isExecuting && !dialog.isIdempotencyConflict,
                    shape = LaundryTheme.shapes.button,
                    modifier = Modifier
                        .heightIn(min = 48.dp)
                        .minimumInteractiveComponentSize()
                        .testTag("execute_handover_confirm_submit_button")
                ) {
                    if (isExecuting) {
                        CircularProgressIndicator(
                            strokeWidth = 2.dp,
                            color = MaterialTheme.colorScheme.onPrimary,
                            modifier = Modifier.size(16.dp)
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(stringResource(R.string.order_detail_handover_dialog_submitting))
                    } else {
                        Text(stringResource(R.string.order_detail_handover_dialog_confirm_submit))
                    }
                }
            }
        },
        dismissButton = {
            if (!dialog.isConfirmationStep) {
                TextButton(
                    onClick = actions.onDismissExecuteHandoverDialog,
                    enabled = !isExecuting,
                    modifier = Modifier
                        .heightIn(min = 48.dp)
                        .minimumInteractiveComponentSize()
                        .testTag("execute_handover_dismiss_button")
                ) {
                    Text(stringResource(R.string.order_detail_qc_dialog_cancel))
                }
            } else {
                TextButton(
                    onClick = actions.onBackToExecuteHandoverForm,
                    enabled = !isExecuting,
                    modifier = Modifier
                        .heightIn(min = 48.dp)
                        .minimumInteractiveComponentSize()
                        .testTag("execute_handover_back_form_button")
                ) {
                    Text(stringResource(R.string.order_detail_handover_dialog_edit_back))
                }
            }
        }
    )
}

@Composable
internal fun CancelHandoverDialog(
    dialog: CancelHandoverDialogState,
    isCancelling: Boolean,
    actions: OrderCreationUiActions
) {
    val semantic = LaundryTheme.colors
    AlertDialog(
        onDismissRequest = { if (!isCancelling) actions.onDismissCancelHandoverDialog() },
        modifier = Modifier.testTag("cancel_handover_dialog"),
        title = {
            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(
                    text = if (dialog.isConfirmationStep) {
                        stringResource(R.string.order_detail_handover_cancel_dialog_confirm_title)
                    } else {
                        stringResource(R.string.order_detail_handover_cancel_dialog_title, dialog.handoverNumber)
                    },
                    style = MaterialTheme.typography.titleLarge
                )
                Text(
                    text = dialog.recipientSummary,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        },
        text = {
            Column(
                modifier = Modifier.fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Text(
                    text = stringResource(R.string.order_detail_handover_cancel_dialog_desc),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )

                if (!dialog.isConfirmationStep) {
                    OutlinedTextField(
                        value = dialog.reasonInput,
                        onValueChange = actions.onUpdateCancelHandoverReason,
                        enabled = !isCancelling,
                        label = { Text(stringResource(R.string.order_detail_handover_cancel_reason_label)) },
                        placeholder = { Text(stringResource(R.string.order_detail_handover_cancel_reason_placeholder)) },
                        maxLines = 4,
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("cancel_handover_reason_input")
                    )
                } else {
                    Surface(
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("cancel_handover_confirm_summary"),
                        shape = LaundryTheme.shapes.card,
                        color = semantic.warningContainer.copy(alpha = 0.35f),
                        border = BorderStroke(1.dp, semantic.warning.copy(alpha = 0.35f))
                    ) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(10.dp),
                            verticalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            SummaryAmountRow(
                                label = stringResource(R.string.order_detail_handover_number_label, dialog.handoverNumber),
                                value = dialog.recipientSummary
                            )
                            SummaryAmountRow(
                                label = stringResource(R.string.order_detail_handover_cancel_reason_label),
                                value = dialog.reasonInput.trim()
                            )
                        }
                    }
                }

                dialog.validationError?.let { errorMsg ->
                    Surface(
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("cancel_handover_validation_error"),
                        shape = LaundryTheme.shapes.card,
                        color = semantic.errorContainer.copy(alpha = 0.55f),
                        border = BorderStroke(1.dp, semantic.error.copy(alpha = 0.30f))
                    ) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(10.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Text(
                                text = errorMsg,
                                style = MaterialTheme.typography.bodySmall,
                                color = semantic.onErrorContainer
                            )
                            if (dialog.isIdempotencyConflict) {
                                OutlinedButton(
                                    onClick = actions.onRegenerateCancelHandoverIdempotencyKey,
                                    enabled = !isCancelling,
                                    shape = LaundryTheme.shapes.button,
                                    modifier = Modifier
                                        .heightIn(min = 48.dp)
                                        .minimumInteractiveComponentSize()
                                        .testTag("cancel_handover_regen_key_button")
                                ) {
                                    Text(stringResource(R.string.order_detail_handover_dialog_regen_key))
                                }
                            }
                        }
                    }
                }
            }
        },
        confirmButton = {
            if (!dialog.isConfirmationStep) {
                Button(
                    onClick = actions.onProceedToCancelHandoverConfirmation,
                    enabled = !isCancelling && !dialog.isIdempotencyConflict,
                    shape = LaundryTheme.shapes.button,
                    colors = ButtonDefaults.buttonColors(containerColor = semantic.error),
                    modifier = Modifier
                        .heightIn(min = 48.dp)
                        .minimumInteractiveComponentSize()
                        .testTag("cancel_handover_next_confirm_button")
                ) {
                    Text(stringResource(R.string.order_detail_handover_dialog_next_confirm))
                }
            } else {
                Button(
                    onClick = actions.onSubmitCancelHandover,
                    enabled = !isCancelling && !dialog.isIdempotencyConflict,
                    shape = LaundryTheme.shapes.button,
                    colors = ButtonDefaults.buttonColors(containerColor = semantic.error),
                    modifier = Modifier
                        .heightIn(min = 48.dp)
                        .minimumInteractiveComponentSize()
                        .testTag("cancel_handover_confirm_submit_button")
                ) {
                    if (isCancelling) {
                        CircularProgressIndicator(
                            strokeWidth = 2.dp,
                            color = MaterialTheme.colorScheme.onError,
                            modifier = Modifier.size(16.dp)
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(stringResource(R.string.order_detail_handover_cancel_submitting))
                    } else {
                        Text(stringResource(R.string.order_detail_handover_cancel_confirm_cta))
                    }
                }
            }
        },
        dismissButton = {
            if (!dialog.isConfirmationStep) {
                TextButton(
                    onClick = actions.onDismissCancelHandoverDialog,
                    enabled = !isCancelling,
                    modifier = Modifier
                        .heightIn(min = 48.dp)
                        .minimumInteractiveComponentSize()
                        .testTag("cancel_handover_dismiss_button")
                ) {
                    Text(stringResource(R.string.order_detail_qc_dialog_cancel))
                }
            } else {
                TextButton(
                    onClick = actions.onBackToCancelHandoverForm,
                    enabled = !isCancelling,
                    modifier = Modifier
                        .heightIn(min = 48.dp)
                        .minimumInteractiveComponentSize()
                        .testTag("cancel_handover_back_form_button")
                ) {
                    Text(stringResource(R.string.order_detail_handover_dialog_edit_back))
                }
            }
        }
    )
}

@Composable
private fun HandoverPaymentWarningBanner(
    paymentStatus: PaymentStatus,
    modifier: Modifier = Modifier
) {
    val semantic = LaundryTheme.colors
    Surface(
        modifier = modifier.fillMaxWidth(),
        shape = LaundryTheme.shapes.card,
        color = semantic.warningContainer.copy(alpha = 0.45f),
        border = BorderStroke(1.dp, semantic.warning.copy(alpha = 0.35f))
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(LaundryTheme.spacing.sm),
            verticalAlignment = Alignment.Top,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Icon(
                imageVector = Icons.Outlined.WarningAmber,
                contentDescription = stringResource(R.string.cd_state_icon),
                tint = semantic.onWarningContainer,
                modifier = Modifier
                    .padding(top = 2.dp)
                    .size(20.dp)
            )
            Text(
                text = stringResource(
                    R.string.order_detail_handover_payment_warning,
                    paymentStatusLabel(paymentStatus)
                ),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurface
            )
        }
    }
}

@Composable
private fun HandoverActionErrorBanner(
    message: String,
    canRetry: Boolean,
    onRetry: () -> Unit,
    onDismiss: () -> Unit
) {
    val semantic = LaundryTheme.colors
    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .testTag("order_detail_handover_action_error"),
        shape = LaundryTheme.shapes.card,
        color = semantic.errorContainer.copy(alpha = 0.55f),
        border = BorderStroke(1.dp, semantic.error.copy(alpha = 0.30f))
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(LaundryTheme.spacing.sm),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.Top,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Icon(
                    imageVector = Icons.Outlined.ErrorOutline,
                    contentDescription = stringResource(R.string.cd_state_icon),
                    tint = semantic.onErrorContainer,
                    modifier = Modifier
                        .padding(top = 2.dp)
                        .size(20.dp)
                )
                Column(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(2.dp)
                ) {
                    Text(
                        text = stringResource(R.string.order_detail_handover_action_error_title),
                        style = MaterialTheme.typography.titleSmall,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    Text(
                        text = message,
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                IconButton(
                    onClick = onDismiss,
                    modifier = Modifier
                        .minimumInteractiveComponentSize()
                        .testTag("order_detail_handover_action_error_dismiss")
                ) {
                    Icon(
                        imageVector = Icons.Outlined.Close,
                        contentDescription = stringResource(R.string.order_detail_handover_action_dismiss_cd),
                        modifier = Modifier.size(18.dp)
                    )
                }
            }
            if (canRetry) {
                OutlinedButton(
                    onClick = onRetry,
                    shape = LaundryTheme.shapes.button,
                    modifier = Modifier
                        .heightIn(min = 48.dp)
                        .minimumInteractiveComponentSize()
                        .testTag("order_detail_handover_action_retry_button")
                ) {
                    Icon(
                        imageVector = Icons.Outlined.Refresh,
                        contentDescription = null,
                        modifier = Modifier.size(18.dp)
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(text = stringResource(R.string.state_error_retry))
                }
            }
        }
    }
}

@Composable
private fun HandoverActionSuccessBanner(
    message: String,
    onDismiss: () -> Unit
) {
    val semantic = LaundryTheme.colors
    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .testTag("order_detail_handover_action_success"),
        shape = LaundryTheme.shapes.card,
        color = semantic.successContainer.copy(alpha = 0.55f),
        border = BorderStroke(1.dp, semantic.success.copy(alpha = 0.30f))
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = LaundryTheme.spacing.sm, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Icon(
                imageVector = Icons.Outlined.CheckCircle,
                contentDescription = stringResource(R.string.cd_state_icon),
                tint = semantic.onSuccessContainer,
                modifier = Modifier.size(20.dp)
            )
            Text(
                text = message,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurface,
                modifier = Modifier.weight(1f)
            )
            IconButton(
                onClick = onDismiss,
                modifier = Modifier
                    .minimumInteractiveComponentSize()
                    .testTag("order_detail_handover_action_success_dismiss")
            ) {
                Icon(
                    imageVector = Icons.Outlined.Close,
                    contentDescription = stringResource(R.string.order_detail_handover_action_dismiss_cd),
                    modifier = Modifier.size(18.dp)
                )
            }
        }
    }
}

@Composable
private fun HandoverLoadingBlock() {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 8.dp)
            .testTag("order_detail_handover_loading"),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        CircularProgressIndicator(
            strokeWidth = 2.5.dp,
            modifier = Modifier.size(22.dp)
        )
        Text(
            text = stringResource(R.string.order_detail_handover_loading),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
    }
}

@Composable
private fun HandoverPermissionDeniedBlock() {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 6.dp)
            .testTag("order_detail_handover_permission_denied"),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Surface(
            shape = CircleShape,
            color = MaterialTheme.colorScheme.surfaceVariant,
            modifier = Modifier.size(40.dp)
        ) {
            Box(contentAlignment = Alignment.Center) {
                Icon(
                    imageVector = Icons.Outlined.Lock,
                    contentDescription = stringResource(R.string.cd_state_icon),
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(20.dp)
                )
            }
        }
        Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(
                text = stringResource(R.string.order_detail_handover_permission_title),
                style = MaterialTheme.typography.titleSmall,
                color = MaterialTheme.colorScheme.onSurface
            )
            Text(
                text = stringResource(R.string.order_detail_handover_permission_desc),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}

@Composable
private fun HandoverLoadErrorBlock(
    message: String,
    onRetry: () -> Unit
) {
    val semantic = LaundryTheme.colors
    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .testTag("order_detail_handover_error"),
        shape = LaundryTheme.shapes.card,
        color = semantic.errorContainer.copy(alpha = 0.45f),
        border = BorderStroke(1.dp, semantic.error.copy(alpha = 0.25f))
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(LaundryTheme.spacing.sm),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Icon(
                    imageVector = Icons.Outlined.ErrorOutline,
                    contentDescription = stringResource(R.string.cd_state_icon),
                    tint = semantic.onErrorContainer,
                    modifier = Modifier.size(20.dp)
                )
                Text(
                    text = stringResource(R.string.order_detail_handover_error_title),
                    style = MaterialTheme.typography.titleSmall,
                    color = MaterialTheme.colorScheme.onSurface
                )
            }
            Text(
                text = message,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            OutlinedButton(
                onClick = onRetry,
                shape = LaundryTheme.shapes.button,
                modifier = Modifier
                    .heightIn(min = 48.dp)
                    .minimumInteractiveComponentSize()
                    .testTag("order_detail_handover_retry_button")
            ) {
                Icon(
                    imageVector = Icons.Outlined.Refresh,
                    contentDescription = null,
                    modifier = Modifier.size(18.dp)
                )
                Spacer(modifier = Modifier.width(6.dp))
                Text(stringResource(R.string.state_error_retry))
            }
        }
    }
}

internal fun formatHandoverMeasure(quantity: Int, unit: ServiceUnitCode): String {
    return if (unit == ServiceUnitCode.KG) {
        "${formatGramsAsKg(quantity.toLong())} kg ($quantity g)"
    } else {
        "$quantity ${unit.labelId}"
    }
}
