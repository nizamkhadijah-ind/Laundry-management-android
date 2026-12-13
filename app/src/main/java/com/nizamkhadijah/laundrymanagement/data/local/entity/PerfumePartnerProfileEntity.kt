package com.nizamkhadijah.laundrymanagement.data.local.entity

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey

@Entity(
    tableName = "perfume_partner_profiles",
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
        Index(
            name = "ux_e11_partner_profiles_business_id_id",
            value = ["business_id", "id"],
            unique = true
        ),
        Index(
            name = "ux_e11_partner_profiles_business_partner_code",
            value = ["business_id", "partner_code"],
            unique = true
        ),
        Index(
            name = "ux_e11_partner_profiles_active_business",
            value = ["business_id"],
            unique = true
        )
    ]
)
data class PerfumePartnerProfileEntity(
    @PrimaryKey
    @ColumnInfo(name = "id")
    val id: String,
    @ColumnInfo(name = "business_id")
    val businessId: String,
    @ColumnInfo(name = "partner_code")
    val partnerCode: String,
    @ColumnInfo(name = "partner_status")
    val partnerStatus: String,
    @ColumnInfo(name = "joined_at")
    val joinedAt: Long? = null,
    @ColumnInfo(name = "activated_at")
    val activatedAt: Long? = null,
    @ColumnInfo(name = "terminated_at")
    val terminatedAt: Long? = null,
    @ColumnInfo(name = "created_at")
    val createdAt: Long,
    @ColumnInfo(name = "updated_at")
    val updatedAt: Long
)
