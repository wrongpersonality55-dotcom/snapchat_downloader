package com.example.domain.repository

import com.example.domain.model.DownloadQualityPreference
import com.example.domain.model.ThemeMode
import com.example.domain.model.UserPreferences
import kotlinx.coroutines.flow.Flow

interface SettingsRepository {
    val userPreferences: Flow<UserPreferences>
    suspend fun setThemeMode(mode: ThemeMode)
    suspend fun setQualityPreference(preference: DownloadQualityPreference)
    suspend fun setWifiOnly(enabled: Boolean)
    suspend fun setNoticeSeen(seen: Boolean)
}
