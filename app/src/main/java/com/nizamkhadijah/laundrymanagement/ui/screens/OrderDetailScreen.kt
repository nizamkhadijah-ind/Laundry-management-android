package com.nizamkhadijah.laundrymanagement.ui.screens

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.outlined.Description
import androidx.compose.material.icons.outlined.LocalLaundryService
import androidx.compose.material.icons.outlined.PersonOutline
import androidx.compose.material.icons.outlined.ReceiptLong
import androidx.compose.material.icons.outlined.Schedule
import androidx.compose.material.icons.outlined.SearchOff
import androidx.compose.material.icons.outlined.Tune
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.nizamkhadijah.laundrymanagement.R
import com.nizamkhadijah.laundrymanagement.domain.order.OrderAdjustmentCalculationType
import com.nizamkhadijah.laundrymanagement.domain.order.OrderAdjustmentDirection
import com.nizamkhadijah.laundrymanagement.domain.order.OrderAdjustmentType
import com.nizamkhadijah.laundrymanagement.domain.order.OrderDetail
import com.nizamkhadijah.laundrymanagement.domain.order.OrderDetailAdjustment
import com.nizamkhadijah.laundrymanagement.domain.order.OrderDetailItem
import com.nizamkhadijah.laundrymanagement.domain.order.OrderStatus
import com.nizamkhadijah.laundrymanagement.domain.order.PaymentStatus
import com.nizamkhadijah.laundrymanagement.ui.components.EmptyStateCard
import com.nizamkhadijah.laundrymanagement.ui.components.ErrorStateCard
import com.nizamkhadijah.laundrymanagement.ui.components.LoadingStateCard
import com.nizamkhadijah.laundrymanagement.ui.components.StatusIndicator
import com.nizamkhadijah.laundrymanagement.ui.components.StatusTone
import com.nizamkhadijah.laundrymanagement.ui.navigation.OrderCreationUiActions
import com.nizamkhadijah.laundrymanagement.ui.navigation.ReceiptUiActions
import com.nizamkhadijah.laundrymanagement.ui.theme.LaundryTheme
import com.nizamkhadijah.laundrymanagement.ui.util.M2Formatting
import com.nizamkhadijah.laundrymanagement.ui.viewmodel.OrderCreationUiState
import com.nizamkhadijah.laundrymanagement.ui.viewmodel.OrderExtendedPaymentActions
import com.nizamkhadijah.laundrymanagement.ui.viewmodel.OrderExtendedPaymentUiState
import com.nizamkhadijah.laundrymanagement.ui.viewmodel.ReceiptUiState

