package com.pulsetv.youtube.data.auth

import android.content.Context
import android.content.SharedPreferences
import com.pulsetv.youtube.domain.model.PlayerPreferences
import com.pulsetv.youtube.domain.model.QualityPreference
import com.pulsetv.youtube.domain.model.WatchProgress
import com.pulsetv.youtube.domain.model.YtSession
import com.pulsetv.youtube.domain.model.YtVideo
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.withContext
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

/**
 * Synchronous disk-flushed SharedPreferences store (commit()) so YouTube session cookies,
 * preferences, and watch resume positions survive Android TV standby and restarts reliably.
 */
class AppStore(
    context: Context,
    private val json: Json,
) {
    private object Keys {
        const val COOKIE_HEADER = "yt_cookie_header"
        const val SAPISID = "yt_sapisid"
        const val ACCOUNT_LABEL = "yt_account_label"
        const val QUALITY_PREF = "quality_pref"
        const val LIVE_PREVIEW = "live_preview"
        const val WATCH_PROGRESS = "watch_progress_v1"
    }

    private val prefs: SharedPreferences =
        context.applicationContext.getSharedPreferences("pulseyt_store_v1", Context.MODE_PRIVATE)

    private val _sessionFlow = MutableStateFlow(readSessionSync())
    val sessionFlow: Flow<YtSession?> = _sessionFlow.asStateFlow()

    private val _preferencesFlow = MutableStateFlow(readPreferencesSync())
    val preferencesFlow: Flow<PlayerPreferences> = _preferencesFlow.asStateFlow()

    private val _progressFlow = MutableStateFlow(readProgressSync())
    val progressFlow: Flow<List<WatchProgress>> = _progressFlow.asStateFlow()

    fun currentSession(): YtSession? = _sessionFlow.value

    fun currentPreferences(): PlayerPreferences = _preferencesFlow.value

    fun currentProgressList(): List<WatchProgress> = _progressFlow.value

    fun getResumePositionMs(videoId: String): Long {
        val entry = _progressFlow.value.firstOrNull { it.videoId == videoId } ?: return 0L
        val durMs = entry.durationSeconds * 1000L
        // Don't resume near the very end (> 93% finished) or first 8 seconds
        if (entry.positionMs < 8_000L) return 0L
        if (durMs > 0L && entry.positionMs > (durMs * 0.93).toLong()) return 0L
        return entry.positionMs
    }

    suspend fun saveSession(session: YtSession) = withContext(Dispatchers.IO) {
        prefs.edit()
            .putString(Keys.COOKIE_HEADER, session.cookieHeader)
            .putString(Keys.SAPISID, session.sapisid)
            .putString(Keys.ACCOUNT_LABEL, session.accountLabel)
            .commit()
        _sessionFlow.value = session
    }

    suspend fun clearSession() = withContext(Dispatchers.IO) {
        prefs.edit()
            .remove(Keys.COOKIE_HEADER)
            .remove(Keys.SAPISID)
            .remove(Keys.ACCOUNT_LABEL)
            .commit()
        _sessionFlow.value = null
    }

    suspend fun setQualityPreference(quality: QualityPreference) = withContext(Dispatchers.IO) {
        prefs.edit().putString(Keys.QUALITY_PREF, quality.name).commit()
        _preferencesFlow.value = readPreferencesSync()
    }

    suspend fun setLivePreviewEnabled(enabled: Boolean) = withContext(Dispatchers.IO) {
        prefs.edit().putBoolean(Keys.LIVE_PREVIEW, enabled).commit()
        _preferencesFlow.value = readPreferencesSync()
    }

    suspend fun saveWatchProgress(
        video: YtVideo,
        positionMs: Long,
        durationSeconds: Long,
        nowMs: Long = System.currentTimeMillis(),
    ) = withContext(Dispatchers.IO) {
        if (video.id.isBlank() || video.isLive) return@withContext
        val list = readProgressSync().toMutableList()
        list.removeAll { it.videoId == video.id }
        list.add(
            0,
            WatchProgress(
                videoId = video.id,
                title = video.title,
                channelName = video.channelName,
                thumbnailUrl = video.cardThumbnailUrl(),
                durationSeconds = durationSeconds.takeIf { it > 0L } ?: video.durationSeconds,
                positionMs = positionMs.coerceAtLeast(0L),
                updatedMs = nowMs,
            )
        )
        val trimmed = list.take(40)
        prefs.edit().putString(Keys.WATCH_PROGRESS, json.encodeToString(trimmed)).commit()
        _progressFlow.value = trimmed
    }

    private fun readSessionSync(): YtSession? {
        val cookie = prefs.getString(Keys.COOKIE_HEADER, null).orEmpty()
        val sapisid = prefs.getString(Keys.SAPISID, null).orEmpty()
        if (cookie.isBlank() || sapisid.isBlank()) return null
        return YtSession(
            cookieHeader = cookie,
            sapisid = sapisid,
            accountLabel = prefs.getString(Keys.ACCOUNT_LABEL, null)?.ifBlank { null } ?: "Google / YouTube",
        )
    }

    private fun readPreferencesSync(): PlayerPreferences {
        val raw = prefs.getString(Keys.QUALITY_PREF, null)
        val quality = raw?.let { name -> QualityPreference.entries.firstOrNull { it.name == name } }
            ?: QualityPreference.MAX_4K
        val livePreview = prefs.getBoolean(Keys.LIVE_PREVIEW, true)
        return PlayerPreferences(
            qualityPreference = quality,
            livePreviewEnabled = livePreview,
        )
    }

    private fun readProgressSync(): List<WatchProgress> {
        val raw = prefs.getString(Keys.WATCH_PROGRESS, null).orEmpty()
        if (raw.isBlank()) return emptyList()
        return runCatching { json.decodeFromString<List<WatchProgress>>(raw) }.getOrDefault(emptyList())
    }
}
