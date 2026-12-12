package com.nizamkhadijah.laundrymanagement.data.local.dao

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Update
import com.nizamkhadijah.laundrymanagement.data.local.entity.CustomerNoteEntity

@Dao
interface CustomerNoteDao {

    @Insert(onConflict = OnConflictStrategy.ABORT)
    fun insertSync(entity: CustomerNoteEntity)

    @Update
    fun updateSync(entity: CustomerNoteEntity): Int

    @Query(
        """
        SELECT * FROM customer_notes
        WHERE business_id = :businessId AND id = :noteId
        LIMIT 1
        """
    )
    fun getByIdSync(businessId: String, noteId: String): CustomerNoteEntity?

    @Query(
        """
        SELECT * FROM customer_notes
        WHERE business_id = :businessId
          AND customer_id = :customerId
          AND (:includeArchived = 1 OR status = 'ACTIVE')
        ORDER BY created_at DESC, id ASC
        LIMIT :limit OFFSET :offset
        """
    )
    fun listByCustomerSync(
        businessId: String,
        customerId: String,
        includeArchived: Int,
        limit: Int,
        offset: Int
    ): List<CustomerNoteEntity>

    @Query("SELECT COUNT(*) FROM customer_notes")
    suspend fun countAll(): Int

    @Query(
        """
        DELETE FROM customer_notes
        WHERE business_id = :businessId AND id = :noteId
        """
    )
    fun deleteByIdSync(businessId: String, noteId: String): Int
}
