package com.nizamkhadijah.laundrymanagement.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.FactCheck
import androidx.compose.material.icons.automirrored.outlined.KeyboardArrowRight
import androidx.compose.material.icons.automirrored.outlined.ReceiptLong
import androidx.compose.material.icons.outlined.AccountBalanceWallet
import androidx.compose.material.icons.outlined.Checklist
import androidx.compose.material.icons.outlined.FiberNew
import androidx.compose.material.icons.outlined.History
import androidx.compose.material.icons.outlined.Inventory2
import androidx.compose.material.icons.outlined.LocalLaundryService
import androidx.compose.material.icons.outlined.PendingActions
import androidx.compose.material.icons.outlined.Schedule
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.size
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.nizamkhadijah.laundrymanagement.R
import com.nizamkhadijah.laundrymanagement.domain.model.DashboardMetricType
import com.nizamkhadijah.laundrymanagement.domain.model.DashboardSummaryItem
import com.nizamkhadijah.laundrymanagement.domain.model.OnboardingProgressSummary
import com.nizamkhadijah.laundrymanagement.domain.model.OnboardingStepCode
import com.nizamkhadijah.laundrymanagement.ui.components.AttentionStatusRow
import com.nizamkhadijah.laundrymanagement.ui.components.DashboardHeroHeader
import com.nizamkhadijah.laundrymanagement.ui.components.EmptyStateCard
import com.nizamkhadijah.laundrymanagement.ui.components.GradientSummaryCard
import com.nizamkhadijah.laundrymanagement.ui.components.OperationalStatusCard
import com.nizamkhadijah.laundrymanagement.ui.components.QuickOrderActionCard
import com.nizamkhadijah.laundrymanagement.ui.components.SectionHeader
import com.nizamkhadijah.laundrymanagement.ui.components.StatusIndicator
import com.nizamkhadijah.laundrymanagement.ui.components.StatusTone
import com.nizamkhadijah.laundrymanagement.ui.navigation.MainDestination
import com.nizamkhadijah.laundrymanagement.ui.theme.LaundryTheme
import com.nizamkhadijah.laundrymanagement.ui.util.M2Formatting
import com.nizamkhadijah.laundrymanagement.ui.viewmodel.HomeCashInMetricState
import com.nizamkhadijah.laundrymanagement.ui.viewmodel.HomeOrdersTodayMetricState
import com.nizamkhadijah.laundrymanagement.ui.viewmodel.HomeUiState
import com.nizamkhadijah.laundrymanagement.ui.viewmodel.OrderFilter
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

