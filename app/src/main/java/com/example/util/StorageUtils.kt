package com.example.util

import android.content.Context
import android.os.Environment
import android.os.StatFs
import java.io.File
import java.text.DateFormat
import java.util.Date
import java.util.Locale

object StorageUtils {

    private const val MIN_REQUIRED_BUFFER_BYTES = 10L * 1024L * 1024L // 10 MB safety buffer

    fun hasSufficientSpace(context: Context, expectedContentLength: Long): Boolean {
        val targetDir: File = context.cacheDir ?: Environment.getExternalStorageDirectory()
        return runCatching {
            val stat = StatFs(targetDir.absolutePath)
            val available = stat.availableBytes
            val needed = if (expectedContentLength > 0L) {
                expectedContentLength + MIN_REQUIRED_BUFFER_BYTES
            } else {
                MIN_REQUIRED_BUFFER_BYTES
            }
            available >= needed
        }.getOrDefault(true)
    }

    fun formatBytes(bytes: Long): String {
        if (bytes <= 0L) return "0 B"
        val kb = bytes / 1024.0
        val mb = kb / 1024.0
        val gb = mb / 1024.0
        return when {
            gb >= 1.0 -> String.format(Locale.US, "%.2f GB", gb)
            mb >= 1.0 -> String.format(Locale.US, "%.1f MB", mb)
            kb >= 1.0 -> String.format(Locale.US, "%.0f KB", kb)
            else -> "$bytes B"
        }
    }

    fun formatDuration(seconds: Int?): String? {
        if (seconds == null || seconds <= 0) return null
        val mins = seconds / 60
        val secs = seconds % 60
        val hours = mins / 60
        return if (hours > 0) {
            String.format(Locale.US, "%d:%02d:%02d", hours, mins % 60, secs)
        } else {
            String.format(Locale.US, "%d:%02d", mins, secs)
        }
    }

    fun formatDate(millis: Long): String {
        val formatter = DateFormat.getDateInstance(DateFormat.MEDIUM, Locale.getDefault())
        return formatter.format(Date(millis))
    }

    fun sanitizeFileName(rawTitle: String, fallbackPrefix: String = "SnapSave"): String {
        val clean = rawTitle
            .replace(Regex("""[^\w\s-]"""), "")
            .trim()
            .replace(Regex("""\s+"""), "_")
            .take(48)
            .ifBlank { fallbackPrefix }
        val timestamp = System.currentTimeMillis() / 1000L
        return "${clean}_${timestamp}.mp4"
    }
}
