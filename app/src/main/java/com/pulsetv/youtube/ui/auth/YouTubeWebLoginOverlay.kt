package com.pulsetv.youtube.ui.auth

import android.annotation.SuppressLint
import android.view.ViewGroup
import android.webkit.CookieManager
import android.webkit.WebChromeClient
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.Text
import com.pulsetv.youtube.domain.model.YtSession
import com.pulsetv.youtube.ui.components.TvActionButton
import com.pulsetv.youtube.ui.theme.PulseColors
import kotlinx.coroutines.delay

internal fun extractYouTubeSession(cookieHeader: String?): YtSession? {
    if (cookieHeader.isNullOrBlank()) return null
    val map = cookieHeader.split(';')
        .map { it.trim() }
        .mapNotNull { part ->
            val eq = part.indexOf('=')
            if (eq > 0) part.substring(0, eq).trim() to part.substring(eq + 1).trim() else null
        }
        .toMap()

    val sapisid = map["SAPISID"] ?: map["__Secure-3PAPISID"] ?: return null
    val hasSid = !map["SID"].isNullOrBlank() || !map["__Secure-3PSID"].isNullOrBlank()
    if (!hasSid || sapisid.length < 10) return null

    return YtSession(
        cookieHeader = cookieHeader,
        sapisid = sapisid,
        accountLabel = "Google / YouTube",
    )
}

@SuppressLint("SetJavaScriptEnabled")
@Composable
fun YouTubeWebLoginOverlay(
    onSessionCaptured: (YtSession) -> Unit,
    onDismiss: () -> Unit,
) {
    var webViewRef by remember { mutableStateOf<WebView?>(null) }
    var captured by remember { mutableStateOf(false) }

    BackHandler {
        val wv = webViewRef
        if (wv != null && wv.canGoBack()) wv.goBack() else onDismiss()
    }

    LaunchedEffect(Unit) {
        val cm = CookieManager.getInstance()
        cm.setAcceptCookie(true)
        while (!captured) {
            delay(1_000L)
            val session = extractYouTubeSession(cm.getCookie("https://www.youtube.com"))
                ?: extractYouTubeSession(cm.getCookie("https://m.youtube.com"))
            if (session != null) {
                captured = true
                onSessionCaptured(session)
                break
            }
        }
    }

    DisposableEffect(Unit) {
        onDispose {
            webViewRef?.apply {
                stopLoading()
                loadUrl("about:blank")
                destroy()
            }
            webViewRef = null
        }
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color(0xE6000000))
            .padding(horizontal = 40.dp, vertical = 22.dp),
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .clip(RoundedCornerShape(22.dp))
                .background(PulseColors.Surface)
                .border(1.dp, PulseColors.GlassBorder, RoundedCornerShape(22.dp)),
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(PulseColors.SurfaceElevated)
                    .padding(horizontal = 24.dp, vertical = 14.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "Вход в Google / YouTube",
                        color = Color.White,
                        style = MaterialTheme.typography.titleLarge,
                    )
                    Text(
                        text = "После входа ваша персональная «Главная с предложкой» загрузится автоматически.",
                        color = PulseColors.TextSecondary,
                        style = MaterialTheme.typography.bodyMedium,
                    )
                }
                TvActionButton(
                    text = "Закрыть",
                    icon = Icons.Rounded.Close,
                    onClick = onDismiss,
                )
            }

            AndroidView(
                factory = { ctx ->
                    WebView(ctx).apply {
                        layoutParams = ViewGroup.LayoutParams(
                            ViewGroup.LayoutParams.MATCH_PARENT,
                            ViewGroup.LayoutParams.MATCH_PARENT,
                        )
                        isFocusable = true
                        isFocusableInTouchMode = true
                        CookieManager.getInstance().setAcceptCookie(true)
                        CookieManager.getInstance().setAcceptThirdPartyCookies(this, true)
                        settings.apply {
                            javaScriptEnabled = true
                            domStorageEnabled = true
                            useWideViewPort = true
                            loadWithOverviewMode = true
                            userAgentString =
                                "Mozilla/5.0 (Linux; Android 13; TV) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/131.0.0.0 Mobile Safari/537.36"
                        }
                        webChromeClient = WebChromeClient()
                        webViewClient = object : WebViewClient() {
                            override fun onPageFinished(view: WebView?, url: String?) {
                                super.onPageFinished(view, url)
                                if (captured) return
                                val cm = CookieManager.getInstance()
                                val session = extractYouTubeSession(cm.getCookie("https://www.youtube.com"))
                                    ?: extractYouTubeSession(cm.getCookie("https://m.youtube.com"))
                                if (session != null) {
                                    captured = true
                                    onSessionCaptured(session)
                                }
                            }
                        }
                        loadUrl("https://accounts.google.com/ServiceLogin?service=youtube&continue=https%3A%2F%2Fm.youtube.com%2F")
                        requestFocus()
                        webViewRef = this
                    }
                },
                modifier = Modifier.fillMaxWidth().weight(1f),
            )
        }
    }
}
