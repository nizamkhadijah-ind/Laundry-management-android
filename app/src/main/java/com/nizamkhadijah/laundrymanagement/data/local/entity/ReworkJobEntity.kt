package com.nizamkhadijah.laundrymanagement.data.local.entity

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey

@Entity(
    tableName = "rework_jobs",
    foreignKeys = [
        ForeignKey(
            entity = BusinessEntity::class,
            parentColumns = ["id"],
            childColumns = ["business_id"],
            onDelete = ForeignKey.RESTRICT,
            onUpdate = ForeignKey.NO_ACTION
        ),
        ForeignKey(
            entity = OrderItemEntity::class,
            parentColumns = ["business_id", "order_id", "id"],
            childColumns = ["business_id", "order_id", "order_item_id"],
            onDelete = ForeignKey.RESTRICT,
            onUpdate = ForeignKey.NO_ACTION
        ),
        ForeignKey(
            entity = IncidentEntity::class,
            parentColumns = ["business_id", "order_id", "id"],
            childColumns = ["business_id", "order_id", "incident_id"],
            onDelete = ForeignKey.RESTRICT,
            onUpdate = ForeignKey.NO_ACTION
        ),
        ForeignKey(
            entity = QualityCheckEntity::class,
            parentColumns = ["business_id", "order_id", "order_item_id", "id"],
            childColumns = ["business_id", "order_id", "order_item_id", "source_quality_check_id"],
            onDelete = ForeignKey.RESTRICT,
            onUpdate = ForeignKey.NO_ACTION
        ),
        ForeignKey(
            entity = UserEntity::class,
            parentColumns = ["business_id", "id"],
            childColumns = ["business_id", "assigned_to_user_id"],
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
            name = "ux_c15_rework_jobs_business_id_id",
            value = ["business_id", "id"],
            unique = true
        ),
        Index(
            name = "ux_c15_rework_jobs_idempotency_key",
            value = ["business_id", "idempotency_key"],
            unique = true
        ),
        Index(
            name = "idx_c15_rework_jobs_item_status",
            value = ["business_id", "order_item_id", "status"]
        ),
        Index(
            name = "idx_c15_rework_jobs_order_item",
            value = ["business_id", "order_id", "order_item_id"]
        ),
        Index(
            name = "idx_c15_rework_jobs_incident",
            value = ["business_id", "order_id", "incident_id"]
        ),
        Index(
            name = "idx_c15_rework_jobs_source_qc",
            value = ["business_id", "order_id", "order_item_id", "source_quality_check_id"]
        ),
        Index(
            name = "idx_c15_rework_jobs_assigned_to",
            value = ["business_id", "assigned_to_user_id"]
        ),
        Index(
            name = "idx_c15_rework_jobs_created_by",
            value = ["business_id", "created_by_user_id"]
        )
    ]
)
data class ReworkJobEntity(
    @PrimaryKey
    @ColumnInfo(name = "id")
    val id: String,
    @ColumnInfo(name = "business_id")
    val businessId: String,
    @ColumnInfo(name = "order_id")
    val orderId: String,
    @ColumnInfo(name = "order_item_id")
    val orderItemId: String,
    @ColumnInfo(name = "incident_id")
    val incidentId: String? = null,
    @ColumnInfo(name = "source_quality_check_id")
    val sourceQualityCheckId: String? = null,
    @ColumnInfo(name = "idempotency_key")
    val idempotencyKey: String,
    @ColumnInfo(name = "payload_hash")
    val payloadHash: String,
    @ColumnInfo(name = "rework_type")
    val reworkType: String,
    @ColumnInfo(name = "description")
    val description: String,
    @ColumnInfo(name = "status")
    val status: String,
    @ColumnInfo(name = "assigned_to_user_id")
    val assignedToUserId: String? = null,
    @ColumnInfo(name = "created_by_user_id")
    val createdByUserId: String,
    @ColumnInfo(name = "completed_at")
    val completedAt: Long? = null,
    @ColumnInfo(name = "created_at")
    val createdAt: Long
)
