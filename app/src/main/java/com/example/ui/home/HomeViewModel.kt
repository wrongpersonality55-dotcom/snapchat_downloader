package com.example.ui.home

import android.content.Context
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.domain.model.ActiveDownloadState
import com.example.domain.model.AppError
import com.example.domain.model.DownloadStatus
import com.example.domain.model.SnapchatMedia
import com.example.domain.model.UserPreferences
import com.example.domain.model.VideoQualityOption
import com.example.domain.repository.SettingsRepository
import com.example.domain.usecase.ResolveSnapchatLinkUseCase
import com.example.service.DownloadForegroundService
import com.example.service.DownloadStateHolder
import com.example.util.NetworkMonitor
import com.example.util.SnapchatUrlParser
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

sealed interface LinkResolveState {
    data object Idle : LinkResolveState
    data object Resolving : LinkResolveState
    data class Preview(
        val media: SnapchatMedia,
        val selectedQuality: VideoQualityOption
    ) : LinkResolveState
    data class Error(val error: AppError) : LinkResolveState
}

data class HomeUiState(
    val urlInput: String = "",
    val resolveState: LinkResolveState = LinkResolveState.Idle,
    val fromClipboardDetected: Boolean = false
)

@HiltViewModel
class HomeViewModel @Inject constructor(
    private val resolveSnapchatLinkUseCase: ResolveSnapchatLinkUseCase,
    private val settingsRepository: SettingsRepository,
    private val downloadStateHolder: DownloadStateHolder,
    private val networkMonitor: NetworkMonitor
) : ViewModel() {

    private val _uiState = MutableStateFlow(HomeUiState())
    val uiState: StateFlow<HomeUiState> = _uiState.asStateFlow()

    val activeDownload: StateFlow<ActiveDownloadState?> = downloadStateHolder.activeDownload

    val userPreferences: StateFlow<UserPreferences> = settingsRepository.userPreferences
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5000),
            initialValue = UserPreferences()
        )

    private var resolveJob: Job? = null
    private var lastAutoDetectedClipboardUrl: String? = null

    fun onUrlInputChange(newValue: String) {
        val currentState = _uiState.value
        if (newValue == currentState.urlInput) return
        _uiState.update {
            it.copy(
                urlInput = newValue,
                fromClipboardDetected = false,
                resolveState = if (newValue.isBlank()) LinkResolveState.Idle else it.resolveState
            )
        }
    }

    fun clearInput() {
        resolveJob?.cancel()
        _uiState.update {
            it.copy(
                urlInput = "",
                resolveState = LinkResolveState.Idle,
                fromClipboardDetected = false
            )
        }
    }

    fun onPasteText(clipboardText: String?) {
        if (clipboardText.isNullOrBlank()) return
        val extracted = SnapchatUrlParser.extractFirstSnapchatUrl(clipboardText)
        val textToUse = extracted ?: clipboardText.trim()
        lastAutoDetectedClipboardUrl = textToUse
        _uiState.update {
            it.copy(
                urlInput = textToUse,
                fromClipboardDetected = false
            )
        }
        if (extracted != null) {
            resolveUrl(extracted)
        } else {
            _uiState.update { it.copy(resolveState = LinkResolveState.Error(AppError.InvalidLink)) }
        }
    }

    fun onAutoDetectedClipboard(clipboardText: String?) {
        val extracted = SnapchatUrlParser.extractFirstSnapchatUrl(clipboardText) ?: return
        if (extracted == lastAutoDetectedClipboardUrl) return
        if (_uiState.value.urlInput.isNotBlank()) return

        lastAutoDetectedClipboardUrl = extracted
        _uiState.update {
            it.copy(
                urlInput = extracted,
                fromClipboardDetected = true
            )
        }
        resolveUrl(extracted)
    }

    fun onSharedUrlReceived(rawText: String?) {
        val extracted = SnapchatUrlParser.extractFirstSnapchatUrl(rawText)
        if (extracted == null) {
            if (!rawText.isNullOrBlank()) {
                _uiState.update {
                    it.copy(
                        urlInput = rawText.trim(),
                        fromClipboardDetected = false,
                        resolveState = LinkResolveState.Error(AppError.InvalidLink)
                    )
                }
            }
            return
        }
        lastAutoDetectedClipboardUrl = extracted
        _uiState.update {
            it.copy(
                urlInput = extracted,
                fromClipboardDetected = false
            )
        }
        resolveUrl(extracted)
    }

    fun onPrimaryDownloadAction(context: Context) {
        val state = _uiState.value
        val preview = state.resolveState as? LinkResolveState.Preview
        val normalizedInput = SnapchatUrlParser.extractFirstSnapchatUrl(state.urlInput)

        if (preview != null && normalizedInput == preview.media.sourceUrl) {
            startDownload(context, preview.media, preview.selectedQuality)
        } else {
            resolveUrl(state.urlInput)
        }
    }

    fun resolveCurrentInput() {
        resolveUrl(_uiState.value.urlInput)
    }

    private fun resolveUrl(input: String) {
        resolveJob?.cancel()
        resolveJob = viewModelScope.launch {
            _uiState.update { it.copy(resolveState = LinkResolveState.Resolving) }
            val result = resolveSnapchatLinkUseCase(input)
            result.fold(
                onSuccess = { media ->
                    val preferred = media.selectPreferredQuality(userPreferences.value.qualityPreference)
                    _uiState.update {
                        it.copy(
                            urlInput = media.sourceUrl,
                            resolveState = LinkResolveState.Preview(media, preferred)
                        )
                    }
                },
                onFailure = { throwable ->
                    val appError = (throwable as? AppError) ?: AppError.Generic
                    _uiState.update {
                        it.copy(resolveState = LinkResolveState.Error(appError))
                    }
                }
            )
        }
    }

    fun selectQuality(option: VideoQualityOption) {
        _uiState.update { current ->
            val preview = current.resolveState as? LinkResolveState.Preview ?: return@update current
            current.copy(resolveState = preview.copy(selectedQuality = option))
        }
    }

    fun startDownloadFromPreview(context: Context) {
        val preview = _uiState.value.resolveState as? LinkResolveState.Preview ?: return
        startDownload(context, preview.media, preview.selectedQuality)
    }

    private fun startDownload(
        context: Context,
        media: SnapchatMedia,
        quality: VideoQualityOption
    ) {
        if (!networkMonitor.isConnected()) {
            _uiState.update { it.copy(resolveState = LinkResolveState.Error(AppError.NoInternet)) }
            return
        }
        if (userPreferences.value.wifiOnly && !networkMonitor.isWifiConnected()) {
            _uiState.update { it.copy(resolveState = LinkResolveState.Error(AppError.WifiOnlyRequired)) }
            return
        }

        val currentDownload = activeDownload.value
        if (currentDownload != null &&
            (currentDownload.status == DownloadStatus.DOWNLOADING || currentDownload.status == DownloadStatus.SAVING)
        ) {
            return
        }

        DownloadForegroundService.startDownload(
            context = context,
            videoUrl = quality.url,
            sourceUrl = media.sourceUrl,
            title = media.title,
            creatorName = media.creatorName,
            thumbnailUrl = media.thumbnailUrl,
            durationSeconds = media.durationSeconds,
            qualityLabel = quality.label
        )
    }

    fun pauseDownload(context: Context) {
        DownloadForegroundService.pauseDownload(context)
    }

    fun resumeDownload(context: Context) {
        DownloadForegroundService.resumeDownload(context)
    }

    fun cancelDownload(context: Context) {
        DownloadForegroundService.cancelDownload(context)
    }

    fun dismissActiveDownload() {
        downloadStateHolder.clear()
    }
}
