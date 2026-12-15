package com.nizamkhadijah.laundrymanagement.data.local.entity

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey

@Entity(
    tableName = "receivable_write_offs",
    foreignKeys = [
        ForeignKey(
            entity = ReceivableEntity::class,
            parentColumns = ["business_id", "id"],
            childColumns = ["business_id", "receivable_id"],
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
        Index(
            name = "ux_d14_receivable_write_offs_business_id_id",
            value = ["business_id", "id"],
            unique = true
        ),
        Index(
            name = "idx_d14_receivable_write_offs_receivable",
            value = ["business_id", "receivable_id"]
        ),
        Index(
            name = "idx_d14_receivable_write_offs_approved_by",
            value = ["business_id", "approved_by_user_id"]
        )
    ]
)
data class ReceivableWriteOffEntity(
    @PrimaryKey
    @ColumnInfo(name = "id")
    val id: String,
    @ColumnInfo(name = "business_id")
    val businessId: String,
    @ColumnInfo(name = "receivable_id")
    val receivableId: String,
    @ColumnInfo(name = "amount")
    val amount: Long,
    @ColumnInfo(name = "reason")
    val reason: String,
    @ColumnInfo(name = "approved_by_user_id")
    val approvedByUserId: String,
    @ColumnInfo(name = "created_at")
    val createdAt: Long
)
