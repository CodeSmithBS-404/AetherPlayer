package com.aether.player.data.vault

import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import java.io.ByteArrayOutputStream
import java.io.InputStream
import java.io.OutputStream
import java.io.RandomAccessFile
import java.security.KeyStore
import java.security.SecureRandom
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.IvParameterSpec
import javax.crypto.spec.SecretKeySpec

/**
 * Hardware-backed envelope encryption for AetherPlayer Private Vault:
 * - Master KEK lives inside `AndroidKeyStore` (`AES-256-GCM`).
 * - Each `.vlt` file gets its own random 256-bit DEK wrapped by the master KEK.
 * - Payload uses seekable **AES-256-CTR** so HTTP `Range` requests decrypt any
 *   arbitrary byte offset directly into memory with zero plaintext touching disk.
 *
 * Binary header format (89 bytes):
 * `[4B "AVLT"][1B version=1][12B gcmIV][48B wrappedDEK+16B tag][16B ctrBaseIV][8B plainSize]`
 */
object VaultCrypto {

    private const val KEYSTORE_PROVIDER = "AndroidKeyStore"
    private const val MASTER_KEY_ALIAS = "aether_vault_master_kek_v1"
    private val MAGIC = byteArrayOf('A'.code.toByte(), 'V'.code.toByte(), 'L'.code.toByte(), 'T'.code.toByte())
    private const val FORMAT_VERSION: Byte = 1
    private const val GCM_IV_LEN = 12
    private const val WRAPPED_DEK_LEN = 48 // 32B key + 16B GCM auth tag
    private const val CTR_IV_LEN = 16
    const val HEADER_SIZE = 4 + 1 + GCM_IV_LEN + WRAPPED_DEK_LEN + CTR_IV_LEN + 8 // 89 bytes

    private val secureRandom = SecureRandom()

    data class VaultHeader(
        val dek: SecretKey,
        val baseIv: ByteArray,
        val plainSize: Long,
    )

