package com.nizamkhadijah.laundrymanagement.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.FactCheck
import androidx.compose.material.icons.automirrored.outlined.KeyboardArrowRight
import androidx.compose.material.icons.outlined.AccountBalanceWallet
import androidx.compose.material.icons.outlined.FiberNew
import androidx.compose.material.icons.outlined.History
import androidx.compose.material.icons.outlined.Inventory2
import androidx.compose.material.icons.outlined.LocalLaundryService
import androidx.compose.material.icons.outlined.PendingActions
import androidx.compose.material.icons.outlined.Schedule
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.VerticalDivider
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.nizamkhadijah.laundrymanagement.R
import com.nizamkhadijah.laundrymanagement.domain.model.DashboardMetricType
import com.nizamkhadijah.laundrymanagement.domain.model.DashboardSummaryItem
import com.nizamkhadijah.laundrymanagement.ui.components.EmptyStateCard
import com.nizamkhadijah.laundrymanagement.ui.components.MetricDisplay
import com.nizamkhadijah.laundrymanagement.ui.components.PrimaryActionCard
import com.nizamkhadijah.laundrymanagement.ui.components.SectionHeader
import com.nizamkhadijah.laundrymanagement.ui.navigation.MainDestination
import com.nizamkhadijah.laundrymanagement.ui.theme.CompactMetricTextStyle
import com.nizamkhadijah.laundrymanagement.ui.theme.LocalSemanticColors
import com.nizamkhadijah.laundrymanagement.ui.viewmodel.HomeUiState
import com.nizamkhadijah.laundrymanagement.ui.viewmodel.OrderFilter
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

@Composable
fun HomeScreen(
    uiState: HomeUiState,
    onNavigateToOrders: (OrderFilter) -> Unit,
    onNavigateToDestination: (MainDestination) -> Unit,
    modifier: Modifier = Modifier
) {
    var showUpcomingOrderDialog by remember { mutableStateOf(false) }

    val formattedDate = remember {
        val jakartaZone = ZoneId.of("Asia/Jakarta")
        val indonesianLocale = Locale.forLanguageTag("id-ID")
        val formatter = DateTimeFormatter.ofPattern("EEEE, d MMMM yyyy", indonesianLocale)
        LocalDate.now(jakartaZone).format(formatter).replaceFirstChar {
            if (it.isLowerCase()) it.titlecase(indonesianLocale) else it.toString()
        }
    }

    if (showUpcomingOrderDialog) {
        AlertDialog(
            onDismissRequest = { showUpcomingOrderDialog = false },
            title = {
                Text(
                    text = stringResource(R.string.dialog_upcoming_title),
                    style = MaterialTheme.typography.titleLarge
                )
            },
            text = {
                Text(
                    text = stringResource(R.string.dialog_upcoming_order_desc),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            },
            confirmButton = {
                TextButton(
                    onClick = { showUpcomingOrderDialog = false },
                    modifier = Modifier.testTag("upcoming_order_dialog_close")
                ) {
                    Text(text = stringResource(R.string.dialog_close))
                }
            }
        )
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
            verticalArrangement = Arrangement.spacedBy(20.dp)
        ) {
            item(key = "home_header") {
                BerandaHeader(
                    formattedDate = formattedDate,
                    onOpenSettings = { onNavigateToDestination(MainDestination.LAINNYA) }
                )
            }

            if (isWideTablet) {
                item(key = "tablet_dashboard_grid") {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(20.dp),
                        verticalAlignment = Alignment.Top
                    ) {
                        Column(
                            modifier = Modifier.weight(0.46f),
                            verticalArrangement = Arrangement.spacedBy(20.dp)
                        ) {
                            PrimaryActionCard(
                                title = stringResource(R.string.action_create_order),
                                description = stringResource(R.string.action_create_order_desc),
                                badgeLabel = stringResource(R.string.action_badge_upcoming),
                                onClick = { showUpcomingOrderDialog = true },
                                modifier = Modifier.testTag("primary_action_create_order")
                            )

                            FinanceOverviewSection(
                                items = uiState.financialHighlights,
                                onOpenFinance = { onNavigateToDestination(MainDestination.KEUANGAN) }
                            )
                        }

                        Column(
                            modifier = Modifier.weight(0.54f),
                            verticalArrangement = Arrangement.spacedBy(20.dp)
                        ) {
                            OperationalPipelineSection(
                                items = uiState.operationalSummaries,
                                onMetricClick = { metricType ->
                                    onNavigateToOrders(mapMetricToOrderFilter(metricType))
                                }
                            )
                        }
                    }
                }
            } else {
                item(key = "primary_action") {
                    PrimaryActionCard(
                        title = stringResource(R.string.action_create_order),
                        description = stringResource(R.string.action_create_order_desc),
                        badgeLabel = stringResource(R.string.action_badge_upcoming),
                        onClick = { showUpcomingOrderDialog = true },
                        modifier = Modifier.testTag("primary_action_create_order")
                    )
                }

                item(key = "finance_overview") {
                    FinanceOverviewSection(
                        items = uiState.financialHighlights,
                        onOpenFinance = { onNavigateToDestination(MainDestination.KEUANGAN) }
                    )
                }

                item(key = "operational_pipeline") {
                    OperationalPipelineSection(
                        items = uiState.operationalSummaries,
                        onMetricClick = { metricType ->
                            onNavigateToOrders(mapMetricToOrderFilter(metricType))
                        }
                    )
                }
            }

            item(key = "recent_activity") {
                Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    SectionHeader(
                        title = stringResource(R.string.home_section_activity_title),
                        trailingLabel = stringResource(R.string.state_label_empty)
                    )
                    EmptyStateCard(
                        title = stringResource(R.string.home_empty_activity_title),
                        description = stringResource(R.string.home_empty_activity_desc),
                        icon = Icons.Outlined.History
                    )
                }
            }

            item(key = "bottom_spacer") {
                Spacer(modifier = Modifier.height(8.dp))
            }
        }
    }
}

