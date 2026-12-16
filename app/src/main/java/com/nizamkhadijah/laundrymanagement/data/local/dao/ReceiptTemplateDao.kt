package com.nizamkhadijah.laundrymanagement.data.local.dao

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import com.nizamkhadijah.laundrymanagement.data.local.entity.ReceiptTemplateEntity
import com.nizamkhadijah.laundrymanagement.data.repository.DomainGDaoWriteAccess

@Dao
abstract class ReceiptTemplateDao {

    @RepositoryOnlyDomainGDaoWrite
    @OptIn(RepositoryOnlyDomainGDaoWrite::class)
    internal fun insertSync(
        @Suppress("UNUSED_PARAMETER") access: DomainGDaoWriteAccess,
        template: ReceiptTemplateEntity
    ) {
        internalInsertSync(template)
    }

    @Insert(onConflict = OnConflictStrategy.ABORT)
    protected abstract fun internalInsertSync(template: ReceiptTemplateEntity)

    @RepositoryOnlyDomainGDaoWrite
    @OptIn(RepositoryOnlyDomainGDaoWrite::class)
    internal fun clearDefaultActiveForTypeSync(
        @Suppress("UNUSED_PARAMETER") access: DomainGDaoWriteAccess,
        businessId: String,
        documentType: String,
        updatedAt: Long
    ): Int {
        return internalClearDefaultActiveForTypeSync(
            businessId = businessId,
            documentType = documentType,
            updatedAt = updatedAt
        )
    }

    @Query(
        """
        UPDATE receipt_templates
        SET is_default = 0,
            updated_at = :updatedAt
        WHERE business_id = :businessId
          AND document_type = :documentType
          AND is_default = 1
          AND status = 'ACTIVE'
        """
    )
    protected abstract fun internalClearDefaultActiveForTypeSync(
        businessId: String,
        documentType: String,
        updatedAt: Long
    ): Int

    @RepositoryOnlyDomainGDaoWrite
    @OptIn(RepositoryOnlyDomainGDaoWrite::class)
    internal fun updateMetadataSync(
        @Suppress("UNUSED_PARAMETER") access: DomainGDaoWriteAccess,
        businessId: String,
        id: String,
        templateName: String,
        isDefault: Int,
        status: String,
        updatedAt: Long
    ): Int {
        return internalUpdateMetadataSync(
            businessId = businessId,
            id = id,
            templateName = templateName,
            isDefault = isDefault,
            status = status,
            updatedAt = updatedAt
        )
    }

    @Query(
        """
        UPDATE receipt_templates
        SET template_name = :templateName,
            is_default = :isDefault,
            status = :status,
            updated_at = :updatedAt
        WHERE business_id = :businessId
          AND id = :id
        """
    )
    protected abstract fun internalUpdateMetadataSync(
        businessId: String,
        id: String,
        templateName: String,
        isDefault: Int,
        status: String,
        updatedAt: Long
    ): Int

    @Query(
        """
        SELECT * FROM receipt_templates
        WHERE business_id = :businessId
          AND id = :id
        LIMIT 1
        """
    )
    abstract fun getByBusinessAndIdSync(
        businessId: String,
        id: String
    ): ReceiptTemplateEntity?

    @Query(
        """
        SELECT * FROM receipt_templates
        WHERE business_id = :businessId
          AND document_type = :documentType
          AND is_default = 1
          AND status = 'ACTIVE'
        LIMIT 1
        """
    )
    abstract fun getDefaultActiveByBusinessAndTypeSync(
        businessId: String,
        documentType: String
    ): ReceiptTemplateEntity?

    @Query(
        """
        SELECT * FROM receipt_templates
        WHERE business_id = :businessId
          AND document_type = :documentType
        ORDER BY is_default DESC, created_at ASC, id ASC
        """
    )
    abstract fun listByBusinessAndTypeSync(
        businessId: String,
        documentType: String
    ): List<ReceiptTemplateEntity>

    @Query(
        """
        SELECT * FROM receipt_templates
        WHERE business_id = :businessId
        ORDER BY document_type ASC, is_default DESC, created_at ASC, id ASC
        """
    )
    abstract fun listByBusinessSync(businessId: String): List<ReceiptTemplateEntity>

    @Query(
        """
        SELECT COUNT(*) FROM receipt_templates
        WHERE business_id = :businessId
          AND document_type = :documentType
          AND status = 'ACTIVE'
        """
    )
    abstract fun countActiveByBusinessAndTypeSync(
        businessId: String,
        documentType: String
    ): Int
}
