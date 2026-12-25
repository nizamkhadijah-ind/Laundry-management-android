package com.nizamkhadijah.laundrymanagement.domain.model

enum class NotificationType {
    ORDER,
    PAYMENT,
    REMINDER,
    SYSTEM,
    OTHER;

    companion object {
        fun fromStorage(value: String): NotificationType =
            entries.firstOrNull { it.name == value }
                ?: throw IllegalArgumentException("Tipe notifikasi tidak dikenali: $value")
    }
}

enum class NotificationPriority {
    LOW,
    NORMAL,
    HIGH,
    CRITICAL;

    companion object {
        fun fromStorage(value: String): NotificationPriority =
            entries.firstOrNull { it.name == value }
                ?: throw IllegalArgumentException("Prioritas notifikasi tidak dikenali: $value")
    }
}

enum class NotificationChannel {
    IN_APP,
    ANDROID_LOCAL,
    OTHER;

    companion object {
        fun fromStorage(value: String): NotificationChannel =
            entries.firstOrNull { it.name == value }
                ?: throw IllegalArgumentException("Kanal notifikasi tidak dikenali: $value")
    }
}

enum class NotificationDeliveryStatus {
    PENDING,
    DELIVERED,
    FAILED,
    UNKNOWN;

    companion object {
        fun fromStorage(value: String): NotificationDeliveryStatus =
            entries.firstOrNull { it.name == value }
                ?: throw IllegalArgumentException("Status pengiriman notifikasi tidak dikenali: $value")
    }
}

data class AppNotification(
    val id: String,
    val businessId: String,
    val userId: String?,
    val notificationType: NotificationType,
    val title: String,
    val message: String,
    val referenceType: String?,
    val referenceId: String?,
    val priority: NotificationPriority,
    val isRead: Boolean,
    val createdAt: Long,
    val readAt: Long?,
    val deliveryLogs: List<NotificationDeliveryLog> = emptyList()
)

data class NotificationDeliveryLog(
    val id: String,
    val businessId: String,
    val notificationId: String,
    val channel: NotificationChannel,
    val deliveryStatus: NotificationDeliveryStatus,
    val attemptedAt: Long?,
    val deliveredAt: Long?,
    val errorCode: String?
)

object NotificationErrorCodes {
    const val PERMISSION_DENIED = "POST_NOTIFICATIONS_DENIED"
    const val NOTIFICATIONS_DISABLED = "ANDROID_NOTIFICATIONS_DISABLED"
    const val CHANNEL_DISABLED = "NOTIFICATION_CHANNEL_DISABLED"
    const val NOTIFY_EXCEPTION = "ANDROID_NOTIFY_EXCEPTION"
    const val POST_UNVERIFIED = "ANDROID_POST_UNVERIFIED"
}

object NotificationReferenceTypes {
    const val ORDER = "ORDER"
    const val PAYMENT = "PAYMENT"
    const val RECEIVABLE = "RECEIVABLE"
    const val CUSTOMER_FOLLOW_UP = "CUSTOMER_FOLLOW_UP"
    const val REMINDER_INSTANCE = "REMINDER_INSTANCE"
}

sealed interface NotificationResult<out T> {
    data class Success<T>(val data: T) : NotificationResult<T>
    data object NotFound : NotificationResult<Nothing>
    data object UnauthenticatedSession : NotificationResult<Nothing>
    data object InvalidSession : NotificationResult<Nothing>
    data object ActorNotAuthorized : NotificationResult<Nothing>
    data object TenantMismatch : NotificationResult<Nothing>
    data class DatabaseError(val message: String, val cause: Throwable? = null) : NotificationResult<Nothing>
}
