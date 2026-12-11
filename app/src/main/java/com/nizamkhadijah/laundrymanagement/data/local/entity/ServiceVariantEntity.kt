package com.nizamkhadijah.laundrymanagement.data.local.entity

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey

@Entity(
    tableName = "service_variants",
    foreignKeys = [
        ForeignKey(
            entity = BusinessEntity::class,
            parentColumns = ["id"],
            childColumns = ["business_id"],
            onDelete = ForeignKey.RESTRICT,
            onUpdate = ForeignKey.NO_ACTION
        ),
        ForeignKey(
            entity = ServiceEntity::class,
            parentColumns = ["business_id", "id"],
            childColumns = ["business_id", "service_id"],
            onDelete = ForeignKey.RESTRICT,
            onUpdate = ForeignKey.NO_ACTION
        )
    ],
    indices = [
        Index(name = "ux_b_service_variants_business_id_id", value = ["business_id", "id"], unique = true),
        Index(
            name = "ux_b_service_variants_business_service_id",
            value = ["business_id", "service_id", "id"],
            unique = true
        ),
        Index(
            name = "ux_b_service_variants_service_code",
            value = ["business_id", "service_id", "variant_code"],
            unique = true
        )
    ]
)
data class ServiceVariantEntity(
    @PrimaryKey
    @ColumnInfo(name = "id")
    val id: String,
    @ColumnInfo(name = "business_id")
    val businessId: String,
    @ColumnInfo(name = "service_id")
    val serviceId: String,
    @ColumnInfo(name = "variant_code")
    val variantCode: String,
    @ColumnInfo(name = "name")
    val name: String,
    @ColumnInfo(name = "pricing_mode")
    val pricingMode: String,
    @ColumnInfo(name = "fixed_price")
    val fixedPrice: Long? = null,
    @ColumnInfo(name = "adjustment_type")
    val adjustmentType: String? = null,
    @ColumnInfo(name = "adjustment_value")
    val adjustmentValue: Long? = null,
    @ColumnInfo(name = "minimum_weight_grams")
    val minimumWeightGrams: Long? = null,
    @ColumnInfo(name = "minimum_fee")
    val minimumFee: Long? = null,
    @ColumnInfo(name = "weight_rounding_mode")
    val weightRoundingMode: String,
    @ColumnInfo(name = "weight_rounding_increment_grams")
    val weightRoundingIncrementGrams: Long? = null,
    @ColumnInfo(name = "estimated_duration_minutes")
    val estimatedDurationMinutes: Int? = null,
    @ColumnInfo(name = "cutoff_time")
    val cutoffTime: String? = null,
    @ColumnInfo(name = "status")
    val status: String,
    @ColumnInfo(name = "created_at")
    val createdAt: Long,
    @ColumnInfo(name = "updated_at")
    val updatedAt: Long
)
