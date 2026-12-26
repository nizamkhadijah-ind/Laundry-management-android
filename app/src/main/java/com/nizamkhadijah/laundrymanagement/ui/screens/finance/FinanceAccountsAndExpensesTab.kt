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
import com.nizamkhadijah.laundrymanagement.domain.finance.CreateExpenseInput
import com.nizamkhadijah.laundrymanagement.domain.finance.ExpensePaymentStatus
import com.nizamkhadijah.laundrymanagement.domain.finance.PayExpenseInput
import com.nizamkhadijah.laundrymanagement.domain.finance.SaveExpenseCategoryInput
import com.nizamkhadijah.laundrymanagement.domain.finance.SaveFinancialAccountInput
import com.nizamkhadijah.laundrymanagement.domain.finance.SavePaymentMethodInput
import com.nizamkhadijah.laundrymanagement.domain.payment.FinancialAccountStatus
import com.nizamkhadijah.laundrymanagement.domain.payment.FinancialAccountType
import com.nizamkhadijah.laundrymanagement.domain.payment.PaymentMethodStatus
import com.nizamkhadijah.laundrymanagement.domain.payment.PaymentMethodType
import com.nizamkhadijah.laundrymanagement.ui.components.StatusIndicator
import com.nizamkhadijah.laundrymanagement.ui.components.StatusTone
import com.nizamkhadijah.laundrymanagement.ui.theme.LaundryTheme
import com.nizamkhadijah.laundrymanagement.ui.util.M2Formatting
import com.nizamkhadijah.laundrymanagement.ui.viewmodel.FinanceUiActions
import com.nizamkhadijah.laundrymanagement.ui.viewmodel.FinanceWorkspaceState

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun FinanceAccountsAndExpensesTab(
    state: FinanceWorkspaceState,
    isBusy: Boolean,
    actions: FinanceUiActions
) {
    var showAccountDialog by remember { mutableStateOf(false) }
    var accCode by remember { mutableStateOf("") }
    var accName by remember { mutableStateOf("") }
    var accType by remember { mutableStateOf(FinancialAccountType.CASH) }
    var accOpening by remember { mutableStateOf("0") }

    var showMethodDialog by remember { mutableStateOf(false) }
    var methodCode by remember { mutableStateOf("") }
    var methodName by remember { mutableStateOf("") }
    var methodType by remember { mutableStateOf(PaymentMethodType.TRANSFER) }

    var showCategoryDialog by remember { mutableStateOf(false) }
    var catCode by remember { mutableStateOf("") }
    var catName by remember { mutableStateOf("") }

    var showExpenseDialog by remember { mutableStateOf(false) }
    var expCategoryId by remember { mutableStateOf<String?>(null) }
    var expDesc by remember { mutableStateOf("") }
    var expAmount by remember { mutableStateOf("") }

    var payExpenseId by remember { mutableStateOf<String?>(null) }
    var payAccountId by remember { mutableStateOf<String?>(null) }
    var payMethodId by remember { mutableStateOf<String?>(null) }
    var payAmount by remember { mutableStateOf("") }

    if (showAccountDialog) {
        BackHandler { showAccountDialog = false }
        AlertDialog(
            onDismissRequest = { showAccountDialog = false },
            title = { Text("Tambah Akun Keuangan") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(accCode, { accCode = it }, label = { Text("Kode Akun") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                    OutlinedTextField(accName, { accName = it }, label = { Text("Nama Akun") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        FinancialAccountType.entries.forEach { t ->
                            FilterChip(selected = accType == t, onClick = { accType = t }, label = { Text(t.name) }, modifier = Modifier.heightIn(min = 48.dp))
                        }
                    }
                    OutlinedTextField(accOpening, { accOpening = it }, label = { Text("Saldo Awal (Rp)") }, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number), singleLine = true, modifier = Modifier.fillMaxWidth())
                }
            },
            dismissButton = { TextButton({ showAccountDialog = false }, modifier = Modifier.heightIn(min = 48.dp).minimumInteractiveComponentSize()) { Text("Batal") } },
            confirmButton = {
                Button(
                    onClick = {
                        actions.onSaveFinancialAccount(
                            SaveFinancialAccountInput(
                                accountCode = accCode,
                                accountName = accName,
                                accountType = accType,
                                openingBalance = accOpening.toLongOrNull() ?: 0L
                            )
                        )
                        showAccountDialog = false
                    },
                    enabled = !isBusy && accCode.isNotBlank() && accName.isNotBlank(),
                    modifier = Modifier.heightIn(min = 48.dp).minimumInteractiveComponentSize()
                ) { Text("Simpan") }
            }
        )
    }

    if (showMethodDialog) {
        BackHandler { showMethodDialog = false }
        AlertDialog(
            onDismissRequest = { showMethodDialog = false },
            title = { Text("Tambah Metode Pembayaran") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(methodCode, { methodCode = it }, label = { Text("Kode Metode") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                    OutlinedTextField(methodName, { methodName = it }, label = { Text("Nama Metode") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        PaymentMethodType.entries.forEach { t ->
                            FilterChip(selected = methodType == t, onClick = { methodType = t }, label = { Text(t.name) }, modifier = Modifier.heightIn(min = 48.dp))
                        }
                    }
                }
            },
            dismissButton = { TextButton({ showMethodDialog = false }, modifier = Modifier.heightIn(min = 48.dp).minimumInteractiveComponentSize()) { Text("Batal") } },
            confirmButton = {
                Button(
                    onClick = {
                        actions.onSavePaymentMethod(
                            SavePaymentMethodInput(
                                methodCode = methodCode,
                                methodName = methodName,
                                methodType = methodType,
                                requiresManualConfirmation = methodType != PaymentMethodType.CASH
                            )
                        )
                        showMethodDialog = false
                    },
                    enabled = !isBusy && methodCode.isNotBlank() && methodName.isNotBlank(),
                    modifier = Modifier.heightIn(min = 48.dp).minimumInteractiveComponentSize()
                ) { Text("Simpan") }
            }
        )
    }

    if (showCategoryDialog) {
        BackHandler { showCategoryDialog = false }
        AlertDialog(
            onDismissRequest = { showCategoryDialog = false },
            title = { Text("Tambah Kategori Biaya") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(catCode, { catCode = it }, label = { Text("Kode Kategori") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                    OutlinedTextField(catName, { catName = it }, label = { Text("Nama Kategori") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                }
            },
            dismissButton = { TextButton({ showCategoryDialog = false }, modifier = Modifier.heightIn(min = 48.dp).minimumInteractiveComponentSize()) { Text("Batal") } },
            confirmButton = {
                Button(
                    onClick = {
                        actions.onSaveExpenseCategory(SaveExpenseCategoryInput(categoryCode = catCode, categoryName = catName))
                        showCategoryDialog = false
                    },
                    enabled = !isBusy && catCode.isNotBlank() && catName.isNotBlank(),
                    modifier = Modifier.heightIn(min = 48.dp).minimumInteractiveComponentSize()
                ) { Text("Simpan") }
            }
        )
    }

    if (showExpenseDialog) {
        BackHandler { showExpenseDialog = false }
        AlertDialog(
            onDismissRequest = { showExpenseDialog = false },
            title = { Text("Catat Pengeluaran Baru") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        state.expenseCategories.forEach { cat ->
                            FilterChip(
                                selected = expCategoryId == cat.id,
                                onClick = { expCategoryId = cat.id },
                                label = { Text(cat.categoryName) },
                                modifier = Modifier.heightIn(min = 48.dp)
                            )
                        }
                    }
                    OutlinedTextField(expDesc, { expDesc = it }, label = { Text("Deskripsi") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                    OutlinedTextField(expAmount, { expAmount = it }, label = { Text("Total Nominal (Rp)") }, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number), singleLine = true, modifier = Modifier.fillMaxWidth())
                }
            },
            dismissButton = { TextButton({ showExpenseDialog = false }, modifier = Modifier.heightIn(min = 48.dp).minimumInteractiveComponentSize()) { Text("Batal") } },
            confirmButton = {
                Button(
                    onClick = {
                        val cid = expCategoryId ?: return@Button
                        val amt = expAmount.toLongOrNull() ?: return@Button
                        actions.onCreateExpense(CreateExpenseInput(categoryId = cid, description = expDesc, totalAmount = amt))
                        showExpenseDialog = false
                    },
                    enabled = !isBusy && expCategoryId != null && (expAmount.toLongOrNull() ?: 0L) > 0L && expDesc.isNotBlank(),
                    modifier = Modifier.heightIn(min = 48.dp).minimumInteractiveComponentSize()
                ) { Text("Simpan") }
            }
        )
    }

    payExpenseId?.let { expId ->
        BackHandler { payExpenseId = null }
        AlertDialog(
            onDismissRequest = { payExpenseId = null },
            title = { Text("Bayar Pengeluaran") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("Akun Sumber", style = MaterialTheme.typography.labelMedium)
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        state.financialAccounts.filter { it.account.status == FinancialAccountStatus.ACTIVE }.forEach { ab ->
                            FilterChip(selected = payAccountId == ab.account.id, onClick = { payAccountId = ab.account.id }, label = { Text(ab.account.accountName) }, modifier = Modifier.heightIn(min = 48.dp))
                        }
                    }
                    Text("Metode", style = MaterialTheme.typography.labelMedium)
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        state.paymentMethods.filter { it.status == PaymentMethodStatus.ACTIVE }.forEach { m ->
                            FilterChip(selected = payMethodId == m.id, onClick = { payMethodId = m.id }, label = { Text(m.methodName) }, modifier = Modifier.heightIn(min = 48.dp))
                        }
                    }
                    OutlinedTextField(payAmount, { payAmount = it }, label = { Text("Nominal Dibayar (Rp)") }, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number), singleLine = true, modifier = Modifier.fillMaxWidth())
                }
            },
            dismissButton = { TextButton({ payExpenseId = null }, modifier = Modifier.heightIn(min = 48.dp).minimumInteractiveComponentSize()) { Text("Batal") } },
            confirmButton = {
                Button(
                    onClick = {
                        val aid = payAccountId ?: return@Button
                        val mid = payMethodId ?: return@Button
                        val amt = payAmount.toLongOrNull() ?: return@Button
                        actions.onPayExpense(PayExpenseInput(expenseId = expId, financialAccountId = aid, paymentMethodId = mid, paidAmount = amt))
                        payExpenseId = null
                    },
                    enabled = !isBusy && payAccountId != null && payMethodId != null && (payAmount.toLongOrNull() ?: 0L) > 0L,
                    modifier = Modifier.heightIn(min = 48.dp).minimumInteractiveComponentSize()
                ) { Text("Bayar") }
            }
        )
    }

    Column(
        modifier = Modifier.fillMaxWidth().testTag("finance_tab_accounts"),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        FinanceSectionCard(title = "Akun Keuangan (${state.financialAccounts.size})") {
            OutlinedButton(
                onClick = { accCode = ""; accName = ""; accOpening = "0"; showAccountDialog = true },
                enabled = !isBusy,
                modifier = Modifier.heightIn(min = 48.dp).minimumInteractiveComponentSize()
            ) { Text("Tambah Akun") }
            state.financialAccounts.forEach { ab ->
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text("${ab.account.accountName} (${ab.account.accountCode})", style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Medium)
                        Text(ab.account.accountType.name, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    Text(M2Formatting.formatRupiah(ab.currentBalance), style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.primary)
                }
                HorizontalDivider(color = LaundryTheme.colors.divider)
            }
        }

        FinanceSectionCard(title = "Metode Pembayaran (${state.paymentMethods.size})") {
            OutlinedButton(
                onClick = { methodCode = ""; methodName = ""; showMethodDialog = true },
                enabled = !isBusy,
                modifier = Modifier.heightIn(min = 48.dp).minimumInteractiveComponentSize()
            ) { Text("Tambah Metode") }
            state.paymentMethods.forEach { m ->
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text("${m.methodName} (${m.methodCode})", style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Medium)
                        Text(m.methodType.name, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    StatusIndicator(label = m.status.name, tone = if (m.status == PaymentMethodStatus.ACTIVE) StatusTone.SUCCESS else StatusTone.NEUTRAL)
                }
                HorizontalDivider(color = LaundryTheme.colors.divider)
            }
        }

        FinanceSectionCard(title = "Pengeluaran Operasional (${state.expenses.size})") {
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedButton(
                    onClick = { catCode = ""; catName = ""; showCategoryDialog = true },
                    enabled = !isBusy,
                    modifier = Modifier.heightIn(min = 48.dp).minimumInteractiveComponentSize()
                ) { Text("Tambah Kategori") }
                Button(
                    onClick = {
                        expCategoryId = state.expenseCategories.firstOrNull()?.id
                        expDesc = ""; expAmount = ""; showExpenseDialog = true
                    },
                    enabled = !isBusy && state.expenseCategories.isNotEmpty(),
                    modifier = Modifier.heightIn(min = 48.dp).minimumInteractiveComponentSize()
                ) { Text("Catat Biaya") }
            }
            if (state.expenses.isEmpty()) {
                FinanceEmptyNote("Belum ada pengeluaran tercatat.")
            } else {
                state.expenses.forEach { exp ->
                    val remaining = (exp.totalAmount - exp.paidAmount).coerceAtLeast(0L)
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text("${exp.expenseNumber} • ${exp.description}", style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Medium)
                            Text("${exp.categoryName} • ${M2Formatting.formatRupiah(exp.paidAmount)} / ${M2Formatting.formatRupiah(exp.totalAmount)}", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            StatusIndicator(
                                label = exp.paymentStatus.name,
                                tone = when (exp.paymentStatus) {
                                    ExpensePaymentStatus.PAID -> StatusTone.SUCCESS
                                    ExpensePaymentStatus.PARTIAL -> StatusTone.WARNING
                                    ExpensePaymentStatus.UNPAID -> StatusTone.ERROR
                                }
                            )
                        }
                        if (remaining > 0L) {
                            OutlinedButton(
                                onClick = {
                                    payAccountId = state.financialAccounts.firstOrNull { it.account.status == FinancialAccountStatus.ACTIVE }?.account?.id
                                    payMethodId = state.paymentMethods.firstOrNull { it.status == PaymentMethodStatus.ACTIVE }?.id
                                    payAmount = remaining.toString()
                                    payExpenseId = exp.id
                                },
                                enabled = !isBusy,
                                modifier = Modifier.heightIn(min = 48.dp).minimumInteractiveComponentSize()
                            ) { Text("Bayar") }
                        }
                    }
                    HorizontalDivider(color = LaundryTheme.colors.divider)
                }
            }
        }
    }
}
