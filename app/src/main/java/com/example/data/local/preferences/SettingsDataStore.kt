package com.example.data.local.preferences

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.example.domain.model.DownloadQualityPreference
import com.example.domain.model.ThemeMode
import com.example.domain.model.UserPreferences
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

private val Context.settingsDataStore: DataStore<Preferences> by preferencesDataStore(
    name = "snapsave_settings"
)

@Singleton
class SettingsDataStore @Inject constructor(
    @ApplicationContext private val context: Context
) {
    private object Keys {
        val THEME_MODE = stringPreferencesKey("theme_mode")
        val QUALITY_PREF = stringPreferencesKey("quality_preference")
        val WIFI_ONLY = booleanPreferencesKey("wifi_only")
        val HAS_SEEN_NOTICE = booleanPreferencesKey("has_seen_notice")
    }

    val userPreferences: Flow<UserPreferences> = context.settingsDataStore.data.map { prefs ->
        val theme = prefs[Keys.THEME_MODE]?.let { raw ->
            runCatching { ThemeMode.valueOf(raw) }.getOrNull()
        } ?: ThemeMode.SYSTEM

        val quality = prefs[Keys.QUALITY_PREF]?.let { raw ->
            runCatching { DownloadQualityPreference.valueOf(raw) }.getOrNull()
        } ?: DownloadQualityPreference.BEST

        UserPreferences(
            themeMode = theme,
            qualityPreference = quality,
            wifiOnly = prefs[Keys.WIFI_ONLY] ?: false,
            hasSeenNotice = prefs[Keys.HAS_SEEN_NOTICE] ?: false
        )
    }

    suspend fun setThemeMode(mode: ThemeMode) {
        context.settingsDataStore.edit { prefs ->
            prefs[Keys.THEME_MODE] = mode.name
        }
    }

    suspend fun setQualityPreference(preference: DownloadQualityPreference) {
        context.settingsDataStore.edit { prefs ->
            prefs[Keys.QUALITY_PREF] = preference.name
        }
    }

    suspend fun setWifiOnly(enabled: Boolean) {
        context.settingsDataStore.edit { prefs ->
            prefs[Keys.WIFI_ONLY] = enabled
        }
    }

    suspend fun setNoticeSeen(seen: Boolean) {
        context.settingsDataStore.edit { prefs ->
            prefs[Keys.HAS_SEEN_NOTICE] = seen
        }
    }
}
