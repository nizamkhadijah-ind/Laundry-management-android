package com.nizamkhadijah.laundrymanagement.ui.screens

import androidx.compose.foundation.BorderStroke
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
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.AccountBalanceWallet
import androidx.compose.material.icons.outlined.ErrorOutline
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material.icons.outlined.Lock
import androidx.compose.material.icons.outlined.PendingActions
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.VerticalDivider
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.nizamkhadijah.laundrymanagement.R
import com.nizamkhadijah.laundrymanagement.ui.components.MetricDisplay
import com.nizamkhadijah.laundrymanagement.ui.theme.LaundryTheme
import com.nizamkhadijah.laundrymanagement.ui.theme.LocalSemanticColors
import com.nizamkhadijah.laundrymanagement.ui.util.M2Formatting
import androidx.activity.compose.BackHandler
import androidx.compose.material3.ScrollableTabRow
import androidx.compose.material3.Tab
import androidx.compose.material3.TextButton
import androidx.compose.material3.minimumInteractiveComponentSize
import com.nizamkhadijah.laundrymanagement.ui.screens.finance.FinanceAccountsAndExpensesTab
import com.nizamkhadijah.laundrymanagement.ui.screens.finance.FinanceControlTab
import com.nizamkhadijah.laundrymanagement.ui.screens.finance.FinancePaymentsTab
import com.nizamkhadijah.laundrymanagement.ui.screens.finance.FinanceReceiptTemplatesTab
import com.nizamkhadijah.laundrymanagement.ui.screens.finance.FinanceReceivablesAndBalancesTab
import com.nizamkhadijah.laundrymanagement.ui.viewmodel.CashBalanceMetricState
import com.nizamkhadijah.laundrymanagement.ui.viewmodel.FinanceMetricFailure
import com.nizamkhadijah.laundrymanagement.ui.viewmodel.FinanceTab
import com.nizamkhadijah.laundrymanagement.ui.viewmodel.FinanceUiActions
import com.nizamkhadijah.laundrymanagement.ui.viewmodel.FinanceUiState
import com.nizamkhadijah.laundrymanagement.ui.viewmodel.PendingPaymentsMetricState

