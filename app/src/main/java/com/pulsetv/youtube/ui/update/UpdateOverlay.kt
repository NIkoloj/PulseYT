package com.pulsetv.youtube.ui.update

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.InstallMobile
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.Text
import com.pulsetv.youtube.BuildConfig
import com.pulsetv.youtube.data.update.AppReleaseInfo
import com.pulsetv.youtube.data.update.AppUpdater
import com.pulsetv.youtube.ui.components.TvActionButton
import com.pulsetv.youtube.ui.theme.PulseColors
import kotlinx.coroutines.launch
import java.io.File
import java.util.Locale

@Composable
fun UpdateOverlay(
    release: AppReleaseInfo,
    updater: AppUpdater,
    onDismiss: () -> Unit,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val primaryFocus = remember { FocusRequester() }

    var isDownloading by remember { mutableStateOf(false) }
    var progress by remember { mutableFloatStateOf(0f) }
    var progressText by remember { mutableStateOf("") }
    var downloadedApk by remember { mutableStateOf<File?>(null) }
    var errorText by remember { mutableStateOf<String?>(null) }
    var needsInstallPermission by remember { mutableStateOf(false) }

    LaunchedEffect(Unit) {
        runCatching { primaryFocus.requestFocus() }
    }

    fun triggerInstall(apkFile: File) {
        if (!updater.canRequestPackageInstalls(context)) {
            needsInstallPermission = true
            runCatching { context.startActivity(updater.createInstallPermissionIntent(context)) }
            return
        }
        needsInstallPermission = false
        runCatching {
            context.startActivity(updater.createInstallApkIntent(context, apkFile))
        }.onFailure { err ->
            errorText = err.message ?: "Не удалось открыть установщик Android"
        }
    }

    fun startDownload() {
        if (isDownloading) return
        isDownloading = true
        errorText = null
        progress = 0f
        progressText = "Подключаемся к GitHub Releases…"
        scope.launch {
            try {
                val file = updater.downloadApk(context, release) { downloaded, total ->
                    val dlMb = downloaded / (1024f * 1024f)
                    if (total > 0L) {
                        val totalMb = total / (1024f * 1024f)
                        progress = (downloaded.toFloat() / total.toFloat()).coerceIn(0f, 1f)
                        progressText = String.format(Locale.US, "Загрузка: %.1f / %.1f МБ (%d%%)", dlMb, totalMb, (progress * 100).toInt())
                    } else {
                        progressText = String.format(Locale.US, "Загружено: %.1f МБ", dlMb)
                    }
                }
                downloadedApk = file
                isDownloading = false
                progress = 1f
                progressText = "Загрузка завершена — запускаем установку…"
                triggerInstall(file)
            } catch (e: Exception) {
                isDownloading = false
                errorText = e.message ?: "Ошибка загрузки обновления"
            }
        }
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color(0xC2000000)),
        contentAlignment = Alignment.Center,
    ) {
        Column(
            modifier = Modifier
                .widthIn(max = 620.dp)
                .fillMaxWidth(0.70f)
                .clip(RoundedCornerShape(26.dp))
                .background(PulseColors.Surface)
                .border(1.dp, PulseColors.GlassBorder, RoundedCornerShape(26.dp))
                .padding(34.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            Text("Доступно обновление PulseYT", color = Color.White, style = MaterialTheme.typography.headlineLarge)
            Text("v${BuildConfig.VERSION_NAME.substringBefore('-')}  →  ${release.tagName}", color = PulseColors.AccentSoft, style = MaterialTheme.typography.titleLarge)

            if (release.releaseNotes.isNotBlank()) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(14.dp))
                        .background(PulseColors.SurfaceElevated)
                        .padding(16.dp),
                ) {
                    Text(
                        text = release.releaseNotes,
                        color = PulseColors.TextSecondary,
                        style = MaterialTheme.typography.bodyMedium,
                        maxLines = 6,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }

            if (isDownloading || downloadedApk != null) {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(6.dp)
                            .clip(RoundedCornerShape(999.dp))
                            .background(PulseColors.SurfaceElevated),
                    ) {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth(progress.coerceIn(0.03f, 1f))
                                .height(6.dp)
                                .clip(RoundedCornerShape(999.dp))
                                .background(Color.White),
                        )
                    }
                    Text(progressText, color = PulseColors.TextSecondary, style = MaterialTheme.typography.bodyMedium)
                }
            }

            if (needsInstallPermission) {
                Text(
                    text = "Разрешите установку обновлений для PulseYT в системных настройках, вернитесь назад и нажмите «Установить сейчас».",
                    color = PulseColors.Warning,
                    style = MaterialTheme.typography.bodyMedium,
                )
            }

            errorText?.let { Text(it, color = PulseColors.LiveCrimson, style = MaterialTheme.typography.bodyMedium) }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                TvActionButton(
                    text = when {
                        isDownloading -> "Скачиваем…"
                        downloadedApk != null -> "Установить сейчас"
                        else -> "Скачать и установить"
                    },
                    icon = if (downloadedApk != null) Icons.Rounded.InstallMobile else Icons.Rounded.Download,
                    primary = true,
                    onClick = {
                        val file = downloadedApk
                        if (file != null && file.exists()) triggerInstall(file) else startDownload()
                    },
                    modifier = Modifier.focusRequester(primaryFocus),
                )
                TvActionButton(text = "Позже", icon = Icons.Rounded.Close, onClick = onDismiss)
            }
        }
    }
}
