package com.example.service

import android.app.Notification
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.IBinder
import androidx.core.app.NotificationCompat
import androidx.core.app.ServiceCompat
import com.example.MainActivity
import com.example.R
import com.example.SnapSaveApplication
import com.example.domain.model.ActiveDownloadState
import com.example.domain.model.AppError
import com.example.domain.model.DownloadItem
import com.example.domain.model.DownloadStatus
import com.example.domain.repository.DownloadHistoryRepository
import com.example.domain.repository.SettingsRepository
import com.example.util.MediaStoreSaver
import com.example.util.NetworkMonitor
import com.example.util.StorageUtils
import dagger.hilt.android.AndroidEntryPoint
import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import java.net.ConnectException
import java.net.SocketTimeoutException
import java.net.UnknownHostException
import java.util.UUID
import javax.inject.Inject
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import okhttp3.OkHttpClient
import okhttp3.Request

@AndroidEntryPoint
class DownloadForegroundService : Service() {

    @Inject lateinit var okHttpClient: OkHttpClient
    @Inject lateinit var downloadStateHolder: DownloadStateHolder
    @Inject lateinit var mediaStoreSaver: MediaStoreSaver
    @Inject lateinit var historyRepository: DownloadHistoryRepository
    @Inject lateinit var settingsRepository: SettingsRepository
    @Inject lateinit var networkMonitor: NetworkMonitor

    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private var downloadJob: Job? = null
    private var currentPartFile: File? = null

    @Volatile
    private var isPausedByUser: Boolean = false

    @Volatile
    private var isCancelledByUser: Boolean = false

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_START -> {
                val videoUrl = intent.getStringExtra(EXTRA_VIDEO_URL) ?: return START_NOT_STICKY
                val sourceUrl = intent.getStringExtra(EXTRA_SOURCE_URL).orEmpty()
                val title = intent.getStringExtra(EXTRA_TITLE) ?: getString(R.string.home_preview_untitled)
                val creator = intent.getStringExtra(EXTRA_CREATOR) ?: getString(R.string.home_preview_creator_unknown)
                val thumbnailUrl = intent.getStringExtra(EXTRA_THUMBNAIL_URL)
                val durationSec = intent.getIntExtra(EXTRA_DURATION_SEC, -1).takeIf { it > 0 }
                val qualityLabel = intent.getStringExtra(EXTRA_QUALITY_LABEL) ?: "Original MP4"
                val fileName = intent.getStringExtra(EXTRA_FILE_NAME)
                    ?: StorageUtils.sanitizeFileName(title)

                val initialState = ActiveDownloadState(
                    downloadId = UUID.randomUUID().toString(),
                    sourceUrl = sourceUrl,
                    videoUrl = videoUrl,
                    title = title,
                    creatorName = creator,
                    thumbnailUrl = thumbnailUrl,
                    durationSeconds = durationSec,
                    qualityLabel = qualityLabel,
                    fileName = fileName,
                    status = DownloadStatus.DOWNLOADING
                )
                startOrResumeDownload(initialState, resetPartFile = true)
            }

            ACTION_PAUSE -> {
                pauseCurrentDownload()
            }

            ACTION_RESUME -> {
                val existing = downloadStateHolder.activeDownload.value
                if (existing != null &&
                    (existing.status == DownloadStatus.PAUSED || existing.status == DownloadStatus.FAILED)
                ) {
                    startOrResumeDownload(
                        existing.copy(status = DownloadStatus.DOWNLOADING, error = null),
                        resetPartFile = false
                    )
                }
            }

