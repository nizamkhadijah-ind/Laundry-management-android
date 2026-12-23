package com.nizamkhadijah.laundrymanagement.data.local.entity

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey

/**
 * Authoritative Room ledger for manual encrypted FULL BACKUP executions (M6-01 / G21).
 *
 * Lifecycle invariant enforced by SQLite triggers:
 * - A job row is persisted as `RUNNING` **before** SQLite snapshot capture so the snapshotted
 *   database inside `.zmbk` records `status = 'RUNNING'` for `id == manifest.backupId`.
 * - Direct `INSERT` of `COMPLETED` is strictly blocked.
 * - Only `RUNNING -> COMPLETED | FAILED | CANCELLED` transitions are permitted.
 * - `COMPLETED` requires `archive_size_bytes > 0` and an explicit `saf_verification_status`.
 * - Rows are append/state-machine ledger records and cannot be deleted.
 */
@Entity(
    tableName = "backup_jobs",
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
            childColumns = ["business_id", "created_by_user_id"],
            onDelete = ForeignKey.RESTRICT,
            onUpdate = ForeignKey.NO_ACTION
        )
    ],
    indices = [
        Index(
            name = "ux_g21_backup_jobs_business_id_id",
            value = ["business_id", "id"],
            unique = true
        ),
        Index(
            name = "idx_g21_backup_jobs_business_started",
            value = ["business_id", "started_at_utc"],
            unique = false
        ),
        Index(
            name = "idx_g21_backup_jobs_status_started",
            value = ["status", "started_at_utc"],
            unique = false
        ),
        Index(
            name = "idx_g21_backup_jobs_created_by",
            value = ["business_id", "created_by_user_id"],
            unique = false
        )
    ]
)
data class BackupJobEntity(
    @PrimaryKey
    @ColumnInfo(name = "id")
    val id: String,
    @ColumnInfo(name = "business_id")
    val businessId: String,
    @ColumnInfo(name = "created_by_user_id")
    val createdByUserId: String? = null,
    @ColumnInfo(name = "backup_type")
    val backupType: String = BACKUP_TYPE_MANUAL,
    @ColumnInfo(name = "backup_scope")
    val backupScope: String = BACKUP_SCOPE_FULL,
    @ColumnInfo(name = "status")
    val status: String,
    @ColumnInfo(name = "started_at_utc")
    val startedAtUtc: Long,
    @ColumnInfo(name = "finished_at_utc")
    val finishedAtUtc: Long? = null,
    @ColumnInfo(name = "schema_version")
    val schemaVersion: Int,
    @ColumnInfo(name = "attachment_count")
    val attachmentCount: Int = 0,
    @ColumnInfo(name = "archive_size_bytes")
    val archiveSizeBytes: Long = 0L,
    @ColumnInfo(name = "saf_verification_status")
    val safVerificationStatus: String? = null,
    @ColumnInfo(name = "error_summary")
    val errorSummary: String? = null,
    @ColumnInfo(name = "created_at")
    val createdAt: Long
) {
    companion object {
        const val BACKUP_TYPE_MANUAL = "MANUAL"
        const val BACKUP_SCOPE_FULL = "FULL"
    }
}
