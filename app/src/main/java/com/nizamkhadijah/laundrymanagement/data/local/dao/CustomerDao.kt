package com.nizamkhadijah.laundrymanagement.data.local.dao

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Update
import com.nizamkhadijah.laundrymanagement.data.local.entity.CustomerEntity

@Dao
interface CustomerDao {

    @Insert(onConflict = OnConflictStrategy.ABORT)
    fun insertSync(entity: CustomerEntity)

    @Update
    fun updateSync(entity: CustomerEntity): Int

    @Query(
        """
        SELECT * FROM customers
        WHERE business_id = :businessId AND id = :customerId
        LIMIT 1
        """
    )
    fun getByIdSync(businessId: String, customerId: String): CustomerEntity?

    @Query(
        """
        SELECT * FROM customers
        WHERE business_id = :businessId AND customer_number = :customerNumber
        LIMIT 1
        """
    )
    fun getByCustomerNumberSync(businessId: String, customerNumber: String): CustomerEntity?

    @Query(
        """
        SELECT customer_number FROM customers
        WHERE business_id = :businessId
          AND customer_number >= :prefix
          AND customer_number < :upperBound
        ORDER BY customer_number DESC
        LIMIT 1
        """
    )
    fun findMaxCustomerNumberWithPrefixSync(
        businessId: String,
        prefix: String,
        upperBound: String
    ): String?

    @Query(
        """
        SELECT COUNT(*) FROM customers
        WHERE business_id = :businessId
        """
    )
    fun countByBusinessSync(businessId: String): Int

    @Query(
        """
        SELECT * FROM customers
        WHERE business_id = :businessId
          AND (:statusFilter IS NULL OR status = :statusFilter)
        ORDER BY normalized_name ASC, id ASC
        LIMIT :limit OFFSET :offset
        """
    )
    fun listPagedSync(
        businessId: String,
        statusFilter: String?,
        limit: Int,
        offset: Int
    ): List<CustomerEntity>

    @Query(
        """
        SELECT * FROM customers
        WHERE business_id = :businessId
          AND (:statusFilter IS NULL OR status = :statusFilter)
          AND (
              (normalized_name >= :namePrefix AND normalized_name < :nameUpperBound)
              OR (:phonePrefix IS NOT NULL AND :phoneUpperBound IS NOT NULL AND normalized_phone IS NOT NULL AND normalized_phone >= :phonePrefix AND normalized_phone < :phoneUpperBound)
              OR (customer_number >= :numberPrefix AND customer_number < :numberUpperBound)
          )
        ORDER BY normalized_name ASC, id ASC
        LIMIT :limit OFFSET :offset
        """
    )
    fun searchPagedSync(
        businessId: String,
        statusFilter: String?,
        namePrefix: String,
        nameUpperBound: String,
        phonePrefix: String?,
        phoneUpperBound: String?,
        numberPrefix: String,
        numberUpperBound: String,
        limit: Int,
        offset: Int
    ): List<CustomerEntity>

    @Query(
        """
        SELECT * FROM customers
        WHERE business_id = :businessId
          AND normalized_name = :normalizedName
          AND (:excludeCustomerId IS NULL OR id != :excludeCustomerId)
        ORDER BY updated_at DESC, id ASC
        LIMIT :limit
        """
    )
    fun findExactNormalizedNameMatchesSync(
        businessId: String,
        normalizedName: String,
        excludeCustomerId: String?,
        limit: Int = 10
    ): List<CustomerEntity>

    @Query(
        """
        SELECT * FROM customers
        WHERE business_id = :businessId
          AND normalized_phone IS NOT NULL
          AND normalized_phone = :normalizedPhone
          AND (:excludeCustomerId IS NULL OR id != :excludeCustomerId)
        ORDER BY updated_at DESC, id ASC
        LIMIT :limit
        """
    )
    fun findExactNormalizedPhoneMatchesSync(
        businessId: String,
        normalizedPhone: String,
        excludeCustomerId: String?,
        limit: Int = 10
    ): List<CustomerEntity>

    @Query("SELECT COUNT(*) FROM customers")
    suspend fun countAll(): Int
}