@Composable
fun OrderDetailScreen(
    uiState: OrderCreationUiState,
    onBack: () -> Unit,
    onRetry: () -> Unit,
    modifier: Modifier = Modifier,
    onRetryProduction: () -> Unit = {},
    onStartProductionStage: (String) -> Unit = {},
    onCompleteProductionStage: (String) -> Unit = {},
    onRetryFailedProductionStageAction: () -> Unit = {},
    onDismissProductionActionFeedback: () -> Unit = {},
    qcActions: OrderCreationUiActions = OrderCreationUiActions(),
    receiptUiState: ReceiptUiState = ReceiptUiState(),
    receiptUiActions: ReceiptUiActions = ReceiptUiActions(),
    orderExtendedPaymentUiState: OrderExtendedPaymentUiState = OrderExtendedPaymentUiState(),
    orderExtendedPaymentActions: OrderExtendedPaymentActions = OrderExtendedPaymentActions()
) {
    BackHandler(enabled = uiState.isOrderDetailVisible && !uiState.isCreatingOrder) {
        onBack()
    }

    BoxWithConstraints(
        modifier = modifier.fillMaxSize(),
        contentAlignment = Alignment.TopCenter
    ) {
        val isWideTablet = maxWidth >= 840.dp

        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .widthIn(max = 1040.dp)
                .testTag("order_detail_screen"),
            contentPadding = PaddingValues(
                horizontal = if (isWideTablet) 24.dp else 16.dp,
                vertical = 18.dp
            ),
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            item(key = "order_detail_topbar") {
                OrderDetailTopBar(
                    detail = uiState.selectedOrderDetail,
                    onBack = onBack
                )
            }

            when {
                uiState.isOrderDetailLoading && uiState.selectedOrderDetail == null -> {
                    item(key = "order_detail_loading") {
                        Box(modifier = Modifier.testTag("order_detail_loading")) {
                            LoadingStateCard(message = stringResource(R.string.order_detail_loading))
                        }
                    }
                }
                uiState.isOrderDetailNotFound && uiState.selectedOrderDetail == null -> {
                    item(key = "order_detail_not_found") {
                        OrderNotFoundCard(onBack = onBack)
                    }
                }
                uiState.orderDetailError != null && uiState.selectedOrderDetail == null -> {
                    item(key = "order_detail_error") {
                        Box(modifier = Modifier.testTag("order_detail_error")) {
                            ErrorStateCard(
                                title = stringResource(R.string.order_detail_error_title),
                                description = uiState.orderDetailError,
                                retryLabel = stringResource(R.string.state_error_retry),
                                onRetry = onRetry
                            )
                        }
                    }
                }
                uiState.selectedOrderDetail == null -> {
                    item(key = "order_detail_empty") {
                        Box(modifier = Modifier.testTag("order_detail_empty")) {
                            EmptyStateCard(
                                title = stringResource(R.string.order_detail_empty_title),
                                description = stringResource(R.string.order_detail_empty_desc),
                                actionLabel = stringResource(R.string.order_detail_not_found_back),
                                onAction = onBack
                            )
                        }
                    }
                }
                else -> {
                    val detail = uiState.selectedOrderDetail
                    val showQcSection = uiState.isQcAvailable ||
                        uiState.isQcLoading ||
                        uiState.qcLoadError != null ||
                        uiState.isQcPermissionDenied ||
                        uiState.qualityChecks.isNotEmpty() ||
                        uiState.qcDataLoadedForOrderId != null ||
                        uiState.canRecordQc ||
                        uiState.canConfirmPacking ||
                        uiState.packingGateBlockers.isNotEmpty() ||
                        uiState.qcActionError != null ||
                        uiState.qcActionSuccessMessage != null
                    val showHandoverSection = uiState.isHandoverAvailable ||
                        uiState.isHandoverLoading ||
                        uiState.handoverLoadError != null ||
                        uiState.isHandoverPermissionDenied ||
                        uiState.handovers.isNotEmpty() ||
                        uiState.itemRemaining.isNotEmpty() ||
                        uiState.handoverDataLoadedForOrderId != null ||
                        uiState.canExecuteHandover ||
                        uiState.canCancelHandover ||
                        uiState.handoverActionError != null ||
                        uiState.handoverActionSuccessMessage != null
                    val showPaymentSection = uiState.isPaymentAvailable ||
                        uiState.isPaymentSummaryLoading ||
                        uiState.paymentSummaryLoadError != null ||
                        uiState.isPaymentPermissionDenied ||
                        uiState.orderPaymentSummary != null ||
                        uiState.paymentActionError != null ||
                        uiState.paymentActionSuccessMessage != null
                    if (isWideTablet) {
                        item(key = "order_detail_tablet_body") {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(16.dp),
                                verticalAlignment = Alignment.Top
                            ) {
                                Column(
                                    modifier = Modifier.weight(1.2f),
                                    verticalArrangement = Arrangement.spacedBy(16.dp)
                                ) {
                                    CustomerInfoCard(detail = detail)
                                    ServiceItemsCard(detail = detail)
                                    ProductionProgressCard(
                                        detail = detail,
                                        uiState = uiState,
                                        onRetryProduction = onRetryProduction,
                                        onStartStage = onStartProductionStage,
                                        onCompleteStage = onCompleteProductionStage,
                                        onRetryFailedStageAction = onRetryFailedProductionStageAction,
                                        onDismissActionFeedback = onDismissProductionActionFeedback
                                    )
                                    if (showQcSection) {
                                        QualityControlPerItemCard(
                                            detail = detail,
                                            uiState = uiState,
                                            onRetryQc = qcActions.onRetryOrderQualityControl,
                                            onOpenRecordQc = qcActions.onOpenRecordQcDialog,
                                            onOpenResolveFinding = qcActions.onOpenResolveFindingDialog,
                                            onOpenAcceptFinding = qcActions.onOpenAcceptFindingDialog,
                                            onRetryFailedQcAction = qcActions.onRetryFailedQcAction,
                                            onDismissQcFeedback = qcActions.onDismissQcFeedback
                                        )
                                    }
                                    OrderAdjustmentsCard(detail = detail)
                                }
                                Column(
                                    modifier = Modifier.weight(0.95f),
                                    verticalArrangement = Arrangement.spacedBy(16.dp)
                                ) {
                                    if (showQcSection) {
                                        OrderPackingReadinessCard(
                                            detail = detail,
                                            uiState = uiState,
                                            onConfirmPackingReady = qcActions.onConfirmPackingReady
                                        )
                                    }
                                    if (showHandoverSection) {
                                        OrderHandoverCard(
                                            detail = detail,
                                            uiState = uiState,
                                            actions = qcActions
                                        )
                                    }
                                    CostSummaryCard(detail = detail)
                                    if (showPaymentSection) {
                                        OrderPaymentSummaryCard(
                                            detail = detail,
                                            uiState = uiState,
                                            actions = qcActions
                                        )
                                        OrderExtendedPaymentSection(
                                            outstandingAmount = uiState.orderPaymentSummary?.outstandingAmount ?: 0L,
                                            canRecordPayment = uiState.canShowReceivePaymentButton,
                                            extState = orderExtendedPaymentUiState,
                                            actions = orderExtendedPaymentActions
                                        )
                                    }
                                    OrderDetailReceiptCard(
                                        detail = detail,
                                        receiptUiState = receiptUiState,
                                        actions = receiptUiActions
                                    )
                                    OrderNotesCard(notes = detail.notes)
                                    OrderTimestampsCard(detail = detail)
                                }
                            }
                        }
                    } else {
                        item(key = "order_detail_customer") {
                            CustomerInfoCard(detail = detail)
                        }
                        item(key = "order_detail_items") {
                            ServiceItemsCard(detail = detail)
                        }
                        item(key = "order_detail_production") {
                            ProductionProgressCard(
                                detail = detail,
                                uiState = uiState,
                                onRetryProduction = onRetryProduction,
                                onStartStage = onStartProductionStage,
                                onCompleteStage = onCompleteProductionStage,
                                onRetryFailedStageAction = onRetryFailedProductionStageAction,
                                onDismissActionFeedback = onDismissProductionActionFeedback
                            )
                        }
                        if (showQcSection) {
                            item(key = "order_detail_qc") {
                                QualityControlPerItemCard(
                                    detail = detail,
                                    uiState = uiState,
                                    onRetryQc = qcActions.onRetryOrderQualityControl,
                                    onOpenRecordQc = qcActions.onOpenRecordQcDialog,
                                    onOpenResolveFinding = qcActions.onOpenResolveFindingDialog,
                                    onOpenAcceptFinding = qcActions.onOpenAcceptFindingDialog,
                                    onRetryFailedQcAction = qcActions.onRetryFailedQcAction,
                                    onDismissQcFeedback = qcActions.onDismissQcFeedback
                                )
                            }
                            item(key = "order_detail_packing") {
                                OrderPackingReadinessCard(
                                    detail = detail,
                                    uiState = uiState,
                                    onConfirmPackingReady = qcActions.onConfirmPackingReady
                                )
                            }
                        }
                        if (showHandoverSection) {
                            item(key = "order_detail_handover") {
                                OrderHandoverCard(
                                    detail = detail,
                                    uiState = uiState,
                                    actions = qcActions
                                )
                            }
                        }
                        item(key = "order_detail_cost") {
                            CostSummaryCard(detail = detail)
                        }
                        if (showPaymentSection) {
                            item(key = "order_detail_payment") {
                                OrderPaymentSummaryCard(
                                    detail = detail,
                                    uiState = uiState,
                                    actions = qcActions
                                )
                            }
                            item(key = "order_detail_extended_payment") {
                                OrderExtendedPaymentSection(
                                    outstandingAmount = uiState.orderPaymentSummary?.outstandingAmount ?: 0L,
                                    canRecordPayment = uiState.canShowReceivePaymentButton,
                                    extState = orderExtendedPaymentUiState,
                                    actions = orderExtendedPaymentActions
                                )
                            }
                        }
                        item(key = "order_detail_receipt") {
                            OrderDetailReceiptCard(
                                detail = detail,
                                receiptUiState = receiptUiState,
                                actions = receiptUiActions
                            )
                        }
                        item(key = "order_detail_notes") {
                            OrderNotesCard(notes = detail.notes)
                        }
                        item(key = "order_detail_timestamps") {
                            OrderTimestampsCard(detail = detail)
                        }
                        item(key = "order_detail_adjustments") {
                            OrderAdjustmentsCard(detail = detail)
                        }
                    }
                }
            }

            item(key = "order_detail_bottom_spacer") {
                Spacer(modifier = Modifier.height(8.dp))
            }
        }
    }

    uiState.qcRecordDialog?.let { dialog ->
        QcRecordDialog(
            dialog = dialog,
            isSubmitting = uiState.isQcSubmitting,
            onDismiss = qcActions.onDismissRecordQcDialog,
            onSelectStatus = qcActions.onSelectRecordQcStatus,
            onNotesChange = qcActions.onUpdateRecordQcNotes,
            onAddFinding = qcActions.onAddDraftQcFinding,
            onRemoveFinding = qcActions.onRemoveDraftQcFinding,
            onUpdateFindingCode = qcActions.onUpdateDraftQcFindingCode,
            onUpdateFindingType = qcActions.onUpdateDraftQcFindingType,
            onUpdateFindingSeverity = qcActions.onUpdateDraftQcFindingSeverity,
            onUpdateFindingDescription = qcActions.onUpdateDraftQcFindingDescription,
            onRegenerateIdempotencyKey = qcActions.onRegenerateQcIdempotencyKey,
            onSubmit = qcActions.onSubmitRecordQc
        )
    }

    uiState.qcFindingActionDialog?.let { findingDialog ->
        QcFindingActionDialog(
            dialog = findingDialog,
            isMutating = uiState.mutatingFindingId != null,
            onDismiss = qcActions.onDismissFindingActionDialog,
            onNotesChange = qcActions.onUpdateFindingActionNotes,
            onSubmit = qcActions.onSubmitFindingAction
        )
    }

    uiState.executeHandoverDialog?.let { handoverDialog ->
        ExecuteHandoverDialog(
            dialog = handoverDialog,
            isExecuting = uiState.isExecutingHandover,
            actions = qcActions
        )
    }

    uiState.cancelHandoverDialog?.let { cancelDialog ->
        CancelHandoverDialog(
            dialog = cancelDialog,
            isCancelling = uiState.cancellingHandoverId != null,
            actions = qcActions
        )
    }

    uiState.receiveCashPaymentDialog?.let { paymentDialog ->
        ReceiveCashPaymentDialog(
            dialog = paymentDialog,
            isSubmitting = uiState.isSubmittingPayment,
            actions = qcActions
        )
    }

    if (receiptUiState.isPreviewVisible) {
        ReceiptPreviewDialog(
            uiState = receiptUiState,
            actions = receiptUiActions
        )
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun OrderDetailTopBar(
    detail: OrderDetail?,
    onBack: () -> Unit
) {
    val semantic = LaundryTheme.colors
    Card(
        modifier = Modifier
            .fillMaxWidth()
            .testTag("order_detail_header_card"),
        shape = LaundryTheme.shapes.card,
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        elevation = CardDefaults.cardElevation(defaultElevation = LaundryTheme.elevation.card),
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
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                IconButton(
                    onClick = onBack,
                    modifier = Modifier
                        .minimumInteractiveComponentSize()
                        .testTag("order_detail_back_button")
                ) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Outlined.ArrowBack,
                        contentDescription = stringResource(R.string.order_detail_back_cd)
                    )
                }
                Column(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(2.dp)
                ) {
                    Text(
                        text = stringResource(R.string.order_detail_title),
                        style = MaterialTheme.typography.headlineSmall,
                        color = MaterialTheme.colorScheme.onSurface,
                        modifier = Modifier.testTag("order_detail_title")
                    )
                    if (detail != null) {
                        FormattedOrderNumberText(
                            orderNumber = detail.orderNumber,
                            modifier = Modifier.testTag("order_detail_order_number")
                        )
                    }
                }
            }

            if (detail != null) {
                FlowRow(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    StatusIndicator(
                        label = orderStatusLabel(detail.orderStatus),
                        tone = orderStatusTone(detail.orderStatus),
                        modifier = Modifier.testTag("order_detail_order_status")
                    )
                    StatusIndicator(
                        label = paymentStatusLabel(detail.paymentStatus),
                        tone = paymentStatusTone(detail.paymentStatus),
                        modifier = Modifier.testTag("order_detail_payment_status")
                    )
                }
            }
        }
    }
}

