package com.example.data.remote

import com.example.domain.model.AppError
import com.example.domain.model.SnapchatMedia
import com.example.domain.model.VideoQualityOption
import javax.inject.Inject
import javax.inject.Singleton
import org.json.JSONArray
import org.json.JSONObject
import org.jsoup.Jsoup
import org.jsoup.nodes.Document

@Singleton
class SnapchatHtmlParser @Inject constructor() {

    fun parse(html: String, resolvedUrl: String): Result<SnapchatMedia> {
        val doc: Document = Jsoup.parse(html, resolvedUrl)

        val qualityCollector = linkedMapOf<String, VideoQualityOption>()
        var title: String? = null
        var creatorName: String? = null
        var thumbnailUrl: String? = null
        var durationSeconds: Int? = null

        // 1. Parse __NEXT_DATA__ JSON payload (primary source for Spotlight & Public Stories)
        doc.selectFirst("script#__NEXT_DATA__")?.data()?.takeIf { it.isNotBlank() }?.let { jsonRaw ->
            runCatching {
                val root = JSONObject(jsonRaw)
                val extracted = extractFromNextData(root)
                extracted.qualities.forEach { q -> qualityCollector.putIfAbsent(q.url, q) }
                title = title ?: extracted.title
                creatorName = creatorName ?: extracted.creatorName
                thumbnailUrl = thumbnailUrl ?: extracted.thumbnailUrl
                durationSeconds = durationSeconds ?: extracted.durationSeconds
            }
        }

        // 2. Parse JSON-LD scripts (VideoObject / @graph)
        doc.select("script[type=application/ld+json]").forEach { script ->
            val raw = script.data().trim()
            if (raw.isNotEmpty()) {
                runCatching {
                    val extracted = extractFromJsonLd(raw)
                    extracted.qualities.forEach { q -> qualityCollector.putIfAbsent(q.url, q) }
                    title = title ?: extracted.title
                    creatorName = creatorName ?: extracted.creatorName
                    thumbnailUrl = thumbnailUrl ?: extracted.thumbnailUrl
                    durationSeconds = durationSeconds ?: extracted.durationSeconds
                }
            }
        }

        // 3. Parse OpenGraph and Twitter meta tags
        val ogVideoUrls = listOfNotNull(
            metaContent(doc, "meta[property=og:video:secure_url]"),
            metaContent(doc, "meta[property=og:video:url]"),
            metaContent(doc, "meta[property=og:video]"),
            metaContent(doc, "meta[name=twitter:player:stream]")
        ).filter { isLikelyVideoUrl(it) }

        ogVideoUrls.forEachIndexed { index, url ->
            val cleanUrl = normalizeUrl(url)
            qualityCollector.putIfAbsent(
                cleanUrl,
                VideoQualityOption(
                    id = "og_$index",
                    label = if (qualityCollector.isEmpty()) "Original MP4" else "Standard MP4",
                    url = cleanUrl,
                    resolutionHeight = metaContent(doc, "meta[property=og:video:height]")?.toIntOrNull()
                )
            )
        }

        // 4. Fallback to <video> / <source> elements in DOM
        if (qualityCollector.isEmpty()) {
            doc.select("video source[src], video[src]").forEachIndexed { index, el ->
                val src = el.attr("abs:src").ifBlank { el.attr("src") }
                if (isLikelyVideoUrl(src)) {
                    val cleanUrl = normalizeUrl(src)
                    qualityCollector.putIfAbsent(
                        cleanUrl,
                        VideoQualityOption(
                            id = "dom_$index",
                            label = "Original MP4",
                            url = cleanUrl,
                            resolutionHeight = null
                        )
                    )
                }
            }
        }

        if (title.isNullOrBlank()) {
            title = metaContent(doc, "meta[property=og:title]")
                ?: metaContent(doc, "meta[name=twitter:title]")
                ?: doc.title().takeIf { it.isNotBlank() && !it.equals("Snapchat", ignoreCase = true) }
        }
        if (thumbnailUrl.isNullOrBlank()) {
            thumbnailUrl = metaContent(doc, "meta[property=og:image]")
                ?: metaContent(doc, "meta[name=twitter:image]")
        }
        if (creatorName.isNullOrBlank()) {
            creatorName = extractCreatorFromTitleOrUrl(title, resolvedUrl)
        }
        if (durationSeconds == null) {
            val metaDur = metaContent(doc, "meta[property=og:video:duration]")
                ?: metaContent(doc, "meta[property=video:duration]")
            durationSeconds = metaDur?.toIntOrNull()
        }

        val qualities = qualityCollector.values.toList()
        if (qualities.isEmpty()) {
            return Result.failure(AppError.PrivateOrUnavailable)
        }

        val cleanedTitle = cleanTitle(title) ?: "Snapchat Video"
        val cleanedCreator = creatorName?.trim()?.takeIf { it.isNotBlank() } ?: "Public Creator"

        return Result.success(
            SnapchatMedia(
                sourceUrl = resolvedUrl,
                title = cleanedTitle,
                creatorName = cleanedCreator,
                thumbnailUrl = thumbnailUrl?.let(::normalizeUrl),
                durationSeconds = durationSeconds?.takeIf { it > 0 },
                qualityOptions = qualities
            )
        )
    }

