package com.nizamkhadijah.laundrymanagement.domain.security

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import java.util.UUID
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

interface InstallationIdentityStore {
    suspend fun getOrCreateInstallationId(): String
}

class DataStoreInstallationIdentityStore(
    private val dataStore: DataStore<Preferences>,
    private val uuidGenerator: () -> String = { UUID.randomUUID().toString() }
) : InstallationIdentityStore {

    private val mutex = Mutex()

    override suspend fun getOrCreateInstallationId(): String {
        val existing = dataStore.data.first()[APP_INSTALLATION_ID_KEY]?.trim()
        if (!existing.isNullOrEmpty()) {
            return existing
        }

        return mutex.withLock {
            val rechecked = dataStore.data.first()[APP_INSTALLATION_ID_KEY]?.trim()
            if (!rechecked.isNullOrEmpty()) {
                return@withLock rechecked
            }
            val generated = uuidGenerator().trim()
            require(generated.isNotEmpty()) { "app_installation_id tidak boleh kosong" }
            dataStore.edit { preferences ->
                preferences[APP_INSTALLATION_ID_KEY] = generated
            }
            generated
        }
    }

    companion object {
        private val APP_INSTALLATION_ID_KEY = stringPreferencesKey("app_installation_id")
    }
}

class InMemoryInstallationIdentityStore(
    private val uuidGenerator: () -> String = { UUID.randomUUID().toString() }
) : InstallationIdentityStore {

    private val mutex = Mutex()

    @Volatile
    private var installationId: String? = null

    override suspend fun getOrCreateInstallationId(): String {
        installationId?.let { return it }
        return mutex.withLock {
            installationId ?: uuidGenerator().also { installationId = it }
        }
    }
}
