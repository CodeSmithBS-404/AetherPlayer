package com.aether.player.data.subtitles

import android.content.Context
import com.aether.player.core.model.OnlineSubtitleResult
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.io.ByteArrayInputStream
import java.io.File
import java.io.FileOutputStream
import java.io.RandomAccessFile
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.util.zip.GZIPInputStream
import java.util.zip.ZipInputStream

/**
 * Full Online Subtitle Search & 1-Tap Download engine supporting:
 * 1. **OpenSubtitles REST API v1** (`api.opensubtitles.com/api/v1`) with 64-bit moviehash + title/S/E.
 * 2. **SubDL API** (`api.subdl.com/api/v1`) covering movies, TV, anime, and the Subscene archive.
 * - Automatically extracts `.srt`/`.ass`/`.vtt` from `.zip` or `.gz` downloads.
 * - Saves permanently into `filesDir/downloaded_subs/<mediaId>/`.
 */
object OnlineSubtitleService {

    private const val OPENSUB_BASE = "https://api.opensubtitles.com/api/v1"
    private const val SUBDL_BASE = "https://api.subdl.com/api/v1"
    private const val USER_AGENT = "AetherPlayer v2.2"

    val supportedLanguages = listOf(
        "en" to "English",
        "hi" to "Hindi",
        "es" to "Spanish",
        "fr" to "French",
        "ar" to "Arabic",
        "id" to "Indonesian",
        "pt" to "Portuguese",
        "de" to "German",
        "ja" to "Japanese",
        "ko" to "Korean",
        "zh" to "Chinese",
    )

    /**
     * Computes the canonical OpenSubtitles 64-bit hash from file size + first 64 KB + last 64 KB.
     */
    fun computeOpenSubtitlesHash(filePath: String): String? {
        if (filePath.isBlank()) return null
        val file = File(filePath)
        if (!file.isFile || !file.canRead()) return null
        val chunkSize = 65536L
        val fileSize = file.length()
        if (fileSize < chunkSize * 2) return null

        return runCatching {
            var hash = fileSize
            val head = ByteArray(chunkSize.toInt())
            val tail = ByteArray(chunkSize.toInt())
            RandomAccessFile(file, "r").use { raf ->
                raf.readFully(head)
                raf.seek(fileSize - chunkSize)
                raf.readFully(tail)
            }
            val headBuf = ByteBuffer.wrap(head).order(ByteOrder.LITTLE_ENDIAN)
            val tailBuf = ByteBuffer.wrap(tail).order(ByteOrder.LITTLE_ENDIAN)
            while (headBuf.remaining() >= 8) hash += headBuf.long
            while (tailBuf.remaining() >= 8) hash += tailBuf.long
            String.format("%016x", hash)
        }.getOrNull()
    }

    suspend fun search(
        query: String,
        language: String,
        season: Int? = null,
        episode: Int? = null,
        movieHash: String? = null,
        openSubApiKey: String,
        subDlApiKey: String,
    ): Result<List<OnlineSubtitleResult>> = withContext(Dispatchers.IO) {
        if (openSubApiKey.isBlank() && subDlApiKey.isBlank()) {
            return@withContext Result.failure(IllegalStateException("Add an OpenSubtitles or SubDL API key in Settings → Subtitles, or use Browser Search below."))
        }
        val results = mutableListOf<OnlineSubtitleResult>()
        val errors = mutableListOf<String>()

        if (openSubApiKey.isNotBlank()) {
            runCatching {
                searchOpenSubtitles(query, language, season, episode, movieHash, openSubApiKey)
            }.onSuccess { results.addAll(it) }
                .onFailure { errors.add("OpenSubtitles: ${it.message}") }
        }
        if (subDlApiKey.isNotBlank()) {
            runCatching {
                searchSubDl(query, language, season, episode, subDlApiKey)
            }.onSuccess { results.addAll(it) }
                .onFailure { errors.add("SubDL: ${it.message}") }
        }

        if (results.isEmpty() && errors.isNotEmpty()) {
            Result.failure(IllegalStateException(errors.joinToString("\n")))
        } else {
            val sorted = results.sortedWith(compareByDescending<OnlineSubtitleResult> { it.isHashMatch }.thenByDescending { it.downloadCount })
            Result.success(sorted)
        }
    }

