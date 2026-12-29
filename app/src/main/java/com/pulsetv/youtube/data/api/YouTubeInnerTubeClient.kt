package com.pulsetv.youtube.data.api

import com.pulsetv.youtube.domain.model.YtSession
import com.pulsetv.youtube.domain.model.YtVideo
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonObject
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import java.io.IOException
import java.security.MessageDigest
import java.util.Locale

class YouTubeInnerTubeClient(
    private val httpClient: OkHttpClient,
    private val json: Json,
) {
    companion object {
        private const val ORIGIN = "https://www.youtube.com"
        private const val BROWSE_URL = "$ORIGIN/youtubei/v1/browse?prettyPrint=false"
        private const val SEARCH_URL = "$ORIGIN/youtubei/v1/search?prettyPrint=false"
        private const val WEB_CLIENT_VERSION = "2.20260707.01.00"
        private const val USER_AGENT =
            "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/131.0.0.0 Safari/537.36"
        private val JSON_TYPE = "application/json; charset=utf-8".toMediaType()
    }

    suspend fun fetchHomeRecommendations(session: YtSession?): List<YtVideo> = withContext(Dispatchers.IO) {
        val hl = Locale.getDefault().language.ifBlank { "ru" }
        val gl = Locale.getDefault().country.ifBlank { "RU" }
        val body = buildJsonObject {
            putJsonObject("context") {
                putJsonObject("client") {
                    put("clientName", "WEB")
                    put("clientVersion", WEB_CLIENT_VERSION)
                    put("hl", hl)
                    put("gl", gl)
                }
            }
            put("browseId", "FEwhat_to_watch")
        }
        val raw = postInnerTube(BROWSE_URL, body.toString(), session)
        YouTubeInnerTubeParser.extractVideosNoShorts(json.parseToJsonElement(raw))
    }

    suspend fun searchVideos(query: String, session: YtSession?): List<YtVideo> = withContext(Dispatchers.IO) {
        val trimmed = query.trim()
        if (trimmed.length < 2) return@withContext emptyList()
        val hl = Locale.getDefault().language.ifBlank { "ru" }
        val gl = Locale.getDefault().country.ifBlank { "RU" }
        val body = buildJsonObject {
            putJsonObject("context") {
                putJsonObject("client") {
                    put("clientName", "WEB")
                    put("clientVersion", WEB_CLIENT_VERSION)
                    put("hl", hl)
                    put("gl", gl)
                }
            }
            put("query", trimmed)
            // Official YouTube filter parameter: type = video (excludes channels/playlists)
            put("params", "EgIQAQ%3D%3D")
        }
        val raw = postInnerTube(SEARCH_URL, body.toString(), session)
        YouTubeInnerTubeParser.extractVideosNoShorts(json.parseToJsonElement(raw))
    }

    private fun postInnerTube(url: String, jsonBody: String, session: YtSession?): String {
        val builder = Request.Builder()
            .url(url)
            .header("User-Agent", USER_AGENT)
            .header("Origin", ORIGIN)
            .header("Referer", "$ORIGIN/")
            .header("X-YouTube-Client-Name", "1")
            .header("X-YouTube-Client-Version", WEB_CLIENT_VERSION)
            .post(jsonBody.toRequestBody(JSON_TYPE))

        if (session != null && session.cookieHeader.isNotBlank() && session.sapisid.isNotBlank()) {
            builder
                .header("Cookie", session.cookieHeader)
                .header("Authorization", buildSapisidHashHeader(session.sapisid))
                .header("X-Origin", ORIGIN)
        }

        httpClient.newCall(builder.build()).execute().use { response ->
            val raw = response.body?.string().orEmpty()
            if (!response.isSuccessful) {
                throw IOException("YouTube InnerTube error (HTTP ${response.code})")
            }
            return raw
        }
    }

    internal fun buildSapisidHashHeader(
        sapisid: String,
        timestampSec: Long = System.currentTimeMillis() / 1000L,
    ): String {
        val input = "$timestampSec $sapisid $ORIGIN"
        val digest = MessageDigest.getInstance("SHA-1").digest(input.toByteArray(Charsets.UTF_8))
        val hex = digest.joinToString("") { "%02x".format(it) }
        return "SAPISIDHASH ${timestampSec}_$hex"
    }
}
