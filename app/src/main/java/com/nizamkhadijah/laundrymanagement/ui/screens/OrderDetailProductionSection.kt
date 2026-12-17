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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.CheckCircle
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.ErrorOutline
import androidx.compose.material.icons.outlined.FactCheck
import androidx.compose.material.icons.outlined.Inbox
import androidx.compose.material.icons.outlined.Lock
import androidx.compose.material.icons.outlined.PlayArrow
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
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
import com.nizamkhadijah.laundrymanagement.domain.production.CanonicalMediumStage
import com.nizamkhadijah.laundrymanagement.domain.production.OrderItemProductionStageModel
import com.nizamkhadijah.laundrymanagement.domain.production.OrderItemStageStatus
import com.nizamkhadijah.laundrymanagement.domain.production.ProductionStageEventModel
import com.nizamkhadijah.laundrymanagement.domain.production.ProductionStageEventType
import com.nizamkhadijah.laundrymanagement.ui.components.StatusIndicator
import com.nizamkhadijah.laundrymanagement.ui.components.StatusTone
import com.nizamkhadijah.laundrymanagement.ui.theme.LaundryTheme
import com.nizamkhadijah.laundrymanagement.ui.util.M2Formatting
import com.nizamkhadijah.laundrymanagement.ui.viewmodel.OrderCreationUiState
import com.nizamkhadijah.laundrymanagement.ui.viewmodel.ProductionStageActionType

@Composable
internal fun FormattedOrderNumberText(
    orderNumber: String,
    modifier: Modifier = Modifier
) {
    Text(
        text = orderNumber,
        style = MaterialTheme.typography.labelSmall,
        fontWeight = FontWeight.Normal,
        color = MaterialTheme.colorScheme.primary,
        modifier = modifier
    )
}

