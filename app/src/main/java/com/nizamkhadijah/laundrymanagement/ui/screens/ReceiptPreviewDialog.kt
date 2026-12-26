package com.nizamkhadijah.laundrymanagement.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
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
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.PictureAsPdf
import androidx.compose.material.icons.outlined.Print
import androidx.compose.material.icons.outlined.Share
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import android.Manifest
import android.content.pm.PackageManager
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.core.content.ContextCompat
import com.nizamkhadijah.laundrymanagement.R
import com.nizamkhadijah.laundrymanagement.domain.model.ReceiptDocument
import com.nizamkhadijah.laundrymanagement.domain.model.ReceiptDocumentType
import com.nizamkhadijah.laundrymanagement.domain.model.ReceiptPaperWidth
import com.nizamkhadijah.laundrymanagement.domain.model.ReceiptSnapshot
import com.nizamkhadijah.laundrymanagement.domain.receipt.ReceiptOutputChannel
import com.nizamkhadijah.laundrymanagement.ui.components.ErrorStateCard
import com.nizamkhadijah.laundrymanagement.ui.components.LoadingStateCard
import com.nizamkhadijah.laundrymanagement.ui.components.StatusIndicator
import com.nizamkhadijah.laundrymanagement.ui.components.StatusTone
import com.nizamkhadijah.laundrymanagement.ui.navigation.ReceiptUiActions
import com.nizamkhadijah.laundrymanagement.ui.theme.LaundryTheme
import com.nizamkhadijah.laundrymanagement.ui.util.M2Formatting
import com.nizamkhadijah.laundrymanagement.ui.viewmodel.ReceiptUiState

