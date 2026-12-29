package com.pulsetv.youtube.ui.stage

import android.content.Context
import android.view.SurfaceView
import androidx.annotation.OptIn
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.media3.common.C
import androidx.media3.common.Format
import androidx.media3.common.MediaItem
import androidx.media3.common.PlaybackException
import androidx.media3.common.PlaybackParameters
import androidx.media3.common.Player
import androidx.media3.common.VideoSize
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.okhttp.OkHttpDataSource
import androidx.media3.exoplayer.DefaultLoadControl
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.hls.HlsMediaSource
import androidx.media3.exoplayer.source.MediaSource
import androidx.media3.exoplayer.source.MergingMediaSource
import androidx.media3.exoplayer.source.ProgressiveMediaSource
import com.pulsetv.youtube.data.repository.YouTubeRepository
import com.pulsetv.youtube.domain.model.PlayerPreferences
import com.pulsetv.youtube.domain.model.ResolvedVideo
import com.pulsetv.youtube.domain.model.VideoStreamTrack
import com.pulsetv.youtube.domain.model.YtVideo
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import okhttp3.OkHttpClient
import kotlin.math.roundToInt

/**
 * Single shared hardware-accelerated YouTube video player living behind the shelves:
 * - Browsing: plays focused video muted (<= 720p progressive/HLS) after a short dwell.
 * - Watching: seamlessly upgrades to full preferred resolution (up to 4K60 DASH + Audio)
 *   keeping current playback position or restoring saved resume position.
 */
