package com.nizamkhadijah.laundrymanagement.data.repository

import com.nizamkhadijah.laundrymanagement.data.local.dao.RepositoryOnlyDomainGDaoWrite
import com.nizamkhadijah.laundrymanagement.data.local.database.AppDatabase
import com.nizamkhadijah.laundrymanagement.data.local.entity.BusinessSettingEntity
import com.nizamkhadijah.laundrymanagement.data.local.entity.BusinessSettingVersionEntity
import com.nizamkhadijah.laundrymanagement.data.local.entity.ReceiptTemplateEntity
import com.nizamkhadijah.laundrymanagement.data.local.entity.ReceiptTemplateVersionEntity
import com.nizamkhadijah.laundrymanagement.domain.model.BusinessSettingConstants
import com.nizamkhadijah.laundrymanagement.domain.model.ReceiptDocumentType
import com.nizamkhadijah.laundrymanagement.domain.model.ReceiptTemplateDefaults
import com.nizamkhadijah.laundrymanagement.domain.model.ReceiptTemplateStatus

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

    /**
     * DEC-162: Seeds default active G4 (`receipt_templates`) and G5 (`receipt_template_versions` v1)
     * for `ORDER_RECEIPT` and `PAYMENT_RECEIPT` inside an active database transaction.
     */
    @OptIn(RepositoryOnlyDomainGDaoWrite::class)
    fun seedDefaultReceiptTemplatesIfMissingInActiveTx(
        database: AppDatabase,
        businessId: String,
        nowUtcMillis: Long,
        uuidGenerator: () -> String
    ) {
        require(database.inTransaction()) {
            "seedDefaultReceiptTemplatesIfMissingInActiveTx wajib dipanggil di dalam transaksi aktif."
        }
        val trimmedBusinessId = businessId.trim()
        require(trimmedBusinessId.isNotEmpty()) {
            "businessId tidak boleh kosong saat seed Domain G4/G5."
        }
        require(nowUtcMillis >= 0L) {
            "Timestamp seed Domain G4/G5 harus non-negatif."
        }

        val templateDao = database.receiptTemplateDao()
        val versionDao = database.receiptTemplateVersionDao()

        val defaults = listOf(
            Triple(
                ReceiptDocumentType.ORDER_RECEIPT,
                ReceiptTemplateDefaults.DEFAULT_ORDER_TEMPLATE_NAME,
                ReceiptTemplateDefaults.DEFAULT_ORDER_TEMPLATE_CONFIG_JSON
            ),
            Triple(
                ReceiptDocumentType.PAYMENT_RECEIPT,
                ReceiptTemplateDefaults.DEFAULT_PAYMENT_TEMPLATE_NAME,
                ReceiptTemplateDefaults.DEFAULT_PAYMENT_TEMPLATE_CONFIG_JSON
            )
        )

        for ((docType, templateName, defaultConfigJson) in defaults) {
            val existingTemplates = templateDao.listByBusinessAndTypeSync(
                businessId = trimmedBusinessId,
                documentType = docType.name
            )
            if (existingTemplates.isNotEmpty()) {
                for (existing in existingTemplates) {
                    val vCount = versionDao.countByBusinessAndTemplateSync(
                        businessId = trimmedBusinessId,
                        templateId = existing.id
                    )
                    if (vCount <= 0) {
                        throw IllegalStateException(
                            "Status G4/G5 tidak konsisten: template ${existing.id} (${docType.name}) tanpa versi G5 untuk business=$trimmedBusinessId"
                        )
                    }
                }
                continue
            }

            val templateId = uuidGenerator()
            templateDao.insertSync(
                DomainGSeedWriteAccess,
                ReceiptTemplateEntity(
                    id = templateId,
                    businessId = trimmedBusinessId,
                    templateName = templateName,
                    documentType = docType.name,
                    isDefault = 1,
                    status = ReceiptTemplateStatus.ACTIVE.name,
                    createdAt = nowUtcMillis,
                    updatedAt = nowUtcMillis
                )
            )
            versionDao.insertSync(
                DomainGSeedWriteAccess,
                ReceiptTemplateVersionEntity(
                    id = uuidGenerator(),
                    businessId = trimmedBusinessId,
                    templateId = templateId,
                    versionNumber = 1L,
                    templateConfig = defaultConfigJson,
                    effectiveFrom = nowUtcMillis,
                    effectiveUntil = null,
                    createdByUserId = null,
                    createdAt = nowUtcMillis
                )
            )
        }
    }
}
