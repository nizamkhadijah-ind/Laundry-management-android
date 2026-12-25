package com.nizamkhadijah.laundrymanagement.data.reminder

import android.Manifest
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import com.nizamkhadijah.laundrymanagement.MainActivity
import com.nizamkhadijah.laundrymanagement.R
import com.nizamkhadijah.laundrymanagement.domain.model.NotificationDeliveryStatus
import com.nizamkhadijah.laundrymanagement.domain.model.NotificationErrorCodes
import com.nizamkhadijah.laundrymanagement.domain.model.NotificationPriority
import com.nizamkhadijah.laundrymanagement.domain.reminder.LocalNotificationDispatchOutcome
import com.nizamkhadijah.laundrymanagement.domain.reminder.LocalNotificationDispatcher

/**
 * Android local notification dispatcher that reports honest delivery states
 * without falsely claiming OS delivery when permissions or channels block posting.
 */
class AndroidLocalNotificationDispatcher(
    private val context: Context
) : LocalNotificationDispatcher {

    private val notificationManager: NotificationManager by lazy {
        context.getSystemService(NotificationManager::class.java)
    }

    private val managerCompat: NotificationManagerCompat by lazy {
        NotificationManagerCompat.from(context)
    }

    override fun ensureChannel() {
        val channel = NotificationChannel(
            CHANNEL_ID,
            context.getString(R.string.notification_channel_reminders_name),
            NotificationManager.IMPORTANCE_DEFAULT
        ).apply {
            description = context.getString(R.string.notification_channel_reminders_desc)
            setShowBadge(true)
        }
        notificationManager.createNotificationChannel(channel)
    }

    override fun hasNotificationPermission(): Boolean {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            ContextCompat.checkSelfPermission(
                context,
                Manifest.permission.POST_NOTIFICATIONS
            ) == PackageManager.PERMISSION_GRANTED
        } else {
            true
        }
    }

    override fun areNotificationsEnabled(): Boolean {
        return managerCompat.areNotificationsEnabled()
    }

    override fun dispatch(
        notificationId: String,
        title: String,
        message: String,
        priority: NotificationPriority,
        nowUtcMillis: Long
    ): LocalNotificationDispatchOutcome {
        ensureChannel()

        if (!hasNotificationPermission()) {
            return LocalNotificationDispatchOutcome(
                status = NotificationDeliveryStatus.FAILED,
                deliveredAtUtc = null,
                errorCode = NotificationErrorCodes.PERMISSION_DENIED
            )
        }
        if (!areNotificationsEnabled()) {
            return LocalNotificationDispatchOutcome(
                status = NotificationDeliveryStatus.FAILED,
                deliveredAtUtc = null,
                errorCode = NotificationErrorCodes.NOTIFICATIONS_DISABLED
            )
        }
        val channel = notificationManager.getNotificationChannel(CHANNEL_ID)
        if (channel != null && channel.importance == NotificationManager.IMPORTANCE_NONE) {
            return LocalNotificationDispatchOutcome(
                status = NotificationDeliveryStatus.FAILED,
                deliveredAtUtc = null,
                errorCode = NotificationErrorCodes.CHANNEL_DISABLED
            )
        }

        val compatPriority = when (priority) {
            NotificationPriority.LOW -> NotificationCompat.PRIORITY_LOW
            NotificationPriority.NORMAL -> NotificationCompat.PRIORITY_DEFAULT
            NotificationPriority.HIGH, NotificationPriority.CRITICAL -> NotificationCompat.PRIORITY_HIGH
        }

        val tapIntent = Intent(context, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
            putExtra(EXTRA_OPEN_NOTIFICATIONS, true)
            putExtra(EXTRA_NOTIFICATION_ID, notificationId)
        }
        val pendingIntent = PendingIntent.getActivity(
            context,
            notificationId.hashCode(),
            tapIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        return try {
            val built = NotificationCompat.Builder(context, CHANNEL_ID)
                .setSmallIcon(R.mipmap.ic_launcher)
                .setContentTitle(title)
                .setContentText(message)
                .setStyle(NotificationCompat.BigTextStyle().bigText(message))
                .setPriority(compatPriority)
                .setAutoCancel(true)
                .setContentIntent(pendingIntent)
                .build()

            val osNotificationId = notificationId.hashCode() and 0x7FFFFFFF
            managerCompat.notify(osNotificationId, built)
            LocalNotificationDispatchOutcome(
                status = NotificationDeliveryStatus.DELIVERED,
                deliveredAtUtc = nowUtcMillis,
                errorCode = null
            )
        } catch (_: SecurityException) {
            LocalNotificationDispatchOutcome(
                status = NotificationDeliveryStatus.FAILED,
                deliveredAtUtc = null,
                errorCode = NotificationErrorCodes.PERMISSION_DENIED
            )
        } catch (_: Exception) {
            LocalNotificationDispatchOutcome(
                status = NotificationDeliveryStatus.FAILED,
                deliveredAtUtc = null,
                errorCode = NotificationErrorCodes.NOTIFY_EXCEPTION
            )
        }
    }

    companion object {
        const val CHANNEL_ID = "zamira_reminders"
        const val EXTRA_OPEN_NOTIFICATIONS = "extra_open_notifications"
        const val EXTRA_NOTIFICATION_ID = "extra_notification_id"
    }
}
