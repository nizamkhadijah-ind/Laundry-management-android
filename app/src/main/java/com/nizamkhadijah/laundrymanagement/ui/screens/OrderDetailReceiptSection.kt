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
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.CheckCircle
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.ErrorOutline
import androidx.compose.material.icons.outlined.History
import androidx.compose.material.icons.outlined.Lock
import androidx.compose.material.icons.outlined.Payments
import androidx.compose.material.icons.outlined.ReceiptLong
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material.icons.outlined.Visibility
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.nizamkhadijah.laundrymanagement.R
import com.nizamkhadijah.laundrymanagement.domain.model.ReceiptDocument
import com.nizamkhadijah.laundrymanagement.domain.model.ReceiptDocumentType
import com.nizamkhadijah.laundrymanagement.domain.order.OrderDetail
import com.nizamkhadijah.laundrymanagement.ui.components.EmptyStateCard
import com.nizamkhadijah.laundrymanagement.ui.components.ErrorStateCard
import com.nizamkhadijah.laundrymanagement.ui.components.LoadingStateCard
import com.nizamkhadijah.laundrymanagement.ui.components.StatusIndicator
import com.nizamkhadijah.laundrymanagement.ui.components.StatusTone
import com.nizamkhadijah.laundrymanagement.ui.navigation.ReceiptUiActions
import com.nizamkhadijah.laundrymanagement.ui.theme.LaundryTheme
import com.nizamkhadijah.laundrymanagement.ui.util.M2Formatting
import com.nizamkhadijah.laundrymanagement.ui.viewmodel.ReceiptHistoryUiState
import com.nizamkhadijah.laundrymanagement.ui.viewmodel.ReceiptPaymentTarget
import com.nizamkhadijah.laundrymanagement.ui.viewmodel.ReceiptUiState

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun OrderDetailReceiptCard(
    detail: OrderDetail,
    receiptUiState: ReceiptUiState,
    actions: ReceiptUiActions,
    modifier: Modifier = Modifier
) {
    val semantic = LaundryTheme.colors
    DetailSectionCard(
        title = stringResource(R.string.receipt_section_title),
        icon = Icons.Outlined.ReceiptLong,
        modifier = modifier.testTag("order_detail_receipt_card")
    ) {
        receiptUiState.lastIssuedSuccessMessage?.let { message ->
            ReceiptFeedbackBanner(
                message = message,
                isError = false,
                onDismiss = actions.onDismissIssueFeedback,
                modifier = Modifier.testTag("receipt_issue_success_banner")
            )
        }

        receiptUiState.issueErrorMessage?.let { message ->
            ReceiptFeedbackBanner(
                message = message,
                isError = true,
                onDismiss = actions.onDismissIssueFeedback,
                modifier = Modifier.testTag(
                    if (receiptUiState.isIssuePermissionDenied) {
                        "receipt_issue_permission_denied"
                    } else {
                        "receipt_issue_error_banner"
                    }
                )
            )
        }

        // 1. Penerbitan Nota Pesanan (ORDER_RECEIPT) — hanya OWNER atau EMPLOYEE dengan izin ORDER_CREATE
        if (receiptUiState.canIssueOrderReceipt) {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    text = stringResource(R.string.receipt_order_issue_title),
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.onSurface
                )
                Text(
                    text = stringResource(R.string.receipt_order_issue_desc),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Button(
                    onClick = { actions.onIssueOrderReceipt(detail.id) },
                    enabled = !receiptUiState.isAnyIssuing,
                    shape = LaundryTheme.shapes.button,
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 48.dp)
                        .minimumInteractiveComponentSize()
                        .testTag("receipt_issue_order_button")
                ) {
                    if (receiptUiState.isIssuingOrderReceipt) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(16.dp),
                            strokeWidth = 2.dp,
                            color = MaterialTheme.colorScheme.onPrimary
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(stringResource(R.string.receipt_issuing_progress))
                    } else {
                        Icon(
                            imageVector = Icons.Outlined.ReceiptLong,
                            contentDescription = null,
                            modifier = Modifier.size(18.dp)
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(stringResource(R.string.receipt_issue_order_cta))
                    }
                }
            }

            HorizontalDivider(color = semantic.divider)
        }

        // 2. Penerbitan Bukti Pembayaran (PAYMENT_RECEIPT) — hanya CONFIRMED
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(
                text = stringResource(R.string.receipt_payment_issue_title),
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.SemiBold,
                color = MaterialTheme.colorScheme.onSurface
            )

            when {
                receiptUiState.isLoadingPaymentTargets && receiptUiState.confirmedPaymentTargets.isEmpty() -> {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        modifier = Modifier.testTag("receipt_payment_targets_loading")
                    ) {
                        CircularProgressIndicator(modifier = Modifier.size(16.dp), strokeWidth = 2.dp)
                        Text(
                            text = stringResource(R.string.receipt_payment_targets_loading),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
                receiptUiState.paymentTargetsError != null && receiptUiState.confirmedPaymentTargets.isEmpty() -> {
                    Text(
                        text = receiptUiState.paymentTargetsError,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.error,
                        modifier = Modifier.testTag("receipt_payment_targets_error")
                    )
                }
                receiptUiState.confirmedPaymentTargets.isNotEmpty() -> {
                    receiptUiState.confirmedPaymentTargets.forEach { target ->
                        ConfirmedPaymentReceiptTargetRow(
                            target = target,
                            isIssuingThis = receiptUiState.issuingPaymentId == target.paymentId,
                            isAnyIssuing = receiptUiState.isAnyIssuing,
                            onIssue = { actions.onIssuePaymentReceipt(target.paymentId) }
                        )
                    }
                }
                else -> {
                    Text(
                        text = stringResource(R.string.receipt_payment_no_confirmed_hint),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.testTag("receipt_payment_no_confirmed_hint")
                    )
                }
            }

            if (receiptUiState.pendingPaymentTargets.isNotEmpty()) {
                Surface(
                    shape = LaundryTheme.shapes.card,
                    color = semantic.warningContainer.copy(alpha = 0.5f),
                    border = BorderStroke(1.dp, semantic.warning.copy(alpha = 0.35f)),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("receipt_payment_pending_notice")
                ) {
                    Text(
                        text = stringResource(R.string.receipt_payment_pending_blocked_note),
                        style = MaterialTheme.typography.bodySmall,
                        color = semantic.onWarningContainer,
                        modifier = Modifier.padding(10.dp)
                    )
                }
            }
        }

        // 3. Riwayat Nota — khusus OWNER
        val showHistoryBlock = receiptUiState.isActiveOwner ||
            receiptUiState.orderReceiptHistoryState is ReceiptHistoryUiState.PermissionDenied ||
            receiptUiState.paymentReceiptHistoryState is ReceiptHistoryUiState.PermissionDenied
        if (showHistoryBlock) {
            HorizontalDivider(color = semantic.divider)
            Column(
                verticalArrangement = Arrangement.spacedBy(10.dp),
                modifier = Modifier.testTag("receipt_history_section")
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        modifier = Modifier.weight(1f)
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.History,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(18.dp)
                        )
                        Text(
                            text = stringResource(R.string.receipt_history_title),
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.SemiBold,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                    }
                    OutlinedButton(
                        onClick = actions.onRefreshHistory,
                        shape = LaundryTheme.shapes.button,
                        modifier = Modifier
                            .heightIn(min = 48.dp)
                            .minimumInteractiveComponentSize()
                            .testTag("receipt_history_refresh_button")
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.Refresh,
                            contentDescription = null,
                            modifier = Modifier.size(16.dp)
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(stringResource(R.string.receipt_history_refresh))
                    }
                }

                // Riwayat Nota Pesanan
                Text(
                    text = stringResource(R.string.receipt_history_order_subtitle),
                    style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                ReceiptHistoryStateBlock(
                    state = receiptUiState.orderReceiptHistoryState,
                    emptyTitle = stringResource(R.string.receipt_history_order_empty_title),
                    emptyDescription = stringResource(R.string.receipt_history_order_empty_desc),
                    onRetry = { actions.onLoadOrderReceiptHistory(detail.id) },
                    onOpenDocument = actions.onOpenHistoricalReceipt,
                    testTagPrefix = "receipt_order_history"
                )

                // Riwayat Bukti Pembayaran (jika ada pembayaran terkonfirmasi atau error izin)
                if (receiptUiState.confirmedPaymentTargets.isNotEmpty() ||
                    receiptUiState.paymentReceiptHistoryState !is ReceiptHistoryUiState.Idle
                ) {
                    Spacer(modifier = Modifier.size(2.dp))
                    Text(
                        text = stringResource(R.string.receipt_history_payment_subtitle),
                        style = MaterialTheme.typography.labelLarge,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    if (receiptUiState.confirmedPaymentTargets.size > 1) {
                        FlowRow(
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            receiptUiState.confirmedPaymentTargets.forEach { target ->
                                val selected = receiptUiState.selectedPaymentIdForHistory == target.paymentId
                                FilterChip(
                                    selected = selected,
                                    onClick = { actions.onLoadPaymentReceiptHistory(target.paymentId) },
                                    label = { Text(target.paymentNumber) },
                                    modifier = Modifier
                                        .heightIn(min = 48.dp)
                                        .testTag("receipt_history_payment_chip_${target.paymentId}")
                                )
                            }
                        }
                    }
                    ReceiptHistoryStateBlock(
                        state = receiptUiState.paymentReceiptHistoryState,
                        emptyTitle = stringResource(R.string.receipt_history_payment_empty_title),
                        emptyDescription = stringResource(R.string.receipt_history_payment_empty_desc),
                        onRetry = {
                            val pid = receiptUiState.selectedPaymentIdForHistory
                                ?: receiptUiState.confirmedPaymentTargets.firstOrNull()?.paymentId
                            if (!pid.isNullOrBlank()) {
                                actions.onLoadPaymentReceiptHistory(pid)
                            }
                        },
                        onOpenDocument = actions.onOpenHistoricalReceipt,
                        testTagPrefix = "receipt_payment_history"
                    )
                }
            }
        }
    }
}

