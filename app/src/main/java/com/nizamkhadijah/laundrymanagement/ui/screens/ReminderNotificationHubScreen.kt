package com.nizamkhadijah.laundrymanagement.ui.screens

import android.Manifest
import android.os.Build
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.Chat
import androidx.compose.material.icons.outlined.DoneAll
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material.icons.outlined.NotificationsActive
import androidx.compose.material.icons.outlined.NotificationsOff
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
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.PrimaryTabRow
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Tab
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.nizamkhadijah.laundrymanagement.R
import com.nizamkhadijah.laundrymanagement.domain.model.AppNotification
import com.nizamkhadijah.laundrymanagement.domain.model.CommunicationLogItem
import com.nizamkhadijah.laundrymanagement.domain.model.CommunicationLogStatus
import com.nizamkhadijah.laundrymanagement.domain.model.MessageCategory
import com.nizamkhadijah.laundrymanagement.domain.model.MessageTemplate
import com.nizamkhadijah.laundrymanagement.domain.model.MessageTemplateStatus
import com.nizamkhadijah.laundrymanagement.domain.model.NotificationDeliveryStatus
import com.nizamkhadijah.laundrymanagement.domain.model.NotificationPriority
import com.nizamkhadijah.laundrymanagement.domain.model.ReminderInstanceItem
import com.nizamkhadijah.laundrymanagement.domain.model.ReminderInstanceStatus
import com.nizamkhadijah.laundrymanagement.domain.model.ReminderRule
import com.nizamkhadijah.laundrymanagement.domain.model.ReminderTargetType
import com.nizamkhadijah.laundrymanagement.domain.model.User
import com.nizamkhadijah.laundrymanagement.domain.model.UserRole
import com.nizamkhadijah.laundrymanagement.domain.model.UserStatus
import com.nizamkhadijah.laundrymanagement.ui.components.EmptyStateCard
import com.nizamkhadijah.laundrymanagement.ui.components.SectionHeader
import com.nizamkhadijah.laundrymanagement.ui.components.StatusIndicator
import com.nizamkhadijah.laundrymanagement.ui.components.StatusTone
import com.nizamkhadijah.laundrymanagement.ui.theme.LaundryTheme
import com.nizamkhadijah.laundrymanagement.ui.viewmodel.MessageTemplateFormState
import com.nizamkhadijah.laundrymanagement.ui.viewmodel.ReminderHubTab
import com.nizamkhadijah.laundrymanagement.ui.viewmodel.ReminderNotificationUiState
import com.nizamkhadijah.laundrymanagement.ui.viewmodel.ReminderRuleFormState

data class ReminderUiActions(
    val onOpenHub: (ReminderHubTab) -> Unit = {},
    val onCloseHub: () -> Unit = {},
    val onSelectTab: (ReminderHubTab) -> Unit = {},
    val onRefreshAndEvaluate: () -> Unit = {},
    val onPermissionResult: () -> Unit = {},
    val onDismissFeedback: () -> Unit = {},
    val onSetReminderStatusFilter: (ReminderInstanceStatus?) -> Unit = {},
    val onSetReminderTargetFilter: (ReminderTargetType?) -> Unit = {},
    val onLoadMoreReminders: () -> Unit = {},
    val onSelectReminder: (ReminderInstanceItem?) -> Unit = {},
    val onCompleteReminder: (String) -> Unit = {},
    val onDismissReminder: (String) -> Unit = {},
    val onOpenWhatsAppForReminder: (ReminderInstanceItem) -> Unit = {},
    val onToggleOnlyUnread: (Boolean) -> Unit = {},
    val onLoadMoreNotifications: () -> Unit = {},
    val onMarkNotificationRead: (String) -> Unit = {},
    val onMarkAllNotificationsRead: () -> Unit = {},
    val onOpenCreateRule: () -> Unit = {},
    val onOpenEditRule: (ReminderRule) -> Unit = {},
    val onUpdateRuleForm: ((ReminderRuleFormState) -> ReminderRuleFormState) -> Unit = {},
    val onSaveRuleForm: () -> Unit = {},
    val onCloseRuleForm: () -> Unit = {},
    val onToggleRuleEnabled: (ReminderRule, Boolean) -> Unit = { _, _ -> },
    val onOpenCreateTemplate: () -> Unit = {},
    val onOpenEditTemplate: (MessageTemplate) -> Unit = {},
    val onUpdateTemplateForm: ((MessageTemplateFormState) -> MessageTemplateFormState) -> Unit = {},
    val onSaveTemplateForm: () -> Unit = {},
    val onCloseTemplateForm: () -> Unit = {},
    val onToggleTemplateStatus: (MessageTemplate, Boolean) -> Unit = { _, _ -> },
    val onOpenWhatsAppForTemplate: (MessageTemplate) -> Unit = {},
    val onSelectComposerTemplate: (MessageTemplate) -> Unit = {},
    val onUpdateComposerPhone: (String) -> Unit = {},
    val onUpdateComposerMessage: (String) -> Unit = {},
    val onOpenWhatsAppIntent: () -> Unit = {},
    val onCopyComposerMessage: () -> Unit = {},
    val onConfirmWhatsAppSent: () -> Unit = {},
    val onCancelWhatsAppCommunication: () -> Unit = {},
    val onCloseWhatsAppComposer: () -> Unit = {},
    val onSetHistoryStatusFilter: (CommunicationLogStatus?) -> Unit = {},
    val onLoadMoreHistory: () -> Unit = {},
    val onNavigateToOrders: () -> Unit = {},
    val onNavigateToFinance: () -> Unit = {}
)

