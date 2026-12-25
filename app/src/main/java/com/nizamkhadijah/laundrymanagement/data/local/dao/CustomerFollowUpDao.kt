package com.nizamkhadijah.laundrymanagement.data.local.dao

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Update
import com.nizamkhadijah.laundrymanagement.data.local.entity.CustomerFollowUpEntity

@Dao
interface CustomerFollowUpDao {

    @Insert(onConflict = OnConflictStrategy.ABORT)
    fun insertSync(entity: CustomerFollowUpEntity)

    @Update
    fun updateSync(entity: CustomerFollowUpEntity): Int

    @Query(
        """
        SELECT * FROM customer_follow_ups
        WHERE business_id = :businessId AND id = :followUpId
        LIMIT 1
        """
    )
    fun getByIdSync(businessId: String, followUpId: String): CustomerFollowUpEntity?

    @Query(
        """
        SELECT * FROM customer_follow_ups
        WHERE business_id = :businessId
          AND customer_id = :customerId
        ORDER BY created_at DESC, id ASC
        LIMIT :limit OFFSET :offset
        """
    )
    fun listByCustomerSync(
        businessId: String,
        customerId: String,
        limit: Int,
        offset: Int
    ): List<CustomerFollowUpEntity>

    @Query(
        """
        SELECT * FROM customer_follow_ups
        WHERE business_id = :businessId
          AND status = 'PENDING'
        ORDER BY CASE WHEN due_at IS NULL THEN 1 ELSE 0 END ASC, due_at ASC, id ASC
        LIMIT :limit OFFSET :offset
        """
    )
    fun listPendingByBusinessSync(
        businessId: String,
        limit: Int,
        offset: Int
    ): List<CustomerFollowUpEntity>

    @Query(
        """
        SELECT * FROM customer_follow_ups
        WHERE business_id = :businessId
          AND status = 'PENDING'
          AND (:afterId = '' OR id > :afterId)
        ORDER BY id ASC
        LIMIT :limit
        """
    )
    fun listPendingAfterIdSync(
        businessId: String,
        afterId: String,
        limit: Int
    ): List<CustomerFollowUpEntity>

    @Query("SELECT COUNT(*) FROM customer_follow_ups")
    suspend fun countAll(): Int
}