@OptIn(UnstableApi::class)
@Stable
class StagePlayer(
    context: Context,
    private val httpClient: OkHttpClient,
    private val repository: YouTubeRepository,
    private val scope: CoroutineScope,
) {
    private enum class Phase { IDLE, WAITING, LOADING, PREVIEW_LOADED, FULL_LOADED, FAILED }

    private var phase = Phase.IDLE
    private var loadJob: Job? = null
    private var suspended = false
    private var preferences = PlayerPreferences()
    private var resolved: ResolvedVideo? = null

    var video by mutableStateOf<YtVideo?>(null)
        private set
    var watching by mutableStateOf(false)
        private set
    var frameVisible by mutableStateOf(false)
        private set
    var isPlaying by mutableStateOf(false)
        private set
    var isLoading by mutableStateOf(false)
        private set
    var error by mutableStateOf<String?>(null)
        private set
    var positionMs by mutableLongStateOf(0L)
        private set
    var durationMs by mutableLongStateOf(0L)
        private set
    var playbackSpeed by mutableFloatStateOf(1.0f)
        private set
    var tracks by mutableStateOf<List<VideoStreamTrack>>(emptyList())
        private set
    var selectedTrack by mutableStateOf<VideoStreamTrack?>(null)
        private set
    var relatedVideos by mutableStateOf<List<YtVideo>>(emptyList())
        private set
    var telemetry by mutableStateOf("")
        private set

    private val dataSourceFactory = OkHttpDataSource.Factory(httpClient)
        .setUserAgent("Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/131.0.0.0 Safari/537.36")

    private val exo: ExoPlayer = ExoPlayer.Builder(context)
        .setLoadControl(
            DefaultLoadControl.Builder()
                .setBufferDurationsMs(20_000, 50_000, 1_500, 2_500)
                .build()
        )
        .build()
        .apply {
            volume = 0f
            videoScalingMode = C.VIDEO_SCALING_MODE_SCALE_TO_FIT
        }

    init {
        exo.addListener(object : Player.Listener {
            override fun onPlaybackStateChanged(playbackState: Int) {
                if (phase == Phase.PREVIEW_LOADED || phase == Phase.FULL_LOADED) {
                    isLoading = playbackState == Player.STATE_BUFFERING
                }
                if (playbackState == Player.STATE_READY) {
                    error = null
                    val d = exo.duration
                    if (d > 0L && d != C.TIME_UNSET) durationMs = d
                }
            }

            override fun onIsPlayingChanged(playing: Boolean) {
                isPlaying = playing
            }

            override fun onRenderedFirstFrame() {
                if (phase == Phase.PREVIEW_LOADED || phase == Phase.FULL_LOADED) {
                    frameVisible = true
                }
            }

            override fun onVideoSizeChanged(videoSize: VideoSize) {
                telemetry = formatTelemetry(exo.videoFormat, selectedTrack)
            }

            override fun onPlayerError(playbackError: PlaybackException) {
                fail("Ошибка воспроизведения (${playbackError.errorCodeName})")
            }
        })

        // Position ticker + periodic watch progress persistence (every 10s while watching)
        scope.launch {
            var ticks = 0
            while (true) {
                delay(1_000L)
                if (phase == Phase.FULL_LOADED || phase == Phase.PREVIEW_LOADED) {
                    val pos = exo.currentPosition.coerceAtLeast(0L)
                    positionMs = pos
                    val d = exo.duration
                    if (d > 0L && d != C.TIME_UNSET) durationMs = d
                    if (watching && exo.isPlaying && ++ticks % 10 == 0) {
                        val current = video
                        if (current != null && !current.isLive && pos > 5_000L) {
                            scope.launch {
                                repository.saveWatchProgress(current, pos, durationMs / 1000L)
                            }
                        }
                    }
                }
            }
        }
    }

    fun attach(view: SurfaceView) = exo.setVideoSurfaceView(view)

    fun updatePreferences(value: PlayerPreferences) {
        if (value == preferences) return
        val previewChanged = value.livePreviewEnabled != preferences.livePreviewEnabled
        preferences = value
        if (!watching && previewChanged) {
            val current = video
            clear()
            preview(current)
        }
    }

    fun preview(target: YtVideo?) {
        if (watching) return
        if (target == null) {
            clear()
            return
        }
        if (video?.id == target.id && phase != Phase.IDLE) return
        clear()
        video = target
        if (preferences.livePreviewEnabled && !suspended) {
            load(target, forWatching = false, dwellMs = PREVIEW_DWELL_MS)
        }
    }

    fun watch(target: YtVideo) {
        watching = true
        playbackSpeed = 1.0f
        exo.playbackParameters = PlaybackParameters(1.0f)

        val sameVideo = video?.id == target.id
        val existingResolved = if (sameVideo) resolved else null

        if (sameVideo && existingResolved != null && (phase == Phase.PREVIEW_LOADED || phase == Phase.FULL_LOADED)) {
            // Upgrade smoothly from preview to user's full quality (keeping resume/current pos)
            val resumePos = repository.getResumePositionMs(target.id)
            val startPos = if (resumePos > 0L) resumePos else exo.currentPosition.coerceAtLeast(0L)
            val preferredTrack = pickPreferredTrack(existingResolved)
            if (phase == Phase.PREVIEW_LOADED && preferredTrack != null && preferredTrack.id != selectedTrack?.id) {
                prepareTrack(existingResolved, preferredTrack, startPos, unmuted = true)
            } else {
                if (resumePos > 0L && phase == Phase.PREVIEW_LOADED) exo.seekTo(resumePos)
                exo.volume = 1f
                exo.playWhenReady = true
                phase = Phase.FULL_LOADED
            }
            return
        }

        clear()
        video = target
        load(target, forWatching = true, dwellMs = 0L)
    }

    fun leave() {
        val current = video
        val currentPos = exo.currentPosition.coerceAtLeast(0L)
        if (watching && current != null && !current.isLive && currentPos > 5_000L) {
            scope.launch {
                repository.saveWatchProgress(current, currentPos, durationMs / 1000L)
            }
        }
        watching = false
        playbackSpeed = 1.0f
        exo.playbackParameters = PlaybackParameters(1.0f)
        if (!preferences.livePreviewEnabled || phase == Phase.FAILED) {
            clear()
            video = current
        } else {
            exo.volume = 0f
            exo.playWhenReady = true
        }
    }

    fun reload() {
        val current = video ?: return
        val resumePos = exo.currentPosition.coerceAtLeast(0L)
        clear()
        video = current
        load(current, forWatching = watching, dwellMs = 0L, forceRefresh = true, overrideStartMs = resumePos)
    }

    fun togglePause() {
        if (exo.playWhenReady) exo.pause() else exo.play()
    }

    fun seekBy(deltaMs: Long) {
        val dur = exo.duration.takeIf { it > 0L && it != C.TIME_UNSET } ?: durationMs
        val target = (exo.currentPosition + deltaMs).coerceIn(0L, dur.coerceAtLeast(0L))
        exo.seekTo(target)
        positionMs = target
    }

    fun setSpeed(speed: Float) {
        playbackSpeed = speed
        exo.playbackParameters = PlaybackParameters(speed)
    }

    fun selectTrack(track: VideoStreamTrack) {
        val res = resolved ?: return
        val currentPos = exo.currentPosition.coerceAtLeast(0L)
        prepareTrack(res, track, currentPos, unmuted = watching)
    }

    fun suspend() {
        suspended = true
        val current = video
        val currentPos = exo.currentPosition.coerceAtLeast(0L)
        if (watching && current != null && !current.isLive && currentPos > 5_000L) {
            scope.launch { repository.saveWatchProgress(current, currentPos, durationMs / 1000L) }
        }
        clear()
        video = current
    }

    fun resume() {
        if (!suspended) return
        suspended = false
        val current = video ?: return
        if (watching) watch(current) else preview(current)
    }

    fun release() {
        loadJob?.cancel()
        exo.release()
    }

    private fun load(
        target: YtVideo,
        forWatching: Boolean,
        dwellMs: Long,
        forceRefresh: Boolean = false,
        overrideStartMs: Long? = null,
    ) {
        phase = if (dwellMs > 0L) Phase.WAITING else Phase.LOADING
        isLoading = true
        loadJob = scope.launch {
            if (dwellMs > 0L) delay(dwellMs)
            phase = Phase.LOADING
            val res = try {
                repository.resolveVideo(target.id, forceRefresh = forceRefresh)
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (e: Exception) {
                fail(e.message ?: "Не удалось загрузить видео")
                return@launch
            }

            resolved = res
            tracks = res.tracks
            relatedVideos = res.related
            if (res.durationSeconds > 0L) durationMs = res.durationSeconds * 1000L

            if (forWatching) {
                val startMs = overrideStartMs ?: repository.getResumePositionMs(target.id)
                val track = pickPreferredTrack(res)
                if (res.isLive && !res.hlsUrl.isNullOrBlank()) {
                    prepareHls(res.hlsUrl, unmuted = true)
                } else if (track != null) {
                    prepareTrack(res, track, startMs, unmuted = true)
                } else if (!res.hlsUrl.isNullOrBlank()) {
                    prepareHls(res.hlsUrl, unmuted = true)
                } else {
                    fail("Нет подходящего видеопотока")
                }
            } else {
                // Fast muted preview (<= 720p progressive or HLS)
                val previewTrack = res.tracks.firstOrNull { it.isProgressive && it.height <= 720 }
                    ?: res.tracks.lastOrNull { it.height <= 720 }
                    ?: res.tracks.lastOrNull()
                if (res.isLive && !res.hlsUrl.isNullOrBlank()) {
                    prepareHls(res.hlsUrl, unmuted = false)
                } else if (previewTrack != null) {
                    prepareTrack(res, previewTrack, startMs = 0L, unmuted = false)
                } else if (!res.previewUrl.isNullOrBlank()) {
                    prepareProgressiveUrl(res.previewUrl, unmuted = false)
                }
            }
        }
    }

    private fun pickPreferredTrack(res: ResolvedVideo): VideoStreamTrack? {
        val maxH = preferences.qualityPreference.maxHeight
        return if (maxH != null) {
            res.tracks.firstOrNull { it.height <= maxH } ?: res.tracks.lastOrNull()
        } else {
            res.tracks.firstOrNull()
        }
    }

    private fun prepareTrack(
        res: ResolvedVideo,
        track: VideoStreamTrack,
        startMs: Long,
        unmuted: Boolean,
    ) {
        selectedTrack = track
        telemetry = "${track.label} · ${track.codec}"
        val source: MediaSource = if (!track.isProgressive && !track.audioUrl.isNullOrBlank()) {
            val videoSource = ProgressiveMediaSource.Factory(dataSourceFactory)
                .createMediaSource(MediaItem.fromUri(track.videoUrl))
            val audioSource = ProgressiveMediaSource.Factory(dataSourceFactory)
                .createMediaSource(MediaItem.fromUri(track.audioUrl))
            MergingMediaSource(true, videoSource, audioSource)
        } else {
            ProgressiveMediaSource.Factory(dataSourceFactory)
                .createMediaSource(MediaItem.fromUri(track.videoUrl))
        }

        phase = if (unmuted) Phase.FULL_LOADED else Phase.PREVIEW_LOADED
        exo.volume = if (unmuted) 1f else 0f
        exo.setMediaSource(source, startMs)
        exo.prepare()
        exo.playWhenReady = true
    }

    private fun prepareProgressiveUrl(url: String, unmuted: Boolean) {
        val source = ProgressiveMediaSource.Factory(dataSourceFactory)
            .createMediaSource(MediaItem.fromUri(url))
        phase = if (unmuted) Phase.FULL_LOADED else Phase.PREVIEW_LOADED
        exo.volume = if (unmuted) 1f else 0f
        exo.setMediaSource(source)
        exo.prepare()
        exo.playWhenReady = true
    }

    private fun prepareHls(hlsUrl: String, unmuted: Boolean) {
        val source = HlsMediaSource.Factory(dataSourceFactory)
            .setAllowChunklessPreparation(true)
            .createMediaSource(MediaItem.fromUri(hlsUrl))
        phase = if (unmuted) Phase.FULL_LOADED else Phase.PREVIEW_LOADED
        exo.volume = if (unmuted) 1f else 0f
        exo.setMediaSource(source)
        exo.prepare()
        exo.playWhenReady = true
    }

    private fun clear() {
        loadJob?.cancel()
        phase = Phase.IDLE
        video = null
        resolved = null
        frameVisible = false
        isLoading = false
        error = null
        positionMs = 0L
        durationMs = 0L
        tracks = emptyList()
        selectedTrack = null
        relatedVideos = emptyList()
        telemetry = ""
        exo.stop()
        exo.clearMediaItems()
    }

    private fun fail(message: String) {
        phase = Phase.FAILED
        isLoading = false
        frameVisible = false
        error = message
    }

    private companion object {
        const val PREVIEW_DWELL_MS = 950L
    }
}

@OptIn(UnstableApi::class)
private fun formatTelemetry(format: Format?, selected: VideoStreamTrack?): String {
    if (selected != null) {
        val mbps = if (selected.bitrate > 0) {
            String.format(java.util.Locale.US, "%.1f Mbps", selected.bitrate / 1_000_000f)
        } else {
            ""
        }
        return listOf(selected.label, selected.codec, mbps).filter { it.isNotBlank() }.joinToString(" · ")
    }
    if (format == null || format.height <= 0) return ""
    val fps = if (format.frameRate > 0f) format.frameRate.roundToInt() else 0
    return if (fps >= 50) "${format.height}p$fps" else "${format.height}p"
}
