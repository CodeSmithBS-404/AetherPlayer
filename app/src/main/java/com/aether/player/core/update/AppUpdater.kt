package com.aether.player.core.update

import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.core.content.FileProvider
import com.aether.player.BuildConfig
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.io.File
import java.io.FileOutputStream
import java.net.HttpURLConnection
import java.net.URL

data class UpdateInfo(
    val versionName: String,
    val remoteVersionCode: Int,
    val downloadUrl: String,
    val releaseNotes: String,
    val assetSizeBytes: Long,
    val isUpdateAvailable: Boolean,
)

/**
 * Queries GitHub Releases API for `CodeSmithBS-404/AetherPlayer`, compares exact
 * `versionCode`, downloads `AetherPlayer-release.apk` to app cache, and launches
 * Android's package installer via `FileProvider`.
 */
object AppUpdater {

    private const val RELEASES_API = "https://api.github.com/repos/CodeSmithBS-404/AetherPlayer/releases/latest"
    private val versionCodeRegex = Regex("""vCode[:\s]+(\d+)""", RegexOption.IGNORE_CASE)
    private val versionNameRegex = Regex("""vName[:\s]+([0-9.]+)""", RegexOption.IGNORE_CASE)

    suspend fun checkForUpdate(): Result<UpdateInfo> = withContext(Dispatchers.IO) {
        runCatching {
            val conn = (URL(RELEASES_API).openConnection() as HttpURLConnection).apply {
                requestMethod = "GET"
                connectTimeout = 8000
                readTimeout = 8000
                setRequestProperty("Accept", "application/vnd.github+json")
                setRequestProperty("User-Agent", "AetherPlayer/${BuildConfig.VERSION_NAME}")
            }
            try {
                val code = conn.responseCode
                if (code !in 200..299) error("GitHub API returned HTTP $code")
                val json = JSONObject(conn.inputStream.bufferedReader().readText())
                val body = json.optString("body", "")
                val name = json.optString("name", "")
                val assets = json.optJSONArray("assets")
                var apkUrl = ""
                var apkSize = 0L
                if (assets != null) {
                    for (i in 0 until assets.length()) {
                        val asset = assets.getJSONObject(i)
                        val assetName = asset.optString("name")
                        if (assetName.endsWith(".apk", ignoreCase = true)) {
                            apkUrl = asset.optString("browser_download_url")
                            apkSize = asset.optLong("size", 0L)
                            if (assetName.equals("AetherPlayer-release.apk", ignoreCase = true)) break
                        }
                    }
                }
                if (apkUrl.isBlank()) error("No APK asset attached to the latest release.")

                val remoteCode = versionCodeRegex.find(body)?.groupValues?.get(1)?.toIntOrNull() ?: 0
                val remoteName = versionNameRegex.find(body)?.groupValues?.get(1) ?: name
                val hasUpdate = if (remoteCode > 0) {
                    remoteCode > BuildConfig.VERSION_CODE
                } else {
                    false
                }

                UpdateInfo(
                    versionName = remoteName,
                    remoteVersionCode = remoteCode,
                    downloadUrl = apkUrl,
                    releaseNotes = body,
                    assetSizeBytes = apkSize,
                    isUpdateAvailable = hasUpdate,
                )
            } finally {
                conn.disconnect()
            }
        }
    }

    suspend fun downloadAndInstall(
        context: Context,
        downloadUrl: String,
        onProgress: (Float) -> Unit,
    ): Result<File> = withContext(Dispatchers.IO) {
        runCatching {
            val dir = File(context.cacheDir, "updates").apply { mkdirs() }
            val dest = File(dir, "AetherPlayer-update.apk")
            if (dest.exists()) dest.delete()

            val conn = (URL(downloadUrl).openConnection() as HttpURLConnection).apply {
                instanceFollowRedirects = true
                connectTimeout = 10_000
                readTimeout = 30_000
                setRequestProperty("User-Agent", "AetherPlayer/${BuildConfig.VERSION_NAME}")
            }
            try {
                val total = conn.contentLengthLong
                var downloaded = 0L
                val buffer = ByteArray(32 * 1024)
                conn.inputStream.use { input ->
                    FileOutputStream(dest).use { out ->
                        while (true) {
                            val read = input.read(buffer)
                            if (read <= 0) break
                            out.write(buffer, 0, read)
                            downloaded += read
                            if (total > 0L) onProgress((downloaded.toFloat() / total.toFloat()).coerceIn(0f, 1f))
                        }
                    }
                }
            } finally {
                conn.disconnect()
            }

            withContext(Dispatchers.Main) {
                launchInstaller(context, dest)
            }
            dest
        }
    }

    fun launchInstaller(context: Context, apkFile: File) {
        val uri: Uri = FileProvider.getUriForFile(
            context,
            "${context.packageName}.fileprovider",
            apkFile,
        )
        val intent = Intent(Intent.ACTION_VIEW).apply {
            setDataAndType(uri, "application/vnd.android.package-archive")
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        context.startActivity(intent)
    }
}