            ACTION_CANCEL -> {
                cancelCurrentDownload()
            }
        }
        return START_NOT_STICKY
    }

    private fun startOrResumeDownload(state: ActiveDownloadState, resetPartFile: Boolean) {
        downloadJob?.cancel()
        isPausedByUser = false
        isCancelledByUser = false

        val downloadsDir = File(cacheDir, "downloads").apply { mkdirs() }
        val partFile = File(downloadsDir, "${state.downloadId}.part")
        if (resetPartFile && partFile.exists()) {
            partFile.delete()
        }
        currentPartFile = partFile

        val existingBytes = if (partFile.exists()) partFile.length() else 0L
        val activeState = state.copy(downloadedBytes = existingBytes)
        downloadStateHolder.update(activeState)
        promoteToForeground(activeState)

        downloadJob = serviceScope.launch {
            executeDownload(activeState, partFile)
        }
    }

    private suspend fun executeDownload(initialState: ActiveDownloadState, partFile: File) {
        var currentState = initialState
        try {
            val prefs = settingsRepository.userPreferences.first()
            if (!networkMonitor.isConnected()) {
                failDownload(currentState, AppError.NoInternet)
                return
            }
            if (prefs.wifiOnly && !networkMonitor.isWifiConnected()) {
                failDownload(currentState, AppError.WifiOnlyRequired)
                return
            }

            val existingBytes = if (partFile.exists()) partFile.length() else 0L
            val requestBuilder = Request.Builder().url(currentState.videoUrl)
            if (existingBytes > 0L) {
                requestBuilder.header("Range", "bytes=$existingBytes-")
            }

            val call = okHttpClient.newCall(requestBuilder.build())
            call.execute().use { response ->
                // If server rejected the range (416) or didn't support partial content, restart cleanly.
                val isPartial = response.code == 206
                if (response.code == 416) {
                    partFile.delete()
                    val restarted = currentState.copy(downloadedBytes = 0L, totalBytes = -1L)
                    executeDownload(restarted, partFile)
                    return
                }
                if (response.code == 401 || response.code == 403 || response.code == 404 || response.code == 410) {
                    failDownload(currentState, AppError.PrivateOrUnavailable)
                    return
                }
                if (!response.isSuccessful) {
                    failDownload(currentState, AppError.Generic)
                    return
                }

                val body = response.body ?: run {
                    failDownload(currentState, AppError.Generic)
                    return
                }

                val appendMode = isPartial && existingBytes > 0L
                val startOffset = if (appendMode) existingBytes else 0L
                val contentLen = body.contentLength()
                val totalBytes = if (contentLen > 0L) startOffset + contentLen else -1L

                if (!StorageUtils.hasSufficientSpace(applicationContext, contentLen)) {
                    failDownload(currentState, AppError.StorageFull)
                    return
                }

                currentState = currentState.copy(
                    downloadedBytes = startOffset,
                    totalBytes = totalBytes,
                    status = DownloadStatus.DOWNLOADING
                )
                downloadStateHolder.update(currentState)
                updateNotification(currentState)

                var downloaded = startOffset
                var lastNotifiedMillis = 0L
                val buffer = ByteArray(16 * 1024)

                body.byteStream().use { input ->
                    FileOutputStream(partFile, appendMode).use { output ->
                        while (serviceScope.isActive && !isPausedByUser && !isCancelledByUser) {
                            val read = input.read(buffer)
                            if (read == -1) break
                            output.write(buffer, 0, read)
                            downloaded += read

                            val now = System.currentTimeMillis()
                            if (now - lastNotifiedMillis >= 200L) {
                                lastNotifiedMillis = now
                                currentState = currentState.copy(downloadedBytes = downloaded)
                                downloadStateHolder.update(currentState)
                                updateNotification(currentState)
                            }
                        }
                    }
                }

                if (isCancelledByUser) {
                    partFile.delete()
                    return
                }

                if (isPausedByUser) {
                    currentState = currentState.copy(
                        downloadedBytes = partFile.length(),
                        status = DownloadStatus.PAUSED
                    )
                    downloadStateHolder.update(currentState)
                    updateNotification(currentState)
                    return
                }

                // Download stream finished: save to MediaStore in Movies/SnapSave
                val savingState = currentState.copy(
                    downloadedBytes = partFile.length(),
                    totalBytes = partFile.length(),
                    status = DownloadStatus.SAVING
                )
                downloadStateHolder.update(savingState)
                updateNotification(savingState)

                val savedResult = mediaStoreSaver.saveVideoToMovies(
                    sourceFile = partFile,
                    desiredFileName = currentState.fileName
                )
                partFile.delete()

                historyRepository.insert(
                    DownloadItem(
                        sourceUrl = currentState.sourceUrl,
                        title = currentState.title,
                        creatorName = currentState.creatorName,
                        fileName = savedResult.finalFileName,
                        mediaStoreUri = savedResult.mediaStoreUri.toString(),
                        thumbnailPath = savedResult.localThumbnailPath,
                        remoteThumbnailUrl = currentState.thumbnailUrl,
                        fileSizeBytes = savedResult.fileSizeBytes,
                        durationSeconds = currentState.durationSeconds,
                        qualityLabel = currentState.qualityLabel,
                        downloadedAtMillis = System.currentTimeMillis()
                    )
                )

                val completedState = savingState.copy(
                    status = DownloadStatus.COMPLETED,
                    savedMediaUri = savedResult.mediaStoreUri.toString()
                )
                downloadStateHolder.update(completedState)
                postCompletionNotification(completedState)
                ServiceCompat.stopForeground(this@DownloadForegroundService, ServiceCompat.STOP_FOREGROUND_REMOVE)
                stopSelf()
            }
        } catch (_: CancellationException) {
            if (isPausedByUser) {
                val pausedState = currentState.copy(
                    downloadedBytes = if (partFile.exists()) partFile.length() else currentState.downloadedBytes,
                    status = DownloadStatus.PAUSED
                )
                downloadStateHolder.update(pausedState)
                updateNotification(pausedState)
            }
        } catch (_: UnknownHostException) {
            failDownload(currentState, AppError.NoInternet)
        } catch (_: ConnectException) {
            failDownload(currentState, AppError.NoInternet)
        } catch (_: SocketTimeoutException) {
            failDownload(currentState, AppError.Generic)
        } catch (io: IOException) {
            val msg = io.message.orEmpty().lowercase()
            val error = if (msg.contains("enospc") || msg.contains("no space")) {
                AppError.StorageFull
            } else if (!networkMonitor.isConnected()) {
                AppError.NoInternet
            } else {
                AppError.Generic
            }
            failDownload(currentState, error)
        } catch (_: Exception) {
            failDownload(currentState, AppError.Generic)
        }
    }

    private fun pauseCurrentDownload() {
        val current = downloadStateHolder.activeDownload.value ?: return
        if (current.status != DownloadStatus.DOWNLOADING) return
        isPausedByUser = true
        downloadJob?.cancel()
        val pausedBytes = currentPartFile?.takeIf { it.exists() }?.length() ?: current.downloadedBytes
        val pausedState = current.copy(
            downloadedBytes = pausedBytes,
            status = DownloadStatus.PAUSED
        )
        downloadStateHolder.update(pausedState)
        updateNotification(pausedState)
    }

    private fun cancelCurrentDownload() {
        isCancelledByUser = true
        isPausedByUser = false
        downloadJob?.cancel()
        currentPartFile?.let { file ->
            if (file.exists()) file.delete()
        }
        downloadStateHolder.clear()
        ServiceCompat.stopForeground(this, ServiceCompat.STOP_FOREGROUND_REMOVE)
        stopSelf()
    }

    private fun failDownload(state: ActiveDownloadState, error: AppError) {
        if (isPausedByUser || isCancelledByUser) return
        val failed = state.copy(status = DownloadStatus.FAILED, error = error)
        downloadStateHolder.update(failed)
        postFailureNotification(failed)
        ServiceCompat.stopForeground(this, ServiceCompat.STOP_FOREGROUND_REMOVE)
        stopSelf()
    }

    private fun promoteToForeground(state: ActiveDownloadState) {
        val notification = buildProgressNotification(state)
        val serviceType = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC
        } else {
            0
        }
        ServiceCompat.startForeground(this, PROGRESS_NOTIFICATION_ID, notification, serviceType)
    }

    private fun updateNotification(state: ActiveDownloadState) {
        val manager = getSystemService(NotificationManager::class.java) ?: return
        manager.notify(PROGRESS_NOTIFICATION_ID, buildProgressNotification(state))
    }

    private fun buildProgressNotification(state: ActiveDownloadState): Notification {
        val contentIntent = PendingIntent.getActivity(
            this,
            0,
            Intent(this, MainActivity::class.java).apply {
                flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
            },
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val titleText = when (state.status) {
            DownloadStatus.DOWNLOADING -> getString(R.string.notification_title_downloading)
            DownloadStatus.PAUSED -> getString(R.string.notification_title_paused)
            DownloadStatus.SAVING -> getString(R.string.notification_title_saving)
            else -> getString(R.string.notification_title_downloading)
        }

        val progressText = if (state.totalBytes > 0L) {
            "${state.progressPercent}% - ${StorageUtils.formatBytes(state.downloadedBytes)} / ${StorageUtils.formatBytes(state.totalBytes)}"
        } else {
            StorageUtils.formatBytes(state.downloadedBytes)
        }

        val builder = NotificationCompat.Builder(this, SnapSaveApplication.DOWNLOAD_CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_stat_download)
            .setContentTitle("$titleText: ${state.title}")
            .setContentText(progressText)
            .setContentIntent(contentIntent)
            .setOnlyAlertOnce(true)
            .setOngoing(state.status == DownloadStatus.DOWNLOADING || state.status == DownloadStatus.SAVING)
            .setPriority(NotificationCompat.PRIORITY_LOW)

        if (state.status == DownloadStatus.SAVING) {
            builder.setProgress(0, 0, true)
        } else {
            val indeterminate = state.totalBytes <= 0L
            builder.setProgress(100, state.progressPercent, indeterminate)
        }

        if (state.status == DownloadStatus.DOWNLOADING) {
            builder.addAction(
                0,
                getString(R.string.download_action_pause),
                serviceActionIntent(ACTION_PAUSE, 101)
            )
        } else if (state.status == DownloadStatus.PAUSED) {
            builder.addAction(
                0,
                getString(R.string.download_action_resume),
                serviceActionIntent(ACTION_RESUME, 102)
            )
        }

        if (state.status != DownloadStatus.SAVING) {
            builder.addAction(
                0,
                getString(R.string.download_action_cancel),
                serviceActionIntent(ACTION_CANCEL, 103)
            )
        }

        return builder.build()
    }

    private fun postCompletionNotification(state: ActiveDownloadState) {
        val manager = getSystemService(NotificationManager::class.java) ?: return
        val contentIntent = PendingIntent.getActivity(
            this,
            0,
            Intent(this, MainActivity::class.java).apply {
                flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
            },
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val notification = NotificationCompat.Builder(this, SnapSaveApplication.DOWNLOAD_CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_stat_download)
            .setContentTitle(getString(R.string.notification_title_complete))
            .setContentText(state.fileName)
            .setContentIntent(contentIntent)
            .setAutoCancel(true)
            .setPriority(NotificationCompat.PRIORITY_LOW)
            .build()

        manager.notify(RESULT_NOTIFICATION_ID, notification)
    }

    private fun postFailureNotification(state: ActiveDownloadState) {
        val manager = getSystemService(NotificationManager::class.java) ?: return
        val notification = NotificationCompat.Builder(this, SnapSaveApplication.DOWNLOAD_CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_stat_download)
            .setContentTitle(getString(R.string.notification_title_failed))
            .setContentText(state.title)
            .setAutoCancel(true)
            .setPriority(NotificationCompat.PRIORITY_LOW)
            .build()

        manager.notify(RESULT_NOTIFICATION_ID, notification)
    }

    private fun serviceActionIntent(action: String, requestCode: Int): PendingIntent {
        val intent = Intent(this, DownloadForegroundService::class.java).apply {
            this.action = action
        }
        return PendingIntent.getService(
            this,
            requestCode,
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
    }

    override fun onDestroy() {
        downloadJob?.cancel()
        serviceScope.cancel()
        super.onDestroy()
    }

    companion object {
        const val ACTION_START = "com.example.action.START_DOWNLOAD"
        const val ACTION_PAUSE = "com.example.action.PAUSE_DOWNLOAD"
        const val ACTION_RESUME = "com.example.action.RESUME_DOWNLOAD"
        const val ACTION_CANCEL = "com.example.action.CANCEL_DOWNLOAD"

        const val EXTRA_VIDEO_URL = "extra_video_url"
        const val EXTRA_SOURCE_URL = "extra_source_url"
        const val EXTRA_TITLE = "extra_title"
        const val EXTRA_CREATOR = "extra_creator"
        const val EXTRA_THUMBNAIL_URL = "extra_thumbnail_url"
        const val EXTRA_DURATION_SEC = "extra_duration_sec"
        const val EXTRA_QUALITY_LABEL = "extra_quality_label"
        const val EXTRA_FILE_NAME = "extra_file_name"

        private const val PROGRESS_NOTIFICATION_ID = 4101
        private const val RESULT_NOTIFICATION_ID = 4102

        fun startDownload(
            context: Context,
            videoUrl: String,
            sourceUrl: String,
            title: String,
            creatorName: String,
            thumbnailUrl: String?,
            durationSeconds: Int?,
            qualityLabel: String
        ) {
            val intent = Intent(context, DownloadForegroundService::class.java).apply {
                action = ACTION_START
                putExtra(EXTRA_VIDEO_URL, videoUrl)
                putExtra(EXTRA_SOURCE_URL, sourceUrl)
                putExtra(EXTRA_TITLE, title)
                putExtra(EXTRA_CREATOR, creatorName)
                putExtra(EXTRA_THUMBNAIL_URL, thumbnailUrl)
                putExtra(EXTRA_DURATION_SEC, durationSeconds ?: -1)
                putExtra(EXTRA_QUALITY_LABEL, qualityLabel)
                putExtra(EXTRA_FILE_NAME, StorageUtils.sanitizeFileName(title))
            }
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                context.startForegroundService(intent)
            } else {
                context.startService(intent)
            }
        }

        fun pauseDownload(context: Context) {
            context.startService(
                Intent(context, DownloadForegroundService::class.java).apply {
                    action = ACTION_PAUSE
                }
            )
        }

        fun resumeDownload(context: Context) {
            val intent = Intent(context, DownloadForegroundService::class.java).apply {
                action = ACTION_RESUME
            }
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                context.startForegroundService(intent)
            } else {
                context.startService(intent)
            }
        }

        fun cancelDownload(context: Context) {
            context.startService(
                Intent(context, DownloadForegroundService::class.java).apply {
                    action = ACTION_CANCEL
                }
            )
        }
    }
}
