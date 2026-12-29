package com.pulsetv.youtube.data.repository

import com.pulsetv.youtube.data.api.YouTubeInnerTubeClient
import com.pulsetv.youtube.data.auth.AppStore
import com.pulsetv.youtube.data.stream.YouTubeStreamResolver
import com.pulsetv.youtube.domain.model.PlayerPreferences
import com.pulsetv.youtube.domain.model.QualityPreference
import com.pulsetv.youtube.domain.model.ResolvedVideo
import com.pulsetv.youtube.domain.model.YtSession
import com.pulsetv.youtube.domain.model.YtShelf
import com.pulsetv.youtube.domain.model.YtVideo
import kotlinx.coroutines.flow.Flow

class YouTubeRepository(
    private val appStore: AppStore,
    private val innerTube: YouTubeInnerTubeClient,
    private val streamResolver: YouTubeStreamResolver,
) {
    val sessionFlow: Flow<YtSession?> = appStore.sessionFlow
    val preferencesFlow: Flow<PlayerPreferences> = appStore.preferencesFlow

    fun isSignedIn(): Boolean = appStore.currentSession() != null

    fun getResumePositionMs(videoId: String): Long = appStore.getResumePositionMs(videoId)

    suspend fun saveSession(session: YtSession) = appStore.saveSession(session)

    suspend fun logout() = appStore.clearSession()

    suspend fun setQualityPreference(quality: QualityPreference) =
        appStore.setQualityPreference(quality)

    suspend fun setLivePreviewEnabled(enabled: Boolean) =
        appStore.setLivePreviewEnabled(enabled)

    suspend fun saveWatchProgress(video: YtVideo, positionMs: Long, durationSeconds: Long) =
        appStore.saveWatchProgress(video, positionMs, durationSeconds)

    /**
     * Loads the unified Home shelves («Главная с предложкой», strictly zero Shorts):
     * - Shelf 1: Personalized recommendations (or Trending fallback if guest mode returns empty)
     * - Shelf 2 (if available): More picks from the feed
     * - Shelf 3 (if user has local watch progress): «Продолжить просмотр»
     */
    suspend fun loadHomeShelves(): List<YtShelf> {
        val session = appStore.currentSession()
        val fetched = runCatching { innerTube.fetchHomeRecommendations(session) }
            .getOrDefault(emptyList())
            .ifEmpty {
                runCatching { streamResolver.fetchGuestTrendingFallback() }.getOrDefault(emptyList())
            }

        val shelves = mutableListOf<YtShelf>()

        val primaryTitle = if (session != null) "Для вас" else "Популярное сейчас"
        if (fetched.isNotEmpty()) {
            val splitAt = if (fetched.size >= 18) 12 else fetched.size
            shelves += YtShelf(
                key = "recommended_main",
                title = primaryTitle,
                videos = fetched.take(splitAt),
            )
            val more = fetched.drop(splitAt)
            if (more.isNotEmpty()) {
                shelves += YtShelf(
                    key = "recommended_more",
                    title = "Ещё в предложке",
                    videos = more,
                )
            }
        }

        val continueWatching = appStore.currentProgressList()
            .filter { appStore.getResumePositionMs(it.videoId) > 0L }
            .map { it.toVideo() }
            .take(15)
        if (continueWatching.isNotEmpty()) {
            shelves += YtShelf(
                key = "continue",
                title = "Продолжить просмотр",
                videos = continueWatching,
            )
        }

        return shelves
    }

    suspend fun searchVideos(query: String): List<YtVideo> =
        innerTube.searchVideos(query, appStore.currentSession())

    suspend fun resolveVideo(videoId: String, forceRefresh: Boolean = false): ResolvedVideo =
        streamResolver.resolveVideo(videoId, forceRefresh = forceRefresh)
}
