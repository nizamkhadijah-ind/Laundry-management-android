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
import com.nizamkhadijah.laundrymanagement.domain.finance.AccountAdjustmentCategory
import com.nizamkhadijah.laundrymanagement.domain.finance.AccountAdjustmentStatus
import com.nizamkhadijah.laundrymanagement.domain.finance.CashCountStatus
import com.nizamkhadijah.laundrymanagement.domain.finance.CreateAccountAdjustmentInput
import com.nizamkhadijah.laundrymanagement.domain.finance.CreateAccountTransferInput
import com.nizamkhadijah.laundrymanagement.domain.finance.CreateOwnerFundingInput
import com.nizamkhadijah.laundrymanagement.domain.finance.CustomerBalanceTxDirection
import com.nizamkhadijah.laundrymanagement.domain.finance.OwnerFundingStatus
import com.nizamkhadijah.laundrymanagement.domain.finance.OwnerFundingType
import com.nizamkhadijah.laundrymanagement.domain.finance.RecordCashCountInput
import com.nizamkhadijah.laundrymanagement.domain.payment.FinancialAccountStatus
import com.nizamkhadijah.laundrymanagement.domain.payment.FinancialAccountType
import com.nizamkhadijah.laundrymanagement.ui.components.StatusIndicator
import com.nizamkhadijah.laundrymanagement.ui.components.StatusTone
import com.nizamkhadijah.laundrymanagement.ui.theme.LaundryTheme
import com.nizamkhadijah.laundrymanagement.ui.util.M2Formatting
import com.nizamkhadijah.laundrymanagement.ui.viewmodel.FinanceUiActions
import com.nizamkhadijah.laundrymanagement.ui.viewmodel.FinanceWorkspaceState
import java.util.UUID

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun FinanceControlTab(
    state: FinanceWorkspaceState,
    isBusy: Boolean,
    actions: FinanceUiActions
) {
    var activeDialog by remember { mutableStateOf<String?>(null) }
    var fromAccountId by remember { mutableStateOf<String?>(null) }
    var toAccountId by remember { mutableStateOf<String?>(null) }
    var amountInput by remember { mutableStateOf("") }
    var reasonInput by remember { mutableStateOf("") }
    var adjDirection by remember { mutableStateOf(CustomerBalanceTxDirection.IN) }
    var fundingType by remember { mutableStateOf(OwnerFundingType.CAPITAL_CONTRIBUTION) }

    val activeAccounts = state.financialAccounts.filter { it.account.status == FinancialAccountStatus.ACTIVE }
    val pettyCashAccounts = activeAccounts.filter { it.account.accountType == FinancialAccountType.PETTY_CASH }

    activeDialog?.let { dlg ->
        BackHandler { activeDialog = null }
        AlertDialog(
            onDismissRequest = { activeDialog = null },
            title = {
                Text(
                    when (dlg) {
                        "TRANSFER" -> "Transfer Antar Akun"
                        "ADJUST" -> "Penyesuaian Saldo Akun"
                        "FUNDING" -> "Pendanaan Owner"
                        else -> "Hitung Kas Kecil (Petty Cash)"
                    }
                )
            },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    val selectable = if (dlg == "CASH_COUNT") pettyCashAccounts else activeAccounts
                    Text(if (dlg == "TRANSFER") "Akun Sumber" else "Akun Keuangan", style = MaterialTheme.typography.labelMedium)
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        selectable.forEach { ab ->
                            FilterChip(selected = fromAccountId == ab.account.id, onClick = { fromAccountId = ab.account.id }, label = { Text(ab.account.accountName) }, modifier = Modifier.heightIn(min = 48.dp))
                        }
                    }
                    if (dlg == "TRANSFER") {
                        Text("Akun Tujuan", style = MaterialTheme.typography.labelMedium)
                        FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            activeAccounts.forEach { ab ->
                                FilterChip(selected = toAccountId == ab.account.id, onClick = { toAccountId = ab.account.id }, label = { Text(ab.account.accountName) }, modifier = Modifier.heightIn(min = 48.dp))
                            }
                        }
                    }
                    if (dlg == "ADJUST") {
                        FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            CustomerBalanceTxDirection.entries.forEach { d ->
                                FilterChip(selected = adjDirection == d, onClick = { adjDirection = d }, label = { Text(d.name) }, modifier = Modifier.heightIn(min = 48.dp))
                            }
                        }
                    }
                    if (dlg == "FUNDING") {
                        FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            OwnerFundingType.entries.forEach { t ->
                                FilterChip(selected = fundingType == t, onClick = { fundingType = t }, label = { Text(t.name) }, modifier = Modifier.heightIn(min = 48.dp))
                            }
                        }
                    }
                    OutlinedTextField(
                        value = amountInput,
                        onValueChange = { amountInput = it },
                        label = { Text(if (dlg == "CASH_COUNT") "Jumlah Fisik Kas Kecil (Rp)" else "Nominal (Rp)") },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    OutlinedTextField(
                        value = reasonInput,
                        onValueChange = { reasonInput = it },
                        label = { Text("Alasan / Keterangan") },
                        minLines = 2,
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            },
            dismissButton = { TextButton({ activeDialog = null }, modifier = Modifier.heightIn(min = 48.dp).minimumInteractiveComponentSize()) { Text("Batal") } },
            confirmButton = {
                Button(
                    onClick = {
                        val src = fromAccountId ?: return@Button
                        val amt = amountInput.toLongOrNull() ?: return@Button
                        val reason = reasonInput.trim().ifEmpty { "Pencatatan operasional" }
                        when (dlg) {
                            "TRANSFER" -> {
                                val dst = toAccountId ?: return@Button
                                actions.onCreateAccountTransfer(
                                    CreateAccountTransferInput(
                                        fromAccountId = src,
                                        toAccountId = dst,
                                        transferAmount = amt,
                                        transferReason = reason,
                                        idempotencyKey = "trf-${UUID.randomUUID()}"
                                    )
                                )
                            }
                            "ADJUST" -> actions.onCreateAccountAdjustment(
                                CreateAccountAdjustmentInput(
                                    financialAccountId = src,
                                    direction = adjDirection,
                                    category = AccountAdjustmentCategory.DATA_CORRECTION,
                                    amount = amt,
                                    reason = reason,
                                    postImmediately = false
                                )
                            )
                            "FUNDING" -> actions.onCreateOwnerFunding(
                                CreateOwnerFundingInput(
                                    financialAccountId = src,
                                    type = fundingType,
                                    amount = amt,
                                    description = reason,
                                    idempotencyKey = "fnd-${UUID.randomUUID()}",
                                    postImmediately = false
                                )
                            )
                            else -> actions.onRecordCashCount(
                                RecordCashCountInput(financialAccountId = src, physicalAmount = amt, reason = reason)
                            )
                        }
                        activeDialog = null
                    },
                    enabled = !isBusy && fromAccountId != null && (amountInput.toLongOrNull() ?: -1L) >= 0L,
                    modifier = Modifier.heightIn(min = 48.dp).minimumInteractiveComponentSize()
                ) { Text("Simpan") }
            }
        )
    }

    Column(
        modifier = Modifier.fillMaxWidth().testTag("finance_tab_control"),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        state.reconciliation?.let { recon ->
            FinanceSectionCard(title = "Rekonsiliasi Buku Besar") {
                StatusIndicator(
                    label = if (recon.isConsistent) "KONSISTEN" else "PERLU CEK",
                    tone = if (recon.isConsistent) StatusTone.SUCCESS else StatusTone.WARNING
                )
                Text("Total Saldo Kas & Bank: ${M2Formatting.formatRupiah(recon.totalCashAndBankBalance)}", style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.SemiBold)
                Text("Transaksi POSTED tanpa leg akun: ${recon.postedTransactionsWithoutAccountLegs} • Reversed: ${recon.reversedTransactionsCount}", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }

        FinanceSectionCard(title = "Aksi Kontrol Kas & Modal") {
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedButton(onClick = { fromAccountId = activeAccounts.firstOrNull()?.account?.id; toAccountId = activeAccounts.drop(1).firstOrNull()?.account?.id; amountInput = ""; reasonInput = ""; activeDialog = "TRANSFER" }, enabled = !isBusy && activeAccounts.size >= 2, modifier = Modifier.heightIn(min = 48.dp).minimumInteractiveComponentSize()) { Text("Transfer Akun") }
                OutlinedButton(onClick = { fromAccountId = activeAccounts.firstOrNull()?.account?.id; amountInput = ""; reasonInput = ""; activeDialog = "ADJUST" }, enabled = !isBusy && activeAccounts.isNotEmpty(), modifier = Modifier.heightIn(min = 48.dp).minimumInteractiveComponentSize()) { Text("Penyesuaian") }
                OutlinedButton(onClick = { fromAccountId = activeAccounts.firstOrNull()?.account?.id; amountInput = ""; reasonInput = ""; activeDialog = "FUNDING" }, enabled = !isBusy && activeAccounts.isNotEmpty(), modifier = Modifier.heightIn(min = 48.dp).minimumInteractiveComponentSize()) { Text("Modal / Prive") }
                OutlinedButton(onClick = { fromAccountId = pettyCashAccounts.firstOrNull()?.account?.id; amountInput = ""; reasonInput = ""; activeDialog = "CASH_COUNT" }, enabled = !isBusy && pettyCashAccounts.isNotEmpty(), modifier = Modifier.heightIn(min = 48.dp).minimumInteractiveComponentSize()) { Text("Hitung Kas Kecil") }
            }
        }

        FinanceSectionCard(title = "Transfer Antar Akun (${state.accountTransfers.size})") {
            if (state.accountTransfers.isEmpty()) FinanceEmptyNote("Belum ada transfer antar akun.")
            state.accountTransfers.forEach { tr ->
                Text("${tr.transferNumber}: ${tr.fromAccountName} → ${tr.toAccountName} • ${M2Formatting.formatRupiah(tr.transferAmount)}", style = MaterialTheme.typography.bodySmall)
                HorizontalDivider(color = LaundryTheme.colors.divider)
            }
        }

        FinanceSectionCard(title = "Penyesuaian & Pendanaan") {
            state.accountAdjustments.forEach { adj ->
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text("${adj.adjustmentNumber} • ${adj.financialAccountName} (${adj.direction.name})", style = MaterialTheme.typography.bodySmall, fontWeight = FontWeight.Medium)
                        Text("${M2Formatting.formatRupiah(adj.amount)} • ${adj.status.name}", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    if (adj.status == AccountAdjustmentStatus.PENDING) {
                        Button({ actions.onPostAccountAdjustment(adj.id) }, enabled = !isBusy, modifier = Modifier.heightIn(min = 48.dp).minimumInteractiveComponentSize()) { Text("Posting") }
                    }
                }
                HorizontalDivider(color = LaundryTheme.colors.divider)
            }
            state.ownerFunding.forEach { f ->
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text("${f.transactionNumber} • ${f.type.name}", style = MaterialTheme.typography.bodySmall, fontWeight = FontWeight.Medium)
                        Text("${M2Formatting.formatRupiah(f.amount)} • ${f.status.name}", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    if (f.status == OwnerFundingStatus.PENDING) {
                        Button({ actions.onPostOwnerFunding(f.id) }, enabled = !isBusy, modifier = Modifier.heightIn(min = 48.dp).minimumInteractiveComponentSize()) { Text("Posting") }
                    }
                }
                HorizontalDivider(color = LaundryTheme.colors.divider)
            }
            state.cashCounts.forEach { cc ->
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text("${cc.cashCountNumber} • ${cc.financialAccountName}", style = MaterialTheme.typography.bodySmall, fontWeight = FontWeight.Medium)
                        Text("Fisik ${M2Formatting.formatRupiah(cc.physicalAmount)} | Selisih ${M2Formatting.formatRupiah(cc.varianceAmount)} • ${cc.status.name}", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    if (cc.status == CashCountStatus.RECORDED || cc.status == CashCountStatus.PENDING_APPROVAL) {
                        Button({ actions.onApproveCashCount(cc.id) }, enabled = !isBusy, modifier = Modifier.heightIn(min = 48.dp).minimumInteractiveComponentSize()) { Text("Setujui") }
                    }
                }
                HorizontalDivider(color = LaundryTheme.colors.divider)
            }
        }
    }
}