    private fun getOrCreateMasterKey(): SecretKey {
        val ks = KeyStore.getInstance(KEYSTORE_PROVIDER).apply { load(null) }
        val existing = ks.getKey(MASTER_KEY_ALIAS, null) as? SecretKey
        if (existing != null) return existing

        val generator = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, KEYSTORE_PROVIDER)
        val spec = KeyGenParameterSpec.Builder(
            MASTER_KEY_ALIAS,
            KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT,
        )
            .setKeySize(256)
            .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
            .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
            .build()
        generator.init(spec)
        return generator.generateKey()
    }

    fun encryptBytes(plain: ByteArray): ByteArray {
        val master = getOrCreateMasterKey()
        val iv = ByteArray(GCM_IV_LEN).also { secureRandom.nextBytes(it) }
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.ENCRYPT_MODE, master, GCMParameterSpec(128, iv))
        val ct = cipher.doFinal(plain)
        return ByteArrayOutputStream(iv.size + ct.size).apply {
            write(iv)
            write(ct)
        }.toByteArray()
    }

    fun decryptBytes(blob: ByteArray): ByteArray {
        require(blob.size > GCM_IV_LEN) { "Invalid encrypted blob" }
        val master = getOrCreateMasterKey()
        val iv = blob.copyOfRange(0, GCM_IV_LEN)
        val ct = blob.copyOfRange(GCM_IV_LEN, blob.size)
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.DECRYPT_MODE, master, GCMParameterSpec(128, iv))
        return cipher.doFinal(ct)
    }

    fun encryptString(text: String): String =
        android.util.Base64.encodeToString(encryptBytes(text.toByteArray(Charsets.UTF_8)), android.util.Base64.NO_WRAP)

    fun decryptString(encoded: String): String =
        String(decryptBytes(android.util.Base64.decode(encoded, android.util.Base64.NO_WRAP)), Charsets.UTF_8)

    fun encryptStreamToFile(input: InputStream, output: OutputStream, knownSize: Long): Long {
        val master = getOrCreateMasterKey()
        val dekBytes = ByteArray(32).also { secureRandom.nextBytes(it) }
        val dek = SecretKeySpec(dekBytes, "AES")

        val gcmIv = ByteArray(GCM_IV_LEN).also { secureRandom.nextBytes(it) }
        val wrapCipher = Cipher.getInstance("AES/GCM/NoPadding")
        wrapCipher.init(Cipher.ENCRYPT_MODE, master, GCMParameterSpec(128, gcmIv))
        val wrappedDek = wrapCipher.doFinal(dekBytes) // 48 bytes

        val ctrBaseIv = ByteArray(CTR_IV_LEN).also { secureRandom.nextBytes(it) }

        // Write header
        output.write(MAGIC)
        output.write(byteArrayOf(FORMAT_VERSION))
        output.write(gcmIv)
        output.write(wrappedDek)
        output.write(ctrBaseIv)
        output.write(longToBytes(knownSize.coerceAtLeast(0L)))

        val cipher = Cipher.getInstance("AES/CTR/NoPadding")
        cipher.init(Cipher.ENCRYPT_MODE, dek, IvParameterSpec(ctrBaseIv))
        val inBuf = ByteArray(64 * 1024)
        var total = 0L
        while (true) {
            val read = input.read(inBuf)
            if (read <= 0) break
            val encrypted = cipher.update(inBuf, 0, read)
            if (encrypted != null && encrypted.isNotEmpty()) output.write(encrypted)
            total += read.toLong()
        }
        val finalBlock = cipher.doFinal()
        if (finalBlock != null && finalBlock.isNotEmpty()) output.write(finalBlock)
        output.flush()
        dekBytes.fill(0)
        return total
    }

    fun readHeader(raf: RandomAccessFile): VaultHeader {
        val hdr = ByteArray(HEADER_SIZE)
        raf.seek(0)
        raf.readFully(hdr)
        for (i in 0..3) {
            require(hdr[i] == MAGIC[i]) { "Corrupted vault file header" }
        }
        require(hdr[4] == FORMAT_VERSION) { "Unsupported vault file version" }
        var off = 5
        val gcmIv = hdr.copyOfRange(off, off + GCM_IV_LEN); off += GCM_IV_LEN
        val wrappedDek = hdr.copyOfRange(off, off + WRAPPED_DEK_LEN); off += WRAPPED_DEK_LEN
        val baseIv = hdr.copyOfRange(off, off + CTR_IV_LEN); off += CTR_IV_LEN
        val sizeBytes = hdr.copyOfRange(off, off + 8)
        val plainSize = bytesToLong(sizeBytes)

        val master = getOrCreateMasterKey()
        val unwrapCipher = Cipher.getInstance("AES/GCM/NoPadding")
        unwrapCipher.init(Cipher.DECRYPT_MODE, master, GCMParameterSpec(128, gcmIv))
        val dekBytes = unwrapCipher.doFinal(wrappedDek)
        val dek = SecretKeySpec(dekBytes, "AES")
        val actualSize = if (plainSize > 0L) plainSize else (raf.length() - HEADER_SIZE).coerceAtLeast(0L)
        return VaultHeader(dek = dek, baseIv = baseIv, plainSize = actualSize)
    }

    /**
     * Streams decrypted plaintext bytes for `[startOffset, endInclusive]` directly from
     * an AES-256-CTR encrypted file using exact 128-bit counter arithmetic.
     */
    fun streamDecryptedRange(
        raf: RandomAccessFile,
        header: VaultHeader,
        startOffset: Long,
        endInclusive: Long,
        out: OutputStream,
    ) {
        streamDecryptedRangeWithKey(
            raf = raf,
            dataOffset = HEADER_SIZE.toLong(),
            dek = header.dek,
            baseIv = header.baseIv,
            startOffset = startOffset,
            endInclusive = endInclusive,
            out = out,
        )
    }

    /**
     * Pure JVM-testable AES-256-CTR random-access range decryptor.
     */
    fun streamDecryptedRangeWithKey(
        raf: RandomAccessFile,
        dataOffset: Long,
        dek: SecretKey,
        baseIv: ByteArray,
        startOffset: Long,
        endInclusive: Long,
        out: OutputStream,
    ) {
        if (endInclusive < startOffset) return
        val blockIndex = startOffset / 16L
        val intraBlockOffset = (startOffset % 16L).toInt()
        val counterIv = addCounterBigEndian(baseIv, blockIndex)

        val cipher = Cipher.getInstance("AES/CTR/NoPadding")
        cipher.init(Cipher.DECRYPT_MODE, dek, IvParameterSpec(counterIv))

        raf.seek(dataOffset + blockIndex * 16L)
        var remaining = (endInclusive - startOffset) + 1L
        var skipBytes = intraBlockOffset
        val readBuf = ByteArray(64 * 1024)

        while (remaining > 0L) {
            val want = minOf(readBuf.size.toLong(), remaining + skipBytes).toInt()
            val read = raf.read(readBuf, 0, want)
            if (read <= 0) break
            val decrypted = cipher.update(readBuf, 0, read) ?: continue
            val startIdx = minOf(skipBytes, decrypted.size)
            skipBytes = (skipBytes - startIdx).coerceAtLeast(0)
            val usable = minOf((decrypted.size - startIdx).toLong(), remaining).toInt()
            if (usable > 0) {
                out.write(decrypted, startIdx, usable)
                remaining -= usable.toLong()
            }
        }
        out.flush()
    }

    /**
     * Big-endian 128-bit unsigned addition (`baseIv + blockDelta`) matching standard AES-CTR.
     */
    fun addCounterBigEndian(baseIv: ByteArray, blockDelta: Long): ByteArray {
        val result = baseIv.copyOf(CTR_IV_LEN)
        var carry = blockDelta
        var i = CTR_IV_LEN - 1
        while (i >= 0 && carry > 0L) {
            val sum = (result[i].toLong() and 0xFFL) + (carry and 0xFFL)
            result[i] = (sum and 0xFFL).toByte()
            carry = (carry ushr 8) + (sum ushr 8)
            i--
        }
        return result
    }

    private fun longToBytes(v: Long): ByteArray = ByteArray(8) { idx -> ((v ushr ((7 - idx) * 8)) and 0xFFL).toByte() }

    private fun bytesToLong(b: ByteArray): Long {
        var r = 0L
        for (i in 0..7) r = (r shl 8) or (b[i].toLong() and 0xFFL)
        return r
    }
}
