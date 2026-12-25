package com.nizamkhadijah.laundrymanagement.ui.viewmodel

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.nizamkhadijah.laundrymanagement.data.reminder.ReminderScheduler
import com.nizamkhadijah.laundrymanagement.domain.model.AppNotification
import com.nizamkhadijah.laundrymanagement.domain.model.CommunicationChannel
import com.nizamkhadijah.laundrymanagement.domain.model.CommunicationLog
import com.nizamkhadijah.laundrymanagement.domain.model.CommunicationLogItem
import com.nizamkhadijah.laundrymanagement.domain.model.CommunicationLogStatus
import com.nizamkhadijah.laundrymanagement.domain.model.CommunicationMutationResult
import com.nizamkhadijah.laundrymanagement.domain.model.CommunicationQueryResult
import com.nizamkhadijah.laundrymanagement.domain.model.MessageCategory
import com.nizamkhadijah.laundrymanagement.domain.model.MessageTemplate
import com.nizamkhadijah.laundrymanagement.domain.model.MessageTemplateMutationResult
import com.nizamkhadijah.laundrymanagement.domain.model.MessageTemplateStatus
import com.nizamkhadijah.laundrymanagement.domain.model.MessageTemplateVariables
import com.nizamkhadijah.laundrymanagement.domain.model.NotificationResult
import com.nizamkhadijah.laundrymanagement.domain.model.ReminderInstanceActionResult
import com.nizamkhadijah.laundrymanagement.domain.model.ReminderInstanceItem
import com.nizamkhadijah.laundrymanagement.domain.model.ReminderInstanceStatus
import com.nizamkhadijah.laundrymanagement.domain.model.ReminderQueryResult
import com.nizamkhadijah.laundrymanagement.domain.model.ReminderRule
import com.nizamkhadijah.laundrymanagement.domain.model.ReminderRuleCompatibility
import com.nizamkhadijah.laundrymanagement.domain.model.ReminderRuleMutationResult
import com.nizamkhadijah.laundrymanagement.domain.model.ReminderTargetType
import com.nizamkhadijah.laundrymanagement.domain.model.ReminderTriggerType
import com.nizamkhadijah.laundrymanagement.domain.model.User
import com.nizamkhadijah.laundrymanagement.domain.model.UserRole
import com.nizamkhadijah.laundrymanagement.domain.model.UserStatus
import com.nizamkhadijah.laundrymanagement.domain.model.WhatsAppPhoneFormatter
import com.nizamkhadijah.laundrymanagement.domain.reminder.CommunicationRepository
import com.nizamkhadijah.laundrymanagement.domain.reminder.LocalNotificationDispatcher
import com.nizamkhadijah.laundrymanagement.domain.reminder.MessageTemplateRepository
import com.nizamkhadijah.laundrymanagement.domain.reminder.NotificationRepository
import com.nizamkhadijah.laundrymanagement.domain.reminder.ReminderRepository
import com.nizamkhadijah.laundrymanagement.domain.reminder.WhatsAppIntentLauncher
import com.nizamkhadijah.laundrymanagement.domain.reminder.WhatsAppLaunchResult
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

enum class ReminderHubTab {
    REMINDERS,
    NOTIFICATIONS,
    TEMPLATES,
    HISTORY
}

data class ReminderRuleFormState(
    val editingRuleId: String? = null,
    val ruleCode: String = "",
    val ruleName: String = "",
    val targetType: ReminderTargetType = ReminderTargetType.ORDER,
    val triggerType: ReminderTriggerType = ReminderTriggerType.AFTER_DUE,
    val delayMinutesText: String = "0",
    val repeatIntervalMinutesText: String = "",
    val maximumRepeatsText: String = "",
    val isEnabled: Boolean = true,
    val errorMessage: String? = null,
    val isSaving: Boolean = false
)

data class MessageTemplateFormState(
    val editingTemplateId: String? = null,
    val templateCode: String = "",
    val templateName: String = "",
    val category: MessageCategory = MessageCategory.OPERATIONAL,
    val messageContent: String = "",
    val status: MessageTemplateStatus = MessageTemplateStatus.ACTIVE,
    val errorMessage: String? = null,
    val isSaving: Boolean = false
)

data class WhatsAppComposerState(
    val reminderInstanceId: String? = null,
    val customerId: String? = null,
    val customerName: String = "",
    val customerPhone: String = "",
    val orderId: String? = null,
    val paymentId: String? = null,
    val selectedTemplateId: String? = null,
    val templateValues: Map<String, String> = emptyMap(),
    val messageText: String = "",
    val activeLog: CommunicationLog? = null,
    val phoneValidationError: String? = null,
    val errorMessage: String? = null,
    val infoMessage: String? = null,
    val isWhatsAppMissing: Boolean = false,
    val isSubmitting: Boolean = false
)