@Composable
private fun ConfirmedPaymentReceiptTargetRow(
    target: ReceiptPaymentTarget,
    isIssuingThis: Boolean,
    isAnyIssuing: Boolean,
    onIssue: () -> Unit
) {
    val semantic = LaundryTheme.colors
    Surface(
        shape = LaundryTheme.shapes.card,
        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.35f),
        border = BorderStroke(1.dp, semantic.divider),
        modifier = Modifier
            .fillMaxWidth()
            .testTag("receipt_payment_target_${target.paymentId}")
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text(
                        text = target.paymentNumber,
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.SemiBold,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    val methodSuffix = target.paymentMethodLabel.takeIf { it.isNotBlank() }?.let { " • $it" }.orEmpty()
                    Text(
                        text = "${M2Formatting.formatRupiah(target.netReceivedAmount)}$methodSuffix",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                StatusIndicator(
                    label = stringResource(R.string.receipt_payment_status_confirmed),
                    tone = StatusTone.SUCCESS
                )
            }
            OutlinedButton(
                onClick = onIssue,
                enabled = !isAnyIssuing,
                shape = LaundryTheme.shapes.button,
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 48.dp)
                    .minimumInteractiveComponentSize()
                    .testTag("receipt_issue_payment_button_${target.paymentId}")
            ) {
                if (isIssuingThis) {
                    CircularProgressIndicator(
                        modifier = Modifier.size(16.dp),
                        strokeWidth = 2.dp
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(stringResource(R.string.receipt_issuing_progress))
                } else {
                    Icon(
                        imageVector = Icons.Outlined.Payments,
                        contentDescription = null,
                        modifier = Modifier.size(18.dp)
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(stringResource(R.string.receipt_issue_payment_cta))
                }
            }
        }
    }
}

