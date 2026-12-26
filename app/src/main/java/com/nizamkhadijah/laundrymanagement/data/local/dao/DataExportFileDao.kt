package com.nizamkhadijah.laundrymanagement.data.local.dao

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import com.nizamkhadijah.laundrymanagement.data.local.entity.DataExportFileEntity
import kotlinx.coroutines.flow.Flow

/**
 * DAO for G25 `data_export_files` ledger (M6-04).
 */
@Dao
abstract class DataExportFileDao {

    @RepositoryOnlyDomainGDaoWrite
    @OptIn(RepositoryOnlyDomainGDaoWrite::class)
    internal fun insertSync(entity: DataExportFileEntity) {
        internalInsertSync(entity)
    }

    @Insert(onConflict = OnConflictStrategy.ABORT)
    protected abstract fun internalInsertSync(entity: DataExportFileEntity)

    @Query("SELECT * FROM data_export_files WHERE business_id = :businessId AND id = :fileId LIMIT 1")
    abstract fun getByIdSync(businessId: String, fileId: String): DataExportFileEntity?

    @Query("SELECT * FROM data_export_files WHERE business_id = :businessId AND export_job_id = :jobId LIMIT 1")
    abstract fun getByJobIdSync(businessId: String, jobId: String): DataExportFileEntity?

    @Query(
        """
        SELECT * FROM data_export_files
        WHERE business_id = :businessId
        ORDER BY created_at DESC, rowid DESC
        """
    )
    abstract fun listByBusinessSync(businessId: String): List<DataExportFileEntity>

    @Query(
        """
        SELECT * FROM data_export_files
        WHERE business_id = :businessId
        ORDER BY created_at DESC, rowid DESC
        """
    )
    abstract fun observeByBusiness(businessId: String): Flow<List<DataExportFileEntity>>
}
