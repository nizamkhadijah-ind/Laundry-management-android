package com.nizamkhadijah.laundrymanagement.data.local.dao

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Update
import com.nizamkhadijah.laundrymanagement.data.local.entity.BusinessSecuritySettingsEntity
import kotlinx.coroutines.flow.Flow

@Dao
interface BusinessSecuritySettingsDao {

    @Query("SELECT * FROM business_security_settings WHERE business_id = :businessId LIMIT 1")
    suspend fun getByBusinessId(businessId: String): BusinessSecuritySettingsEntity?

    @Query("SELECT * FROM business_security_settings WHERE business_id = :businessId LIMIT 1")
    fun getByBusinessIdSync(businessId: String): BusinessSecuritySettingsEntity?

    @Query("SELECT * FROM business_security_settings WHERE business_id = :businessId LIMIT 1")
    fun observeByBusinessId(businessId: String): Flow<BusinessSecuritySettingsEntity?>

    @Insert(onConflict = OnConflictStrategy.ABORT)
    fun insertSync(entity: BusinessSecuritySettingsEntity)

    @Update
    fun updateSync(entity: BusinessSecuritySettingsEntity): Int

    @Query("SELECT COUNT(*) FROM business_security_settings")
    suspend fun countAll(): Int
}
