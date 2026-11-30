package com.example.ui.history

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.domain.model.DownloadItem
import com.example.domain.repository.DownloadHistoryRepository
import com.example.util.MediaStoreSaver
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

@HiltViewModel
class HistoryViewModel @Inject constructor(
    private val historyRepository: DownloadHistoryRepository,
    private val mediaStoreSaver: MediaStoreSaver
) : ViewModel() {

    val downloads: StateFlow<List<DownloadItem>> = historyRepository.downloads
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5000),
            initialValue = emptyList()
        )

    fun doesFileExist(item: DownloadItem): Boolean {
        return mediaStoreSaver.uriExists(item.mediaStoreUri)
    }

    fun deleteItem(item: DownloadItem, deleteDeviceFile: Boolean) {
        viewModelScope.launch(Dispatchers.IO) {
            if (deleteDeviceFile) {
                mediaStoreSaver.deleteMediaStoreEntry(item.mediaStoreUri, item.thumbnailPath)
            }
            historyRepository.deleteById(item.id)
        }
    }
}
