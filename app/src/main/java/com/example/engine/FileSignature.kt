package com.example.engine

import com.example.model.RecoveryCategory
import java.io.File
import java.io.RandomAccessFile
import java.util.Locale

/**
 * Defines Magic Byte file signatures (headers and optional footers/sizing rules)
 * used both for binary carving of raw disk images and header/footer corruption validation.
 */
enum class FileSignature(
    val displayName: String,
    val extension: String,
    val mimeType: String,
    val category: RecoveryCategory,
    val headerHexPreview: String,
    val maxCarveBytes: Long,
    val minValidBytes: Long,
) {
    JPEG(
        displayName = "JPEG Image",
        extension = "jpg",
        mimeType = "image/jpeg",
        category = RecoveryCategory.IMAGES,
        headerHexPreview = "FF D8 FF",
        maxCarveBytes = 24L * 1024L * 1024L,
        minValidBytes = 512L,
    ),
    PNG(
        displayName = "PNG Image",
        extension = "png",
        mimeType = "image/png",
        category = RecoveryCategory.IMAGES,
        headerHexPreview = "89 50 4E 47 0D 0A 1A 0A",
        maxCarveBytes = 24L * 1024L * 1024L,
        minValidBytes = 128L,
    ),
    WEBP(
        displayName = "WebP Image",
        extension = "webp",
        mimeType = "image/webp",
        category = RecoveryCategory.IMAGES,
        headerHexPreview = "52 49 46 46 ... 57 45 42 50",
        maxCarveBytes = 16L * 1024L * 1024L,
        minValidBytes = 64L,
    ),
    PDF(
        displayName = "PDF Document",
        extension = "pdf",
        mimeType = "application/pdf",
        category = RecoveryCategory.DOCUMENTS,
        headerHexPreview = "25 50 44 46",
        maxCarveBytes = 32L * 1024L * 1024L,
        minValidBytes = 128L,
    ),
    ZIP_DOCX(
        displayName = "ZIP / DOCX Archive",
        extension = "zip",
        mimeType = "application/zip",
        category = RecoveryCategory.DOCUMENTS,
        headerHexPreview = "50 4B 03 04",
        maxCarveBytes = 48L * 1024L * 1024L,
        minValidBytes = 64L,
    ),
    MP4(
        displayName = "MP4 Video",
        extension = "mp4",
        mimeType = "video/mp4",
        category = RecoveryCategory.VIDEOS,
        headerHexPreview = "... 66 74 79 70",
        maxCarveBytes = 64L * 1024L * 1024L,
        minValidBytes = 1024L,
    ),
    MKV(
        displayName = "MKV Video",
        extension = "mkv",
        mimeType = "video/x-matroska",
        category = RecoveryCategory.VIDEOS,
        headerHexPreview = "1A 45 DF A3",
        maxCarveBytes = 64L * 1024L * 1024L,
        minValidBytes = 1024L,
    ),
    WAV(
        displayName = "WAV Audio",
        extension = "wav",
        mimeType = "audio/wav",
        category = RecoveryCategory.AUDIO,
        headerHexPreview = "52 49 46 46 ... 57 41 56 45",
        maxCarveBytes = 40L * 1024L * 1024L,
        minValidBytes = 64L,
    ),
    MP3(
        displayName = "MP3 Audio",
        extension = "mp3",
        mimeType = "audio/mpeg",
        category = RecoveryCategory.AUDIO,
        headerHexPreview = "49 44 33",
        maxCarveBytes = 20L * 1024L * 1024L,
        minValidBytes = 256L,
    );

    /**
     * Checks whether [buffer] starting at [offset] matches this signature's magic header.
     * Requires at least [MAX_HEADER_BYTES] readable bytes or exact signature length.
     */
    fun matchesHeaderAt(buffer: ByteArray, offset: Int, availableBytes: Int): Boolean {
        if (offset < 0 || availableBytes <= 0) return false
        return when (this) {
            JPEG -> availableBytes >= 3 &&
                buffer[offset] == 0xFF.toByte() &&
                buffer[offset + 1] == 0xD8.toByte() &&
                buffer[offset + 2] == 0xFF.toByte()

            PNG -> availableBytes >= 8 &&
                buffer[offset] == 0x89.toByte() &&
                buffer[offset + 1] == 0x50.toByte() &&
                buffer[offset + 2] == 0x4E.toByte() &&
                buffer[offset + 3] == 0x47.toByte() &&
                buffer[offset + 4] == 0x0D.toByte() &&
                buffer[offset + 5] == 0x0A.toByte() &&
                buffer[offset + 6] == 0x1A.toByte() &&
                buffer[offset + 7] == 0x0A.toByte()

            WEBP -> availableBytes >= 12 &&
                buffer[offset] == 0x52.toByte() && // R
                buffer[offset + 1] == 0x49.toByte() && // I
                buffer[offset + 2] == 0x46.toByte() && // F
                buffer[offset + 3] == 0x46.toByte() && // F
                buffer[offset + 8] == 0x57.toByte() && // W
                buffer[offset + 9] == 0x45.toByte() && // E
                buffer[offset + 10] == 0x42.toByte() && // B
                buffer[offset + 11] == 0x50.toByte() // P

            PDF -> availableBytes >= 4 &&
                buffer[offset] == 0x25.toByte() && // %
                buffer[offset + 1] == 0x50.toByte() && // P
                buffer[offset + 2] == 0x44.toByte() && // D
                buffer[offset + 3] == 0x46.toByte() // F

            ZIP_DOCX -> availableBytes >= 4 &&
                buffer[offset] == 0x50.toByte() && // P
                buffer[offset + 1] == 0x4B.toByte() && // K
                buffer[offset + 2] == 0x03.toByte() &&
                buffer[offset + 3] == 0x04.toByte()

            MP4 -> availableBytes >= 12 &&
                buffer[offset + 4] == 0x66.toByte() && // f
                buffer[offset + 5] == 0x74.toByte() && // t
                buffer[offset + 6] == 0x79.toByte() && // y
                buffer[offset + 7] == 0x70.toByte() && // p
                isReasonableAtomSize(buffer, offset)

            MKV -> availableBytes >= 4 &&
                buffer[offset] == 0x1A.toByte() &&
                buffer[offset + 1] == 0x45.toByte() &&
                buffer[offset + 2] == 0xDF.toByte() &&
                buffer[offset + 3] == 0xA3.toByte()

            WAV -> availableBytes >= 12 &&
                buffer[offset] == 0x52.toByte() && // R
                buffer[offset + 1] == 0x49.toByte() && // I
                buffer[offset + 2] == 0x46.toByte() && // F
                buffer[offset + 3] == 0x46.toByte() && // F
                buffer[offset + 8] == 0x57.toByte() && // W
                buffer[offset + 9] == 0x41.toByte() && // A
                buffer[offset + 10] == 0x56.toByte() && // V
                buffer[offset + 11] == 0x45.toByte() // E

            MP3 -> availableBytes >= 3 &&
                buffer[offset] == 0x49.toByte() && // I
                buffer[offset + 1] == 0x44.toByte() && // D
                buffer[offset + 2] == 0x33.toByte() // 3
        }
    }

    /**
     * For RIFF containers (WAV / WEBP), parses the exact payload size from bytes 4..7 (little-endian) + 8.
     */
    fun parseRiffDeclaredTotalSize(header12: ByteArray): Long? {
        if (header12.size < 12) return null
        if (this != WAV && this != WEBP) return null
        val b0 = header12[4].toLong() and 0xFF
        val b1 = header12[5].toLong() and 0xFF
        val b2 = header12[6].toLong() and 0xFF
        val b3 = header12[7].toLong() and 0xFF
        val chunkSize = b0 or (b1 shl 8) or (b2 shl 16) or (b3 shl 24)
        val total = chunkSize + 8L
        return if (total in minValidBytes..maxCarveBytes) total else null
    }

    companion object {
        const val MAX_HEADER_BYTES = 16

        val JPEG_EOI = byteArrayOf(0xFF.toByte(), 0xD9.toByte())
        val PNG_IEND = byteArrayOf(
            0x49.toByte(), 0x45.toByte(), 0x4E.toByte(), 0x44.toByte(),
            0xAE.toByte(), 0x42.toByte(), 0x60.toByte(), 0x82.toByte(),
        )
        val PDF_EOF = byteArrayOf(0x25, 0x25, 0x45, 0x4F, 0x46) // %%EOF
        val ZIP_EOCD = byteArrayOf(0x50, 0x4B, 0x05, 0x06)

        private fun isReasonableAtomSize(buffer: ByteArray, offset: Int): Boolean {
            val size = ((buffer[offset].toLong() and 0xFF) shl 24) or
                ((buffer[offset + 1].toLong() and 0xFF) shl 16) or
                ((buffer[offset + 2].toLong() and 0xFF) shl 8) or
                (buffer[offset + 3].toLong() and 0xFF)
            return size in 16L..512L
        }

        fun fromExtension(ext: String): FileSignature? {
            return when (ext.lowercase(Locale.ROOT)) {
                "jpg", "jpeg" -> JPEG
                "png" -> PNG
                "webp" -> WEBP
                "pdf" -> PDF
                "zip", "docx", "xlsx", "pptx" -> ZIP_DOCX
                "mp4", "m4a", "mov", "3gp" -> MP4
                "mkv", "webm" -> MKV
                "wav" -> WAV
                "mp3" -> MP3
                else -> null
            }
        }

        fun categoryForExtension(ext: String): RecoveryCategory? {
            return when (ext.lowercase(Locale.ROOT)) {
                "jpg", "jpeg", "png", "webp", "bmp", "gif", "heic" -> RecoveryCategory.IMAGES
                "mp4", "mkv", "avi", "mov", "3gp", "webm" -> RecoveryCategory.VIDEOS
                "mp3", "wav", "m4a", "aac", "ogg", "flac" -> RecoveryCategory.AUDIO
                "pdf", "doc", "docx", "zip", "txt", "xlsx", "pptx" -> RecoveryCategory.DOCUMENTS
                else -> null
            }
        }

        fun validateFileStructure(file: File, extension: String): Boolean {
            if (!file.exists() || !file.isFile) return false
            val len = file.length()
            if (len < 16L) return false

            val sig = fromExtension(extension) ?: return len > 0L
            if (len < sig.minValidBytes && sig != ZIP_DOCX) return false

            return runCatching {
                RandomAccessFile(file, "r").use { raf ->
                    val headSize = minOf(64, len.toInt())
                    val head = ByteArray(headSize)
                    raf.readFully(head)

                    val headerOk = when {
                        extension.equals("m4a", ignoreCase = true) ->
                            MP4.matchesHeaderAt(head, 0, headSize)
                        sig == MP3 ->
                            MP3.matchesHeaderAt(head, 0, headSize) ||
                                (headSize >= 2 && head[0] == 0xFF.toByte() && (head[1].toInt() and 0xE0) == 0xE0)
                        else -> sig.matchesHeaderAt(head, 0, headSize)
                    }
                    if (!headerOk) return@use false

                    val tailSize = minOf(256, len.toInt())
                    val tail = ByteArray(tailSize)
                    raf.seek(len - tailSize)
                    raf.readFully(tail)

                    when (sig) {
                        JPEG -> containsSubsequence(tail, JPEG_EOI)
                        PNG -> containsSubsequence(tail, PNG_IEND)
                        PDF -> containsSubsequence(tail, PDF_EOF)
                        ZIP_DOCX -> containsSubsequence(tail, ZIP_EOCD)
                        WAV, WEBP -> {
                            val declared = sig.parseRiffDeclaredTotalSize(head)
                            declared == null || kotlin.math.abs(declared - len) <= 64L
                        }
                        else -> true
                    }
                }
            }.getOrDefault(false)
        }

        fun containsSubsequence(haystack: ByteArray, needle: ByteArray): Boolean {
            if (needle.isEmpty() || haystack.size < needle.size) return false
            outer@ for (i in 0..(haystack.size - needle.size)) {
                for (j in needle.indices) {
                    if (haystack[i + j] != needle[j]) continue@outer
                }
                return true
            }
            return false
        }
    }
}
