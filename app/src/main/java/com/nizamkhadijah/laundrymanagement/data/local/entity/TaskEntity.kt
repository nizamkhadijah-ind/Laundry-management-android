package com.nizamkhadijah.laundrymanagement.data.local.entity

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey

@Entity(
    tableName = "tasks",
    foreignKeys = [
        ForeignKey(
            entity = BusinessEntity::class,
            parentColumns = ["id"],
            childColumns = ["business_id"],
            onDelete = ForeignKey.RESTRICT,
            onUpdate = ForeignKey.NO_ACTION
        ),
        ForeignKey(
            entity = OrderEntity::class,
            parentColumns = ["business_id", "id"],
            childColumns = ["business_id", "order_id"],
            onDelete = ForeignKey.RESTRICT,
            onUpdate = ForeignKey.NO_ACTION
        ),
        ForeignKey(
            entity = OrderItemEntity::class,
            parentColumns = ["business_id", "id"],
            childColumns = ["business_id", "order_item_id"],
            onDelete = ForeignKey.RESTRICT,
            onUpdate = ForeignKey.NO_ACTION
        ),
        ForeignKey(
            entity = OrderItemProductionStageEntity::class,
            parentColumns = ["business_id", "id"],
            childColumns = ["business_id", "order_item_production_stage_id"],
            onDelete = ForeignKey.RESTRICT,
            onUpdate = ForeignKey.NO_ACTION
        ),
        ForeignKey(
            entity = IncidentEntity::class,
            parentColumns = ["business_id", "id"],
            childColumns = ["business_id", "incident_id"],
            onDelete = ForeignKey.RESTRICT,
            onUpdate = ForeignKey.NO_ACTION
        ),
        ForeignKey(
            entity = UserEntity::class,
            parentColumns = ["business_id", "id"],
            childColumns = ["business_id", "created_by_user_id"],
            onDelete = ForeignKey.RESTRICT,
            onUpdate = ForeignKey.NO_ACTION
        )
    ],
    indices = [
        Index(
            name = "ux_c5_tasks_business_id_id",
            value = ["business_id", "id"],
            unique = true
        ),
        Index(
            name = "ux_c5_tasks_idempotency_key",
            value = ["business_id", "idempotency_key"],
            unique = true
        ),
        Index(
            name = "idx_c5_tasks_status_due",
            value = ["business_id", "status", "due_at"]
        ),
        Index(
            name = "idx_c5_tasks_scope_status",
            value = ["business_id", "task_scope", "status"]
        ),
        Index(
            name = "idx_c5_tasks_order",
            value = ["business_id", "order_id"]
        ),
        Index(
            name = "idx_c5_tasks_order_item",
            value = ["business_id", "order_item_id"]
        ),
        Index(
            name = "idx_c5_tasks_stage",
            value = ["business_id", "order_item_production_stage_id"]
        ),
        Index(
            name = "idx_c5_tasks_incident",
            value = ["business_id", "incident_id"]
        ),
        Index(
            name = "idx_c5_tasks_created_by",
            value = ["business_id", "created_by_user_id"]
        )
    ]
)
data class TaskEntity(
    @PrimaryKey
    @ColumnInfo(name = "id")
    val id: String,
    @ColumnInfo(name = "business_id")
    val businessId: String,
    @ColumnInfo(name = "task_code")
    val taskCode: String,
    @ColumnInfo(name = "idempotency_key")
    val idempotencyKey: String,
    @ColumnInfo(name = "payload_hash")
    val payloadHash: String,
    @ColumnInfo(name = "title")
    val title: String,
    @ColumnInfo(name = "description")
    val description: String? = null,
    @ColumnInfo(name = "task_type")
    val taskType: String,
    @ColumnInfo(name = "task_scope")
    val taskScope: String,
    @ColumnInfo(name = "order_id")
    val orderId: String? = null,
    @ColumnInfo(name = "order_item_id")
    val orderItemId: String? = null,
    @ColumnInfo(name = "order_item_production_stage_id")
    val orderItemProductionStageId: String? = null,
    @ColumnInfo(name = "incident_id")
    val incidentId: String? = null,
    @ColumnInfo(name = "priority")
    val priority: String,
    @ColumnInfo(name = "status")
    val status: String,
    @ColumnInfo(name = "due_at")
    val dueAt: Long? = null,
    @ColumnInfo(name = "created_by_user_id")
    val createdByUserId: String? = null,
    @ColumnInfo(name = "completed_at")
    val completedAt: Long? = null,
    @ColumnInfo(name = "created_at")
    val createdAt: Long,
    @ColumnInfo(name = "updated_at")
    val updatedAt: Long
)
