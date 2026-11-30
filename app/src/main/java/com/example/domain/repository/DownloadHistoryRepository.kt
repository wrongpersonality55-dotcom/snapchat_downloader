package com.example.domain.repository

import com.example.domain.model.DownloadItem
import kotlinx.coroutines.flow.Flow

interface DownloadHistoryRepository {
    val downloads: Flow<List<DownloadItem>>
    suspend fun insert(item: DownloadItem): Long
    suspend fun deleteById(id: Long)
    suspend fun clearAll()
}
