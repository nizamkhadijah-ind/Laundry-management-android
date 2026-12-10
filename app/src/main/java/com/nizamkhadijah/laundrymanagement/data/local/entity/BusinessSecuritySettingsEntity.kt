package com.nizamkhadijah.laundrymanagement.data.local.entity

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.PrimaryKey
import com.nizamkhadijah.laundrymanagement.domain.model.AutoLockDurationOption

@Entity(
    tableName = "business_security_settings",
    foreignKeys = [
        ForeignKey(
            entity = BusinessEntity::class,
            parentColumns = ["id"],
            childColumns = ["business_id"],
            onDelete = ForeignKey.RESTRICT
        )
    ]
)
data class BusinessSecuritySettingsEntity(
    @PrimaryKey
    @ColumnInfo(name = "business_id")
    val businessId: String,
    @ColumnInfo(name = "idle_timeout", defaultValue = "'FIVE_MINUTES'")
    val idleTimeout: String = AutoLockDurationOption.FIVE_MINUTES.name,
    @ColumnInfo(name = "background_timeout", defaultValue = "'FIVE_MINUTES'")
    val backgroundTimeout: String = AutoLockDurationOption.FIVE_MINUTES.name,
    @ColumnInfo(name = "updated_at")
    val updatedAt: Long
)
