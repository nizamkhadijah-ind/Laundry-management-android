package com.nizamkhadijah.laundrymanagement.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.CheckCircle
import androidx.compose.material.icons.outlined.ErrorOutline
import androidx.compose.material.icons.outlined.ReceiptLong
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.nizamkhadijah.laundrymanagement.R
import com.nizamkhadijah.laundrymanagement.domain.model.FeeCalculationType
import com.nizamkhadijah.laundrymanagement.domain.model.ServiceAdditionalFee
import com.nizamkhadijah.laundrymanagement.domain.model.ServiceUnitCode
import com.nizamkhadijah.laundrymanagement.domain.order.OrderAdjustmentDirection
import com.nizamkhadijah.laundrymanagement.domain.order.OrderStatus
import com.nizamkhadijah.laundrymanagement.domain.order.PaymentStatus
import com.nizamkhadijah.laundrymanagement.ui.components.StatusIndicator
import com.nizamkhadijah.laundrymanagement.ui.components.StatusTone
import com.nizamkhadijah.laundrymanagement.ui.navigation.OrderCreationUiActions
import com.nizamkhadijah.laundrymanagement.ui.theme.LaundryTheme
import com.nizamkhadijah.laundrymanagement.ui.util.M2Formatting
import com.nizamkhadijah.laundrymanagement.ui.viewmodel.OrderCreationUiState
import com.nizamkhadijah.laundrymanagement.ui.viewmodel.OrderSubmissionSuccessUiState

