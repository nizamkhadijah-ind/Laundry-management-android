package com.nizamkhadijah.laundrymanagement.data.local.dao

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import com.nizamkhadijah.laundrymanagement.data.local.entity.AttachmentEntity
import com.nizamkhadijah.laundrymanagement.data.repository.DomainGDaoWriteAccess

@Dao
abstract class AttachmentDao {

    @RepositoryOnlyDomainGDaoWrite
    @OptIn(RepositoryOnlyDomainGDaoWrite::class)
    internal fun insertSync(
        @Suppress("UNUSED_PARAMETER") access: DomainGDaoWriteAccess,
        attachment: AttachmentEntity
    ) {
        internalInsertSync(attachment)
    }

    @Insert(onConflict = OnConflictStrategy.ABORT)
    protected abstract fun internalInsertSync(attachment: AttachmentEntity)

    @RepositoryOnlyDomainGDaoWrite
    @OptIn(RepositoryOnlyDomainGDaoWrite::class)
    internal fun updateStatusSync(
        @Suppress("UNUSED_PARAMETER") access: DomainGDaoWriteAccess,
        businessId: String,
        id: String,
        status: String
    ): Int {
        return internalUpdateStatusSync(
            businessId = businessId,
            id = id,
            status = status
        )
    }

    @Query(
        """
        UPDATE attachments
        SET status = :status
        WHERE business_id = :businessId
          AND id = :id
        """
    )
    protected abstract fun internalUpdateStatusSync(
        businessId: String,
        id: String,
        status: String
    ): Int

    @Query(
        """
        SELECT * FROM attachments
        WHERE business_id = :businessId
          AND id = :id
        LIMIT 1
        """
    )
    abstract fun getByBusinessAndIdSync(
        businessId: String,
        id: String
    ): AttachmentEntity?

    @Query(
        """
        SELECT * FROM attachments
        WHERE business_id = :businessId
          AND checksum_sha256 = :checksumSha256
          AND status = 'ACTIVE'
        ORDER BY created_at DESC, id DESC
        """
    )
    abstract fun listActiveByChecksumSync(
        businessId: String,
        checksumSha256: String
    ): List<AttachmentEntity>

    @Query(
        """
        SELECT * FROM attachments
        WHERE business_id = :businessId
          AND status = :status
        ORDER BY created_at DESC, id DESC
        """
    )
    abstract fun listByBusinessAndStatusSync(
        businessId: String,
        status: String
    ): List<AttachmentEntity>

    @Query(
        """
        SELECT * FROM attachments
        WHERE business_id = :businessId
        ORDER BY created_at DESC, id DESC
        """
    )
    abstract fun listByBusinessSync(businessId: String): List<AttachmentEntity>

    @Query("SELECT COUNT(*) FROM attachments WHERE business_id = :businessId")
    abstract fun countByBusinessSync(businessId: String): Int

    @Query(
        """
        SELECT * FROM attachments
        WHERE status = :status
        ORDER BY business_id ASC, created_at ASC, id ASC
        """
    )
    abstract fun listAllByStatusSync(status: String): List<AttachmentEntity>
}
