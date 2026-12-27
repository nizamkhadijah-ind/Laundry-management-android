package com.nizamkhadijah.laundrymanagement.data.local.dao

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Transaction
import androidx.room.Update
import com.nizamkhadijah.laundrymanagement.data.local.entity.BusinessEntity
import kotlinx.coroutines.flow.Flow

@Dao
interface BusinessDao {

    @Query("SELECT * FROM businesses ORDER BY created_at ASC LIMIT 1")
    suspend fun getPrimaryBusiness(): BusinessEntity?

    @Query("SELECT * FROM businesses ORDER BY created_at ASC LIMIT 1")
    fun getPrimaryBusinessSync(): BusinessEntity?

    @Query("SELECT * FROM businesses WHERE id = :id LIMIT 1")
    fun getBusinessByIdSync(id: String): BusinessEntity?

    @Query("SELECT * FROM businesses ORDER BY created_at ASC LIMIT 1")
    fun observePrimaryBusiness(): Flow<BusinessEntity?>

    @Query("SELECT COUNT(*) FROM businesses")
    suspend fun count(): Int

    @Insert(onConflict = OnConflictStrategy.ABORT)
    suspend fun insert(business: BusinessEntity)

    @Update
    suspend fun update(business: BusinessEntity): Int

    @Query(
        """
        UPDATE businesses
        SET registration_status = 'PENDING',
            updated_at = :updatedAt
        WHERE id = :businessId
          AND registration_status != 'VERIFIED'
        """
    )
    fun updateRegistrationStatusToPendingSync(businessId: String, updatedAt: Long): Int

    @Transaction
    suspend fun insertIfEmpty(business: BusinessEntity): Boolean {
        if (count() > 0) {
            return false
        }
        insert(business)
        return true
    }

    @Transaction
    suspend fun updatePrimaryBusinessProfileAtomically(
        businessName: String,
        ownerName: String,
        ownerPhone: String?,
        businessAddress: String?,
        businessTimezone: String,
        nowUtcMillisProvider: () -> Long
    ): BusinessEntity? {
        val existing = getPrimaryBusiness() ?: return null
        val nextUpdatedAt = computeNextUpdatedAt(
            previousUpdatedAt = existing.updatedAt,
            nowUtcMillis = nowUtcMillisProvider()
        )
        val updatedEntity = existing.copy(
            businessName = businessName,
            ownerName = ownerName,
            ownerPhone = ownerPhone,
            businessAddress = businessAddress,
            businessTimezone = businessTimezone,
            updatedAt = nextUpdatedAt
        )
        val affectedRows = update(updatedEntity)
        return if (affectedRows > 0) updatedEntity else null
    }
}

internal fun computeNextUpdatedAt(previousUpdatedAt: Long, nowUtcMillis: Long): Long {
    if (nowUtcMillis > previousUpdatedAt) {
        return nowUtcMillis
    }
    if (previousUpdatedAt == Long.MAX_VALUE) {
        throw ArithmeticException("Timestamp updated_at mencapai batas maksimum Long")
    }
    return previousUpdatedAt + 1L
}