@Composable
fun FinanceScreen(
    modifier: Modifier = Modifier,
    uiState: FinanceUiState = FinanceUiState(),
    onRefresh: () -> Unit = {},
    onRetryCashBalance: () -> Unit = {},
    onRetryPendingPayments: () -> Unit = {},
    financeActions: FinanceUiActions = FinanceUiActions()
) {
    if (uiState.activeTab != FinanceTab.SUMMARY) {
        BackHandler { financeActions.onSelectTab(FinanceTab.SUMMARY) }
    }
    val currentOnRefresh by rememberUpdatedState(onRefresh)
    val lifecycleOwner = LocalLifecycleOwner.current

    // Reload once whenever Finance enters composition (initial open or returning from another screen).
    LaunchedEffect(Unit) {
        currentOnRefresh()
    }

    // Reload when the app returns to foreground while Finance is active, without double-fetching on initial resume.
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
            verticalArrangement = Arrangement.spacedBy(18.dp)
        ) {
            item(key = "finance_header") {
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text(
                        text = stringResource(R.string.finance_title),
                        style = MaterialTheme.typography.headlineMedium,
                        color = MaterialTheme.colorScheme.onBackground
                    )
                    Text(
                        text = stringResource(R.string.finance_subtitle_readonly),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }

            item(key = "finance_tabs") {
                val tabs = FinanceTab.entries
                val selectedIndex = tabs.indexOf(uiState.activeTab).coerceAtLeast(0)
                ScrollableTabRow(
                    selectedTabIndex = selectedIndex,
                    edgePadding = 0.dp,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("finance_tab_row")
                ) {
                    tabs.forEach { tab ->
                        Tab(
                            selected = uiState.activeTab == tab,
                            onClick = { financeActions.onSelectTab(tab) },
                            text = { Text(tab.defaultLabel) },
                            modifier = Modifier
                                .heightIn(min = 48.dp)
                                .minimumInteractiveComponentSize()
                                .testTag("finance_tab_button_${tab.name.lowercase()}")
                        )
                    }
                }
            }

            uiState.actionFeedback?.let { feedback ->
                item(key = "finance_feedback_banner") {
                    Surface(
                        shape = LaundryTheme.shapes.card,
                        color = if (feedback.isError) {
                            MaterialTheme.colorScheme.errorContainer.copy(alpha = 0.6f)
                        } else {
                            LaundryTheme.colors.success.copy(alpha = 0.14f)
                        },
                        border = BorderStroke(
                            1.dp,
                            if (feedback.isError) MaterialTheme.colorScheme.error else LaundryTheme.colors.success
                        ),
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("finance_action_feedback")
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 12.dp, vertical = 6.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = feedback.message,
                                style = MaterialTheme.typography.bodySmall,
                                modifier = Modifier.weight(1f)
                            )
                            TextButton(
                                onClick = financeActions.onDismissFeedback,
                                modifier = Modifier
                                    .heightIn(min = 48.dp)
                                    .minimumInteractiveComponentSize()
                            ) {
                                Text("Tutup")
                            }
                        }
                    }
                }
            }

            when (uiState.activeTab) {
                FinanceTab.SUMMARY -> {
                    item(key = "finance_summary_metrics") {
                        Card(
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("finance_summary_card"),
                            shape = MaterialTheme.shapes.medium,
                            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
                        ) {
                            BoxWithConstraints(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(16.dp)
                            ) {
                                val sideBySide = maxWidth >= 440.dp
                                if (sideBySide) {
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.spacedBy(16.dp),
                                        verticalAlignment = Alignment.Top
                                    ) {
                                        CashBalanceMetricSection(
                                            state = uiState.cashBalanceState,
                                            onRetry = onRetryCashBalance,
                                            modifier = Modifier.weight(1f)
                                        )
                                        VerticalDivider(
                                            color = MaterialTheme.colorScheme.outlineVariant,
                                            modifier = Modifier.height(78.dp)
                                        )
                                        PendingPaymentsMetricSection(
                                            state = uiState.pendingPaymentsState,
                                            onRetry = onRetryPendingPayments,
                                            modifier = Modifier.weight(1f)
                                        )
                                    }
                                } else {
                                    Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
                                        CashBalanceMetricSection(
                                            state = uiState.cashBalanceState,
                                            onRetry = onRetryCashBalance,
                                            modifier = Modifier.fillMaxWidth()
                                        )
                                        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                                        PendingPaymentsMetricSection(
                                            state = uiState.pendingPaymentsState,
                                            onRetry = onRetryPendingPayments,
                                            modifier = Modifier.fillMaxWidth()
                                        )
                                    }
                                }
                            }
                        }
                    }

                    item(key = "finance_metrics_info") {
                        FinanceMetricsInfoCard()
                    }

                    item(key = "finance_note") {
                        Text(
                            text = stringResource(R.string.finance_currency_note),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
                FinanceTab.PAYMENTS -> item(key = "finance_tab_payments_item") {
                    FinancePaymentsTab(uiState.workspaceState, uiState.isBusy, financeActions)
                }
                FinanceTab.RECEIVABLES_BALANCES -> item(key = "finance_tab_receivables_item") {
                    FinanceReceivablesAndBalancesTab(uiState.workspaceState, uiState.isBusy, financeActions)
                }
                FinanceTab.ACCOUNTS_EXPENSES -> item(key = "finance_tab_accounts_item") {
                    FinanceAccountsAndExpensesTab(uiState.workspaceState, uiState.isBusy, financeActions)
                }
                FinanceTab.CONTROL -> item(key = "finance_tab_control_item") {
                    FinanceControlTab(uiState.workspaceState, uiState.isBusy, financeActions)
                }
                FinanceTab.RECEIPT_TEMPLATES -> item(key = "finance_tab_templates_item") {
                    FinanceReceiptTemplatesTab(uiState.workspaceState, uiState.isBusy, financeActions)
                }
            }

            item(key = "finance_spacer") {
                Spacer(modifier = Modifier.height(8.dp))
            }
        }
    }
}

@Composable
private fun CashBalanceMetricSection(
    state: CashBalanceMetricState,
    onRetry: () -> Unit,
    modifier: Modifier = Modifier
) {
    val label = stringResource(R.string.finance_metric_cash_balance_label)
    val iconTint = MaterialTheme.colorScheme.secondary

    Box(modifier = modifier.testTag("finance_cash_balance_metric")) {
        when (state) {
            CashBalanceMetricState.Loading -> {
                MetricLoadingContent(
                    label = label,
                    loadingText = stringResource(R.string.finance_metric_cash_balance_loading),
                    icon = Icons.Outlined.AccountBalanceWallet,
                    iconTint = iconTint,
                    modifier = Modifier.testTag("finance_cash_balance_loading")
                )
            }
            is CashBalanceMetricState.Success -> {
                val formattedValue = if (state.totalCashBalance < 0L) {
                    M2Formatting.formatSignedRupiah(state.totalCashBalance)
                } else {
                    M2Formatting.formatRupiah(state.totalCashBalance)
                }
                val supportingText = if (state.activeCashAccountCount == 0) {
                    stringResource(R.string.finance_metric_cash_balance_supporting_empty)
                } else {
                    stringResource(
                        R.string.finance_metric_cash_balance_supporting_active,
                        state.activeCashAccountCount
                    )
                }
                MetricDisplay(
                    label = label,
                    value = formattedValue,
                    supportingText = supportingText,
                    icon = Icons.Outlined.AccountBalanceWallet,
                    iconTint = iconTint,
                    emphasized = true,
                    modifier = Modifier.fillMaxWidth()
                )
            }
            is CashBalanceMetricState.Error -> {
                MetricErrorContent(
                    label = label,
                    failure = state.failure,
                    icon = Icons.Outlined.AccountBalanceWallet,
                    iconTint = iconTint,
                    onRetry = onRetry,
                    containerTestTag = "finance_cash_balance_error",
                    retryTestTag = "finance_cash_balance_retry_button"
                )
            }
        }
    }
}

