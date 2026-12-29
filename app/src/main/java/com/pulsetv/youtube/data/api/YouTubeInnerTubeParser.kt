package com.pulsetv.youtube.data.api

import com.pulsetv.youtube.domain.model.YtVideo
import com.pulsetv.youtube.domain.model.parseDurationSeconds
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive

/**
 * Parses YouTube InnerTube browse / search responses (both classic videoRenderer and
 * modern 2025/2026 lockupViewModel) while strictly stripping 100% of YouTube Shorts.
 */
object YouTubeInnerTubeParser {

    private val SHORTS_CONTAINER_KEYS = setOf(
        "reelShelfRenderer",
        "reelItemRenderer",
        "shortsLockupViewModel",
        "reelWatchEndpoint",
    )

    fun extractVideosNoShorts(root: JsonElement): List<YtVideo> {
        val out = LinkedHashMap<String, YtVideo>()
        walk(root, out)
        return out.values.toList()
    }

    fun isShortUrlOrTitle(url: String?, title: String, badgeText: String = ""): Boolean {
        if (!url.isNullOrBlank() && url.contains("/shorts/", ignoreCase = true)) return true
        if (badgeText.equals("SHORTS", ignoreCase = true)) return true
        val lowerTitle = title.lowercase()
        if ("#shorts" in lowerTitle || "#short " in lowerTitle || lowerTitle.endsWith("#short")) return true
        return false
    }

    private fun walk(node: JsonElement, out: LinkedHashMap<String, YtVideo>) {
        when (node) {
            is JsonArray -> node.forEach { walk(it, out) }
            is JsonObject -> {
                // Skip entire Shorts shelves/containers immediately
                for (badKey in SHORTS_CONTAINER_KEYS) {
                    if (node.containsKey(badKey)) return
                }
                if (isShortsRichSection(node)) return

                // Classic videoRenderer / gridVideoRenderer / compactVideoRenderer
                val renderer = node["videoRenderer"]
                    ?: node["gridVideoRenderer"]
                    ?: node["compactVideoRenderer"]
                if (renderer is JsonObject) {
                    parseVideoRenderer(renderer)?.let { out.putIfAbsent(it.id, it) }
                    return
                }

                // Modern YouTube Home feed lockupViewModel
                val lockup = node["lockupViewModel"]
                if (lockup is JsonObject) {
                    parseLockupViewModel(lockup)?.let { out.putIfAbsent(it.id, it) }
                    return
                }

                node.values.forEach { walk(it, out) }
            }
            else -> Unit
        }
    }

    private fun isShortsRichSection(obj: JsonObject): Boolean {
        val shelf = obj["richShelfRenderer"] as? JsonObject ?: return false
        val title = readText(shelf["title"]).lowercase()
        return "shorts" in title || "шортс" in title
    }

    private fun parseVideoRenderer(obj: JsonObject): YtVideo? {
        val videoId = obj["videoId"]?.asStringOrNull()?.takeIf { it.length == 11 } ?: return null

        // Check navigation endpoint for /shorts/ or reelWatchEndpoint
        val nav = obj["navigationEndpoint"] as? JsonObject
        if (nav != null) {
            if (nav.containsKey("reelWatchEndpoint")) return null
            val url = (nav["commandMetadata"] as? JsonObject)
                ?.let { it["webCommandMetadata"] as? JsonObject }
                ?.get("url")?.asStringOrNull()
            if (url?.contains("/shorts/", ignoreCase = true) == true) return null
        }

        // Check thumbnail overlays for SHORTS style
        val overlays = obj["thumbnailOverlays"] as? JsonArray
        var overlayDuration = ""
        overlays?.forEach { el ->
            val timeStatus = (el as? JsonObject)?.get("thumbnailOverlayTimeStatusRenderer") as? JsonObject
            if (timeStatus != null) {
                val style = timeStatus["style"]?.asStringOrNull().orEmpty()
                if (style.equals("SHORTS", ignoreCase = true)) return null
                if (overlayDuration.isBlank()) overlayDuration = readText(timeStatus["text"])
            }
        }

        val title = readText(obj["title"]).trim()
        if (title.isBlank()) return null
        if (isShortUrlOrTitle(null, title, overlayDuration)) return null

        val durationText = readText(obj["lengthText"]).ifBlank { overlayDuration }.trim()
        val isLive = durationText.equals("LIVE", ignoreCase = true) ||
            durationText.equals("В ЭФИРЕ", ignoreCase = true) ||
            hasLiveBadge(obj["badges"] as? JsonArray)

        val durationSec = if (isLive) 0L else parseDurationSeconds(durationText)
        val channel = readText(obj["ownerText"])
            .ifBlank { readText(obj["shortBylineText"]) }
            .ifBlank { readText(obj["longBylineText"]) }
            .trim()
        val views = readText(obj["shortViewCountText"]).ifBlank { readText(obj["viewCountText"]) }.trim()
        val published = readText(obj["publishedTimeText"]).trim()
        val thumb = extractBestThumbnail(obj["thumbnail"])

        return YtVideo(
            id = videoId,
            title = title,
            channelName = channel,
            durationText = if (isLive) "LIVE" else durationText,
            durationSeconds = durationSec,
            viewsText = views,
            publishedText = published,
            thumbnailUrl = thumb,
            isLive = isLive,
        )
    }