@Composable
fun HomeScreen(
    uiState: HomeUiState,
    onNavigateToOrders: (OrderFilter) -> Unit,
    onNavigateToDestination: (MainDestination) -> Unit,
    modifier: Modifier = Modifier,
    isFinanceAccessEnabled: Boolean = false,
    isOwnerOnboardingAccessEnabled: Boolean = false,
    onboardingProgressSummary: OnboardingProgressSummary? = null,
    onOpenOnboardingProgress: (() -> Unit)? = null,
    refreshSessionKey: String = "",
    onRefresh: () -> Unit = {},
    onRetryCashInToday: () -> Unit = {},
    onRetryOrdersToday: () -> Unit = {},
    unreadNotificationCount: Int = 0,
    onOpenNotifications: (() -> Unit)? = null
) {
    var showUpcomingOrderDialog by remember { mutableStateOf(false) }
    val currentOnRefresh by rememberUpdatedState(onRefresh)
    val lifecycleOwner = LocalLifecycleOwner.current

    // Reload once when Home enters composition or when the active session key changes.
    LaunchedEffect(refreshSessionKey) {
        currentOnRefresh()
    }

    // Reload when the app returns to foreground while Home is active, without double-fetching on initial resume.
    DisposableEffect(lifecycleOwner) {
        var hasLeftForeground = false
        val observer = LifecycleEventObserver { _, event ->
            when (event) {
                Lifecycle.Event.ON_PAUSE,
                Lifecycle.Event.ON_STOP -> hasLeftForeground = true
                Lifecycle.Event.ON_RESUME -> {
                    if (hasLeftForeground) {
                        hasLeftForeground = false
                        currentOnRefresh()
                    }
                }
                else -> Unit
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose {
            lifecycleOwner.lifecycle.removeObserver(observer)
        }
    }

    val jakartaZone = remember { ZoneId.of("Asia/Jakarta") }
    val formattedDate = remember {
        val indonesianLocale = Locale.forLanguageTag("id-ID")
        val formatter = DateTimeFormatter.ofPattern("EEEE, d MMMM yyyy", indonesianLocale)
        LocalDate.now(jakartaZone).format(formatter).replaceFirstChar {
            if (it.isLowerCase()) it.titlecase(indonesianLocale) else it.toString()
        }
    }
    val greeting = timeOfDayGreeting(hourOfDay = remember { LocalTime.now(jakartaZone).hour })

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

    val cashTodayItem = uiState.financialHighlights.firstOrNull {
        it.type == DashboardMetricType.ACTUAL_CASH_TODAY
    } ?: DashboardSummaryItem(type = DashboardMetricType.ACTUAL_CASH_TODAY, isCurrency = true)

    val pendingPaymentItem = uiState.financialHighlights.firstOrNull {
        it.type == DashboardMetricType.PENDING_PAYMENT
    } ?: DashboardSummaryItem(type = DashboardMetricType.PENDING_PAYMENT, isCurrency = true)

    val notPickedUpItem = uiState.operationalSummaries.firstOrNull {
        it.type == DashboardMetricType.NOT_PICKED_UP
    } ?: DashboardSummaryItem(type = DashboardMetricType.NOT_PICKED_UP)

    val operationalStatusItems = listOf(
        DashboardMetricType.NEW_ORDERS,
        DashboardMetricType.IN_PROGRESS,
        DashboardMetricType.WAITING_QC,
        DashboardMetricType.READY_FOR_PICKUP
    ).map { metricType ->
        uiState.operationalSummaries.firstOrNull { it.type == metricType }
            ?: DashboardSummaryItem(type = metricType)
    }

    BoxWithConstraints(
        modifier = modifier.fillMaxSize(),
        contentAlignment = Alignment.TopCenter
    ) {
        val isWideTablet = maxWidth >= 840.dp
        val isTabletWidth = maxWidth >= 600.dp
        val isCompactLandscape = maxWidth > maxHeight && maxWidth >= 600.dp
        val horizontalPadding = if (isTabletWidth) 24.dp else 16.dp

        Column(modifier = Modifier.fillMaxSize()) {
            LazyColumn(
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(bottom = 20.dp),
                verticalArrangement = Arrangement.spacedBy(20.dp),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                item(key = "hero_header") {
                    DashboardHeroHeader(
                        appName = stringResource(R.string.app_name),
                        greeting = greeting,
                        formattedDate = formattedDate,
                        businessStatus = uiState.configuredBusinessName
                            ?: stringResource(R.string.home_business_unconfigured),
                        offlineLabel = stringResource(R.string.status_offline_ready),
                        isCompactLandscape = isCompactLandscape,
                        isTabletWidth = isTabletWidth,
                        unreadNotificationCount = unreadNotificationCount,
                        onOpenNotifications = onOpenNotifications
                    )
                }

                if (isOwnerOnboardingAccessEnabled && onOpenOnboardingProgress != null) {
                    item(key = "owner_onboarding_progress_entry") {
                        OwnerOnboardingProgressEntryCard(
                            summary = onboardingProgressSummary,
                            onClick = onOpenOnboardingProgress,
                            modifier = Modifier
                                .fillMaxWidth()
                                .widthIn(max = 1040.dp)
                                .padding(horizontal = horizontalPadding)
                        )
                    }
                }

                if (isWideTablet) {
                    item(key = "tablet_top_summary_and_activity") {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .widthIn(max = 1040.dp)
                                .padding(horizontal = horizontalPadding),
                            horizontalArrangement = Arrangement.spacedBy(20.dp),
                            verticalAlignment = Alignment.Top
                        ) {
                            Column(
                                modifier = Modifier.weight(0.52f),
                                verticalArrangement = Arrangement.spacedBy(18.dp)
                            ) {
                                SummaryHighlightsSection(
                                    cashTodayItem = cashTodayItem,
                                    cashInTodayState = uiState.cashInTodayState,
                                    ordersTodayState = uiState.ordersTodayState,
                                    onOpenFinance = {
                                        if (isFinanceAccessEnabled) {
                                            onNavigateToDestination(MainDestination.KEUANGAN)
                                        }
                                    },
                                    onOpenOrders = { onNavigateToOrders(OrderFilter.ALL) },
                                    onRetryCashInToday = onRetryCashInToday,
                                    onRetryOrdersToday = onRetryOrdersToday
                                )

                                QuickOrderActionCard(
                                    title = stringResource(R.string.action_create_order),
                                    description = stringResource(R.string.action_create_order_desc),
                                    badgeLabel = stringResource(R.string.action_badge_upcoming),
                                    onClick = { showUpcomingOrderDialog = true },
                                    modifier = Modifier.testTag("primary_action_create_order")
                                )
                            }

                            Column(
                                modifier = Modifier.weight(0.48f),
                                verticalArrangement = Arrangement.spacedBy(18.dp)
                            ) {
                                AttentionSection(
                                    notPickedUpItem = notPickedUpItem,
                                    pendingPaymentItem = pendingPaymentItem,
                                    onOpenReadyOrders = { onNavigateToOrders(OrderFilter.READY) },
                                    onOpenFinance = {
                                        if (isFinanceAccessEnabled) {
                                            onNavigateToDestination(MainDestination.KEUANGAN)
                                        }
                                    }
                                )

                                RecentActivitySection()
                            }
                        }
                    }

                    item(key = "tablet_operational_status_grid") {
                        OperationalStatusSection(
                            items = operationalStatusItems,
                            columns = 4,
                            onMetricClick = { metricType ->
                                onNavigateToOrders(mapMetricToOrderFilter(metricType))
                            },
                            modifier = Modifier
                                .fillMaxWidth()
                                .widthIn(max = 1040.dp)
                                .padding(horizontal = horizontalPadding)
                        )
                    }
                } else {
                    item(key = "summary_highlights") {
                        SummaryHighlightsSection(
                            cashTodayItem = cashTodayItem,
                            cashInTodayState = uiState.cashInTodayState,
                            ordersTodayState = uiState.ordersTodayState,
                            onOpenFinance = {
                                if (isFinanceAccessEnabled) {
                                    onNavigateToDestination(MainDestination.KEUANGAN)
                                }
                            },
                            onOpenOrders = { onNavigateToOrders(OrderFilter.ALL) },
                            onRetryCashInToday = onRetryCashInToday,
                            onRetryOrdersToday = onRetryOrdersToday,
                            modifier = Modifier
                                .fillMaxWidth()
                                .widthIn(max = 1040.dp)
                                .padding(horizontal = horizontalPadding)
                        )
                    }

                    item(key = "operational_status_grid") {
                        OperationalStatusSection(
                            items = operationalStatusItems,
                            columns = if (isCompactLandscape) 4 else 2,
                            onMetricClick = { metricType ->
                                onNavigateToOrders(mapMetricToOrderFilter(metricType))
                            },
                            modifier = Modifier
                                .fillMaxWidth()
                                .widthIn(max = 1040.dp)
                                .padding(horizontal = horizontalPadding)
                        )
                    }

                    item(key = "quick_order_action") {
                        QuickOrderActionCard(
                            title = stringResource(R.string.action_create_order),
                            description = stringResource(R.string.action_create_order_desc),
                            badgeLabel = stringResource(R.string.action_badge_upcoming),
                            onClick = { showUpcomingOrderDialog = true },
                            modifier = Modifier
                                .fillMaxWidth()
                                .widthIn(max = 1040.dp)
                                .padding(horizontal = horizontalPadding)
                                .testTag("primary_action_create_order")
                        )
                    }

                    item(key = "attention_section") {
                        AttentionSection(
                            notPickedUpItem = notPickedUpItem,
                            pendingPaymentItem = pendingPaymentItem,
                            onOpenReadyOrders = { onNavigateToOrders(OrderFilter.READY) },
                            onOpenFinance = {
                                if (isFinanceAccessEnabled) {
                                    onNavigateToDestination(MainDestination.KEUANGAN)
                                }
                            },
                            modifier = Modifier
                                .fillMaxWidth()
                                .widthIn(max = 1040.dp)
                                .padding(horizontal = horizontalPadding)
                        )
                    }

                    item(key = "recent_activity") {
                        RecentActivitySection(
                            modifier = Modifier
                                .fillMaxWidth()
                                .widthIn(max = 1040.dp)
                                .padding(horizontal = horizontalPadding)
                        )
                    }
                }

                item(key = "bottom_spacer") {
                    Spacer(modifier = Modifier.height(4.dp))
                }
            }
        }
    }
}

@Composable
private fun OwnerOnboardingProgressEntryCard(
    summary: OnboardingProgressSummary?,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val totalCount = summary?.totalCount ?: OnboardingStepCode.entries.size
    val completedCount = summary?.completedCount ?: 0

    Card(
        onClick = onClick,
        modifier = modifier
            .heightIn(min = 64.dp)
            .minimumInteractiveComponentSize()
            .testTag("home_open_onboarding_progress_button"),
        shape = LaundryTheme.shapes.card,
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        elevation = CardDefaults.cardElevation(defaultElevation = LaundryTheme.elevation.card),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.4f))
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 14.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Surface(
                shape = MaterialTheme.shapes.small,
                color = MaterialTheme.colorScheme.primaryContainer,
                modifier = Modifier.size(40.dp)
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Icon(
                        imageVector = Icons.Outlined.Checklist,
                        contentDescription = stringResource(R.string.home_onboarding_progress_title),
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(20.dp)
                    )
                }
            }

            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(2.dp)
            ) {
                Text(
                    text = stringResource(R.string.home_onboarding_progress_title),
                    style = MaterialTheme.typography.titleSmall,
                    color = MaterialTheme.colorScheme.onSurface
                )
                Text(
                    text = if (summary != null) {
                        stringResource(
                            R.string.onboarding_progress_summary_count,
                            completedCount,
                            totalCount
                        )
                    } else {
                        stringResource(R.string.home_onboarding_progress_desc)
                    },
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }

            StatusIndicator(
                label = stringResource(R.string.home_onboarding_progress_action),
                tone = StatusTone.INFO
            )

            Icon(
                imageVector = Icons.AutoMirrored.Outlined.KeyboardArrowRight,
                contentDescription = stringResource(R.string.home_onboarding_progress_action),
                tint = MaterialTheme.colorScheme.primary,
                modifier = Modifier.size(20.dp)
            )
        }
    }
}