@Composable
internal fun OrderSummaryAndSubmitCard(
    uiState: OrderCreationUiState,
    actions: OrderCreationUiActions,
    modifier: Modifier = Modifier
) {
    val semantic = LaundryTheme.colors
    Card(
        modifier = modifier
            .fillMaxWidth()
            .testTag("order_summary_card"),
        shape = LaundryTheme.shapes.card,
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        elevation = CardDefaults.cardElevation(defaultElevation = LaundryTheme.elevation.card),
        border = BorderStroke(1.dp, semantic.divider)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(LaundryTheme.spacing.md),
            verticalArrangement = Arrangement.spacedBy(LaundryTheme.spacing.sm)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(LaundryTheme.spacing.xs)
            ) {
                Icon(
                    imageVector = Icons.Outlined.ReceiptLong,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary
                )
                Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text(
                        text = stringResource(R.string.order_summary_title),
                        style = MaterialTheme.typography.titleMedium,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    Text(
                        text = stringResource(R.string.order_summary_subtitle),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }

            HorizontalDivider(color = semantic.divider)

            uiState.selectedCustomer?.let { selected ->
                SummaryAmountRow(
                    label = stringResource(R.string.order_success_customer_label),
                    value = "${selected.name} (${selected.customerNumber})"
                )
            }

            val preview = uiState.previewPlan
            if (preview == null) {
                Text(
                    text = uiState.previewErrorMessage ?: stringResource(R.string.order_summary_empty),
                    style = MaterialTheme.typography.bodyMedium,
                    color = if (uiState.previewErrorMessage != null) {
                        semantic.error
                    } else {
                        MaterialTheme.colorScheme.onSurfaceVariant
                    },
                    modifier = Modifier.testTag("order_preview_empty_hint")
                )
            } else {
                preview.items.forEachIndexed { idx, line ->
                    val metricLabel = if (line.unitCodeSnapshot == ServiceUnitCode.KG && line.billableWeightGrams != null) {
                        "${formatGramsAsKg(line.billableWeightGrams.toLong())} kg"
                    } else {
                        "${line.quantity} ${line.unitCodeSnapshot.labelId}"
                    }
                    val variantSuffix = line.variantNameSnapshot?.let { " • $it" }.orEmpty()
                    SummaryAmountRow(
                        label = "${idx + 1}. ${line.serviceNameSnapshot}$variantSuffix ($metricLabel)",
                        value = M2Formatting.formatRupiah(line.lineSubtotal)
                    )
                }

                if (preview.allAdjustments.isNotEmpty()) {
                    HorizontalDivider(color = semantic.divider)
                    preview.allAdjustments.forEach { adj ->
                        val signPrefix = if (adj.direction == OrderAdjustmentDirection.DEDUCT) "-" else "+"
                        SummaryAmountRow(
                            label = adj.feeNameSnapshot ?: adj.reason ?: adj.adjustmentType.name,
                            value = "$signPrefix${M2Formatting.formatRupiah(adj.calculatedAmount)}"
                        )
                    }
                }

                HorizontalDivider(color = semantic.divider)
                SummaryAmountRow(
                    label = stringResource(R.string.order_summary_subtotal),
                    value = M2Formatting.formatRupiah(preview.subtotal)
                )
                SummaryAmountRow(
                    label = stringResource(R.string.order_summary_fees),
                    value = M2Formatting.formatRupiah(preview.additionalFeeTotal)
                )
                if (preview.discountTotal > 0L) {
                    SummaryAmountRow(
                        label = stringResource(R.string.order_summary_discount),
                        value = "-${M2Formatting.formatRupiah(preview.discountTotal)}"
                    )
                }
                HorizontalDivider(color = semantic.divider)
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = stringResource(R.string.order_summary_grand_total),
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    Text(
                        text = M2Formatting.formatRupiah(preview.grandTotal),
                        style = MaterialTheme.typography.headlineSmall,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.testTag("order_preview_grand_total")
                    )
                }
            }

            uiState.submitErrorMessage?.let { errorMsg ->
                Card(
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("order_submit_error_banner"),
                    shape = LaundryTheme.shapes.card,
                    colors = CardDefaults.cardColors(containerColor = semantic.errorContainer),
                    border = BorderStroke(1.dp, semantic.error.copy(alpha = 0.35f))
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(LaundryTheme.spacing.sm),
                        verticalArrangement = Arrangement.spacedBy(LaundryTheme.spacing.xs)
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(LaundryTheme.spacing.xs)
                        ) {
                            Icon(
                                imageVector = Icons.Outlined.ErrorOutline,
                                contentDescription = stringResource(R.string.cd_state_icon),
                                tint = semantic.onErrorContainer,
                                modifier = Modifier.size(20.dp)
                            )
                            Text(
                                text = stringResource(R.string.order_submit_error_title),
                                style = MaterialTheme.typography.titleSmall,
                                color = semantic.onErrorContainer
                            )
                        }
                        Text(
                            text = errorMsg,
                            style = MaterialTheme.typography.bodySmall,
                            color = semantic.onErrorContainer
                        )
                        Row(
                            horizontalArrangement = Arrangement.spacedBy(LaundryTheme.spacing.xs)
                        ) {
                            if (uiState.isIdempotencyConflict) {
                                OutlinedButton(
                                    onClick = actions.onRegenerateIdempotencyKey,
                                    modifier = Modifier
                                        .minimumInteractiveComponentSize()
                                        .testTag("order_regenerate_key_button")
                                ) {
                                    Icon(
                                        imageVector = Icons.Outlined.Refresh,
                                        contentDescription = null,
                                        modifier = Modifier.size(16.dp)
                                    )
                                    Spacer(modifier = Modifier.width(6.dp))
                                    Text(stringResource(R.string.order_conflict_button))
                                }
                            }
                            TextButton(
                                onClick = actions.onDismissSubmitError,
                                modifier = Modifier.minimumInteractiveComponentSize()
                            ) {
                                Text(stringResource(R.string.dialog_close))
                            }
                        }
                    }
                }
            }

            Button(
                onClick = actions.onSubmitOrder,
                enabled = uiState.canSubmit,
                shape = LaundryTheme.shapes.button,
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 48.dp)
                    .testTag("order_submit_button")
            ) {
                if (uiState.isSubmitting) {
                    CircularProgressIndicator(
                        modifier = Modifier.size(18.dp),
                        strokeWidth = 2.dp,
                        color = MaterialTheme.colorScheme.onPrimary
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(stringResource(R.string.order_submitting_button))
                } else {
                    Text(stringResource(R.string.order_submit_button))
                }
            }
        }
    }
}

