package com.nizamkhadijah.laundrymanagement.data.local.entity

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.PrimaryKey
import com.nizamkhadijah.laundrymanagement.domain.model.DEFAULT_BUSINESS_TIMEZONE

@Entity(tableName = "businesses")
data class BusinessEntity(
    @PrimaryKey
    @ColumnInfo(name = "id")
    val id: String,
    @ColumnInfo(name = "central_business_id")
    val centralBusinessId: String? = null,
    @ColumnInfo(name = "business_name")
    val businessName: String,
    @ColumnInfo(name = "owner_name")
    val ownerName: String,
    @ColumnInfo(name = "owner_phone")
    val ownerPhone: String? = null,
    @ColumnInfo(name = "business_address")
    val businessAddress: String? = null,
    @ColumnInfo(name = "business_status")
    val businessStatus: String,
    @ColumnInfo(name = "registration_status")
    val registrationStatus: String,
    @ColumnInfo(name = "identity_verified_at")
    val identityVerifiedAt: Long? = null,
    @ColumnInfo(name = "business_timezone", defaultValue = DEFAULT_BUSINESS_TIMEZONE)
    val businessTimezone: String = DEFAULT_BUSINESS_TIMEZONE,
    @ColumnInfo(name = "created_at")
    val createdAt: Long,
    @ColumnInfo(name = "updated_at")
    val updatedAt: Long
)
