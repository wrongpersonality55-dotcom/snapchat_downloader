package com.example.data.local.db

import androidx.room.Entity
import androidx.room.PrimaryKey
import com.example.domain.model.DownloadItem

@Entity(tableName = "downloads")
data class DownloadEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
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
) {
    fun toDomain(): DownloadItem = DownloadItem(
        id = id,
        sourceUrl = sourceUrl,
        title = title,
        creatorName = creatorName,
        fileName = fileName,
        mediaStoreUri = mediaStoreUri,
        thumbnailPath = thumbnailPath,
        remoteThumbnailUrl = remoteThumbnailUrl,
        fileSizeBytes = fileSizeBytes,
        durationSeconds = durationSeconds,
        qualityLabel = qualityLabel,
        downloadedAtMillis = downloadedAtMillis
    )

    companion object {
        fun fromDomain(item: DownloadItem): DownloadEntity = DownloadEntity(
            id = item.id,
            sourceUrl = item.sourceUrl,
            title = item.title,
            creatorName = item.creatorName,
            fileName = item.fileName,
            mediaStoreUri = item.mediaStoreUri,
            thumbnailPath = item.thumbnailPath,
            remoteThumbnailUrl = item.remoteThumbnailUrl,
            fileSizeBytes = item.fileSizeBytes,
            durationSeconds = item.durationSeconds,
            qualityLabel = item.qualityLabel,
            downloadedAtMillis = item.downloadedAtMillis
        )
    }
}
