package com.pulsetv.youtube.di

import android.content.Context
import com.pulsetv.youtube.BuildConfig
import com.pulsetv.youtube.data.api.YouTubeInnerTubeClient
import com.pulsetv.youtube.data.auth.AppStore
import com.pulsetv.youtube.data.repository.YouTubeRepository
import com.pulsetv.youtube.data.stream.NewPipeOkHttpDownloader
import com.pulsetv.youtube.data.stream.YouTubeStreamResolver
import com.pulsetv.youtube.data.update.AppUpdater
import kotlinx.serialization.json.Json
import okhttp3.ConnectionPool
import okhttp3.OkHttpClient
import org.schabi.newpipe.extractor.NewPipe
import org.schabi.newpipe.extractor.localization.ContentCountry
import org.schabi.newpipe.extractor.localization.Localization
import java.util.Locale
import java.util.concurrent.TimeUnit

class AppContainer(context: Context) {
    val json: Json = Json {
        ignoreUnknownKeys = true
        coerceInputValues = true
        isLenient = true
    }

    val httpClient: OkHttpClient = OkHttpClient.Builder()
        .connectionPool(ConnectionPool(8, 5, TimeUnit.MINUTES))
        .connectTimeout(10, TimeUnit.SECONDS)
        .readTimeout(15, TimeUnit.SECONDS)
        .writeTimeout(10, TimeUnit.SECONDS)
        .retryOnConnectionFailure(true)
        .build()

    val appStore: AppStore = AppStore(context.applicationContext, json)

    init {
        val locale = Locale.getDefault()
        val lang = locale.language.ifBlank { "ru" }
        val country = locale.country.ifBlank { "RU" }
        NewPipe.init(
            NewPipeOkHttpDownloader(httpClient) { appStore.currentSession()?.cookieHeader },
            Localization(lang, country),
            ContentCountry(country),
        )
    }

    val innerTube: YouTubeInnerTubeClient = YouTubeInnerTubeClient(httpClient, json)

    val streamResolver: YouTubeStreamResolver = YouTubeStreamResolver()

    val repository: YouTubeRepository = YouTubeRepository(
        appStore = appStore,
        innerTube = innerTube,
        streamResolver = streamResolver,
    )

    val appUpdater: AppUpdater = AppUpdater(
        httpClient = httpClient,
        json = json,
        githubRepo = BuildConfig.GITHUB_REPO,
        currentVersion = BuildConfig.VERSION_NAME,
    )
}
