package com.nizamkhadijah.laundrymanagement.data.local.entity

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey

@Entity(
    tableName = "registered_devices",
    foreignKeys = [
        ForeignKey(
            entity = BusinessEntity::class,
            parentColumns = ["id"],
            childColumns = ["business_id"],
            onDelete = ForeignKey.RESTRICT,
            onUpdate = ForeignKey.NO_ACTION
        )
    ],
    indices = [
        Index(value = ["business_id", "id"], unique = true),
        Index(value = ["business_id", "app_installation_id"], unique = true),
        Index(value = ["business_id", "is_primary", "status"])
    ]
)
data class RegisteredDeviceEntity(
    @PrimaryKey
    @ColumnInfo(name = "id")
    val id: String,
    @ColumnInfo(name = "business_id")
    val businessId: String,
    @ColumnInfo(name = "device_name")
    val deviceName: String,
    @ColumnInfo(name = "device_type")
    val deviceType: String,
    @ColumnInfo(name = "app_installation_id")
    val appInstallationId: String,
    @ColumnInfo(name = "central_device_id")
    val centralDeviceId: String? = null,
    @ColumnInfo(name = "is_primary")
    val isPrimary: Int,
    @ColumnInfo(name = "status")
    val status: String,
    @ColumnInfo(name = "registered_at")
    val registeredAt: Long,
    @ColumnInfo(name = "last_seen_at")
    val lastSeenAt: Long? = null
)
