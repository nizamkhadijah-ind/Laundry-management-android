package com.nizamkhadijah.laundrymanagement.ui.screens

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.History
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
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
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.nizamkhadijah.laundrymanagement.domain.model.UserRole
import com.nizamkhadijah.laundrymanagement.domain.payment.PaymentRecordStatus
import com.nizamkhadijah.laundrymanagement.ui.components.StatusIndicator
import com.nizamkhadijah.laundrymanagement.ui.components.StatusTone
import com.nizamkhadijah.laundrymanagement.ui.theme.LaundryTheme
import com.nizamkhadijah.laundrymanagement.ui.util.M2Formatting
import com.nizamkhadijah.laundrymanagement.ui.viewmodel.OrderExtendedPaymentActions
import com.nizamkhadijah.laundrymanagement.ui.viewmodel.OrderExtendedPaymentUiState

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun OrderExtendedPaymentSection(
    outstandingAmount: Long,
    canRecordPayment: Boolean,
    extState: OrderExtendedPaymentUiState,
    actions: OrderExtendedPaymentActions
) {
    if (!extState.isAvailable) return

    var activeDialog by remember { mutableStateOf<String?>(null) }
    var targetPaymentId by remember { mutableStateOf<String?>(null) }
    var selectedMethodId by remember { mutableStateOf<String?>(null) }
    var selectedAccountId by remember { mutableStateOf<String?>(null) }
    var amountInput by remember { mutableStateOf("") }
    var refInput by remember { mutableStateOf("") }
    var reasonInput by remember { mutableStateOf("") }

    activeDialog?.let { dlg ->
        BackHandler { activeDialog = null }
        AlertDialog(
            onDismissRequest = { if (!extState.isBusy) activeDialog = null },
            title = {
                Text(
                    when (dlg) {
                        "NON_CASH" -> "Catat Non-Tunai (PENDING)"
                        "DEPOSIT" -> "Bayar dengan Deposit"
                        "CREDIT" -> "Bayar dengan Kredit"
                        "REFUND" -> "Ajukan Refund Pembayaran"
                        else -> "Reversal Pembayaran"
                    }
                )
            },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    if (dlg == "NON_CASH" || dlg == "REFUND") {
                        val methods = if (dlg == "NON_CASH") extState.nonCashMethods else extState.allActiveMethods
                        Text("Metode", style = MaterialTheme.typography.labelMedium)
                        FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            methods.forEach { m ->
                                FilterChip(selected = selectedMethodId == m.id, onClick = { selectedMethodId = m.id }, label = { Text(m.methodName) }, modifier = Modifier.heightIn(min = 48.dp))
                            }
                        }
                        Text("Akun Keuangan", style = MaterialTheme.typography.labelMedium)
                        FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            extState.activeAccounts.forEach { a ->
                                FilterChip(selected = selectedAccountId == a.id, onClick = { selectedAccountId = a.id }, label = { Text(a.accountName) }, modifier = Modifier.heightIn(min = 48.dp))
                            }
                        }
                    }
                    if (dlg == "DEPOSIT") {
                        FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            extState.customerDeposits.forEach { d ->
                                FilterChip(selected = selectedAccountId == d.id, onClick = { selectedAccountId = d.id }, label = { Text("${d.depositNumber} (${M2Formatting.formatRupiah(d.balance)})") }, modifier = Modifier.heightIn(min = 48.dp))
                            }
                        }
                    }
                    if (dlg == "CREDIT") {
                        FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            extState.customerCredits.forEach { c ->
                                FilterChip(selected = selectedAccountId == c.id, onClick = { selectedAccountId = c.id }, label = { Text("${c.creditNumber} (${M2Formatting.formatRupiah(c.balance)})") }, modifier = Modifier.heightIn(min = 48.dp))
                            }
                        }
                    }
                    if (dlg != "REVERSAL") {
                        OutlinedTextField(
                            value = amountInput,
                            onValueChange = { amountInput = it },
                            label = { Text("Nominal (Rp)") },
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth().testTag("order_ext_pay_amount_input")
                        )
                    }
                    if (dlg == "NON_CASH") {
                        OutlinedTextField(
                            value = refInput,
                            onValueChange = { refInput = it },
                            label = { Text("Nomor Referensi (Opsional)") },
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth()
                        )
                    }
                    OutlinedTextField(
                        value = reasonInput,
                        onValueChange = { reasonInput = it },
                        label = { Text(if (dlg == "REFUND" || dlg == "REVERSAL") "Alasan Wajib Diisi" else "Catatan (Opsional)") },
                        minLines = 2,
                        modifier = Modifier.fillMaxWidth().testTag("order_ext_pay_reason_input")
                    )
                }
            },
            dismissButton = {
                TextButton({ activeDialog = null }, modifier = Modifier.heightIn(min = 48.dp).minimumInteractiveComponentSize()) { Text("Batal") }
            },
            confirmButton = {
                Button(
                    onClick = {
                        val amt = amountInput.trim().toLongOrNull() ?: 0L
                        when (dlg) {
                            "NON_CASH" -> {
                                val mid = selectedMethodId ?: return@Button
                                val aid = selectedAccountId ?: return@Button
                                actions.onSubmitNonCashPending(mid, aid, amt, refInput, reasonInput)
                            }
                            "DEPOSIT" -> {
                                val did = selectedAccountId ?: return@Button
                                actions.onPayWithDeposit(did, amt, reasonInput)
                            }
                            "CREDIT" -> {
                                val cid = selectedAccountId ?: return@Button
                                actions.onPayWithCredit(cid, amt, reasonInput)
                            }
                            "REFUND" -> {
                                val pid = targetPaymentId ?: return@Button
                                val mid = selectedMethodId ?: return@Button
                                val aid = selectedAccountId ?: return@Button
                                actions.onRequestRefund(pid, amt, mid, aid, reasonInput)
                            }
                            "REVERSAL" -> {
                                val pid = targetPaymentId ?: return@Button
                                actions.onReversePayment(pid, reasonInput)
                            }
                        }
                        activeDialog = null
                    },
                    enabled = !extState.isBusy,
                    modifier = Modifier.heightIn(min = 48.dp).minimumInteractiveComponentSize().testTag("order_ext_pay_submit")
                ) { Text("Kirim") }
            }
        )
    }

    DetailSectionCard(
        title = "Pembayaran Lanjutan & Riwayat",
        icon = Icons.Outlined.History,
        modifier = Modifier.testTag("order_detail_extended_payment_card")
    ) {
        extState.feedbackMessage?.let { msg ->
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                Text(
                    text = msg,
                    style = MaterialTheme.typography.bodySmall,
                    color = if (extState.isFeedbackError) MaterialTheme.colorScheme.error else LaundryTheme.colors.success,
                    modifier = Modifier.weight(1f).testTag("order_ext_pay_feedback")
                )
                TextButton(actions.onDismissFeedback, modifier = Modifier.heightIn(min = 48.dp).minimumInteractiveComponentSize()) { Text("Tutup") }
            }
        }

        if (canRecordPayment && outstandingAmount > 0L) {
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                if (extState.nonCashMethods.isNotEmpty() && extState.activeAccounts.isNotEmpty()) {
                    OutlinedButton(
                        onClick = {
                            selectedMethodId = extState.nonCashMethods.first().id
                            selectedAccountId = extState.activeAccounts.first().id
                            amountInput = outstandingAmount.toString()
                            refInput = ""
                            reasonInput = ""
                            activeDialog = "NON_CASH"
                        },
                        modifier = Modifier.heightIn(min = 48.dp).minimumInteractiveComponentSize().testTag("order_detail_noncash_button")
                    ) { Text("Non-Tunai (Pending)") }
                }
                if (extState.customerDeposits.isNotEmpty()) {
                    OutlinedButton(
                        onClick = {
                            selectedAccountId = extState.customerDeposits.first().id
                            amountInput = minOf(outstandingAmount, extState.customerDeposits.first().balance).toString()
                            reasonInput = ""
                            activeDialog = "DEPOSIT"
                        },
                        modifier = Modifier.heightIn(min = 48.dp).minimumInteractiveComponentSize().testTag("order_detail_pay_deposit_button")
                    ) { Text("Bayar Deposit") }
                }
                if (extState.customerCredits.isNotEmpty()) {
                    OutlinedButton(
                        onClick = {
                            selectedAccountId = extState.customerCredits.first().id
                            amountInput = minOf(outstandingAmount, extState.customerCredits.first().balance).toString()
                            reasonInput = ""
                            activeDialog = "CREDIT"
                        },
                        modifier = Modifier.heightIn(min = 48.dp).minimumInteractiveComponentSize().testTag("order_detail_pay_credit_button")
                    ) { Text("Bayar Kredit") }
                }
            }
        }

        if (extState.orderPayments.isEmpty()) {
            Text("Belum ada riwayat pembayaran untuk pesanan ini.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        } else {
            extState.orderPayments.forEach { p ->
                val tone = when (p.paymentStatus) {
                    PaymentRecordStatus.CONFIRMED -> StatusTone.SUCCESS
                    PaymentRecordStatus.PENDING -> StatusTone.WARNING
                    PaymentRecordStatus.REJECTED,
                    PaymentRecordStatus.REVERSED -> StatusTone.ERROR
                }
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(p.paymentNumber, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Medium)
                            Text("${p.paymentMethodLabel} • ${M2Formatting.formatRupiah(p.netReceivedAmount)}", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                        StatusIndicator(label = p.paymentStatus.name, tone = tone)
                    }
                    if (p.paymentStatus == PaymentRecordStatus.CONFIRMED) {
                        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            if (extState.allActiveMethods.isNotEmpty() && extState.activeAccounts.isNotEmpty()) {
                                OutlinedButton(
                                    onClick = {
                                        targetPaymentId = p.id
                                        selectedMethodId = extState.allActiveMethods.first().id
                                        selectedAccountId = extState.activeAccounts.first().id
                                        amountInput = p.netReceivedAmount.toString()
                                        reasonInput = ""
                                        activeDialog = "REFUND"
                                    },
                                    modifier = Modifier.heightIn(min = 48.dp).minimumInteractiveComponentSize().testTag("order_request_refund_${p.id}")
                                ) { Text("Ajukan Refund") }
                            }
                            if (extState.activeRole == UserRole.OWNER) {
                                OutlinedButton(
                                    onClick = {
                                        targetPaymentId = p.id
                                        reasonInput = ""
                                        activeDialog = "REVERSAL"
                                    },
                                    modifier = Modifier.heightIn(min = 48.dp).minimumInteractiveComponentSize().testTag("order_reverse_payment_${p.id}")
                                ) { Text("Reversal") }
                            }
                        }
                    }
                    HorizontalDivider(color = LaundryTheme.colors.divider)
                }
            }
        }
    }
}
