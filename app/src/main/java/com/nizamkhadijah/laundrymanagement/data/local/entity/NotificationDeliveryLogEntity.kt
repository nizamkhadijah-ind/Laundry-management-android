package com.nizamkhadijah.laundrymanagement.data.local.entity

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey

@Entity(
    tableName = "notification_delivery_logs",
    foreignKeys = [
        ForeignKey(
            entity = NotificationEntity::class,
            parentColumns = ["business_id", "id"],
            childColumns = ["business_id", "notification_id"],
            onDelete = ForeignKey.RESTRICT,
            onUpdate = ForeignKey.NO_ACTION
        )
    ],
    indices = [
        Index(
            name = "ux_g11_notification_delivery_logs_business_id_id",
            value = ["business_id", "id"],
            unique = true
        ),
        Index(
            name = "idx_g11_notification_delivery_logs_notification",
            value = ["business_id", "notification_id", "channel"]
        )
    ]
)
data class NotificationDeliveryLogEntity(
    @PrimaryKey
    @ColumnInfo(name = "id")
    val id: String,
    @ColumnInfo(name = "business_id")
    val businessId: String,
    @ColumnInfo(name = "notification_id")
    val notificationId: String,
    @ColumnInfo(name = "channel")
    val channel: String,
    @ColumnInfo(name = "delivery_status")
    val deliveryStatus: String,
    @ColumnInfo(name = "attempted_at")
    val attemptedAt: Long? = null,
    @ColumnInfo(name = "delivered_at")
    val deliveredAt: Long? = null,
    @ColumnInfo(name = "error_code")
    val errorCode: String? = null
)
