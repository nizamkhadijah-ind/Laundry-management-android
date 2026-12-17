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
import androidx.compose.material.icons.outlined.ErrorOutline
import androidx.compose.material.icons.outlined.FactCheck
import androidx.compose.material.icons.outlined.Inbox
import androidx.compose.material.icons.outlined.Lock
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import com.nizamkhadijah.laundrymanagement.R
import com.nizamkhadijah.laundrymanagement.domain.order.OrderDetail
import com.nizamkhadijah.laundrymanagement.domain.order.OrderDetailItem
import com.nizamkhadijah.laundrymanagement.domain.production.OrderItemProductionStageModel
import com.nizamkhadijah.laundrymanagement.domain.production.OrderItemStageStatus
import com.nizamkhadijah.laundrymanagement.domain.production.ProductionStageEventModel
import com.nizamkhadijah.laundrymanagement.domain.production.ProductionStageEventType
import com.nizamkhadijah.laundrymanagement.ui.components.StatusIndicator
import com.nizamkhadijah.laundrymanagement.ui.components.StatusTone
import com.nizamkhadijah.laundrymanagement.ui.theme.LaundryTheme
import com.nizamkhadijah.laundrymanagement.ui.util.M2Formatting
import com.nizamkhadijah.laundrymanagement.ui.viewmodel.OrderCreationUiState

@Composable
internal fun FormattedOrderNumberText(
    orderNumber: String,
    modifier: Modifier = Modifier
) {
    val mainStyle = MaterialTheme.typography.titleMedium
    val prefixStyle = MaterialTheme.typography.labelMedium
    val primaryColor = MaterialTheme.colorScheme.primary
    val secondaryColor = MaterialTheme.colorScheme.onSurfaceVariant

    val formattedText = remember(orderNumber, mainStyle, prefixStyle, primaryColor, secondaryColor) {
        buildAnnotatedString {
            when {
                orderNumber == "ORD" -> {
                    withStyle(
                        SpanStyle(
                            fontFamily = prefixStyle.fontFamily,
                            fontWeight = prefixStyle.fontWeight,
                            fontSize = prefixStyle.fontSize,
                            letterSpacing = prefixStyle.letterSpacing,
                            color = secondaryColor
                        )
                    ) {
                        append(orderNumber)
                    }
                }
                orderNumber.startsWith("ORD") && orderNumber.length > 3 -> {
                    withStyle(
                        SpanStyle(
                            fontFamily = prefixStyle.fontFamily,
                            fontWeight = prefixStyle.fontWeight,
                            fontSize = prefixStyle.fontSize,
                            letterSpacing = prefixStyle.letterSpacing,
                            color = secondaryColor
                        )
                    ) {
                        append("ORD")
                    }
                    withStyle(
                        SpanStyle(
                            fontFamily = mainStyle.fontFamily,
                            fontWeight = FontWeight.Bold,
                            fontSize = mainStyle.fontSize,
                            letterSpacing = mainStyle.letterSpacing,
                            color = primaryColor
                        )
                    ) {
                        append(orderNumber.substring(3))
                    }
                }
                else -> {
                    withStyle(
                        SpanStyle(
                            fontFamily = mainStyle.fontFamily,
                            fontWeight = FontWeight.Bold,
                            fontSize = mainStyle.fontSize,
                            letterSpacing = mainStyle.letterSpacing,
                            color = primaryColor
                        )
                    ) {
                        append(orderNumber)
                    }
                }
            }
        }
    }

    Text(
        text = formattedText,
        style = mainStyle,
        color = primaryColor,
        modifier = modifier
    )
}

@Composable
internal fun ProductionProgressCard(
    detail: OrderDetail,
    uiState: OrderCreationUiState,
    onRetryProduction: () -> Unit
) {
    val semantic = LaundryTheme.colors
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
                            eventsByStageId = uiState.productionEventsByStageId
                        )
                    }
                }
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
    eventsByStageId: Map<String, List<ProductionStageEventModel>>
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
                ProductionStageRow(
                    stage = stage,
                    events = stageEvents
                )
            }
        }
    }
}

@Composable
private fun ProductionStageRow(
    stage: OrderItemProductionStageModel,
    events: List<ProductionStageEventModel>
) {
    val semantic = LaundryTheme.colors
    val latestEvent = events.lastOrNull()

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
