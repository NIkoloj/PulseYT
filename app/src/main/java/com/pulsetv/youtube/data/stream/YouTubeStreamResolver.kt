package com.pulsetv.youtube.data.stream

import com.pulsetv.youtube.data.api.YouTubeInnerTubeParser
import com.pulsetv.youtube.domain.model.ResolvedVideo
import com.pulsetv.youtube.domain.model.VideoStreamTrack
import com.pulsetv.youtube.domain.model.YtVideo
import com.pulsetv.youtube.domain.model.formatDuration
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.schabi.newpipe.extractor.ServiceList
import org.schabi.newpipe.extractor.stream.StreamInfo
import org.schabi.newpipe.extractor.stream.StreamInfoItem
import org.schabi.newpipe.extractor.stream.StreamType
import java.io.IOException
import java.util.concurrent.ConcurrentHashMap

class YouTubeStreamResolver(
    private val codecsProvider: () -> HardwareCodecDetector.SupportedCodecs = HardwareCodecDetector::detect,
) {
    private data class CachedEntry(val resolved: ResolvedVideo, val cachedAtMs: Long)

    private val cache = ConcurrentHashMap<String, CachedEntry>()

    suspend fun resolveVideo(videoId: String, forceRefresh: Boolean = false): ResolvedVideo =
        withContext(Dispatchers.IO) {
            val cleanId = videoId.trim()
            require(cleanId.isNotEmpty()) { "Video ID cannot be blank" }

            if (!forceRefresh) {
                val cached = cache[cleanId]
                if (cached != null && System.currentTimeMillis() - cached.cachedAtMs < CACHE_TTL_MS) {
                    return@withContext cached.resolved
                }
            }

            val url = "https://www.youtube.com/watch?v=$cleanId"
            val info = try {
                StreamInfo.getInfo(ServiceList.YouTube, url)
            } catch (e: Exception) {
                throw IOException("Не удалось получить видеопоток YouTube: ${e.message ?: "ошибка"}", e)
            }

            val hw = codecsProvider()
            val isLive = info.streamType == StreamType.LIVE_STREAM || info.streamType == StreamType.AUDIO_LIVE_STREAM
            val hlsUrl = info.hlsUrl?.takeIf { it.isNotBlank() }

            // Best audio stream (prefer M4A / Opus highest bitrate)
            val bestAudio = info.audioStreams
                .filter { !it.content.isNullOrBlank() }
                .sortedWith(
                    compareByDescending<org.schabi.newpipe.extractor.stream.AudioStream> {
                        val mime = it.format?.mimeType.orEmpty().lowercase()
                        if ("mp4" in mime || "m4a" in mime || "opus" in mime || "webm" in mime) 1 else 0
                    }.thenByDescending { it.averageBitrate }
                )
                .firstOrNull()

            // Progressive muxed streams (great for fast muted background Stage preview <= 720p)
            val progressive = info.videoStreams
                .filter { !it.content.isNullOrBlank() && it.height > 0 }
                .sortedByDescending { it.height }

            val previewStream = progressive.firstOrNull { it.height <= 720 }
                ?: progressive.lastOrNull()

            // Adaptive high-res video-only streams (up to 4K60!) paired with bestAudio
            val adaptiveTracks = info.videoOnlyStreams
                .filter { !it.content.isNullOrBlank() && it.height > 0 }
                .filter { stream ->
                    val codec = normalizeCodec(stream.codec, stream.format?.mimeType)
                    when (codec) {
                        "AV1" -> hw.av1
                        "VP9" -> hw.vp9
                        "HEVC" -> hw.hevc
                        else -> true
                    }
                }
                .map { stream ->
                    val fps = stream.fps.takeIf { it > 0 } ?: 30
                    val codec = normalizeCodec(stream.codec, stream.format?.mimeType)
                    val resLabel = if (fps >= 50) "${stream.height}p$fps" else "${stream.height}p"
                    VideoStreamTrack(
                        id = "dash_${stream.height}_${fps}_$codec",
                        label = resLabel,
                        height = stream.height,
                        fps = fps,
                        codec = codec,
                        bitrate = stream.bitrate,
                        videoUrl = stream.content,
                        audioUrl = bestAudio?.content,
                        isProgressive = false,
                    )
                }

            val progressiveTracks = progressive.map { stream ->
                val fps = stream.fps.takeIf { it > 0 } ?: 30
                val codec = normalizeCodec(stream.codec, stream.format?.mimeType)
                val resLabel = if (fps >= 50) "${stream.height}p$fps" else "${stream.height}p"
                VideoStreamTrack(
                    id = "prog_${stream.height}_$fps",
                    label = resLabel,
                    height = stream.height,
                    fps = fps,
                    codec = codec,
                    bitrate = stream.bitrate,
                    videoUrl = stream.content,
                    audioUrl = null,
                    isProgressive = true,
                )
            }

            // Combine & deduplicate by resolution+fps (prefer adaptive DASH with audio for >= 720p, higher bitrate)
            val allTracks = (if (bestAudio != null) adaptiveTracks else emptyList()) + progressiveTracks
            val dedupedTracks = allTracks
                .groupBy { it.label }
                .values
                .map { group ->
                    group.sortedWith(
                        compareByDescending<VideoStreamTrack> { !it.isProgressive }
                            .thenByDescending { codecRank(it.codec) }
                            .thenByDescending { it.bitrate }
                    ).first()
                }
                .sortedWith(compareByDescending<VideoStreamTrack> { it.height }.thenByDescending { it.fps })

            if (dedupedTracks.isEmpty() && hlsUrl == null) {
                throw IOException("Нет доступных видеопотоков для этого видео")
            }

            // Extract related videos strictly without Shorts
            val related = info.relatedItems
                .filterIsInstance<StreamInfoItem>()
                .filter { !it.isShortFormContent }
                .mapNotNull { item ->
                    val relId = extractVideoIdFromUrl(item.url) ?: return@mapNotNull null
                    val title = item.name.orEmpty().trim()
                    if (title.isBlank() || YouTubeInnerTubeParser.isShortUrlOrTitle(item.url, title)) {
                        return@mapNotNull null
                    }
                    val relLive = item.streamType == StreamType.LIVE_STREAM
                    YtVideo(
                        id = relId,
                        title = title,
                        channelName = item.uploaderName.orEmpty(),
                        durationText = if (relLive) "LIVE" else formatDuration(item.duration),
                        durationSeconds = if (relLive) 0L else item.duration.coerceAtLeast(0L),
                        viewsText = formatViewsCompact(item.viewCount),
                        publishedText = item.textualUploadDate.orEmpty(),
                        thumbnailUrl = item.thumbnails.maxByOrNull { it.width }?.url.orEmpty(),
                        isLive = relLive,
                    )
                }
                .distinctBy { it.id }
                .take(20)

            val resolved = ResolvedVideo(
                videoId = cleanId,
                title = info.name.orEmpty(),
                channelName = info.uploaderName.orEmpty(),
                durationSeconds = info.duration.coerceAtLeast(0L),
                isLive = isLive,
                hlsUrl = hlsUrl,
                previewUrl = previewStream?.content ?: hlsUrl,
                tracks = dedupedTracks,
                related = related,
            )
            cache[cleanId] = CachedEntry(resolved, System.currentTimeMillis())
            resolved
        }

    suspend fun fetchGuestTrendingFallback(): List<YtVideo> = withContext(Dispatchers.IO) {
        val kioskList = ServiceList.YouTube.kioskList
        val extractor = kioskList.defaultKioskExtractor
        extractor.fetchPage()
        extractor.initialPage.items
            .filterIsInstance<StreamInfoItem>()
            .filter { !it.isShortFormContent }
            .mapNotNull { item ->
                val id = extractVideoIdFromUrl(item.url) ?: return@mapNotNull null
                val title = item.name.orEmpty().trim()
                if (title.isBlank() || YouTubeInnerTubeParser.isShortUrlOrTitle(item.url, title)) {
                    return@mapNotNull null
                }
                val isLive = item.streamType == StreamType.LIVE_STREAM
                YtVideo(
                    id = id,
                    title = title,
                    channelName = item.uploaderName.orEmpty(),
                    durationText = if (isLive) "LIVE" else formatDuration(item.duration),
                    durationSeconds = if (isLive) 0L else item.duration.coerceAtLeast(0L),
                    viewsText = formatViewsCompact(item.viewCount),
                    publishedText = item.textualUploadDate.orEmpty(),
                    thumbnailUrl = item.thumbnails.maxByOrNull { it.width }?.url.orEmpty(),
                    isLive = isLive,
                )
            }
            .distinctBy { it.id }
    }

    companion object {
        private const val CACHE_TTL_MS = 15 * 60_000L

        internal fun extractVideoIdFromUrl(url: String?): String? {
            if (url.isNullOrBlank()) return null
            if (url.contains("/shorts/", ignoreCase = true)) return null
            val vParam = url.substringAfter("v=", "").substringBefore('&').takeIf { it.length == 11 }
            if (vParam != null) return vParam
            val shortHost = url.substringAfter("youtu.be/", "").substringBefore('?').takeIf { it.length == 11 }
            return shortHost
        }

        private fun normalizeCodec(codec: String?, mime: String?): String {
            val c = "${codec.orEmpty()} ${mime.orEmpty()}".lowercase()
            return when {
                "av01" in c || "av1" in c -> "AV1"
                "vp9" in c || "vp09" in c -> "VP9"
                "hev" in c || "hvc" in c || "hevc" in c -> "HEVC"
                else -> "H.264"
            }
        }

        private fun codecRank(codec: String): Int = when (codec) {
            "AV1" -> 4
            "VP9" -> 3
            "HEVC" -> 2
            else -> 1
        }

        private fun formatViewsCompact(views: Long): String = when {
            views <= 0L -> ""
            views >= 1_000_000L -> String.format(java.util.Locale.US, "%.1fM просм.", views / 1_000_000f)
            views >= 1_000L -> String.format(java.util.Locale.US, "%.1fK просм.", views / 1_000f)
            else -> "$views просм."
        }
    }
}
