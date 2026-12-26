package com.nizamkhadijah.laundrymanagement.ui.screens.finance

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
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
import com.nizamkhadijah.laundrymanagement.domain.model.ReceiptDocumentType
import com.nizamkhadijah.laundrymanagement.domain.model.ReceiptPaperWidth
import com.nizamkhadijah.laundrymanagement.domain.model.ReceiptTemplateConfig
import com.nizamkhadijah.laundrymanagement.domain.model.ReceiptTemplateDefaults
import com.nizamkhadijah.laundrymanagement.domain.model.ReceiptTemplateStatus
import com.nizamkhadijah.laundrymanagement.domain.model.ReceiptTemplateWithCurrentVersion
import com.nizamkhadijah.laundrymanagement.ui.components.StatusIndicator
import com.nizamkhadijah.laundrymanagement.ui.components.StatusTone
import com.nizamkhadijah.laundrymanagement.ui.theme.LaundryTheme
import com.nizamkhadijah.laundrymanagement.ui.viewmodel.FinanceUiActions
import com.nizamkhadijah.laundrymanagement.ui.viewmodel.FinanceWorkspaceState

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun FinanceReceiptTemplatesTab(
    state: FinanceWorkspaceState,
    isBusy: Boolean,
    actions: FinanceUiActions
) {
    var editingTemplate by remember { mutableStateOf<ReceiptTemplateWithCurrentVersion?>(null) }
    var isCreating by remember { mutableStateOf(false) }
    var draftName by remember { mutableStateOf("") }
    var draftType by remember { mutableStateOf(ReceiptDocumentType.ORDER_RECEIPT) }
    var draftConfig by remember { mutableStateOf(ReceiptTemplateDefaults.DEFAULT_ORDER_CONFIG) }

    if (isCreating || editingTemplate != null) {
        val currentEdit = editingTemplate
        BackHandler {
            isCreating = false
            editingTemplate = null
        }
        AlertDialog(
            onDismissRequest = {
                isCreating = false
                editingTemplate = null
            },
            title = { Text(if (currentEdit == null) "Buat Template Nota Baru" else "Terbitkan Versi Baru: ${currentEdit.template.templateName}") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    if (currentEdit == null) {
                        OutlinedTextField(draftName, { draftName = it }, label = { Text("Nama Template") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                        FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            ReceiptDocumentType.entries.forEach { t ->
                                FilterChip(selected = draftType == t, onClick = { draftType = t }, label = { Text(t.name) }, modifier = Modifier.heightIn(min = 48.dp))
                            }
                        }
                    }
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        ReceiptPaperWidth.entries.forEach { w ->
                            FilterChip(
                                selected = draftConfig.paperWidth == w,
                                onClick = { draftConfig = draftConfig.copy(paperWidth = w) },
                                label = { Text("${w.widthMm} mm") },
                                modifier = Modifier.heightIn(min = 48.dp)
                            )
                        }
                    }
                    OutlinedTextField(
                        value = draftConfig.headerText.orEmpty(),
                        onValueChange = { draftConfig = draftConfig.copy(headerText = it) },
                        label = { Text("Teks Header") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    OutlinedTextField(
                        value = draftConfig.footerText,
                        onValueChange = { draftConfig = draftConfig.copy(footerText = it) },
                        label = { Text("Teks Footer") },
                        minLines = 2,
                        modifier = Modifier.fillMaxWidth()
                    )
                    TemplateFlagRow("Tampilkan Alamat Usaha", draftConfig.showBusinessAddress) { draftConfig = draftConfig.copy(showBusinessAddress = it) }
                    TemplateFlagRow("Tampilkan Telepon Usaha", draftConfig.showBusinessPhone) { draftConfig = draftConfig.copy(showBusinessPhone = it) }
                    TemplateFlagRow("Tampilkan Nama Kasir", draftConfig.showCashierName) { draftConfig = draftConfig.copy(showCashierName = it) }
                    TemplateFlagRow("Tampilkan Metode Bayar", draftConfig.showPaymentMethod) { draftConfig = draftConfig.copy(showPaymentMethod = it) }
                }
            },
            dismissButton = {
                TextButton({ isCreating = false; editingTemplate = null }, modifier = Modifier.heightIn(min = 48.dp).minimumInteractiveComponentSize()) { Text("Batal") }
            },
            confirmButton = {
                Button(
                    onClick = {
                        if (currentEdit == null) {
                            actions.onCreateReceiptTemplate(draftName.trim(), draftType, draftConfig, false)
                        } else {
                            actions.onPublishReceiptTemplateVersion(currentEdit.template.id, draftConfig)
                        }
                        isCreating = false
                        editingTemplate = null
                    },
                    enabled = !isBusy && (currentEdit != null || draftName.trim().isNotEmpty()),
                    modifier = Modifier.heightIn(min = 48.dp).minimumInteractiveComponentSize()
                ) { Text("Simpan") }
            }
        )
    }

    Column(
        modifier = Modifier.fillMaxWidth().testTag("finance_tab_receipt_templates"),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        FinanceSectionCard(title = "Template Nota & Bukti Pembayaran (${state.receiptTemplates.size})") {
            Button(
                onClick = {
                    draftName = ""
                    draftType = ReceiptDocumentType.ORDER_RECEIPT
                    draftConfig = ReceiptTemplateDefaults.DEFAULT_ORDER_CONFIG
                    isCreating = true
                },
                enabled = !isBusy,
                modifier = Modifier.heightIn(min = 48.dp).minimumInteractiveComponentSize()
            ) { Text("Tambah Template Nota") }

            if (state.receiptTemplates.isEmpty()) {
                FinanceEmptyNote("Belum ada template nota ditemukan.")
            } else {
                state.receiptTemplates.forEach { item ->
                    val tpl = item.template
                    val ver = item.currentVersion
                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(tpl.templateName, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
                                Text(
                                    "${tpl.documentType.name} • v${ver.versionNumber} • ${ver.parsedConfig.paperWidth.widthMm}mm",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                                if (tpl.isDefault) StatusIndicator(label = "DEFAULT", tone = StatusTone.INFO)
                                StatusIndicator(
                                    label = tpl.status.name,
                                    tone = if (tpl.status == ReceiptTemplateStatus.ACTIVE) StatusTone.SUCCESS else StatusTone.NEUTRAL
                                )
                            }
                        }
                        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            OutlinedButton(
                                onClick = {
                                    draftConfig = ver.parsedConfig
                                    editingTemplate = item
                                },
                                enabled = !isBusy,
                                modifier = Modifier.heightIn(min = 48.dp).minimumInteractiveComponentSize()
                            ) { Text("Versi Baru") }
                            if (!tpl.isDefault && tpl.status == ReceiptTemplateStatus.ACTIVE) {
                                OutlinedButton(
                                    onClick = { actions.onSetDefaultReceiptTemplate(tpl.id) },
                                    enabled = !isBusy,
                                    modifier = Modifier.heightIn(min = 48.dp).minimumInteractiveComponentSize()
                                ) { Text("Jadikan Default") }
                            }
                            OutlinedButton(
                                onClick = {
                                    val next = if (tpl.status == ReceiptTemplateStatus.ACTIVE) {
                                        ReceiptTemplateStatus.INACTIVE
                                    } else {
                                        ReceiptTemplateStatus.ACTIVE
                                    }
                                    actions.onSetReceiptTemplateStatus(tpl.id, next)
                                },
                                enabled = !isBusy,
                                modifier = Modifier.heightIn(min = 48.dp).minimumInteractiveComponentSize()
                            ) { Text(if (tpl.status == ReceiptTemplateStatus.ACTIVE) "Nonaktifkan" else "Aktifkan") }
                        }
                        HorizontalDivider(color = LaundryTheme.colors.divider)
                    }
                }
            }
        }
    }
}

@Composable
private fun TemplateFlagRow(label: String, checked: Boolean, onToggle: (Boolean) -> Unit) {
    Row(
        modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(label, style = MaterialTheme.typography.bodySmall, modifier = Modifier.weight(1f))
        Switch(checked = checked, onCheckedChange = onToggle)
    }
}
