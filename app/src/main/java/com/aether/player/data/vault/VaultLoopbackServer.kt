package com.aether.player.data.vault

import java.io.BufferedReader
import java.io.File
import java.io.InputStreamReader
import java.io.OutputStream
import java.io.RandomAccessFile
import java.net.InetAddress
import java.net.ServerSocket
import java.net.Socket
import java.security.SecureRandom
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicBoolean

/**
 * Lightweight local loopback HTTP range server bound strictly to `127.0.0.1`
 * with a random per-session 256-bit bearer token.
 *
 * Allows `libmpv` to play and seek encrypted `.vlt` Vault files with **zero
 * plaintext ever written to disk**.
 */
object VaultLoopbackServer {

    private data class RegisteredStream(
        val file: File,
        val mimeType: String,
        val token: String,
    )

    private val running = AtomicBoolean(false)
    private var serverSocket: ServerSocket? = null
    private var port: Int = 0
    private val executor = Executors.newCachedThreadPool()
    private val streams = ConcurrentHashMap<String, RegisteredStream>()
    private val random = SecureRandom()

    @Synchronized
    fun ensureStarted(): Int {
        if (running.get() && serverSocket?.isClosed == false) return port
        val socket = ServerSocket(0, 16, InetAddress.getByName("127.0.0.1"))
        serverSocket = socket
        port = socket.localPort
        running.set(true)
        executor.execute { acceptLoop(socket) }
        return port
    }

    /**
     * Registers an encrypted `.vlt` file and returns a local loopback URL protected
     * by a unique random 256-bit session token.
     */
    fun registerEncryptedFile(vltFile: File, mimeType: String = "video/mp4"): String {
        val activePort = ensureStarted()
        val id = randomHex(16)
        val token = randomHex(32)
        streams[id] = RegisteredStream(vltFile, mimeType, token)
        return "http://127.0.0.1:$activePort/vault/$id?token=$token"
    }

    fun clearAll() {
        streams.clear()
    }

    private fun acceptLoop(socket: ServerSocket) {
        while (running.get() && !socket.isClosed) {
            val client = runCatching { socket.accept() }.getOrNull() ?: break
            executor.execute { handleClient(client) }
        }
    }

    private fun handleClient(socket: Socket) {
        socket.use { sock ->
            sock.soTimeout = 15_000
            val reader = BufferedReader(InputStreamReader(sock.getInputStream(), Charsets.ISO_8859_1))
            val requestLine = reader.readLine() ?: return
            val parts = requestLine.split(' ')
            if (parts.size < 2) return
            val method = parts[0]
            val target = parts[1]

            val headers = HashMap<String, String>()
            while (true) {
                val line = reader.readLine() ?: break
                if (line.isEmpty()) break
                val colon = line.indexOf(':')
                if (colon > 0) {
                    headers[line.substring(0, colon).trim().lowercase()] = line.substring(colon + 1).trim()
                }
            }

            val out = sock.getOutputStream()
            val path = target.substringBefore('?')
            val query = target.substringAfter('?', "")
            val id = path.removePrefix("/vault/").trim('/')
            val queryToken = query.split('&')
                .firstOrNull { it.startsWith("token=") }
                ?.removePrefix("token=")
            val bearerToken = headers["authorization"]
                ?.takeIf { it.startsWith("Bearer ", ignoreCase = true) }
                ?.substring(7)
                ?.trim()

            val entry = streams[id]
            val provided = queryToken ?: bearerToken
            if (entry == null || provided == null || !constantTimeEquals(entry.token, provided)) {
                writeSimpleResponse(out, "403 Forbidden")
                return
            }

            runCatching {
                RandomAccessFile(entry.file, "r").use { raf ->
                    val hdr = VaultCrypto.readHeader(raf)
                    val total = hdr.plainSize
                    val rangeHeader = headers["range"]
                    val (start, end, isPartial) = parseRange(rangeHeader, total)

                    if (start >= total || end < start) {
                        out.write("HTTP/1.1 416 Range Not Satisfiable\r\nContent-Range: bytes */$total\r\nConnection: close\r\n\r\n".toByteArray())
                        out.flush()
                        return
                    }

                    val contentLength = (end - start) + 1L
                    val responseHeader = buildString {
                        append(if (isPartial) "HTTP/1.1 206 Partial Content\r\n" else "HTTP/1.1 200 OK\r\n")
                        append("Content-Type: ${entry.mimeType}\r\n")
                        append("Accept-Ranges: bytes\r\n")
                        append("Content-Length: $contentLength\r\n")
                        if (isPartial) append("Content-Range: bytes $start-$end/$total\r\n")
                        append("Cache-Control: no-store\r\n")
                        append("Connection: close\r\n\r\n")
                    }
                    out.write(responseHeader.toByteArray(Charsets.ISO_8859_1))
                    out.flush()

                    if (method != "HEAD") {
                        VaultCrypto.streamDecryptedRange(raf, hdr, start, end, out)
                    }
                }
            }.onFailure {
                runCatching { writeSimpleResponse(out, "500 Internal Server Error") }
            }
        }
    }

    private fun parseRange(header: String?, total: Long): Triple<Long, Long, Boolean> {
        if (header.isNullOrBlank() || !header.startsWith("bytes=")) {
            return Triple(0L, (total - 1L).coerceAtLeast(0L), false)
        }
        val spec = header.removePrefix("bytes=").substringBefore(',').trim()
        val parts = spec.split('-', limit = 2)
        val start = parts[0].toLongOrNull() ?: 0L
        val end = parts.getOrNull(1)?.toLongOrNull()?.coerceAtMost(total - 1L) ?: (total - 1L)
        return Triple(start.coerceAtLeast(0L), end.coerceAtLeast(0L), true)
    }

    private fun writeSimpleResponse(out: OutputStream, status: String) {
        out.write("HTTP/1.1 $status\r\nContent-Length: 0\r\nConnection: close\r\n\r\n".toByteArray(Charsets.ISO_8859_1))
        out.flush()
    }

    private fun constantTimeEquals(a: String, b: String): Boolean {
        if (a.length != b.length) return false
        var diff = 0
        for (i in a.indices) diff = diff or (a[i].code xor b[i].code)
        return diff == 0
    }

    private fun randomHex(bytes: Int): String {
        val buf = ByteArray(bytes).also { random.nextBytes(it) }
        val sb = StringBuilder(bytes * 2)
        for (b in buf) sb.append(String.format("%02x", b))
        return sb.toString()
    }
}