@OptIn(ExperimentalLayoutApi::class, ExperimentalMaterial3Api::class)
@Composable
fun ReminderNotificationHubScreen(
    activeUser: User?,
    canAccessFinance: Boolean,
    uiState: ReminderNotificationUiState,
    actions: ReminderUiActions,
    modifier: Modifier = Modifier
) {
    val isActiveOwner = activeUser?.role == UserRole.OWNER && activeUser.status == UserStatus.ACTIVE
    val permissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { _ ->
        actions.onPermissionResult()
    }

    BackHandler(enabled = true) { actions.onCloseHub() }

    uiState.selectedReminder?.let { item ->
        ReminderDetailDialog(
            item = item,
            canOpenFinance = canAccessFinance,
            onClose = { actions.onSelectReminder(null) },
            onComplete = { actions.onCompleteReminder(item.instance.id) },
            onDismissReminder = { actions.onDismissReminder(item.instance.id) },
            onSendWhatsApp = { actions.onOpenWhatsAppForReminder(item) },
            onOpenOrderSource = {
                actions.onSelectReminder(null)
                actions.onCloseHub()
                actions.onNavigateToOrders()
            },
            onOpenFinanceSource = {
                actions.onSelectReminder(null)
                actions.onCloseHub()
                actions.onNavigateToFinance()
            }
        )
    }

    uiState.ruleForm?.let { form ->
        ReminderRuleFormDialog(
            form = form,
            onUpdate = actions.onUpdateRuleForm,
            onSave = actions.onSaveRuleForm,
            onDismiss = actions.onCloseRuleForm
        )
    }

    uiState.templateForm?.let { form ->
        MessageTemplateFormDialog(
            form = form,
            onUpdate = actions.onUpdateTemplateForm,
            onSave = actions.onSaveTemplateForm,
            onDismiss = actions.onCloseTemplateForm
        )
    }

    uiState.whatsAppComposer?.let { composer ->
        WhatsAppComposerDialog(
            state = composer,
            templates = uiState.templates,
            onSelectTemplate = actions.onSelectComposerTemplate,
            onPhoneChange = actions.onUpdateComposerPhone,
            onMessageChange = actions.onUpdateComposerMessage,
            onOpenWhatsApp = actions.onOpenWhatsAppIntent,
            onCopyMessage = actions.onCopyComposerMessage,
            onConfirmSent = actions.onConfirmWhatsAppSent,
            onCancelCommunication = actions.onCancelWhatsAppCommunication,
            onClose = actions.onCloseWhatsAppComposer
        )
    }

    BoxWithConstraints(
        modifier = modifier.fillMaxSize(),
        contentAlignment = Alignment.TopCenter
    ) {
        val horizontalPadding = if (maxWidth >= 600.dp) 24.dp else 16.dp
        val tabs = ReminderHubTab.entries
        val selectedIndex = tabs.indexOf(uiState.activeTab).coerceAtLeast(0)

        Column(
            modifier = Modifier
                .fillMaxSize()
                .widthIn(max = 1040.dp)
        ) {
            // Header
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 8.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                IconButton(
                    onClick = actions.onCloseHub,
                    modifier = Modifier.testTag("reminder_hub_back_button")
                ) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Outlined.ArrowBack,
                        contentDescription = stringResource(R.string.reminder_hub_back_cd)
                    )
                }
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = stringResource(R.string.reminder_hub_title),
                        style = MaterialTheme.typography.titleLarge,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        text = stringResource(R.string.reminder_hub_subtitle),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                IconButton(
                    onClick = actions.onRefreshAndEvaluate,
                    enabled = !uiState.isEvaluating,
                    modifier = Modifier.testTag("reminder_hub_refresh_button")
                ) {
                    if (uiState.isEvaluating) {
                        CircularProgressIndicator(modifier = Modifier.size(20.dp), strokeWidth = 2.dp)
                    } else {
                        Icon(
                            imageVector = Icons.Outlined.Refresh,
                            contentDescription = stringResource(R.string.reminder_hub_refresh_cd)
                        )
                    }
                }
            }

            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
                (!uiState.hasNotificationPermission || !uiState.areOsNotificationsEnabled)
            ) {
                Surface(
                    color = MaterialTheme.colorScheme.secondaryContainer,
                    shape = MaterialTheme.shapes.medium,
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = horizontalPadding, vertical = 4.dp)
                        .testTag("reminder_permission_banner")
                ) {
                    Row(
                        modifier = Modifier.padding(12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.NotificationsOff,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onSecondaryContainer
                        )
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = stringResource(R.string.reminder_permission_banner_title),
                                style = MaterialTheme.typography.labelLarge
                            )
                            Text(
                                text = stringResource(R.string.reminder_permission_banner_desc),
                                style = MaterialTheme.typography.bodySmall
                            )
                        }
                        if (!uiState.hasNotificationPermission) {
                            TextButton(
                                onClick = { permissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS) },
                                modifier = Modifier
                                    .heightIn(min = 48.dp)
                                    .testTag("reminder_request_permission_button")
                            ) {
                                Text(stringResource(R.string.reminder_permission_banner_cta))
                            }
                        }
                    }
                }
            }

            uiState.feedbackMessage?.let { msg ->
                Surface(
                    color = if (uiState.isFeedbackError) {
                        LaundryTheme.colors.errorContainer
                    } else {
                        MaterialTheme.colorScheme.primaryContainer
                    },
                    shape = LaundryTheme.shapes.button,
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = horizontalPadding, vertical = 4.dp)
                        .testTag("reminder_feedback_banner")
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = msg,
                            style = MaterialTheme.typography.bodySmall,
                            color = if (uiState.isFeedbackError) {
                                LaundryTheme.colors.onErrorContainer
                            } else {
                                MaterialTheme.colorScheme.onPrimaryContainer
                            },
                            modifier = Modifier.weight(1f)
                        )
                        TextButton(
                            onClick = actions.onDismissFeedback,
                            modifier = Modifier.heightIn(min = 48.dp)
                        ) {
                            Text("OK")
                        }
                    }
                }
            }

            PrimaryTabRow(selectedTabIndex = selectedIndex) {
                tabs.forEach { tab ->
                    val label = when (tab) {
                        ReminderHubTab.REMINDERS -> stringResource(R.string.reminder_tab_reminders)
                        ReminderHubTab.NOTIFICATIONS -> {
                            val base = stringResource(R.string.reminder_tab_notifications)
                            if (uiState.unreadNotificationCount > 0) "$base (${uiState.unreadNotificationCount})" else base
                        }
                        ReminderHubTab.TEMPLATES -> stringResource(R.string.reminder_tab_templates)
                        ReminderHubTab.HISTORY -> stringResource(R.string.reminder_tab_history)
                    }
                    Tab(
                        selected = tab == uiState.activeTab,
                        onClick = { actions.onSelectTab(tab) },
                        text = { Text(label, maxLines = 1, overflow = TextOverflow.Ellipsis) },
                        modifier = Modifier.testTag("reminder_tab_${tab.name.lowercase()}")
                    )
                }
            }

            when (uiState.activeTab) {
                ReminderHubTab.REMINDERS -> RemindersTabContent(
                    uiState = uiState,
                    isActiveOwner = isActiveOwner,
                    horizontalPadding = horizontalPadding,
                    actions = actions
                )
                ReminderHubTab.NOTIFICATIONS -> NotificationsTabContent(
                    uiState = uiState,
                    horizontalPadding = horizontalPadding,
                    actions = actions
                )
                ReminderHubTab.TEMPLATES -> TemplatesTabContent(
                    uiState = uiState,
                    isActiveOwner = isActiveOwner,
                    horizontalPadding = horizontalPadding,
                    actions = actions
                )
                ReminderHubTab.HISTORY -> HistoryTabContent(
                    uiState = uiState,
                    horizontalPadding = horizontalPadding,
                    actions = actions
                )
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun RemindersTabContent(
    uiState: ReminderNotificationUiState,
    isActiveOwner: Boolean,
    horizontalPadding: androidx.compose.ui.unit.Dp,
    actions: ReminderUiActions
) {
    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(horizontal = horizontalPadding, vertical = 14.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item(key = "reminder_filters") {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    FilterChip(
                        selected = uiState.reminderStatusFilter == null,
                        onClick = { actions.onSetReminderStatusFilter(null) },
                        label = { Text("Semua Status") },
                        modifier = Modifier.minimumInteractiveComponentSize()
                    )
                    listOf(
                        ReminderInstanceStatus.PENDING,
                        ReminderInstanceStatus.SHOWN,
                        ReminderInstanceStatus.COMPLETED,
                        ReminderInstanceStatus.DISMISSED
                    ).forEach { st ->
                        FilterChip(
                            selected = uiState.reminderStatusFilter == st,
                            onClick = { actions.onSetReminderStatusFilter(st) },
                            label = { Text(st.name) },
                            modifier = Modifier.minimumInteractiveComponentSize()
                        )
                    }
                }
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    FilterChip(
                        selected = uiState.reminderTargetFilter == null,
                        onClick = { actions.onSetReminderTargetFilter(null) },
                        label = { Text("Semua Kategori") },
                        modifier = Modifier.minimumInteractiveComponentSize()
                    )
                    ReminderTargetType.entries.forEach { target ->
                        FilterChip(
                            selected = uiState.reminderTargetFilter == target,
                            onClick = { actions.onSetReminderTargetFilter(target) },
                            label = { Text(target.name) },
                            modifier = Modifier.minimumInteractiveComponentSize()
                        )
                    }
                }
            }
        }

        if (uiState.reminders.isEmpty()) {
            item(key = "reminders_empty") {
                EmptyStateCard(
                    icon = Icons.Outlined.NotificationsActive,
                    title = stringResource(R.string.reminder_empty_title),
                    description = stringResource(R.string.reminder_empty_desc)
                )
            }
        } else {
            items(uiState.reminders, key = { it.instance.id }) { item ->
                ReminderCard(
                    item = item,
                    onOpenDetail = { actions.onSelectReminder(item) },
                    onWhatsApp = { actions.onOpenWhatsAppForReminder(item) },
                    onComplete = { actions.onCompleteReminder(item.instance.id) }
                )
            }
            if (uiState.hasMoreReminders) {
                item(key = "reminders_load_more") {
                    OutlinedButton(
                        onClick = actions.onLoadMoreReminders,
                        modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)
                    ) {
                        Text(stringResource(R.string.reminder_action_load_more))
                    }
                }
            }
        }

        item(key = "rules_header") {
            Spacer(modifier = Modifier.height(6.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                SectionHeader(title = stringResource(R.string.reminder_rules_section_title))
                if (isActiveOwner) {
                    TextButton(
                        onClick = actions.onOpenCreateRule,
                        modifier = Modifier.heightIn(min = 48.dp).testTag("reminder_add_rule_button")
                    ) {
                        Icon(Icons.Outlined.Add, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.size(4.dp))
                        Text(stringResource(R.string.reminder_action_add_rule))
                    }
                }
            }
            if (!isActiveOwner) {
                Text(
                    text = stringResource(R.string.reminder_rules_owner_note),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }

        items(uiState.rules, key = { "rule_${it.id}" }) { rule ->
            ReminderRuleCard(
                rule = rule,
                isActiveOwner = isActiveOwner,
                onEdit = { actions.onOpenEditRule(rule) },
                onToggle = { enabled -> actions.onToggleRuleEnabled(rule, enabled) }
            )
        }
    }
}

@Composable
private fun ReminderCard(
    item: ReminderInstanceItem,
    onOpenDetail: () -> Unit,
    onWhatsApp: () -> Unit,
    onComplete: () -> Unit
) {
    val tone = when (item.instance.status) {
        ReminderInstanceStatus.SHOWN -> StatusTone.WARNING
        ReminderInstanceStatus.PENDING -> StatusTone.INFO
        ReminderInstanceStatus.COMPLETED -> StatusTone.SUCCESS
        ReminderInstanceStatus.DISMISSED, ReminderInstanceStatus.CANCELLED -> StatusTone.NEUTRAL
    }
    Card(
        onClick = onOpenDetail,
        shape = MaterialTheme.shapes.medium,
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        modifier = Modifier.fillMaxWidth().testTag("reminder_card_${item.instance.id}")
    ) {
        Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = item.title,
                    style = MaterialTheme.typography.titleSmall,
                    modifier = Modifier.weight(1f),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                StatusIndicator(label = item.instance.status.name, tone = tone)
            }
            Text(
                text = item.subtitle,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Text(
                text = "${item.rule.targetType.name} • ${formatM603Date(item.instance.scheduledAt)}${item.amountText?.let { " • $it" }.orEmpty()}",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                TextButton(
                    onClick = onWhatsApp,
                    modifier = Modifier.heightIn(min = 48.dp)
                ) {
                    Icon(Icons.Outlined.Chat, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.size(4.dp))
                    Text(stringResource(R.string.reminder_action_send_wa))
                }
                if (!item.instance.status.isTerminal) {
                    TextButton(
                        onClick = onComplete,
                        modifier = Modifier.heightIn(min = 48.dp)
                    ) {
                        Text(stringResource(R.string.reminder_action_complete))
                    }
                }
            }
        }
    }
}

