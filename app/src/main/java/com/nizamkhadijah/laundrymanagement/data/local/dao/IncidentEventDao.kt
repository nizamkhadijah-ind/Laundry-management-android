package com.nizamkhadijah.laundrymanagement.data.local.dao

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import com.nizamkhadijah.laundrymanagement.data.local.entity.IncidentEventEntity
import com.nizamkhadijah.laundrymanagement.data.repository.DomainCDaoWriteAccess

@Dao
abstract class IncidentEventDao {
    @Query("SELECT * FROM incident_events WHERE business_id = :businessId AND incident_id = :incidentId ORDER BY created_at ASC, rowid ASC")
    abstract fun listByIncidentSync(businessId: String, incidentId: String): List<IncidentEventEntity>

    @RepositoryOnlyDomainCDaoWrite
    @OptIn(RepositoryOnlyDomainCDaoWrite::class)
    internal fun insertSync(
        @Suppress("UNUSED_PARAMETER") access: DomainCDaoWriteAccess,
        event: IncidentEventEntity
    ) {
        internalInsertSync(event)
    }

    @Insert(onConflict = OnConflictStrategy.ABORT)
    protected abstract fun internalInsertSync(event: IncidentEventEntity)
}
