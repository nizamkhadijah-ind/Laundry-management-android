package com.nizamkhadijah.laundrymanagement.data.local.dao

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import com.nizamkhadijah.laundrymanagement.data.local.entity.ReceiptDocumentEntity
import com.nizamkhadijah.laundrymanagement.data.repository.DomainGDaoWriteAccess

@Dao
abstract class ReceiptDocumentDao {

    @RepositoryOnlyDomainGDaoWrite
    @OptIn(RepositoryOnlyDomainGDaoWrite::class)
    internal fun insertSync(
        @Suppress("UNUSED_PARAMETER") access: DomainGDaoWriteAccess,
        document: ReceiptDocumentEntity
    ) {
        internalInsertSync(document)
    }

    @Insert(onConflict = OnConflictStrategy.ABORT)
    protected abstract fun internalInsertSync(document: ReceiptDocumentEntity)

    @Query(
        """
        SELECT * FROM receipt_documents
        WHERE business_id = :businessId
          AND id = :id
        LIMIT 1
        """
    )
    abstract fun getByBusinessAndIdSync(
        businessId: String,
        id: String
    ): ReceiptDocumentEntity?

    @Query(
        """
        SELECT * FROM receipt_documents
        WHERE business_id = :businessId
          AND document_number = :documentNumber
        LIMIT 1
        """
    )
    abstract fun getByBusinessAndDocumentNumberSync(
        businessId: String,
        documentNumber: String
    ): ReceiptDocumentEntity?

    @Query(
        """
        SELECT * FROM receipt_documents
        WHERE business_id = :businessId
          AND order_id = :orderId
        ORDER BY issued_at ASC, id ASC
        """
    )
    abstract fun listByOrderSync(
        businessId: String,
        orderId: String
    ): List<ReceiptDocumentEntity>

    @Query(
        """
        SELECT * FROM receipt_documents
        WHERE business_id = :businessId
          AND payment_id = :paymentId
        ORDER BY issued_at ASC, id ASC
        """
    )
    abstract fun listByPaymentSync(
        businessId: String,
        paymentId: String
    ): List<ReceiptDocumentEntity>

    @Query(
        """
        SELECT COUNT(*) FROM receipt_documents
        WHERE business_id = :businessId
          AND template_version_id = :templateVersionId
        """
    )
    abstract fun countByTemplateVersionSync(
        businessId: String,
        templateVersionId: String
    ): Int

    @Query("SELECT COUNT(*) FROM receipt_documents WHERE business_id = :businessId")
    abstract fun countByBusinessSync(businessId: String): Int

    @Query(
        """
        SELECT * FROM payments
        WHERE business_id = :businessId
          AND id = :paymentId
        LIMIT 1
        """
    )
    abstract fun getPaymentByBusinessAndIdSync(
        businessId: String,
        paymentId: String
    ): com.nizamkhadijah.laundrymanagement.data.local.entity.PaymentEntity?

    @Query(
        """
        SELECT * FROM payment_methods
        WHERE business_id = :businessId
          AND id = :paymentMethodId
        LIMIT 1
        """
    )
    abstract fun getPaymentMethodByBusinessAndIdSync(
        businessId: String,
        paymentMethodId: String
    ): com.nizamkhadijah.laundrymanagement.data.local.entity.PaymentMethodEntity?
}
