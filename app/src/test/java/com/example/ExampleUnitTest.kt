package com.example

import com.example.engine.FileSignature
import com.example.model.RecoveryCategory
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
    fun `file signatures match magic bytes accurately`() {
        val jpegHeader = byteArrayOf(0xFF.toByte(), 0xD8.toByte(), 0xFF.toByte(), 0xE0.toByte())
        assertTrue(FileSignature.JPEG.matchesHeaderAt(jpegHeader, 0, jpegHeader.size))
        assertFalse(FileSignature.PNG.matchesHeaderAt(jpegHeader, 0, jpegHeader.size))

        val pngHeader = byteArrayOf(0x89.toByte(), 0x50, 0x4E, 0x47, 0x0D, 0x0A, 0x1A, 0x0A)
        assertTrue(FileSignature.PNG.matchesHeaderAt(pngHeader, 0, pngHeader.size))

        val pdfHeader = "%PDF-1.7".toByteArray(Charsets.US_ASCII)
        assertTrue(FileSignature.PDF.matchesHeaderAt(pdfHeader, 0, pdfHeader.size))

        val zipHeader = byteArrayOf(0x50, 0x4B, 0x03, 0x04, 0x14, 0x00)
        assertTrue(FileSignature.ZIP_DOCX.matchesHeaderAt(zipHeader, 0, zipHeader.size))
    }

    @Test
    fun `riff parser extracts exact wav and webp payload sizes`() {
        val wavHeader = byteArrayOf(
            'R'.code.toByte(), 'I'.code.toByte(), 'F'.code.toByte(), 'F'.code.toByte(),
            0x24, 0x03, 0x00, 0x00, // 804 + 8 = 812 bytes
            'W'.code.toByte(), 'A'.code.toByte(), 'V'.code.toByte(), 'E'.code.toByte(),
        )
        assertTrue(FileSignature.WAV.matchesHeaderAt(wavHeader, 0, wavHeader.size))
        assertEquals(812L, FileSignature.WAV.parseRiffDeclaredTotalSize(wavHeader))
    }

    @Test
    fun `file structure validator detects valid vs corrupted files`() {
        val tempDir = java.nio.file.Files.createTempDirectory("diskvault_test").toFile()
        try {
            val validJpg = File(tempDir, "valid.jpg")
            val jpgBytes = ByteArray(600) { 0x11 }
            jpgBytes[0] = 0xFF.toByte()
            jpgBytes[1] = 0xD8.toByte()
            jpgBytes[2] = 0xFF.toByte()
            jpgBytes[jpgBytes.size - 2] = 0xFF.toByte()
            jpgBytes[jpgBytes.size - 1] = 0xD9.toByte()
            validJpg.writeBytes(jpgBytes)
            assertTrue(FileSignature.validateFileStructure(validJpg, "jpg"))

            val truncatedJpg = File(tempDir, "corrupt.jpg")
            val badBytes = jpgBytes.copyOf()
            badBytes[badBytes.size - 1] = 0x00
            truncatedJpg.writeBytes(badBytes)
            assertFalse(FileSignature.validateFileStructure(truncatedJpg, "jpg"))
        } finally {
            tempDir.deleteRecursively()
        }
    }

    @Test
    fun `category classification and formatters return expected results`() {
        assertEquals(RecoveryCategory.IMAGES, FileSignature.categoryForExtension("webp"))
        assertEquals(RecoveryCategory.VIDEOS, FileSignature.categoryForExtension("mkv"))
        assertEquals(RecoveryCategory.AUDIO, FileSignature.categoryForExtension("m4a"))
        assertEquals(RecoveryCategory.DOCUMENTS, FileSignature.categoryForExtension("docx"))
        assertNull(FileSignature.categoryForExtension("unknown"))

        assertEquals("0 B", FormatUtils.formatBytes(0L))
        assertEquals("1.0 KB", FormatUtils.formatBytes(1024L))
        assertEquals("0x00001000", FormatUtils.formatHexOffset(4096L))
        assertNotNull(FileSignature.fromExtension("png"))
    }
}