data class ReminderNotificationUiState(
    val isOpen: Boolean = false,
    val activeTab: ReminderHubTab = ReminderHubTab.REMINDERS,
    val isLoading: Boolean = false,
    val isEvaluating: Boolean = false,
    val unreadNotificationCount: Int = 0,
    val hasNotificationPermission: Boolean = true,
    val areOsNotificationsEnabled: Boolean = true,
    val rules: List<ReminderRule> = emptyList(),
    val reminders: List<ReminderInstanceItem> = emptyList(),
    val hasMoreReminders: Boolean = false,
    val reminderStatusFilter: ReminderInstanceStatus? = null,
    val reminderTargetFilter: ReminderTargetType? = null,
    val selectedReminder: ReminderInstanceItem? = null,
    val notifications: List<AppNotification> = emptyList(),
    val hasMoreNotifications: Boolean = false,
    val onlyUnreadNotifications: Boolean = false,
    val templates: List<MessageTemplate> = emptyList(),
    val history: List<CommunicationLogItem> = emptyList(),
    val hasMoreHistory: Boolean = false,
    val historyStatusFilter: CommunicationLogStatus? = null,
    val ruleForm: ReminderRuleFormState? = null,
    val templateForm: MessageTemplateFormState? = null,
    val whatsAppComposer: WhatsAppComposerState? = null,
    val feedbackMessage: String? = null,
    val isFeedbackError: Boolean = false
)

