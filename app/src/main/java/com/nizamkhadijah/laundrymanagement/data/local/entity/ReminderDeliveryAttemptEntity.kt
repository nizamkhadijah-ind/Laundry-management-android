package com.nizamkhadijah.laundrymanagement.data.local.entity

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey

@Entity(
    tableName = "reminder_delivery_attempts",
    foreignKeys = [
        ForeignKey(
            entity = ReminderInstanceEntity::class,
            parentColumns = ["business_id", "id"],
            childColumns = ["business_id", "reminder_instance_id"],
            onDelete = ForeignKey.RESTRICT,
            onUpdate = ForeignKey.NO_ACTION
        )
    ],
    indices = [
        Index(
            name = "ux_g9_reminder_delivery_attempts_business_id_id",
            value = ["business_id", "id"],
            unique = true
        ),
        Index(
            name = "idx_g9_reminder_delivery_attempts_instance",
            value = ["business_id", "reminder_instance_id", "attempted_at"]
        )
    ]
)
data class ReminderDeliveryAttemptEntity(
    @PrimaryKey
    @ColumnInfo(name = "id")
    val id: String,
    @ColumnInfo(name = "business_id")
    val businessId: String,
    @ColumnInfo(name = "reminder_instance_id")
    val reminderInstanceId: String,
    @ColumnInfo(name = "delivery_channel")
    val deliveryChannel: String,
    @ColumnInfo(name = "attempt_status")
    val attemptStatus: String,
    @ColumnInfo(name = "attempted_at")
    val attemptedAt: Long,
    @ColumnInfo(name = "error_code")
    val errorCode: String? = null,
    @ColumnInfo(name = "error_message")
    val errorMessage: String? = null
)
