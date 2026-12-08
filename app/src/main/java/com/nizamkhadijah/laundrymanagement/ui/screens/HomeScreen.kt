package com.nizamkhadijah.laundrymanagement.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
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
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowForward
import androidx.compose.material.icons.outlined.AccountBalanceWallet
import androidx.compose.material.icons.outlined.FactCheck
import androidx.compose.material.icons.outlined.FiberNew
import androidx.compose.material.icons.outlined.Inventory2
import androidx.compose.material.icons.outlined.LocalLaundryService
import androidx.compose.material.icons.outlined.PendingActions
import androidx.compose.material.icons.outlined.Schedule
import androidx.compose.material.icons.outlined.Storage
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.nizamkhadijah.laundrymanagement.R
import com.nizamkhadijah.laundrymanagement.domain.model.DashboardMetricType
import com.nizamkhadijah.laundrymanagement.domain.model.DashboardSummaryItem
import com.nizamkhadijah.laundrymanagement.ui.components.EmptyStateCard
import com.nizamkhadijah.laundrymanagement.ui.navigation.MainDestination
import com.nizamkhadijah.laundrymanagement.ui.viewmodel.HomeUiState
import com.nizamkhadijah.laundrymanagement.ui.viewmodel.OrderFilter

@Composable
fun HomeScreen(
    uiState: HomeUiState,
    onNavigateToOrders: (OrderFilter) -> Unit,
    onNavigateToDestination: (MainDestination) -> Unit,
    modifier: Modifier = Modifier
) {
    Box(
        modifier = modifier.fillMaxSize(),
        contentAlignment = Alignment.TopCenter
    ) {
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .widthIn(max = 960.dp),
            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 16.dp),
            verticalArrangement = Arrangement.spacedBy(20.dp)
        ) {
            item(key = "home_header") {
                HomeHeaderSection()
            }

            item(key = "finance_section") {
                Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Text(
                        text = stringResource(R.string.home_section_finance_title),
                        style = MaterialTheme.typography.titleMedium,
                        color = MaterialTheme.colorScheme.onBackground
                    )
                    FinancialHighlightGrid(
                        items = uiState.financialHighlights,
                        onOpenFinance = { onNavigateToDestination(MainDestination.KEUANGAN) }
                    )
                }
            }

            item(key = "operations_section") {
                Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Text(
                        text = stringResource(R.string.home_section_operations_title),
                        style = MaterialTheme.typography.titleMedium,
                        color = MaterialTheme.colorScheme.onBackground
                    )
                    OperationalSummaryGrid(
                        items = uiState.operationalSummaries,
                        onCardClick = { metricType ->
                            val filter = when (metricType) {
                                DashboardMetricType.NEW_ORDERS -> OrderFilter.NEW
                                DashboardMetricType.IN_PROGRESS -> OrderFilter.IN_PROGRESS
                                DashboardMetricType.WAITING_QC -> OrderFilter.WAITING_QC
                                DashboardMetricType.READY_FOR_PICKUP -> OrderFilter.READY
                                DashboardMetricType.NOT_PICKED_UP -> OrderFilter.READY
                                else -> OrderFilter.ALL
                            }
                            onNavigateToOrders(filter)
                        }
                    )
                }
            }

            item(key = "system_empty_banner") {
                Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Text(
                        text = stringResource(R.string.home_section_system_title),
                        style = MaterialTheme.typography.titleMedium,
                        color = MaterialTheme.colorScheme.onBackground
                    )
                    EmptyStateCard(
                        title = stringResource(R.string.home_empty_banner_title),
                        description = stringResource(R.string.home_empty_banner_desc),
                        icon = Icons.Outlined.Storage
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
private fun HomeHeaderSection() {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            Text(
                text = stringResource(R.string.nav_home),
                style = MaterialTheme.typography.headlineMedium,
                color = MaterialTheme.colorScheme.onBackground
            )
            Text(
                text = stringResource(R.string.app_shell_subtitle),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
        Surface(
            color = MaterialTheme.colorScheme.surfaceVariant,
            shape = MaterialTheme.shapes.small,
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
        ) {
            Text(
                text = stringResource(R.string.state_label_empty),
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp)
            )
        }
    }
}

@Composable
private fun FinancialHighlightGrid(
    items: List<DashboardSummaryItem>,
    onOpenFinance: () -> Unit
) {
    BoxWithConstraints(modifier = Modifier.fillMaxWidth()) {
        val useTwoColumns = maxWidth >= 520.dp
        if (useTwoColumns) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                items.forEach { item ->
                    FinancialHighlightCard(
                        item = item,
                        onClick = onOpenFinance,
                        modifier = Modifier.weight(1f)
                    )
                }
            }
        } else {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                items.forEach { item ->
                    FinancialHighlightCard(
                        item = item,
                        onClick = onOpenFinance,
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            }
        }
    }
}