@Composable
private fun ReceiptHistoryStateBlock(
    state: ReceiptHistoryUiState,
    emptyTitle: String,
    emptyDescription: String,
    onRetry: () -> Unit,
    onOpenDocument: (String) -> Unit,
    testTagPrefix: String
) {
    when (state) {
        ReceiptHistoryUiState.Idle -> {
            Text(
                text = stringResource(R.string.receipt_history_idle_hint),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.testTag("${testTagPrefix}_idle")
            )
        }
        ReceiptHistoryUiState.Loading -> {
            LoadingStateCard(
                message = stringResource(R.string.receipt_history_loading),
                modifier = Modifier.testTag("${testTagPrefix}_loading")
            )
        }
        ReceiptHistoryUiState.Empty -> {
            EmptyStateCard(
                title = emptyTitle,
                description = emptyDescription,
                modifier = Modifier.testTag("${testTagPrefix}_empty")
            )
        }
        is ReceiptHistoryUiState.PermissionDenied -> {
            ReceiptPermissionDeniedCard(
                message = state.message,
                modifier = Modifier.testTag("${testTagPrefix}_permission_denied")
            )
        }
        is ReceiptHistoryUiState.Error -> {
            ErrorStateCard(
                title = stringResource(R.string.receipt_history_error_title),
                description = state.message,
                retryLabel = stringResource(R.string.state_error_retry),
                onRetry = onRetry,
                modifier = Modifier.testTag("${testTagPrefix}_error")
            )
        }
        is ReceiptHistoryUiState.Success -> {
            Column(
                verticalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier.testTag("${testTagPrefix}_list")
            ) {
                state.documents.forEach { doc ->
                    ReceiptHistoryRow(
                        document = doc,
                        onOpen = { onOpenDocument(doc.id) }
                    )
                }
            }
        }
    }
}

