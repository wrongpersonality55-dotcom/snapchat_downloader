package com.example.util

import android.content.ContentValues
import android.content.Context
import android.graphics.Bitmap
import android.media.MediaMetadataRetriever
import android.media.MediaScannerConnection
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import dagger.hilt.android.qualifiers.ApplicationContext
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.io.IOException
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

@Singleton
class MediaStoreSaver @Inject constructor(
    @ApplicationContext private val context: Context
) {
    data class SavedVideoResult(
        val mediaStoreUri: Uri,
        val finalFileName: String,
        val fileSizeBytes: Long,
        val localThumbnailPath: String?
    )

    suspend fun saveVideoToMovies(
        sourceFile: File,
        desiredFileName: String
    ): SavedVideoResult = withContext(Dispatchers.IO) {
        val fileSize = sourceFile.length()
        val thumbPath = extractLocalThumbnail(sourceFile, desiredFileName)

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            val resolver = context.contentResolver
            val values = ContentValues().apply {
                put(MediaStore.Video.Media.DISPLAY_NAME, desiredFileName)
                put(MediaStore.Video.Media.MIME_TYPE, "video/mp4")
                put(
                    MediaStore.Video.Media.RELATIVE_PATH,
                    "${Environment.DIRECTORY_MOVIES}/SnapSave"
                )
                put(MediaStore.Video.Media.IS_PENDING, 1)
                put(MediaStore.Video.Media.SIZE, fileSize)
            }

            val collection = MediaStore.Video.Media.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY)
            val itemUri = resolver.insert(collection, values)
                ?: throw IOException("Failed to create MediaStore entry")

            try {
                resolver.openOutputStream(itemUri)?.use { output ->
                    FileInputStream(sourceFile).use { input ->
                        input.copyTo(output, bufferSize = 32 * 1024)
                    }
                } ?: throw IOException("Failed to open MediaStore output stream")

                val publishValues = ContentValues().apply {
                    put(MediaStore.Video.Media.IS_PENDING, 0)
                }
                resolver.update(itemUri, publishValues, null, null)

                SavedVideoResult(
                    mediaStoreUri = itemUri,
                    finalFileName = desiredFileName,
                    fileSizeBytes = fileSize,
                    localThumbnailPath = thumbPath
                )
            } catch (e: Exception) {
                runCatching { resolver.delete(itemUri, null, null) }
                throw e
            }
        } else {
            @Suppress("DEPRECATION")
            val moviesDir = Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_MOVIES)
            val snapSaveDir = File(moviesDir, "SnapSave")
            if (!snapSaveDir.exists() && !snapSaveDir.mkdirs()) {
                throw IOException("Unable to create Movies/SnapSave directory")
            }

            val destFile = File(snapSaveDir, desiredFileName)
            FileInputStream(sourceFile).use { input ->
                FileOutputStream(destFile).use { output ->
                    input.copyTo(output, bufferSize = 32 * 1024)
                }
            }

            MediaScannerConnection.scanFile(
                context,
                arrayOf(destFile.absolutePath),
                arrayOf("video/mp4"),
                null
            )

            SavedVideoResult(
                mediaStoreUri = Uri.fromFile(destFile),
                finalFileName = desiredFileName,
                fileSizeBytes = destFile.length(),
                localThumbnailPath = thumbPath
            )
        }
    }

    fun uriExists(uriString: String): Boolean {
        val uri = runCatching { Uri.parse(uriString) }.getOrNull() ?: return false
        return if (uri.scheme == "file") {
            uri.path?.let { File(it).exists() } ?: false
        } else {
            runCatching {
                context.contentResolver.query(
                    uri,
                    arrayOf(MediaStore.Video.Media._ID),
                    null,
                    null,
                    null
                )?.use { cursor ->
                    cursor.moveToFirst()
                } ?: false
            }.getOrDefault(false)
        }
    }

    fun deleteMediaStoreEntry(uriString: String, localThumbnailPath: String?): Boolean {
        localThumbnailPath?.let { path ->
            runCatching { File(path).delete() }
        }
        val uri = runCatching { Uri.parse(uriString) }.getOrNull() ?: return false
        return if (uri.scheme == "file") {
            uri.path?.let { File(it).delete() } ?: false
        } else {
            runCatching {
                context.contentResolver.delete(uri, null, null) > 0
            }.getOrDefault(false)
        }
    }

    private fun extractLocalThumbnail(videoFile: File, fileName: String): String? {
        val thumbsDir = File(context.filesDir, "thumbnails").apply { mkdirs() }
        val outFile = File(thumbsDir, "${fileName.substringBeforeLast('.')}.jpg")
        val retriever = MediaMetadataRetriever()
        return try {
            retriever.setDataSource(videoFile.absolutePath)
            val bitmap = retriever.getFrameAtTime(500_000L, MediaMetadataRetriever.OPTION_CLOSEST_SYNC)
                ?: retriever.frameAtTime
            if (bitmap != null) {
                FileOutputStream(outFile).use { fos ->
                    bitmap.compress(Bitmap.CompressFormat.JPEG, 82, fos)
                }
                bitmap.recycle()
                outFile.absolutePath
            } else {
                null
            }
        } catch (_: Exception) {
            null
        } finally {
            runCatching { retriever.release() }
        }
    }
}