@Composable
internal fun OrderCreationSuccessCard(
    success: OrderSubmissionSuccessUiState,
    onBackToList: () -> Unit,
    onCreateAnother: () -> Unit,
    modifier: Modifier = Modifier
) {
    val semantic = LaundryTheme.colors
    val order = success.order
    Card(
        modifier = modifier
            .fillMaxWidth()
            .testTag("order_success_card"),
        shape = LaundryTheme.shapes.card,
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        elevation = CardDefaults.cardElevation(defaultElevation = LaundryTheme.elevation.card),
        border = BorderStroke(1.dp, semantic.success.copy(alpha = 0.38f))
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(LaundryTheme.spacing.lg),
            verticalArrangement = Arrangement.spacedBy(LaundryTheme.spacing.md)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(LaundryTheme.spacing.sm)
            ) {
                Icon(
                    imageVector = Icons.Outlined.CheckCircle,
                    contentDescription = stringResource(R.string.cd_state_icon),
                    tint = semantic.success,
                    modifier = Modifier.size(30.dp)
                )
                Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text(
                        text = if (success.isIdempotentReplay) {
                            stringResource(R.string.order_success_replay_title)
                        } else {
                            stringResource(R.string.order_success_title)
                        },
                        style = MaterialTheme.typography.titleLarge,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    Text(
                        text = if (success.isIdempotentReplay) {
                            stringResource(R.string.order_success_replay_subtitle)
                        } else {
                            stringResource(R.string.order_success_subtitle)
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }

            HorizontalDivider(color = semantic.divider)

            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text(
                    text = stringResource(R.string.order_success_number_label),
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Text(
                    text = order.orderNumber,
                    style = MaterialTheme.typography.headlineSmall,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.testTag("order_success_number")
                )
                Row(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    StatusIndicator(
                        label = orderStatusLabel(order.orderStatus),
                        tone = StatusTone.INFO
                    )
                    StatusIndicator(
                        label = paymentStatusLabel(order.paymentStatus),
                        tone = StatusTone.WARNING
                    )
                }
            }

            val customerLabel = listOfNotNull(
                success.customerName,
                success.customerNumber?.let { "($it)" }
            ).joinToString(" ").ifBlank { order.customerId }
            SummaryAmountRow(
                label = stringResource(R.string.order_success_customer_label),
                value = customerLabel
            )

            HorizontalDivider(color = semantic.divider)

            Text(
                text = stringResource(R.string.order_success_items_title, order.items.size),
                style = MaterialTheme.typography.titleSmall,
                color = MaterialTheme.colorScheme.onSurface
            )

            order.items.forEachIndexed { idx, item ->
                val detail = buildString {
                    append("${idx + 1}. ${item.serviceNameSnapshot}")
                    item.variantNameSnapshot?.let { append(" • $it") }
                    if (item.unitCodeSnapshot == ServiceUnitCode.KG && item.actualWeightGrams != null && item.billableWeightGrams != null) {
                        append(" (${formatGramsAsKg(item.actualWeightGrams.toLong())} kg -> ditagihkan ${formatGramsAsKg(item.billableWeightGrams.toLong())} kg)")
                    } else {
                        append(" (${item.quantity} ${item.unitCodeSnapshot.labelId})")
                    }
                }
                SummaryAmountRow(
                    label = detail,
                    value = M2Formatting.formatRupiah(item.lineTotal)
                )
            }

            if (order.adjustments.isNotEmpty()) {
                HorizontalDivider(color = semantic.divider)
                order.adjustments.forEach { adj ->
                    val prefix = if (adj.adjustmentDirection == OrderAdjustmentDirection.DEDUCT) "-" else "+"
                    SummaryAmountRow(
                        label = adj.feeNameSnapshot ?: adj.reason ?: adj.adjustmentType.name,
                        value = "$prefix${M2Formatting.formatRupiah(adj.calculatedAmount)}"
                    )
                }
            }

            HorizontalDivider(color = semantic.divider)
            SummaryAmountRow(
                label = stringResource(R.string.order_summary_subtotal),
                value = M2Formatting.formatRupiah(order.subtotal)
            )
            SummaryAmountRow(
                label = stringResource(R.string.order_summary_fees),
                value = M2Formatting.formatRupiah(order.additionalFeeTotal)
            )
            if (order.discountTotal > 0L) {
                SummaryAmountRow(
                    label = stringResource(R.string.order_summary_discount),
                    value = "-${M2Formatting.formatRupiah(order.discountTotal)}"
                )
            }
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = stringResource(R.string.order_summary_grand_total),
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.onSurface
                )
                Text(
                    text = M2Formatting.formatRupiah(order.grandTotal),
                    style = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.testTag("order_success_grand_total")
                )
            }

            if (!order.notes.isNullOrBlank()) {
                Text(
                    text = "${stringResource(R.string.order_notes_label)}: ${order.notes}",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }

            Spacer(modifier = Modifier.height(4.dp))

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(LaundryTheme.spacing.sm)
            ) {
                OutlinedButton(
                    onClick = onCreateAnother,
                    shape = LaundryTheme.shapes.button,
                    modifier = Modifier
                        .weight(1f)
                        .heightIn(min = 48.dp)
                        .testTag("order_success_create_another_button")
                ) {
                    Text(stringResource(R.string.order_success_create_another))
                }
                Button(
                    onClick = onBackToList,
                    shape = LaundryTheme.shapes.button,
                    modifier = Modifier
                        .weight(1f)
                        .heightIn(min = 48.dp)
                        .testTag("order_success_back_to_list_button")
                ) {
                    Text(stringResource(R.string.order_success_back_to_list))
                }
            }
        }
    }
}

