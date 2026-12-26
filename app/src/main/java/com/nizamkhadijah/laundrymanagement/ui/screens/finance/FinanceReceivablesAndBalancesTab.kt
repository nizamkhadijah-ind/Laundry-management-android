package com.nizamkhadijah.laundrymanagement.ui.screens.finance

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.text.KeyboardOptions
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
import com.nizamkhadijah.laundrymanagement.domain.finance.CreateCustomerBalanceAccountInput
import com.nizamkhadijah.laundrymanagement.domain.finance.CustomerBalanceAccountStatus
import com.nizamkhadijah.laundrymanagement.domain.finance.CustomerBalanceTxDirection
import com.nizamkhadijah.laundrymanagement.domain.finance.ReceivableStatus
import com.nizamkhadijah.laundrymanagement.domain.finance.WriteOffReceivableInput
import com.nizamkhadijah.laundrymanagement.ui.components.StatusIndicator
import com.nizamkhadijah.laundrymanagement.ui.components.StatusTone
import com.nizamkhadijah.laundrymanagement.ui.theme.LaundryTheme
import com.nizamkhadijah.laundrymanagement.ui.util.M2Formatting
import com.nizamkhadijah.laundrymanagement.ui.viewmodel.FinanceUiActions
import com.nizamkhadijah.laundrymanagement.ui.viewmodel.FinanceWorkspaceState

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun FinanceReceivablesAndBalancesTab(
    state: FinanceWorkspaceState,
    isBusy: Boolean,
    actions: FinanceUiActions
) {
    var writeOffTargetId by remember { mutableStateOf<String?>(null) }
    var writeOffAmount by remember { mutableStateOf("") }
    var writeOffReason by remember { mutableStateOf("") }

    var adjustTarget by remember { mutableStateOf<Pair<String, Boolean>?>(null) } // accountId to isDeposit
    var adjustDir by remember { mutableStateOf(CustomerBalanceTxDirection.IN) }
    var adjustAmount by remember { mutableStateOf("") }
    var adjustReason by remember { mutableStateOf("") }

    var createAccountType by remember { mutableStateOf<Boolean?>(null) } // true=deposit, false=credit
    var selectedCustomerId by remember { mutableStateOf<String?>(null) }

    writeOffTargetId?.let { recId ->
        BackHandler { writeOffTargetId = null }
        AlertDialog(
            onDismissRequest = { if (!isBusy) writeOffTargetId = null },
            title = { Text("Penghapusan Piutang (Write-off)") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(
                        value = writeOffAmount,
                        onValueChange = { writeOffAmount = it },
                        label = { Text("Nominal Hapus Buku (Rp)") },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth().testTag("finance_writeoff_amount_input")
                    )
                    OutlinedTextField(
                        value = writeOffReason,
                        onValueChange = { writeOffReason = it },
                        label = { Text("Alasan Penghapusan") },
                        minLines = 2,
                        modifier = Modifier.fillMaxWidth().testTag("finance_writeoff_reason_input")
                    )
                }
            },
            dismissButton = {
                TextButton(
                    onClick = { writeOffTargetId = null },
                    modifier = Modifier.heightIn(min = 48.dp).minimumInteractiveComponentSize()
                ) { Text("Batal") }
            },
            confirmButton = {
                Button(
                    onClick = {
                        val amt = writeOffAmount.trim().toLongOrNull() ?: 0L
                        if (amt > 0L && writeOffReason.trim().isNotEmpty()) {
                            actions.onWriteOffReceivable(WriteOffReceivableInput(receivableId = recId, amount = amt, reason = writeOffReason.trim()))
                            writeOffTargetId = null
                        }
                    },
                    enabled = !isBusy,
                    modifier = Modifier.heightIn(min = 48.dp).minimumInteractiveComponentSize().testTag("finance_writeoff_submit")
                ) { Text("Proses") }
            }
        )
    }

    adjustTarget?.let { (accountId, isDeposit) ->
        BackHandler { adjustTarget = null }
        AlertDialog(
            onDismissRequest = { if (!isBusy) adjustTarget = null },
            title = { Text(if (isDeposit) "Penyesuaian Saldo Deposit" else "Penyesuaian Saldo Kredit") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        FilterChip(
                            selected = adjustDir == CustomerBalanceTxDirection.IN,
                            onClick = { adjustDir = CustomerBalanceTxDirection.IN },
                            label = { Text("Tambah (IN)") },
                            modifier = Modifier.heightIn(min = 48.dp)
                        )
                        FilterChip(
                            selected = adjustDir == CustomerBalanceTxDirection.OUT,
                            onClick = { adjustDir = CustomerBalanceTxDirection.OUT },
                            label = { Text("Kurangi (OUT)") },
                            modifier = Modifier.heightIn(min = 48.dp)
                        )
                    }
                    OutlinedTextField(
                        value = adjustAmount,
                        onValueChange = { adjustAmount = it },
                        label = { Text("Nominal (Rp)") },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    OutlinedTextField(
                        value = adjustReason,
                        onValueChange = { adjustReason = it },
                        label = { Text("Alasan Penyesuaian") },
                        minLines = 2,
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            },
            dismissButton = {
                TextButton(
                    onClick = { adjustTarget = null },
                    modifier = Modifier.heightIn(min = 48.dp).minimumInteractiveComponentSize()
                ) { Text("Batal") }
            },
            confirmButton = {
                Button(
                    onClick = {
                        val amt = adjustAmount.trim().toLongOrNull() ?: 0L
                        val reason = adjustReason.trim()
                        if (amt > 0L && reason.isNotEmpty()) {
                            if (isDeposit) actions.onAdjustDeposit(accountId, adjustDir, amt, reason)
                            else actions.onAdjustCredit(accountId, adjustDir, amt, reason)
                            adjustTarget = null
                        }
                    },
                    enabled = !isBusy,
                    modifier = Modifier.heightIn(min = 48.dp).minimumInteractiveComponentSize()
                ) { Text("Simpan") }
            }
        )
    }

    createAccountType?.let { isDeposit ->
        BackHandler { createAccountType = null }
        AlertDialog(
            onDismissRequest = { if (!isBusy) createAccountType = null },
            title = { Text(if (isDeposit) "Buat Akun Deposit Pelanggan" else "Buat Akun Kredit Pelanggan") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    if (state.customers.isEmpty()) {
                        FinanceEmptyNote("Daftar pelanggan belum tersedia.")
                    } else {
                        FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            state.customers.take(20).forEach { customer ->
                                FilterChip(
                                    selected = selectedCustomerId == customer.id,
                                    onClick = { selectedCustomerId = customer.id },
                                    label = { Text(customer.name) },
                                    modifier = Modifier.heightIn(min = 48.dp)
                                )
                            }
                        }
                    }
                }
            },
            dismissButton = {
                TextButton(
                    onClick = { createAccountType = null },
                    modifier = Modifier.heightIn(min = 48.dp).minimumInteractiveComponentSize()
                ) { Text("Batal") }
            },
            confirmButton = {
                Button(
                    onClick = {
                        val custId = selectedCustomerId ?: return@Button
                        val input = CreateCustomerBalanceAccountInput(customerId = custId)
                        if (isDeposit) actions.onCreateDepositAccount(input)
                        else actions.onCreateCreditAccount(input)
                        createAccountType = null
                    },
                    enabled = !isBusy && selectedCustomerId != null,
                    modifier = Modifier.heightIn(min = 48.dp).minimumInteractiveComponentSize()
                ) { Text("Buat Akun") }
            }
        )
    }

    Column(
        modifier = Modifier.fillMaxWidth().testTag("finance_tab_receivables"),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        val overview = state.receivableOverview
        FinanceSectionCard(
            title = "Piutang Pelanggan (${overview?.openCount ?: 0} terbuka)"
        ) {
            if (overview == null || overview.items.isEmpty()) {
                FinanceEmptyNote("Belum ada data piutang pelanggan.")
            } else {
                Text(
                    "Total sisa piutang terbuka: ${M2Formatting.formatRupiah(overview.totalOpenOutstanding)} • Jatuh tempo: ${overview.overdueCount}",
                    style = MaterialTheme.typography.bodySmall,
                    fontWeight = FontWeight.Medium,
                    color = MaterialTheme.colorScheme.primary
                )
                overview.items.forEach { rec ->
                    val tone = when (rec.status) {
                        ReceivableStatus.PAID -> StatusTone.SUCCESS
                        ReceivableStatus.PARTIAL -> StatusTone.WARNING
                        ReceivableStatus.OPEN -> StatusTone.INFO
                        ReceivableStatus.WRITTEN_OFF -> StatusTone.NEUTRAL
                    }
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text("${rec.receivableNumber} • ${rec.customerName}", style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.SemiBold)
                            Text(
                                "Sisa ${M2Formatting.formatRupiah(rec.outstandingAmount)} / Awal ${M2Formatting.formatRupiah(rec.originalAmount)}",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            StatusIndicator(label = rec.status.name, tone = tone)
                        }
                        if (rec.outstandingAmount > 0L && (rec.status == ReceivableStatus.OPEN || rec.status == ReceivableStatus.PARTIAL)) {
                            OutlinedButton(
                                onClick = {
                                    writeOffAmount = rec.outstandingAmount.toString()
                                    writeOffReason = ""
                                    writeOffTargetId = rec.id
                                },
                                enabled = !isBusy,
                                modifier = Modifier.heightIn(min = 48.dp).minimumInteractiveComponentSize()
                            ) { Text("Hapus Buku") }
                        }
                    }
                    HorizontalDivider(color = LaundryTheme.colors.divider)
                }
            }
        }

        FinanceSectionCard(title = "Deposit Pelanggan (${state.depositAccounts.size})") {
            OutlinedButton(
                onClick = {
                    selectedCustomerId = state.customers.firstOrNull()?.id
                    createAccountType = true
                },
                enabled = !isBusy,
                modifier = Modifier.heightIn(min = 48.dp).minimumInteractiveComponentSize()
            ) { Text("Tambah Akun Deposit") }
            if (state.depositAccounts.isEmpty()) {
                FinanceEmptyNote("Belum ada akun deposit pelanggan.")
            } else {
                state.depositAccounts.forEach { acc ->
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text("${acc.depositNumber} • ${acc.customerName}", style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Medium)
                            Text(M2Formatting.formatRupiah(acc.balance), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.primary)
                            StatusIndicator(
                                label = acc.status.name,
                                tone = if (acc.status == CustomerBalanceAccountStatus.ACTIVE) StatusTone.SUCCESS else StatusTone.NEUTRAL
                            )
                        }
                        OutlinedButton(
                            onClick = {
                                adjustAmount = ""
                                adjustReason = ""
                                adjustDir = CustomerBalanceTxDirection.IN
                                adjustTarget = acc.id to true
                            },
                            enabled = !isBusy && acc.status == CustomerBalanceAccountStatus.ACTIVE,
                            modifier = Modifier.heightIn(min = 48.dp).minimumInteractiveComponentSize()
                        ) { Text("Sesuaikan") }
                    }
                    HorizontalDivider(color = LaundryTheme.colors.divider)
                }
            }
        }

        FinanceSectionCard(title = "Kredit Pelanggan (${state.creditAccounts.size})") {
            OutlinedButton(
                onClick = {
                    selectedCustomerId = state.customers.firstOrNull()?.id
                    createAccountType = false
                },
                enabled = !isBusy,
                modifier = Modifier.heightIn(min = 48.dp).minimumInteractiveComponentSize()
            ) { Text("Tambah Akun Kredit") }
            if (state.creditAccounts.isEmpty()) {
                FinanceEmptyNote("Belum ada akun kredit pelanggan.")
            } else {
                state.creditAccounts.forEach { acc ->
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text("${acc.creditNumber} • ${acc.customerName}", style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Medium)
                            Text(M2Formatting.formatRupiah(acc.balance), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.primary)
                            StatusIndicator(
                                label = acc.status.name,
                                tone = if (acc.status == CustomerBalanceAccountStatus.ACTIVE) StatusTone.SUCCESS else StatusTone.NEUTRAL
                            )
                        }
                        OutlinedButton(
                            onClick = {
                                adjustAmount = ""
                                adjustReason = ""
                                adjustDir = CustomerBalanceTxDirection.IN
                                adjustTarget = acc.id to false
                            },
                            enabled = !isBusy && acc.status == CustomerBalanceAccountStatus.ACTIVE,
                            modifier = Modifier.heightIn(min = 48.dp).minimumInteractiveComponentSize()
                        ) { Text("Sesuaikan") }
                    }
                    HorizontalDivider(color = LaundryTheme.colors.divider)
                }
            }
        }
    }
}
