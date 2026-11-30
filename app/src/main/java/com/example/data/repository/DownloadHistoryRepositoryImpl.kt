package com.example.data.repository

import com.example.data.local.db.DownloadDao
import com.example.data.local.db.DownloadEntity
import com.example.domain.model.DownloadItem
import com.example.domain.repository.DownloadHistoryRepository
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

@Singleton
class DownloadHistoryRepositoryImpl @Inject constructor(
    private val downloadDao: DownloadDao
) : DownloadHistoryRepository {

    override val downloads: Flow<List<DownloadItem>> =
        downloadDao.observeAllDownloads().map { list -> list.map { it.toDomain() } }

    override suspend fun insert(item: DownloadItem): Long {
        return downloadDao.insertDownload(DownloadEntity.fromDomain(item))
    }

    override suspend fun deleteById(id: Long) {
        downloadDao.deleteById(id)
    }

    override suspend fun clearAll() {
        downloadDao.clearAll()
    }
}