    private fun searchOpenSubtitles(
        query: String,
        language: String,
        season: Int?,
        episode: Int?,
        movieHash: String?,
        apiKey: String,
    ): List<OnlineSubtitleResult> {
        val params = mutableListOf<String>()
        if (query.isNotBlank()) params.add("query=${enc(query)}")
        if (language.isNotBlank()) params.add("languages=${enc(language)}")
        if (season != null && season > 0) params.add("season_number=$season")
        if (episode != null && episode > 0) params.add("episode_number=$episode")
        if (!movieHash.isNullOrBlank()) params.add("moviehash=${enc(movieHash)}")

        val url = "$OPENSUB_BASE/subtitles?${params.joinToString("&")}"
        val body = httpGet(url, mapOf("Api-Key" to apiKey, "User-Agent" to USER_AGENT))
        val data = JSONObject(body).optJSONArray("data") ?: return emptyList()
        val list = ArrayList<OnlineSubtitleResult>(data.length())
        for (i in 0 until data.length().coerceAtMost(25)) {
            val item = data.getJSONObject(i)
            val attrs = item.optJSONObject("attributes") ?: continue
            val files = attrs.optJSONArray("files")
            val firstFile = if (files != null && files.length() > 0) files.getJSONObject(0) else continue
            val fileId = firstFile.optInt("file_id", 0)
            if (fileId <= 0) continue
            val release = attrs.optString("release").ifBlank { firstFile.optString("file_name", "Subtitle") }
            val hashMatch = attrs.optBoolean("moviehash_match", false)
            list.add(
                OnlineSubtitleResult(
                    id = "os_${item.optString("id")}_$fileId",
                    provider = "OpenSubtitles",
                    title = release,
                    language = attrs.optString("language", language).uppercase(),
                    fileId = fileId.toString(),
                    downloadCount = attrs.optInt("download_count", 0),
                    isHashMatch = hashMatch,
                    format = release.substringAfterLast('.', "SRT").take(4).uppercase(),
                ),
            )
        }
        return list
    }

    private fun searchSubDl(
        query: String,
        language: String,
        season: Int?,
        episode: Int?,
        apiKey: String,
    ): List<OnlineSubtitleResult> {
        val params = mutableListOf(
            "api_key=${enc(apiKey)}",
            "film_name=${enc(query)}",
            "languages=${enc(language.uppercase())}",
            "subs_per_page=20",
        )
        if (season != null && season > 0) params.add("season_number=$season")
        if (episode != null && episode > 0) params.add("episode_number=$episode")

        val url = "$SUBDL_BASE/subtitles?${params.joinToString("&")}"
        val body = httpGet(url, mapOf("User-Agent" to USER_AGENT))
        val root = JSONObject(body)
        if (!root.optBoolean("status", true)) return emptyList()
        val subs = root.optJSONArray("subtitles") ?: return emptyList()
        val list = ArrayList<OnlineSubtitleResult>(subs.length())
        for (i in 0 until subs.length().coerceAtMost(25)) {
            val s = subs.getJSONObject(i)
            val rawUrl = s.optString("url")
            if (rawUrl.isBlank()) continue
            val fullUrl = if (rawUrl.startsWith("http")) rawUrl else "https://dl.subdl.com$rawUrl"
            list.add(
                OnlineSubtitleResult(
                    id = "subdl_${i}_${rawUrl.hashCode()}",
                    provider = "SubDL",
                    title = s.optString("release_name").ifBlank { s.optString("name", query) },
                    language = s.optString("language", language).uppercase(),
                    downloadUrl = fullUrl,
                    downloadCount = s.optInt("hi", 0),
                    format = "SRT",
                ),
            )
        }
        return list
    }

    suspend fun downloadAndExtract(
        context: Context,
        mediaKey: String,
        result: OnlineSubtitleResult,
        openSubApiKey: String,
    ): Result<File> = withContext(Dispatchers.IO) {
        runCatching {
            val downloadUrl = if (result.provider == "OpenSubtitles") {
                val payload = JSONObject().put("file_id", result.fileId.toInt()).toString()
                val resp = httpPostJson(
                    "$OPENSUB_BASE/download",
                    payload,
                    mapOf("Api-Key" to openSubApiKey, "User-Agent" to USER_AGENT, "Content-Type" to "application/json"),
                )
                JSONObject(resp).getString("link")
            } else {
                result.downloadUrl
            }

            val bytes = httpGetBytes(downloadUrl)
            val safeId = mediaKey.replace(Regex("""[^a-zA-Z0-9_-]"""), "_").take(48)
            val destDir = File(context.filesDir, "downloaded_subs/$safeId").apply { mkdirs() }
            val safeBase = result.title.replace(Regex("""[^a-zA-Z0-9._-]"""), "_").take(50).ifBlank { "subtitle" }

            // Auto-extract .zip or .gz if needed
            val extracted: Pair<String, ByteArray> = when {
                isZip(bytes) -> extractFirstSubFromZip(bytes)
                    ?: throw IllegalStateException("Archive contained no .srt/.ass/.vtt file")
                isGzip(bytes) -> "${safeBase}.srt" to GZIPInputStream(ByteArrayInputStream(bytes)).use { it.readBytes() }
                else -> {
                    val ext = if (result.format.lowercase() in listOf("ass", "ssa", "vtt", "srt")) result.format.lowercase() else "srt"
                    "${safeBase}.$ext" to bytes
                }
            }

            val destFile = File(destDir, extracted.first)
            FileOutputStream(destFile).use { it.write(extracted.second) }
            destFile
        }
    }

