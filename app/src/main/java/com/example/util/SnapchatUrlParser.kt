package com.example.util

import android.net.Uri

object SnapchatUrlParser {

    private val URL_REGEX = Regex(
        """https?://(?:www\.|story\.|t\.|share\.)?snapchat\.com/[^\s"'<>]+""",
        RegexOption.IGNORE_CASE
    )

    private val ALLOWED_HOSTS = setOf(
        "snapchat.com",
        "www.snapchat.com",
        "story.snapchat.com",
        "t.snapchat.com",
        "share.snapchat.com"
    )

    fun extractFirstSnapchatUrl(rawText: String?): String? {
        if (rawText.isNullOrBlank()) return null
        val trimmed = rawText.trim()

        val match = URL_REGEX.find(trimmed)?.value
            ?: if (trimmed.startsWith("snapchat.com/", ignoreCase = true) ||
                trimmed.startsWith("www.snapchat.com/", ignoreCase = true) ||
                trimmed.startsWith("story.snapchat.com/", ignoreCase = true) ||
                trimmed.startsWith("t.snapchat.com/", ignoreCase = true)
            ) {
                "https://$trimmed"
            } else {
                return null
            }

        val cleaned = match.trimEnd('.', ',', ';', ')', ']')
        val uri = runCatching { Uri.parse(cleaned) }.getOrNull() ?: return null
        val host = uri.host?.lowercase() ?: return null
        if (host !in ALLOWED_HOSTS) return null

        val path = uri.encodedPath.orEmpty()
        if (path.isBlank() || path == "/") return null

        // Enforce HTTPS when upgrading http:// links
        return if (uri.scheme.equals("http", ignoreCase = true)) {
            uri.buildUpon().scheme("https").build().toString()
        } else {
            cleaned
        }
    }

    fun isValidSnapchatUrl(rawText: String?): Boolean {
        return extractFirstSnapchatUrl(rawText) != null
    }
}
