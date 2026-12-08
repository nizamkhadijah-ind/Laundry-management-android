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
import androidx.compose.material.icons.outlined.AccountBalanceWallet
import androidx.compose.material.icons.outlined.PendingActions
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.VerticalDivider
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.nizamkhadijah.laundrymanagement.R
import com.nizamkhadijah.laundrymanagement.ui.components.EmptyStateCard
import com.nizamkhadijah.laundrymanagement.ui.components.MetricDisplay
import com.nizamkhadijah.laundrymanagement.ui.theme.LocalSemanticColors

@Composable
fun FinanceScreen(
    modifier: Modifier = Modifier
) {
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
                        text = stringResource(R.string.finance_subtitle),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }

            item(key = "finance_summary_placeholders") {
                Card(
                    modifier = Modifier.fillMaxWidth(),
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
                                MetricDisplay(
                                    label = stringResource(R.string.metric_actual_cash_today),
                                    value = stringResource(R.string.placeholder_currency_dash),
                                    supportingText = stringResource(R.string.placeholder_no_db),
                                    icon = Icons.Outlined.AccountBalanceWallet,
                                    iconTint = MaterialTheme.colorScheme.secondary,
                                    emphasized = true,
                                    modifier = Modifier.weight(1f)
                                )
                                VerticalDivider(
                                    color = MaterialTheme.colorScheme.outlineVariant,
                                    modifier = Modifier.height(78.dp)
                                )
                                MetricDisplay(
                                    label = stringResource(R.string.metric_pending_payment),
                                    value = stringResource(R.string.placeholder_currency_dash),
                                    supportingText = stringResource(R.string.placeholder_order_count_dash),
                                    icon = Icons.Outlined.PendingActions,
                                    iconTint = LocalSemanticColors.current.warning,
                                    emphasized = true,
                                    modifier = Modifier.weight(1f)
                                )
                            }
                        } else {
                            Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
                                MetricDisplay(
                                    label = stringResource(R.string.metric_actual_cash_today),
                                    value = stringResource(R.string.placeholder_currency_dash),
                                    supportingText = stringResource(R.string.placeholder_no_db),
                                    icon = Icons.Outlined.AccountBalanceWallet,
                                    iconTint = MaterialTheme.colorScheme.secondary,
                                    emphasized = true,
                                    modifier = Modifier.fillMaxWidth()
                                )
                                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                                MetricDisplay(
                                    label = stringResource(R.string.metric_pending_payment),
                                    value = stringResource(R.string.placeholder_currency_dash),
                                    supportingText = stringResource(R.string.placeholder_order_count_dash),
                                    icon = Icons.Outlined.PendingActions,
                                    iconTint = LocalSemanticColors.current.warning,
                                    emphasized = true,
                                    modifier = Modifier.fillMaxWidth()
                                )
                            }
                        }
                    }
                }
            }

            item(key = "finance_empty") {
                EmptyStateCard(
                    title = stringResource(R.string.finance_empty_title),
                    description = stringResource(R.string.finance_empty_desc),
                    icon = Icons.Outlined.AccountBalanceWallet
                )
            }

            item(key = "finance_note") {
                Text(
                    text = stringResource(R.string.finance_currency_note),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }

            item(key = "finance_spacer") {
                Spacer(modifier = Modifier.height(8.dp))
            }
        }
    }
}