    private fun parseLockupViewModel(obj: JsonObject): YtVideo? {
        val contentType = obj["contentType"]?.asStringOrNull().orEmpty()
        if (contentType.contains("SHORT", ignoreCase = true) || contentType.contains("PLAYLIST", ignoreCase = true)) {
            return null
        }
        val videoId = obj["contentId"]?.asStringOrNull()?.takeIf { it.length == 11 } ?: return null

        val meta = (obj["metadata"] as? JsonObject)
            ?.get("lockupMetadataViewModel") as? JsonObject
        val title = (meta?.get("title") as? JsonObject)?.get("content")?.asStringOrNull()?.trim().orEmpty()
        if (title.isBlank()) return null

        // Extract channel / views / published from metadataRows
        val rows = (meta?.get("metadata") as? JsonObject)
            ?.let { it["contentMetadataViewModel"] as? JsonObject }
            ?.get("metadataRows") as? JsonArray

        val parts = mutableListOf<String>()
        rows?.forEach { rowEl ->
            val metadataParts = (rowEl as? JsonObject)?.get("metadataParts") as? JsonArray
            metadataParts?.forEach { partEl ->
                val text = ((partEl as? JsonObject)?.get("text") as? JsonObject)
                    ?.get("content")?.asStringOrNull()?.trim()
                if (!text.isNullOrBlank()) parts += text
            }
        }

        // Extract duration / badge from contentImage overlays
        var durationText = ""
        val thumbView = (obj["contentImage"] as? JsonObject)
            ?.get("thumbnailViewModel") as? JsonObject
        val overlays = thumbView?.get("overlays") as? JsonArray
        overlays?.forEach { ov ->
            val badges = ((ov as? JsonObject)?.get("thumbnailOverlayBadgeViewModel") as? JsonObject)
                ?.get("thumbnailBadges") as? JsonArray
            badges?.forEach { b ->
                val bvm = (b as? JsonObject)?.get("thumbnailBadgeViewModel") as? JsonObject
                val text = bvm?.get("text")?.asStringOrNull().orEmpty()
                val style = bvm?.get("badgeStyle")?.asStringOrNull().orEmpty()
                if (style.contains("SHORT", ignoreCase = true) || text.equals("SHORTS", ignoreCase = true)) {
                    return null
                }
                if (durationText.isBlank() && text.isNotBlank()) durationText = text
            }
        }

        if (isShortUrlOrTitle(null, title, durationText)) return null

        val isLive = durationText.equals("LIVE", ignoreCase = true) ||
            durationText.equals("В ЭФИРЕ", ignoreCase = true)
        val durationSec = if (isLive) 0L else parseDurationSeconds(durationText)
        val thumb = extractBestThumbnail(thumbView?.get("image"))

        return YtVideo(
            id = videoId,
            title = title,
            channelName = parts.getOrElse(0) { "" },
            durationText = if (isLive) "LIVE" else durationText,
            durationSeconds = durationSec,
            viewsText = parts.getOrElse(1) { "" },
            publishedText = parts.getOrElse(2) { "" },
            thumbnailUrl = thumb,
            isLive = isLive,
        )
    }

    private fun hasLiveBadge(badges: JsonArray?): Boolean {
        if (badges == null) return false
        return badges.any { el ->
            val style = ((el as? JsonObject)?.get("metadataBadgeRenderer") as? JsonObject)
                ?.get("style")?.asStringOrNull().orEmpty()
            style.contains("LIVE", ignoreCase = true)
        }
    }

    private fun extractBestThumbnail(elem: JsonElement?): String {
        val obj = elem as? JsonObject ?: return ""
        val array = (obj["thumbnails"] ?: obj["sources"]) as? JsonArray ?: return ""
        val last = array.lastOrNull() as? JsonObject ?: return ""
        val raw = last["url"]?.asStringOrNull().orEmpty()
        return if (raw.startsWith("//")) "https:$raw" else raw
    }

    private fun readText(elem: JsonElement?): String {
        val obj = elem as? JsonObject ?: return ""
        obj["simpleText"]?.asStringOrNull()?.let { return it }
        obj["content"]?.asStringOrNull()?.let { return it }
        val runs = obj["runs"] as? JsonArray ?: return ""
        return runs.mapNotNull { (it as? JsonObject)?.get("text")?.asStringOrNull() }.joinToString("")
    }

    private fun JsonElement.asStringOrNull(): String? =
        (this as? JsonPrimitive)?.contentOrNull
}
