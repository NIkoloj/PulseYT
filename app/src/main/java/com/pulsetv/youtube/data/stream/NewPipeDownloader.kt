package com.pulsetv.youtube.data.stream

import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.schabi.newpipe.extractor.downloader.Downloader
import org.schabi.newpipe.extractor.downloader.Request as NpRequest
import org.schabi.newpipe.extractor.downloader.Response as NpResponse
import org.schabi.newpipe.extractor.exceptions.ReCaptchaException

class NewPipeOkHttpDownloader(
    private val httpClient: OkHttpClient,
    private val cookieProvider: () -> String?,
) : Downloader() {

    companion object {
        private const val USER_AGENT =
            "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/131.0.0.0 Safari/537.36"
    }

    override fun execute(request: NpRequest): NpResponse {
        val method = request.httpMethod()
        val data = request.dataToSend()
        val body = when {
            data != null -> data.toRequestBody(null)
            method.equals("POST", ignoreCase = true) -> ByteArray(0).toRequestBody(null)
            else -> null
        }

        val okBuilder = Request.Builder()
            .url(request.url())
            .method(method, body)
            .header("User-Agent", USER_AGENT)

        request.headers().forEach { (name, values) ->
            okBuilder.removeHeader(name)
            values.forEach { v -> okBuilder.addHeader(name, v) }
        }

        val cookie = cookieProvider()
        if (!cookie.isNullOrBlank() && request.url().contains("youtube.com", ignoreCase = true)) {
            okBuilder.header("Cookie", cookie)
        }

        httpClient.newCall(okBuilder.build()).execute().use { response ->
            if (response.code == 429) {
                throw ReCaptchaException("YouTube rate limit (429)", request.url())
            }
            val responseBody = response.body?.string().orEmpty()
            return NpResponse(
                response.code,
                response.message,
                response.headers.toMultimap(),
                responseBody,
                response.request.url.toString(),
            )
        }
    }
}
