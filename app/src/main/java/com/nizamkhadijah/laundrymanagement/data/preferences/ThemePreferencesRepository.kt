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
    val themeMode: Flow<ThemeMode>
    suspend fun setThemeMode(mode: ThemeMode)
}

class ThemePreferencesRepository(
    private val context: Context
) : ThemePreferencesStore {

    private val themeModeKey = stringPreferencesKey("theme_mode")

    override val themeMode: Flow<ThemeMode> = context.appPreferencesDataStore.data.map { prefs ->
        ThemeMode.fromStorageValue(prefs[themeModeKey])
    }

    override suspend fun setThemeMode(mode: ThemeMode) {
        context.appPreferencesDataStore.edit { prefs ->
            prefs[themeModeKey] = mode.storageValue
        }
    }
}
