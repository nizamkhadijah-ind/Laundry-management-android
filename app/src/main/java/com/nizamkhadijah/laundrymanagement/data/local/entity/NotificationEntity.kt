package com.nizamkhadijah.laundrymanagement.data.local.entity

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey

@Entity(
    tableName = "notifications",
    foreignKeys = [
        ForeignKey(
            entity = BusinessEntity::class,
            parentColumns = ["id"],
            childColumns = ["business_id"],
            onDelete = ForeignKey.RESTRICT,
            onUpdate = ForeignKey.NO_ACTION
        ),
        ForeignKey(
            entity = UserEntity::class,
            parentColumns = ["business_id", "id"],
            childColumns = ["business_id", "user_id"],
            onDelete = ForeignKey.RESTRICT,
            onUpdate = ForeignKey.NO_ACTION
        )
    ],
    indices = [
        Index(
            name = "ux_g10_notifications_business_id_id",
            value = ["business_id", "id"],
            unique = true
        ),
        Index(
            name = "ix_notifications_user_read_time",
            value = ["business_id", "user_id", "is_read", "created_at"]
        ),
        Index(
            name = "idx_g10_notifications_reference",
            value = ["business_id", "reference_type", "reference_id"]
        )
    ]
)
data class NotificationEntity(
    @PrimaryKey
    @ColumnInfo(name = "id")
    val id: String,
    @ColumnInfo(name = "business_id")
    val businessId: String,
    @ColumnInfo(name = "user_id")
    val userId: String? = null,
    @ColumnInfo(name = "notification_type")
    val notificationType: String,
    @ColumnInfo(name = "title")
    val title: String,
    @ColumnInfo(name = "message")
    val message: String,
    @ColumnInfo(name = "reference_type")
    val referenceType: String? = null,
    @ColumnInfo(name = "reference_id")
    val referenceId: String? = null,
    @ColumnInfo(name = "priority")
    val priority: String,
    @ColumnInfo(name = "is_read")
    val isRead: Int,
    @ColumnInfo(name = "created_at")
    val createdAt: Long,
    @ColumnInfo(name = "read_at")
    val readAt: Long? = null
)