@Composable
private fun SummaryHighlightsSection(
    cashTodayItem: DashboardSummaryItem,
    cashInTodayState: HomeCashInMetricState,
    ordersTodayState: HomeOrdersTodayMetricState,
    onOpenFinance: () -> Unit,
    onOpenOrders: () -> Unit,
    onRetryCashInToday: () -> Unit,
    onRetryOrdersToday: () -> Unit,
    modifier: Modifier = Modifier
) {
    Column(
        modifier = modifier,
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        SectionHeader(
            title = stringResource(R.string.home_section_summary_title)
        )

        BoxWithConstraints(modifier = Modifier.fillMaxWidth()) {
            val sideBySide = maxWidth >= 320.dp
            if (sideBySide) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    CashInTodaySummaryCard(
                        cashTodayItem = cashTodayItem,
                        state = cashInTodayState,
                        onOpenFinance = onOpenFinance,
                        onRetry = onRetryCashInToday,
                        modifier = Modifier.weight(1f)
                    )
                    OrdersTodaySummaryCard(
                        state = ordersTodayState,
                        onOpenOrders = onOpenOrders,
                        onRetry = onRetryOrdersToday,
                        modifier = Modifier.weight(1f)
                    )
                }
            } else {
                Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    CashInTodaySummaryCard(
                        cashTodayItem = cashTodayItem,
                        state = cashInTodayState,
                        onOpenFinance = onOpenFinance,
                        onRetry = onRetryCashInToday,
                        modifier = Modifier.fillMaxWidth()
                    )
                    OrdersTodaySummaryCard(
                        state = ordersTodayState,
                        onOpenOrders = onOpenOrders,
                        onRetry = onRetryOrdersToday,
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            }
        }
    }
}

