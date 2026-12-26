package com.nizamkhadijah.laundrymanagement.ui.screens.finance

import androidx.activity.compose.BackHandler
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
import androidx.compose.foundation.layout.width
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.nizamkhadijah.laundrymanagement.domain.finance.RefundStatus
import com.nizamkhadijah.laundrymanagement.domain.payment.PaymentRecordStatus
import com.nizamkhadijah.laundrymanagement.ui.components.StatusIndicator
import com.nizamkhadijah.laundrymanagement.ui.components.StatusTone
import com.nizamkhadijah.laundrymanagement.ui.theme.LaundryTheme
import com.nizamkhadijah.laundrymanagement.ui.util.M2Formatting
import com.nizamkhadijah.laundrymanagement.ui.viewmodel.FinanceUiActions
import com.nizamkhadijah.laundrymanagement.ui.viewmodel.FinanceWorkspaceState

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun FinancePaymentsTab(
    state: FinanceWorkspaceState,
    isBusy: Boolean,
    actions: FinanceUiActions
) {
    var confirmPaymentId by remember { mutableStateOf<String?>(null) }
    var confirmReference by remember { mutableStateOf("") }
    var reasonDialogTarget by remember { mutableStateOf<Triple<String, String, String>?>(null) }
    var reasonInput by remember { mutableStateOf("") }

    confirmPaymentId?.let { paymentId ->
        BackHandler { confirmPaymentId = null }
        AlertDialog(
            onDismissRequest = { if (!isBusy) confirmPaymentId = null },
            title = { Text("Konfirmasi Pembayaran Non-Tunai") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        "Pastikan dana sudah diterima di rekening/e-wallet sebelum mengonfirmasi.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    OutlinedTextField(
                        value = confirmReference,
                        onValueChange = { confirmReference = it },
                        label = { Text("Referensi Bukti / Mutasi (Opsional)") },
                        singleLine = true,
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("finance_confirm_payment_ref_input")
                    )
                }
            },
            dismissButton = {
                TextButton(
                    onClick = { confirmPaymentId = null },
                    modifier = Modifier.heightIn(min = 48.dp).minimumInteractiveComponentSize()
                ) { Text("Batal") }
            },
            confirmButton = {
                Button(
                    onClick = {
                        actions.onConfirmPendingPayment(paymentId, confirmReference, null)
                        confirmPaymentId = null
                        confirmReference = ""
                    },
                    enabled = !isBusy,
                    modifier = Modifier
                        .heightIn(min = 48.dp)
                        .minimumInteractiveComponentSize()
                        .testTag("finance_confirm_payment_submit")
                ) { Text("Konfirmasi") }
            }
        )
    }

    reasonDialogTarget?.let { (kind, targetId, title) ->
        BackHandler { reasonDialogTarget = null }
        AlertDialog(
            onDismissRequest = { if (!isBusy) reasonDialogTarget = null },
            title = { Text(title) },
            text = {
                OutlinedTextField(
                    value = reasonInput,
                    onValueChange = { reasonInput = it },
                    label = { Text("Alasan Wajib Diisi") },
                    minLines = 2,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("finance_reason_dialog_input")
                )
            },
            dismissButton = {
                TextButton(
                    onClick = { reasonDialogTarget = null },
                    modifier = Modifier.heightIn(min = 48.dp).minimumInteractiveComponentSize()
                ) { Text("Batal") }
            },
            confirmButton = {
                Button(
                    onClick = {
                        val trimmed = reasonInput.trim()
                        if (trimmed.isNotEmpty()) {
                            when (kind) {
                                "REJECT_PAY" -> actions.onRejectPendingPayment(targetId, trimmed)
                                "REVERSE_PAY" -> actions.onReversePayment(targetId, trimmed)
                                "REJECT_REFUND" -> actions.onRejectRefund(targetId, trimmed)
                            }
                            reasonDialogTarget = null
                            reasonInput = ""
                        }
                    },
                    enabled = !isBusy && reasonInput.trim().isNotEmpty(),
                    modifier = Modifier
                        .heightIn(min = 48.dp)
                        .minimumInteractiveComponentSize()
                        .testTag("finance_reason_dialog_submit")
                ) { Text("Simpan") }
            }
        )
    }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .testTag("finance_tab_payments"),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        FinanceSectionCard(
            title = "Pembayaran Non-Tunai Menunggu Konfirmasi (${state.pendingPayments.size})"
        ) {
            if (state.pendingPayments.isEmpty()) {
                FinanceEmptyNote("Tidak ada pembayaran non-tunai yang menunggu konfirmasi.")
            } else {
                state.pendingPayments.forEach { p ->
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("finance_pending_item_${p.id}"),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(p.paymentNumber, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
                                Text(
                                    "${p.paymentMethodLabel} • ${M2Formatting.formatTimestamp(p.receivedAt)}",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            Text(
                                M2Formatting.formatRupiah(p.netReceivedAmount),
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.primary
                            )
                        }
                        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            Button(
                                onClick = {
                                    confirmReference = p.referenceNumber.orEmpty()
                                    confirmPaymentId = p.id
                                },
                                enabled = !isBusy,
                                modifier = Modifier
                                    .heightIn(min = 48.dp)
                                    .minimumInteractiveComponentSize()
                                    .testTag("finance_confirm_pending_${p.id}")
                            ) { Text("Konfirmasi") }
                            OutlinedButton(
                                onClick = {
                                    reasonInput = ""
                                    reasonDialogTarget = Triple("REJECT_PAY", p.id, "Tolak Pembayaran Non-Tunai")
                                },
                                enabled = !isBusy,
                                modifier = Modifier
                                    .heightIn(min = 48.dp)
                                    .minimumInteractiveComponentSize()
                                    .testTag("finance_reject_pending_${p.id}")
                            ) { Text("Tolak") }
                        }
                        HorizontalDivider(color = LaundryTheme.colors.divider)
                    }
                }
            }
        }

        FinanceSectionCard(title = "Pengembalian Dana / Refund (${state.refunds.size})") {
            if (state.refunds.isEmpty()) {
                FinanceEmptyNote("Belum ada pengajuan refund.")
            } else {
                state.refunds.forEach { refund ->
                    val tone = when (refund.refundStatus) {
                        RefundStatus.PAID -> StatusTone.SUCCESS
                        RefundStatus.APPROVED -> StatusTone.INFO
                        RefundStatus.REQUESTED -> StatusTone.WARNING
                        RefundStatus.REJECTED -> StatusTone.ERROR
                    }
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("finance_refund_item_${refund.id}"),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(refund.refundNumber, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
                                Text(
                                    "${refund.reason} • ${refund.refundAccountName}",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            Column(horizontalAlignment = Alignment.End) {
                                Text(
                                    M2Formatting.formatRupiah(refund.refundAmount),
                                    style = MaterialTheme.typography.titleSmall,
                                    fontWeight = FontWeight.Bold
                                )
                                StatusIndicator(label = refund.refundStatus.name, tone = tone)
                            }
                        }
                        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            if (refund.refundStatus == RefundStatus.REQUESTED) {
                                Button(
                                    onClick = { actions.onApproveRefund(refund.id) },
                                    enabled = !isBusy,
                                    modifier = Modifier
                                        .heightIn(min = 48.dp)
                                        .minimumInteractiveComponentSize()
                                        .testTag("finance_approve_refund_${refund.id}")
                                ) { Text("Setujui") }
                                OutlinedButton(
                                    onClick = {
                                        reasonInput = ""
                                        reasonDialogTarget = Triple("REJECT_REFUND", refund.id, "Tolak Pengajuan Refund")
                                    },
                                    enabled = !isBusy,
                                    modifier = Modifier
                                        .heightIn(min = 48.dp)
                                        .minimumInteractiveComponentSize()
                                        .testTag("finance_reject_refund_${refund.id}")
                                ) { Text("Tolak") }
                            }
                            if (refund.refundStatus == RefundStatus.APPROVED) {
                                Button(
                                    onClick = { actions.onPayRefund(refund.id) },
                                    enabled = !isBusy,
                                    modifier = Modifier
                                        .heightIn(min = 48.dp)
                                        .minimumInteractiveComponentSize()
                                        .testTag("finance_pay_refund_${refund.id}")
                                ) { Text("Bayarkan Refund") }
                            }
                        }
                        HorizontalDivider(color = LaundryTheme.colors.divider)
                    }
                }
            }
        }

        FinanceSectionCard(title = "Riwayat Pembayaran Terbaru (${state.recentPayments.size})") {
            if (state.recentPayments.isEmpty()) {
                FinanceEmptyNote("Belum ada riwayat pembayaran tercatat.")
            } else {
                state.recentPayments.take(20).forEach { p ->
                    val tone = when (p.paymentStatus) {
                        PaymentRecordStatus.CONFIRMED -> StatusTone.SUCCESS
                        PaymentRecordStatus.PENDING -> StatusTone.WARNING
                        PaymentRecordStatus.REJECTED,
                        PaymentRecordStatus.REVERSED -> StatusTone.ERROR
                    }
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 4.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(p.paymentNumber, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Medium)
                            Text(
                                "${p.paymentMethodLabel} • ${M2Formatting.formatRupiah(p.netReceivedAmount)}",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            Spacer(modifier = Modifier.width(4.dp))
                            StatusIndicator(label = p.paymentStatus.name, tone = tone)
                        }
                        if (p.paymentStatus == PaymentRecordStatus.CONFIRMED) {
                            OutlinedButton(
                                onClick = {
                                    reasonInput = ""
                                    reasonDialogTarget = Triple("REVERSE_PAY", p.id, "Reversal Pembayaran")
                                },
                                enabled = !isBusy,
                                modifier = Modifier
                                    .heightIn(min = 48.dp)
                                    .minimumInteractiveComponentSize()
                                    .testTag("finance_reverse_payment_${p.id}")
                            ) { Text("Reversal") }
                        }
                    }
                    HorizontalDivider(color = LaundryTheme.colors.divider)
                }
            }
        }
    }
}

@Composable
internal fun FinanceSectionCard(
    title: String,
    modifier: Modifier = Modifier,
    content: @Composable () -> Unit
) {
    Card(
        modifier = modifier.fillMaxWidth(),
        shape = MaterialTheme.shapes.medium,
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Text(
                text = title,
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.SemiBold,
                color = MaterialTheme.colorScheme.onSurface
            )
            content()
        }
    }
}

@Composable
internal fun FinanceEmptyNote(message: String) {
    Text(
        text = message,
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant
    )
}
