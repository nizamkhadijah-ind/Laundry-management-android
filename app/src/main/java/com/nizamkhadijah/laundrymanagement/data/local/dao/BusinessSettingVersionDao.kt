package com.nizamkhadijah.laundrymanagement.data.local.dao

import androidx.room.ColumnInfo
import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import com.nizamkhadijah.laundrymanagement.data.local.entity.BusinessSettingVersionEntity
import com.nizamkhadijah.laundrymanagement.data.repository.DomainGDaoWriteAccess

data class BusinessSettingVersionWithEffectiveUntil(
    @ColumnInfo(name = "id")
    val id: String,
    @ColumnInfo(name = "business_id")
    val businessId: String,
    @ColumnInfo(name = "setting_key")
    val settingKey: String,
    @ColumnInfo(name = "version_number")
    val versionNumber: Long,
    @ColumnInfo(name = "setting_value_snapshot")
    val settingValueSnapshot: String,
    @ColumnInfo(name = "effective_from")
    val effectiveFrom: Long,
    @ColumnInfo(name = "effective_until")
    val effectiveUntil: Long?,
    @ColumnInfo(name = "changed_by_user_id")
    val changedByUserId: String?,
    @ColumnInfo(name = "change_reason")
    val changeReason: String?,
    @ColumnInfo(name = "created_at")
    val createdAt: Long
)

/**
 * Append-only DAO for G2 `business_setting_versions`.
 * Intentionally exposes NO `@Update`, NO `@Delete`, and NO UPDATE/DELETE SQL statements.
 */
@Dao
abstract class BusinessSettingVersionDao {

    @RepositoryOnlyDomainGDaoWrite
    @OptIn(RepositoryOnlyDomainGDaoWrite::class)
    internal fun insertSync(
        @Suppress("UNUSED_PARAMETER") access: DomainGDaoWriteAccess,
        version: BusinessSettingVersionEntity
    ) {
        internalInsertSync(version)
    }

    @Insert(onConflict = OnConflictStrategy.ABORT)
    protected abstract fun internalInsertSync(version: BusinessSettingVersionEntity)

    @Query(
        """
        SELECT * FROM business_setting_versions
        WHERE business_id = :businessId
          AND setting_key = :settingKey
        ORDER BY version_number DESC
        LIMIT 1
        """
    )
    abstract fun getLatestByBusinessAndKeySync(
        businessId: String,
        settingKey: String
    ): BusinessSettingVersionEntity?

    @Query(
        """
        SELECT
            v.id,
            v.business_id,
            v.setting_key,
            v.version_number,
            v.setting_value_snapshot,
            v.effective_from,
            (
                SELECT next_v.effective_from
                FROM business_setting_versions next_v
                WHERE next_v.business_id = v.business_id
                  AND next_v.setting_key = v.setting_key
                  AND next_v.version_number > v.version_number
                ORDER BY next_v.version_number ASC
                LIMIT 1
            ) AS effective_until,
            v.changed_by_user_id,
            v.change_reason,
            v.created_at
        FROM business_setting_versions v
        WHERE v.business_id = :businessId
          AND v.setting_key = :settingKey
        ORDER BY v.version_number ASC
        """
    )
    abstract fun listHistoryWithDerivedEffectiveUntilSync(
        businessId: String,
        settingKey: String
    ): List<BusinessSettingVersionWithEffectiveUntil>

    @Query(
        """
        SELECT
            v.id,
            v.business_id,
            v.setting_key,
            v.version_number,
            v.setting_value_snapshot,
            v.effective_from,
            (
                SELECT next_v.effective_from
                FROM business_setting_versions next_v
                WHERE next_v.business_id = v.business_id
                  AND next_v.setting_key = v.setting_key
                  AND next_v.version_number > v.version_number
                ORDER BY next_v.version_number ASC
                LIMIT 1
            ) AS effective_until,
            v.changed_by_user_id,
            v.change_reason,
            v.created_at
        FROM business_setting_versions v
        WHERE v.business_id = :businessId
          AND v.setting_key = :settingKey
          AND v.effective_from <= :atUtcMillis
        ORDER BY v.effective_from DESC, v.version_number DESC
        LIMIT 1
        """
    )
    abstract fun getEffectiveAtTimestampSync(
        businessId: String,
        settingKey: String,
        atUtcMillis: Long
    ): BusinessSettingVersionWithEffectiveUntil?

    @Query(
        """
        SELECT COUNT(*) FROM business_setting_versions
        WHERE business_id = :businessId
          AND setting_key = :settingKey
        """
    )
    abstract fun countByBusinessAndKeySync(
        businessId: String,
        settingKey: String
    ): Int

    @Query("SELECT COUNT(*) FROM business_setting_versions WHERE business_id = :businessId")
    abstract fun countByBusinessSync(businessId: String): Int
}