@Composable
private fun CashInTodaySummaryCard(
    cashTodayItem: DashboardSummaryItem,
    state: HomeCashInMetricState,
    onOpenFinance: () -> Unit,
    onRetry: () -> Unit,
    modifier: Modifier = Modifier
) {
    val label = stringResource(R.string.summary_revenue_today_label)
    val value = when (state) {
        HomeCashInMetricState.Loading -> ""
        is HomeCashInMetricState.Success -> M2Formatting.formatRupiah(state.totalNetReceived)
        is HomeCashInMetricState.Error -> stringResource(R.string.home_metric_error_value)
    }
    val supportingText = when (state) {
        HomeCashInMetricState.Loading -> stringResource(R.string.home_metric_loading)
        is HomeCashInMetricState.Success -> if (state.totalNetReceived == 0L) {
            stringResource(R.string.home_metric_cash_in_empty)
        } else {
            stringResource(R.string.home_metric_cash_in_supporting)
        }
        is HomeCashInMetricState.Error -> stringResource(R.string.home_metric_error_retry_hint)
    }
    val statusTestTag = when (state) {
        HomeCashInMetricState.Loading -> "home_cash_in_loading"
        is HomeCashInMetricState.Error -> "home_cash_in_error"
        is HomeCashInMetricState.Success -> null
    }

    GradientSummaryCard(
        label = label,
        value = value,
        supportingText = supportingText,
        icon = Icons.Outlined.AccountBalanceWallet,
        gradient = LaundryTheme.gradients.primaryBlue,
        onClick = if (state is HomeCashInMetricState.Error) onRetry else onOpenFinance,
        isLoading = state is HomeCashInMetricState.Loading,
        isError = state is HomeCashInMetricState.Error,
        statusTestTag = statusTestTag,
        modifier = modifier.testTag("card_${cashTodayItem.type.name.lowercase()}")
    )
}