    private data class PartialExtraction(
        val qualities: List<VideoQualityOption> = emptyList(),
        val title: String? = null,
        val creatorName: String? = null,
        val thumbnailUrl: String? = null,
        val durationSeconds: Int? = null
    )

    private fun extractFromNextData(root: JSONObject): PartialExtraction {
        val qualities = mutableListOf<VideoQualityOption>()
        var title: String? = null
        var creator: String? = null
        var thumbnail: String? = null
        var durationSec: Int? = null

        fun scanObject(obj: JSONObject) {
            val keys = obj.keys()
            while (keys.hasNext()) {
                val key = keys.next()
                val value = obj.opt(key) ?: continue
                when (value) {
                    is JSONObject -> scanObject(value)
                    is JSONArray -> {
                        for (i in 0 until value.length()) {
                            val item = value.opt(i)
                            if (item is JSONObject) scanObject(item)
                        }
                    }
                    is String -> {
                        val lowerKey = key.lowercase()
                        when {
                            (lowerKey.contains("mediaurl") ||
                                lowerKey.contains("videourl") ||
                                lowerKey.contains("contenturl") ||
                                lowerKey == "url" ||
                                lowerKey == "src") && isLikelyVideoUrl(value) -> {
                                val height = obj.optInt("height", -1).takeIf { it > 0 }
                                    ?: obj.optInt("resolution", -1).takeIf { it > 0 }
                                val label = when {
                                    height != null && height >= 1080 -> "1080p HD"
                                    height != null && height >= 720 -> "720p HD"
                                    height != null && height > 0 -> "${height}p"
                                    lowerKey.contains("hd") -> "HD MP4"
                                    else -> "Original MP4"
                                }
                                val normalized = normalizeUrl(value)
                                if (qualities.none { it.url == normalized }) {
                                    qualities.add(
                                        VideoQualityOption(
                                            id = "next_${qualities.size}",
                                            label = label,
                                            url = normalized,
                                            resolutionHeight = height
                                        )
                                    )
                                }
                            }
                            (lowerKey.contains("thumbnail") ||
                                lowerKey.contains("previewurl") ||
                                lowerKey == "poster") &&
                                value.startsWith("http") &&
                                !isLikelyVideoUrl(value) -> {
                                if (thumbnail == null) thumbnail = value
                            }
                            (lowerKey == "title" || lowerKey == "storytitle" || lowerKey == "caption") &&
                                value.isNotBlank() &&
                                !value.startsWith("http") -> {
                                if (title == null) title = value
                            }
                            (lowerKey == "displayname" ||
                                lowerKey == "creatorname" ||
                                lowerKey == "username" ||
                                lowerKey == "authorname") &&
                                value.isNotBlank() -> {
                                if (creator == null) creator = value
                            }
                            lowerKey == "duration" -> {
                                if (durationSec == null) {
                                    durationSec = parseDurationValue(value)
                                }
                            }
                        }
                    }
                    is Number -> {
                        val lowerKey = key.lowercase()
                        if (durationSec == null) {
                            when (lowerKey) {
                                "durationms", "durationinms" -> {
                                    val ms = value.toLong()
                                    if (ms > 0) durationSec = (ms / 1000L).toInt().coerceAtLeast(1)
                                }
                                "durationsec", "durationseconds", "duration" -> {
                                    val sec = value.toDouble()
                                    if (sec > 0) {
                                        // Some Snapchat payloads encode ms under "duration"
                                        durationSec = if (sec > 3600) (sec / 1000.0).toInt() else sec.toInt()
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }

        scanObject(root)
        return PartialExtraction(qualities, title, creator, thumbnail, durationSec)
    }

    private fun extractFromJsonLd(rawJson: String): PartialExtraction {
        val qualities = mutableListOf<VideoQualityOption>()
        var title: String? = null
        var creator: String? = null
        var thumbnail: String? = null
        var durationSec: Int? = null

        val nodes = mutableListOf<JSONObject>()
        if (rawJson.startsWith("[")) {
            val arr = JSONArray(rawJson)
            for (i in 0 until arr.length()) {
                arr.optJSONObject(i)?.let(nodes::add)
            }
        } else {
            val obj = JSONObject(rawJson)
            nodes.add(obj)
            obj.optJSONArray("@graph")?.let { graph ->
                for (i in 0 until graph.length()) {
                    graph.optJSONObject(i)?.let(nodes::add)
                }
            }
        }

        nodes.forEach { node ->
            val type = node.optString("@type")
            if (type.equals("VideoObject", ignoreCase = true) || node.has("contentUrl")) {
                val contentUrl = node.optString("contentUrl")
                if (isLikelyVideoUrl(contentUrl)) {
                    val normalized = normalizeUrl(contentUrl)
                    val height = node.optInt("height", -1).takeIf { it > 0 }
                    qualities.add(
                        VideoQualityOption(
                            id = "ld_${qualities.size}",
                            label = if (height != null) "${height}p" else "Original MP4",
                            url = normalized,
                            resolutionHeight = height
                        )
                    )
                }
                if (title == null) {
                    title = node.optString("name").takeIf { it.isNotBlank() }
                        ?: node.optString("description").takeIf { it.isNotBlank() }
                }
                if (thumbnail == null) {
                    thumbnail = when (val t = node.opt("thumbnailUrl")) {
                        is String -> t.takeIf { it.startsWith("http") }
                        is JSONArray -> t.optString(0).takeIf { it.startsWith("http") }
                        else -> null
                    }
                }
                if (creator == null) {
                    val creatorObj = node.optJSONObject("creator") ?: node.optJSONObject("author")
                    creator = creatorObj?.optString("name")?.takeIf { it.isNotBlank() }
                        ?: creatorObj?.optString("alternateName")?.takeIf { it.isNotBlank() }
                }
                if (durationSec == null) {
                    durationSec = parseDurationValue(node.optString("duration"))
                }
            }
        }

        return PartialExtraction(qualities, title, creator, thumbnail, durationSec)
    }

    private fun metaContent(doc: Document, cssQuery: String): String? {
        return doc.selectFirst(cssQuery)?.attr("content")?.trim()?.takeIf { it.isNotBlank() }
    }

    private fun isLikelyVideoUrl(url: String?): Boolean {
        if (url.isNullOrBlank()) return false
        val lower = url.lowercase()
        if (!lower.startsWith("http://") && !lower.startsWith("https://")) return false
        return lower.contains(".mp4") ||
            lower.contains("bolt-gcdn.sc-cdn.net") ||
            lower.contains("cf-st.sc-cdn.net") ||
            lower.contains("sc-cdn.net/d/") ||
            lower.contains("mediaType=VIDEO", ignoreCase = true) ||
            lower.contains("video/mp4")
    }

    private fun normalizeUrl(url: String): String {
        val trimmed = url.trim().replace("\\u002F", "/")
        return if (trimmed.startsWith("http://")) {
            "https://" + trimmed.removePrefix("http://")
        } else {
            trimmed
        }
    }

    private fun parseDurationValue(raw: String?): Int? {
        if (raw.isNullOrBlank()) return null
        raw.toIntOrNull()?.let { return it }
        // Parse ISO-8601 duration such as PT18S, PT1M25S, PT1H2M3S
        val isoRegex = Regex("""PT(?:(\d+)H)?(?:(\d+)M)?(?:(\d+(?:\.\d+)?)S)?""", RegexOption.IGNORE_CASE)
        val match = isoRegex.matchEntire(raw.trim()) ?: return null
        val hours = match.groupValues[1].toIntOrNull() ?: 0
        val mins = match.groupValues[2].toIntOrNull() ?: 0
        val secs = match.groupValues[3].toDoubleOrNull()?.toInt() ?: 0
        val total = hours * 3600 + mins * 60 + secs
        return total.takeIf { it > 0 }
    }

    private fun extractCreatorFromTitleOrUrl(title: String?, url: String): String? {
        if (!title.isNullOrBlank()) {
            val onSnapMatch = Regex("""^(.+?)\s+on\s+Snapchat""", RegexOption.IGNORE_CASE).find(title)
            if (onSnapMatch != null) {
                return onSnapMatch.groupValues[1].trim()
            }
        }
        val addMatch = Regex("""snapchat\.com/add/([^/?#]+)""", RegexOption.IGNORE_CASE).find(url)
        if (addMatch != null) {
            return "@${addMatch.groupValues[1]}"
        }
        return null
    }

    private fun cleanTitle(raw: String?): String? {
        if (raw.isNullOrBlank()) return null
        return raw
            .replace(Regex("""\s*\|\s*Snapchat.*$""", RegexOption.IGNORE_CASE), "")
            .replace(Regex("""\s*-\s*Snapchat.*$""", RegexOption.IGNORE_CASE), "")
            .trim()
            .takeIf { it.isNotBlank() }
    }
}
