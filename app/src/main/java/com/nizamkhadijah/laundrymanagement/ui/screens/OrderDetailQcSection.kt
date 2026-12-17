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
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.Rule
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.CheckCircle
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.outlined.ErrorOutline
import androidx.compose.material.icons.outlined.Inventory2
import androidx.compose.material.icons.outlined.Lock
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material.icons.outlined.Verified
import androidx.compose.material.icons.outlined.WarningAmber
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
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
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.nizamkhadijah.laundrymanagement.R
import com.nizamkhadijah.laundrymanagement.domain.order.OrderDetail
import com.nizamkhadijah.laundrymanagement.domain.order.OrderDetailItem
import com.nizamkhadijah.laundrymanagement.domain.order.OrderStatus
import com.nizamkhadijah.laundrymanagement.domain.production.PackingGateBlocker
import com.nizamkhadijah.laundrymanagement.domain.production.PackingGateBlockerType
import com.nizamkhadijah.laundrymanagement.domain.production.QcFindingResolutionStatus
import com.nizamkhadijah.laundrymanagement.domain.production.QcFindingSeverity
import com.nizamkhadijah.laundrymanagement.domain.production.QcFindingType
import com.nizamkhadijah.laundrymanagement.domain.production.QualityCheckFindingModel
import com.nizamkhadijah.laundrymanagement.domain.production.QualityCheckModel
import com.nizamkhadijah.laundrymanagement.domain.production.QualityCheckStatus
import com.nizamkhadijah.laundrymanagement.ui.components.StatusIndicator
import com.nizamkhadijah.laundrymanagement.ui.components.StatusTone
import com.nizamkhadijah.laundrymanagement.ui.theme.LaundryTheme
import com.nizamkhadijah.laundrymanagement.ui.util.M2Formatting
import com.nizamkhadijah.laundrymanagement.ui.viewmodel.OrderCreationUiState
import com.nizamkhadijah.laundrymanagement.ui.viewmodel.QcDraftFindingUiState
import com.nizamkhadijah.laundrymanagement.ui.viewmodel.QcFindingActionDialogState
import com.nizamkhadijah.laundrymanagement.ui.viewmodel.QcFindingActionType
import com.nizamkhadijah.laundrymanagement.ui.viewmodel.QcRecordDialogState