@Composable
private fun OrdersTodaySummaryCard(
    state: HomeOrdersTodayMetricState,
    onOpenOrders: () -> Unit,
    onRetry: () -> Unit,
    modifier: Modifier = Modifier
) {
    val label = stringResource(R.string.summary_orders_today_label)
    val value = when (state) {
        HomeOrdersTodayMetricState.Loading -> ""
        is HomeOrdersTodayMetricState.Success -> state.totalCount.toString()
        is HomeOrdersTodayMetricState.Error -> stringResource(R.string.home_metric_error_value)
    }
    val supportingText = when (state) {
        HomeOrdersTodayMetricState.Loading -> stringResource(R.string.home_metric_loading)
        is HomeOrdersTodayMetricState.Success -> if (state.totalCount == 0) {
            stringResource(R.string.home_metric_orders_empty)
        } else {
            stringResource(R.string.home_metric_orders_supporting)
        }
        is HomeOrdersTodayMetricState.Error -> stringResource(R.string.home_metric_error_retry_hint)
    }
    val statusTestTag = when (state) {
        HomeOrdersTodayMetricState.Loading -> "home_orders_today_loading"
        is HomeOrdersTodayMetricState.Error -> "home_orders_today_error"
        is HomeOrdersTodayMetricState.Success -> null
    }

    GradientSummaryCard(
        label = label,
        value = value,
        supportingText = supportingText,
        icon = Icons.AutoMirrored.Outlined.ReceiptLong,
        gradient = LaundryTheme.gradients.secondaryViolet,
        onClick = if (state is HomeOrdersTodayMetricState.Error) onRetry else onOpenOrders,
        isLoading = state is HomeOrdersTodayMetricState.Loading,
        isError = state is HomeOrdersTodayMetricState.Error,
        statusTestTag = statusTestTag,
        modifier = modifier.testTag("card_orders_today")
    )
}

