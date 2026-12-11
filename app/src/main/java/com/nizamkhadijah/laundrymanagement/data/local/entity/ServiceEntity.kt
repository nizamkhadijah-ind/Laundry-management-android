package com.nizamkhadijah.laundrymanagement.data.local.entity

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey

@Entity(
    tableName = "services",
    foreignKeys = [
        ForeignKey(
            entity = BusinessEntity::class,
            parentColumns = ["id"],
            childColumns = ["business_id"],
            onDelete = ForeignKey.RESTRICT,
            onUpdate = ForeignKey.NO_ACTION
        ),
        ForeignKey(
            entity = ServiceCategoryEntity::class,
            parentColumns = ["business_id", "id"],
            childColumns = ["business_id", "category_id"],
            onDelete = ForeignKey.RESTRICT,
            onUpdate = ForeignKey.NO_ACTION
        )
    ],
    indices = [
        Index(name = "ux_b_services_business_id_id", value = ["business_id", "id"], unique = true),
        Index(name = "ux_b_services_service_code", value = ["business_id", "service_code"], unique = true),
        Index(name = "idx_b_services_category", value = ["business_id", "category_id"]),
        Index(name = "idx_b_services_status_name", value = ["business_id", "status", "name", "id"])
    ]
)
data class ServiceEntity(
    @PrimaryKey
    @ColumnInfo(name = "id")
    val id: String,
    @ColumnInfo(name = "business_id")
    val businessId: String,
    @ColumnInfo(name = "category_id")
    val categoryId: String,
    @ColumnInfo(name = "service_code")
    val serviceCode: String,
    @ColumnInfo(name = "name")
    val name: String,
    @ColumnInfo(name = "unit_code")
    val unitCode: String,
    @ColumnInfo(name = "pricing_mode")
    val pricingMode: String,
    @ColumnInfo(name = "base_price")
    val basePrice: Long,
    @ColumnInfo(name = "estimated_duration_minutes")
    val estimatedDurationMinutes: Int? = null,
    @ColumnInfo(name = "description")
    val description: String? = null,
    @ColumnInfo(name = "status")
    val status: String,
    @ColumnInfo(name = "created_at")
    val createdAt: Long,
    @ColumnInfo(name = "updated_at")
    val updatedAt: Long
)
