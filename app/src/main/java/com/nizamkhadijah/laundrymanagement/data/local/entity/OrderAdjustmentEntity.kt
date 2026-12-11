package com.nizamkhadijah.laundrymanagement.data.local.entity

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey

@Entity(
    tableName = "order_adjustments",
    foreignKeys = [
        ForeignKey(
            entity = BusinessEntity::class,
            parentColumns = ["id"],
            childColumns = ["business_id"],
            onDelete = ForeignKey.RESTRICT,
            onUpdate = ForeignKey.NO_ACTION
        ),
        ForeignKey(
            entity = OrderEntity::class,
            parentColumns = ["business_id", "id"],
            childColumns = ["business_id", "order_id"],
            onDelete = ForeignKey.RESTRICT,
            onUpdate = ForeignKey.NO_ACTION
        ),
        ForeignKey(
            entity = OrderItemEntity::class,
            parentColumns = ["business_id", "order_id", "id"],
            childColumns = ["business_id", "order_id", "order_item_id"],
            onDelete = ForeignKey.RESTRICT,
            onUpdate = ForeignKey.NO_ACTION
        ),
        ForeignKey(
            entity = ServiceAdditionalFeeEntity::class,
            parentColumns = ["business_id", "id"],
            childColumns = ["business_id", "service_additional_fee_id"],
            onDelete = ForeignKey.RESTRICT,
            onUpdate = ForeignKey.NO_ACTION
        ),
        ForeignKey(
            entity = UserEntity::class,
            parentColumns = ["business_id", "id"],
            childColumns = ["business_id", "created_by_user_id"],
            onDelete = ForeignKey.RESTRICT,
            onUpdate = ForeignKey.NO_ACTION
        ),
        ForeignKey(
            entity = UserEntity::class,
            parentColumns = ["business_id", "id"],
            childColumns = ["business_id", "approved_by_user_id"],
            onDelete = ForeignKey.RESTRICT,
            onUpdate = ForeignKey.NO_ACTION
        )
    ],
    indices = [
        Index(name = "ux_b_order_adjustments_business_id_id", value = ["business_id", "id"], unique = true),
        Index(name = "idx_b_order_adjustments_order_created", value = ["business_id", "order_id", "created_at", "id"]),
        Index(name = "idx_b_order_adjustments_order_item", value = ["business_id", "order_id", "order_item_id"])
    ]
)
data class OrderAdjustmentEntity(
    @PrimaryKey
    @ColumnInfo(name = "id")
    val id: String,
    @ColumnInfo(name = "business_id")
    val businessId: String,
    @ColumnInfo(name = "order_id")
    val orderId: String,
    @ColumnInfo(name = "order_item_id")
    val orderItemId: String? = null,
    @ColumnInfo(name = "adjustment_type")
    val adjustmentType: String,
    @ColumnInfo(name = "calculation_type")
    val calculationType: String,
    @ColumnInfo(name = "calculation_value")
    val calculationValue: Long,
    @ColumnInfo(name = "calculated_amount")
    val calculatedAmount: Long,
    @ColumnInfo(name = "adjustment_direction")
    val adjustmentDirection: String? = null,
    @ColumnInfo(name = "service_additional_fee_id")
    val serviceAdditionalFeeId: String? = null,
    @ColumnInfo(name = "fee_code_snapshot")
    val feeCodeSnapshot: String? = null,
    @ColumnInfo(name = "fee_name_snapshot")
    val feeNameSnapshot: String? = null,
    @ColumnInfo(name = "calculation_type_snapshot")
    val calculationTypeSnapshot: String? = null,
    @ColumnInfo(name = "calculation_value_snapshot")
    val calculationValueSnapshot: Long? = null,
    @ColumnInfo(name = "calculation_base_amount_snapshot")
    val calculationBaseAmountSnapshot: Long? = null,
    @ColumnInfo(name = "reason")
    val reason: String? = null,
    @ColumnInfo(name = "approved_by_user_id")
    val approvedByUserId: String? = null,
    @ColumnInfo(name = "created_by_user_id")
    val createdByUserId: String,
    @ColumnInfo(name = "created_at")
    val createdAt: Long
)
