package com.nizamkhadijah.laundrymanagement.data.local.dao

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import com.nizamkhadijah.laundrymanagement.data.local.entity.DocumentNumberSequenceEntity

@Dao
interface DocumentNumberSequenceDao {

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    fun insertOrIgnoreSync(sequence: DocumentNumberSequenceEntity): Long

    @Insert(onConflict = OnConflictStrategy.ABORT)
    fun insertSync(sequence: DocumentNumberSequenceEntity)

    @Query(
        """
        UPDATE document_number_sequences
        SET next_number = next_number + 1,
            updated_at = :updatedAt
        WHERE business_id = :businessId
          AND document_type = :documentType
          AND period_key = :periodKey
          AND next_number < 9223372036854775807
        """
    )
    fun incrementNextNumberSync(
        businessId: String,
        documentType: String,
        periodKey: String,
        updatedAt: Long
    ): Int

    @Query(
        """
        SELECT * FROM document_number_sequences
        WHERE business_id = :businessId
          AND document_type = :documentType
          AND period_key = :periodKey
        LIMIT 1
        """
    )
    fun getByKeySync(
        businessId: String,
        documentType: String,
        periodKey: String
    ): DocumentNumberSequenceEntity?

    @Query(
        """
        SELECT * FROM document_number_sequences
        WHERE business_id = :businessId
          AND document_type = :documentType
        ORDER BY period_key ASC, id ASC
        """
    )
    fun getByBusinessAndTypeSync(
        businessId: String,
        documentType: String
    ): List<DocumentNumberSequenceEntity>

    @Query("SELECT * FROM document_number_sequences WHERE id = :id LIMIT 1")
    fun getByIdSync(id: String): DocumentNumberSequenceEntity?

    @Query("SELECT COUNT(*) FROM document_number_sequences")
    suspend fun countAll(): Int

    @Query("SELECT COUNT(*) FROM document_number_sequences WHERE business_id = :businessId")
    fun countByBusinessSync(businessId: String): Int
}