@Composable
private fun PendingPaymentsMetricSection(
    state: PendingPaymentsMetricState,
    onRetry: () -> Unit,
    modifier: Modifier = Modifier
) {
    val label = stringResource(R.string.finance_metric_pending_payments_label)
    val iconTint = LocalSemanticColors.current.warning

    Box(modifier = modifier.testTag("finance_pending_payments_metric")) {
        when (state) {
            PendingPaymentsMetricState.Loading -> {
                MetricLoadingContent(
                    label = label,
                    loadingText = stringResource(R.string.finance_metric_pending_payments_loading),
                    icon = Icons.Outlined.PendingActions,
                    iconTint = iconTint,
                    modifier = Modifier.testTag("finance_pending_payments_loading")
                )
            }
            is PendingPaymentsMetricState.Success -> {
                val supportingText = if (state.totalCount == 0) {
                    stringResource(R.string.finance_metric_pending_payments_supporting_empty)
                } else {
                    stringResource(R.string.finance_metric_pending_payments_supporting_count)
                }
                MetricDisplay(
                    label = label,
                    value = state.totalCount.toString(),
                    supportingText = supportingText,
                    icon = Icons.Outlined.PendingActions,
                    iconTint = iconTint,
                    emphasized = true,
                    modifier = Modifier.fillMaxWidth()
                )
            }
            is PendingPaymentsMetricState.Error -> {
                MetricErrorContent(
                    label = label,
                    failure = state.failure,
                    icon = Icons.Outlined.PendingActions,
                    iconTint = iconTint,
                    onRetry = onRetry,
                    containerTestTag = "finance_pending_payments_error",
                    retryTestTag = "finance_pending_payments_retry_button"
                )
            }
        }
    }
}

