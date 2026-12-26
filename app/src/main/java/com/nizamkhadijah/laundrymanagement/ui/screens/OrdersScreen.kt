package com.nizamkhadijah.laundrymanagement.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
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
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.KeyboardArrowRight
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.LocalLaundryService
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.nizamkhadijah.laundrymanagement.R
import com.nizamkhadijah.laundrymanagement.domain.model.User
import com.nizamkhadijah.laundrymanagement.domain.order.OrderStatus
import com.nizamkhadijah.laundrymanagement.domain.order.OrderSummaryItem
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
import com.nizamkhadijah.laundrymanagement.ui.viewmodel.OrderFilter
import com.nizamkhadijah.laundrymanagement.ui.viewmodel.ReceiptUiState

@Composable
fun OrdersScreen(
    selectedFilter: OrderFilter,
    onSelectFilter: (OrderFilter) -> Unit,
    modifier: Modifier = Modifier,
    activeUser: User? = null,
    orderCreationUiState: OrderCreationUiState = OrderCreationUiState(),
    orderCreationUiActions: OrderCreationUiActions = OrderCreationUiActions(),
    receiptUiState: ReceiptUiState = ReceiptUiState(),
    receiptUiActions: ReceiptUiActions = ReceiptUiActions(),
    orderExtendedPaymentUiState: OrderExtendedPaymentUiState = OrderExtendedPaymentUiState(),
    orderExtendedPaymentActions: OrderExtendedPaymentActions = OrderExtendedPaymentActions()
) {
    if (orderCreationUiState.isCreatingOrder) {
        OrderCreationFormScreen(
            uiState = orderCreationUiState,
            actions = orderCreationUiActions,
            modifier = modifier
        )
        return
    }

    if (orderCreationUiState.isOrderDetailVisible) {
        OrderDetailScreen(
            uiState = orderCreationUiState,
            onBack = orderCreationUiActions.onCloseOrderDetail,
            onRetry = orderCreationUiActions.onRetryOrderDetail,
            onRetryProduction = orderCreationUiActions.onRetryOrderProductionProgress,
            onStartProductionStage = orderCreationUiActions.onStartProductionStage,
            onCompleteProductionStage = orderCreationUiActions.onCompleteProductionStage,
            onRetryFailedProductionStageAction = orderCreationUiActions.onRetryFailedProductionStageAction,
            onDismissProductionActionFeedback = orderCreationUiActions.onDismissProductionActionFeedback,
            qcActions = orderCreationUiActions,
            receiptUiState = receiptUiState,
            receiptUiActions = receiptUiActions,
            orderExtendedPaymentUiState = orderExtendedPaymentUiState,
            orderExtendedPaymentActions = orderExtendedPaymentActions,
            modifier = modifier
        )
        return
    }

    LaunchedEffect(activeUser?.id) {
        orderCreationUiActions.onEnsureOrdersLoaded()
    }

    LaunchedEffect(selectedFilter) {
        if (selectedFilter == OrderFilter.WAITING_QC) {
            onSelectFilter(OrderFilter.ALL)
        }
    }

    val effectiveFilter = if (selectedFilter == OrderFilter.WAITING_QC) {
        OrderFilter.ALL
    } else {
        selectedFilter
    }
    val visibleFilters = remember {
        OrderFilter.entries.filter { it != OrderFilter.WAITING_QC }
    }

    val filteredOrders = remember(orderCreationUiState.ordersList, effectiveFilter) {
        orderCreationUiState.ordersList.filter { order ->
            when (effectiveFilter) {
                OrderFilter.ALL,
                OrderFilter.WAITING_QC -> true
                OrderFilter.NEW -> order.orderStatus == OrderStatus.RECEIVED
                OrderFilter.IN_PROGRESS -> order.orderStatus == OrderStatus.IN_PROGRESS
                OrderFilter.READY -> order.orderStatus == OrderStatus.READY_FOR_HANDOVER ||
                    order.orderStatus == OrderStatus.PARTIALLY_HANDED_OVER
            }
        }
    }

    BoxWithConstraints(
        modifier = modifier.fillMaxSize(),
        contentAlignment = Alignment.TopCenter
    ) {
        val isWideTablet = maxWidth >= 840.dp

        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .widthIn(max = 1040.dp),
            contentPadding = PaddingValues(
                horizontal = if (isWideTablet) 24.dp else 16.dp,
                vertical = 18.dp
            ),
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            item(key = "orders_header") {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(
                        modifier = Modifier.weight(1f),
                        verticalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Text(
                                text = stringResource(R.string.orders_title),
                                style = MaterialTheme.typography.headlineMedium,
                                color = MaterialTheme.colorScheme.onBackground
                            )
                            if (orderCreationUiState.ordersList.isNotEmpty()) {
                                StatusIndicator(
                                    label = stringResource(
                                        R.string.orders_list_count_badge,
                                        orderCreationUiState.ordersList.size
                                    ),
                                    tone = StatusTone.INFO
                                )
                            }
                        }
                        Text(
                            text = stringResource(R.string.orders_subtitle),
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    Spacer(modifier = Modifier.width(12.dp))
                    Button(
                        onClick = orderCreationUiActions.onOpenCreateOrder,
                        shape = LaundryTheme.shapes.button,
                        modifier = Modifier
                            .heightIn(min = 48.dp)
                            .testTag("orders_create_button")
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.Add,
                            contentDescription = null,
                            modifier = Modifier.size(18.dp)
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(stringResource(R.string.orders_create_cta))
                    }
                }
            }

            item(key = "orders_filters") {
                LazyRow(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    items(visibleFilters, key = { it.name }) { filter ->
                        FilterChip(
                            selected = filter == effectiveFilter,
                            onClick = { onSelectFilter(filter) },
                            label = {
                                Text(
                                    text = orderFilterLabel(filter),
                                    style = MaterialTheme.typography.labelLarge
                                )
                            },
                            colors = FilterChipDefaults.filterChipColors(
                                selectedContainerColor = MaterialTheme.colorScheme.secondaryContainer,
                                selectedLabelColor = MaterialTheme.colorScheme.onSecondaryContainer,
                                containerColor = MaterialTheme.colorScheme.surface,
                                labelColor = MaterialTheme.colorScheme.onSurfaceVariant
                            ),
                            border = FilterChipDefaults.filterChipBorder(
                                enabled = true,
                                selected = filter == effectiveFilter,
                                borderColor = MaterialTheme.colorScheme.outlineVariant
                            ),
                            modifier = Modifier
                                .heightIn(min = 48.dp)
                                .testTag("orders_filter_${filter.name.lowercase()}")
                        )
                    }
                }
            }

            when {
                orderCreationUiState.isOrdersLoading && orderCreationUiState.ordersList.isEmpty() -> {
                    item(key = "orders_loading") {
                        LoadingStateCard(message = stringResource(R.string.orders_list_loading))
                    }
                }
                orderCreationUiState.ordersLoadError != null && orderCreationUiState.ordersList.isEmpty() -> {
                    item(key = "orders_error") {
                        ErrorStateCard(
                            title = stringResource(R.string.orders_list_error_title),
                            description = orderCreationUiState.ordersLoadError,
                            retryLabel = stringResource(R.string.state_error_retry),
                            onRetry = orderCreationUiActions.onRefreshOrders
                        )
                    }
                }
                filteredOrders.isEmpty() -> {
                    item(key = "orders_empty") {
                        val emptyDesc = if (orderCreationUiState.ordersList.isEmpty()) {
                            stringResource(R.string.orders_list_empty_desc)
                        } else {
                            stringResource(R.string.orders_list_filter_empty_desc)
                        }
                        EmptyStateCard(
                            title = stringResource(R.string.orders_list_empty_title),
                            description = emptyDesc,
                            icon = Icons.Outlined.LocalLaundryService,
                            actionLabel = if (orderCreationUiState.ordersList.isEmpty()) {
                                stringResource(R.string.orders_create_cta)
                            } else {
                                null
                            },
                            onAction = if (orderCreationUiState.ordersList.isEmpty()) {
                                orderCreationUiActions.onOpenCreateOrder
                            } else {
                                null
                            }
                        )
                    }
                }
                else -> {
                    items(
                        items = filteredOrders,
                        key = { it.id }
                    ) { order ->
                        OrderSummaryCard(
                            order = order,
                            onClick = { orderCreationUiActions.onOpenOrderDetail(order.id) }
                        )
                    }
                }
            }

            item(key = "orders_spacer") {
                Spacer(modifier = Modifier.height(8.dp))
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun OrderSummaryCard(
    order: OrderSummaryItem,
    onClick: () -> Unit
) {
    val semantic = LaundryTheme.colors
    val customerDisplay = listOfNotNull(
        order.customerName,
        order.customerNumber?.let { "($it)" }
    ).joinToString(" ").ifBlank { order.customerId }
    val cardContentDesc = stringResource(
        R.string.orders_card_open_detail_cd,
        order.orderNumber,
        customerDisplay
    )

    Card(
        onClick = onClick,
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 48.dp)
            .semantics { contentDescription = cardContentDesc }
            .testTag("orders_list_item_${order.id}"),
        shape = LaundryTheme.shapes.card,
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        elevation = CardDefaults.cardElevation(defaultElevation = LaundryTheme.elevation.card),
        border = BorderStroke(1.dp, semantic.divider)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(LaundryTheme.spacing.md),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                FormattedOrderNumberText(
                    orderNumber = order.orderNumber,
                    modifier = Modifier
                        .weight(1f, fill = false)
                        .padding(end = 8.dp)
                        .testTag("orders_list_item_order_number_${order.id}")
                )
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    StatusIndicator(
                        label = orderStatusLabel(order.orderStatus),
                        tone = when (order.orderStatus) {
                            OrderStatus.RECEIVED -> StatusTone.INFO
                            OrderStatus.IN_PROGRESS -> StatusTone.WARNING
                            OrderStatus.READY_FOR_HANDOVER,
                            OrderStatus.PARTIALLY_HANDED_OVER,
                            OrderStatus.HANDED_OVER -> StatusTone.SUCCESS
                            OrderStatus.CANCELLED -> StatusTone.ERROR
                        }
                    )
                    StatusIndicator(
                        label = paymentStatusLabel(order.paymentStatus),
                        tone = when (order.paymentStatus) {
                            PaymentStatus.PAID -> StatusTone.SUCCESS
                            PaymentStatus.PARTIAL -> StatusTone.INFO
                            PaymentStatus.UNPAID -> StatusTone.WARNING
                        }
                    )
                }
            }

            Text(
                text = customerDisplay,
                style = MaterialTheme.typography.bodyMedium,
                fontWeight = FontWeight.Medium,
                color = MaterialTheme.colorScheme.onSurface
            )

            HorizontalDivider(color = semantic.divider)

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "${stringResource(R.string.orders_list_item_count, order.itemCount)} • ${M2Formatting.formatTimestamp(order.createdAt)}",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier
                        .weight(1f)
                        .padding(end = 8.dp)
                )
                Text(
                    text = M2Formatting.formatRupiah(order.grandTotal),
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.onSurface
                )
            }

            Row(
                modifier = Modifier
                    .align(Alignment.End)
                    .minimumInteractiveComponentSize()
                    .clickable(onClick = onClick)
                    .padding(horizontal = 4.dp)
                    .testTag("orders_list_item_open_detail_${order.id}"),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(2.dp)
            ) {
                Text(
                    text = stringResource(R.string.orders_card_open_detail_label),
                    style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.primary
                )
                Icon(
                    imageVector = Icons.AutoMirrored.Outlined.KeyboardArrowRight,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(18.dp)
                )
            }
        }
    }
}

@Composable
private fun orderFilterLabel(filter: OrderFilter): String {
    return when (filter) {
        OrderFilter.ALL -> stringResource(R.string.orders_filter_all)
        OrderFilter.NEW -> stringResource(R.string.orders_filter_new)
        OrderFilter.IN_PROGRESS -> stringResource(R.string.orders_filter_process)
        OrderFilter.WAITING_QC -> stringResource(R.string.orders_filter_qc)
        OrderFilter.READY -> stringResource(R.string.orders_filter_ready)
    }
}
