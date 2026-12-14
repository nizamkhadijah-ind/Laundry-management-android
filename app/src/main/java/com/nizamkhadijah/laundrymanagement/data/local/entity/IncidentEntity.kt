package com.nizamkhadijah.laundrymanagement.data.local.entity

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey

@Entity(
    tableName = "incidents",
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
            parentColumns = ["business_id", "order_id", "id"],
            childColumns = ["business_id", "order_id", "order_item_id"],
            onDelete = ForeignKey.RESTRICT,
            onUpdate = ForeignKey.NO_ACTION
        ),
        ForeignKey(
            entity = UserEntity::class,
            parentColumns = ["business_id", "id"],
            childColumns = ["business_id", "reported_by_user_id"],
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
            childColumns = ["business_id", "resolved_by_user_id"],
            onDelete = ForeignKey.RESTRICT,
            onUpdate = ForeignKey.NO_ACTION
        )
    ],
    indices = [
        Index(
            name = "ux_c13_incidents_business_id_id",
            value = ["business_id", "id"],
            unique = true
        ),
        Index(
            name = "ux_c13_incidents_order_id_id",
            value = ["business_id", "order_id", "id"],
            unique = true
        ),
        Index(
            name = "ux_c13_incidents_incident_number",
            value = ["business_id", "incident_number"],
            unique = true
        ),
        Index(
            name = "ux_c13_incidents_idempotency_key",
            value = ["business_id", "idempotency_key"],
            unique = true
        ),
        Index(
            name = "idx_c13_incidents_order_item",
            value = ["business_id", "order_id", "order_item_id"]
        ),
        Index(
            name = "idx_c13_incidents_queue",
            value = ["business_id", "status", "severity", "created_at"]
        ),
        Index(
            name = "idx_c13_incidents_order_status",
            value = ["business_id", "order_id", "status"]
        ),
        Index(
            name = "idx_c13_incidents_reported_by",
            value = ["business_id", "reported_by_user_id"]
        ),
        Index(
            name = "idx_c13_incidents_assigned_to",
            value = ["business_id", "assigned_to_user_id"]
        ),
        Index(
            name = "idx_c13_incidents_resolved_by",
            value = ["business_id", "resolved_by_user_id"]
        )
    ]
)
data class IncidentEntity(
    @PrimaryKey
    @ColumnInfo(name = "id")
    val id: String,
    @ColumnInfo(name = "business_id")
    val businessId: String,
    @ColumnInfo(name = "order_id")
    val orderId: String,
    @ColumnInfo(name = "order_item_id")
    val orderItemId: String? = null,
    @ColumnInfo(name = "incident_number")
    val incidentNumber: String,
    @ColumnInfo(name = "idempotency_key")
    val idempotencyKey: String,
    @ColumnInfo(name = "payload_hash")
    val payloadHash: String,
    @ColumnInfo(name = "incident_type")
    val incidentType: String,
    @ColumnInfo(name = "severity")
    val severity: String,
    @ColumnInfo(name = "description")
    val description: String,
    @ColumnInfo(name = "reported_by_user_id")
    val reportedByUserId: String,
    @ColumnInfo(name = "assigned_to_user_id")
    val assignedToUserId: String? = null,
    @ColumnInfo(name = "status")
    val status: String,
    @ColumnInfo(name = "resolution_summary")
    val resolutionSummary: String? = null,
    @ColumnInfo(name = "resolved_by_user_id")
    val resolvedByUserId: String? = null,
    @ColumnInfo(name = "resolved_at")
    val resolvedAt: Long? = null,
    @ColumnInfo(name = "created_at")
    val createdAt: Long,
    @ColumnInfo(name = "updated_at")
    val updatedAt: Long
)
