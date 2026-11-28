package com.example

import com.example.engine.FileSignature
import com.example.model.SizeThresholdMode
import com.example.util.FormatUtils
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

class ExampleUnitTest {

    @Test
    fun `video signatures match mp4 mov 3gp mkv webm avi and flv magic bytes`() {
        val mp4Header = byteArrayOf(
            0x00, 0x00, 0x00, 0x18,
            'f'.code.toByte(), 't'.code.toByte(), 'y'.code.toByte(), 'p'.code.toByte(),
            'm'.code.toByte(), 'p'.code.toByte(), '4'.code.toByte(), '2'.code.toByte(),
        )
        assertTrue(FileSignature.MP4_MOV_3GP.matchesHeaderAt(mp4Header, 0, mp4Header.size))
        assertEquals("mp4", FileSignature.MP4_MOV_3GP.resolveExtensionFromHeader(mp4Header))

        val movHeader = mp4Header.copyOf().apply {
            this[8] = 'q'.code.toByte()
            this[9] = 't'.code.toByte()
        }
        assertEquals("mov", FileSignature.MP4_MOV_3GP.resolveExtensionFromHeader(movHeader))

        val mkvHeader = byteArrayOf(0x1A, 0x45, 0xDF.toByte(), 0xA3.toByte(), 0x9F.toByte(), 0x42, 0x86.toByte(), 0x81.toByte())
        assertTrue(FileSignature.MKV_WEBM.matchesHeaderAt(mkvHeader, 0, mkvHeader.size))
        assertEquals("mkv", FileSignature.MKV_WEBM.resolveExtensionFromHeader(mkvHeader))

        val webmHeader = mkvHeader + "webm".toByteArray(Charsets.US_ASCII)
        assertEquals("webm", FileSignature.MKV_WEBM.resolveExtensionFromHeader(webmHeader))

        val flvHeader = byteArrayOf(0x46, 0x4C, 0x56, 0x01, 0x05)
        assertTrue(FileSignature.FLV.matchesHeaderAt(flvHeader, 0, flvHeader.size))
    }

    @Test
    fun `avi riff parser calculates exact payload length and validates header`() {
        val aviHeader = byteArrayOf(
            'R'.code.toByte(), 'I'.code.toByte(), 'F'.code.toByte(), 'F'.code.toByte(),
            0x00, 0x00, 0x12, 0x00, // 0x00120000 + 8 = 1,179,656 bytes (> 1 MB)
            'A'.code.toByte(), 'V'.code.toByte(), 'I'.code.toByte(), ' '.code.toByte(),
        )
        assertTrue(FileSignature.AVI.matchesHeaderAt(aviHeader, 0, aviHeader.size))
        val total = FileSignature.AVI.parseAviRiffTotalSize(aviHeader)
        assertEquals(0x00120000L + 8L, total)
        assertTrue((total ?: 0L) > SizeThresholdMode.BINARY_MIB.minBytes)
    }

    @Test
    fun `supported video extensions and header validator work accurately`() {
        assertTrue(FileSignature.isSupportedVideoExtension("mp4"))
        assertTrue(FileSignature.isSupportedVideoExtension("MKV"))
        assertTrue(FileSignature.isSupportedVideoExtension("3gp"))
        assertTrue(FileSignature.isSupportedVideoExtension("avi"))
        assertTrue(FileSignature.isSupportedVideoExtension("mov"))
        assertTrue(FileSignature.isSupportedVideoExtension("webm"))
        assertTrue(FileSignature.isSupportedVideoExtension("flv"))
        assertFalse(FileSignature.isSupportedVideoExtension("jpg"))
        assertNull(FileSignature.fromExtension("jpg"))
        assertNotNull(FileSignature.fromExtension("mkv"))

        val tempDir = java.nio.file.Files.createTempDirectory("video_recovery_test").toFile()
        try {
            val validMp4 = File(tempDir, "clip.mp4")
            val bytes = ByteArray(128)
            bytes[3] = 0x18
            bytes[4] = 'f'.code.toByte()
            bytes[5] = 't'.code.toByte()
            bytes[6] = 'y'.code.toByte()
            bytes[7] = 'p'.code.toByte()
            validMp4.writeBytes(bytes)
            assertTrue(FileSignature.validateVideoHeader(validMp4, "mp4"))

            val corruptMp4 = File(tempDir, "broken.mp4")
            corruptMp4.writeBytes(ByteArray(128) { 0x00 })
            assertFalse(FileSignature.validateVideoHeader(corruptMp4, "mp4"))
        } finally {
            tempDir.deleteRecursively()
        }
    }

    @Test
    fun `strict 1MB threshold and formatters return expected values`() {
        assertEquals(1024L * 1024L, SizeThresholdMode.BINARY_MIB.minBytes)
        assertEquals(1_000_000L, SizeThresholdMode.DECIMAL_MB.minBytes)
        assertEquals("1.00 MB", FormatUtils.formatMegabytes(1024L * 1024L))
        assertEquals("02:05", FormatUtils.formatDuration(125_000L))
        assertEquals("1:01:05", FormatUtils.formatDuration(3_665_000L))
        assertEquals("--:--", FormatUtils.formatDuration(0L))
    }
}
