package com.nizamkhadijah.laundrymanagement.data.repository

import com.nizamkhadijah.laundrymanagement.domain.model.BusinessSettingConstants
import com.nizamkhadijah.laundrymanagement.domain.model.BusinessSettingHistoryResult
import com.nizamkhadijah.laundrymanagement.domain.model.BusinessSettingReadResult
import com.nizamkhadijah.laundrymanagement.domain.model.BusinessSettingUpdateResult
import com.nizamkhadijah.laundrymanagement.domain.model.BusinessSettingValueType
import com.nizamkhadijah.laundrymanagement.domain.model.BusinessSettingVersionAtResult
import com.nizamkhadijah.laundrymanagement.domain.model.OperatingHoursSchedule

interface BusinessSettingsRepository {

    suspend fun getOperatingHours(
        businessId: String,
        settingKey: String = BusinessSettingConstants.SETTING_KEY_OPERATING_HOURS
    ): BusinessSettingReadResult

    suspend fun getOperatingHoursHistory(
        businessId: String,
        settingKey: String = BusinessSettingConstants.SETTING_KEY_OPERATING_HOURS
    ): BusinessSettingHistoryResult

    suspend fun getOperatingHoursEffectiveAt(
        businessId: String,
        atUtcMillis: Long,
        settingKey: String = BusinessSettingConstants.SETTING_KEY_OPERATING_HOURS
    ): BusinessSettingVersionAtResult

    suspend fun updateOperatingHours(
        businessId: String,
        settingKey: String = BusinessSettingConstants.SETTING_KEY_OPERATING_HOURS,
        valueType: BusinessSettingValueType = BusinessSettingValueType.JSON,
        rawSettingValueJson: String,
        changeReason: String? = null
    ): BusinessSettingUpdateResult

    suspend fun updateOperatingHoursSchedule(
        businessId: String,
        schedule: OperatingHoursSchedule,
        changeReason: String? = null
    ): BusinessSettingUpdateResult
}
