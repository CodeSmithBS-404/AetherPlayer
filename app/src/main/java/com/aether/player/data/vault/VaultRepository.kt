package com.aether.player.data.vault

import android.content.ContentResolver
import android.content.Context
import android.net.Uri
import android.provider.OpenableColumns
import com.aether.player.core.model.VaultItem
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileOutputStream

/**
 * Isolated private vault directory inside app-internal storage with `.nomedia`
 * marker so MediaStore, Gallery, and other apps never index vaulted videos.
 */
class VaultRepository(private val context: Context) {

    private val vaultDir: File
        get() = File(context.filesDir, "vault").also { dir ->
            if (!dir.exists()) dir.mkdirs()
            val nomedia = File(dir, ".nomedia")
            if (!nomedia.exists()) runCatching { nomedia.createNewFile() }
        }

    suspend fun listItems(): List<VaultItem> = withContext(Dispatchers.IO) {
        vaultDir.listFiles()
            .orEmpty()
            .filter { it.isFile && it.name != ".nomedia" }
            .map { file ->
                VaultItem(
                    fileName = file.name,
                    filePath = file.absolutePath,
                    sizeBytes = file.length(),
                    modifiedMs = file.lastModified(),
                )
            }
            .sortedByDescending { it.modifiedMs }
    }

    suspend fun importFromUri(contentResolver: ContentResolver, uri: Uri): VaultItem? =
        withContext(Dispatchers.IO) {
            val rawName = resolveDisplayName(contentResolver, uri) ?: "vault_${System.currentTimeMillis()}.mp4"
            val safeName = sanitizeFileName(rawName)
            var dest = File(vaultDir, safeName)
            if (dest.exists()) {
                val base = safeName.substringBeforeLast('.')
                val ext = safeName.substringAfterLast('.', "mp4")
                dest = File(vaultDir, "${base}_${System.currentTimeMillis()}.$ext")
            }
            contentResolver.openInputStream(uri)?.use { input ->
                FileOutputStream(dest).use { output ->
                    input.copyTo(output, bufferSize = 64 * 1024)
                }
            } ?: return@withContext null

            VaultItem(
                fileName = dest.name,
                filePath = dest.absolutePath,
                sizeBytes = dest.length(),
                modifiedMs = dest.lastModified(),
            )
        }

    suspend fun deleteItem(item: VaultItem): Boolean = withContext(Dispatchers.IO) {
        val file = File(item.filePath)
        file.exists() && file.canonicalPath.startsWith(vaultDir.canonicalPath) && file.delete()
    }

    private fun resolveDisplayName(contentResolver: ContentResolver, uri: Uri): String? {
        if (uri.scheme == "content") {
            runCatching {
                contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)
                    ?.use { cursor ->
                        if (cursor.moveToFirst()) return cursor.getString(0)
                    }
            }
        }
        return uri.lastPathSegment?.substringAfterLast('/')
    }

    private fun sanitizeFileName(name: String): String =
        name.replace(Regex("""[\\/:*?"<>|]"""), "_").take(180).ifBlank { "video.mp4" }
}
