package com.nizamkhadijah.laundrymanagement.domain.model

enum class ReminderTargetType {
    ORDER,
    PAYMENT,
    PICKUP,
    DELIVERY,
    OTHER;

    companion object {
        fun fromStorage(value: String): ReminderTargetType =
            entries.firstOrNull { it.name == value }
                ?: throw IllegalArgumentException("Target pengingat tidak dikenali: $value")
    }
}

enum class ReminderTriggerType {
    BEFORE_DUE,
    AFTER_DUE,
    STATUS_BASED,
    SCHEDULED;

    companion object {
        fun fromStorage(value: String): ReminderTriggerType =
            entries.firstOrNull { it.name == value }
                ?: throw IllegalArgumentException("Pemicu pengingat tidak dikenali: $value")
    }
}

enum class ReminderInstanceStatus {
    PENDING,
    SHOWN,
    DISMISSED,
    COMPLETED,
    CANCELLED;

    val isTerminal: Boolean
        get() = this == DISMISSED || this == COMPLETED || this == CANCELLED

    companion object {
        fun fromStorage(value: String): ReminderInstanceStatus =
            entries.firstOrNull { it.name == value }
                ?: throw IllegalArgumentException("Status pengingat tidak dikenali: $value")
    }
}

enum class ReminderDeliveryChannel {
    IN_APP,
    WHATSAPP_INTENT,
    OTHER;

    companion object {
        fun fromStorage(value: String): ReminderDeliveryChannel =
            entries.firstOrNull { it.name == value }
                ?: throw IllegalArgumentException("Kanal pengiriman pengingat tidak dikenali: $value")
    }
}

enum class ReminderDeliveryAttemptStatus {
    SUCCESS,
    FAILED,
    OPENED,
    UNKNOWN;

    companion object {
        fun fromStorage(value: String): ReminderDeliveryAttemptStatus =
            entries.firstOrNull { it.name == value }
                ?: throw IllegalArgumentException("Status percobaan pengingat tidak dikenali: $value")
    }
}

data class ReminderRule(
    val id: String,
    val businessId: String,
    val ruleCode: String,
    val ruleName: String,
    val targetType: ReminderTargetType,
    val triggerType: ReminderTriggerType,
    val delayMinutes: Long,
    val repeatIntervalMinutes: Long?,
    val maximumRepeats: Int?,
    val isEnabled: Boolean,
    val createdAt: Long,
    val updatedAt: Long
)

data class ReminderInstance(
    val id: String,
    val businessId: String,
    val reminderRuleId: String,
    val targetOrderId: String?,
    val targetPaymentId: String?,
    val targetEntityType: String?,
    val targetEntityId: String?,
    val scheduledAt: Long,
    val status: ReminderInstanceStatus,
    val repeatNumber: Int,
    val createdAt: Long
)

data class ReminderDeliveryAttempt(
    val id: String,
    val businessId: String,
    val reminderInstanceId: String,
    val deliveryChannel: ReminderDeliveryChannel,
    val attemptStatus: ReminderDeliveryAttemptStatus,
    val attemptedAt: Long,
    val errorCode: String?,
    val errorMessage: String?
)

/**
 * Enriched projection for UI display, backed strictly by real Room records.
 */
data class ReminderInstanceItem(
    val instance: ReminderInstance,
    val rule: ReminderRule,
    val title: String,
    val subtitle: String,
    val customerId: String?,
    val customerName: String?,
    val customerPhone: String?,
    val orderId: String?,
    val orderNumber: String?,
    val orderStatus: String?,
    val paymentId: String?,
    val paymentNumber: String?,
    val amountText: String?,
    val dueAtUtc: Long?,
    val deliveryAttempts: List<ReminderDeliveryAttempt> = emptyList()
)

data class ReminderEvaluationSummary(
    val rulesEvaluated: Int,
    val createdCount: Int,
    val shownCount: Int,
    val cancelledCount: Int,
    val notificationsCreated: Int,
    val localNotificationsDelivered: Int,
    val localNotificationsFailed: Int
)

object ReminderTargetEntityTypes {
    const val RECEIVABLE = "RECEIVABLE"
    const val CUSTOMER_FOLLOW_UP = "CUSTOMER_FOLLOW_UP"
    const val ORDER_PICKUP = "ORDER_PICKUP"
    const val ORDER_DELIVERY = "ORDER_DELIVERY"
}

