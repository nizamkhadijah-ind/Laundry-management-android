package com.nizamkhadijah.laundrymanagement.data.local.entity

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey

@Entity(
    tableName = "audit_logs",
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
            childColumns = ["business_id", "actor_user_id"],
            onDelete = ForeignKey.RESTRICT,
            onUpdate = ForeignKey.NO_ACTION
        )
    ],
    indices = [
        Index(value = ["business_id", "id"], unique = true),
        Index(value = ["business_id", "created_at", "id"]),
        Index(value = ["business_id", "entity_type", "entity_id", "created_at", "id"]),
        Index(value = ["business_id", "actor_user_id", "created_at", "id"])
    ]
)
data class AuditLogEntity(
    @PrimaryKey
    @ColumnInfo(name = "id")
    val id: String,
    @ColumnInfo(name = "business_id")
    val businessId: String,
    @ColumnInfo(name = "actor_user_id")
    val actorUserId: String? = null,
    @ColumnInfo(name = "actor_type")
    val actorType: String,
    @ColumnInfo(name = "action")
    val action: String,
    @ColumnInfo(name = "entity_type")
    val entityType: String,
    @ColumnInfo(name = "entity_id")
    val entityId: String,
    @ColumnInfo(name = "before_data")
    val beforeData: String? = null,
    @ColumnInfo(name = "after_data")
    val afterData: String? = null,
    @ColumnInfo(name = "reason")
    val reason: String? = null,
    @ColumnInfo(name = "device_id")
    val deviceId: String? = null,
    @ColumnInfo(name = "correlation_id")
    val correlationId: String? = null,
    @ColumnInfo(name = "created_at")
    val createdAt: Long
)
