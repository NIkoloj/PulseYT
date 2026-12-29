package com.pulsetv.youtube.domain.model

import androidx.compose.runtime.Immutable
import kotlinx.serialization.Serializable

@Immutable
data class YtSession(
    val cookieHeader: String,
    val sapisid: String,
    val accountLabel: String = "Google / YouTube",
)

@Immutable
data class YtVideo(
    val id: String,
    val title: String,
    val channelName: String,
    val durationText: String = "",
    val durationSeconds: Long = 0L,
    val viewsText: String = "",
    val publishedText: String = "",
    val thumbnailUrl: String = "",
    val isLive: Boolean = false,
) {
    fun cardThumbnailUrl(): String =
        thumbnailUrl.ifBlank { "https://i.ytimg.com/vi/$id/hqdefault.jpg" }

    fun heroThumbnailUrl(): String =
        "https://i.ytimg.com/vi/$id/hq720.jpg"
}

@Immutable
data class YtShelf(
    val key: String,
    val title: String,
    val videos: List<YtVideo>,
)

@Immutable
@Serializable
data class WatchProgress(
    val videoId: String,
    val title: String,
    val channelName: String,
    val thumbnailUrl: String = "",
    val durationSeconds: Long = 0L,
    val positionMs: Long = 0L,
    val updatedMs: Long = 0L,
) {
    fun toVideo(): YtVideo = YtVideo(
        id = videoId,
        title = title,
        channelName = channelName,
        durationText = formatDuration(durationSeconds),
        durationSeconds = durationSeconds,
        thumbnailUrl = thumbnailUrl,
    )
}

enum class QualityPreference(
    val label: String,
    val maxHeight: Int?,
) {
    MAX_4K("Максимум (4K / 1440p / 1080p)", null),
    QHD_1440("1440p QHD", 1440),
    FHD_1080("1080p Full HD", 1080),
    HD_720("720p HD", 720),
}

@Immutable
data class PlayerPreferences(
    val qualityPreference: QualityPreference = QualityPreference.MAX_4K,
    val livePreviewEnabled: Boolean = true,
)

@Immutable
data class VideoStreamTrack(
    val id: String,
    val label: String,
    val height: Int,
    val fps: Int,
    val codec: String,
    val bitrate: Int,
    val videoUrl: String,
    val audioUrl: String?,
    val isProgressive: Boolean,
)

@Immutable
data class ResolvedVideo(
    val videoId: String,
    val title: String,
    val channelName: String,
    val durationSeconds: Long,
    val isLive: Boolean,
    val hlsUrl: String?,
    val previewUrl: String?,
    val tracks: List<VideoStreamTrack>,
    val related: List<YtVideo>,
)

fun formatDuration(seconds: Long): String {
    if (seconds <= 0L) return ""
    val h = seconds / 3600L
    val m = (seconds % 3600L) / 60L
    val s = seconds % 60L
    return if (h > 0L) {
        "%d:%02d:%02d".format(h, m, s)
    } else {
        "%d:%02d".format(m, s)
    }
}

fun formatTimeMs(ms: Long): String = formatDuration((ms.coerceAtLeast(0L)) / 1000L).ifBlank { "0:00" }

fun parseDurationSeconds(text: String): Long {
    val clean = text.trim()
    if (clean.isEmpty() || !clean.contains(':')) return 0L
    val parts = clean.split(':').mapNotNull { it.toLongOrNull() }
    return when (parts.size) {
        2 -> parts[0] * 60L + parts[1]
        3 -> parts[0] * 3600L + parts[1] * 60L + parts[2]
        else -> 0L
    }
}
