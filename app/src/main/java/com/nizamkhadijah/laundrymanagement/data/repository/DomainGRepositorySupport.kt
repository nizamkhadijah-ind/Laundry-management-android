package com.nizamkhadijah.laundrymanagement.data.repository

import com.nizamkhadijah.laundrymanagement.data.local.dao.RepositoryOnlyDomainGDaoWrite
import com.nizamkhadijah.laundrymanagement.data.local.database.AppDatabase
import com.nizamkhadijah.laundrymanagement.data.local.entity.BusinessSettingEntity
import com.nizamkhadijah.laundrymanagement.data.local.entity.BusinessSettingVersionEntity
import com.nizamkhadijah.laundrymanagement.domain.model.BusinessSettingConstants

internal object DomainGRepositorySupport {

    /**
     * Seeds default G1 (`business_settings`) and G2 (`business_setting_versions` version 1)
     * for `business.operating_hours` inside an active database transaction.
     *
     * Idempotent: if both G1 and G2 version 1 already exist, does nothing.
     * Fails fast if a partial/corrupt half-seed state (G1 without G2 or G2 without G1) is detected.
     */
    @OptIn(RepositoryOnlyDomainGDaoWrite::class)
    fun seedDefaultOperatingHoursIfMissingInActiveTx(
        database: AppDatabase,
        businessId: String,
        nowUtcMillis: Long,
        uuidGenerator: () -> String
    ) {
        require(database.inTransaction()) {
            "seedDefaultOperatingHoursIfMissingInActiveTx wajib dipanggil di dalam transaksi aktif."
        }
        val trimmedBusinessId = businessId.trim()
        require(trimmedBusinessId.isNotEmpty()) {
            "businessId tidak boleh kosong saat seed Domain G1/G2."
        }
        require(nowUtcMillis >= 0L) {
            "Timestamp seed Domain G1/G2 harus non-negatif."
        }

        val settingDao = database.businessSettingDao()
        val versionDao = database.businessSettingVersionDao()
        val existingSetting = settingDao.getByBusinessAndKeySync(
            businessId = trimmedBusinessId,
            settingKey = BusinessSettingConstants.SETTING_KEY_OPERATING_HOURS
        )
        val versionCount = versionDao.countByBusinessAndKeySync(
            businessId = trimmedBusinessId,
            settingKey = BusinessSettingConstants.SETTING_KEY_OPERATING_HOURS
        )

        when {
            existingSetting != null && versionCount > 0 -> return
            existingSetting != null && versionCount == 0 -> {
                throw IllegalStateException(
                    "Status G1/G2 tidak konsisten: row business_settings ditemukan tanpa histori G2 untuk business=$trimmedBusinessId"
                )
            }
            existingSetting == null && versionCount > 0 -> {
                throw IllegalStateException(
                    "Status G1/G2 tidak konsisten: histori G2 ditemukan tanpa row business_settings untuk business=$trimmedBusinessId"
                )
            }
        }

        versionDao.insertSync(
            DomainGSeedWriteAccess,
            BusinessSettingVersionEntity(
                id = uuidGenerator(),
                businessId = trimmedBusinessId,
                settingKey = BusinessSettingConstants.SETTING_KEY_OPERATING_HOURS,
                versionNumber = 1L,
                settingValueSnapshot = BusinessSettingConstants.DEFAULT_OPERATING_HOURS_JSON,
                effectiveFrom = nowUtcMillis,
                changedByUserId = null,
                changeReason = BusinessSettingConstants.INITIAL_SEED_CHANGE_REASON,
                createdAt = nowUtcMillis
            )
        )

        settingDao.insertSync(
            DomainGSeedWriteAccess,
            BusinessSettingEntity(
                id = uuidGenerator(),
                businessId = trimmedBusinessId,
                settingKey = BusinessSettingConstants.SETTING_KEY_OPERATING_HOURS,
                settingValue = BusinessSettingConstants.DEFAULT_OPERATING_HOURS_JSON,
                valueType = BusinessSettingConstants.VALUE_TYPE_JSON,
                updatedByUserId = null,
                updatedAt = nowUtcMillis
            )
        )
    }
}
