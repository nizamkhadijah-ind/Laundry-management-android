package com.nizamkhadijah.laundrymanagement.data.repository

import com.nizamkhadijah.laundrymanagement.domain.model.AutoLockDurationOption
import com.nizamkhadijah.laundrymanagement.domain.model.AutoLockSettings
import com.nizamkhadijah.laundrymanagement.domain.model.AutoLockSettingsResult
import kotlinx.coroutines.flow.Flow

interface SecuritySettingsRepository {
    suspend fun getAutoLockSettings(businessId: String): AutoLockSettings
    fun observeAutoLockSettings(businessId: String): Flow<AutoLockSettings>
    suspend fun updateIdleAutoLock(businessId: String, option: AutoLockDurationOption): AutoLockSettingsResult
    suspend fun updateBackgroundAutoLock(businessId: String, option: AutoLockDurationOption): AutoLockSettingsResult
}
