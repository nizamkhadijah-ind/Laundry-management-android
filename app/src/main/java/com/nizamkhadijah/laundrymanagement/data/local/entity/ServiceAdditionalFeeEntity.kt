package com.nizamkhadijah.laundrymanagement.data.local.entity

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey

@Entity(
    tableName = "service_additional_fees",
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
        Index(name = "ux_b_service_additional_fees_business_id_id", value = ["business_id", "id"], unique = true),
        Index(name = "idx_b_service_additional_fees_service", value = ["business_id", "service_id"]),
        Index(
            name = "idx_b_service_additional_fees_status_scope_service",
            value = ["business_id", "status", "applicability_scope", "service_id"]
        )
    ]
)
data class ServiceAdditionalFeeEntity(
    @PrimaryKey
    @ColumnInfo(name = "id")
    val id: String,
    @ColumnInfo(name = "business_id")
    val businessId: String,
    @ColumnInfo(name = "service_id")
    val serviceId: String? = null,
    @ColumnInfo(name = "fee_code")
    val feeCode: String,
    @ColumnInfo(name = "name")
    val name: String,
    @ColumnInfo(name = "applicability_scope")
    val applicabilityScope: String,
    @ColumnInfo(name = "calculation_type")
    val calculationType: String,
    @ColumnInfo(name = "amount")
    val amount: Long? = null,
    @ColumnInfo(name = "percentage_basis_points")
    val percentageBasisPoints: Long? = null,
    @ColumnInfo(name = "is_optional")
    val isOptional: Int,
    @ColumnInfo(name = "application_mode")
    val applicationMode: String,
    @ColumnInfo(name = "description")
    val description: String? = null,
    @ColumnInfo(name = "status")
    val status: String
)
