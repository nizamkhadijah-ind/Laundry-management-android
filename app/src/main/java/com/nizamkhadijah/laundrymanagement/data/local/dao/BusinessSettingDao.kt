package com.nizamkhadijah.laundrymanagement.data.local.dao

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import com.nizamkhadijah.laundrymanagement.data.local.entity.BusinessSettingEntity
import com.nizamkhadijah.laundrymanagement.data.repository.DomainGDaoWriteAccess

@Dao
abstract class BusinessSettingDao {

    @RepositoryOnlyDomainGDaoWrite
    @OptIn(RepositoryOnlyDomainGDaoWrite::class)
    internal fun insertSync(
        @Suppress("UNUSED_PARAMETER") access: DomainGDaoWriteAccess,
        setting: BusinessSettingEntity
    ) {
        internalInsertSync(setting)
    }

    @Insert(onConflict = OnConflictStrategy.ABORT)
    protected abstract fun internalInsertSync(setting: BusinessSettingEntity)

    @RepositoryOnlyDomainGDaoWrite
    @OptIn(RepositoryOnlyDomainGDaoWrite::class)
    internal fun updateCurrentValueSync(
        @Suppress("UNUSED_PARAMETER") access: DomainGDaoWriteAccess,
        businessId: String,
        id: String,
        settingKey: String,
        settingValue: String,
        valueType: String,
        updatedByUserId: String,
        updatedAt: Long
    ): Int {
        return internalUpdateCurrentValueSync(
            businessId = businessId,
            id = id,
            settingKey = settingKey,
            settingValue = settingValue,
            valueType = valueType,
            updatedByUserId = updatedByUserId,
            updatedAt = updatedAt
        )
    }

    @Query(
        """
        UPDATE business_settings
        SET setting_value = :settingValue,
            value_type = :valueType,
            updated_by_user_id = :updatedByUserId,
            updated_at = :updatedAt
        WHERE business_id = :businessId
          AND id = :id
          AND setting_key = :settingKey
        """
    )
    protected abstract fun internalUpdateCurrentValueSync(
        businessId: String,
        id: String,
        settingKey: String,
        settingValue: String,
        valueType: String,
        updatedByUserId: String,
        updatedAt: Long
    ): Int

    @Query(
        """
        SELECT * FROM business_settings
        WHERE business_id = :businessId
          AND setting_key = :settingKey
        LIMIT 1
        """
    )
    abstract fun getByBusinessAndKeySync(
        businessId: String,
        settingKey: String
    ): BusinessSettingEntity?

    @Query(
        """
        SELECT * FROM business_settings
        WHERE business_id = :businessId
        ORDER BY setting_key ASC
        """
    )
    abstract fun listByBusinessSync(businessId: String): List<BusinessSettingEntity>

    @Query("SELECT COUNT(*) FROM business_settings WHERE business_id = :businessId")
    abstract fun countByBusinessSync(businessId: String): Int
}