@Composable
internal fun ReceiptPreviewDialog(
    uiState: ReceiptUiState,
    actions: ReceiptUiActions
) {
    val context = LocalContext.current
    val btPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { granted ->
        actions.onBluetoothPermissionResult(granted)
    }

    if (uiState.isPrinterPickerVisible) {
        ReceiptPrinterPickerDialog(
            devices = uiState.pairedPrinters,
            message = uiState.printerDiscoveryMessage,
            isBusy = uiState.outputInFlightChannel != null,
            onRefresh = actions.onOpenPrinterPicker,
            onSelectDevice = { device -> actions.onSelectThermalPrinter(device.address) },
            onDismiss = actions.onDismissPrinterPicker
        )
    }

    val handlePrinterClick: () -> Unit = {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            val granted = ContextCompat.checkSelfPermission(
                context,
                Manifest.permission.BLUETOOTH_CONNECT
            ) == PackageManager.PERMISSION_GRANTED
            if (granted) {
                actions.onOpenPrinterPicker()
            } else {
                btPermissionLauncher.launch(Manifest.permission.BLUETOOTH_CONNECT)
            }
        } else {
            actions.onOpenPrinterPicker()
        }
    }

    Dialog(
        onDismissRequest = actions.onDismissPreview,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Card(
            shape = LaundryTheme.shapes.card,
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.background),
            elevation = CardDefaults.cardElevation(defaultElevation = 6.dp),
            border = BorderStroke(1.dp, LaundryTheme.colors.divider),
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 24.dp)
                .widthIn(max = 520.dp)
                .testTag("receipt_preview_dialog")
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = stringResource(R.string.receipt_preview_title),
                        style = MaterialTheme.typography.titleLarge,
                        color = MaterialTheme.colorScheme.onSurface,
                        modifier = Modifier.weight(1f)
                    )
                    IconButton(
                        onClick = actions.onDismissPreview,
                        modifier = Modifier
                            .minimumInteractiveComponentSize()
                            .testTag("receipt_preview_close_icon")
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.Close,
                            contentDescription = stringResource(R.string.dialog_close)
                        )
                    }
                }

                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .weight(1f, fill = false)
                        .verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    when {
                        uiState.isPreviewLoading -> {
                            LoadingStateCard(
                                message = stringResource(R.string.receipt_preview_loading),
                                modifier = Modifier.testTag("receipt_preview_loading")
                            )
                        }
                        uiState.isPreviewPermissionDenied -> {
                            ReceiptPermissionDeniedCard(
                                message = uiState.previewErrorMessage
                                    ?: stringResource(R.string.receipt_permission_denied_history_fallback),
                                modifier = Modifier.testTag("receipt_preview_permission_denied")
                            )
                        }
                        uiState.previewErrorMessage != null -> {
                            ErrorStateCard(
                                title = stringResource(R.string.receipt_preview_error_title),
                                description = uiState.previewErrorMessage,
                                retryLabel = stringResource(R.string.dialog_close),
                                onRetry = actions.onDismissPreview,
                                modifier = Modifier.testTag("receipt_preview_error")
                            )
                        }
                        uiState.previewDocument != null -> {
                            ReceiptSnapshotPaperCard(
                                document = uiState.previewDocument,
                                isHistorical = uiState.isHistoricalPreview
                            )
                            ReceiptOutputSection(
                                uiState = uiState,
                                onRequestOutput = { channel ->
                                    if (channel == ReceiptOutputChannel.THERMAL_PRINTER) {
                                        handlePrinterClick()
                                    } else {
                                        actions.onRequestOutput(channel)
                                    }
                                },
                                onDismissFeedback = actions.onDismissOutputFeedback
                            )
                        }
                    }
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.End
                ) {
                    TextButton(
                        onClick = actions.onDismissPreview,
                        modifier = Modifier
                            .heightIn(min = 48.dp)
                            .minimumInteractiveComponentSize()
                            .testTag("receipt_preview_close_button")
                    ) {
                        Text(stringResource(R.string.dialog_close))
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ReceiptSnapshotPaperCard(
    document: ReceiptDocument,
    isHistorical: Boolean
) {
    val snapshot = document.parsedSnapshot
    val config = snapshot.templateConfig
    val semantic = LaundryTheme.colors
    val maxPaperWidth = when (config.paperWidth) {
        ReceiptPaperWidth.THERMAL_58MM -> 340.dp
        ReceiptPaperWidth.THERMAL_80MM -> 440.dp
    }
    val typeLabel = when (snapshot.documentType) {
        ReceiptDocumentType.ORDER_RECEIPT -> stringResource(R.string.receipt_type_order)
        ReceiptDocumentType.PAYMENT_RECEIPT -> stringResource(R.string.receipt_type_payment)
    }

    Column(
        modifier = Modifier.fillMaxWidth(),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Surface(
            shape = LaundryTheme.shapes.card,
            color = MaterialTheme.colorScheme.surface,
            border = BorderStroke(1.dp, semantic.divider),
            modifier = Modifier
                .widthIn(max = maxPaperWidth)
                .fillMaxWidth()
                .testTag("receipt_snapshot_paper")
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    StatusIndicator(
                        label = typeLabel,
                        tone = StatusTone.INFO,
                        modifier = Modifier.testTag("receipt_preview_type_badge")
                    )
                    StatusIndicator(
                        label = stringResource(
                            R.string.receipt_preview_paper_width_badge,
                            config.paperWidth.widthMm
                        ),
                        tone = StatusTone.NEUTRAL
                    )
                    if (isHistorical) {
                        StatusIndicator(
                            label = stringResource(R.string.receipt_preview_historical_badge),
                            tone = StatusTone.WARNING,
                            modifier = Modifier.testTag("receipt_preview_historical_badge")
                        )
                    }
                }

                // Header Text
                config.headerText?.takeIf { it.isNotBlank() }?.let { header ->
                    Text(
                        text = header,
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold,
                        textAlign = TextAlign.Center,
                        color = MaterialTheme.colorScheme.onSurface,
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("receipt_preview_header_text")
                    )
                }

                // Identitas Usaha (strictly from snapshot & config flags)
                if (config.showBusinessName || config.showBusinessAddress || config.showBusinessPhone) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("receipt_preview_business_section"),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(2.dp)
                    ) {
                        if (config.showBusinessName) {
                            Text(
                                text = snapshot.businessName,
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.Bold,
                                textAlign = TextAlign.Center,
                                modifier = Modifier.testTag("receipt_preview_business_name")
                            )
                        }
                        if (config.showBusinessAddress && !snapshot.businessAddress.isNullOrBlank()) {
                            Text(
                                text = snapshot.businessAddress,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                textAlign = TextAlign.Center,
                                modifier = Modifier.testTag("receipt_preview_business_address")
                            )
                        }
                        if (config.showBusinessPhone && !snapshot.businessPhone.isNullOrBlank()) {
                            Text(
                                text = snapshot.businessPhone,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                textAlign = TextAlign.Center,
                                modifier = Modifier.testTag("receipt_preview_business_phone")
                            )
                        }
                    }
                }

                HorizontalDivider(color = semantic.divider)

                // Metadata Dokumen (selalu tampil)
                SnapshotKeyValueRow(
                    label = stringResource(R.string.receipt_preview_doc_number_label),
                    value = snapshot.documentNumber,
                    monospace = true,
                    modifier = Modifier.testTag("receipt_preview_doc_number")
                )
                SnapshotKeyValueRow(
                    label = stringResource(R.string.receipt_preview_source_number_label),
                    value = snapshot.sourceNumber,
                    monospace = true,
                    modifier = Modifier.testTag("receipt_preview_source_number")
                )
                SnapshotKeyValueRow(
                    label = stringResource(R.string.receipt_preview_issued_at_label),
                    value = M2Formatting.formatTimestamp(snapshot.issuedAtUtcMillis),
                    modifier = Modifier.testTag("receipt_preview_issued_at")
                )
                SnapshotKeyValueRow(
                    label = stringResource(R.string.receipt_preview_template_version_label),
                    value = "v${snapshot.templateVersionNumber}",
                    modifier = Modifier.testTag("receipt_preview_template_version")
                )

                // Kasir
                if (config.showCashierName && !snapshot.cashierDisplayName.isNullOrBlank()) {
                    SnapshotKeyValueRow(
                        label = stringResource(R.string.receipt_preview_cashier_label),
                        value = snapshot.cashierDisplayName,
                        modifier = Modifier.testTag("receipt_preview_cashier_name")
                    )
                }

                // Pelanggan
                val showAnyCustomer = (config.showCustomerName && !snapshot.customerName.isNullOrBlank()) ||
                    (config.showCustomerPhone && !snapshot.customerPhone.isNullOrBlank())
                if (showAnyCustomer) {
                    HorizontalDivider(color = semantic.divider)
                    if (config.showCustomerName && !snapshot.customerName.isNullOrBlank()) {
                        SnapshotKeyValueRow(
                            label = stringResource(R.string.receipt_preview_customer_name_label),
                            value = snapshot.customerName,
                            modifier = Modifier.testTag("receipt_preview_customer_name")
                        )
                    }
                    if (config.showCustomerPhone && !snapshot.customerPhone.isNullOrBlank()) {
                        SnapshotKeyValueRow(
                            label = stringResource(R.string.receipt_preview_customer_phone_label),
                            value = snapshot.customerPhone,
                            modifier = Modifier.testTag("receipt_preview_customer_phone")
                        )
                    }
                }

                // Notice: item details not stored in G6 ReceiptSnapshot schema v1
                if (config.showItemDetails) {
                    HorizontalDivider(color = semantic.divider)
                    Text(
                        text = stringResource(R.string.receipt_preview_items_not_in_snapshot),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.testTag("receipt_preview_item_details_section")
                    )
                }

                // Rincian Harga
                if (config.showPriceBreakdown) {
                    HorizontalDivider(color = semantic.divider)
                    Column(
                        verticalArrangement = Arrangement.spacedBy(4.dp),
                        modifier = Modifier.testTag("receipt_preview_price_breakdown_section")
                    ) {
                        SnapshotKeyValueRow(
                            label = stringResource(R.string.receipt_preview_subtotal_label),
                            value = M2Formatting.formatRupiah(snapshot.subtotalAmount),
                            modifier = Modifier.testTag("receipt_preview_subtotal")
                        )
                        SnapshotKeyValueRow(
                            label = stringResource(R.string.receipt_preview_discount_label),
                            value = if (snapshot.discountAmount > 0L) {
                                "-${M2Formatting.formatRupiah(snapshot.discountAmount)}"
                            } else {
                                M2Formatting.formatRupiah(0L)
                            },
                            modifier = Modifier.testTag("receipt_preview_discount")
                        )
                        SnapshotKeyValueRow(
                            label = stringResource(R.string.receipt_preview_additional_fee_label),
                            value = M2Formatting.formatRupiah(snapshot.additionalFeeAmount),
                            modifier = Modifier.testTag("receipt_preview_additional_fee")
                        )
                        SnapshotKeyValueRow(
                            label = stringResource(R.string.receipt_preview_grand_total_label),
                            value = M2Formatting.formatRupiah(snapshot.grandTotalAmount),
                            emphasized = true,
                            modifier = Modifier.testTag("receipt_preview_grand_total")
                        )
                    }
                }

                // Ringkasan Pembayaran & Metode
                if (config.showPaymentSummary || (config.showPaymentMethod && !snapshot.paymentMethodName.isNullOrBlank())) {
                    HorizontalDivider(color = semantic.divider)
                    Column(
                        verticalArrangement = Arrangement.spacedBy(4.dp),
                        modifier = Modifier.testTag("receipt_preview_payment_section")
                    ) {
                        if (config.showPaymentMethod && !snapshot.paymentMethodName.isNullOrBlank()) {
                            SnapshotKeyValueRow(
                                label = stringResource(R.string.receipt_preview_payment_method_label),
                                value = snapshot.paymentMethodName,
                                modifier = Modifier.testTag("receipt_preview_payment_method")
                            )
                        }
                        if (config.showPaymentSummary) {
                            SnapshotKeyValueRow(
                                label = stringResource(R.string.receipt_preview_received_label),
                                value = M2Formatting.formatRupiah(snapshot.receivedAmount),
                                modifier = Modifier.testTag("receipt_preview_received")
                            )
                            SnapshotKeyValueRow(
                                label = stringResource(R.string.receipt_preview_change_label),
                                value = M2Formatting.formatRupiah(snapshot.changeAmount),
                                modifier = Modifier.testTag("receipt_preview_change")
                            )
                            SnapshotKeyValueRow(
                                label = stringResource(R.string.receipt_preview_net_received_label),
                                value = M2Formatting.formatRupiah(snapshot.netReceivedAmount),
                                emphasized = snapshot.documentType == ReceiptDocumentType.PAYMENT_RECEIPT,
                                modifier = Modifier.testTag("receipt_preview_net_received")
                            )
                        }
                    }
                }

                // Notice: notes not stored in G6 ReceiptSnapshot schema v1
                if (config.showNotes) {
                    HorizontalDivider(color = semantic.divider)
                    Text(
                        text = stringResource(R.string.receipt_preview_notes_not_in_snapshot),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.testTag("receipt_preview_notes_section")
                    )
                }

                // Footer
                if (config.footerText.isNotBlank()) {
                    HorizontalDivider(color = semantic.divider)
                    Text(
                        text = config.footerText,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        textAlign = TextAlign.Center,
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("receipt_preview_footer_text")
                    )
                }
            }
        }
    }
}

