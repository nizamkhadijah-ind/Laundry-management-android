package com.nizamkhadijah.laundrymanagement.data.local.entity

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey

@Entity(
    tableName = "receipt_template_versions",
    foreignKeys = [
        ForeignKey(
            entity = ReceiptTemplateEntity::class,
            parentColumns = ["business_id", "id"],
            childColumns = ["business_id", "template_id"],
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
            name = "ux_g5_receipt_template_versions_business_id_id",
            value = ["business_id", "id"],
            unique = true
        ),
        Index(
            name = "ux_g5_receipt_template_versions_template_version",
            value = ["business_id", "template_id", "version_number"],
            unique = true
        ),
        Index(
            name = "idx_g5_receipt_template_versions_effective",
            value = ["business_id", "template_id", "effective_from", "effective_until"],
            unique = false
        ),
        Index(
            name = "idx_g5_receipt_template_versions_created_by",
            value = ["business_id", "created_by_user_id"],
            unique = false
        )
    ]
)
data class ReceiptTemplateVersionEntity(
    @PrimaryKey
    @ColumnInfo(name = "id")
    val id: String,
    @ColumnInfo(name = "business_id")
    val businessId: String,
    @ColumnInfo(name = "template_id")
    val templateId: String,
    @ColumnInfo(name = "version_number")
    val versionNumber: Long,
    @ColumnInfo(name = "template_config")
    val templateConfig: String,
    @ColumnInfo(name = "effective_from")
    val effectiveFrom: Long,
    @ColumnInfo(name = "effective_until")
    val effectiveUntil: Long? = null,
    @ColumnInfo(name = "created_by_user_id")
    val createdByUserId: String? = null,
    @ColumnInfo(name = "created_at")
    val createdAt: Long
)
