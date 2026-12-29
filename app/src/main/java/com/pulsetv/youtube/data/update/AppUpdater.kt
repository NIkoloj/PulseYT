package com.pulsetv.youtube.data.update

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.Settings
import androidx.compose.runtime.Immutable
import androidx.core.content.FileProvider
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.File
import java.io.IOException

@Serializable
internal data class GitHubReleaseDto(
    @SerialName("tag_name") val tagName: String = "",
    val name: String = "",
    val body: String = "",
    val draft: Boolean = false,
    val prerelease: Boolean = false,
    val assets: List<GitHubAssetDto> = emptyList(),
)

@Serializable
internal data class GitHubAssetDto(
    val name: String = "",
    val size: Long = 0L,
    @SerialName("browser_download_url") val browserDownloadUrl: String = "",
)

@Immutable
data class AppReleaseInfo(
    val versionName: String,
    val tagName: String,
    val releaseNotes: String,
    val apkDownloadUrl: String,
    val apkFileName: String,
    val apkSizeBytes: Long,
)

sealed interface UpdateCheckResult {
    data object NotConfigured : UpdateCheckResult
    data object UpToDate : UpdateCheckResult
    data class UpdateAvailable(val release: AppReleaseInfo) : UpdateCheckResult
    data class Error(val message: String) : UpdateCheckResult
}

class AppUpdater(
    private val httpClient: OkHttpClient,
    private val json: Json,
    private val githubRepo: String,
    private val currentVersion: String,
) {
    val isConfigured: Boolean
        get() = githubRepo.contains('/') && githubRepo.length >= 3

    suspend fun checkForUpdate(): UpdateCheckResult = withContext(Dispatchers.IO) {
        if (!isConfigured) return@withContext UpdateCheckResult.NotConfigured

        val url = "https://api.github.com/repos/$githubRepo/releases/latest"
        val request = Request.Builder()
            .url(url)
            .header("Accept", "application/vnd.github+json")
            .header("User-Agent", "PulseYT-AndroidTV/$currentVersion")
            .get()
            .build()

        try {
            httpClient.newCall(request).execute().use { response ->
                if (response.code == 404) return@withContext UpdateCheckResult.UpToDate
                if (!response.isSuccessful) {
                    return@withContext UpdateCheckResult.Error("GitHub API вернул HTTP ${response.code}")
                }
                parseReleaseCheck(response.body?.string().orEmpty(), currentVersion)
            }
        } catch (e: Exception) {
            UpdateCheckResult.Error(e.message ?: "Не удалось проверить обновления")
        }
    }

    internal fun parseReleaseCheck(rawJson: String, localVersion: String): UpdateCheckResult {
        val dto = runCatching { json.decodeFromString<GitHubReleaseDto>(rawJson) }.getOrNull()
            ?: return UpdateCheckResult.Error("Неверный формат ответа GitHub Releases")

        if (dto.draft || dto.prerelease) return UpdateCheckResult.UpToDate

        val apkAsset = dto.assets.firstOrNull {
            it.name.endsWith(".apk", ignoreCase = true) && it.browserDownloadUrl.isNotBlank()
        } ?: return UpdateCheckResult.UpToDate

        val remoteVersion = normalizeVersion(dto.tagName.ifBlank { dto.name })
        if (!isNewerVersion(remoteVersion, localVersion)) return UpdateCheckResult.UpToDate

        return UpdateCheckResult.UpdateAvailable(
            AppReleaseInfo(
                versionName = remoteVersion,
                tagName = dto.tagName.ifBlank { "v$remoteVersion" },
                releaseNotes = dto.body.trim(),
                apkDownloadUrl = apkAsset.browserDownloadUrl,
                apkFileName = apkAsset.name,
                apkSizeBytes = apkAsset.size,
            )
        )
    }

    suspend fun downloadApk(
        context: Context,
        release: AppReleaseInfo,
        onProgress: (downloadedBytes: Long, totalBytes: Long) -> Unit,
    ): File = withContext(Dispatchers.IO) {
        val updatesDir = File(context.cacheDir, "updates").apply { mkdirs() }
        updatesDir.listFiles()?.forEach { it.delete() }

        val targetFile = File(updatesDir, "PulseYT-${release.versionName}.apk")
        val partFile = File(updatesDir, "PulseYT-${release.versionName}.apk.part")

        val request = Request.Builder()
            .url(release.apkDownloadUrl)
            .header("User-Agent", "PulseYT-AndroidTV/$currentVersion")
            .get()
            .build()

        httpClient.newCall(request).execute().use { response ->
            if (!response.isSuccessful) throw IOException("Не удалось скачать APK (HTTP ${response.code})")
            val body = response.body ?: throw IOException("Пустой ответ при загрузке APK")
            val total = body.contentLength().takeIf { it > 0L } ?: release.apkSizeBytes

            body.byteStream().use { input ->
                partFile.outputStream().use { output ->
                    val buffer = ByteArray(16 * 1024)
                    var downloaded = 0L
                    var lastEmit = 0L
                    while (true) {
                        val read = input.read(buffer)
                        if (read == -1) break
                        output.write(buffer, 0, read)
                        downloaded += read
                        val now = System.currentTimeMillis()
                        if (now - lastEmit >= 120L || downloaded == total) {
                            lastEmit = now
                            onProgress(downloaded, total)
                        }
                    }
                    output.flush()
                }
            }
        }

        if (!partFile.renameTo(targetFile)) {
            partFile.copyTo(targetFile, overwrite = true)
            partFile.delete()
        }
        targetFile
    }

    fun canRequestPackageInstalls(context: Context): Boolean =
        context.packageManager.canRequestPackageInstalls()

    fun createInstallPermissionIntent(context: Context): Intent =
        Intent(
            Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,
            Uri.parse("package:${context.packageName}"),
        ).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)

    fun createInstallApkIntent(context: Context, apkFile: File): Intent {
        val uri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", apkFile)
        return Intent(Intent.ACTION_VIEW).apply {
            setDataAndType(uri, "application/vnd.android.package-archive")
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
    }

    companion object {
        fun normalizeVersion(raw: String): String =
            raw.trim().removePrefix("v").removePrefix("V").substringBefore('-').trim()

        fun isNewerVersion(remoteRaw: String, currentRaw: String): Boolean {
            val rParts = normalizeVersion(remoteRaw).split('.').map { it.toIntOrNull() ?: 0 }
            val cParts = normalizeVersion(currentRaw).split('.').map { it.toIntOrNull() ?: 0 }
            val maxLen = maxOf(rParts.size, cParts.size)
            for (i in 0 until maxLen) {
                val r = rParts.getOrElse(i) { 0 }
                val c = cParts.getOrElse(i) { 0 }
                if (r != c) return r > c
            }
            return false
        }
    }
}
