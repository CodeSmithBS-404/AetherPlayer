package com.aether.player.data.network

import android.net.Uri
import android.util.Base64
import com.aether.player.core.model.NetworkEntry
import com.aether.player.core.model.NetworkProtocol
import com.aether.player.core.model.NetworkServer
import com.hierynomus.msdtyp.AccessMask
import com.hierynomus.msfscc.FileAttributes
import com.hierynomus.mssmb2.SMB2CreateDisposition
import com.hierynomus.mssmb2.SMB2ShareAccess
import com.hierynomus.smbj.SMBClient
import com.hierynomus.smbj.auth.AuthenticationContext
import com.hierynomus.smbj.share.DiskShare
import dev.jdtech.mpv.MpvStream
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.w3c.dom.Element
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import java.util.EnumSet
import java.util.concurrent.ConcurrentHashMap
import javax.xml.parsers.DocumentBuilderFactory

/**
 * Unified SMB2/3 + WebDAV directory browser and SMB random-access stream provider
 * for `MpvPlayerEngine.registerStreamProtocol("smb", ...)`.
 */
object NetworkMediaClient {

    private val credentialsByHost = ConcurrentHashMap<String, Pair<String, String>>()

    private val videoExtensions = setOf(
        "mkv", "mp4", "webm", "mov", "ts", "m2ts", "avi", "flv", "wmv", "m4v", "mpg", "mpeg", "3gp", "ogv",
    )

    fun cacheCredentials(server: NetworkServer) {
        if (server.username.isNotBlank() || server.password.isNotBlank()) {
            credentialsByHost[server.host.lowercase()] = server.username to server.password
        }
    }

    fun buildRootUri(server: NetworkServer): String {
        val cleanPath = server.shareOrPath.trim('/')
        return when (server.protocol) {
            NetworkProtocol.SMB -> {
                val base = "smb://${server.host}:${server.port}"
                if (cleanPath.isNotEmpty()) "$base/$cleanPath" else base
            }
            NetworkProtocol.WEBDAV -> {
                val scheme = if (server.port == 443) "https" else "http"
                val base = "$scheme://${server.host}:${server.port}"
                if (cleanPath.isNotEmpty()) "$base/$cleanPath/" else "$base/"
            }
            NetworkProtocol.FTP -> {
                val auth = if (server.username.isNotBlank()) {
                    "${Uri.encode(server.username)}:${Uri.encode(server.password)}@"
                } else {
                    ""
                }
                val base = "ftp://$auth${server.host}:${server.port}"
                if (cleanPath.isNotEmpty()) "$base/$cleanPath" else base
            }
            NetworkProtocol.HTTP -> {
                val scheme = if (server.port == 80) "http" else "https"
                val base = "$scheme://${server.host}:${server.port}"
                if (cleanPath.isNotEmpty()) "$base/$cleanPath" else base
            }
        }
    }

    suspend fun listDirectory(server: NetworkServer, currentUri: String): List<NetworkEntry> =
        withContext(Dispatchers.IO) {
            cacheCredentials(server)
            when (server.protocol) {
                NetworkProtocol.SMB -> listSmbDirectory(server, currentUri)
                NetworkProtocol.WEBDAV -> listWebDavDirectory(server, currentUri)
                NetworkProtocol.FTP, NetworkProtocol.HTTP -> listOf(
                    NetworkEntry(
                        name = currentUri.substringAfterLast('/').ifBlank { server.name },
                        uri = currentUri,
                        isDirectory = false,
                    ),
                )
            }
        }

    private fun listSmbDirectory(server: NetworkServer, currentUri: String): List<NetworkEntry> {
        val parsed = Uri.parse(currentUri)
        val segments = parsed.pathSegments.filter { it.isNotBlank() }
        if (segments.isEmpty()) {
            throw IOException("Specify an SMB share name in the server settings (e.g., Media or Videos).")
        }
        val shareName = segments.first()
        val innerPath = segments.drop(1).joinToString("\\")
        val client = SMBClient()
        try {
            val connection = client.connect(server.host, server.port.takeIf { it > 0 } ?: 445)
            connection.use { conn ->
                val auth = if (server.username.isBlank()) {
                    AuthenticationContext.guest()
                } else {
                    AuthenticationContext(server.username, server.password.toCharArray(), "")
                }
                val session = conn.authenticate(auth)
                session.use { sess ->
                    val share = sess.connectShare(shareName) as DiskShare
                    share.use { disk ->
                        return disk.list(innerPath)
                            .filter { info -> info.fileName != "." && info.fileName != ".." }
                            .mapNotNull { info ->
                                val isDir = (info.fileAttributes and FileAttributes.FILE_ATTRIBUTE_DIRECTORY.value) != 0L
                                val ext = info.fileName.substringAfterLast('.', "").lowercase()
                                if (!isDir && ext !in videoExtensions) return@mapNotNull null
                                val rel = if (innerPath.isEmpty()) {
                                    info.fileName
                                } else {
                                    "${innerPath.replace('\\', '/')}/${info.fileName}"
                                }
                                NetworkEntry(
                                    name = info.fileName,
                                    uri = "smb://${server.host}:${server.port}/$shareName/$rel",
                                    isDirectory = isDir,
                                    sizeBytes = if (isDir) 0L else info.endOfFile,
                                )
                            }
                            .sortedWith(compareByDescending<NetworkEntry> { it.isDirectory }.thenBy { it.name.lowercase() })
                    }
                }
            }
        } finally {
            runCatching { client.close() }
        }
    }