@Composable
private fun ReminderRuleCard(
    rule: ReminderRule,
    isActiveOwner: Boolean,
    onEdit: () -> Unit,
    onToggle: (Boolean) -> Unit
) {
    Card(
        shape = MaterialTheme.shapes.medium,
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        modifier = Modifier.fillMaxWidth()
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(rule.ruleName, style = MaterialTheme.typography.titleSmall)
                Text(
                    text = "${rule.targetType.name} • ${rule.triggerType.name} • jeda ${rule.delayMinutes} mnt" +
                        (rule.repeatIntervalMinutes?.let { " • ulang $it mnt (maks ${rule.maximumRepeats ?: 0})" }.orEmpty()),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            if (isActiveOwner) {
                IconButton(onClick = onEdit) {
                    Icon(Icons.Outlined.Edit, contentDescription = "Ubah aturan ${rule.ruleName}")
                }
                Switch(checked = rule.isEnabled, onCheckedChange = onToggle)
            } else {
                StatusIndicator(
                    label = if (rule.isEnabled) "Aktif" else "Nonaktif",
                    tone = if (rule.isEnabled) StatusTone.SUCCESS else StatusTone.NEUTRAL
                )
            }
        }
    }
}

@Composable
private fun NotificationsTabContent(
    uiState: ReminderNotificationUiState,
    horizontalPadding: androidx.compose.ui.unit.Dp,
    actions: ReminderUiActions
) {
    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(horizontal = horizontalPadding, vertical = 14.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        item(key = "notif_controls") {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                FilterChip(
                    selected = uiState.onlyUnreadNotifications,
                    onClick = { actions.onToggleOnlyUnread(!uiState.onlyUnreadNotifications) },
                    label = { Text("Belum Dibaca") },
                    modifier = Modifier.minimumInteractiveComponentSize()
                )
                TextButton(
                    onClick = actions.onMarkAllNotificationsRead,
                    enabled = uiState.unreadNotificationCount > 0,
                    modifier = Modifier.heightIn(min = 48.dp).testTag("notif_mark_all_read_button")
                ) {
                    Icon(Icons.Outlined.DoneAll, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.size(4.dp))
                    Text(stringResource(R.string.reminder_action_mark_all_read))
                }
            }
        }

        if (uiState.notifications.isEmpty()) {
            item(key = "notifs_empty") {
                EmptyStateCard(
                    icon = Icons.Outlined.NotificationsActive,
                    title = stringResource(R.string.reminder_notification_empty_title),
                    description = stringResource(R.string.reminder_notification_empty_desc)
                )
            }
        } else {
            items(uiState.notifications, key = { it.id }) { notif ->
                NotificationCard(notif = notif, onMarkRead = { actions.onMarkNotificationRead(notif.id) })
            }
            if (uiState.hasMoreNotifications) {
                item(key = "notifs_load_more") {
                    OutlinedButton(
                        onClick = actions.onLoadMoreNotifications,
                        modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)
                    ) {
                        Text(stringResource(R.string.reminder_action_load_more))
                    }
                }
            }
        }
    }
}