@Composable
private fun FinancialHighlightCard(
    item: DashboardSummaryItem,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val isCashCard = item.type == DashboardMetricType.ACTUAL_CASH_TODAY
    val label = metricLabel(item.type)
    val icon = metricIcon(item.type)

    val gradientColors = if (isCashCard) {
        listOf(
            MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.72f),
            MaterialTheme.colorScheme.surface
        )
    } else {
        listOf(
            MaterialTheme.colorScheme.tertiaryContainer.copy(alpha = 0.62f),
            MaterialTheme.colorScheme.surface
        )
    }

    val accentColor = if (isCashCard) {
        MaterialTheme.colorScheme.primary
    } else {
        MaterialTheme.colorScheme.tertiary
    }

    Card(
        onClick = onClick,
        modifier = modifier.testTag("card_${item.type.name.lowercase()}"),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .background(Brush.linearGradient(gradientColors))
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Surface(
                    shape = CircleShape,
                    color = accentColor.copy(alpha = 0.14f),
                    modifier = Modifier.size(38.dp)
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(
                            imageVector = icon,
                            contentDescription = label,
                            tint = accentColor,
                            modifier = Modifier.size(20.dp)
                        )
                    }
                }
                Icon(
                    imageVector = Icons.AutoMirrored.Outlined.ArrowForward,
                    contentDescription = stringResource(R.string.cd_open_section),
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(18.dp)
                )
            }

            Text(
                text = label,
                style = MaterialTheme.typography.titleSmall,
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis
            )

            Text(
                text = stringResource(R.string.placeholder_currency_dash),
                style = MaterialTheme.typography.headlineSmall.copy(fontWeight = FontWeight.Bold),
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )

            Text(
                text = stringResource(R.string.placeholder_no_db),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}

@Composable
private fun OperationalSummaryGrid(
    items: List<DashboardSummaryItem>,
    onCardClick: (DashboardMetricType) -> Unit
) {
    BoxWithConstraints(modifier = Modifier.fillMaxWidth()) {
        val columns = when {
            maxWidth >= 780.dp -> 3
            else -> 2
        }
        val rows = items.chunked(columns)

        Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
            rows.forEach { rowItems ->
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    rowItems.forEach { item ->
                        OperationalMetricCard(
                            item = item,
                            onClick = { onCardClick(item.type) },
                            modifier = Modifier.weight(1f)
                        )
                    }
                    repeat(columns - rowItems.size) {
                        Spacer(modifier = Modifier.weight(1f))
                    }
                }
            }
        }
    }
}

@Composable
private fun OperationalMetricCard(
    item: DashboardSummaryItem,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val label = metricLabel(item.type)
    val icon = metricIcon(item.type)
    val tint = metricTint(item.type)

    Card(
        onClick = onClick,
        modifier = modifier.testTag("card_${item.type.name.lowercase()}"),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Surface(
                shape = MaterialTheme.shapes.small,
                color = tint.copy(alpha = 0.13f),
                modifier = Modifier.size(36.dp)
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Icon(
                        imageVector = icon,
                        contentDescription = label,
                        tint = tint,
                        modifier = Modifier.size(20.dp)
                    )
                }
            }

            Text(
                text = label,
                style = MaterialTheme.typography.titleSmall,
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis
            )

            Text(
                text = stringResource(R.string.placeholder_value_dash),
                style = MaterialTheme.typography.headlineSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )

            Text(
                text = stringResource(R.string.state_empty_title),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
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
        DashboardMetricType.WAITING_QC -> Icons.Outlined.FactCheck
        DashboardMetricType.READY_FOR_PICKUP -> Icons.Outlined.Inventory2
        DashboardMetricType.NOT_PICKED_UP -> Icons.Outlined.Schedule
        DashboardMetricType.PENDING_PAYMENT -> Icons.Outlined.PendingActions
        DashboardMetricType.ACTUAL_CASH_TODAY -> Icons.Outlined.AccountBalanceWallet
    }
}

@Composable
private fun metricTint(type: DashboardMetricType): Color {
    return when (type) {
        DashboardMetricType.NEW_ORDERS -> MaterialTheme.colorScheme.primary
        DashboardMetricType.IN_PROGRESS -> MaterialTheme.colorScheme.secondary
        DashboardMetricType.WAITING_QC -> MaterialTheme.colorScheme.tertiary
        DashboardMetricType.READY_FOR_PICKUP -> MaterialTheme.colorScheme.primary
        DashboardMetricType.NOT_PICKED_UP -> MaterialTheme.colorScheme.tertiary
        DashboardMetricType.PENDING_PAYMENT -> MaterialTheme.colorScheme.tertiary
        DashboardMetricType.ACTUAL_CASH_TODAY -> MaterialTheme.colorScheme.primary
    }
}
