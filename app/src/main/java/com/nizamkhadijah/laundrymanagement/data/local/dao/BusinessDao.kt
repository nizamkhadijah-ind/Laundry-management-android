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
    fun observePrimaryBusiness(): Flow<BusinessEntity?>

    @Query("SELECT COUNT(*) FROM businesses")
    suspend fun count(): Int

    @Insert(onConflict = OnConflictStrategy.ABORT)
    suspend fun insert(business: BusinessEntity)

    @Update
    suspend fun update(business: BusinessEntity): Int

    @Transaction
    suspend fun insertIfEmpty(business: BusinessEntity): Boolean {
        if (count() > 0) {
            return false
        }
        insert(business)
        return true
    }
}
