package com.nizamkhadijah.laundrymanagement.data.local.entity

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey

@Entity(
    tableName = "production_stages",
    foreignKeys = [
        ForeignKey(
            entity = BusinessEntity::class,
            parentColumns = ["id"],
            childColumns = ["business_id"],
            onDelete = ForeignKey.RESTRICT,
            onUpdate = ForeignKey.NO_ACTION
        ),
        ForeignKey(
            entity = ProductionWorkflowEntity::class,
            parentColumns = ["business_id", "id"],
            childColumns = ["business_id", "workflow_id"],
            onDelete = ForeignKey.RESTRICT,
            onUpdate = ForeignKey.NO_ACTION
        )
    ],
    indices = [
        Index(
            name = "ux_c2_stages_business_id_id",
            value = ["business_id", "id"],
            unique = true
        ),
        Index(
            name = "ux_c2_stages_business_workflow_id",
            value = ["business_id", "workflow_id", "id"],
            unique = true
        ),
        Index(
            name = "ux_c2_stages_workflow_stage_code",
            value = ["business_id", "workflow_id", "stage_code"],
            unique = true
        ),
        Index(
            name = "ux_c2_stages_workflow_sequence",
            value = ["business_id", "workflow_id", "sequence_number"],
            unique = true
        )
    ]
)
data class ProductionStageEntity(
    @PrimaryKey
    @ColumnInfo(name = "id")
    val id: String,
    @ColumnInfo(name = "business_id")
    val businessId: String,
    @ColumnInfo(name = "workflow_id")
    val workflowId: String,
    @ColumnInfo(name = "stage_code")
    val stageCode: String,
    @ColumnInfo(name = "stage_name")
    val stageName: String,
    @ColumnInfo(name = "sequence_number")
    val sequenceNumber: Long,
    @ColumnInfo(name = "is_required")
    val isRequired: Int,
    @ColumnInfo(name = "is_active")
    val isActive: Int,
    @ColumnInfo(name = "created_at")
    val createdAt: Long
)
