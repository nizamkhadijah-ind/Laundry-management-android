package com.nizamkhadijah.laundrymanagement.data.local.entity

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey

@Entity(
    tableName = "business_settings",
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
            childColumns = ["business_id", "updated_by_user_id"],
            onDelete = ForeignKey.RESTRICT,
            onUpdate = ForeignKey.NO_ACTION
        )
    ],
    indices = [
        Index(
            name = "ux_g1_business_settings_business_id_id",
            value = ["business_id", "id"],
            unique = true
        ),
        Index(
            name = "ux_g1_business_settings_business_key",
            value = ["business_id", "setting_key"],
            unique = true
        ),
        Index(
            name = "idx_g1_business_settings_updated_by",
            value = ["business_id", "updated_by_user_id"],
            unique = false
        )
    ]
)
data class BusinessSettingEntity(
    @PrimaryKey
    @ColumnInfo(name = "id")
    val id: String,
    @ColumnInfo(name = "business_id")
    val businessId: String,
    @ColumnInfo(name = "setting_key")
    val settingKey: String,
    @ColumnInfo(name = "setting_value")
    val settingValue: String,
    @ColumnInfo(name = "value_type")
    val valueType: String,
    @ColumnInfo(name = "updated_by_user_id")
    val updatedByUserId: String? = null,
    @ColumnInfo(name = "updated_at")
    val updatedAt: Long
)