@Composable
private fun BerandaHeader(
    formattedDate: String,
    onOpenSettings: () -> Unit
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(3.dp)
        ) {
            Text(
                text = formattedDate,
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.secondary
            )
            Text(
                text = stringResource(R.string.home_greeting_default),
                style = MaterialTheme.typography.headlineMedium,
                color = MaterialTheme.colorScheme.onBackground
            )
            Text(
                text = stringResource(R.string.home_business_unconfigured),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }

        Surface(
            shape = MaterialTheme.shapes.small,
            color = MaterialTheme.colorScheme.surface,
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
        ) {
            IconButton(
                onClick = onOpenSettings,
                modifier = Modifier
                    .size(48.dp)
                    .testTag("home_open_settings_button")
            ) {
                Icon(
                    imageVector = Icons.Outlined.Settings,
                    contentDescription = stringResource(R.string.cd_open_settings),
                    tint = MaterialTheme.colorScheme.onSurface
                )
            }
        }
    }
}

@Composable
private fun FinanceOverviewSection(
    items: List<DashboardSummaryItem>,
    onOpenFinance: () -> Unit
) {
    val cashToday = items.firstOrNull { it.type == DashboardMetricType.ACTUAL_CASH_TODAY }
        ?: DashboardSummaryItem(type = DashboardMetricType.ACTUAL_CASH_TODAY, isCurrency = true)
    val pendingPayment = items.firstOrNull { it.type == DashboardMetricType.PENDING_PAYMENT }
        ?: DashboardSummaryItem(type = DashboardMetricType.PENDING_PAYMENT, isCurrency = true)

    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        SectionHeader(
            title = stringResource(R.string.home_section_finance_title)
        )

        Card(
            onClick = onOpenFinance,
            modifier = Modifier
                .fillMaxWidth()
                .testTag("card_financial_overview"),
            shape = MaterialTheme.shapes.medium,
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
        ) {
            BoxWithConstraints(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(16.dp)
            ) {
                val sideBySide = maxWidth >= 420.dp
                if (sideBySide) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(16.dp),
                        verticalAlignment = Alignment.Top
                    ) {
                        MetricDisplay(
                            label = metricLabel(cashToday.type),
                            value = stringResource(R.string.placeholder_currency_dash),
                            supportingText = stringResource(R.string.placeholder_no_db),
                            icon = metricIcon(cashToday.type),
                            iconTint = MaterialTheme.colorScheme.secondary,
                            emphasized = true,
                            modifier = Modifier
                                .weight(1f)
                                .testTag("card_${cashToday.type.name.lowercase()}")
                        )

                        VerticalDivider(
                            color = MaterialTheme.colorScheme.outlineVariant,
                            modifier = Modifier.height(78.dp)
                        )

                        MetricDisplay(
                            label = metricLabel(pendingPayment.type),
                            value = stringResource(R.string.placeholder_currency_dash),
                            supportingText = stringResource(R.string.placeholder_order_count_dash),
                            icon = metricIcon(pendingPayment.type),
                            iconTint = LocalSemanticColors.current.warning,
                            emphasized = true,
                            modifier = Modifier
                                .weight(1f)
                                .testTag("card_${pendingPayment.type.name.lowercase()}")
                        )
                    }
                } else {
                    Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
                        MetricDisplay(
                            label = metricLabel(cashToday.type),
                            value = stringResource(R.string.placeholder_currency_dash),
                            supportingText = stringResource(R.string.placeholder_no_db),
                            icon = metricIcon(cashToday.type),
                            iconTint = MaterialTheme.colorScheme.secondary,
                            emphasized = true,
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("card_${cashToday.type.name.lowercase()}")
                        )
                        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                        MetricDisplay(
                            label = metricLabel(pendingPayment.type),
                            value = stringResource(R.string.placeholder_currency_dash),
                            supportingText = stringResource(R.string.placeholder_order_count_dash),
                            icon = metricIcon(pendingPayment.type),
                            iconTint = LocalSemanticColors.current.warning,
                            emphasized = true,
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("card_${pendingPayment.type.name.lowercase()}")
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun OperationalPipelineSection(
    items: List<DashboardSummaryItem>,
    onMetricClick: (DashboardMetricType) -> Unit
) {
    val activePair = items.filter {
        it.type == DashboardMetricType.NEW_ORDERS || it.type == DashboardMetricType.IN_PROGRESS
    }
    val completionList = items.filter {
        it.type == DashboardMetricType.WAITING_QC ||
            it.type == DashboardMetricType.READY_FOR_PICKUP ||
            it.type == DashboardMetricType.NOT_PICKED_UP
    }

    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        SectionHeader(
            title = stringResource(R.string.home_section_operations_title)
        )

        // Primary Intake & Production Pair
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            activePair.forEach { item ->
                OperationalHighlightCard(
                    item = item,
                    onClick = { onMetricClick(item.type) },
                    modifier = Modifier.weight(1f)
                )
            }
        }

        // Secondary QC & Handover Queue Card
        Card(
            modifier = Modifier.fillMaxWidth(),
            shape = MaterialTheme.shapes.medium,
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
        ) {
            BoxWithConstraints(modifier = Modifier.fillMaxWidth()) {
                val horizontalThreeColumns = maxWidth >= 520.dp
                if (horizontalThreeColumns) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 4.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        completionList.forEachIndexed { index, item ->
                            CompactQueueColumnItem(
                                item = item,
                                onClick = { onMetricClick(item.type) },
                                modifier = Modifier.weight(1f)
                            )
                            if (index < completionList.lastIndex) {
                                VerticalDivider(
                                    color = MaterialTheme.colorScheme.outlineVariant,
                                    modifier = Modifier.height(64.dp)
                                )
                            }
                        }
                    }
                } else {
                    Column(modifier = Modifier.fillMaxWidth()) {
                        completionList.forEachIndexed { index, item ->
                            QueueStatusRow(
                                item = item,
                                onClick = { onMetricClick(item.type) }
                            )
                            if (index < completionList.lastIndex) {
                                HorizontalDivider(
                                    color = MaterialTheme.colorScheme.outlineVariant,
                                    modifier = Modifier.padding(horizontal = 16.dp)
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
private fun OperationalHighlightCard(
    item: DashboardSummaryItem,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val label = metricLabel(item.type)
    val tint = metricTint(item.type)

    Card(
        onClick = onClick,
        modifier = modifier.testTag("card_${item.type.name.lowercase()}"),
        shape = MaterialTheme.shapes.medium,
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
    ) {
        MetricDisplay(
            label = label,
            value = stringResource(R.string.placeholder_value_dash),
            supportingText = stringResource(R.string.placeholder_no_db),
            icon = metricIcon(item.type),
            iconTint = tint,
            emphasized = false,
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp)
        )
    }
}

@Composable
private fun CompactQueueColumnItem(
    item: DashboardSummaryItem,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val label = metricLabel(item.type)
    val tint = metricTint(item.type)

    Column(
        modifier = modifier
            .clickable(onClick = onClick)
            .padding(14.dp)
            .testTag("card_${item.type.name.lowercase()}"),
        verticalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Icon(
                imageVector = metricIcon(item.type),
                contentDescription = label,
                tint = tint,
                modifier = Modifier.size(16.dp)
            )
            Text(
                text = label,
                style = MaterialTheme.typography.titleSmall,
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
        Text(
            text = stringResource(R.string.placeholder_value_dash),
            style = CompactMetricTextStyle,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        Text(
            text = stringResource(R.string.placeholder_no_db),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}

@Composable
private fun QueueStatusRow(
    item: DashboardSummaryItem,
    onClick: () -> Unit
) {
    val label = metricLabel(item.type)
    val tint = metricTint(item.type)

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 56.dp)
            .clickable(onClick = onClick)
            .padding(horizontal = 16.dp, vertical = 12.dp)
            .testTag("card_${item.type.name.lowercase()}"),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Surface(
            shape = MaterialTheme.shapes.small,
            color = tint.copy(alpha = 0.12f),
            modifier = Modifier.size(34.dp)
        ) {
            Box(contentAlignment = Alignment.Center) {
                Icon(
                    imageVector = metricIcon(item.type),
                    contentDescription = label,
                    tint = tint,
                    modifier = Modifier.size(18.dp)
                )
            }
        }

        Column(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(2.dp)
        ) {
            Text(
                text = label,
                style = MaterialTheme.typography.titleSmall,
                color = MaterialTheme.colorScheme.onSurface
            )
            Text(
                text = stringResource(R.string.placeholder_no_db),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }

        Text(
            text = stringResource(R.string.placeholder_value_dash),
            style = CompactMetricTextStyle,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )

        Icon(
            imageVector = Icons.AutoMirrored.Outlined.KeyboardArrowRight,
            contentDescription = stringResource(R.string.cd_open_section),
            tint = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.size(18.dp)
        )
    }
}

private fun mapMetricToOrderFilter(metricType: DashboardMetricType): OrderFilter {
    return when (metricType) {
        DashboardMetricType.NEW_ORDERS -> OrderFilter.NEW
        DashboardMetricType.IN_PROGRESS -> OrderFilter.IN_PROGRESS
        DashboardMetricType.WAITING_QC -> OrderFilter.WAITING_QC
        DashboardMetricType.READY_FOR_PICKUP -> OrderFilter.READY
        DashboardMetricType.NOT_PICKED_UP -> OrderFilter.READY
        else -> OrderFilter.ALL
    }
}

@Composable
private fun metricLabel(type: DashboardMetricType): String {
    return when (type) {
        DashboardMetricType.NEW_ORDERS -> stringResource(R.string.metric_new_orders)
        DashboardMetricType.IN_PROGRESS -> stringResource(R.string.metric_in_progress)
        DashboardMetricType.WAITING_QC -> stringResource(R.string.metric_waiting_qc)
        DashboardMetricType.READY_FOR_PICKUP -> stringResource(R.string.metric_ready_pickup)
        DashboardMetricType.NOT_PICKED_UP -> stringResource(R.string.metric_not_picked_up)
        DashboardMetricType.PENDING_PAYMENT -> stringResource(R.string.metric_pending_payment)
        DashboardMetricType.ACTUAL_CASH_TODAY -> stringResource(R.string.metric_actual_cash_today)
    }
}

private fun metricIcon(type: DashboardMetricType): ImageVector {
    return when (type) {
        DashboardMetricType.NEW_ORDERS -> Icons.Outlined.FiberNew
        DashboardMetricType.IN_PROGRESS -> Icons.Outlined.LocalLaundryService
        DashboardMetricType.WAITING_QC -> Icons.AutoMirrored.Outlined.FactCheck
        DashboardMetricType.READY_FOR_PICKUP -> Icons.Outlined.Inventory2
        DashboardMetricType.NOT_PICKED_UP -> Icons.Outlined.Schedule
        DashboardMetricType.PENDING_PAYMENT -> Icons.Outlined.PendingActions
        DashboardMetricType.ACTUAL_CASH_TODAY -> Icons.Outlined.AccountBalanceWallet
    }
}

@Composable
private fun metricTint(type: DashboardMetricType): Color {
    val semantic = LocalSemanticColors.current
    return when (type) {
        DashboardMetricType.NEW_ORDERS -> MaterialTheme.colorScheme.primary
        DashboardMetricType.IN_PROGRESS -> MaterialTheme.colorScheme.secondary
        DashboardMetricType.WAITING_QC -> semantic.warning
        DashboardMetricType.READY_FOR_PICKUP -> semantic.success
        DashboardMetricType.NOT_PICKED_UP -> semantic.warning
        DashboardMetricType.PENDING_PAYMENT -> semantic.warning
        DashboardMetricType.ACTUAL_CASH_TODAY -> MaterialTheme.colorScheme.secondary
    }
}