    private fun listWebDavDirectory(server: NetworkServer, currentUri: String): List<NetworkEntry> {
        val urlString = if (currentUri.endsWith("/")) currentUri else "$currentUri/"
        val conn = (URL(urlString).openConnection() as HttpURLConnection).apply {
            requestMethod = "PROPFIND"
            connectTimeout = 8000
            readTimeout = 10000
            setRequestProperty("Depth", "1")
            if (server.username.isNotBlank()) {
                val creds = Base64.encodeToString(
                    "${server.username}:${server.password}".toByteArray(Charsets.UTF_8),
                    Base64.NO_WRAP,
                )
                setRequestProperty("Authorization", "Basic $creds")
            }
        }
        try {
            val code = conn.responseCode
            if (code !in 200..299) {
                throw IOException("WebDAV returned HTTP $code")
            }
            val doc = DocumentBuilderFactory.newInstance().apply { isNamespaceAware = true }
                .newDocumentBuilder()
                .parse(conn.inputStream)
            val responses = doc.getElementsByTagNameNS("*", "response")
            val entries = ArrayList<NetworkEntry>()
            val baseUri = URL(urlString)
            val basePath = baseUri.path.trimEnd('/')

            for (i in 0 until responses.length) {
                val elem = responses.item(i) as? Element ?: continue
                val href = elem.getElementsByTagNameNS("*", "href").item(0)?.textContent?.trim() ?: continue
                val resolved = URL(baseUri, href)
                val normPath = resolved.path.trimEnd('/')
                if (normPath == basePath) continue
                val isDir = elem.getElementsByTagNameNS("*", "collection").length > 0 || href.endsWith("/")
                val decodedName = Uri.decode(normPath.substringAfterLast('/'))
                if (decodedName.isBlank()) continue
                val ext = decodedName.substringAfterLast('.', "").lowercase()
                if (!isDir && ext !in videoExtensions) continue
                val sizeText = elem.getElementsByTagNameNS("*", "getcontentlength").item(0)?.textContent
                entries.add(
                    NetworkEntry(
                        name = decodedName,
                        uri = resolved.toString(),
                        isDirectory = isDir,
                        sizeBytes = sizeText?.toLongOrNull() ?: 0L,
                    ),
                )
            }
            return entries.sortedWith(compareByDescending<NetworkEntry> { it.isDirectory }.thenBy { it.name.lowercase() })
        } finally {
            conn.disconnect()
        }
    }

    /**
     * Random-access `smb://` stream for `MPVLib.registerStreamProtocol("smb", ...)`.
     */
    fun openSmbStream(rawUri: String): MpvStream {
        val parsed = Uri.parse(rawUri)
        val host = parsed.host ?: throw IOException("Missing SMB host in $rawUri")
        val port = parsed.port.takeIf { it > 0 } ?: 445
        val segments = parsed.pathSegments.filter { it.isNotBlank() }
        if (segments.size < 2) throw IOException("Invalid SMB path: $rawUri")
        val shareName = segments.first()
        val filePath = segments.drop(1).joinToString("\\")

        val userPass = parsed.userInfo?.split(":", limit = 2)?.let { parts ->
            Uri.decode(parts[0]) to Uri.decode(parts.getOrElse(1) { "" })
        } ?: credentialsByHost[host.lowercase()] ?: ("" to "")

        val client = SMBClient()
        val connection = client.connect(host, port)
        val auth = if (userPass.first.isBlank()) {
            AuthenticationContext.guest()
        } else {
            AuthenticationContext(userPass.first, userPass.second.toCharArray(), "")
        }
        val session = connection.authenticate(auth)
        val share = session.connectShare(shareName) as DiskShare
        val smbFile = share.openFile(
            filePath,
            EnumSet.of(AccessMask.GENERIC_READ),
            null,
            SMB2ShareAccess.ALL,
            SMB2CreateDisposition.FILE_OPEN,
            null,
        )
        val fileSize = runCatching { smbFile.fileInformation.standardInformation.endOfFile }.getOrDefault(-1L)

        return object : MpvStream {
            @Volatile
            private var position: Long = 0L

            @Volatile
            private var cancelled = false

            override fun read(buffer: ByteArray, offset: Int, length: Int): Int {
                if (cancelled) throw IOException("SMB stream cancelled")
                if (fileSize >= 0L && position >= fileSize) return -1
                val read = smbFile.read(buffer, position, offset, length)
                if (read <= 0) return -1
                position += read.toLong()
                return read
            }

            override fun seek(position: Long): Long {
                if (cancelled) throw IOException("SMB stream cancelled")
                this.position = position.coerceAtLeast(0L)
                return this.position
            }

            override fun size(): Long = fileSize

            override fun cancel() {
                cancelled = true
            }

            override fun close() {
                runCatching { smbFile.close() }
                runCatching { share.close() }
                runCatching { session.close() }
                runCatching { connection.close() }
                runCatching { client.close() }
            }
        }
    }
}
