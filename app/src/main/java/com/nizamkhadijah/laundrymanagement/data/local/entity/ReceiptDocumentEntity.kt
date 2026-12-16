package com.nizamkhadijah.laundrymanagement.data.local.entity

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey

@Entity(
    tableName = "receipt_documents",
    foreignKeys = [
        ForeignKey(
            entity = ReceiptTemplateVersionEntity::class,
            parentColumns = ["business_id", "id"],
            childColumns = ["business_id", "template_version_id"],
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
            entity = PaymentEntity::class,
            parentColumns = ["business_id", "id"],
            childColumns = ["business_id", "payment_id"],
            onDelete = ForeignKey.RESTRICT,
            onUpdate = ForeignKey.NO_ACTION
        ),
        ForeignKey(
            entity = AttachmentEntity::class,
            parentColumns = ["business_id", "id"],
            childColumns = ["business_id", "file_attachment_id"],
            onDelete = ForeignKey.RESTRICT,
            onUpdate = ForeignKey.NO_ACTION
        ),
        ForeignKey(
            entity = UserEntity::class,
            parentColumns = ["business_id", "id"],
            childColumns = ["business_id", "created_by_user_id"],
            onDelete = ForeignKey.RESTRICT,
            onUpdate = ForeignKey.NO_ACTION
        )
    ],
    indices = [
        Index(
            name = "ux_g6_receipt_documents_business_id_id",
            value = ["business_id", "id"],
            unique = true
        ),
        Index(
            name = "ux_g6_receipt_documents_document_number",
            value = ["business_id", "document_number"],
            unique = true
        ),
        Index(
            name = "idx_g6_receipt_documents_order_issued",
            value = ["business_id", "order_id", "issued_at"],
            unique = false
        ),
        Index(
            name = "idx_g6_receipt_documents_payment_issued",
            value = ["business_id", "payment_id", "issued_at"],
            unique = false
        ),
        Index(
            name = "idx_g6_receipt_documents_template_version",
            value = ["business_id", "template_version_id"],
            unique = false
        ),
        Index(
            name = "idx_g6_receipt_documents_file_attachment",
            value = ["business_id", "file_attachment_id"],
            unique = false
        ),
        Index(
            name = "idx_g6_receipt_documents_created_by",
            value = ["business_id", "created_by_user_id"],
            unique = false
        )
    ]
)
data class ReceiptDocumentEntity(
    @PrimaryKey
    @ColumnInfo(name = "id")
    val id: String,
    @ColumnInfo(name = "business_id")
    val businessId: String,
    @ColumnInfo(name = "document_number")
    val documentNumber: String,
    @ColumnInfo(name = "document_type")
    val documentType: String,
    @ColumnInfo(name = "template_version_id")
    val templateVersionId: String,
    @ColumnInfo(name = "order_id")
    val orderId: String? = null,
    @ColumnInfo(name = "payment_id")
    val paymentId: String? = null,
    @ColumnInfo(name = "document_snapshot")
    val documentSnapshot: String,
    @ColumnInfo(name = "file_attachment_id")
    val fileAttachmentId: String? = null,
    @ColumnInfo(name = "issued_at")
    val issuedAt: Long,
    @ColumnInfo(name = "created_by_user_id")
    val createdByUserId: String? = null
)
