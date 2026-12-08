package com.nizamkhadijah.laundrymanagement.ui.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.LocalLaundryService
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.nizamkhadijah.laundrymanagement.R
import com.nizamkhadijah.laundrymanagement.ui.components.EmptyStateCard
import com.nizamkhadijah.laundrymanagement.ui.viewmodel.OrderFilter

@Composable
fun OrdersScreen(
    selectedFilter: OrderFilter,
    onSelectFilter: (OrderFilter) -> Unit,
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
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            item(key = "orders_header") {
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text(
                        text = stringResource(R.string.orders_title),
                        style = MaterialTheme.typography.headlineMedium,
                        color = MaterialTheme.colorScheme.onBackground
                    )
                    Text(
                        text = stringResource(R.string.orders_subtitle),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }

            item(key = "orders_filters") {
                LazyRow(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    items(OrderFilter.entries, key = { it.name }) { filter ->
                        FilterChip(
                            selected = filter == selectedFilter,
                            onClick = { onSelectFilter(filter) },
                            label = { Text(text = orderFilterLabel(filter)) },
                            modifier = Modifier.testTag("orders_filter_${filter.name.lowercase()}")
                        )
                    }
                }
            }

            item(key = "orders_empty") {
                EmptyStateCard(
                    title = stringResource(R.string.orders_empty_title),
                    description = stringResource(R.string.orders_empty_desc),
                    icon = Icons.Outlined.LocalLaundryService
                )
            }

            item(key = "orders_spacer") {
                Spacer(modifier = Modifier.height(8.dp))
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
