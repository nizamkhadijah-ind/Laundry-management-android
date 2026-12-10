package com.nizamkhadijah.laundrymanagement.domain.security

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import com.nizamkhadijah.laundrymanagement.domain.model.AutoLockDurationOption
import com.nizamkhadijah.laundrymanagement.domain.model.AutoLockSettings
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

interface SecurityLockSettingsStore {
    suspend fun getSettings(businessId: String): AutoLockSettings
    fun observeSettings(businessId: String): Flow<AutoLockSettings>
    suspend fun updateIdleTimeout(businessId: String, option: AutoLockDurationOption): AutoLockSettings
    suspend fun updateBackgroundTimeout(businessId: String, option: AutoLockDurationOption): AutoLockSettings
}

class DataStoreSecurityLockSettingsStore(
    private val dataStore: DataStore<Preferences>
) : SecurityLockSettingsStore {

    private val writeMutex = Mutex()

    override suspend fun getSettings(businessId: String): AutoLockSettings {
        val prefs = dataStore.data.first()
        return prefs.toSettings(businessId)
    }

    override fun observeSettings(businessId: String): Flow<AutoLockSettings> {
        return dataStore.data.map { prefs -> prefs.toSettings(businessId) }
    }

    override suspend fun updateIdleTimeout(
        businessId: String,
        option: AutoLockDurationOption
    ): AutoLockSettings {
        return writeMutex.withLock {
            var updated = AutoLockSettings()
            dataStore.edit { prefs ->
                prefs[idleKey(businessId)] = option.name
                updated = prefs.toSettings(businessId)
            }
            updated
        }
    }

    override suspend fun updateBackgroundTimeout(
        businessId: String,
        option: AutoLockDurationOption
    ): AutoLockSettings {
        return writeMutex.withLock {
            var updated = AutoLockSettings()
            dataStore.edit { prefs ->
                prefs[backgroundKey(businessId)] = option.name
                updated = prefs.toSettings(businessId)
            }
            updated
        }
    }

    private fun Preferences.toSettings(businessId: String): AutoLockSettings {
        return AutoLockSettings(
            idleTimeout = AutoLockDurationOption.fromStorage(this[idleKey(businessId)]),
            backgroundTimeout = AutoLockDurationOption.fromStorage(this[backgroundKey(businessId)])
        )
    }

    companion object {
        private fun idleKey(businessId: String) =
            stringPreferencesKey("auto_lock_idle_$businessId")

        private fun backgroundKey(businessId: String) =
            stringPreferencesKey("auto_lock_background_$businessId")
    }
}

class InMemorySecurityLockSettingsStore : SecurityLockSettingsStore {
    private val stateByBusiness = MutableStateFlow<Map<String, AutoLockSettings>>(emptyMap())
    private val mutex = Mutex()

    override suspend fun getSettings(businessId: String): AutoLockSettings {
        return stateByBusiness.value[businessId] ?: AutoLockSettings()
    }

    override fun observeSettings(businessId: String): Flow<AutoLockSettings> {
        return stateByBusiness.map { map -> map[businessId] ?: AutoLockSettings() }
    }

    override suspend fun updateIdleTimeout(
        businessId: String,
        option: AutoLockDurationOption
    ): AutoLockSettings {
        return mutex.withLock {
            val current = stateByBusiness.value[businessId] ?: AutoLockSettings()
            val updated = current.copy(idleTimeout = option)
            stateByBusiness.value = stateByBusiness.value + (businessId to updated)
            updated
        }
    }

    override suspend fun updateBackgroundTimeout(
        businessId: String,
        option: AutoLockDurationOption
    ): AutoLockSettings {
        return mutex.withLock {
            val current = stateByBusiness.value[businessId] ?: AutoLockSettings()
            val updated = current.copy(backgroundTimeout = option)
            stateByBusiness.value = stateByBusiness.value + (businessId to updated)
            updated
        }
    }
}