@Composable
private fun MetricHeaderRow(
    label: String,
    icon: ImageVector,
    iconTint: Color
) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(LaundryTheme.spacing.xs)
    ) {
        Surface(
            shape = RoundedCornerShape(10.dp),
            color = iconTint.copy(alpha = 0.14f),
            modifier = Modifier.size(30.dp)
        ) {
            Box(contentAlignment = Alignment.Center) {
                Icon(
                    imageVector = icon,
                    contentDescription = label,
                    tint = iconTint,
                    modifier = Modifier.size(16.dp)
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
    }
}

@Composable
private fun MetricLoadingContent(
    label: String,
    loadingText: String,
    icon: ImageVector,
    iconTint: Color,
    modifier: Modifier = Modifier
) {
    Column(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(LaundryTheme.spacing.xs)
    ) {
        MetricHeaderRow(label = label, icon = icon, iconTint = iconTint)
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(LaundryTheme.spacing.xs),
            modifier = Modifier.padding(vertical = 4.dp)
        ) {
            CircularProgressIndicator(
                modifier = Modifier.size(18.dp),
                strokeWidth = 2.dp,
                color = MaterialTheme.colorScheme.primary
            )
            Text(
                text = loadingText,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}

@Composable
private fun MetricErrorContent(
    label: String,
    failure: FinanceMetricFailure,
    icon: ImageVector,
    iconTint: Color,
    onRetry: () -> Unit,
    containerTestTag: String,
    retryTestTag: String
) {
    val semantic = LaundryTheme.colors
    val isAuthFailure = failure is FinanceMetricFailure.Authorization
    val errorTitle = if (isAuthFailure) {
        stringResource(R.string.finance_metric_auth_error_title)
    } else {
        stringResource(R.string.finance_metric_error_title)
    }
    val errorDesc = when (failure) {
        is FinanceMetricFailure.Authorization -> failure.message.ifBlank {
            stringResource(R.string.finance_metric_auth_error_desc)
        }
        is FinanceMetricFailure.Validation -> failure.message
        is FinanceMetricFailure.NotFound -> failure.message
        is FinanceMetricFailure.Database -> failure.message.ifBlank {
            stringResource(R.string.finance_metric_error_database_fallback)
        }
    }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .testTag(containerTestTag),
        verticalArrangement = Arrangement.spacedBy(LaundryTheme.spacing.xs)
    ) {
        MetricHeaderRow(label = label, icon = icon, iconTint = iconTint)
        Surface(
            shape = LaundryTheme.shapes.button,
            color = semantic.errorContainer.copy(alpha = 0.65f),
            border = BorderStroke(1.dp, semantic.error.copy(alpha = 0.28f)),
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(
                modifier = Modifier.padding(10.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Icon(
                        imageVector = if (isAuthFailure) {
                            Icons.Outlined.Lock
                        } else {
                            Icons.Outlined.ErrorOutline
                        },
                        contentDescription = null,
                        tint = semantic.onErrorContainer,
                        modifier = Modifier.size(16.dp)
                    )
                    Text(
                        text = errorTitle,
                        style = MaterialTheme.typography.labelLarge,
                        color = semantic.onErrorContainer
                    )
                }
                Text(
                    text = errorDesc,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                OutlinedButton(
                    onClick = onRetry,
                    shape = LaundryTheme.shapes.button,
                    modifier = Modifier
                        .heightIn(min = 48.dp)
                        .testTag(retryTestTag)
                ) {
                    Icon(
                        imageVector = Icons.Outlined.Refresh,
                        contentDescription = null,
                        modifier = Modifier.size(16.dp)
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(text = stringResource(R.string.finance_metric_retry))
                }
            }
        }
    }
}

@Composable
private fun FinanceMetricsInfoCard() {
    Card(
        modifier = Modifier
            .fillMaxWidth()
            .testTag("finance_metrics_info_card"),
        shape = MaterialTheme.shapes.medium,
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Icon(
                    imageVector = Icons.Outlined.Info,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(20.dp)
                )
                Text(
                    text = stringResource(R.string.finance_info_summary_title),
                    style = MaterialTheme.typography.titleSmall,
                    color = MaterialTheme.colorScheme.onSurface
                )
            }

            BoxWithConstraints(modifier = Modifier.fillMaxWidth()) {
                val sideBySide = maxWidth >= 520.dp
                if (sideBySide) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(16.dp),
                        verticalAlignment = Alignment.Top
                    ) {
                        MetricExplanationItem(
                            icon = Icons.Outlined.AccountBalanceWallet,
                            iconTint = MaterialTheme.colorScheme.secondary,
                            label = stringResource(R.string.finance_info_cash_label),
                            description = stringResource(R.string.finance_info_cash_desc),
                            modifier = Modifier.weight(1f)
                        )
                        VerticalDivider(
                            color = MaterialTheme.colorScheme.outlineVariant,
                            modifier = Modifier.height(72.dp)
                        )
                        MetricExplanationItem(
                            icon = Icons.Outlined.PendingActions,
                            iconTint = LocalSemanticColors.current.warning,
                            label = stringResource(R.string.finance_info_pending_label),
                            description = stringResource(R.string.finance_info_pending_desc),
                            modifier = Modifier.weight(1f)
                        )
                    }
                } else {
                    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                        MetricExplanationItem(
                            icon = Icons.Outlined.AccountBalanceWallet,
                            iconTint = MaterialTheme.colorScheme.secondary,
                            label = stringResource(R.string.finance_info_cash_label),
                            description = stringResource(R.string.finance_info_cash_desc),
                            modifier = Modifier.fillMaxWidth()
                        )
                        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                        MetricExplanationItem(
                            icon = Icons.Outlined.PendingActions,
                            iconTint = LocalSemanticColors.current.warning,
                            label = stringResource(R.string.finance_info_pending_label),
                            description = stringResource(R.string.finance_info_pending_desc),
                            modifier = Modifier.fillMaxWidth()
                        )
                    }
                }
            }

            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)

            Text(
                text = stringResource(R.string.finance_info_readonly_note),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}

@Composable
private fun MetricExplanationItem(
    icon: ImageVector,
    iconTint: Color,
    label: String,
    description: String,
    modifier: Modifier = Modifier
) {
    Column(
        modifier = modifier,
        verticalArrangement = Arrangement.spacedBy(4.dp)
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = iconTint,
                modifier = Modifier.size(16.dp)
            )
            Text(
                text = label,
                style = MaterialTheme.typography.labelLarge,
                color = MaterialTheme.colorScheme.onSurface
            )
        }
        Text(
            text = description,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
    }
}
