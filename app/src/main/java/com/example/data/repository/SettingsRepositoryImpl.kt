package com.example.data.repository

import com.example.data.local.preferences.SettingsDataStore
import com.example.domain.model.DownloadQualityPreference
import com.example.domain.model.ThemeMode
import com.example.domain.model.UserPreferences
import com.example.domain.repository.SettingsRepository
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.flow.Flow

@Singleton
class SettingsRepositoryImpl @Inject constructor(
    private val settingsDataStore: SettingsDataStore
) : SettingsRepository {

    override val userPreferences: Flow<UserPreferences> = settingsDataStore.userPreferences

    override suspend fun setThemeMode(mode: ThemeMode) {
        settingsDataStore.setThemeMode(mode)
    }

    override suspend fun setQualityPreference(preference: DownloadQualityPreference) {
        settingsDataStore.setQualityPreference(preference)
    }

    override suspend fun setWifiOnly(enabled: Boolean) {
        settingsDataStore.setWifiOnly(enabled)
    }

    override suspend fun setNoticeSeen(seen: Boolean) {
        settingsDataStore.setNoticeSeen(seen)
    }
}
