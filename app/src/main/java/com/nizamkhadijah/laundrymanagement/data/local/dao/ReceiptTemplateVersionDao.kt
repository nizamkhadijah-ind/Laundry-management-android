package com.nizamkhadijah.laundrymanagement.data.local.dao

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import com.nizamkhadijah.laundrymanagement.data.local.entity.ReceiptTemplateVersionEntity
import com.nizamkhadijah.laundrymanagement.data.repository.DomainGDaoWriteAccess

@Dao
abstract class ReceiptTemplateVersionDao {

    @RepositoryOnlyDomainGDaoWrite
    @OptIn(RepositoryOnlyDomainGDaoWrite::class)
    internal fun insertSync(
        @Suppress("UNUSED_PARAMETER") access: DomainGDaoWriteAccess,
        version: ReceiptTemplateVersionEntity
    ) {
        internalInsertSync(version)
    }

    @Insert(onConflict = OnConflictStrategy.ABORT)
    protected abstract fun internalInsertSync(version: ReceiptTemplateVersionEntity)

    @RepositoryOnlyDomainGDaoWrite
    @OptIn(RepositoryOnlyDomainGDaoWrite::class)
    internal fun closeVersionEffectiveUntilOnceSync(
        @Suppress("UNUSED_PARAMETER") access: DomainGDaoWriteAccess,
        businessId: String,
        id: String,
        effectiveUntil: Long
    ): Int {
        return internalCloseVersionEffectiveUntilOnceSync(
            businessId = businessId,
            id = id,
            effectiveUntil = effectiveUntil
        )
    }

    @Query(
        """
        UPDATE receipt_template_versions
        SET effective_until = :effectiveUntil
        WHERE business_id = :businessId
          AND id = :id
          AND effective_until IS NULL
        """
    )
    protected abstract fun internalCloseVersionEffectiveUntilOnceSync(
        businessId: String,
        id: String,
        effectiveUntil: Long
    ): Int

    @Query(
        """
        SELECT * FROM receipt_template_versions
        WHERE business_id = :businessId
          AND id = :id
        LIMIT 1
        """
    )
    abstract fun getByBusinessAndIdSync(
        businessId: String,
        id: String
    ): ReceiptTemplateVersionEntity?

    @Query(
        """
        SELECT * FROM receipt_template_versions
        WHERE business_id = :businessId
          AND template_id = :templateId
        ORDER BY version_number DESC
        LIMIT 1
        """
    )
    abstract fun getLatestByBusinessAndTemplateSync(
        businessId: String,
        templateId: String
    ): ReceiptTemplateVersionEntity?

    @Query(
        """
        SELECT * FROM receipt_template_versions
        WHERE business_id = :businessId
          AND template_id = :templateId
          AND effective_from <= :atUtcMillis
          AND (effective_until IS NULL OR :atUtcMillis < effective_until)
        ORDER BY version_number DESC
        LIMIT 1
        """
    )
    abstract fun getEffectiveAtTimestampSync(
        businessId: String,
        templateId: String,
        atUtcMillis: Long
    ): ReceiptTemplateVersionEntity?

    @Query(
        """
        SELECT * FROM receipt_template_versions
        WHERE business_id = :businessId
          AND template_id = :templateId
        ORDER BY version_number ASC
        """
    )
    abstract fun listByBusinessAndTemplateSync(
        businessId: String,
        templateId: String
    ): List<ReceiptTemplateVersionEntity>

    @Query(
        """
        SELECT COUNT(*) FROM receipt_template_versions
        WHERE business_id = :businessId
          AND template_id = :templateId
        """
    )
    abstract fun countByBusinessAndTemplateSync(
        businessId: String,
        templateId: String
    ): Int
}