@Composable
private fun ReceiptOutputSection(
    uiState: ReceiptUiState,
    onRequestOutput: (ReceiptOutputChannel) -> Unit,
    onDismissFeedback: () -> Unit
) {
    val semantic = LaundryTheme.colors
    Surface(
        shape = LaundryTheme.shapes.card,
        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.35f),
        border = BorderStroke(1.dp, semantic.divider),
        modifier = Modifier
            .fillMaxWidth()
            .testTag("receipt_output_section")
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = stringResource(R.string.receipt_output_section_title),
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.onSurface
                )
                StatusIndicator(
                    label = stringResource(R.string.receipt_output_ready_badge),
                    tone = StatusTone.SUCCESS
                )
            }
            Text(
                text = stringResource(R.string.receipt_output_section_desc),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )

            uiState.outputFeedback?.let { feedback ->
                ReceiptFeedbackBanner(
                    message = feedback.message,
                    isError = feedback.isError,
                    onDismiss = onDismissFeedback,
                    modifier = Modifier.testTag("receipt_output_feedback")
                )
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                ReceiptOutputActionButton(
                    label = stringResource(R.string.receipt_output_pdf_cta),
                    icon = Icons.Outlined.PictureAsPdf,
                    enabled = uiState.outputInFlightChannel == null,
                    onClick = { onRequestOutput(ReceiptOutputChannel.PDF) },
                    modifier = Modifier
                        .weight(1f)
                        .testTag("receipt_output_pdf_button")
                )
                ReceiptOutputActionButton(
                    label = stringResource(R.string.receipt_output_whatsapp_cta),
                    icon = Icons.Outlined.Share,
                    enabled = uiState.outputInFlightChannel == null,
                    onClick = { onRequestOutput(ReceiptOutputChannel.WHATSAPP_SHARE) },
                    modifier = Modifier
                        .weight(1f)
                        .testTag("receipt_output_whatsapp_button")
                )
                ReceiptOutputActionButton(
                    label = stringResource(R.string.receipt_output_printer_cta),
                    icon = Icons.Outlined.Print,
                    enabled = uiState.outputInFlightChannel == null,
                    onClick = { onRequestOutput(ReceiptOutputChannel.THERMAL_PRINTER) },
                    modifier = Modifier
                        .weight(1f)
                        .testTag("receipt_output_printer_button")
                )
            }
        }
    }
}

