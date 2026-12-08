package com.nizamkhadijah.laundrymanagement.data.preferences

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.nizamkhadijah.laundrymanagement.domain.model.ThemeMode
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

private val Context.appPreferencesDataStore: DataStore<Preferences> by preferencesDataStore(
    name = "laundry_app_preferences"
)

interface ThemePreferencesStore {
    val initialThemeMode: ThemeMode
        get() = ThemeMode.SYSTEM
    val themeMode: Flow<ThemeMode>
    suspend fun setThemeMode(mode: ThemeMode)
}

class ThemePreferencesRepository(
    private val context: Context
) : ThemePreferencesStore {

    private val themeModeKey = stringPreferencesKey("theme_mode")
    private val syncPrefs by lazy {
        context.getSharedPreferences("laundry_theme_cache", Context.MODE_PRIVATE)
    }

    override val initialThemeMode: ThemeMode
        get() = ThemeMode.fromStorageValue(syncPrefs.getString("theme_mode", null))

    override val themeMode: Flow<ThemeMode> = context.appPreferencesDataStore.data.map { prefs ->
        val stored = prefs[themeModeKey]
        if (stored != null) {
            ThemeMode.fromStorageValue(stored)
        } else {
            initialThemeMode
        }
    }

    override suspend fun setThemeMode(mode: ThemeMode) {
        syncPrefs.edit().putString("theme_mode", mode.storageValue).apply()
        context.appPreferencesDataStore.edit { prefs ->
            prefs[themeModeKey] = mode.storageValue
        }
    }
}
