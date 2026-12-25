package com.nizamkhadijah.laundrymanagement.ui.screens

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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.ContentCopy
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.nizamkhadijah.laundrymanagement.R
import com.nizamkhadijah.laundrymanagement.domain.model.CommunicationLogStatus
import com.nizamkhadijah.laundrymanagement.domain.model.MessageCategory
import com.nizamkhadijah.laundrymanagement.domain.model.MessageTemplate
import com.nizamkhadijah.laundrymanagement.domain.model.MessageTemplateStatus
import com.nizamkhadijah.laundrymanagement.domain.model.MessageTemplateVariables
import com.nizamkhadijah.laundrymanagement.domain.model.ReminderInstanceItem
import com.nizamkhadijah.laundrymanagement.domain.model.ReminderRuleCompatibility
import com.nizamkhadijah.laundrymanagement.domain.model.ReminderTargetType
import com.nizamkhadijah.laundrymanagement.domain.model.ReminderTriggerType
import com.nizamkhadijah.laundrymanagement.ui.components.StatusIndicator
import com.nizamkhadijah.laundrymanagement.ui.components.StatusTone
import com.nizamkhadijah.laundrymanagement.ui.theme.LaundryTheme
import com.nizamkhadijah.laundrymanagement.ui.viewmodel.MessageTemplateFormState
import com.nizamkhadijah.laundrymanagement.ui.viewmodel.ReminderRuleFormState
import com.nizamkhadijah.laundrymanagement.ui.viewmodel.WhatsAppComposerState
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun ReminderDetailDialog(
    item: ReminderInstanceItem,
    canOpenFinance: Boolean,
    onClose: () -> Unit,
    onComplete: () -> Unit,
    onDismissReminder: () -> Unit,
    onSendWhatsApp: () -> Unit,
    onOpenOrderSource: () -> Unit,
    onOpenFinanceSource: () -> Unit
) {
    AlertDialog(
        onDismissRequest = onClose,
        title = { Text(text = item.title, style = MaterialTheme.typography.titleLarge) },
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Text(
                    text = item.subtitle,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                StatusIndicator(
                    label = item.instance.status.name,
                    tone = if (item.instance.status.isTerminal) StatusTone.NEUTRAL else StatusTone.WARNING
                )
                item.amountText?.let {
                    Text(text = "Nominal: $it", style = MaterialTheme.typography.bodyMedium)
                }
                Text(
                    text = "Jadwal: ${formatM603Date(item.instance.scheduledAt)} • Pengulangan ke-${item.instance.repeatNumber + 1}",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                if (item.deliveryAttempts.isNotEmpty()) {
                    HorizontalDivider()
                    Text(
                        text = "Riwayat Percobaan (${item.deliveryAttempts.size})",
                        style = MaterialTheme.typography.titleSmall
                    )
                    item.deliveryAttempts.take(5).forEach { attempt ->
                        Text(
                            text = "${attempt.deliveryChannel.name} • ${attempt.attemptStatus.name} • ${formatM603Date(attempt.attemptedAt)}",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    OutlinedButton(
                        onClick = onSendWhatsApp,
                        modifier = Modifier
                            .heightIn(min = 48.dp)
                            .minimumInteractiveComponentSize()
                            .testTag("reminder_detail_whatsapp_button")
                    ) {
                        Text(stringResource(R.string.reminder_action_send_wa))
                    }
                    if (item.orderId != null) {
                        OutlinedButton(
                            onClick = onOpenOrderSource,
                            modifier = Modifier
                                .heightIn(min = 48.dp)
                                .minimumInteractiveComponentSize()
                        ) {
                            Text(stringResource(R.string.reminder_action_open_source))
                        }
                    } else if (item.paymentId != null && canOpenFinance) {
                        OutlinedButton(
                            onClick = onOpenFinanceSource,
                            modifier = Modifier
                                .heightIn(min = 48.dp)
                                .minimumInteractiveComponentSize()
                        ) {
                            Text("Buka Keuangan")
                        }
                    }
                }
            }
        },
        confirmButton = {
            if (!item.instance.status.isTerminal) {
                Button(
                    onClick = onComplete,
                    modifier = Modifier
                        .heightIn(min = 48.dp)
                        .testTag("reminder_detail_complete_button")
                ) {
                    Text(stringResource(R.string.reminder_action_complete))
                }
            } else {
                TextButton(onClick = onClose, modifier = Modifier.heightIn(min = 48.dp)) {
                    Text(stringResource(R.string.dialog_close))
                }
            }
        },
        dismissButton = {
            if (!item.instance.status.isTerminal) {
                TextButton(
                    onClick = onDismissReminder,
                    modifier = Modifier
                        .heightIn(min = 48.dp)
                        .testTag("reminder_detail_dismiss_button")
                ) {
                    Text(stringResource(R.string.reminder_action_dismiss))
                }
            }
        }
    )
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun ReminderRuleFormDialog(
    form: ReminderRuleFormState,
    onUpdate: ((ReminderRuleFormState) -> ReminderRuleFormState) -> Unit,
    onSave: () -> Unit,
    onDismiss: () -> Unit
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Text(if (form.editingRuleId == null) "Tambah Aturan Pengingat" else "Ubah Aturan Pengingat")
        },
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                if (form.editingRuleId == null) {
                    OutlinedTextField(
                        value = form.ruleCode,
                        onValueChange = { v -> onUpdate { it.copy(ruleCode = v) } },
                        label = { Text("Kode Aturan *") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth().testTag("rule_code_input")
                    )
                }
                OutlinedTextField(
                    value = form.ruleName,
                    onValueChange = { v -> onUpdate { it.copy(ruleName = v) } },
                    label = { Text("Nama Aturan *") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth().testTag("rule_name_input")
                )
                if (form.editingRuleId == null) {
                    Text("Target", style = MaterialTheme.typography.labelLarge)
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        ReminderTargetType.entries.forEach { target ->
                            FilterChip(
                                selected = form.targetType == target,
                                onClick = { onUpdate { it.copy(targetType = target) } },
                                label = { Text(target.name) },
                                modifier = Modifier.minimumInteractiveComponentSize()
                            )
                        }
                    }
                }
                Text("Jenis Pemicu", style = MaterialTheme.typography.labelLarge)
                val supportedTriggers = ReminderRuleCompatibility.supportedTriggers(form.targetType)
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    supportedTriggers.forEach { trigger ->
                        FilterChip(
                            selected = form.triggerType == trigger,
                            onClick = { onUpdate { it.copy(triggerType = trigger) } },
                            label = { Text(trigger.name) },
                            modifier = Modifier
                                .minimumInteractiveComponentSize()
                                .testTag("rule_trigger_${trigger.name.lowercase(Locale.ROOT)}")
                        )
                    }
                }
                val triggerBasisNote = when (form.targetType) {
                    ReminderTargetType.PAYMENT ->
                        "Pembayaran tidak memiliki tanggal jatuh tempo; pemicu dihitung dari waktu pembayaran diterima saat status masih PENDING."
                    ReminderTargetType.PICKUP ->
                        "Pengambilan hanya dievaluasi berdasarkan status siap diambil dan waktu selesai aktual."
                    ReminderTargetType.DELIVERY ->
                        "Pengantaran dievaluasi berdasarkan target waktu (dueAt) tindak lanjut pengiriman."
                    else -> null
                }
                triggerBasisNote?.let { note ->
                    Text(
                        text = note,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                OutlinedTextField(
                    value = form.delayMinutesText,
                    onValueChange = { v -> onUpdate { it.copy(delayMinutesText = v.filter(Char::isDigit)) } },
                    label = { Text("Jeda Waktu (Menit)") },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(
                        value = form.repeatIntervalMinutesText,
                        onValueChange = { v -> onUpdate { it.copy(repeatIntervalMinutesText = v.filter(Char::isDigit)) } },
                        label = { Text("Ulang (Menit)") },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        singleLine = true,
                        modifier = Modifier.weight(1f)
                    )
                    OutlinedTextField(
                        value = form.maximumRepeatsText,
                        onValueChange = { v -> onUpdate { it.copy(maximumRepeatsText = v.filter(Char::isDigit)) } },
                        label = { Text("Maks. Ulang") },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        singleLine = true,
                        modifier = Modifier.weight(1f)
                    )
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text("Aktifkan aturan ini", style = MaterialTheme.typography.bodyMedium)
                    Switch(
                        checked = form.isEnabled,
                        onCheckedChange = { checked -> onUpdate { it.copy(isEnabled = checked) } }
                    )
                }
                form.errorMessage?.let { err ->
                    Text(err, color = LaundryTheme.colors.error, style = MaterialTheme.typography.bodySmall)
                }
            }
        },
        confirmButton = {
            Button(
                onClick = onSave,
                enabled = !form.isSaving,
                modifier = Modifier.heightIn(min = 48.dp).testTag("rule_save_button")
            ) {
                Text(if (form.isSaving) "Menyimpan…" else "Simpan")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss, modifier = Modifier.heightIn(min = 48.dp)) {
                Text("Batal")
            }
        }
    )
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun MessageTemplateFormDialog(
    form: MessageTemplateFormState,
    onUpdate: ((MessageTemplateFormState) -> MessageTemplateFormState) -> Unit,
    onSave: () -> Unit,
    onDismiss: () -> Unit
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Text(if (form.editingTemplateId == null) "Tambah Template WhatsApp" else "Ubah Template WhatsApp")
        },
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                if (form.editingTemplateId == null) {
                    OutlinedTextField(
                        value = form.templateCode,
                        onValueChange = { v -> onUpdate { it.copy(templateCode = v) } },
                        label = { Text("Kode Template *") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth().testTag("template_code_input")
                    )
                }
                OutlinedTextField(
                    value = form.templateName,
                    onValueChange = { v -> onUpdate { it.copy(templateName = v) } },
                    label = { Text("Nama Template *") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth().testTag("template_name_input")
                )
                Text("Kategori Pesan", style = MaterialTheme.typography.labelLarge)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    MessageCategory.entries.forEach { cat ->
                        FilterChip(
                            selected = form.category == cat,
                            onClick = { onUpdate { it.copy(category = cat) } },
                            label = { Text(cat.name) },
                            modifier = Modifier.minimumInteractiveComponentSize()
                        )
                    }
                }
                if (form.category == MessageCategory.PROMOTIONAL) {
                    Text(
                        text = stringResource(R.string.wa_composer_promotional_blocked),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                OutlinedTextField(
                    value = form.messageContent,
                    onValueChange = { v -> onUpdate { it.copy(messageContent = v) } },
                    label = { Text("Isi Template Pesan *") },
                    minLines = 4,
                    maxLines = 8,
                    modifier = Modifier.fillMaxWidth().testTag("template_content_input")
                )
                Text("Sisipkan variabel:", style = MaterialTheme.typography.labelMedium)
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    MessageTemplateVariables.allowedKeys.forEach { key ->
                        AssistChip(
                            onClick = {
                                onUpdate { it.copy(messageContent = "${it.messageContent}{$key}") }
                            },
                            label = { Text("{$key}", style = MaterialTheme.typography.labelSmall) },
                            modifier = Modifier.minimumInteractiveComponentSize()
                        )
                    }
                }
                if (form.editingTemplateId != null) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text("Template aktif", style = MaterialTheme.typography.bodyMedium)
                        Switch(
                            checked = form.status == MessageTemplateStatus.ACTIVE,
                            onCheckedChange = { checked ->
                                onUpdate {
                                    it.copy(status = if (checked) MessageTemplateStatus.ACTIVE else MessageTemplateStatus.INACTIVE)
                                }
                            }
                        )
                    }
                }
                form.errorMessage?.let { err ->
                    Text(err, color = LaundryTheme.colors.error, style = MaterialTheme.typography.bodySmall)
                }
            }
        },
        confirmButton = {
            Button(
                onClick = onSave,
                enabled = !form.isSaving,
                modifier = Modifier.heightIn(min = 48.dp).testTag("template_save_button")
            ) {
                Text(if (form.isSaving) "Menyimpan…" else "Simpan")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss, modifier = Modifier.heightIn(min = 48.dp)) {
                Text("Batal")
            }
        }
    )
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun WhatsAppComposerDialog(
    state: WhatsAppComposerState,
    templates: List<MessageTemplate>,
    onSelectTemplate: (MessageTemplate) -> Unit,
    onPhoneChange: (String) -> Unit,
    onMessageChange: (String) -> Unit,
    onOpenWhatsApp: () -> Unit,
    onCopyMessage: () -> Unit,
    onConfirmSent: () -> Unit,
    onCancelCommunication: () -> Unit,
    onClose: () -> Unit
) {
    val activeLog = state.activeLog
    val isOpened = activeLog?.status == CommunicationLogStatus.OPENED

    AlertDialog(
        onDismissRequest = onClose,
        title = { Text(stringResource(R.string.wa_composer_title)) },
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Surface(
                    color = MaterialTheme.colorScheme.surfaceVariant,
                    shape = LaundryTheme.shapes.button
                ) {
                    Text(
                        text = stringResource(R.string.wa_composer_manual_notice),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(10.dp)
                    )
                }
                if (activeLog != null) {
                    StatusIndicator(
                        label = "Status log: ${activeLog.status.name}",
                        tone = if (isOpened) StatusTone.INFO else StatusTone.WARNING
                    )
                }
                OutlinedTextField(
                    value = state.customerPhone,
                    onValueChange = onPhoneChange,
                    label = { Text("Nomor WhatsApp Pelanggan *") },
                    supportingText = state.phoneValidationError?.let { { Text(it) } },
                    isError = state.phoneValidationError != null,
                    enabled = !isOpened,
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Phone),
                    modifier = Modifier.fillMaxWidth().testTag("wa_phone_input")
                )
                if (activeLog == null && templates.isNotEmpty()) {
                    Text("Pilih Template", style = MaterialTheme.typography.labelLarge)
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        templates.filter { it.status == MessageTemplateStatus.ACTIVE }.forEach { tpl ->
                            FilterChip(
                                selected = state.selectedTemplateId == tpl.id,
                                onClick = { onSelectTemplate(tpl) },
                                label = { Text(tpl.templateName, style = MaterialTheme.typography.labelSmall) },
                                modifier = Modifier.minimumInteractiveComponentSize()
                            )
                        }
                    }
                }
                OutlinedTextField(
                    value = activeLog?.messageSnapshot ?: state.messageText,
                    onValueChange = onMessageChange,
                    label = { Text("Isi Pesan (dapat diedit sebelum dibuka)") },
                    readOnly = activeLog != null,
                    minLines = 4,
                    maxLines = 8,
                    modifier = Modifier.fillMaxWidth().testTag("wa_message_input")
                )
                state.infoMessage?.let {
                    Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.primary)
                }
                state.errorMessage?.let {
                    Text(it, style = MaterialTheme.typography.bodySmall, color = LaundryTheme.colors.error)
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedButton(
                        onClick = onCopyMessage,
                        modifier = Modifier
                            .heightIn(min = 48.dp)
                            .minimumInteractiveComponentSize()
                            .testTag("wa_copy_button")
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.ContentCopy,
                            contentDescription = stringResource(R.string.wa_composer_copy),
                            modifier = Modifier.size(16.dp)
                        )
                        Spacer(modifier = Modifier.size(6.dp))
                        Text(stringResource(R.string.wa_composer_copy))
                    }
                    if (!isOpened) {
                        Button(
                            onClick = onOpenWhatsApp,
                            enabled = !state.isSubmitting,
                            modifier = Modifier
                                .heightIn(min = 48.dp)
                                .testTag("wa_open_intent_button")
                        ) {
                            Text(stringResource(R.string.wa_composer_open_wa))
                        }
                    }
                }
            }
        },
        confirmButton = {
            if (isOpened) {
                Button(
                    onClick = onConfirmSent,
                    modifier = Modifier
                        .heightIn(min = 48.dp)
                        .testTag("wa_confirm_sent_button")
                ) {
                    Text(stringResource(R.string.wa_composer_confirm_sent))
                }
            } else {
                TextButton(onClick = onClose, modifier = Modifier.heightIn(min = 48.dp)) {
                    Text(stringResource(R.string.dialog_close))
                }
            }
        },
        dismissButton = {
            TextButton(
                onClick = onCancelCommunication,
                modifier = Modifier
                    .heightIn(min = 48.dp)
                    .testTag("wa_cancel_send_button")
            ) {
                Text(stringResource(R.string.wa_composer_cancel_send))
            }
        }
    )
}

internal fun formatM603Date(epochMillis: Long): String {
    val formatter = SimpleDateFormat("dd MMM yyyy, HH:mm", Locale.forLanguageTag("id-ID"))
    return formatter.format(Date(epochMillis))
}
