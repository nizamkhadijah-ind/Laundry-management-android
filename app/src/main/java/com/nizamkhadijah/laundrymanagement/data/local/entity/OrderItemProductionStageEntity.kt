package com.nizamkhadijah.laundrymanagement.data.local.entity

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey

@Entity(
    tableName = "order_item_production_stages",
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
            entity = ProductionStageEntity::class,
            parentColumns = ["business_id", "workflow_id", "id"],
            childColumns = ["business_id", "workflow_id", "production_stage_id"],
            onDelete = ForeignKey.RESTRICT,
            onUpdate = ForeignKey.NO_ACTION
        )
    ],
    indices = [
        Index(
            name = "ux_c3_order_item_stages_business_id_id",
            value = ["business_id", "id"],
            unique = true
        ),
        Index(
            name = "ux_c3_order_item_stages_order_item_id_id",
            value = ["business_id", "order_id", "order_item_id", "id"],
            unique = true
        ),
        Index(
            name = "ux_c3_order_item_stages_item_sequence",
            value = ["business_id", "order_item_id", "sequence_number"],
            unique = true
        ),
        Index(
            name = "idx_c3_order_item_stages_workflow_stage",
            value = ["business_id", "workflow_id", "production_stage_id"]
        ),
        Index(
            name = "idx_c3_order_item_stages_status",
            value = ["business_id", "status", "order_id", "order_item_id"]
        )
    ]
)
data class OrderItemProductionStageEntity(
    @PrimaryKey
    @ColumnInfo(name = "id")
    val id: String,
    @ColumnInfo(name = "business_id")
    val businessId: String,
    @ColumnInfo(name = "order_id")
    val orderId: String,
    @ColumnInfo(name = "order_item_id")
    val orderItemId: String,
    @ColumnInfo(name = "production_stage_id")
    val productionStageId: String,
    @ColumnInfo(name = "workflow_id")
    val workflowId: String,
    @ColumnInfo(name = "workflow_version")
    val workflowVersion: Long,
    @ColumnInfo(name = "stage_code_snapshot")
    val stageCodeSnapshot: String,
    @ColumnInfo(name = "stage_name_snapshot")
    val stageNameSnapshot: String,
    @ColumnInfo(name = "sequence_number")
    val sequenceNumber: Long,
    @ColumnInfo(name = "is_required_snapshot")
    val isRequiredSnapshot: Int,
    @ColumnInfo(name = "status")
    val status: String,
    @ColumnInfo(name = "started_at")
    val startedAt: Long? = null,
    @ColumnInfo(name = "completed_at")
    val completedAt: Long? = null,
    @ColumnInfo(name = "updated_at")
    val updatedAt: Long
)
