package com.nizamkhadijah.laundrymanagement.data.local.entity

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey

/**
 * Authoritative Room entity for G24 `export_jobs` (M6-04).
 */
@Entity(
    tableName = "export_jobs",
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
            childColumns = ["business_id", "requested_by_user_id"],
            onDelete = ForeignKey.RESTRICT,
            onUpdate = ForeignKey.NO_ACTION
        )
    ],
    indices = [
        Index(
            name = "ux_g24_export_jobs_business_id_id",
            value = ["business_id", "id"],
            unique = true
        ),
        Index(
            name = "idx_g24_export_jobs_business_created",
            value = ["business_id", "created_at"],
            unique = false
        ),
        Index(
            name = "idx_g24_export_jobs_status_created",
            value = ["status", "created_at"],
            unique = false
        ),
        Index(
            name = "idx_g24_export_jobs_requested_by",
            value = ["business_id", "requested_by_user_id"],
            unique = false
        )
    ]
)
data class ExportJobEntity(
    @PrimaryKey
    @ColumnInfo(name = "id")
    val id: String,
    @ColumnInfo(name = "business_id")
    val businessId: String,
    @ColumnInfo(name = "export_type")
    val exportType: String,
    @ColumnInfo(name = "file_format")
    val fileFormat: String,
    @ColumnInfo(name = "filter_snapshot")
    val filterSnapshot: String,
    @ColumnInfo(name = "status")
    val status: String,
    @ColumnInfo(name = "requested_by_user_id")
    val requestedByUserId: String,
    @ColumnInfo(name = "started_at_utc")
    val startedAtUtc: Long? = null,
    @ColumnInfo(name = "completed_at_utc")
    val completedAtUtc: Long? = null,
    @ColumnInfo(name = "created_at")
    val createdAt: Long
) {
    companion object {
        const val TYPE_CUSTOMERS = "CUSTOMERS"
        const val TYPE_ORDERS = "ORDERS"
        const val TYPE_PAYMENTS = "PAYMENTS"
        const val TYPE_REPORT = "REPORT"
        const val TYPE_INVENTORY = "INVENTORY"
        const val TYPE_FULL_DATA = "FULL_DATA"

        const val FORMAT_CSV = "CSV"
        const val FORMAT_XLSX = "XLSX"
        const val FORMAT_PDF = "PDF"

        const val STATUS_QUEUED = "QUEUED"
        const val STATUS_RUNNING = "RUNNING"
        const val STATUS_COMPLETED = "COMPLETED"
        const val STATUS_FAILED = "FAILED"
    }
}