@Composable
internal fun QualityControlPerItemCard(
    detail: OrderDetail,
    uiState: OrderCreationUiState,
    onRetryQc: () -> Unit,
    onOpenRecordQc: (String) -> Unit,
    onOpenResolveFinding: (String, QualityCheckFindingModel) -> Unit,
    onOpenAcceptFinding: (String, QualityCheckFindingModel) -> Unit,
    onRetryFailedQcAction: () -> Unit,
    onDismissQcFeedback: () -> Unit
) {
    val semantic = LaundryTheme.colors
    val effectiveOrderStatus = uiState.productionOrderStatus ?: detail.orderStatus
    val isOrderClosed = effectiveOrderStatus == OrderStatus.CANCELLED ||
        effectiveOrderStatus == OrderStatus.HANDED_OVER

    DetailSectionCard(
        title = stringResource(R.string.order_detail_section_qc),
        icon = Icons.AutoMirrored.Outlined.Rule,
        modifier = Modifier.testTag("order_detail_qc_card")
    ) {
        when {
            uiState.isQcLoading -> {
                QcLoadingBlock()
            }
            uiState.isQcPermissionDenied -> {
                QcPermissionDeniedBlock()
            }
            uiState.qcLoadError != null -> {
                QcLoadErrorBlock(
                    message = uiState.qcLoadError,
                    onRetry = onRetryQc
                )
            }
            detail.items.isEmpty() -> {
                Text(
                    text = stringResource(R.string.order_detail_qc_empty_items),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            else -> {
                val checksByItemId = remember(uiState.qualityChecks) {
                    uiState.qualityChecks.groupBy { it.orderItemId }
                }
                Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    uiState.qcActionError?.let { errorMsg ->
                        QcActionErrorBanner(
                            message = errorMsg,
                            canRetry = uiState.lastFailedQcAction != null &&
                                !uiState.isQcSubmitting &&
                                uiState.mutatingFindingId == null &&
                                !uiState.isConfirmingPacking,
                            onRetry = onRetryFailedQcAction,
                            onDismiss = onDismissQcFeedback
                        )
                    }
                    uiState.qcActionSuccessMessage?.let { successMsg ->
                        QcActionSuccessBanner(
                            message = successMsg,
                            onDismiss = onDismissQcFeedback
                        )
                    }

                    detail.items.forEachIndexed { index, item ->
                        if (index > 0) {
                            HorizontalDivider(color = semantic.divider)
                        }
                        val itemChecks = checksByItemId[item.id].orEmpty()
                            .sortedWith(
                                compareBy<QualityCheckModel> { it.attemptNumber }
                                    .thenBy { it.checkedAt }
                                    .thenBy { it.id }
                            )
                        QcOrderItemBlock(
                            index = index + 1,
                            item = item,
                            checks = itemChecks,
                            canRecordQc = uiState.canRecordQc,
                            canResolveFinding = uiState.canResolveQcFinding,
                            canAcceptFinding = uiState.canAcceptQcFinding,
                            isOrderClosed = isOrderClosed,
                            isMutationBusy = uiState.isQcSubmitting ||
                                uiState.mutatingFindingId != null ||
                                uiState.isConfirmingPacking,
                            mutatingFindingId = uiState.mutatingFindingId,
                            onOpenRecordQc = { onOpenRecordQc(item.id) },
                            onOpenResolveFinding = { finding -> onOpenResolveFinding(item.id, finding) },
                            onOpenAcceptFinding = { finding -> onOpenAcceptFinding(item.id, finding) }
                        )
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun QcOrderItemBlock(
    index: Int,
    item: OrderDetailItem,
    checks: List<QualityCheckModel>,
    canRecordQc: Boolean,
    canResolveFinding: Boolean,
    canAcceptFinding: Boolean,
    isOrderClosed: Boolean,
    isMutationBusy: Boolean,
    mutatingFindingId: String?,
    onOpenRecordQc: () -> Unit,
    onOpenResolveFinding: (QualityCheckFindingModel) -> Unit,
    onOpenAcceptFinding: (QualityCheckFindingModel) -> Unit
) {
    val semantic = LaundryTheme.colors
    val latestCheck = checks.lastOrNull()
    val allFindings = remember(checks) { checks.flatMap { it.findings } }
    val openFindingCount = remember(allFindings) {
        allFindings.count { it.resolutionStatus == QcFindingResolutionStatus.OPEN }
    }
    val completedFindingCount = remember(allFindings) {
        allFindings.count {
            it.resolutionStatus == QcFindingResolutionStatus.RESOLVED ||
                it.resolutionStatus == QcFindingResolutionStatus.ACCEPTED
        }
    }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .testTag("order_detail_qc_item_${item.id}"),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.Top
        ) {
            Column(
                modifier = Modifier
                    .weight(1f)
                    .padding(end = 8.dp),
                verticalArrangement = Arrangement.spacedBy(2.dp)
            ) {
                Text(
                    text = "$index. ${item.serviceNameSnapshot}",
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.onSurface
                )
                val qtySummary = item.actualWeightGrams?.let { grams ->
                    "${formatGramsAsKg(grams.toLong())} kg ($grams g)"
                } ?: "${item.quantity} ${item.unitCodeSnapshot.labelId}"
                val subtitle = listOfNotNull(
                    item.variantNameSnapshot?.takeIf { it.isNotBlank() },
                    qtySummary
                ).joinToString(" • ")
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }

            if (canRecordQc && !isOrderClosed) {
                FilledTonalButton(
                    onClick = onOpenRecordQc,
                    enabled = !isMutationBusy,
                    shape = LaundryTheme.shapes.button,
                    modifier = Modifier
                        .heightIn(min = 48.dp)
                        .minimumInteractiveComponentSize()
                        .testTag("order_detail_qc_record_button_${item.id}")
                ) {
                    Text(
                        text = if (latestCheck == null) {
                            stringResource(R.string.order_detail_qc_record_cta)
                        } else {
                            stringResource(R.string.order_detail_qc_record_again_cta)
                        }
                    )
                }
            }
        }

        FlowRow(
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            val (qcLabel, qcTone) = when (latestCheck?.checkStatus) {
                null -> stringResource(R.string.order_detail_qc_status_uninspected) to StatusTone.NEUTRAL
                QualityCheckStatus.PASS -> stringResource(R.string.order_detail_qc_status_pass) to StatusTone.SUCCESS
                QualityCheckStatus.FAIL -> stringResource(R.string.order_detail_qc_status_fail) to StatusTone.ERROR
            }
            StatusIndicator(
                label = qcLabel,
                tone = qcTone,
                modifier = Modifier.testTag("order_detail_qc_item_status_${item.id}")
            )

            if (allFindings.isNotEmpty()) {
                StatusIndicator(
                    label = stringResource(R.string.order_detail_qc_has_findings, allFindings.size),
                    tone = StatusTone.INFO,
                    modifier = Modifier.testTag("order_detail_qc_item_has_findings_${item.id}")
                )
                if (openFindingCount > 0) {
                    StatusIndicator(
                        label = stringResource(R.string.order_detail_qc_findings_unresolved, openFindingCount),
                        tone = StatusTone.WARNING,
                        modifier = Modifier.testTag("order_detail_qc_item_findings_summary_${item.id}")
                    )
                } else if (completedFindingCount > 0) {
                    StatusIndicator(
                        label = stringResource(R.string.order_detail_qc_findings_resolved),
                        tone = StatusTone.SUCCESS,
                        modifier = Modifier.testTag("order_detail_qc_item_findings_summary_${item.id}")
                    )
                }
            }
        }

        if (checks.isNotEmpty()) {
            Text(
                text = stringResource(R.string.order_detail_qc_history_count, checks.size),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )

            checks.asReversed().forEach { check ->
                Surface(
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("order_detail_qc_check_${check.id}"),
                    shape = LaundryTheme.shapes.card,
                    color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.28f),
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
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = stringResource(
                                    R.string.order_detail_qc_attempt_label,
                                    check.attemptNumber,
                                    M2Formatting.formatTimestamp(check.checkedAt)
                                ),
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.onSurface,
                                modifier = Modifier
                                    .weight(1f)
                                    .padding(end = 8.dp)
                            )
                            StatusIndicator(
                                label = if (check.checkStatus == QualityCheckStatus.PASS) {
                                    stringResource(R.string.order_detail_qc_status_pass)
                                } else {
                                    stringResource(R.string.order_detail_qc_status_fail)
                                },
                                tone = if (check.checkStatus == QualityCheckStatus.PASS) {
                                    StatusTone.SUCCESS
                                } else {
                                    StatusTone.ERROR
                                }
                            )
                        }

                        check.notes?.takeIf { it.isNotBlank() }?.let { note ->
                            Text(
                                text = stringResource(R.string.order_detail_qc_notes_label, note),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }

                        if (check.findings.isEmpty()) {
                            Text(
                                text = stringResource(R.string.order_detail_qc_no_findings_for_attempt),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        } else {
                            check.findings.forEach { finding ->
                                QcFindingRow(
                                    finding = finding,
                                    canResolveFinding = canResolveFinding,
                                    canAcceptFinding = canAcceptFinding,
                                    isOrderClosed = isOrderClosed,
                                    isMutationBusy = isMutationBusy,
                                    isThisFindingMutating = mutatingFindingId == finding.id,
                                    onResolve = { onOpenResolveFinding(finding) },
                                    onAccept = { onOpenAcceptFinding(finding) }
                                )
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
private fun QcFindingRow(
    finding: QualityCheckFindingModel,
    canResolveFinding: Boolean,
    canAcceptFinding: Boolean,
    isOrderClosed: Boolean,
    isMutationBusy: Boolean,
    isThisFindingMutating: Boolean,
    onResolve: () -> Unit,
    onAccept: () -> Unit
) {
    val semantic = LaundryTheme.colors
    val isOpen = finding.resolutionStatus == QcFindingResolutionStatus.OPEN
    val containerColor = if (isOpen) {
        semantic.warningContainer.copy(alpha = 0.25f)
    } else {
        MaterialTheme.colorScheme.surface
    }

    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .testTag("order_detail_qc_finding_${finding.id}"),
        shape = LaundryTheme.shapes.card,
        color = containerColor,
        border = BorderStroke(1.dp, semantic.divider)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(10.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                StatusIndicator(
                    label = finding.findingCode,
                    tone = StatusTone.NEUTRAL
                )
                StatusIndicator(
                    label = findingTypeLabel(finding.findingType),
                    tone = StatusTone.INFO
                )
                StatusIndicator(
                    label = findingSeverityLabel(finding.severity),
                    tone = findingSeverityTone(finding.severity)
                )
                StatusIndicator(
                    label = findingResolutionLabel(finding.resolutionStatus),
                    tone = findingResolutionTone(finding.resolutionStatus),
                    modifier = Modifier.testTag("order_detail_qc_finding_status_${finding.id}")
                )
            }

            Text(
                text = finding.description,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurface
            )

            finding.resolutionNotes?.takeIf { it.isNotBlank() }?.let { resNote ->
                Text(
                    text = stringResource(R.string.order_detail_qc_finding_resolution_note, resNote),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }

            if (isOpen && !isOrderClosed && (canResolveFinding || canAcceptFinding)) {
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    if (canResolveFinding) {
                        OutlinedButton(
                            onClick = onResolve,
                            enabled = !isMutationBusy,
                            shape = LaundryTheme.shapes.button,
                            modifier = Modifier
                                .heightIn(min = 48.dp)
                                .minimumInteractiveComponentSize()
                                .testTag("order_detail_qc_finding_resolve_${finding.id}")
                        ) {
                            if (isThisFindingMutating) {
                                CircularProgressIndicator(
                                    strokeWidth = 2.dp,
                                    modifier = Modifier.size(16.dp)
                                )
                                Spacer(modifier = Modifier.width(6.dp))
                                Text(stringResource(R.string.order_detail_qc_finding_resolving))
                            } else {
                                Text(stringResource(R.string.order_detail_qc_finding_resolve_cta))
                            }
                        }
                    }
                    if (canAcceptFinding) {
                        FilledTonalButton(
                            onClick = onAccept,
                            enabled = !isMutationBusy,
                            shape = LaundryTheme.shapes.button,
                            modifier = Modifier
                                .heightIn(min = 48.dp)
                                .minimumInteractiveComponentSize()
                                .testTag("order_detail_qc_finding_accept_${finding.id}")
                        ) {
                            Text(stringResource(R.string.order_detail_qc_finding_accept_cta))
                        }
                    }
                }
            }
        }
    }
}

@Composable
internal fun OrderPackingReadinessCard(
    detail: OrderDetail,
    uiState: OrderCreationUiState,
    onConfirmPackingReady: () -> Unit
) {
    val semantic = LaundryTheme.colors
    val effectiveOrderStatus = uiState.productionOrderStatus ?: detail.orderStatus
    val isReadyForPacking = effectiveOrderStatus == OrderStatus.READY_FOR_HANDOVER ||
        effectiveOrderStatus == OrderStatus.PARTIALLY_HANDED_OVER ||
        effectiveOrderStatus == OrderStatus.HANDED_OVER
    val isClosedOrder = effectiveOrderStatus == OrderStatus.CANCELLED ||
        effectiveOrderStatus == OrderStatus.HANDED_OVER

    DetailSectionCard(
        title = stringResource(R.string.order_detail_section_packing),
        icon = Icons.Outlined.Inventory2,
        modifier = Modifier.testTag("order_detail_packing_card")
    ) {
        StatusIndicator(
            label = if (isReadyForPacking) {
                stringResource(R.string.order_detail_packing_ready_badge)
            } else {
                stringResource(R.string.order_detail_packing_not_ready_badge)
            },
            tone = if (isReadyForPacking) StatusTone.SUCCESS else StatusTone.NEUTRAL,
            modifier = Modifier.testTag("order_detail_packing_ready_badge")
        )

        when {
            effectiveOrderStatus == OrderStatus.READY_FOR_HANDOVER -> {
                Text(
                    text = stringResource(R.string.order_detail_packing_ready_desc),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            isClosedOrder || effectiveOrderStatus == OrderStatus.PARTIALLY_HANDED_OVER -> {
                Text(
                    text = stringResource(
                        R.string.order_detail_packing_closed_desc,
                        orderStatusLabel(effectiveOrderStatus)
                    ),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            else -> {
                Text(
                    text = stringResource(R.string.order_detail_packing_pending_desc),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )

                if (uiState.packingGateBlockers.isNotEmpty() || uiState.packingGateErrorMessage != null) {
                    Surface(
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("order_detail_packing_gate_rejected"),
                        shape = LaundryTheme.shapes.card,
                        color = semantic.warningContainer.copy(alpha = 0.45f),
                        border = BorderStroke(1.dp, semantic.warning.copy(alpha = 0.35f))
                    ) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(LaundryTheme.spacing.sm),
                            verticalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Outlined.WarningAmber,
                                    contentDescription = stringResource(R.string.cd_state_icon),
                                    tint = semantic.onWarningContainer,
                                    modifier = Modifier.size(20.dp)
                                )
                                Text(
                                    text = stringResource(R.string.order_detail_packing_gate_rejected_title),
                                    style = MaterialTheme.typography.titleSmall,
                                    color = MaterialTheme.colorScheme.onSurface
                                )
                            }
                            uiState.packingGateBlockers.forEach { blocker ->
                                PackingBlockerItemRow(blocker = blocker)
                            }
                            if (uiState.packingGateBlockers.isEmpty() && uiState.packingGateErrorMessage != null) {
                                Text(
                                    text = uiState.packingGateErrorMessage,
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                    }
                }

                if (uiState.canConfirmPacking) {
                    Button(
                        onClick = onConfirmPackingReady,
                        enabled = !uiState.isConfirmingPacking && !uiState.isQcSubmitting && uiState.mutatingFindingId == null,
                        shape = LaundryTheme.shapes.button,
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 48.dp)
                            .minimumInteractiveComponentSize()
                            .testTag("order_detail_packing_confirm_button")
                    ) {
                        if (uiState.isConfirmingPacking) {
                            CircularProgressIndicator(
                                strokeWidth = 2.dp,
                                color = MaterialTheme.colorScheme.onPrimary,
                                modifier = Modifier.size(18.dp)
                            )
                            Spacer(modifier = Modifier.width(8.dp))
                            Text(stringResource(R.string.order_detail_packing_confirming))
                        } else {
                            Icon(
                                imageVector = Icons.Outlined.Verified,
                                contentDescription = null,
                                modifier = Modifier.size(18.dp)
                            )
                            Spacer(modifier = Modifier.width(8.dp))
                            Text(stringResource(R.string.order_detail_packing_confirm_cta))
                        }
                    }
                } else if (!uiState.isQcLoading && !uiState.isQcPermissionDenied) {
                    Text(
                        text = stringResource(R.string.order_detail_packing_no_permission_hint),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        }
    }
}

@Composable
private fun PackingBlockerItemRow(blocker: PackingGateBlocker) {
    val label = when (blocker.type) {
        PackingGateBlockerType.ORDER_NOT_ACTIVE ->
            stringResource(R.string.order_detail_packing_blocker_order_not_active)
        PackingGateBlockerType.INCOMPLETE_REQUIRED_STAGES ->
            stringResource(R.string.order_detail_packing_blocker_incomplete_stages)
        PackingGateBlockerType.OPEN_QC_FINDINGS ->
            stringResource(R.string.order_detail_packing_blocker_open_findings)
        PackingGateBlockerType.UNRESOLVED_QC_FAIL ->
            stringResource(R.string.order_detail_packing_blocker_unresolved_fail)
        PackingGateBlockerType.ACTIVE_REWORK_JOBS ->
            stringResource(R.string.order_detail_packing_blocker_active_rework)
        PackingGateBlockerType.BLOCKING_INCIDENTS ->
            stringResource(R.string.order_detail_packing_blocker_incidents)
    }
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .testTag("order_detail_packing_blocker_${blocker.type.name.lowercase()}"),
        verticalArrangement = Arrangement.spacedBy(2.dp)
    ) {
        Text(
            text = "• $label (${blocker.count})",
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onSurface
        )
        Text(
            text = blocker.detail,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun QcRecordDialog(
    dialog: QcRecordDialogState,
    isSubmitting: Boolean,
    onDismiss: () -> Unit,
    onSelectStatus: (QualityCheckStatus) -> Unit,
    onNotesChange: (String) -> Unit,
    onAddFinding: () -> Unit,
    onRemoveFinding: (String) -> Unit,
    onUpdateFindingCode: (String, String) -> Unit,
    onUpdateFindingType: (String, QcFindingType) -> Unit,
    onUpdateFindingSeverity: (String, QcFindingSeverity) -> Unit,
    onUpdateFindingDescription: (String, String) -> Unit,
    onRegenerateIdempotencyKey: () -> Unit,
    onSubmit: () -> Unit
) {
    val semantic = LaundryTheme.colors
    AlertDialog(
        onDismissRequest = { if (!isSubmitting) onDismiss() },
        modifier = Modifier.testTag("qc_record_dialog"),
        title = {
            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(
                    text = stringResource(R.string.order_detail_qc_dialog_title),
                    style = MaterialTheme.typography.titleLarge
                )
                Text(
                    text = "${dialog.itemIndex}. ${dialog.itemTitle}",
                    style = MaterialTheme.typography.titleSmall,
                    color = MaterialTheme.colorScheme.primary
                )
                if (dialog.itemSubtitle.isNotBlank()) {
                    Text(
                        text = dialog.itemSubtitle,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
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
                Text(
                    text = stringResource(R.string.order_detail_qc_dialog_status_label),
                    style = MaterialTheme.typography.titleSmall
                )
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    FilterChip(
                        selected = dialog.checkStatus == QualityCheckStatus.PASS,
                        onClick = { if (!isSubmitting) onSelectStatus(QualityCheckStatus.PASS) },
                        label = { Text(stringResource(R.string.order_detail_qc_dialog_status_pass)) },
                        modifier = Modifier
                            .heightIn(min = 48.dp)
                            .testTag("qc_record_status_pass")
                    )
                    FilterChip(
                        selected = dialog.checkStatus == QualityCheckStatus.FAIL,
                        onClick = { if (!isSubmitting) onSelectStatus(QualityCheckStatus.FAIL) },
                        label = { Text(stringResource(R.string.order_detail_qc_dialog_status_fail)) },
                        modifier = Modifier
                            .heightIn(min = 48.dp)
                            .testTag("qc_record_status_fail")
                    )
                }

                OutlinedTextField(
                    value = dialog.notesInput,
                    onValueChange = onNotesChange,
                    enabled = !isSubmitting,
                    label = { Text(stringResource(R.string.order_detail_qc_dialog_notes_label)) },
                    placeholder = { Text(stringResource(R.string.order_detail_qc_dialog_notes_placeholder)) },
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("qc_record_notes_input"),
                    maxLines = 3
                )

                if (dialog.checkStatus == QualityCheckStatus.PASS && dialog.draftFindings.isEmpty()) {
                    Text(
                        text = stringResource(R.string.order_detail_qc_dialog_pass_rule_hint),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }

                if (dialog.checkStatus == QualityCheckStatus.FAIL || dialog.draftFindings.isNotEmpty()) {
                    HorizontalDivider(color = semantic.divider)
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = stringResource(R.string.order_detail_qc_dialog_findings_title),
                            style = MaterialTheme.typography.titleSmall,
                            modifier = Modifier.weight(1f)
                        )
                        OutlinedButton(
                            onClick = onAddFinding,
                            enabled = !isSubmitting,
                            shape = LaundryTheme.shapes.button,
                            modifier = Modifier
                                .heightIn(min = 48.dp)
                                .minimumInteractiveComponentSize()
                                .testTag("qc_record_add_finding_button")
                        ) {
                            Icon(
                                imageVector = Icons.Outlined.Add,
                                contentDescription = null,
                                modifier = Modifier.size(16.dp)
                            )
                            Spacer(modifier = Modifier.width(4.dp))
                            Text(stringResource(R.string.order_detail_qc_dialog_add_finding))
                        }
                    }

                    dialog.draftFindings.forEachIndexed { idx, draft ->
                        DraftFindingEditorCard(
                            index = idx + 1,
                            draft = draft,
                            enabled = !isSubmitting,
                            onRemove = { onRemoveFinding(draft.draftId) },
                            onCodeChange = { onUpdateFindingCode(draft.draftId, it) },
                            onTypeChange = { onUpdateFindingType(draft.draftId, it) },
                            onSeverityChange = { onUpdateFindingSeverity(draft.draftId, it) },
                            onDescriptionChange = { onUpdateFindingDescription(draft.draftId, it) }
                        )
                    }
                }

                dialog.validationError?.let { errorMsg ->
                    Surface(
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("qc_record_validation_error"),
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
                                    onClick = onRegenerateIdempotencyKey,
                                    enabled = !isSubmitting,
                                    shape = LaundryTheme.shapes.button,
                                    modifier = Modifier
                                        .heightIn(min = 48.dp)
                                        .minimumInteractiveComponentSize()
                                        .testTag("qc_record_regen_key_button")
                                ) {
                                    Text(stringResource(R.string.order_detail_qc_dialog_regen_key))
                                }
                            }
                        }
                    }
                }
            }
        },
        confirmButton = {
            Button(
                onClick = onSubmit,
                enabled = !isSubmitting && !dialog.isIdempotencyConflict,
                shape = LaundryTheme.shapes.button,
                modifier = Modifier
                    .heightIn(min = 48.dp)
                    .minimumInteractiveComponentSize()
                    .testTag("qc_record_submit_button")
            ) {
                if (isSubmitting) {
                    CircularProgressIndicator(
                        strokeWidth = 2.dp,
                        color = MaterialTheme.colorScheme.onPrimary,
                        modifier = Modifier.size(16.dp)
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(stringResource(R.string.order_detail_qc_dialog_submitting))
                } else {
                    Text(stringResource(R.string.order_detail_qc_dialog_submit))
                }
            }
        },
        dismissButton = {
            TextButton(
                onClick = onDismiss,
                enabled = !isSubmitting,
                modifier = Modifier
                    .heightIn(min = 48.dp)
                    .minimumInteractiveComponentSize()
                    .testTag("qc_record_cancel_button")
            ) {
                Text(stringResource(R.string.order_detail_qc_dialog_cancel))
            }
        }
    )
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun DraftFindingEditorCard(
    index: Int,
    draft: QcDraftFindingUiState,
    enabled: Boolean,
    onRemove: () -> Unit,
    onCodeChange: (String) -> Unit,
    onTypeChange: (QcFindingType) -> Unit,
    onSeverityChange: (QcFindingSeverity) -> Unit,
    onDescriptionChange: (String) -> Unit
) {
    val semantic = LaundryTheme.colors
    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .testTag("qc_record_draft_finding_${draft.draftId}"),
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
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "Temuan #$index",
                    style = MaterialTheme.typography.titleSmall
                )
                IconButton(
                    onClick = onRemove,
                    enabled = enabled,
                    modifier = Modifier
                        .minimumInteractiveComponentSize()
                        .testTag("qc_record_finding_remove_${draft.draftId}")
                ) {
                    Icon(
                        imageVector = Icons.Outlined.DeleteOutline,
                        contentDescription = stringResource(R.string.order_detail_qc_dialog_remove_finding_cd),
                        modifier = Modifier.size(20.dp)
                    )
                }
            }

            OutlinedTextField(
                value = draft.findingCode,
                onValueChange = onCodeChange,
                enabled = enabled,
                singleLine = true,
                label = { Text(stringResource(R.string.order_detail_qc_dialog_finding_code_label)) },
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("qc_record_finding_code_${draft.draftId}")
            )

            Text(
                text = stringResource(R.string.order_detail_qc_dialog_finding_type_label),
                style = MaterialTheme.typography.labelMedium
            )
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                QcFindingType.entries.forEach { type ->
                    FilterChip(
                        selected = draft.findingType == type,
                        onClick = { if (enabled) onTypeChange(type) },
                        label = { Text(findingTypeLabel(type)) },
                        modifier = Modifier
                            .heightIn(min = 48.dp)
                            .testTag("qc_record_finding_type_${draft.draftId}_${type.name.lowercase()}")
                    )
                }
            }

            Text(
                text = stringResource(R.string.order_detail_qc_dialog_finding_severity_label),
                style = MaterialTheme.typography.labelMedium
            )
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                QcFindingSeverity.entries.forEach { severity ->
                    FilterChip(
                        selected = draft.severity == severity,
                        onClick = { if (enabled) onSeverityChange(severity) },
                        label = { Text(findingSeverityLabel(severity)) },
                        modifier = Modifier
                            .heightIn(min = 48.dp)
                            .testTag("qc_record_finding_severity_${draft.draftId}_${severity.name.lowercase()}")
                    )
                }
            }

            OutlinedTextField(
                value = draft.description,
                onValueChange = onDescriptionChange,
                enabled = enabled,
                label = { Text(stringResource(R.string.order_detail_qc_dialog_finding_desc_label)) },
                placeholder = { Text(stringResource(R.string.order_detail_qc_dialog_finding_desc_placeholder)) },
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("qc_record_finding_desc_${draft.draftId}"),
                maxLines = 3
            )
        }
    }
}

@Composable
internal fun QcFindingActionDialog(
    dialog: QcFindingActionDialogState,
    isMutating: Boolean,
    onDismiss: () -> Unit,
    onNotesChange: (String) -> Unit,
    onSubmit: () -> Unit
) {
    val semantic = LaundryTheme.colors
    val isResolve = dialog.actionType == QcFindingActionType.RESOLVE
    AlertDialog(
        onDismissRequest = { if (!isMutating) onDismiss() },
        modifier = Modifier.testTag("qc_finding_action_dialog"),
        title = {
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(
                    text = if (isResolve) {
                        stringResource(R.string.order_detail_qc_finding_dialog_resolve_title)
                    } else {
                        stringResource(R.string.order_detail_qc_finding_dialog_accept_title)
                    },
                    style = MaterialTheme.typography.titleLarge
                )
                Text(
                    text = "${dialog.findingCode} — ${dialog.findingDescription}",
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
                OutlinedTextField(
                    value = dialog.notesInput,
                    onValueChange = onNotesChange,
                    enabled = !isMutating,
                    label = {
                        Text(
                            if (isResolve) {
                                stringResource(R.string.order_detail_qc_finding_dialog_resolve_notes_label)
                            } else {
                                stringResource(R.string.order_detail_qc_finding_dialog_accept_notes_label)
                            }
                        )
                    },
                    placeholder = {
                        Text(stringResource(R.string.order_detail_qc_finding_dialog_notes_placeholder))
                    },
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("qc_finding_action_notes_input"),
                    maxLines = 4
                )

                dialog.validationError?.let { errorMsg ->
                    Surface(
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("qc_finding_action_validation_error"),
                        shape = LaundryTheme.shapes.card,
                        color = semantic.errorContainer.copy(alpha = 0.55f),
                        border = BorderStroke(1.dp, semantic.error.copy(alpha = 0.30f))
                    ) {
                        Text(
                            text = errorMsg,
                            style = MaterialTheme.typography.bodySmall,
                            color = semantic.onErrorContainer,
                            modifier = Modifier.padding(10.dp)
                        )
                    }
                }
            }
        },
        confirmButton = {
            Button(
                onClick = onSubmit,
                enabled = !isMutating,
                shape = LaundryTheme.shapes.button,
                modifier = Modifier
                    .heightIn(min = 48.dp)
                    .minimumInteractiveComponentSize()
                    .testTag("qc_finding_action_submit_button")
            ) {
                if (isMutating) {
                    CircularProgressIndicator(
                        strokeWidth = 2.dp,
                        color = MaterialTheme.colorScheme.onPrimary,
                        modifier = Modifier.size(16.dp)
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(stringResource(R.string.order_detail_qc_finding_resolving))
                } else {
                    Text(
                        if (isResolve) {
                            stringResource(R.string.order_detail_qc_finding_dialog_submit_resolve)
                        } else {
                            stringResource(R.string.order_detail_qc_finding_dialog_submit_accept)
                        }
                    )
                }
            }
        },
        dismissButton = {
            TextButton(
                onClick = onDismiss,
                enabled = !isMutating,
                modifier = Modifier
                    .heightIn(min = 48.dp)
                    .minimumInteractiveComponentSize()
                    .testTag("qc_finding_action_cancel_button")
            ) {
                Text(stringResource(R.string.order_detail_qc_dialog_cancel))
            }
        }
    )
}

@Composable
private fun QcActionErrorBanner(
    message: String,
    canRetry: Boolean,
    onRetry: () -> Unit,
    onDismiss: () -> Unit
) {
    val semantic = LaundryTheme.colors
    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .testTag("order_detail_qc_action_error"),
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
                        text = stringResource(R.string.order_detail_qc_action_error_title),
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
                        .testTag("order_detail_qc_action_error_dismiss")
                ) {
                    Icon(
                        imageVector = Icons.Outlined.Close,
                        contentDescription = stringResource(R.string.order_detail_qc_action_dismiss_cd),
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
                        .testTag("order_detail_qc_action_retry_button")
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
private fun QcActionSuccessBanner(
    message: String,
    onDismiss: () -> Unit
) {
    val semantic = LaundryTheme.colors
    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .testTag("order_detail_qc_action_success"),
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
                    .testTag("order_detail_qc_action_success_dismiss")
            ) {
                Icon(
                    imageVector = Icons.Outlined.Close,
                    contentDescription = stringResource(R.string.order_detail_qc_action_dismiss_cd),
                    modifier = Modifier.size(18.dp)
                )
            }
        }
    }
}

@Composable
private fun QcLoadingBlock() {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 8.dp)
            .testTag("order_detail_qc_loading"),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        CircularProgressIndicator(
            strokeWidth = 2.5.dp,
            modifier = Modifier.size(22.dp)
        )
        Text(
            text = stringResource(R.string.order_detail_qc_loading),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
    }
}

@Composable
private fun QcPermissionDeniedBlock() {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 6.dp)
            .testTag("order_detail_qc_permission_denied"),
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
                text = stringResource(R.string.order_detail_qc_permission_title),
                style = MaterialTheme.typography.titleSmall,
                color = MaterialTheme.colorScheme.onSurface
            )
            Text(
                text = stringResource(R.string.order_detail_qc_permission_desc),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}

@Composable
private fun QcLoadErrorBlock(
    message: String,
    onRetry: () -> Unit
) {
    val semantic = LaundryTheme.colors
    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .testTag("order_detail_qc_error"),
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
                    text = stringResource(R.string.order_detail_qc_error_title),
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
                    .testTag("order_detail_qc_retry_button")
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

@Composable
private fun findingTypeLabel(type: QcFindingType): String = when (type) {
    QcFindingType.STAIN -> stringResource(R.string.order_detail_qc_finding_type_stain)
    QcFindingType.DAMAGE -> stringResource(R.string.order_detail_qc_finding_type_damage)
    QcFindingType.COLOR -> stringResource(R.string.order_detail_qc_finding_type_color)
    QcFindingType.ODOR -> stringResource(R.string.order_detail_qc_finding_type_odor)
    QcFindingType.OTHER -> stringResource(R.string.order_detail_qc_finding_type_other)
}

@Composable
private fun findingSeverityLabel(severity: QcFindingSeverity): String = when (severity) {
    QcFindingSeverity.LOW -> stringResource(R.string.order_detail_qc_severity_low)
    QcFindingSeverity.MEDIUM -> stringResource(R.string.order_detail_qc_severity_medium)
    QcFindingSeverity.HIGH -> stringResource(R.string.order_detail_qc_severity_high)
}

private fun findingSeverityTone(severity: QcFindingSeverity): StatusTone = when (severity) {
    QcFindingSeverity.LOW -> StatusTone.INFO
    QcFindingSeverity.MEDIUM -> StatusTone.WARNING
    QcFindingSeverity.HIGH -> StatusTone.ERROR
}

@Composable
private fun findingResolutionLabel(status: QcFindingResolutionStatus): String = when (status) {
    QcFindingResolutionStatus.OPEN -> stringResource(R.string.order_detail_qc_finding_status_open)
    QcFindingResolutionStatus.RESOLVED -> stringResource(R.string.order_detail_qc_finding_status_resolved)
    QcFindingResolutionStatus.ACCEPTED -> stringResource(R.string.order_detail_qc_finding_status_accepted)
}

private fun findingResolutionTone(status: QcFindingResolutionStatus): StatusTone = when (status) {
    QcFindingResolutionStatus.OPEN -> StatusTone.WARNING
    QcFindingResolutionStatus.RESOLVED -> StatusTone.SUCCESS
    QcFindingResolutionStatus.ACCEPTED -> StatusTone.INFO
}