/**
 * Single domain source of truth for valid [ReminderTargetType] and [ReminderTriggerType]
 * combinations based strictly on timestamp/status columns that actually exist in Room schema v16.
 *
 * Note on [ReminderTargetType.PAYMENT]:
 * The `payments` table has `received_at` and `payment_status`, and NO `due_date`/`scheduled_at`
 * column. Therefore `BEFORE_DUE` and `SCHEDULED` are rejected. `STATUS_BASED` is the primary
 * trigger for pending confirmations; `AFTER_DUE` remains permitted solely for compatibility with
 * the already-seeded default rule `PAYMENT_PENDING_FOLLOWUP` (evaluated as elapsed delay since
 * `received_at` while `PENDING`, never surfaced as a due date).
 */
object ReminderRuleCompatibility {
    private val supportedByTarget: Map<ReminderTargetType, List<ReminderTriggerType>> = mapOf(
        ReminderTargetType.ORDER to listOf(
            ReminderTriggerType.BEFORE_DUE,
            ReminderTriggerType.AFTER_DUE,
            ReminderTriggerType.STATUS_BASED,
            ReminderTriggerType.SCHEDULED
        ),
        ReminderTargetType.PAYMENT to listOf(
            ReminderTriggerType.STATUS_BASED,
            ReminderTriggerType.AFTER_DUE
        ),
        ReminderTargetType.PICKUP to listOf(
            ReminderTriggerType.STATUS_BASED
        ),
        ReminderTargetType.DELIVERY to listOf(
            ReminderTriggerType.BEFORE_DUE,
            ReminderTriggerType.AFTER_DUE,
            ReminderTriggerType.SCHEDULED
        ),
        ReminderTargetType.OTHER to listOf(
            ReminderTriggerType.BEFORE_DUE,
            ReminderTriggerType.AFTER_DUE,
            ReminderTriggerType.SCHEDULED,
            ReminderTriggerType.STATUS_BASED
        )
    )

    fun supportedTriggers(targetType: ReminderTargetType): List<ReminderTriggerType> =
        supportedByTarget[targetType].orEmpty()

    fun isSupported(targetType: ReminderTargetType, triggerType: ReminderTriggerType): Boolean =
        supportedByTarget[targetType]?.contains(triggerType) == true

    fun defaultTrigger(targetType: ReminderTargetType): ReminderTriggerType =
        when (targetType) {
            ReminderTargetType.ORDER -> ReminderTriggerType.AFTER_DUE
            ReminderTargetType.PAYMENT -> ReminderTriggerType.STATUS_BASED
            ReminderTargetType.PICKUP -> ReminderTriggerType.STATUS_BASED
            ReminderTargetType.DELIVERY -> ReminderTriggerType.SCHEDULED
            ReminderTargetType.OTHER -> ReminderTriggerType.AFTER_DUE
        }

    fun validationError(
        targetType: ReminderTargetType,
        triggerType: ReminderTriggerType
    ): String? {
        if (isSupported(targetType, triggerType)) return null
        val allowedLabel = supportedTriggers(targetType).joinToString(", ") { it.name }
        return when (targetType) {
            ReminderTargetType.PAYMENT ->
                "Pemicu ${triggerType.name} tidak didukung untuk target PAYMENT karena pembayaran tidak memiliki tanggal jatuh tempo/jadwal. Gunakan: $allowedLabel."
            ReminderTargetType.PICKUP ->
                "Pemicu ${triggerType.name} tidak didukung untuk target PICKUP karena pengambilan dievaluasi berdasarkan status siap diambil dan waktu selesai aktual. Gunakan: $allowedLabel."
            ReminderTargetType.DELIVERY ->
                "Pemicu ${triggerType.name} tidak didukung untuk target DELIVERY karena pengantaran dievaluasi berdasarkan target waktu (dueAt) tindak lanjut pengiriman. Gunakan: $allowedLabel."
            else ->
                "Kombinasi target ${targetType.name} dan pemicu ${triggerType.name} tidak didukung. Gunakan: $allowedLabel."
        }
    }
}

object DefaultReminderRules {
    data class Spec(
        val ruleCode: String,
        val ruleName: String,
        val targetType: ReminderTargetType,
        val triggerType: ReminderTriggerType,
        val delayMinutes: Long,
        val repeatIntervalMinutes: Long?,
        val maximumRepeats: Int?
    )

