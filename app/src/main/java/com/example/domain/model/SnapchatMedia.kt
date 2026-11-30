package com.example.domain.model

data class VideoQualityOption(
    val id: String,
    val label: String,
    val url: String,
    val resolutionHeight: Int? = null
)

data class SnapchatMedia(
    val sourceUrl: String,
    val title: String,
    val creatorName: String,
    val thumbnailUrl: String?,
    val durationSeconds: Int?,
    val qualityOptions: List<VideoQualityOption>
) {
    fun selectPreferredQuality(preference: DownloadQualityPreference): VideoQualityOption {
        if (qualityOptions.size <= 1) return qualityOptions.first()
        val sortedByHeightDesc = qualityOptions.sortedByDescending { it.resolutionHeight ?: 0 }
        return when (preference) {
            DownloadQualityPreference.BEST -> sortedByHeightDesc.first()
            DownloadQualityPreference.BALANCED -> {
                sortedByHeightDesc.firstOrNull { (it.resolutionHeight ?: 0) <= 720 }
                    ?: sortedByHeightDesc[sortedByHeightDesc.size / 2]
            }
            DownloadQualityPreference.DATA_SAVER -> sortedByHeightDesc.last()
        }
    }
}

data class DownloadItem(
    val id: Long = 0,
    val sourceUrl: String,
    val title: String,
    val creatorName: String,
    val fileName: String,
    val mediaStoreUri: String,
    val thumbnailPath: String?,
    val remoteThumbnailUrl: String?,
    val fileSizeBytes: Long,
    val durationSeconds: Int?,
    val qualityLabel: String,
    val downloadedAtMillis: Long
)

enum class ThemeMode {
    SYSTEM,
    LIGHT,
    DARK
}

enum class DownloadQualityPreference {
    BEST,
    BALANCED,
    DATA_SAVER
}

data class UserPreferences(
    val themeMode: ThemeMode = ThemeMode.SYSTEM,
    val qualityPreference: DownloadQualityPreference = DownloadQualityPreference.BEST,
    val wifiOnly: Boolean = false,
    val hasSeenNotice: Boolean = false
)