@Composable
private fun ReceiptHistoryRow(
    document: ReceiptDocument,
    onOpen: () -> Unit
) {
    val semantic = LaundryTheme.colors
    val snapshot = document.parsedSnapshot
    val typeLabel = when (document.documentType) {
        ReceiptDocumentType.ORDER_RECEIPT -> stringResource(R.string.receipt_type_order)
        ReceiptDocumentType.PAYMENT_RECEIPT -> stringResource(R.string.receipt_type_payment)
    }
    val displayAmount = when (document.documentType) {
        ReceiptDocumentType.ORDER_RECEIPT -> snapshot.grandTotalAmount
        ReceiptDocumentType.PAYMENT_RECEIPT -> snapshot.netReceivedAmount
    }
    Surface(
        shape = LaundryTheme.shapes.card,
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(1.dp, semantic.divider),
        modifier = Modifier
            .fillMaxWidth()
            .testTag("receipt_history_item_${document.id}")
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
                Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text(
                        text = document.documentNumber,
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.SemiBold,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    Text(
                        text = "$typeLabel • v${snapshot.templateVersionNumber}",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                Text(
                    text = M2Formatting.formatRupiah(displayAmount),
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.primary
                )
            }
            Text(
                text = M2Formatting.formatTimestamp(snapshot.issuedAtUtcMillis),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            OutlinedButton(
                onClick = onOpen,
                shape = LaundryTheme.shapes.button,
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 48.dp)
                    .minimumInteractiveComponentSize()
                    .testTag("receipt_history_open_${document.id}")
            ) {
                Icon(
                    imageVector = Icons.Outlined.Visibility,
                    contentDescription = null,
                    modifier = Modifier.size(18.dp)
                )
                Spacer(modifier = Modifier.width(6.dp))
                Text(stringResource(R.string.receipt_history_open_reprint_cta))
            }
        }
    }
}

@Composable
internal fun ReceiptPermissionDeniedCard(
    message: String,
    modifier: Modifier = Modifier
) {
    val semantic = LaundryTheme.colors
    Surface(
        shape = LaundryTheme.shapes.card,
        color = semantic.errorContainer.copy(alpha = 0.6f),
        border = BorderStroke(1.dp, semantic.error.copy(alpha = 0.3f)),
        modifier = modifier.fillMaxWidth()
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(12.dp),
            verticalAlignment = Alignment.Top,
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Icon(
                imageVector = Icons.Outlined.Lock,
                contentDescription = stringResource(R.string.receipt_permission_denied_title),
                tint = semantic.onErrorContainer,
                modifier = Modifier.size(20.dp)
            )
            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(
                    text = stringResource(R.string.receipt_permission_denied_title),
                    style = MaterialTheme.typography.titleSmall,
                    color = semantic.onErrorContainer
                )
                Text(
                    text = message,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurface
                )
            }
        }
    }
}

@Composable
internal fun ReceiptFeedbackBanner(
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
                    contentDescription = stringResource(R.string.dialog_close),
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(18.dp)
                )
            }
        }
    }
}
