package com.example.service

import com.example.domain.model.ActiveDownloadState
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

@Singleton
class DownloadStateHolder @Inject constructor() {

    private val _activeDownload = MutableStateFlow<ActiveDownloadState?>(null)
    val activeDownload: StateFlow<ActiveDownloadState?> = _activeDownload.asStateFlow()

    fun update(state: ActiveDownloadState?) {
        _activeDownload.value = state
    }

    fun clear() {
        _activeDownload.value = null
    }
}
