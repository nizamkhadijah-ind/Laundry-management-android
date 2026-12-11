package com.nizamkhadijah.laundrymanagement.data.local.dao

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Update
import com.nizamkhadijah.laundrymanagement.data.local.entity.CustomerPreferenceEntity

@Dao
interface CustomerPreferenceDao {

    @Insert(onConflict = OnConflictStrategy.ABORT)
    fun insertSync(entity: CustomerPreferenceEntity)

    @Update
    fun updateSync(entity: CustomerPreferenceEntity): Int

    @Query(
        """
        SELECT * FROM customer_preferences
        WHERE business_id = :businessId AND id = :preferenceId
        LIMIT 1
        """
    )
    fun getByIdSync(businessId: String, preferenceId: String): CustomerPreferenceEntity?

    @Query(
        """
        SELECT * FROM customer_preferences
        WHERE business_id = :businessId
          AND customer_id = :customerId
          AND preference_key = :preferenceKey
        LIMIT 1
        """
    )
    fun getByCustomerAndKeySync(
        businessId: String,
        customerId: String,
        preferenceKey: String
    ): CustomerPreferenceEntity?

    @Query(
        """
        SELECT * FROM customer_preferences
        WHERE business_id = :businessId
          AND customer_id = :customerId
        ORDER BY preference_key ASC
        """
    )
    fun listByCustomerSync(
        businessId: String,
        customerId: String
    ): List<CustomerPreferenceEntity>

    @Query(
        """
        DELETE FROM customer_preferences
        WHERE business_id = :businessId AND id = :preferenceId
        """
    )
    fun deleteByIdSync(businessId: String, preferenceId: String): Int

    @Query("SELECT COUNT(*) FROM customer_preferences")
    suspend fun countAll(): Int
}
