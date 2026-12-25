package com.nizamkhadijah.laundrymanagement.data.local.dao

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import com.nizamkhadijah.laundrymanagement.data.local.entity.CommunicationLogEntity

@Dao
interface CommunicationLogDao {

    @Insert(onConflict = OnConflictStrategy.ABORT)
    fun insertSync(entity: CommunicationLogEntity)

    @Query("SELECT * FROM communication_logs WHERE business_id = :businessId AND id = :logId LIMIT 1")
    fun getByIdSync(businessId: String, logId: String): CommunicationLogEntity?

    @Query(
        """
        SELECT * FROM communication_logs
        WHERE business_id = :businessId
          AND (:customerId IS NULL OR customer_id = :customerId)
          AND (:status IS NULL OR status = :status)
        ORDER BY prepared_at DESC, id DESC
        LIMIT :limit OFFSET :offset
        """
    )
    fun listPagedSync(
        businessId: String,
        customerId: String?,
        status: String?,
        limit: Int,
        offset: Int
    ): List<CommunicationLogEntity>

    @Query(
        """
        UPDATE communication_logs
        SET status = 'OPENED',
            opened_at = :openedAtUtc
        WHERE business_id = :businessId
          AND id = :logId
          AND status = 'PREPARED'
        """
    )
    fun markOpenedSync(
        businessId: String,
        logId: String,
        openedAtUtc: Long
    ): Int

    @Query(
        """
        UPDATE communication_logs
        SET status = 'CONFIRMED_SENT',
            confirmed_sent_at = :confirmedSentAtUtc
        WHERE business_id = :businessId
          AND id = :logId
          AND status = 'OPENED'
        """
    )
    fun markConfirmedSentSync(
        businessId: String,
        logId: String,
        confirmedSentAtUtc: Long
    ): Int

    @Query(
        """
        UPDATE communication_logs
        SET status = 'CANCELLED'
        WHERE business_id = :businessId
          AND id = :logId
          AND status IN ('PREPARED', 'OPENED')
        """
    )
    fun cancelSync(
        businessId: String,
        logId: String
    ): Int
}