    val specs: List<Spec> = listOf(
        Spec(
            ruleCode = "ORDER_BEFORE_DUE_60M",
            ruleName = "Pesanan Hampir Jatuh Tempo",
            targetType = ReminderTargetType.ORDER,
            triggerType = ReminderTriggerType.BEFORE_DUE,
            delayMinutes = 60L,
            repeatIntervalMinutes = null,
            maximumRepeats = null
        ),
        Spec(
            ruleCode = "ORDER_OVERDUE",
            ruleName = "Pesanan Terlambat Selesai",
            targetType = ReminderTargetType.ORDER,
            triggerType = ReminderTriggerType.AFTER_DUE,
            delayMinutes = 0L,
            repeatIntervalMinutes = 180L,
            maximumRepeats = 3
        ),
        Spec(
            ruleCode = "ORDER_READY_UNCOLLECTED",
            ruleName = "Pesanan Siap Belum Diambil",
            targetType = ReminderTargetType.ORDER,
            triggerType = ReminderTriggerType.STATUS_BASED,
            delayMinutes = 1440L,
            repeatIntervalMinutes = 1440L,
            maximumRepeats = 3
        ),
        Spec(
            ruleCode = "PAYMENT_PENDING_FOLLOWUP",
            ruleName = "Pembayaran Menunggu Konfirmasi",
            targetType = ReminderTargetType.PAYMENT,
            triggerType = ReminderTriggerType.AFTER_DUE,
            delayMinutes = 30L,
            repeatIntervalMinutes = 120L,
            maximumRepeats = 2
        ),
        Spec(
            ruleCode = "PICKUP_READY_REMINDER",
            ruleName = "Pengingat Pengambilan Pelanggan",
            targetType = ReminderTargetType.PICKUP,
            triggerType = ReminderTriggerType.STATUS_BASED,
            delayMinutes = 180L,
            repeatIntervalMinutes = 1440L,
            maximumRepeats = 2
        ),
        Spec(
            ruleCode = "OTHER_RECEIVABLE_DUE",
            ruleName = "Piutang Jatuh Tempo",
            targetType = ReminderTargetType.OTHER,
            triggerType = ReminderTriggerType.AFTER_DUE,
            delayMinutes = 0L,
            repeatIntervalMinutes = 1440L,
            maximumRepeats = 3
        ),
        Spec(
            ruleCode = "OTHER_FOLLOWUP_DUE",
            ruleName = "Tindak Lanjut Pelanggan Jatuh Tempo",
            targetType = ReminderTargetType.OTHER,
            triggerType = ReminderTriggerType.SCHEDULED,
            delayMinutes = 0L,
            repeatIntervalMinutes = 720L,
            maximumRepeats = 2
        )
    )
}

sealed interface ReminderRuleMutationResult {
    data class Success(val rule: ReminderRule) : ReminderRuleMutationResult
    data class InvalidInput(val message: String) : ReminderRuleMutationResult
    data object DuplicateRuleCode : ReminderRuleMutationResult
    data object NotFound : ReminderRuleMutationResult
    data object UnauthenticatedSession : ReminderRuleMutationResult
    data object InvalidSession : ReminderRuleMutationResult
    data object ActorNotActiveOwner : ReminderRuleMutationResult
    data object TenantMismatch : ReminderRuleMutationResult
    data class DatabaseError(val message: String, val cause: Throwable? = null) : ReminderRuleMutationResult
}

sealed interface ReminderInstanceActionResult {
    data class Success(val instance: ReminderInstance) : ReminderInstanceActionResult
    data object InvalidStateTransition : ReminderInstanceActionResult
    data object NotFound : ReminderInstanceActionResult
    data object UnauthenticatedSession : ReminderInstanceActionResult
    data object InvalidSession : ReminderInstanceActionResult
    data object ActorNotAuthorized : ReminderInstanceActionResult
    data object TenantMismatch : ReminderInstanceActionResult
    data class DatabaseError(val message: String, val cause: Throwable? = null) : ReminderInstanceActionResult
}

sealed interface ReminderQueryResult<out T> {
    data class Success<T>(val data: T) : ReminderQueryResult<T>
    data object UnauthenticatedSession : ReminderQueryResult<Nothing>
    data object InvalidSession : ReminderQueryResult<Nothing>
    data object ActorNotAuthorized : ReminderQueryResult<Nothing>
    data object TenantMismatch : ReminderQueryResult<Nothing>
    data class DatabaseError(val message: String, val cause: Throwable? = null) : ReminderQueryResult<Nothing>
}