@Composable
private fun CustomerInfoCard(detail: OrderDetail) {
    DetailSectionCard(
        title = stringResource(R.string.order_detail_section_customer),
        icon = Icons.Outlined.PersonOutline,
        modifier = Modifier.testTag("order_detail_customer_card")
    ) {
        val displayName = detail.customerName?.takeIf { it.isNotBlank() }
            ?: stringResource(R.string.order_detail_customer_name_empty)
        val displayNumber = detail.customerNumber?.takeIf { it.isNotBlank() }
            ?: stringResource(R.string.order_detail_customer_number_empty)

        SummaryAmountRow(
            label = stringResource(R.string.order_detail_customer_name_label),
            value = displayName
        )
        SummaryAmountRow(
            label = stringResource(R.string.order_detail_customer_number_label),
            value = displayNumber
        )
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ServiceItemsCard(detail: OrderDetail) {
    val semantic = LaundryTheme.colors
    DetailSectionCard(
        title = stringResource(R.string.order_detail_section_items, detail.items.size),
        icon = Icons.Outlined.LocalLaundryService,
        modifier = Modifier.testTag("order_detail_items_card")
    ) {
        if (detail.items.isEmpty()) {
            Text(
                text = stringResource(R.string.order_detail_items_empty),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        } else {
            detail.items.forEachIndexed { index, item ->
                if (index > 0) {
                    HorizontalDivider(color = semantic.divider)
                }
                ServiceDetailItemBlock(
                    index = index + 1,
                    item = item
                )
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ServiceDetailItemBlock(
    index: Int,
    item: OrderDetailItem
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .testTag("order_detail_item_${item.id}"),
        verticalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.Top
        ) {
            Column(
                modifier = Modifier
                    .weight(1f)
                    .padding(end = 12.dp),
                verticalArrangement = Arrangement.spacedBy(2.dp)
            ) {
                Text(
                    text = "$index. ${item.serviceNameSnapshot}",
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.onSurface
                )
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    Text(
                        text = stringResource(R.string.order_detail_item_code_label, item.serviceCodeSnapshot),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Text(
                        text = item.variantNameSnapshot?.takeIf { it.isNotBlank() }
                            ?: stringResource(R.string.order_detail_item_variant_standard),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
            Text(
                text = M2Formatting.formatRupiah(item.lineTotal),
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.primary
            )
        }

        SummaryAmountRow(
            label = stringResource(R.string.order_detail_item_qty_label),
            value = "${item.quantity} ${item.unitCodeSnapshot.labelId}"
        )

        item.actualWeightGrams?.let { actualGrams ->
            SummaryAmountRow(
                label = stringResource(R.string.order_detail_item_actual_weight_label),
                value = "${formatGramsAsKg(actualGrams.toLong())} kg ($actualGrams g)"
            )
        }

        item.billableWeightGrams?.let { billableGrams ->
            SummaryAmountRow(
                label = stringResource(R.string.order_detail_item_billable_weight_label),
                value = "${formatGramsAsKg(billableGrams.toLong())} kg ($billableGrams g)"
            )
        }

        SummaryAmountRow(
            label = stringResource(R.string.order_detail_item_unit_price_label),
            value = M2Formatting.formatRupiah(item.unitPrice)
        )

        SummaryAmountRow(
            label = stringResource(R.string.order_detail_item_subtotal_label),
            value = M2Formatting.formatRupiah(item.lineSubtotal)
        )

        if (item.lineDiscount > 0L) {
            SummaryAmountRow(
                label = stringResource(R.string.order_detail_item_discount_label),
                value = "-${M2Formatting.formatRupiah(item.lineDiscount)}"
            )
        }

        if (item.lineAdditionalFee > 0L) {
            SummaryAmountRow(
                label = stringResource(R.string.order_detail_item_fee_label),
                value = "+${M2Formatting.formatRupiah(item.lineAdditionalFee)}"
            )
        }

        SummaryAmountRow(
            label = stringResource(R.string.order_detail_item_total_label),
            value = M2Formatting.formatRupiah(item.lineTotal)
        )
    }
}

@Composable
private fun CostSummaryCard(detail: OrderDetail) {
    val semantic = LaundryTheme.colors
    DetailSectionCard(
        title = stringResource(R.string.order_detail_section_cost),
        icon = Icons.Outlined.ReceiptLong,
        modifier = Modifier.testTag("order_detail_cost_card")
    ) {
        SummaryAmountRow(
            label = stringResource(R.string.order_detail_cost_subtotal),
            value = M2Formatting.formatRupiah(detail.subtotal)
        )
        SummaryAmountRow(
            label = stringResource(R.string.order_detail_cost_discount),
            value = if (detail.discountTotal > 0L) {
                "-${M2Formatting.formatRupiah(detail.discountTotal)}"
            } else {
                M2Formatting.formatRupiah(0L)
            }
        )
        SummaryAmountRow(
            label = stringResource(R.string.order_detail_cost_additional_fee),
            value = M2Formatting.formatRupiah(detail.additionalFeeTotal)
        )
        HorizontalDivider(color = semantic.divider)
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = stringResource(R.string.order_detail_cost_grand_total),
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.onSurface
            )
            Text(
                text = M2Formatting.formatRupiah(detail.grandTotal),
                style = MaterialTheme.typography.headlineSmall,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.primary,
                modifier = Modifier.testTag("order_detail_grand_total")
            )
        }
    }
}

@Composable
private fun OrderNotesCard(notes: String?) {
    DetailSectionCard(
        title = stringResource(R.string.order_detail_section_notes),
        icon = Icons.Outlined.Description,
        modifier = Modifier.testTag("order_detail_notes_card")
    ) {
        val displayNotes = notes?.takeIf { it.isNotBlank() }
        Text(
            text = displayNotes ?: stringResource(R.string.order_detail_notes_empty),
            style = MaterialTheme.typography.bodyMedium,
            color = if (displayNotes != null) {
                MaterialTheme.colorScheme.onSurface
            } else {
                MaterialTheme.colorScheme.onSurfaceVariant
            }
        )
    }
}

@Composable
private fun OrderTimestampsCard(detail: OrderDetail) {
    DetailSectionCard(
        title = stringResource(R.string.order_detail_section_timestamps),
        icon = Icons.Outlined.Schedule,
        modifier = Modifier.testTag("order_detail_timestamps_card")
    ) {
        SummaryAmountRow(
            label = stringResource(R.string.order_detail_time_created),
            value = M2Formatting.formatTimestamp(detail.createdAt)
        )
        detail.estimatedCompletionAt?.let { estimated ->
            SummaryAmountRow(
                label = stringResource(R.string.order_detail_time_estimated),
                value = M2Formatting.formatTimestamp(estimated)
            )
        }
        detail.actualCompletedAt?.let { completed ->
            SummaryAmountRow(
                label = stringResource(R.string.order_detail_time_completed),
                value = M2Formatting.formatTimestamp(completed)
            )
        }
        detail.handedOverAt?.let { handedOver ->
            SummaryAmountRow(
                label = stringResource(R.string.order_detail_time_handed_over),
                value = M2Formatting.formatTimestamp(handedOver)
            )
        }
    }
}

@Composable
private fun OrderAdjustmentsCard(detail: OrderDetail) {
    val semantic = LaundryTheme.colors
    val itemNameById = remember(detail.items) {
        detail.items.associate { it.id to it.serviceNameSnapshot }
    }
    DetailSectionCard(
        title = stringResource(R.string.order_detail_section_adjustments, detail.adjustments.size),
        icon = Icons.Outlined.Tune,
        modifier = Modifier.testTag("order_detail_adjustments_card")
    ) {
        if (detail.adjustments.isEmpty()) {
            Text(
                text = stringResource(R.string.order_detail_adjustments_empty),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        } else {
            detail.adjustments.forEachIndexed { index, adj ->
                if (index > 0) {
                    HorizontalDivider(color = semantic.divider)
                }
                OrderAdjustmentItemBlock(
                    adjustment = adj,
                    itemName = adj.orderItemId?.let { itemNameById[it] }
                )
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun OrderAdjustmentItemBlock(
    adjustment: OrderDetailAdjustment,
    itemName: String?
) {
    val semantic = LaundryTheme.colors
    val typeLabel = when (adjustment.adjustmentType) {
        OrderAdjustmentType.DISCOUNT -> stringResource(R.string.order_detail_adj_type_discount)
        OrderAdjustmentType.ADDITIONAL_FEE -> stringResource(R.string.order_detail_adj_type_fee)
        OrderAdjustmentType.PRICE_CORRECTION -> stringResource(R.string.order_detail_adj_type_correction)
    }
    val typeTone = when (adjustment.adjustmentType) {
        OrderAdjustmentType.DISCOUNT -> StatusTone.SUCCESS
        OrderAdjustmentType.ADDITIONAL_FEE -> StatusTone.INFO
        OrderAdjustmentType.PRICE_CORRECTION -> StatusTone.WARNING
    }
    val title = adjustment.feeNameSnapshot?.takeIf { it.isNotBlank() }
        ?: adjustment.reason?.takeIf { it.isNotBlank() }
        ?: typeLabel
    val isDeduct = adjustment.adjustmentDirection == OrderAdjustmentDirection.DEDUCT
    val signPrefix = if (isDeduct) "-" else "+"
    val amountText = "$signPrefix${M2Formatting.formatRupiah(adjustment.calculatedAmount)}"
    val scopeLabel = if (adjustment.orderItemId == null) {
        stringResource(R.string.order_detail_adj_scope_order)
    } else {
        stringResource(R.string.order_detail_adj_scope_item, itemName ?: adjustment.orderItemId)
    }
    val calcModeLabel = when {
        adjustment.calculationTypeSnapshot == "PER_UNIT" -> {
            val rate = adjustment.calculationValueSnapshot ?: adjustment.calculationValue
            stringResource(R.string.order_detail_adj_calc_per_unit, M2Formatting.formatRupiah(rate))
        }
        adjustment.calculationType == OrderAdjustmentCalculationType.PERCENTAGE -> {
            val bps = adjustment.calculationValueSnapshot ?: adjustment.calculationValue
            stringResource(R.string.order_detail_adj_calc_percentage, M2Formatting.formatBasisPointsPercent(bps))
        }
        else -> {
            val fixed = adjustment.calculationValueSnapshot ?: adjustment.calculationValue
            stringResource(R.string.order_detail_adj_calc_fixed, M2Formatting.formatRupiah(fixed))
        }
    }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .testTag("order_detail_adjustment_${adjustment.id}"),
        verticalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.Top
        ) {
            Column(
                modifier = Modifier
                    .weight(1f)
                    .padding(end = 12.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.onSurface
                )
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    StatusIndicator(label = typeLabel, tone = typeTone)
                    StatusIndicator(label = scopeLabel, tone = StatusTone.NEUTRAL)
                }
            }
            Text(
                text = amountText,
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.Bold,
                color = if (isDeduct) semantic.success else MaterialTheme.colorScheme.onSurface
            )
        }

        SummaryAmountRow(
            label = calcModeLabel,
            value = if (isDeduct) {
                stringResource(R.string.order_detail_adj_direction_deduct)
            } else {
                stringResource(R.string.order_detail_adj_direction_add)
            }
        )

        adjustment.calculationBaseAmountSnapshot?.let { baseAmount ->
            val formattedBase = if (adjustment.calculationTypeSnapshot == "PER_UNIT") {
                baseAmount.toString()
            } else {
                M2Formatting.formatRupiah(baseAmount)
            }
            Text(
                text = stringResource(R.string.order_detail_adj_calc_base, formattedBase),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }

        adjustment.feeCodeSnapshot?.takeIf { it.isNotBlank() }?.let { code ->
            Text(
                text = stringResource(R.string.order_detail_adj_code_label, code),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }

        adjustment.reason?.takeIf { it.isNotBlank() }?.let { reason ->
            Text(
                text = stringResource(R.string.order_detail_adj_reason_label, reason),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}

@Composable
internal fun DetailSectionCard(
    title: String,
    icon: ImageVector,
    modifier: Modifier = Modifier,
    content: @Composable () -> Unit
) {
    val semantic = LaundryTheme.colors
    Card(
        modifier = modifier.fillMaxWidth(),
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
                    imageVector = icon,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(20.dp)
                )
                Text(
                    text = title,
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.onSurface
                )
            }
            HorizontalDivider(color = semantic.divider)
            content()
        }
    }
}

@Composable
private fun OrderNotFoundCard(onBack: () -> Unit) {
    val semantic = LaundryTheme.colors
    Card(
        modifier = Modifier
            .fillMaxWidth()
            .testTag("order_detail_not_found"),
        shape = LaundryTheme.shapes.card,
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        elevation = CardDefaults.cardElevation(defaultElevation = LaundryTheme.elevation.card),
        border = BorderStroke(1.dp, semantic.divider)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = LaundryTheme.spacing.xl, vertical = 28.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(LaundryTheme.spacing.sm)
        ) {
            Surface(
                shape = CircleShape,
                color = MaterialTheme.colorScheme.surfaceVariant,
                modifier = Modifier.size(52.dp)
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Icon(
                        imageVector = Icons.Outlined.SearchOff,
                        contentDescription = stringResource(R.string.cd_state_icon),
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(26.dp)
                    )
                }
            }
            Text(
                text = stringResource(R.string.order_detail_not_found_title),
                style = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.onSurface,
                textAlign = TextAlign.Center
            )
            Text(
                text = stringResource(R.string.order_detail_not_found_desc),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center
            )
            Spacer(modifier = Modifier.height(4.dp))
            Button(
                onClick = onBack,
                shape = LaundryTheme.shapes.button,
                modifier = Modifier
                    .heightIn(min = 48.dp)
                    .minimumInteractiveComponentSize()
                    .testTag("order_detail_not_found_back_button")
            ) {
                Icon(
                    imageVector = Icons.AutoMirrored.Outlined.ArrowBack,
                    contentDescription = null,
                    modifier = Modifier.size(18.dp)
                )
                Spacer(modifier = Modifier.width(6.dp))
                Text(stringResource(R.string.order_detail_not_found_back))
            }
        }
    }
}

private fun orderStatusTone(status: OrderStatus): StatusTone {
    return when (status) {
        OrderStatus.RECEIVED -> StatusTone.INFO
        OrderStatus.IN_PROGRESS -> StatusTone.WARNING
        OrderStatus.READY_FOR_HANDOVER,
        OrderStatus.PARTIALLY_HANDED_OVER,
        OrderStatus.HANDED_OVER -> StatusTone.SUCCESS
        OrderStatus.CANCELLED -> StatusTone.ERROR
    }
}

private fun paymentStatusTone(status: PaymentStatus): StatusTone {
    return when (status) {
        PaymentStatus.PAID -> StatusTone.SUCCESS
        PaymentStatus.PARTIAL -> StatusTone.INFO
        PaymentStatus.UNPAID -> StatusTone.WARNING
    }
}