@Composable
private fun NotificationCard(
    notif: AppNotification,
    onMarkRead: () -> Unit
) {
    val priorityTone = when (notif.priority) {
        NotificationPriority.CRITICAL, NotificationPriority.HIGH -> StatusTone.ERROR
        NotificationPriority.NORMAL -> StatusTone.INFO
        NotificationPriority.LOW -> StatusTone.NEUTRAL
    }
    Card(
        onClick = { if (!notif.isRead) onMarkRead() },
        shape = MaterialTheme.shapes.medium,
        colors = CardDefaults.cardColors(
            containerColor = if (notif.isRead) {
                MaterialTheme.colorScheme.surface
            } else {
                MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.25f)
            }
        ),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        modifier = Modifier.fillMaxWidth().testTag("notification_card_${notif.id}")
    ) {
        Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(notif.title, style = MaterialTheme.typography.titleSmall, modifier = Modifier.weight(1f))
                StatusIndicator(
                    label = if (notif.isRead) "Dibaca" else notif.priority.name,
                    tone = if (notif.isRead) StatusTone.NEUTRAL else priorityTone
                )
            }
            Text(notif.message, style = MaterialTheme.typography.bodySmall)
            Text(
                text = "${notif.notificationType.name} • ${formatM603Date(notif.createdAt)}",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            if (notif.deliveryLogs.isNotEmpty()) {
                HorizontalDivider()
                notif.deliveryLogs.forEach { log ->
                    val suffix = log.errorCode?.let { " ($it)" }.orEmpty()
                    val statusLabel = when (log.deliveryStatus) {
                        NotificationDeliveryStatus.DELIVERED -> "DELIVERED"
                        NotificationDeliveryStatus.FAILED -> "FAILED"
                        NotificationDeliveryStatus.PENDING -> "PENDING"
                        NotificationDeliveryStatus.UNKNOWN -> "UNKNOWN"
                    }
                    Text(
                        text = "${log.channel.name}: $statusLabel$suffix",
                        style = MaterialTheme.typography.labelSmall,
                        color = if (log.deliveryStatus == NotificationDeliveryStatus.FAILED) {
                            LaundryTheme.colors.error
                        } else {
                            MaterialTheme.colorScheme.onSurfaceVariant
                        }
                    )
                }
            }
        }
    }
}

