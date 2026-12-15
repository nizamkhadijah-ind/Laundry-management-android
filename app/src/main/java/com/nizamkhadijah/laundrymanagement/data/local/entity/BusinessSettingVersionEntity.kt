package com.nizamkhadijah.laundrymanagement.data.local.entity

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey

@Entity(
    tableName = "business_setting_versions",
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
            childColumns = ["business_id", "changed_by_user_id"],
            onDelete = ForeignKey.RESTRICT,
            onUpdate = ForeignKey.NO_ACTION
        )
    ],
    indices = [
        Index(
            name = "ux_g2_business_setting_versions_business_id_id",
            value = ["business_id", "id"],
            unique = true
        ),
        Index(
            name = "ux_g2_business_setting_versions_key_version",
            value = ["business_id", "setting_key", "version_number"],
            unique = true
        ),
        Index(
            name = "idx_g2_business_setting_versions_effective",
            value = ["business_id", "setting_key", "effective_from"],
            unique = false
        ),
        Index(
            name = "idx_g2_business_setting_versions_changed_by",
            value = ["business_id", "changed_by_user_id"],
            unique = false
        )
    ]
)
data class BusinessSettingVersionEntity(
    @PrimaryKey
    @ColumnInfo(name = "id")
    val id: String,
    @ColumnInfo(name = "business_id")
    val businessId: String,
    @ColumnInfo(name = "setting_key")
    val settingKey: String,
    @ColumnInfo(name = "version_number")
    val versionNumber: Long,
    @ColumnInfo(name = "setting_value_snapshot")
    val settingValueSnapshot: String,
    @ColumnInfo(name = "effective_from")
    val effectiveFrom: Long,
    @ColumnInfo(name = "changed_by_user_id")
    val changedByUserId: String? = null,
    @ColumnInfo(name = "change_reason")
    val changeReason: String? = null,
    @ColumnInfo(name = "created_at")
    val createdAt: Long
)
