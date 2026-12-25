package com.nizamkhadijah.laundrymanagement.domain.reminder

import com.nizamkhadijah.laundrymanagement.domain.model.AppNotification
import com.nizamkhadijah.laundrymanagement.domain.model.CommunicationChannel
import com.nizamkhadijah.laundrymanagement.domain.model.CommunicationLogItem
import com.nizamkhadijah.laundrymanagement.domain.model.CommunicationLogStatus
import com.nizamkhadijah.laundrymanagement.domain.model.CommunicationMutationResult
import com.nizamkhadijah.laundrymanagement.domain.model.CommunicationQueryResult
import com.nizamkhadijah.laundrymanagement.domain.model.MessageCategory
import com.nizamkhadijah.laundrymanagement.domain.model.MessageTemplate
import com.nizamkhadijah.laundrymanagement.domain.model.MessageTemplateMutationResult
import com.nizamkhadijah.laundrymanagement.domain.model.MessageTemplateStatus
import com.nizamkhadijah.laundrymanagement.domain.model.NotificationDeliveryStatus
import com.nizamkhadijah.laundrymanagement.domain.model.NotificationPriority
import com.nizamkhadijah.laundrymanagement.domain.model.NotificationResult
import com.nizamkhadijah.laundrymanagement.domain.model.ReminderEvaluationSummary
import com.nizamkhadijah.laundrymanagement.domain.model.ReminderInstanceActionResult
import com.nizamkhadijah.laundrymanagement.domain.model.ReminderInstanceItem
import com.nizamkhadijah.laundrymanagement.domain.model.ReminderInstanceStatus
import com.nizamkhadijah.laundrymanagement.domain.model.ReminderQueryResult
import com.nizamkhadijah.laundrymanagement.domain.model.ReminderRule
import com.nizamkhadijah.laundrymanagement.domain.model.ReminderRuleMutationResult
import com.nizamkhadijah.laundrymanagement.domain.model.ReminderTargetType
import com.nizamkhadijah.laundrymanagement.domain.model.ReminderTriggerType
import kotlinx.coroutines.flow.Flow

interface ReminderRepository {
    suspend fun listRules(businessId: String): ReminderQueryResult<List<ReminderRule>>

    suspend fun createRule(
        businessId: String,
        ruleCode: String,
        ruleName: String,
        targetType: ReminderTargetType,
        triggerType: ReminderTriggerType,
        delayMinutes: Long,
        repeatIntervalMinutes: Long?,
        maximumRepeats: Int?,
        isEnabled: Boolean = true
    ): ReminderRuleMutationResult

    suspend fun updateRule(
        businessId: String,
        ruleId: String,
        ruleName: String,
        triggerType: ReminderTriggerType,
        delayMinutes: Long,
        repeatIntervalMinutes: Long?,
        maximumRepeats: Int?,
        isEnabled: Boolean
    ): ReminderRuleMutationResult

    suspend fun setRuleEnabled(
        businessId: String,
        ruleId: String,
        isEnabled: Boolean
    ): ReminderRuleMutationResult

    suspend fun listReminderItems(
        businessId: String,
        status: ReminderInstanceStatus? = null,
        targetType: ReminderTargetType? = null,
        limit: Int = 50,
        offset: Int = 0
    ): ReminderQueryResult<List<ReminderInstanceItem>>

    suspend fun dismissReminder(
        businessId: String,
        instanceId: String
    ): ReminderInstanceActionResult

    suspend fun completeReminder(
        businessId: String,
        instanceId: String
    ): ReminderInstanceActionResult

    suspend fun evaluateNow(
        businessId: String,
        dispatchLocalNotifications: Boolean = true
    ): ReminderQueryResult<ReminderEvaluationSummary>
}

interface NotificationRepository {
    fun observeUnreadCount(businessId: String, userId: String): Flow<Int>

    suspend fun getUnreadCount(businessId: String): NotificationResult<Int>

    suspend fun listNotifications(
        businessId: String,
        onlyUnread: Boolean = false,
        limit: Int = 50,
        offset: Int = 0
    ): NotificationResult<List<AppNotification>>

    suspend fun markRead(
        businessId: String,
        notificationId: String
    ): NotificationResult<Boolean>

    suspend fun markAllRead(businessId: String): NotificationResult<Int>
}

interface MessageTemplateRepository {
    suspend fun listTemplates(
        businessId: String,
        onlyActive: Boolean = false,
        category: MessageCategory? = null
    ): CommunicationQueryResult<List<MessageTemplate>>

    suspend fun createTemplate(
        businessId: String,
        templateCode: String,
        templateName: String,
        category: MessageCategory,
        messageContent: String
    ): MessageTemplateMutationResult

    suspend fun updateTemplate(
        businessId: String,
        templateId: String,
        templateName: String,
        category: MessageCategory,
        messageContent: String,
        status: MessageTemplateStatus
    ): MessageTemplateMutationResult

    suspend fun setTemplateStatus(
        businessId: String,
        templateId: String,
        status: MessageTemplateStatus
    ): MessageTemplateMutationResult
}

interface CommunicationRepository {
    suspend fun prepareCommunication(
        businessId: String,
        customerId: String?,
        messageTemplateId: String?,
        category: MessageCategory,
        renderedMessage: String,
        channel: CommunicationChannel = CommunicationChannel.WHATSAPP
    ): CommunicationMutationResult

    suspend fun markOpened(
        businessId: String,
        communicationLogId: String,
        reminderInstanceId: String? = null
    ): CommunicationMutationResult

    suspend fun confirmSent(
        businessId: String,
        communicationLogId: String
    ): CommunicationMutationResult

    suspend fun cancelCommunication(
        businessId: String,
        communicationLogId: String
    ): CommunicationMutationResult

    suspend fun listHistory(
        businessId: String,
        customerId: String? = null,
        status: CommunicationLogStatus? = null,
        limit: Int = 50,
        offset: Int = 0
    ): CommunicationQueryResult<List<CommunicationLogItem>>

    suspend fun buildTemplateValuesForOrderOrCustomer(
        businessId: String,
        customerId: String?,
        orderId: String?,
        paymentId: String? = null
    ): CommunicationQueryResult<Map<String, String>>
}

data class LocalNotificationDispatchOutcome(
    val status: NotificationDeliveryStatus,
    val deliveredAtUtc: Long?,
    val errorCode: String?
)

interface LocalNotificationDispatcher {
    fun ensureChannel()

    fun hasNotificationPermission(): Boolean

    fun areNotificationsEnabled(): Boolean

    fun dispatch(
        notificationId: String,
        title: String,
        message: String,
        priority: NotificationPriority,
        nowUtcMillis: Long
    ): LocalNotificationDispatchOutcome
}

sealed interface WhatsAppLaunchResult {
    data class Opened(val normalizedPhone: String, val packageName: String?) : WhatsAppLaunchResult
    data class InvalidPhone(val reason: String) : WhatsAppLaunchResult
    data class WhatsAppNotInstalled(val message: String) : WhatsAppLaunchResult
    data class LaunchFailed(val message: String) : WhatsAppLaunchResult
}

interface WhatsAppIntentLauncher {
    fun openWhatsApp(rawPhone: String?, message: String): WhatsAppLaunchResult

    fun copyMessageToClipboard(message: String): Boolean
}
