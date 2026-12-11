package com.nizamkhadijah.laundrymanagement.data.local.entity

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey

@Entity(
    tableName = "order_items",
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
            entity = ServiceEntity::class,
            parentColumns = ["business_id", "id"],
            childColumns = ["business_id", "service_id"],
            onDelete = ForeignKey.RESTRICT,
            onUpdate = ForeignKey.NO_ACTION
        ),
        ForeignKey(
            entity = ServiceVariantEntity::class,
            parentColumns = ["business_id", "service_id", "id"],
            childColumns = ["business_id", "service_id", "variant_id"],
            onDelete = ForeignKey.RESTRICT,
            onUpdate = ForeignKey.NO_ACTION
        )
    ],
    indices = [
        Index(name = "ux_b_order_items_business_id_id", value = ["business_id", "id"], unique = true),
        Index(name = "ux_b_order_items_order_id_id", value = ["business_id", "order_id", "id"], unique = true),
        Index(name = "idx_b_order_items_service", value = ["business_id", "service_id", "id"])
    ]
)
data class OrderItemEntity(
    @PrimaryKey
    @ColumnInfo(name = "id")
    val id: String,
    @ColumnInfo(name = "business_id")
    val businessId: String,
    @ColumnInfo(name = "order_id")
    val orderId: String,
    @ColumnInfo(name = "service_id")
    val serviceId: String,
    @ColumnInfo(name = "service_name_snapshot")
    val serviceNameSnapshot: String,
    @ColumnInfo(name = "service_code_snapshot")
    val serviceCodeSnapshot: String,
    @ColumnInfo(name = "unit_code_snapshot")
    val unitCodeSnapshot: String,
    @ColumnInfo(name = "variant_id")
    val variantId: String? = null,
    @ColumnInfo(name = "variant_name_snapshot")
    val variantNameSnapshot: String? = null,
    @ColumnInfo(name = "quantity")
    val quantity: Int,
    @ColumnInfo(name = "actual_weight_grams")
    val actualWeightGrams: Int? = null,
    @ColumnInfo(name = "billable_weight_grams")
    val billableWeightGrams: Int? = null,
    @ColumnInfo(name = "unit_price")
    val unitPrice: Long,
    @ColumnInfo(name = "base_price_snapshot")
    val basePriceSnapshot: Long,
    @ColumnInfo(name = "pricing_formula_snapshot")
    val pricingFormulaSnapshot: String,
    @ColumnInfo(name = "line_subtotal")
    val lineSubtotal: Long,
    @ColumnInfo(name = "line_discount")
    val lineDiscount: Long,
    @ColumnInfo(name = "line_additional_fee")
    val lineAdditionalFee: Long,
    @ColumnInfo(name = "line_total")
    val lineTotal: Long,
    @ColumnInfo(name = "created_at")
    val createdAt: Long
)
