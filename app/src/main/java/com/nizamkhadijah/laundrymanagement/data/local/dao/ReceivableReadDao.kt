package com.nizamkhadijah.laundrymanagement.data.local.dao

import androidx.room.Dao
import androidx.room.Query
import com.nizamkhadijah.laundrymanagement.data.local.entity.ReceivableEntity

/**
 * Minimal tenant-scoped read DAO for D13 `receivables` used by the M6-03 reminder engine.
 */
@Dao
interface ReceivableReadDao {

    @Query("SELECT * FROM receivables WHERE business_id = :businessId AND id = :receivableId LIMIT 1")
    fun getByIdSync(businessId: String, receivableId: String): ReceivableEntity?

    @Query(
        """
        SELECT * FROM receivables
        WHERE business_id = :businessId
          AND status IN ('OPEN', 'PARTIAL')
          AND outstanding_amount > 0
        ORDER BY CASE WHEN due_date IS NULL THEN 1 ELSE 0 END ASC, due_date ASC, id ASC
        LIMIT :limit
        """
    )
    fun listOpenByBusinessSync(businessId: String, limit: Int = 200): List<ReceivableEntity>

    @Query(
        """
        SELECT * FROM receivables
        WHERE business_id = :businessId
          AND status IN ('OPEN', 'PARTIAL')
          AND outstanding_amount > 0
          AND (:afterId = '' OR id > :afterId)
        ORDER BY id ASC
        LIMIT :limit
        """
    )
    fun listOpenAfterIdSync(
        businessId: String,
        afterId: String,
        limit: Int
    ): List<ReceivableEntity>
}
