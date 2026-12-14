package com.nizamkhadijah.laundrymanagement.domain.production

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import java.util.concurrent.ConcurrentHashMap
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

/**
 * Local feature flag store for DEC-093 partial handover policy (default OFF per business).
 */
interface HandoverPolicyStore {
    suspend fun isPartialHandoverEnabled(businessId: String): Boolean
    suspend fun setPartialHandoverEnabled(businessId: String, enabled: Boolean)
}

class DataStoreHandoverPolicyStore(
    private val dataStore: DataStore<Preferences>
) : HandoverPolicyStore {

    private val mutex = Mutex()

    override suspend fun isPartialHandoverEnabled(businessId: String): Boolean {
        val normalized = businessId.trim()
        if (normalized.isEmpty()) return false
        return dataStore.data.first()[preferenceKey(normalized)] ?: false
    }

    override suspend fun setPartialHandoverEnabled(businessId: String, enabled: Boolean) {
        val normalized = businessId.trim()
        require(normalized.isNotEmpty()) { "businessId tidak boleh kosong" }
        mutex.withLock {
            dataStore.edit { prefs ->
                prefs[preferenceKey(normalized)] = enabled
            }
        }
    }

    companion object {
        private fun preferenceKey(businessId: String): Preferences.Key<Boolean> =
            booleanPreferencesKey("partial_handover_enabled_$businessId")
    }
}

class InMemoryHandoverPolicyStore(
    initialOverrides: Map<String, Boolean> = emptyMap()
) : HandoverPolicyStore {

    private val flags = ConcurrentHashMap<String, Boolean>(initialOverrides)

    override suspend fun isPartialHandoverEnabled(businessId: String): Boolean {
        val normalized = businessId.trim()
        if (normalized.isEmpty()) return false
        return flags[normalized] ?: false
    }

    override suspend fun setPartialHandoverEnabled(businessId: String, enabled: Boolean) {
        val normalized = businessId.trim()
        require(normalized.isNotEmpty()) { "businessId tidak boleh kosong" }
        flags[normalized] = enabled
    }
}