@Composable
private fun ReceiptOutputActionButton(
    label: String,
    icon: ImageVector,
    enabled: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    OutlinedButton(
        onClick = onClick,
        enabled = enabled,
        shape = LaundryTheme.shapes.button,
        modifier = modifier
            .heightIn(min = 48.dp)
            .minimumInteractiveComponentSize()
    ) {
        Icon(
            imageVector = icon,
            contentDescription = label,
            modifier = Modifier.size(16.dp)
        )
        Spacer(modifier = Modifier.width(4.dp))
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            maxLines = 1
        )
    }
}

@Composable
private fun SnapshotKeyValueRow(
    label: String,
    value: String,
    modifier: Modifier = Modifier,
    emphasized: Boolean = false,
    monospace: Boolean = false
) {
    Row(
        modifier = modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.Top
    ) {
        Text(
            text = label,
            style = if (emphasized) {
                MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.Bold)
            } else {
                MaterialTheme.typography.bodySmall
            },
            color = if (emphasized) {
                MaterialTheme.colorScheme.onSurface
            } else {
                MaterialTheme.colorScheme.onSurfaceVariant
            },
            modifier = Modifier.padding(end = 8.dp)
        )
        Text(
            text = value,
            style = if (emphasized) {
                MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.Bold)
            } else {
                MaterialTheme.typography.bodySmall
            }.copy(
                fontFamily = if (monospace) FontFamily.Monospace else FontFamily.Default
            ),
            color = if (emphasized) {
                MaterialTheme.colorScheme.primary
            } else {
                MaterialTheme.colorScheme.onSurface
            },
            textAlign = TextAlign.End
        )
    }
}