    suspend fun testOpenSubtitlesKey(apiKey: String): Result<String> = withContext(Dispatchers.IO) {
        runCatching {
            val body = httpGet(
                "$OPENSUB_BASE/infos/languages",
                mapOf("Api-Key" to apiKey.trim(), "User-Agent" to USER_AGENT),
            )
            if (JSONObject(body).has("data")) "OpenSubtitles key valid!" else "Connected"
        }
    }

    suspend fun testSubDlKey(apiKey: String): Result<String> = withContext(Dispatchers.IO) {
        runCatching {
            val body = httpGet(
                "$SUBDL_BASE/subtitles?api_key=${enc(apiKey.trim())}&film_name=Inception&languages=EN&subs_per_page=1",
                mapOf("User-Agent" to USER_AGENT),
            )
            val obj = JSONObject(body)
            if (obj.optBoolean("status", false)) "SubDL key valid!" else obj.optString("error", "Invalid key")
        }
    }

    private fun extractFirstSubFromZip(bytes: ByteArray): Pair<String, ByteArray>? {
        val validExts = setOf("srt", "ass", "ssa", "vtt", "sub")
        ZipInputStream(ByteArrayInputStream(bytes)).use { zis ->
            var entry = zis.nextEntry
            while (entry != null) {
                if (!entry.isDirectory) {
                    val name = entry.name.substringAfterLast('/')
                    val ext = name.substringAfterLast('.', "").lowercase()
                    if (ext in validExts) {
                        return name.replace(Regex("""[^a-zA-Z0-9._-]"""), "_") to zis.readBytes()
                    }
                }
                entry = zis.nextEntry
            }
        }
        return null
    }

    private fun isZip(bytes: ByteArray): Boolean =
        bytes.size >= 4 && bytes[0] == 0x50.toByte() && bytes[1] == 0x4B.toByte()

    private fun isGzip(bytes: ByteArray): Boolean =
        bytes.size >= 2 && bytes[0] == 0x1F.toByte() && bytes[1] == 0x8B.toByte()

    private fun httpGet(url: String, headers: Map<String, String>): String {
        val conn = (URL(url).openConnection() as HttpURLConnection).apply {
            requestMethod = "GET"
            connectTimeout = 10_000
            readTimeout = 12_000
            headers.forEach { (k, v) -> setRequestProperty(k, v) }
        }
        val code = conn.responseCode
        val stream = if (code in 200..299) conn.inputStream else conn.errorStream
        val text = stream?.bufferedReader()?.use { it.readText() }.orEmpty()
        conn.disconnect()
        if (code !in 200..299) throw IllegalStateException("HTTP $code")
        return text
    }

    private fun httpPostJson(url: String, jsonBody: String, headers: Map<String, String>): String {
        val conn = (URL(url).openConnection() as HttpURLConnection).apply {
            requestMethod = "POST"
            doOutput = true
            connectTimeout = 10_000
            readTimeout = 12_000
            headers.forEach { (k, v) -> setRequestProperty(k, v) }
        }
        conn.outputStream.use { it.write(jsonBody.toByteArray(Charsets.UTF_8)) }
        val code = conn.responseCode
        val stream = if (code in 200..299) conn.inputStream else conn.errorStream
        val text = stream?.bufferedReader()?.use { it.readText() }.orEmpty()
        conn.disconnect()
        if (code !in 200..299) throw IllegalStateException("HTTP $code")
        return text
    }

    private fun httpGetBytes(url: String): ByteArray {
        val conn = (URL(url).openConnection() as HttpURLConnection).apply {
            instanceFollowRedirects = true
            connectTimeout = 12_000
            readTimeout = 20_000
            setRequestProperty("User-Agent", USER_AGENT)
        }
        val code = conn.responseCode
        if (code !in 200..299) {
            conn.disconnect()
            throw IllegalStateException("Download HTTP $code")
        }
        val data = conn.inputStream.use { it.readBytes() }
        conn.disconnect()
        return data
    }

    private fun enc(value: String): String = URLEncoder.encode(value, "UTF-8")
}