@Composable
private fun OperationalStatusSection(
    items: List<DashboardSummaryItem>,
    columns: Int,
    onMetricClick: (DashboardMetricType) -> Unit,
    modifier: Modifier = Modifier
) {
    Column(
        modifier = modifier,
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        SectionHeader(
            title = stringResource(R.string.home_section_operations_title)
        )

        val rows = items.chunked(columns)
        Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
            rows.forEach { rowItems ->
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    rowItems.forEach { item ->
                        OperationalStatusCard(
                            label = metricLabel(item.type),
                            value = stringResource(R.string.placeholder_value_dash),
                            supportingText = stringResource(R.string.placeholder_no_db),
                            icon = metricIcon(item.type),
                            iconTint = metricTint(item.type),
                            onClick = { onMetricClick(item.type) },
                            modifier = Modifier
                                .weight(1f)
                                .testTag("card_${item.type.name.lowercase()}")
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
private fun AttentionSection(
    notPickedUpItem: DashboardSummaryItem,
    pendingPaymentItem: DashboardSummaryItem,
    onOpenReadyOrders: () -> Unit,
    onOpenFinance: () -> Unit,
    modifier: Modifier = Modifier
) {
    Column(
        modifier = modifier,
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        SectionHeader(
            title = stringResource(R.string.home_section_attention_title)
        )

        Card(
            modifier = Modifier.fillMaxWidth(),
            shape = LaundryTheme.shapes.card,
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
            elevation = CardDefaults.cardElevation(defaultElevation = LaundryTheme.elevation.card),
            border = BorderStroke(1.dp, LaundryTheme.colors.border)
        ) {
            Column(modifier = Modifier.fillMaxWidth()) {
                AttentionStatusRow(
                    label = metricLabel(notPickedUpItem.type),
                    value = stringResource(R.string.placeholder_value_dash),
                    supportingText = stringResource(R.string.placeholder_no_db),
                    icon = metricIcon(notPickedUpItem.type),
                    accentColor = LaundryTheme.colors.warning,
                    onClick = onOpenReadyOrders,
                    modifier = Modifier.testTag("card_${notPickedUpItem.type.name.lowercase()}")
                )
                HorizontalDivider(
                    color = LaundryTheme.colors.divider,
                    modifier = Modifier.padding(horizontal = 16.dp)
                )
                AttentionStatusRow(
                    label = metricLabel(pendingPaymentItem.type),
                    value = stringResource(R.string.placeholder_currency_dash),
                    supportingText = stringResource(R.string.placeholder_order_count_dash),
                    icon = metricIcon(pendingPaymentItem.type),
                    accentColor = LaundryTheme.colors.info,
                    onClick = onOpenFinance,
                    modifier = Modifier.testTag("card_${pendingPaymentItem.type.name.lowercase()}")
                )
            }
        }
    }
}

@Composable
private fun RecentActivitySection(
    modifier: Modifier = Modifier
) {
    Column(
        modifier = modifier,
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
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

@Composable
private fun timeOfDayGreeting(hourOfDay: Int): String {
    return when (hourOfDay) {
        in 4..10 -> stringResource(R.string.home_greeting_morning)
        in 11..14 -> stringResource(R.string.home_greeting_afternoon)
        in 15..17 -> stringResource(R.string.home_greeting_evening)
        else -> stringResource(R.string.home_greeting_night)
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
    return when (type) {
        DashboardMetricType.NEW_ORDERS -> MaterialTheme.colorScheme.primary
        DashboardMetricType.IN_PROGRESS -> MaterialTheme.colorScheme.secondary
        DashboardMetricType.WAITING_QC -> LaundryTheme.colors.warning
        DashboardMetricType.READY_FOR_PICKUP -> LaundryTheme.colors.success
        DashboardMetricType.NOT_PICKED_UP -> LaundryTheme.colors.warning
        DashboardMetricType.PENDING_PAYMENT -> LaundryTheme.colors.info
        DashboardMetricType.ACTUAL_CASH_TODAY -> MaterialTheme.colorScheme.primary
    }
}
