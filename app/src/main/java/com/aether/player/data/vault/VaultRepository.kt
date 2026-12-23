package com.aether.player.data.vault

import android.content.ContentResolver
import android.content.ContentValues
import android.content.Context
import android.graphics.Bitmap
import android.media.MediaMetadataRetriever
import android.media.MediaScannerConnection
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import android.provider.OpenableColumns
import com.aether.player.core.model.VaultItem
import com.aether.player.data.local.VaultDao
import com.aether.player.data.local.VaultItemEntity
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.FileOutputStream
import java.io.RandomAccessFile
import java.util.UUID

/**
 * Bulletproof encrypted Private Vault:
 * - AES-256-CTR encrypted payloads in `filesDir/vault/<uuid>.vlt`
 * - AES-256-GCM encrypted thumbnails in `filesDir/vault_thumbs/<uuid>.thm`
 * - Encrypted metadata in Room (`vault_items`)
 * - Zero plaintext on disk during playback (via [VaultLoopbackServer])
 * - Source deletion cleanup + Unhide/Export back to `Movies/AetherPlayer`
 */
class VaultRepository(
    private val context: Context,
    private val vaultDao: VaultDao,
) {

    private val vaultDir: File
        get() = File(context.filesDir, "vault").also { dir ->
            if (!dir.exists()) dir.mkdirs()
            val nomedia = File(dir, ".nomedia")
            if (!nomedia.exists()) runCatching { nomedia.createNewFile() }
        }

    private val thumbDir: File
        get() = File(context.filesDir, "vault_thumbs").also { dir ->
            if (!dir.exists()) dir.mkdirs()
            val nomedia = File(dir, ".nomedia")
            if (!nomedia.exists()) runCatching { nomedia.createNewFile() }
        }

    suspend fun listItems(): List<VaultItem> = withContext(Dispatchers.IO) {
        vaultDao.getAll().mapNotNull { entity ->
            if (!File(entity.vltPath).exists()) return@mapNotNull null
            val meta = runCatching { JSONObject(VaultCrypto.decryptString(entity.encryptedMeta)) }.getOrNull()
            val originalName = meta?.optString("name", "Private Video") ?: "Private Video"
            val mimeType = meta?.optString("mime", "video/mp4") ?: "video/mp4"
            VaultItem(
                id = entity.id,
                fileName = originalName,
                filePath = entity.vltPath,
                thumbPath = entity.thumbPath,
                sizeBytes = entity.sizeBytes,
                durationMs = entity.durationMs,
                width = entity.width,
                height = entity.height,
                mimeType = mimeType,
                modifiedMs = entity.dateHiddenMs,
            )
        }
    }

    suspend fun decryptThumbnail(item: VaultItem): ByteArray? = withContext(Dispatchers.IO) {
        if (item.thumbPath.isBlank()) return@withContext null
        val file = File(item.thumbPath)
        if (!file.isFile) return@withContext null
        runCatching { VaultCrypto.decryptBytes(file.readBytes()) }.getOrNull()
    }

    /**
     * Encrypts [uri] into `filesDir/vault/<uuid>.vlt`, saves encrypted thumbnail & metadata,
     * and returns the created [VaultItem]. Caller then invokes [deleteOriginalAfterImport].
     */
    suspend fun importAndEncrypt(contentResolver: ContentResolver, uri: Uri): VaultItem? =
        withContext(Dispatchers.IO) {
            val id = UUID.randomUUID().toString()
            val rawName = resolveDisplayName(contentResolver, uri) ?: "vault_$id.mp4"
            val mime = contentResolver.getType(uri) ?: "video/mp4"
            val vltFile = File(vaultDir, "$id.vlt")
            val thmFile = File(thumbDir, "$id.thm")

            // Probe metadata + thumbnail BEFORE source deletion
            var durationMs = 0L
            var width = 0
            var height = 0
            var thumbBytes: ByteArray? = null
            runCatching {
                val retriever = MediaMetadataRetriever()
                try {
                    retriever.setDataSource(context, uri)
                    durationMs = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)?.toLongOrNull() ?: 0L
                    width = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_WIDTH)?.toIntOrNull() ?: 0
                    height = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_HEIGHT)?.toIntOrNull() ?: 0
                    val bmp = retriever.getFrameAtTime(2_000_000L, MediaMetadataRetriever.OPTION_CLOSEST_SYNC)
                    if (bmp != null) {
                        val scaled = Bitmap.createScaledBitmap(bmp, 320, (320 * bmp.height / bmp.width.coerceAtLeast(1)).coerceAtLeast(1), true)
                        thumbBytes = ByteArrayOutputStream().use { baos ->
                            scaled.compress(Bitmap.CompressFormat.JPEG, 78, baos)
                            baos.toByteArray()
                        }
                        if (scaled !== bmp) scaled.recycle()
                        bmp.recycle()
                    }
                } finally {
                    retriever.release()
                }
            }

            val knownSize = resolveSize(contentResolver, uri)
            val encryptedPlainSize = contentResolver.openInputStream(uri)?.use { input ->
                FileOutputStream(vltFile).use { output ->
                    VaultCrypto.encryptStreamToFile(input, output, knownSize)
                }
            } ?: return@withContext null

            // Encrypt thumbnail
            var savedThumbPath = ""
            thumbBytes?.let { raw ->
                runCatching {
                    thmFile.writeBytes(VaultCrypto.encryptBytes(raw))
                    savedThumbPath = thmFile.absolutePath
                }
            }

            // Encrypt metadata inside Room
            val metaJson = JSONObject()
                .put("name", rawName)
                .put("mime", mime)
                .toString()
            val encryptedMeta = VaultCrypto.encryptString(metaJson)
            val now = System.currentTimeMillis()

            val entity = VaultItemEntity(
                id = id,
                encryptedMeta = encryptedMeta,
                vltPath = vltFile.absolutePath,
                thumbPath = savedThumbPath,
                sizeBytes = encryptedPlainSize,
                durationMs = durationMs,
                width = width,
                height = height,
                dateHiddenMs = now,
            )
            vaultDao.upsert(entity)

            VaultItem(
                id = id,
                fileName = rawName,
                filePath = vltFile.absolutePath,
                thumbPath = savedThumbPath,
                sizeBytes = encryptedPlainSize,
                durationMs = durationMs,
                width = width,
                height = height,
                mimeType = mime,
                modifiedMs = now,
            )
        }

    /**
     * Best-effort immediate removal of original shared-storage file on Android 10 and below
     * (on Android 11+, UI launches `MediaStore.createDeleteRequest` IntentSender).
     */
    suspend fun deleteOriginalLegacy(contentResolver: ContentResolver, uri: Uri, filePath: String?): Boolean =
        withContext(Dispatchers.IO) {
            val deleted = runCatching { contentResolver.delete(uri, null, null) > 0 }.getOrDefault(false)
            if (!filePath.isNullOrBlank()) {
                runCatching { File(filePath).delete() }
                runCatching { MediaScannerConnection.scanFile(context, arrayOf(filePath), null, null) }
            }
            deleted
        }

    /**
     * Decrypts `.vlt` back out to `Movies/AetherPlayer/` when the user explicitly taps Unhide / Export.
     */
    suspend fun exportUnhide(item: VaultItem): Boolean = withContext(Dispatchers.IO) {
        val vltFile = File(item.filePath)
        if (!vltFile.isFile) return@withContext false
        val values = ContentValues().apply {
            put(MediaStore.Video.Media.DISPLAY_NAME, item.fileName)
            put(MediaStore.Video.Media.MIME_TYPE, item.mimeType)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                put(MediaStore.Video.Media.RELATIVE_PATH, "${Environment.DIRECTORY_MOVIES}/AetherPlayer")
            }
        }
        val destUri = context.contentResolver.insert(MediaStore.Video.Media.EXTERNAL_CONTENT_URI, values)
            ?: return@withContext false
        runCatching {
            context.contentResolver.openOutputStream(destUri)?.use { out ->
                RandomAccessFile(vltFile, "r").use { raf ->
                    val hdr = VaultCrypto.readHeader(raf)
                    VaultCrypto.streamDecryptedRange(raf, hdr, 0L, (hdr.plainSize - 1L).coerceAtLeast(0L), out)
                }
            } ?: return@withContext false
            true
        }.getOrDefault(false)
    }

    suspend fun deleteItem(item: VaultItem): Boolean = withContext(Dispatchers.IO) {
        runCatching { File(item.filePath).delete() }
        if (item.thumbPath.isNotBlank()) runCatching { File(item.thumbPath).delete() }
        vaultDao.deleteById(item.id)
        true
    }

    private fun resolveDisplayName(contentResolver: ContentResolver, uri: Uri): String? {
        if (uri.scheme == "content") {
            runCatching {
                contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)
                    ?.use { if (it.moveToFirst()) return it.getString(0) }
            }
        }
        return uri.lastPathSegment?.substringAfterLast('/')
    }

    private fun resolveSize(contentResolver: ContentResolver, uri: Uri): Long {
        if (uri.scheme == "content") {
            runCatching {
                contentResolver.query(uri, arrayOf(OpenableColumns.SIZE), null, null, null)
                    ?.use { if (it.moveToFirst()) return it.getLong(0) }
            }
        }
        return 0L
    }
}