class ReminderNotificationViewModel(
    private val reminderRepository: ReminderRepository,
    private val notificationRepository: NotificationRepository,
    private val messageTemplateRepository: MessageTemplateRepository,
    private val communicationRepository: CommunicationRepository,
    private val localNotificationDispatcher: LocalNotificationDispatcher,
    private val whatsAppIntentLauncher: WhatsAppIntentLauncher,
    private val reminderScheduler: ReminderScheduler
) : ViewModel() {

    private val _uiState = MutableStateFlow(ReminderNotificationUiState())
    val uiState: StateFlow<ReminderNotificationUiState> = _uiState.asStateFlow()

    private var boundUser: User? = null
    private var unreadObserverJob: Job? = null

    fun bindSession(user: User?) {
        val prev = boundUser
        if (prev?.id == user?.id && prev?.businessId == user?.businessId) {
            refreshPermissionStatus()
            return
        }
        resetForSessionChange()
        boundUser = user
        refreshPermissionStatus()
        if (user != null && user.status == UserStatus.ACTIVE) {
            unreadObserverJob = viewModelScope.launch {
                notificationRepository.observeUnreadCount(user.businessId, user.id)
                    .catch { /* Keep last safe count on transient DB gate */ }
                    .collect { count ->
                        _uiState.update { it.copy(unreadNotificationCount = count) }
                    }
            }
        }
    }

    fun resetForSessionChange() {
        unreadObserverJob?.cancel()
        unreadObserverJob = null
        boundUser = null
        _uiState.value = ReminderNotificationUiState()
    }

    fun refreshPermissionStatus() {
        _uiState.update {
            it.copy(
                hasNotificationPermission = localNotificationDispatcher.hasNotificationPermission(),
                areOsNotificationsEnabled = localNotificationDispatcher.areNotificationsEnabled()
            )
        }
    }

    fun openHub(initialTab: ReminderHubTab = ReminderHubTab.REMINDERS) {
        refreshPermissionStatus()
        _uiState.update {
            it.copy(
                isOpen = true,
                activeTab = initialTab,
                feedbackMessage = null
            )
        }
        evaluateAndRefreshAll()
    }

    fun closeHub() {
        _uiState.update {
            it.copy(
                isOpen = false,
                selectedReminder = null,
                ruleForm = null,
                templateForm = null,
                whatsAppComposer = null
            )
        }
    }

    fun selectTab(tab: ReminderHubTab) {
        _uiState.update { it.copy(activeTab = tab, feedbackMessage = null) }
        val businessId = boundUser?.businessId ?: return
        when (tab) {
            ReminderHubTab.REMINDERS -> loadRemindersAndRules(businessId, reset = true)
            ReminderHubTab.NOTIFICATIONS -> loadNotifications(businessId, reset = true)
            ReminderHubTab.TEMPLATES -> loadTemplates(businessId)
            ReminderHubTab.HISTORY -> loadHistory(businessId, reset = true)
        }
    }

    fun dismissFeedback() {
        _uiState.update { it.copy(feedbackMessage = null, isFeedbackError = false) }
    }

    fun evaluateAndRefreshAll() {
        val businessId = boundUser?.businessId ?: return
        refreshPermissionStatus()
        viewModelScope.launch {
            _uiState.update { it.copy(isEvaluating = true, isLoading = true) }
            val evalRes = runCatching {
                reminderRepository.evaluateNow(
                    businessId = businessId,
                    dispatchLocalNotifications = true
                )
            }
            evalRes.getOrNull()?.let { result ->
                if (result is ReminderQueryResult.Success) {
                    val summary = result.data
                    if (summary.localNotificationsFailed > 0) {
                        _uiState.update {
                            it.copy(
                                feedbackMessage = "Pengingat diperbarui (${summary.notificationsCreated} notifikasi baru). ${summary.localNotificationsFailed} notifikasi Android gagal dikirim (cek izin/kanal).",
                                isFeedbackError = false
                            )
                        }
                    }
                }
            }
            _uiState.update { it.copy(isEvaluating = false) }
            loadRemindersAndRules(businessId, reset = true)
            loadNotifications(businessId, reset = true)
            loadTemplates(businessId)
            loadHistory(businessId, reset = true)
        }
    }

    fun setReminderStatusFilter(status: ReminderInstanceStatus?) {
        _uiState.update { it.copy(reminderStatusFilter = status) }
        boundUser?.businessId?.let { loadRemindersAndRules(it, reset = true) }
    }

    fun setReminderTargetFilter(target: ReminderTargetType?) {
        _uiState.update { it.copy(reminderTargetFilter = target) }
        boundUser?.businessId?.let { loadRemindersAndRules(it, reset = true) }
    }

    fun loadMoreReminders() {
        boundUser?.businessId?.let { loadRemindersAndRules(it, reset = false) }
    }

    private fun loadRemindersAndRules(businessId: String, reset: Boolean) {
        viewModelScope.launch {
            val offset = if (reset) 0 else _uiState.value.reminders.size
            val statusFilter = _uiState.value.reminderStatusFilter
            val targetFilter = _uiState.value.reminderTargetFilter
            if (reset) _uiState.update { it.copy(isLoading = true) }
            val rulesRes = reminderRepository.listRules(businessId)
            val itemsRes = reminderRepository.listReminderItems(
                businessId = businessId,
                status = statusFilter,
                targetType = targetFilter,
                limit = PAGE_SIZE,
                offset = offset
            )
            _uiState.update { state ->
                val updatedRules = (rulesRes as? ReminderQueryResult.Success)?.data ?: state.rules
                when (itemsRes) {
                    is ReminderQueryResult.Success -> {
                        val merged = if (reset) itemsRes.data else state.reminders + itemsRes.data
                        state.copy(
                            isLoading = false,
                            rules = updatedRules,
                            reminders = merged,
                            hasMoreReminders = itemsRes.data.size >= PAGE_SIZE
                        )
                    }
                    is ReminderQueryResult.DatabaseError -> state.copy(
                        isLoading = false,
                        rules = updatedRules,
                        feedbackMessage = itemsRes.message,
                        isFeedbackError = true
                    )
                    else -> state.copy(isLoading = false, rules = updatedRules)
                }
            }
        }
    }

    fun selectReminder(item: ReminderInstanceItem?) {
        _uiState.update { it.copy(selectedReminder = item) }
    }

    fun completeReminder(instanceId: String) {
        val businessId = boundUser?.businessId ?: return
        viewModelScope.launch {
            when (val res = reminderRepository.completeReminder(businessId, instanceId)) {
                is ReminderInstanceActionResult.Success -> {
                    _uiState.update {
                        it.copy(
                            selectedReminder = null,
                            feedbackMessage = "Pengingat ditandai selesai.",
                            isFeedbackError = false
                        )
                    }
                    loadRemindersAndRules(businessId, reset = true)
                }
                else -> {
                    _uiState.update {
                        it.copy(
                            feedbackMessage = "Pengingat tidak dapat diperbarui.",
                            isFeedbackError = true
                        )
                    }
                }
            }
        }
    }

    fun dismissReminder(instanceId: String) {
        val businessId = boundUser?.businessId ?: return
        viewModelScope.launch {
            when (reminderRepository.dismissReminder(businessId, instanceId)) {
                is ReminderInstanceActionResult.Success -> {
                    _uiState.update {
                        it.copy(
                            selectedReminder = null,
                            feedbackMessage = "Pengingat diabaikan dan tidak akan dibuat ulang.",
                            isFeedbackError = false
                        )
                    }
                    loadRemindersAndRules(businessId, reset = true)
                }
                else -> {
                    _uiState.update {
                        it.copy(
                            feedbackMessage = "Pengingat tidak dapat diabaikan.",
                            isFeedbackError = true
                        )
                    }
                }
            }
        }
    }

    // Notifications
    fun toggleOnlyUnreadNotifications(onlyUnread: Boolean) {
        _uiState.update { it.copy(onlyUnreadNotifications = onlyUnread) }
        boundUser?.businessId?.let { loadNotifications(it, reset = true) }
    }

    fun loadMoreNotifications() {
        boundUser?.businessId?.let { loadNotifications(it, reset = false) }
    }

    private fun loadNotifications(businessId: String, reset: Boolean) {
        viewModelScope.launch {
            val offset = if (reset) 0 else _uiState.value.notifications.size
            val onlyUnread = _uiState.value.onlyUnreadNotifications
            val res = notificationRepository.listNotifications(
                businessId = businessId,
                onlyUnread = onlyUnread,
                limit = PAGE_SIZE,
                offset = offset
            )
            _uiState.update { state ->
                when (res) {
                    is NotificationResult.Success -> {
                        val merged = if (reset) res.data else state.notifications + res.data
                        state.copy(
                            isLoading = false,
                            notifications = merged,
                            hasMoreNotifications = res.data.size >= PAGE_SIZE
                        )
                    }
                    is NotificationResult.DatabaseError -> state.copy(
                        isLoading = false,
                        feedbackMessage = res.message,
                        isFeedbackError = true
                    )
                    else -> state.copy(isLoading = false)
                }
            }
        }
    }

    fun markNotificationRead(notificationId: String) {
        val businessId = boundUser?.businessId ?: return
        viewModelScope.launch {
            notificationRepository.markRead(businessId, notificationId)
            loadNotifications(businessId, reset = true)
        }
    }

    fun markAllNotificationsRead() {
        val businessId = boundUser?.businessId ?: return
        viewModelScope.launch {
            val res = notificationRepository.markAllRead(businessId)
            if (res is NotificationResult.Success) {
                _uiState.update {
                    it.copy(
                        feedbackMessage = "${res.data} notifikasi ditandai dibaca.",
                        isFeedbackError = false
                    )
                }
                loadNotifications(businessId, reset = true)
            }
        }
    }

    // Owner Reminder Rules
    fun openCreateRuleForm() {
        if (!isActiveOwner()) return
        _uiState.update { it.copy(ruleForm = ReminderRuleFormState()) }
    }

    fun openEditRuleForm(rule: ReminderRule) {
        if (!isActiveOwner()) return
        _uiState.update {
            it.copy(
                ruleForm = ReminderRuleFormState(
                    editingRuleId = rule.id,
                    ruleCode = rule.ruleCode,
                    ruleName = rule.ruleName,
                    targetType = rule.targetType,
                    triggerType = rule.triggerType,
                    delayMinutesText = rule.delayMinutes.toString(),
                    repeatIntervalMinutesText = rule.repeatIntervalMinutes?.toString().orEmpty(),
                    maximumRepeatsText = rule.maximumRepeats?.toString().orEmpty(),
                    isEnabled = rule.isEnabled
                )
            )
        }
    }

    fun updateRuleForm(transform: (ReminderRuleFormState) -> ReminderRuleFormState) {
        _uiState.update { state ->
            state.ruleForm?.let { current ->
                val updated = transform(current)
                val normalizedTrigger = if (ReminderRuleCompatibility.isSupported(updated.targetType, updated.triggerType)) {
                    updated.triggerType
                } else {
                    ReminderRuleCompatibility.defaultTrigger(updated.targetType)
                }
                state.copy(ruleForm = updated.copy(triggerType = normalizedTrigger, errorMessage = null))
            } ?: state
        }
    }

    fun closeRuleForm() {
        _uiState.update { it.copy(ruleForm = null) }
    }

    fun saveRuleForm() {
        val businessId = boundUser?.businessId ?: return
        val form = _uiState.value.ruleForm ?: return
        val delay = form.delayMinutesText.trim().toLongOrNull()
        val repeatInterval = form.repeatIntervalMinutesText.trim().takeIf { it.isNotEmpty() }?.toLongOrNull()
        val maxRepeats = form.maximumRepeatsText.trim().takeIf { it.isNotEmpty() }?.toIntOrNull()

        if (form.ruleName.isBlank()) {
            updateRuleForm { it.copy(errorMessage = "Nama aturan wajib diisi.") }
            return
        }
        if (form.editingRuleId == null && form.ruleCode.isBlank()) {
            updateRuleForm { it.copy(errorMessage = "Kode aturan wajib diisi.") }
            return
        }
        if (delay == null || delay < 0L) {
            updateRuleForm { it.copy(errorMessage = "Jeda waktu harus angka >= 0.") }
            return
        }
        if (form.repeatIntervalMinutesText.isNotBlank() && (repeatInterval == null || repeatInterval <= 0L)) {
            updateRuleForm { it.copy(errorMessage = "Interval ulang harus angka > 0.") }
            return
        }
        if (form.maximumRepeatsText.isNotBlank() && (maxRepeats == null || maxRepeats <= 0)) {
            updateRuleForm { it.copy(errorMessage = "Maksimal ulang harus angka > 0.") }
            return
        }
        ReminderRuleCompatibility.validationError(form.targetType, form.triggerType)?.let { err ->
            _uiState.update { state ->
                state.copy(ruleForm = state.ruleForm?.copy(errorMessage = err))
            }
            return
        }

        viewModelScope.launch {
            _uiState.update { it.copy(ruleForm = form.copy(isSaving = true, errorMessage = null)) }
            val result = if (form.editingRuleId == null) {
                reminderRepository.createRule(
                    businessId = businessId,
                    ruleCode = form.ruleCode,
                    ruleName = form.ruleName,
                    targetType = form.targetType,
                    triggerType = form.triggerType,
                    delayMinutes = delay,
                    repeatIntervalMinutes = repeatInterval,
                    maximumRepeats = maxRepeats,
                    isEnabled = form.isEnabled
                )
            } else {
                reminderRepository.updateRule(
                    businessId = businessId,
                    ruleId = form.editingRuleId,
                    ruleName = form.ruleName,
                    triggerType = form.triggerType,
                    delayMinutes = delay,
                    repeatIntervalMinutes = repeatInterval,
                    maximumRepeats = maxRepeats,
                    isEnabled = form.isEnabled
                )
            }
            when (result) {
                is ReminderRuleMutationResult.Success -> {
                    _uiState.update {
                        it.copy(
                            ruleForm = null,
                            feedbackMessage = "Aturan pengingat tersimpan.",
                            isFeedbackError = false
                        )
                    }
                    runCatching { reminderScheduler.triggerImmediateEvaluation(businessId) }
                    loadRemindersAndRules(businessId, reset = true)
                }
                is ReminderRuleMutationResult.DuplicateRuleCode -> {
                    updateRuleForm { it.copy(isSaving = false, errorMessage = "Kode aturan sudah digunakan.") }
                }
                is ReminderRuleMutationResult.InvalidInput -> {
                    updateRuleForm { it.copy(isSaving = false, errorMessage = result.message) }
                }
                is ReminderRuleMutationResult.ActorNotActiveOwner -> {
                    updateRuleForm { it.copy(isSaving = false, errorMessage = "Hanya OWNER aktif yang dapat mengubah aturan.") }
                }
                else -> {
                    updateRuleForm { it.copy(isSaving = false, errorMessage = "Gagal menyimpan aturan pengingat.") }
                }
            }
        }
    }

    fun toggleRuleEnabled(rule: ReminderRule, enabled: Boolean) {
        val businessId = boundUser?.businessId ?: return
        if (!isActiveOwner()) return
        viewModelScope.launch {
            when (reminderRepository.setRuleEnabled(businessId, rule.id, enabled)) {
                is ReminderRuleMutationResult.Success -> {
                    runCatching { reminderScheduler.triggerImmediateEvaluation(businessId) }
                    loadRemindersAndRules(businessId, reset = true)
                }
                else -> {
                    _uiState.update {
                        it.copy(
                            feedbackMessage = "Gagal mengubah status aturan.",
                            isFeedbackError = true
                        )
                    }
                }
            }
        }
    }

    // Templates
    private fun loadTemplates(businessId: String) {
        viewModelScope.launch {
            val res = messageTemplateRepository.listTemplates(
                businessId = businessId,
                onlyActive = false,
                category = null
            )
            _uiState.update { state ->
                when (res) {
                    is CommunicationQueryResult.Success -> state.copy(templates = res.data)
                    is CommunicationQueryResult.DatabaseError -> state.copy(
                        feedbackMessage = res.message,
                        isFeedbackError = true
                    )
                    else -> state
                }
            }
        }
    }

    fun openCreateTemplateForm() {
        if (!isActiveOwner()) return
        _uiState.update { it.copy(templateForm = MessageTemplateFormState()) }
    }

    fun openEditTemplateForm(template: MessageTemplate) {
        if (!isActiveOwner()) return
        _uiState.update {
            it.copy(
                templateForm = MessageTemplateFormState(
                    editingTemplateId = template.id,
                    templateCode = template.templateCode,
                    templateName = template.templateName,
                    category = template.messageCategory,
                    messageContent = template.messageContent,
                    status = template.status
                )
            )
        }
    }

    fun updateTemplateForm(transform: (MessageTemplateFormState) -> MessageTemplateFormState) {
        _uiState.update { state ->
            state.templateForm?.let {
                state.copy(templateForm = transform(it).copy(errorMessage = null))
            } ?: state
        }
    }

    fun closeTemplateForm() {
        _uiState.update { it.copy(templateForm = null) }
    }

    fun saveTemplateForm() {
        val businessId = boundUser?.businessId ?: return
        val form = _uiState.value.templateForm ?: return
        MessageTemplateVariables.validateTemplateContent(form.messageContent)?.let { err ->
            updateTemplateForm { it.copy(errorMessage = err) }
            return
        }
        viewModelScope.launch {
            _uiState.update { it.copy(templateForm = form.copy(isSaving = true, errorMessage = null)) }
            val result = if (form.editingTemplateId == null) {
                messageTemplateRepository.createTemplate(
                    businessId = businessId,
                    templateCode = form.templateCode,
                    templateName = form.templateName,
                    category = form.category,
                    messageContent = form.messageContent
                )
            } else {
                messageTemplateRepository.updateTemplate(
                    businessId = businessId,
                    templateId = form.editingTemplateId,
                    templateName = form.templateName,
                    category = form.category,
                    messageContent = form.messageContent,
                    status = form.status
                )
            }
            when (result) {
                is MessageTemplateMutationResult.Success -> {
                    _uiState.update {
                        it.copy(
                            templateForm = null,
                            feedbackMessage = "Template pesan tersimpan.",
                            isFeedbackError = false
                        )
                    }
                    loadTemplates(businessId)
                }
                is MessageTemplateMutationResult.DuplicateTemplateCode -> {
                    updateTemplateForm { it.copy(isSaving = false, errorMessage = "Kode template sudah digunakan.") }
                }
                is MessageTemplateMutationResult.InvalidInput -> {
                    updateTemplateForm { it.copy(isSaving = false, errorMessage = result.message) }
                }
                is MessageTemplateMutationResult.ActorNotActiveOwner -> {
                    updateTemplateForm { it.copy(isSaving = false, errorMessage = "Hanya OWNER aktif yang dapat mengelola template.") }
                }
                else -> {
                    updateTemplateForm { it.copy(isSaving = false, errorMessage = "Gagal menyimpan template pesan.") }
                }
            }
        }
    }

    fun toggleTemplateStatus(template: MessageTemplate, active: Boolean) {
        val businessId = boundUser?.businessId ?: return
        if (!isActiveOwner()) return
        val newStatus = if (active) MessageTemplateStatus.ACTIVE else MessageTemplateStatus.INACTIVE
        viewModelScope.launch {
            when (messageTemplateRepository.setTemplateStatus(businessId, template.id, newStatus)) {
                is MessageTemplateMutationResult.Success -> loadTemplates(businessId)
                else -> _uiState.update {
                    it.copy(feedbackMessage = "Gagal mengubah status template.", isFeedbackError = true)
                }
            }
        }
    }

    // Manual WhatsApp Composer Flow
    fun openWhatsAppForReminder(item: ReminderInstanceItem) {
        openWhatsAppComposer(
            reminderInstanceId = item.instance.id,
            customerId = item.customerId,
            customerName = item.customerName.orEmpty(),
            customerPhone = item.customerPhone.orEmpty(),
            orderId = item.orderId,
            paymentId = item.paymentId
        )
    }

    fun openWhatsAppForTemplate(template: MessageTemplate) {
        if (template.messageCategory == MessageCategory.PROMOTIONAL) {
            _uiState.update {
                it.copy(
                    feedbackMessage = "Template promosi tidak dapat dikirim sebelum pencatatan consent pemasaran pelanggan tersedia.",
                    isFeedbackError = true
                )
            }
            return
        }
        val businessId = boundUser?.businessId ?: return
        viewModelScope.launch {
            val valuesRes = communicationRepository.buildTemplateValuesForOrderOrCustomer(businessId, null, null, null)
            val values = (valuesRes as? CommunicationQueryResult.Success)?.data.orEmpty()
            val render = MessageTemplateVariables.render(template.messageContent, values)
            _uiState.update {
                it.copy(
                    whatsAppComposer = WhatsAppComposerState(
                        selectedTemplateId = template.id,
                        templateValues = values,
                        messageText = render.renderedMessage,
                        phoneValidationError = "Masukkan nomor WhatsApp pelanggan terlebih dahulu."
                    )
                )
            }
        }
    }

    private fun openWhatsAppComposer(
        reminderInstanceId: String?,
        customerId: String?,
        customerName: String,
        customerPhone: String,
        orderId: String?,
        paymentId: String?
    ) {
        val businessId = boundUser?.businessId ?: return
        viewModelScope.launch {
            val valuesRes = communicationRepository.buildTemplateValuesForOrderOrCustomer(
                businessId = businessId,
                customerId = customerId,
                orderId = orderId,
                paymentId = paymentId
            )
            val values = (valuesRes as? CommunicationQueryResult.Success)?.data.orEmpty()
            val activeOperational = _uiState.value.templates.filter {
                it.status == MessageTemplateStatus.ACTIVE && it.messageCategory == MessageCategory.OPERATIONAL
            }
            val initialTemplate = activeOperational.firstOrNull {
                when {
                    paymentId != null -> it.templateCode.contains("PAYMENT")
                    orderId != null -> it.templateCode.contains("READY") || it.templateCode.contains("DELAY")
                    else -> true
                }
            } ?: activeOperational.firstOrNull()

            val rendered = initialTemplate?.let {
                MessageTemplateVariables.render(it.messageContent, values).renderedMessage
            }.orEmpty()

            val phoneErr = (WhatsAppPhoneFormatter.normalizeAndValidate(customerPhone) as? WhatsAppPhoneFormatter.ValidationResult.Invalid)?.reason
            _uiState.update {
                it.copy(
                    selectedReminder = null,
                    whatsAppComposer = WhatsAppComposerState(
                        reminderInstanceId = reminderInstanceId,
                        customerId = customerId,
                        customerName = customerName,
                        customerPhone = customerPhone,
                        orderId = orderId,
                        paymentId = paymentId,
                        selectedTemplateId = initialTemplate?.id,
                        templateValues = values,
                        messageText = rendered,
                        phoneValidationError = phoneErr
                    )
                )
            }
        }
    }

    fun selectComposerTemplate(template: MessageTemplate) {
        val current = _uiState.value.whatsAppComposer ?: return
        if (current.activeLog != null) return
        if (template.messageCategory == MessageCategory.PROMOTIONAL) {
            _uiState.update {
                it.copy(
                    whatsAppComposer = current.copy(
                        errorMessage = "Pesan promosi diblokir sampai persetujuan pemasaran pelanggan tersedia."
                    )
                )
            }
            return
        }
        val rendered = MessageTemplateVariables.render(template.messageContent, current.templateValues)
        val missingHint = if (rendered.missingValueKeys.isNotEmpty()) {
            "Lengkapi bagian yang masih kosong: ${rendered.missingValueKeys.joinToString(", ")}"
        } else null
        _uiState.update {
            it.copy(
                whatsAppComposer = current.copy(
                    selectedTemplateId = template.id,
                    messageText = rendered.renderedMessage,
                    errorMessage = if (rendered.unknownPlaceholders.isNotEmpty()) {
                        "Variabel template tidak dikenali: ${rendered.unknownPlaceholders.joinToString(", ")}"
                    } else null,
                    infoMessage = missingHint
                )
            )
        }
    }

    fun updateComposerPhone(phone: String) {
        val current = _uiState.value.whatsAppComposer ?: return
        val err = (WhatsAppPhoneFormatter.normalizeAndValidate(phone) as? WhatsAppPhoneFormatter.ValidationResult.Invalid)?.reason
        _uiState.update {
            it.copy(
                whatsAppComposer = current.copy(
                    customerPhone = phone,
                    phoneValidationError = err,
                    errorMessage = null
                )
            )
        }
    }

    fun updateComposerMessage(message: String) {
        val current = _uiState.value.whatsAppComposer ?: return
        if (current.activeLog != null) return
        _uiState.update {
            it.copy(whatsAppComposer = current.copy(messageText = message, errorMessage = null))
        }
    }

    fun prepareAndOpenWhatsApp() {
        val businessId = boundUser?.businessId ?: return
        val current = _uiState.value.whatsAppComposer ?: return
        val trimmedMessage = current.messageText.trim()
        if (trimmedMessage.isEmpty()) {
            _uiState.update { it.copy(whatsAppComposer = current.copy(errorMessage = "Isi pesan tidak boleh kosong.")) }
            return
        }
        val phoneCheck = WhatsAppPhoneFormatter.normalizeAndValidate(current.customerPhone)
        if (phoneCheck is WhatsAppPhoneFormatter.ValidationResult.Invalid) {
            _uiState.update {
                it.copy(
                    whatsAppComposer = current.copy(
                        phoneValidationError = phoneCheck.reason,
                        errorMessage = phoneCheck.reason
                    )
                )
            }
            return
        }

        viewModelScope.launch {
            _uiState.update { it.copy(whatsAppComposer = current.copy(isSubmitting = true, errorMessage = null, infoMessage = null)) }
            val preparedLog = current.activeLog ?: when (
                val prep = communicationRepository.prepareCommunication(
                    businessId = businessId,
                    customerId = current.customerId,
                    messageTemplateId = current.selectedTemplateId,
                    category = MessageCategory.OPERATIONAL,
                    renderedMessage = trimmedMessage,
                    channel = CommunicationChannel.WHATSAPP
                )
            ) {
                is CommunicationMutationResult.Success -> prep.log
                is CommunicationMutationResult.MarketingConsentRequired -> {
                    _uiState.update {
                        it.copy(whatsAppComposer = current.copy(isSubmitting = false, errorMessage = prep.message))
                    }
                    return@launch
                }
                is CommunicationMutationResult.InvalidInput -> {
                    _uiState.update {
                        it.copy(whatsAppComposer = current.copy(isSubmitting = false, errorMessage = prep.message))
                    }
                    return@launch
                }
                else -> {
                    _uiState.update {
                        it.copy(whatsAppComposer = current.copy(isSubmitting = false, errorMessage = "Gagal menyiapkan log komunikasi."))
                    }
                    return@launch
                }
            }

            when (val launchResult = whatsAppIntentLauncher.openWhatsApp(current.customerPhone, preparedLog.messageSnapshot)) {
                is WhatsAppLaunchResult.Opened -> {
                    val openedRes = communicationRepository.markOpened(
                        businessId = businessId,
                        communicationLogId = preparedLog.id,
                        reminderInstanceId = current.reminderInstanceId
                    )
                    val updatedLog = (openedRes as? CommunicationMutationResult.Success)?.log ?: preparedLog
                    _uiState.update {
                        it.copy(
                            whatsAppComposer = current.copy(
                                activeLog = updatedLog,
                                isSubmitting = false,
                                isWhatsAppMissing = false,
                                infoMessage = "WhatsApp dibuka untuk ${launchResult.normalizedPhone}. Konfirmasikan di bawah setelah pesan benar-benar Anda kirim."
                            )
                        )
                    }
                    loadHistory(businessId, reset = true)
                }
                is WhatsAppLaunchResult.WhatsAppNotInstalled -> {
                    _uiState.update {
                        it.copy(
                            whatsAppComposer = current.copy(
                                activeLog = preparedLog,
                                isSubmitting = false,
                                isWhatsAppMissing = true,
                                errorMessage = launchResult.message
                            )
                        )
                    }
                    loadHistory(businessId, reset = true)
                }
                is WhatsAppLaunchResult.InvalidPhone -> {
                    _uiState.update {
                        it.copy(
                            whatsAppComposer = current.copy(
                                activeLog = preparedLog,
                                isSubmitting = false,
                                phoneValidationError = launchResult.reason,
                                errorMessage = launchResult.reason
                            )
                        )
                    }
                    loadHistory(businessId, reset = true)
                }
                is WhatsAppLaunchResult.LaunchFailed -> {
                    _uiState.update {
                        it.copy(
                            whatsAppComposer = current.copy(
                                activeLog = preparedLog,
                                isSubmitting = false,
                                isWhatsAppMissing = true,
                                errorMessage = launchResult.message
                            )
                        )
                    }
                    loadHistory(businessId, reset = true)
                }
            }
        }
    }

    fun copyComposerMessage() {
        val current = _uiState.value.whatsAppComposer ?: return
        val copied = whatsAppIntentLauncher.copyMessageToClipboard(
            current.activeLog?.messageSnapshot ?: current.messageText
        )
        _uiState.update {
            it.copy(
                whatsAppComposer = current.copy(
                    infoMessage = if (copied) "Pesan berhasil disalin ke clipboard." else "Gagal menyalin pesan."
                )
            )
        }
    }

    fun confirmWhatsAppSent() {
        val businessId = boundUser?.businessId ?: return
        val log = _uiState.value.whatsAppComposer?.activeLog ?: return
        viewModelScope.launch {
            when (communicationRepository.confirmSent(businessId, log.id)) {
                is CommunicationMutationResult.Success -> {
                    _uiState.update {
                        it.copy(
                            whatsAppComposer = null,
                            feedbackMessage = "Pengiriman pesan dikonfirmasi terkirim.",
                            isFeedbackError = false
                        )
                    }
                    loadHistory(businessId, reset = true)
                }
                is CommunicationMutationResult.InvalidStateTransition -> {
                    _uiState.update { state ->
                        state.whatsAppComposer?.let { c ->
                            state.copy(
                                whatsAppComposer = c.copy(
                                    errorMessage = "Buka WhatsApp terlebih dahulu sebelum menandai terkirim."
                                )
                            )
                        } ?: state
                    }
                }
                else -> {
                    _uiState.update { state ->
                        state.whatsAppComposer?.let { c ->
                            state.copy(whatsAppComposer = c.copy(errorMessage = "Gagal mengonfirmasi pengiriman."))
                        } ?: state
                    }
                }
            }
        }
    }

    fun cancelWhatsAppCommunication() {
        val businessId = boundUser?.businessId ?: return
        val log = _uiState.value.whatsAppComposer?.activeLog
        if (log == null) {
            _uiState.update { it.copy(whatsAppComposer = null) }
            return
        }
        viewModelScope.launch {
            communicationRepository.cancelCommunication(businessId, log.id)
            _uiState.update {
                it.copy(
                    whatsAppComposer = null,
                    feedbackMessage = "Pengiriman pesan dibatalkan.",
                    isFeedbackError = false
                )
            }
            loadHistory(businessId, reset = true)
        }
    }

    fun closeWhatsAppComposer() {
        _uiState.update { it.copy(whatsAppComposer = null) }
    }

    // History
    fun setHistoryStatusFilter(status: CommunicationLogStatus?) {
        _uiState.update { it.copy(historyStatusFilter = status) }
        boundUser?.businessId?.let { loadHistory(it, reset = true) }
    }

    fun loadMoreHistory() {
        boundUser?.businessId?.let { loadHistory(it, reset = false) }
    }

    private fun loadHistory(businessId: String, reset: Boolean) {
        viewModelScope.launch {
            val offset = if (reset) 0 else _uiState.value.history.size
            val statusFilter = _uiState.value.historyStatusFilter
            val res = communicationRepository.listHistory(
                businessId = businessId,
                customerId = null,
                status = statusFilter,
                limit = PAGE_SIZE,
                offset = offset
            )
            _uiState.update { state ->
                when (res) {
                    is CommunicationQueryResult.Success -> {
                        val merged = if (reset) res.data else state.history + res.data
                        state.copy(
                            isLoading = false,
                            history = merged,
                            hasMoreHistory = res.data.size >= PAGE_SIZE
                        )
                    }
                    is CommunicationQueryResult.DatabaseError -> state.copy(
                        isLoading = false,
                        feedbackMessage = res.message,
                        isFeedbackError = true
                    )
                    else -> state.copy(isLoading = false)
                }
            }
        }
    }

    private fun isActiveOwner(): Boolean {
        val user = boundUser ?: return false
        return user.role == UserRole.OWNER && user.status == UserStatus.ACTIVE
    }

    companion object {
        private const val PAGE_SIZE = 30
    }
}

class ReminderNotificationViewModelFactory(
    private val reminderRepository: ReminderRepository,
    private val notificationRepository: NotificationRepository,
    private val messageTemplateRepository: MessageTemplateRepository,
    private val communicationRepository: CommunicationRepository,
    private val localNotificationDispatcher: LocalNotificationDispatcher,
    private val whatsAppIntentLauncher: WhatsAppIntentLauncher,
    private val reminderScheduler: ReminderScheduler
) : ViewModelProvider.Factory {
    @Suppress("UNCHECKED_CAST")
    override fun <T : ViewModel> create(modelClass: Class<T>): T {
        return ReminderNotificationViewModel(
            reminderRepository = reminderRepository,
            notificationRepository = notificationRepository,
            messageTemplateRepository = messageTemplateRepository,
            communicationRepository = communicationRepository,
            localNotificationDispatcher = localNotificationDispatcher,
            whatsAppIntentLauncher = whatsAppIntentLauncher,
            reminderScheduler = reminderScheduler
        ) as T
    }
}
