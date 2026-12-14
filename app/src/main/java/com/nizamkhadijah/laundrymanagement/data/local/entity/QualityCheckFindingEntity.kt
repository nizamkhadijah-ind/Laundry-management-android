package com.nizamkhadijah.laundrymanagement.data.local.entity

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey

@Entity(
    tableName = "quality_check_findings",
    foreignKeys = [
        ForeignKey(
            entity = BusinessEntity::class,
            parentColumns = ["id"],
            childColumns = ["business_id"],
            onDelete = ForeignKey.RESTRICT,
            onUpdate = ForeignKey.NO_ACTION
        ),
        ForeignKey(
            entity = QualityCheckEntity::class,
            parentColumns = ["business_id", "id"],
            childColumns = ["business_id", "quality_check_id"],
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
            name = "ux_c8_qc_findings_business_id_id",
            value = ["business_id", "id"],
            unique = true
        ),
        Index(
            name = "idx_c8_qc_findings_qc_resolution",
            value = ["business_id", "quality_check_id", "resolution_status"]
        ),
        Index(
            name = "idx_c8_qc_findings_resolved_by",
            value = ["business_id", "resolved_by_user_id"]
        )
    ]
)
data class QualityCheckFindingEntity(
    @PrimaryKey
    @ColumnInfo(name = "id")
    val id: String,
    @ColumnInfo(name = "business_id")
    val businessId: String,
    @ColumnInfo(name = "quality_check_id")
    val qualityCheckId: String,
    @ColumnInfo(name = "finding_code")
    val findingCode: String,
    @ColumnInfo(name = "finding_type")
    val findingType: String,
    @ColumnInfo(name = "description")
    val description: String,
    @ColumnInfo(name = "severity")
    val severity: String,
    @ColumnInfo(name = "resolution_status")
    val resolutionStatus: String,
    @ColumnInfo(name = "resolution_notes")
    val resolutionNotes: String? = null,
    @ColumnInfo(name = "resolved_by_user_id")
    val resolvedByUserId: String? = null,
    @ColumnInfo(name = "resolved_at")
    val resolvedAt: Long? = null,
    @ColumnInfo(name = "created_at")
    val createdAt: Long
)
