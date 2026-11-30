package com.example.domain.model

enum class DownloadStatus {
    DOWNLOADING,
    PAUSED,
    SAVING,
    COMPLETED,
    FAILED
}

data class ActiveDownloadState(
    val downloadId: String,
    val sourceUrl: String,
    val videoUrl: String,
    val title: String,
    val creatorName: String,
    val thumbnailUrl: String?,
    val durationSeconds: Int?,
    val qualityLabel: String,
    val fileName: String,
    val downloadedBytes: Long = 0L,
    val totalBytes: Long = -1L,
    val status: DownloadStatus = DownloadStatus.DOWNLOADING,
    val savedMediaUri: String? = null,
    val error: AppError? = null
) {
    val progressFraction: Float
        get() = if (totalBytes > 0L) {
            (downloadedBytes.toFloat() / totalBytes.toFloat()).coerceIn(0f, 1f)
        } else {
            0f
        }

    val progressPercent: Int
        get() = (progressFraction * 100f).toInt().coerceIn(0, 100)
}