@Composable
private fun TemplatesTabContent(
    uiState: ReminderNotificationUiState,
    isActiveOwner: Boolean,
    horizontalPadding: androidx.compose.ui.unit.Dp,
    actions: ReminderUiActions
) {
    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(horizontal = horizontalPadding, vertical = 14.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        item(key = "template_header") {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                SectionHeader(title = "Template WhatsApp")
                if (isActiveOwner) {
                    Button(
                        onClick = actions.onOpenCreateTemplate,
                        modifier = Modifier.heightIn(min = 48.dp).testTag("template_add_button")
                    ) {
                        Icon(Icons.Outlined.Add, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.size(4.dp))
                        Text(stringResource(R.string.reminder_action_add_template))
                    }
                }
            }
        }

        if (uiState.templates.isEmpty()) {
            item(key = "templates_empty") {
                EmptyStateCard(
                    icon = Icons.Outlined.Chat,
                    title = stringResource(R.string.reminder_template_empty_title),
                    description = stringResource(R.string.reminder_template_empty_desc)
                )
            }
        } else {
            items(uiState.templates, key = { it.id }) { tpl ->
                TemplateCard(
                    template = tpl,
                    isActiveOwner = isActiveOwner,
                    onEdit = { actions.onOpenEditTemplate(tpl) },
                    onToggle = { active -> actions.onToggleTemplateStatus(tpl, active) },
                    onUse = { actions.onOpenWhatsAppForTemplate(tpl) }
                )
            }
        }
    }
}