@Composable
internal fun SummaryAmountRow(
    label: String,
    value: String,
    modifier: Modifier = Modifier
) {
    Row(
        modifier = modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.Top
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier
                .weight(1f)
                .padding(end = 12.dp)
        )
        Text(
            text = value,
            style = MaterialTheme.typography.bodyMedium,
            fontWeight = FontWeight.Medium,
            color = MaterialTheme.colorScheme.onSurface
        )
    }
}

internal fun formatGramsAsKg(grams: Long): String {
    val whole = grams / 1000L
    val frac = (grams % 1000L).toInt()
    return if (frac == 0) {
        whole.toString()
    } else {
        val fracText = frac.toString().padStart(3, '0').trimEnd('0')
        "$whole,$fracText"
    }
}

internal fun formatFeeValueLabel(fee: ServiceAdditionalFee): String {
    return when (fee.calculationType) {
        FeeCalculationType.FIXED,
        FeeCalculationType.PER_UNIT -> M2Formatting.formatRupiah(fee.amount ?: 0L)
        FeeCalculationType.PERCENTAGE -> M2Formatting.formatBasisPointsPercent(fee.percentageBasisPoints ?: 0L)
    }
}

@Composable
internal fun orderStatusLabel(status: OrderStatus): String {
    return when (status) {
        OrderStatus.RECEIVED -> stringResource(R.string.orders_status_received)
        OrderStatus.IN_PROGRESS -> stringResource(R.string.orders_status_in_progress)
        OrderStatus.READY_FOR_HANDOVER -> stringResource(R.string.orders_status_ready_handover)
        OrderStatus.PARTIALLY_HANDED_OVER -> stringResource(R.string.orders_status_partial_handover)
        OrderStatus.HANDED_OVER -> stringResource(R.string.orders_status_handed_over)
        OrderStatus.CANCELLED -> stringResource(R.string.orders_status_cancelled)
    }
}

@Composable
internal fun paymentStatusLabel(status: PaymentStatus): String {
    return when (status) {
        PaymentStatus.UNPAID -> stringResource(R.string.orders_payment_unpaid)
        PaymentStatus.PARTIAL -> stringResource(R.string.orders_payment_partial)
        PaymentStatus.PAID -> stringResource(R.string.orders_payment_paid)
    }
}