@Composable
internal fun ProductionProgressCard(
    detail: OrderDetail,
    uiState: OrderCreationUiState,
    onRetryProduction: () -> Unit,
    onStartStage: (String) -> Unit = {},
    onCompleteStage: (String) -> Unit = {},
    onRetryFailedStageAction: () -> Unit = {},
    onDismissActionFeedback: () -> Unit = {}
) {
    val semantic = LaundryTheme.colors
    val effectiveOrderStatus = uiState.productionOrderStatus ?: detail.orderStatus
    DetailSectionCard(
        title = stringResource(R.string.order_detail_section_production),
        icon = Icons.Outlined.FactCheck,
        modifier = Modifier.testTag("order_detail_production_card")
    ) {
        when {
            uiState.isProductionLoading -> {
                ProductionLoadingBlock()
            }
            uiState.isProductionPermissionDenied -> {
                ProductionPermissionDeniedBlock()
            }
            uiState.productionLoadError != null -> {
                ProductionErrorBlock(
                    message = uiState.productionLoadError,
                    onRetry = onRetryProduction
                )
            }
            uiState.productionStages.isEmpty() -> {
                ProductionEmptyBlock()
            }
            else -> {
                val stagesByItemId = remember(uiState.productionStages) {
                    uiState.productionStages.groupBy { it.orderItemId }
                }
                val indexedItems = remember(detail.items) {
                    detail.items.mapIndexed { idx, item -> item.id to (idx + 1 to item) }.toMap()
                }
                val orderedItemIds = remember(detail.items, stagesByItemId) {
                    val knownIds = detail.items.map { it.id }.filter { it in stagesByItemId }
                    val extraIds = stagesByItemId.keys.filter { it !in indexedItems }
                    knownIds + extraIds
                }

                Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    uiState.productionActionError?.let { actionError ->
                        ProductionActionErrorBanner(
                            message = actionError,
                            canRetry = uiState.lastFailedStageAction != null && uiState.mutatingStageId == null,
                            onRetry = onRetryFailedStageAction,
                            onDismiss = onDismissActionFeedback
                        )
                    }
                    uiState.productionActionSuccessMessage?.let { successMessage ->
                        ProductionActionSuccessBanner(
                            message = successMessage,
                            onDismiss = onDismissActionFeedback
                        )
                    }
                    orderedItemIds.forEachIndexed { groupIdx, orderItemId ->
                        if (groupIdx > 0) {
                            HorizontalDivider(color = semantic.divider)
                        }
                        val itemMeta = indexedItems[orderItemId]
                        val stages = stagesByItemId[orderItemId].orEmpty()
                            .sortedWith(compareBy<OrderItemProductionStageModel> { it.sequenceNumber }.thenBy { it.id })
                        ProductionItemGroupBlock(
                            orderItemId = orderItemId,
                            itemIndex = itemMeta?.first,
                            orderItem = itemMeta?.second,
                            stages = stages,
                            eventsByStageId = uiState.productionEventsByStageId,
                            effectiveOrderStatus = effectiveOrderStatus,
                            canUpdateProductionStage = uiState.canUpdateProductionStage,
                            mutatingStageId = uiState.mutatingStageId,
                            mutatingStageAction = uiState.mutatingStageAction,
                            onStartStage = onStartStage,
                            onCompleteStage = onCompleteStage
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun ProductionActionErrorBanner(
    message: String,
    canRetry: Boolean,
    onRetry: () -> Unit,
    onDismiss: () -> Unit
) {
    val semantic = LaundryTheme.colors
    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .testTag("order_detail_production_action_error"),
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
                        text = stringResource(R.string.order_detail_production_action_error_title),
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
                        .testTag("order_detail_production_action_error_dismiss")
                ) {
                    Icon(
                        imageVector = Icons.Outlined.Close,
                        contentDescription = stringResource(R.string.order_detail_production_action_dismiss_cd),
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
                        .testTag("order_detail_production_action_retry_button")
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
private fun ProductionActionSuccessBanner(
    message: String,
    onDismiss: () -> Unit
) {
    val semantic = LaundryTheme.colors
    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .testTag("order_detail_production_action_success"),
        shape = LaundryTheme.shapes.card,
        color = semantic.successContainer.copy(alpha = 0.55f),
        border = BorderStroke(1.dp, semantic.success.copy(alpha = 0.30f))
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = LaundryTheme.spacing.sm, top = 4.dp, bottom = 4.dp, end = 4.dp),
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
                    .testTag("order_detail_production_action_success_dismiss")
            ) {
                Icon(
                    imageVector = Icons.Outlined.Close,
                    contentDescription = stringResource(R.string.order_detail_production_action_dismiss_cd),
                    modifier = Modifier.size(18.dp)
                )
            }
        }
    }
}

@Composable
private fun ProductionLoadingBlock() {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 8.dp)
            .testTag("order_detail_production_loading"),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        CircularProgressIndicator(
            modifier = Modifier.size(22.dp),
            strokeWidth = 2.5.dp,
            color = MaterialTheme.colorScheme.primary
        )
        Text(
            text = stringResource(R.string.order_detail_production_loading),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
    }
}

@Composable
private fun ProductionPermissionDeniedBlock() {
    val semantic = LaundryTheme.colors
    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .testTag("order_detail_production_permission_denied"),
        shape = LaundryTheme.shapes.card,
        color = semantic.warningContainer.copy(alpha = 0.45f),
        border = BorderStroke(1.dp, semantic.warning.copy(alpha = 0.30f))
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(LaundryTheme.spacing.sm),
            verticalAlignment = Alignment.Top,
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Icon(
                imageVector = Icons.Outlined.Lock,
                contentDescription = stringResource(R.string.cd_state_icon),
                tint = semantic.onWarningContainer,
                modifier = Modifier
                    .padding(top = 2.dp)
                    .size(20.dp)
            )
            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(
                    text = stringResource(R.string.order_detail_production_permission_title),
                    style = MaterialTheme.typography.titleSmall,
                    color = MaterialTheme.colorScheme.onSurface
                )
                Text(
                    text = stringResource(R.string.order_detail_production_permission_desc),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
    }
}

@Composable
private fun ProductionErrorBlock(
    message: String,
    onRetry: () -> Unit
) {
    val semantic = LaundryTheme.colors
    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .testTag("order_detail_production_error"),
        shape = LaundryTheme.shapes.card,
        color = semantic.errorContainer.copy(alpha = 0.55f),
        border = BorderStroke(1.dp, semantic.error.copy(alpha = 0.28f))
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(LaundryTheme.spacing.sm),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Row(
                verticalAlignment = Alignment.Top,
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Icon(
                    imageVector = Icons.Outlined.ErrorOutline,
                    contentDescription = stringResource(R.string.cd_state_icon),
                    tint = semantic.onErrorContainer,
                    modifier = Modifier
                        .padding(top = 2.dp)
                        .size(20.dp)
                )
                Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text(
                        text = stringResource(R.string.order_detail_production_error_title),
                        style = MaterialTheme.typography.titleSmall,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    Text(
                        text = message,
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
            Button(
                onClick = onRetry,
                shape = LaundryTheme.shapes.button,
                modifier = Modifier
                    .heightIn(min = 48.dp)
                    .minimumInteractiveComponentSize()
                    .testTag("order_detail_production_retry_button")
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

@Composable
private fun ProductionEmptyBlock() {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 4.dp)
            .testTag("order_detail_production_empty"),
        verticalAlignment = Alignment.Top,
        horizontalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Surface(
            shape = CircleShape,
            color = MaterialTheme.colorScheme.surfaceVariant,
            modifier = Modifier.size(36.dp)
        ) {
            Box(contentAlignment = Alignment.Center) {
                Icon(
                    imageVector = Icons.Outlined.Inbox,
                    contentDescription = stringResource(R.string.cd_state_icon),
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(18.dp)
                )
            }
        }
        Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(
                text = stringResource(R.string.order_detail_production_empty_title),
                style = MaterialTheme.typography.titleSmall,
                color = MaterialTheme.colorScheme.onSurface
            )
            Text(
                text = stringResource(R.string.order_detail_production_empty_desc),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ProductionItemGroupBlock(
    orderItemId: String,
    itemIndex: Int?,
    orderItem: OrderDetailItem?,
    stages: List<OrderItemProductionStageModel>,
    eventsByStageId: Map<String, List<ProductionStageEventModel>>,
    effectiveOrderStatus: OrderStatus,
    canUpdateProductionStage: Boolean,
    mutatingStageId: String?,
    mutatingStageAction: ProductionStageActionType?,
    onStartStage: (String) -> Unit,
    onCompleteStage: (String) -> Unit
) {
    val itemTitle = if (orderItem != null && itemIndex != null) {
        "$itemIndex. ${orderItem.serviceNameSnapshot}"
    } else if (orderItem != null) {
        orderItem.serviceNameSnapshot
    } else {
        stringResource(R.string.order_detail_production_item_fallback, orderItemId)
    }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .testTag("order_detail_production_item_$orderItemId"),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(
                text = itemTitle,
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.SemiBold,
                color = MaterialTheme.colorScheme.onSurface
            )
            if (orderItem != null) {
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(2.dp)
                ) {
                    orderItem.variantNameSnapshot?.takeIf { it.isNotBlank() }?.let { variant ->
                        Text(
                            text = variant,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    Text(
                        text = "${orderItem.quantity} ${orderItem.unitCodeSnapshot.labelId}",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        }

        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            stages.forEach { stage ->
                val stageEvents = remember(stage.id, eventsByStageId) {
                    eventsByStageId[stage.id]
                        .orEmpty()
                        .filter { it.orderItemProductionStageId == stage.id }
                        .sortedWith(compareBy<ProductionStageEventModel> { it.createdAt }.thenBy { it.id })
                }
                val canStart = canStartProductionStage(
                    stage = stage,
                    itemStages = stages,
                    effectiveOrderStatus = effectiveOrderStatus,
                    canUpdateProductionStage = canUpdateProductionStage
                )
                val canComplete = canCompleteProductionStage(
                    stage = stage,
                    effectiveOrderStatus = effectiveOrderStatus,
                    canUpdateProductionStage = canUpdateProductionStage
                )
                ProductionStageRow(
                    stage = stage,
                    events = stageEvents,
                    canStart = canStart,
                    canComplete = canComplete,
                    isThisStageMutating = mutatingStageId == stage.id,
                    mutatingAction = if (mutatingStageId == stage.id) mutatingStageAction else null,
                    anyMutationInFlight = mutatingStageId != null,
                    onStartClick = { onStartStage(stage.id) },
                    onCompleteClick = { onCompleteStage(stage.id) }
                )
            }
        }
    }
}

internal fun canStartProductionStage(
    stage: OrderItemProductionStageModel,
    itemStages: List<OrderItemProductionStageModel>,
    effectiveOrderStatus: OrderStatus,
    canUpdateProductionStage: Boolean
): Boolean {
    if (!canUpdateProductionStage) return false
    if (effectiveOrderStatus == OrderStatus.CANCELLED ||
        effectiveOrderStatus == OrderStatus.HANDED_OVER
    ) {
        return false
    }
    if (stage.stageCodeSnapshot == CanonicalMediumStage.HANDED_OVER_CODE) return false
    if (stage.status != OrderItemStageStatus.PENDING) return false
    val hasIncompleteRequiredPredecessor = itemStages.any { prior ->
        prior.sequenceNumber < stage.sequenceNumber &&
            prior.isRequiredSnapshot &&
            prior.status != OrderItemStageStatus.COMPLETED
    }
    return !hasIncompleteRequiredPredecessor
}

internal fun canCompleteProductionStage(
    stage: OrderItemProductionStageModel,
    effectiveOrderStatus: OrderStatus,
    canUpdateProductionStage: Boolean
): Boolean {
    if (!canUpdateProductionStage) return false
    if (effectiveOrderStatus == OrderStatus.CANCELLED ||
        effectiveOrderStatus == OrderStatus.HANDED_OVER
    ) {
        return false
    }
    if (stage.stageCodeSnapshot == CanonicalMediumStage.HANDED_OVER_CODE) return false
    return stage.status == OrderItemStageStatus.IN_PROGRESS
}

@Composable
private fun ProductionStageRow(
    stage: OrderItemProductionStageModel,
    events: List<ProductionStageEventModel>,
    canStart: Boolean,
    canComplete: Boolean,
    isThisStageMutating: Boolean,
    mutatingAction: ProductionStageActionType?,
    anyMutationInFlight: Boolean,
    onStartClick: () -> Unit,
    onCompleteClick: () -> Unit
) {
    val semantic = LaundryTheme.colors
    val latestEvent = events.lastOrNull()
    val showStartButton = canStart || (isThisStageMutating && mutatingAction == ProductionStageActionType.START)
    val showCompleteButton = canComplete || (isThisStageMutating && mutatingAction == ProductionStageActionType.COMPLETE)

    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .testTag("order_detail_production_stage_${stage.id}"),
        shape = LaundryTheme.shapes.card,
        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.28f),
        border = BorderStroke(1.dp, semantic.divider)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 10.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(
                    modifier = Modifier
                        .weight(1f)
                        .padding(end = 8.dp),
                    verticalArrangement = Arrangement.spacedBy(2.dp)
                ) {
                    Text(
                        text = "${stage.sequenceNumber}. ${stage.stageNameSnapshot}",
                        style = MaterialTheme.typography.bodyMedium,
                        fontWeight = FontWeight.SemiBold,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    Text(
                        text = if (stage.isRequiredSnapshot) {
                            stringResource(R.string.order_detail_production_stage_required)
                        } else {
                            stringResource(R.string.order_detail_production_stage_optional)
                        },
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                StatusIndicator(
                    label = stageStatusLabel(stage.status),
                    tone = stageStatusTone(stage.status),
                    modifier = Modifier.testTag("order_detail_production_stage_status_${stage.id}")
                )
            }

            stage.startedAt?.let { startedAt ->
                SummaryAmountRow(
                    label = stringResource(R.string.order_detail_production_stage_started),
                    value = M2Formatting.formatTimestamp(startedAt),
                    modifier = Modifier.testTag("order_detail_production_stage_started_${stage.id}")
                )
            }

            stage.completedAt?.let { completedAt ->
                SummaryAmountRow(
                    label = stringResource(R.string.order_detail_production_stage_completed),
                    value = M2Formatting.formatTimestamp(completedAt),
                    modifier = Modifier.testTag("order_detail_production_stage_completed_${stage.id}")
                )
            }

            if (latestEvent != null) {
                Text(
                    text = stringResource(
                        R.string.order_detail_production_latest_event,
                        stageEventTypeLabel(latestEvent.eventType),
                        M2Formatting.formatTimestamp(latestEvent.createdAt)
                    ),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.testTag("order_detail_production_stage_event_${stage.id}")
                )
                latestEvent.notes?.trim()?.takeIf { it.isNotEmpty() }?.let { note ->
                    Text(
                        text = stringResource(R.string.order_detail_production_event_note, note),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurface,
                        modifier = Modifier.testTag("order_detail_production_stage_event_note_${stage.id}")
                    )
                }
            }

            if (showStartButton) {
                val isMutatingStart = isThisStageMutating && mutatingAction == ProductionStageActionType.START
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = 4.dp),
                    horizontalArrangement = Arrangement.End
                ) {
                    FilledTonalButton(
                        onClick = onStartClick,
                        enabled = !anyMutationInFlight,
                        shape = LaundryTheme.shapes.button,
                        modifier = Modifier
                            .heightIn(min = 48.dp)
                            .minimumInteractiveComponentSize()
                            .testTag("order_detail_production_stage_start_${stage.id}")
                    ) {
                        if (isMutatingStart) {
                            CircularProgressIndicator(
                                modifier = Modifier
                                    .size(16.dp)
                                    .testTag("order_detail_production_stage_mutating_${stage.id}"),
                                strokeWidth = 2.dp
                            )
                            Spacer(modifier = Modifier.width(8.dp))
                            Text(text = stringResource(R.string.order_detail_production_action_starting))
                        } else {
                            Icon(
                                imageVector = Icons.Outlined.PlayArrow,
                                contentDescription = null,
                                modifier = Modifier.size(18.dp)
                            )
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(text = stringResource(R.string.order_detail_production_action_start))
                        }
                    }
                }
            } else if (showCompleteButton) {
                val isMutatingComplete = isThisStageMutating && mutatingAction == ProductionStageActionType.COMPLETE
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = 4.dp),
                    horizontalArrangement = Arrangement.End
                ) {
                    Button(
                        onClick = onCompleteClick,
                        enabled = !anyMutationInFlight,
                        shape = LaundryTheme.shapes.button,
                        colors = ButtonDefaults.buttonColors(
                            containerColor = semantic.successContainer,
                            contentColor = semantic.onSuccessContainer
                        ),
                        modifier = Modifier
                            .heightIn(min = 48.dp)
                            .minimumInteractiveComponentSize()
                            .testTag("order_detail_production_stage_complete_${stage.id}")
                    ) {
                        if (isMutatingComplete) {
                            CircularProgressIndicator(
                                modifier = Modifier
                                    .size(16.dp)
                                    .testTag("order_detail_production_stage_mutating_${stage.id}"),
                                strokeWidth = 2.dp,
                                color = semantic.onSuccessContainer
                            )
                            Spacer(modifier = Modifier.width(8.dp))
                            Text(text = stringResource(R.string.order_detail_production_action_completing))
                        } else {
                            Icon(
                                imageVector = Icons.Outlined.CheckCircle,
                                contentDescription = null,
                                modifier = Modifier.size(18.dp)
                            )
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(text = stringResource(R.string.order_detail_production_action_complete))
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun stageStatusLabel(status: OrderItemStageStatus): String {
    return when (status) {
        OrderItemStageStatus.PENDING -> stringResource(R.string.order_detail_production_stage_status_pending)
        OrderItemStageStatus.IN_PROGRESS -> stringResource(R.string.order_detail_production_stage_status_in_progress)
        OrderItemStageStatus.COMPLETED -> stringResource(R.string.order_detail_production_stage_status_completed)
        OrderItemStageStatus.SKIPPED -> stringResource(R.string.order_detail_production_stage_status_skipped)
    }
}

private fun stageStatusTone(status: OrderItemStageStatus): StatusTone {
    return when (status) {
        OrderItemStageStatus.PENDING -> StatusTone.NEUTRAL
        OrderItemStageStatus.IN_PROGRESS -> StatusTone.WARNING
        OrderItemStageStatus.COMPLETED -> StatusTone.SUCCESS
        OrderItemStageStatus.SKIPPED -> StatusTone.INFO
    }
}

@Composable
private fun stageEventTypeLabel(eventType: ProductionStageEventType): String {
    return when (eventType) {
        ProductionStageEventType.STARTED -> stringResource(R.string.order_detail_production_event_started)
        ProductionStageEventType.COMPLETED -> stringResource(R.string.order_detail_production_event_completed)
        ProductionStageEventType.SKIPPED -> stringResource(R.string.order_detail_production_event_skipped)
        ProductionStageEventType.REOPENED -> stringResource(R.string.order_detail_production_event_reopened)
    }
}
