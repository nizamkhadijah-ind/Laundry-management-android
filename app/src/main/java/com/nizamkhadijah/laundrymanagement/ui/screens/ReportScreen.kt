package com.nizamkhadijah.laundrymanagement.ui.screens

import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.outlined.Assessment
import androidx.compose.material.icons.outlined.CheckCircleOutline
import androidx.compose.material.icons.outlined.Download
import androidx.compose.material.icons.outlined.ErrorOutline
import androidx.compose.material.icons.outlined.FileOpen
import androidx.compose.material.icons.outlined.History
import androidx.compose.material.icons.outlined.Lock
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.nizamkhadijah.laundrymanagement.R
import com.nizamkhadijah.laundrymanagement.domain.model.ReportExportFormat
import com.nizamkhadijah.laundrymanagement.domain.model.ReportExportType
import com.nizamkhadijah.laundrymanagement.domain.model.ReportPeriod
import com.nizamkhadijah.laundrymanagement.domain.model.UserRole
import com.nizamkhadijah.laundrymanagement.ui.components.SectionHeader
import com.nizamkhadijah.laundrymanagement.ui.components.StatusIndicator
import com.nizamkhadijah.laundrymanagement.ui.components.StatusTone
import com.nizamkhadijah.laundrymanagement.ui.navigation.ReportUiActions
import com.nizamkhadijah.laundrymanagement.ui.theme.LaundryTheme
import com.nizamkhadijah.laundrymanagement.ui.util.M2Formatting
import com.nizamkhadijah.laundrymanagement.ui.viewmodel.ReportUiState

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun ReportScreen(
    uiState: ReportUiState,
    actions: ReportUiActions,
    onUserInteraction: () -> Unit = {},
    modifier: Modifier = Modifier
) {
    BackHandler(enabled = !uiState.exportInProgress) {
        onUserInteraction()
        actions.onCloseReports()
    }

    val csvSafLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument(ReportExportFormat.CSV.mimeType)
    ) { uri ->
        onUserInteraction()
        actions.onSafExportUriSelected(uri)
    }
    val xlsxSafLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument(ReportExportFormat.XLSX.mimeType)
    ) { uri ->
        onUserInteraction()
        actions.onSafExportUriSelected(uri)
    }
    val pdfSafLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument(ReportExportFormat.PDF.mimeType)
    ) { uri ->
        onUserInteraction()
        actions.onSafExportUriSelected(uri)
    }

    fun launchSafForJob(jobId: String) {
        val prepared = actions.onPrepareSafSaveForJob(jobId) ?: return
        val (suggestedName, format) = prepared
        when (format) {
            ReportExportFormat.CSV -> csvSafLauncher.launch(suggestedName)
            ReportExportFormat.XLSX -> xlsxSafLauncher.launch(suggestedName)
            ReportExportFormat.PDF -> pdfSafLauncher.launch(suggestedName)
        }
    }

    Scaffold(
        modifier = modifier.fillMaxSize(),
        containerColor = MaterialTheme.colorScheme.background,
        topBar = {
            TopAppBar(
                title = {
                    Column {
                        Text(
                            text = stringResource(R.string.report_screen_title),
                            style = MaterialTheme.typography.titleMedium
                        )
                        Text(
                            text = stringResource(R.string.report_screen_subtitle),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                },
                navigationIcon = {
                    IconButton(
                        onClick = {
                            onUserInteraction()
                            actions.onCloseReports()
                        },
                        enabled = !uiState.exportInProgress,
                        modifier = Modifier.testTag("report_back_button")
                    ) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Outlined.ArrowBack,
                            contentDescription = stringResource(R.string.report_back_cd)
                        )
                    }
                },
                actions = {
                    IconButton(
                        onClick = {
                            onUserInteraction()
                            actions.onRefresh()
                        },
                        enabled = !uiState.isLoading,
                        modifier = Modifier.testTag("report_refresh_button")
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.Refresh,
                            contentDescription = stringResource(R.string.report_refresh_cd)
                        )
                    }
                }
            )
        }
    ) { padding ->
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding),
            contentAlignment = Alignment.TopCenter
        ) {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .widthIn(max = 920.dp)
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = 16.dp, vertical = 14.dp),
                verticalArrangement = Arrangement.spacedBy(16.dp)
            ) {
                SectionHeader(title = stringResource(R.string.report_period_section_title))

                FlowRow(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    ReportPeriod.entries.forEach { period ->
                        FilterChip(
                            selected = uiState.selectedPeriod == period,
                            onClick = {
                                onUserInteraction()
                                actions.onSelectPeriod(period)
                            },
                            label = { Text(text = periodLabel(period)) },
                            modifier = Modifier
                                .minimumInteractiveComponentSize()
                                .testTag("filter_period_${period.name.lowercase()}")
                        )
                    }
                }

                if (uiState.selectedPeriod == ReportPeriod.CUSTOM) {
                    Card(
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("report_custom_range_card"),
                        shape = LaundryTheme.shapes.card,
                        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                        border = BorderStroke(1.dp, LaundryTheme.colors.border)
                    ) {
                        Column(
                            modifier = Modifier.padding(16.dp),
                            verticalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            Text(
                                text = stringResource(R.string.report_custom_range_title),
                                style = MaterialTheme.typography.titleSmall
                            )
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                OutlinedTextField(
                                    value = uiState.customStartDateText,
                                    onValueChange = {
                                        onUserInteraction()
                                        actions.onCustomStartDateChange(it)
                                    },
                                    label = { Text(stringResource(R.string.report_custom_start_label)) },
                                    placeholder = { Text("2026-04-01") },
                                    singleLine = true,
                                    modifier = Modifier
                                        .weight(1f)
                                        .testTag("report_custom_start_input")
                                )
                                OutlinedTextField(
                                    value = uiState.customEndDateText,
                                    onValueChange = {
                                        onUserInteraction()
                                        actions.onCustomEndDateChange(it)
                                    },
                                    label = { Text(stringResource(R.string.report_custom_end_label)) },
                                    placeholder = { Text("2026-04-30") },
                                    singleLine = true,
                                    modifier = Modifier
                                        .weight(1f)
                                        .testTag("report_custom_end_input")
                                )
                            }
                            Button(
                                onClick = {
                                    onUserInteraction()
                                    actions.onApplyCustomDateRange()
                                },
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .minimumInteractiveComponentSize()
                                    .testTag("report_apply_custom_range_button")
                            ) {
                                Text(stringResource(R.string.report_apply_custom_range_cta))
                            }
                        }
                    }
                }

                when {
                    uiState.isLoading -> {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(200.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            CircularProgressIndicator(modifier = Modifier.testTag("report_loading_spinner"))
                        }
                    }
                    uiState.permissionDenied -> {
                        Card(
                            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.errorContainer),
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("report_permission_denied_card")
                        ) {
                            Column(
                                modifier = Modifier.padding(16.dp),
                                verticalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    Icon(
                                        imageVector = Icons.Outlined.Lock,
                                        contentDescription = null,
                                        tint = MaterialTheme.colorScheme.onErrorContainer
                                    )
                                    Text(
                                        text = stringResource(R.string.report_permission_denied_title),
                                        style = MaterialTheme.typography.titleMedium,
                                        color = MaterialTheme.colorScheme.onErrorContainer
                                    )
                                }
                                Text(
                                    text = uiState.errorMessage
                                        ?: stringResource(R.string.report_permission_denied_desc),
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = MaterialTheme.colorScheme.onErrorContainer
                                )
                            }
                        }
                    }
                    uiState.summary != null -> {
                        val summary = uiState.summary
                        Card(
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("report_period_meta_card"),
                            shape = LaundryTheme.shapes.card,
                            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f)),
                            border = BorderStroke(1.dp, LaundryTheme.colors.border)
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 14.dp, vertical = 10.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                                    modifier = Modifier.weight(1f)
                                ) {
                                    Icon(
                                        imageVector = Icons.Outlined.Assessment,
                                        contentDescription = null,
                                        tint = MaterialTheme.colorScheme.primary,
                                        modifier = Modifier.size(20.dp)
                                    )
                                    Text(
                                        text = "${M2Formatting.formatShortDate(summary.dateRange.startUtcMillis)} – " +
                                            M2Formatting.formatShortDate((summary.dateRange.endUtcMillis - 1L).coerceAtLeast(summary.dateRange.startUtcMillis)),
                                        style = MaterialTheme.typography.bodySmall,
                                        fontWeight = FontWeight.Medium
                                    )
                                }
                                StatusIndicator(
                                    label = summary.businessTimezone,
                                    tone = StatusTone.INFO
                                )
                            }
                        }

                        // 1. Operational Report
                        Card(
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("report_operational_card"),
                            shape = LaundryTheme.shapes.card,
                            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                            border = BorderStroke(1.dp, LaundryTheme.colors.border)
                        ) {
                            Column(
                                modifier = Modifier.padding(16.dp),
                                verticalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Text(
                                    text = stringResource(R.string.report_operational_title),
                                    style = MaterialTheme.typography.titleMedium
                                )
                                HorizontalDivider(color = LaundryTheme.colors.border)
                                ReportMetricRow(
                                    label = stringResource(R.string.report_metric_total_orders),
                                    value = summary.operational.totalOrdersCount.toString()
                                )
                                ReportMetricRow(
                                    label = stringResource(R.string.report_metric_order_value_active),
                                    value = M2Formatting.formatRupiah(summary.operational.totalOrderValue),
                                    emphasize = true
                                )
                                if (summary.operational.orderStatusDistribution.isNotEmpty()) {
                                    HorizontalDivider(color = LaundryTheme.colors.border)
                                    Text(
                                        text = stringResource(R.string.report_metric_order_status_dist),
                                        style = MaterialTheme.typography.labelLarge,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                    summary.operational.orderStatusDistribution.forEach { (status, count) ->
                                        ReportMetricRow(label = "• $status", value = count.toString())
                                    }
                                }
                                if (summary.operational.productionSummary.isNotEmpty()) {
                                    HorizontalDivider(color = LaundryTheme.colors.border)
                                    Text(
                                        text = stringResource(R.string.report_metric_production_summary),
                                        style = MaterialTheme.typography.labelLarge,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                    summary.operational.productionSummary.forEach { (status, count) ->
                                        ReportMetricRow(label = "• $status", value = count.toString())
                                    }
                                }
                                if (summary.operational.handoverSummary.isNotEmpty()) {
                                    HorizontalDivider(color = LaundryTheme.colors.border)
                                    Text(
                                        text = stringResource(R.string.report_metric_handover_summary),
                                        style = MaterialTheme.typography.labelLarge,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                    summary.operational.handoverSummary.forEach { (status, count) ->
                                        ReportMetricRow(label = "• $status", value = count.toString())
                                    }
                                }
                            }
                        }

                        // 2. Financial Report (Strictly separated 8 metrics)
                        Card(
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("report_financial_card"),
                            shape = LaundryTheme.shapes.card,
                            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                            border = BorderStroke(1.dp, LaundryTheme.colors.border)
                        ) {
                            Column(
                                modifier = Modifier.padding(16.dp),
                                verticalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Text(
                                    text = stringResource(R.string.report_financial_title),
                                    style = MaterialTheme.typography.titleMedium
                                )
                                Text(
                                    text = stringResource(R.string.report_financial_separation_note),
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                                HorizontalDivider(color = LaundryTheme.colors.border)
                                ReportMetricRow(
                                    label = "1. Nilai Pesanan (Aktif)",
                                    value = M2Formatting.formatRupiah(summary.financial.orderValue)
                                )
                                ReportMetricRow(
                                    label = "2. Penerimaan Nyata (CONFIRMED)",
                                    value = M2Formatting.formatRupiah(summary.financial.actualReceiptsConfirmed),
                                    emphasize = true
                                )
                                ReportMetricRow(
                                    label = "3. Pembayaran Pending (Info)",
                                    value = M2Formatting.formatRupiah(summary.financial.pendingPayments)
                                )
                                ReportMetricRow(
                                    label = "4. Penggunaan Deposit",
                                    value = M2Formatting.formatRupiah(summary.financial.depositUsage)
                                )
                                ReportMetricRow(
                                    label = "5. Penggunaan Kredit",
                                    value = M2Formatting.formatRupiah(summary.financial.creditUsage)
                                )
                                ReportMetricRow(
                                    label = "6. Piutang Terbuka (Snapshot)",
                                    value = M2Formatting.formatRupiah(summary.financial.openReceivables)
                                )
                                ReportMetricRow(
                                    label = "7. Refund Terealisasi (PAID)",
                                    value = M2Formatting.formatRupiah(summary.financial.realizedRefunds)
                                )
                                HorizontalDivider(color = LaundryTheme.colors.border)
                                ReportMetricRow(
                                    label = "8. Saldo Kas Aktif (Snapshot)",
                                    value = M2Formatting.formatRupiah(summary.financial.activeCashBalance),
                                    emphasize = true
                                )
                            }
                        }

                        // 3. Customer Report
                        Card(
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("report_customer_card"),
                            shape = LaundryTheme.shapes.card,
                            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                            border = BorderStroke(1.dp, LaundryTheme.colors.border)
                        ) {
                            Column(
                                modifier = Modifier.padding(16.dp),
                                verticalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Text(
                                    text = stringResource(R.string.report_customer_title),
                                    style = MaterialTheme.typography.titleMedium
                                )
                                HorizontalDivider(color = LaundryTheme.colors.border)
                                ReportMetricRow(
                                    label = stringResource(R.string.report_metric_new_customers),
                                    value = summary.customer.newCustomersCount.toString()
                                )
                                ReportMetricRow(
                                    label = stringResource(R.string.report_metric_customers_with_orders),
                                    value = summary.customer.customersWithOrdersCount.toString()
                                )
                                ReportMetricRow(
                                    label = stringResource(R.string.report_metric_repeat_customers),
                                    value = summary.customer.repeatTransactionCustomersCount.toString()
                                )
                                ReportMetricRow(
                                    label = stringResource(R.string.report_metric_active_customers),
                                    value = summary.customer.activeCustomersCount.toString()
                                )
                            }
                        }

                        // 4. Export Section
                        Card(
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("report_export_card"),
                            shape = LaundryTheme.shapes.card,
                            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                            border = BorderStroke(1.dp, LaundryTheme.colors.border)
                        ) {
                            Column(
                                modifier = Modifier.padding(16.dp),
                                verticalArrangement = Arrangement.spacedBy(12.dp)
                            ) {
                                Text(
                                    text = stringResource(R.string.report_export_section_title),
                                    style = MaterialTheme.typography.titleMedium
                                )

                                Text(
                                    text = stringResource(R.string.report_export_type_label),
                                    style = MaterialTheme.typography.labelLarge
                                )
                                val allowedTypes = if (summary.actorRole == UserRole.OWNER) {
                                    ReportExportType.entries
                                } else {
                                    listOf(ReportExportType.REPORT)
                                }
                                FlowRow(
                                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                                    verticalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    allowedTypes.forEach { exportType ->
                                        FilterChip(
                                            selected = uiState.selectedExportType == exportType,
                                            onClick = {
                                                onUserInteraction()
                                                actions.onSelectExportType(exportType)
                                            },
                                            label = { Text(exportTypeLabel(exportType)) },
                                            modifier = Modifier
                                                .minimumInteractiveComponentSize()
                                                .testTag("export_type_${exportType.name.lowercase()}")
                                        )
                                    }
                                }

                                Text(
                                    text = stringResource(R.string.report_export_format_label),
                                    style = MaterialTheme.typography.labelLarge
                                )
                                FlowRow(
                                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                                    verticalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    ReportExportFormat.entries.forEach { format ->
                                        FilterChip(
                                            selected = uiState.selectedExportFormat == format,
                                            onClick = {
                                                onUserInteraction()
                                                actions.onSelectExportFormat(format)
                                            },
                                            label = { Text(format.name) },
                                            modifier = Modifier
                                                .minimumInteractiveComponentSize()
                                                .testTag("export_format_${format.name.lowercase()}")
                                        )
                                    }
                                }

                                Button(
                                    onClick = {
                                        onUserInteraction()
                                        actions.onExportPrivateAppStorage(
                                            uiState.selectedExportType,
                                            uiState.selectedExportFormat
                                        )
                                    },
                                    enabled = !uiState.exportInProgress,
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .minimumInteractiveComponentSize()
                                        .testTag("export_app_storage_button")
                                ) {
                                    Icon(Icons.Outlined.Download, contentDescription = null)
                                    Spacer(Modifier.width(8.dp))
                                    Text(
                                        stringResource(
                                            R.string.report_export_internal_cta,
                                            uiState.selectedExportFormat.name
                                        )
                                    )
                                }

                                val latestCompletedJob = uiState.exportJobs.firstOrNull {
                                    it.status == "COMPLETED" && it.file != null
                                }
                                if (latestCompletedJob != null) {
                                    OutlinedButton(
                                        onClick = {
                                            onUserInteraction()
                                            launchSafForJob(latestCompletedJob.id)
                                        },
                                        enabled = !uiState.exportInProgress,
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .minimumInteractiveComponentSize()
                                            .testTag("export_saf_button")
                                    ) {
                                        Icon(Icons.Outlined.FileOpen, contentDescription = null)
                                        Spacer(Modifier.width(8.dp))
                                        Text(stringResource(R.string.report_export_saf_cta))
                                    }
                                }

                                if (uiState.exportInProgress) {
                                    LinearProgressIndicator(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .testTag("export_progress_indicator")
                                    )
                                }
                            }
                        }
                    }
                }

                if (uiState.wasSafExportCancelled) {
                    Card(
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("export_cancelled_card"),
                        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant)
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(14.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Text(
                                text = stringResource(R.string.report_export_cancelled_message),
                                style = MaterialTheme.typography.bodyMedium,
                                modifier = Modifier.weight(1f)
                            )
                            TextButton(
                                onClick = actions.onDismissFeedback,
                                modifier = Modifier.minimumInteractiveComponentSize()
                            ) {
                                Text(stringResource(R.string.report_dismiss_cta))
                            }
                        }
                    }
                }

                if (!uiState.exportSuccessMessage.isNullOrBlank()) {
                    Card(
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("export_success_card"),
                        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.primaryContainer)
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(14.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Outlined.CheckCircleOutline,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.primary
                            )
                            Text(
                                text = uiState.exportSuccessMessage,
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onPrimaryContainer,
                                modifier = Modifier
                                    .weight(1f)
                                    .testTag("export_success_text")
                            )
                            TextButton(
                                onClick = actions.onDismissFeedback,
                                modifier = Modifier.minimumInteractiveComponentSize()
                            ) {
                                Text(stringResource(R.string.report_dismiss_cta))
                            }
                        }
                    }
                }

                if (!uiState.errorMessage.isNullOrBlank() && !uiState.permissionDenied) {
                    Card(
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("report_error_card"),
                        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.errorContainer)
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(14.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Outlined.ErrorOutline,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.onErrorContainer
                            )
                            Text(
                                text = uiState.errorMessage,
                                color = MaterialTheme.colorScheme.onErrorContainer,
                                style = MaterialTheme.typography.bodyMedium,
                                modifier = Modifier
                                    .weight(1f)
                                    .testTag("report_error_text")
                            )
                            TextButton(
                                onClick = actions.onDismissFeedback,
                                modifier = Modifier.minimumInteractiveComponentSize()
                            ) {
                                Text(stringResource(R.string.report_dismiss_cta))
                            }
                        }
                    }
                }

                if (uiState.exportJobs.isNotEmpty()) {
                    Card(
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("report_export_history_card"),
                        shape = LaundryTheme.shapes.card,
                        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                        border = BorderStroke(1.dp, LaundryTheme.colors.border)
                    ) {
                        Column(
                            modifier = Modifier.padding(16.dp),
                            verticalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Outlined.History,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.primary
                                )
                                Text(
                                    text = stringResource(R.string.report_export_history_title),
                                    style = MaterialTheme.typography.titleMedium
                                )
                            }
                            HorizontalDivider(color = LaundryTheme.colors.border)
                            uiState.exportJobs.forEach { job ->
                                Column(
                                    modifier = Modifier.fillMaxWidth(),
                                    verticalArrangement = Arrangement.spacedBy(4.dp)
                                ) {
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.SpaceBetween
                                    ) {
                                        Column(modifier = Modifier.weight(1f)) {
                                            Text(
                                                text = "${exportTypeLabel(job.exportType)} • ${job.fileFormat.name}",
                                                style = MaterialTheme.typography.bodyMedium,
                                                fontWeight = FontWeight.Medium
                                            )
                                            Text(
                                                text = M2Formatting.formatTimestamp(job.createdAt),
                                                style = MaterialTheme.typography.bodySmall,
                                                color = MaterialTheme.colorScheme.onSurfaceVariant
                                            )
                                        }
                                        StatusIndicator(
                                            label = job.status,
                                            tone = when (job.status) {
                                                "COMPLETED" -> StatusTone.SUCCESS
                                                "FAILED" -> StatusTone.ERROR
                                                else -> StatusTone.INFO
                                            }
                                        )
                                    }
                                    if (job.status == "COMPLETED" && job.file != null) {
                                        TextButton(
                                            onClick = {
                                                onUserInteraction()
                                                launchSafForJob(job.id)
                                            },
                                            enabled = !uiState.exportInProgress,
                                            modifier = Modifier
                                                .minimumInteractiveComponentSize()
                                                .testTag("export_saf_job_${job.id}")
                                        ) {
                                            Icon(
                                                imageVector = Icons.Outlined.FileOpen,
                                                contentDescription = null,
                                                modifier = Modifier.size(18.dp)
                                            )
                                            Spacer(Modifier.width(6.dp))
                                            Text(text = job.file.fileName)
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun ReportMetricRow(
    label: String,
    value: String,
    emphasize: Boolean = false
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.weight(1f)
        )
        Text(
            text = value,
            style = MaterialTheme.typography.bodyMedium,
            fontWeight = if (emphasize) FontWeight.Bold else FontWeight.SemiBold,
            color = if (emphasize) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface
        )
    }
}

private fun periodLabel(period: ReportPeriod): String = when (period) {
    ReportPeriod.TODAY -> "Hari Ini"
    ReportPeriod.LAST_7_DAYS -> "7 Hari"
    ReportPeriod.THIS_MONTH -> "Bulan Ini"
    ReportPeriod.PREVIOUS_MONTH -> "Bulan Lalu"
    ReportPeriod.CUSTOM -> "Kustom"
}

private fun exportTypeLabel(exportType: ReportExportType): String = when (exportType) {
    ReportExportType.REPORT -> "Ringkasan Laporan"
    ReportExportType.ORDERS -> "Daftar Pesanan"
    ReportExportType.PAYMENTS -> "Daftar Pembayaran"
    ReportExportType.CUSTOMERS -> "Daftar Pelanggan"
}