@Composable
private fun TemplateCard(
    template: MessageTemplate,
    isActiveOwner: Boolean,
    onEdit: () -> Unit,
    onToggle: (Boolean) -> Unit,
    onUse: () -> Unit
) {
    val isActive = template.status == MessageTemplateStatus.ACTIVE
    val isPromo = template.messageCategory == MessageCategory.PROMOTIONAL
    Card(
        shape = MaterialTheme.shapes.medium,
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(template.templateName, style = MaterialTheme.typography.titleSmall, modifier = Modifier.weight(1f))
                StatusIndicator(
                    label = template.messageCategory.name,
                    tone = if (isPromo) StatusTone.WARNING else StatusTone.INFO
                )
            }
            Text(
                text = template.messageContent,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 4,
                overflow = TextOverflow.Ellipsis
            )
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                TextButton(
                    onClick = onUse,
                    enabled = isActive && !isPromo,
                    modifier = Modifier.heightIn(min = 48.dp)
                ) {
                    Text(if (isPromo) "Perlu Consent" else "Gunakan")
                }
                if (isActiveOwner) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        IconButton(onClick = onEdit) {
                            Icon(Icons.Outlined.Edit, contentDescription = "Ubah template ${template.templateName}")
                        }
                        Switch(checked = isActive, onCheckedChange = onToggle)
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun HistoryTabContent(
    uiState: ReminderNotificationUiState,
    horizontalPadding: androidx.compose.ui.unit.Dp,
    actions: ReminderUiActions
) {
    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(horizontal = horizontalPadding, vertical = 14.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        item(key = "history_filters") {
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                FilterChip(
                    selected = uiState.historyStatusFilter == null,
                    onClick = { actions.onSetHistoryStatusFilter(null) },
                    label = { Text("Semua") },
                    modifier = Modifier.minimumInteractiveComponentSize()
                )
                CommunicationLogStatus.entries.forEach { st ->
                    FilterChip(
                        selected = uiState.historyStatusFilter == st,
                        onClick = { actions.onSetHistoryStatusFilter(st) },
                        label = { Text(st.name) },
                        modifier = Modifier.minimumInteractiveComponentSize()
                    )
                }
            }
        }

        if (uiState.history.isEmpty()) {
            item(key = "history_empty") {
                EmptyStateCard(
                    icon = Icons.Outlined.Chat,
                    title = stringResource(R.string.reminder_history_empty_title),
                    description = stringResource(R.string.reminder_history_empty_desc)
                )
            }
        } else {
            items(uiState.history, key = { it.log.id }) { item ->
                CommunicationHistoryCard(item = item)
            }
            if (uiState.hasMoreHistory) {
                item(key = "history_load_more") {
                    OutlinedButton(
                        onClick = actions.onLoadMoreHistory,
                        modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)
                    ) {
                        Text(stringResource(R.string.reminder_action_load_more))
                    }
                }
            }
        }
    }
}

@Composable
private fun CommunicationHistoryCard(item: CommunicationLogItem) {
    val tone = when (item.log.status) {
        CommunicationLogStatus.CONFIRMED_SENT -> StatusTone.SUCCESS
        CommunicationLogStatus.OPENED -> StatusTone.INFO
        CommunicationLogStatus.PREPARED -> StatusTone.WARNING
        CommunicationLogStatus.CANCELLED -> StatusTone.NEUTRAL
    }
    Card(
        shape = MaterialTheme.shapes.medium,
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = item.customerName ?: item.templateName ?: "Pesan WhatsApp",
                    style = MaterialTheme.typography.titleSmall,
                    modifier = Modifier.weight(1f)
                )
                StatusIndicator(label = item.log.status.name, tone = tone)
            }
            Text(
                text = item.log.messageSnapshot,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 4,
                overflow = TextOverflow.Ellipsis
            )
            Text(
                text = buildString {
                    append("${item.log.channel.name} • ${formatM603Date(item.log.preparedAt)}")
                    item.preparedByName?.let { append(" • $it") }
                },
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}
