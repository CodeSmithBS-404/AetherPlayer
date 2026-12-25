package com.aether.player

import com.aether.player.core.util.LrcParser
import com.aether.player.core.util.TitleCleaner
import com.aether.player.data.vault.VaultCrypto
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.RandomAccessFile
import javax.crypto.Cipher
import javax.crypto.spec.IvParameterSpec
import javax.crypto.spec.SecretKeySpec

class V2FeaturesTest {

    @Test
    fun titleCleaner_formatsReleaseFilenamesCleanly() {
        assertEquals(
            "Heart of the Beast (2026)",
            TitleCleaner.cleanTitle("Heart.Of.The.Beast.2026.1080p.WEBRip.x265.AAC-RARBG.mkv"),
        )
        assertEquals(
            "Dune Part Two (2024)",
            TitleCleaner.cleanTitle("Dune.Part.Two.2024.2160p.UHD.BluRay.HDR10.TrueHD.Atmos.7.1.HEVC.mkv"),
        )
        assertEquals(
            "Oppenheimer",
            TitleCleaner.cleanTitle("[Group] Oppenheimer 1080p 10bit x265 FLAC.mkv"),
        )
        assertEquals(
            "Inception (2010)",
            TitleCleaner.cleanTitle("Inception (2010) (2010).mkv"),
        )
        assertEquals(
            "The Martian (2015)",
            TitleCleaner.cleanTitle("The.Martian.2015.(2015).1080p.BluRay.mkv"),
        )
        assertEquals(
            "Interstellar (2014)",
            TitleCleaner.cleanTitle("Interstellar (2014)"),
        )
    }

    @Test
    fun lrcParser_parsesTimestampsAndFindsActiveLine() {
        val sample = """
            [ti:Test Song]
            [00:05.50]First line
            [00:12.00][01:05.25]Chorus line
            [00:20.123]Bridge line
        """.trimIndent()
        val lines = LrcParser.parse(sample)
        assertEquals(4, lines.size)
        assertEquals(5500L, lines[0].timestampMs)
        assertEquals("First line", lines[0].text)
        assertEquals(12000L, lines[1].timestampMs)
        assertEquals(20123L, lines[2].timestampMs)
        assertEquals(65250L, lines[3].timestampMs)

        assertEquals(-1, LrcParser.activeLineIndex(lines, 1000L))
        assertEquals(0, LrcParser.activeLineIndex(lines, 6000L))
        assertEquals(1, LrcParser.activeLineIndex(lines, 15000L))
        assertEquals(3, LrcParser.activeLineIndex(lines, 90000L))
    }

    @Test
    fun vaultCrypto_addCounterBigEndianHandlesCarryAcrossBytes() {
        val base = ByteArray(16) { 0 }
        base[15] = 0xFE.toByte()
        val plus3 = VaultCrypto.addCounterBigEndian(base, 3L)
        assertEquals(1, plus3[14].toInt() and 0xFF)
        assertEquals(1, plus3[15].toInt() and 0xFF)

        val base2 = ByteArray(16) { 0 }
        base2[14] = 0xFF.toByte()
        base2[15] = 0xFF.toByte()
        val plus1 = VaultCrypto.addCounterBigEndian(base2, 1L)
        assertEquals(1, plus1[13].toInt() and 0xFF)
        assertEquals(0, plus1[14].toInt() and 0xFF)
        assertEquals(0, plus1[15].toInt() and 0xFF)
    }

    @Test
    fun vaultCrypto_ctrRandomAccessRangeDecryptionMatchesPlaintext() {
        val plaintext = ByteArray(100_000) { i -> ((i * 37 + 13) and 0xFF).toByte() }
        val dekBytes = ByteArray(32) { i -> (i + 1).toByte() }
        val dek = SecretKeySpec(dekBytes, "AES")
        val baseIv = ByteArray(16) { i -> (0xA0 + i).toByte() }
        baseIv[15] = 0xFC.toByte() // Force counter carry mid-stream!

        val cipher = Cipher.getInstance("AES/CTR/NoPadding")
        cipher.init(Cipher.ENCRYPT_MODE, dek, IvParameterSpec(baseIv))
        val ciphertext = cipher.doFinal(plaintext)

        val tempFile = File.createTempFile("vault_ctr_test", ".vlt")
        try {
            val headerPad = ByteArray(VaultCrypto.HEADER_SIZE) { 0x55 }
            tempFile.writeBytes(headerPad + ciphertext)

            RandomAccessFile(tempFile, "r").use { raf ->
                val ranges = listOf(
                    0L to 15L,
                    0L to 100L,
                    17L to 531L,         // unaligned start & end across multiple blocks
                    63L to 65_550L,      // spans buffer boundary and counter carry
                    99_990L to 99_999L,  // tail bytes
                )
                for ((start, end) in ranges) {
                    val out = ByteArrayOutputStream()
                    VaultCrypto.streamDecryptedRangeWithKey(
                        raf = raf,
                        dataOffset = VaultCrypto.HEADER_SIZE.toLong(),
                        dek = dek,
                        baseIv = baseIv,
                        startOffset = start,
                        endInclusive = end,
                        out = out,
                    )
                    val expected = plaintext.copyOfRange(start.toInt(), end.toInt() + 1)
                    assertTrue("Range $start..$end length mismatch", expected.size == out.size())
                    assertArrayEquals("Range $start..$end content mismatch", expected, out.toByteArray())
                }
            }
        } finally {
            tempFile.delete()
        }
    }
}
