package com.example.engine

import java.io.File
import java.io.RandomAccessFile
import java.util.Locale

/**
 * Defines Magic-Byte signatures for video containers (MP4, MOV, 3GP, MKV, WEBM, AVI, FLV)
 * used in both Binary Video Carving and file header verification.
 */
enum class FileSignature(
    val displayName: String,
    val defaultExtension: String,
    val mimeType: String,
    val headerHexPreview: String,
    val maxCarveBytes: Long,
) {
    MP4_MOV_3GP(
        displayName = "MP4 / MOV / 3GP",
        defaultExtension = "mp4",
        mimeType = "video/mp4",
        headerHexPreview = ".... 66 74 79 70 (ftyp)",
        maxCarveBytes = 128L * 1024L * 1024L,
    ),
    MKV_WEBM(
        displayName = "MKV / WEBM",
        defaultExtension = "mkv",
        mimeType = "video/x-matroska",
        headerHexPreview = "1A 45 DF A3",
        maxCarveBytes = 128L * 1024L * 1024L,
    ),
    AVI(
        displayName = "AVI (RIFF)",
        defaultExtension = "avi",
        mimeType = "video/x-msvideo",
        headerHexPreview = "52 49 46 46 .... 41 56 49 20",
        maxCarveBytes = 128L * 1024L * 1024L,
    ),
    FLV(
        displayName = "FLV Video",
        defaultExtension = "flv",
        mimeType = "video/x-flv",
        headerHexPreview = "46 4C 56 01",
        maxCarveBytes = 96L * 1024L * 1024L,
    );

    fun matchesHeaderAt(buffer: ByteArray, offset: Int, availableBytes: Int): Boolean {
        if (offset < 0 || availableBytes <= 0) return false
        return when (this) {
            MP4_MOV_3GP -> availableBytes >= 12 &&
                buffer[offset + 4] == 0x66.toByte() && // f
                buffer[offset + 5] == 0x74.toByte() && // t
                buffer[offset + 6] == 0x79.toByte() && // y
                buffer[offset + 7] == 0x70.toByte() && // p
                isReasonableFtypBoxSize(buffer, offset)

            MKV_WEBM -> availableBytes >= 4 &&
                buffer[offset] == 0x1A.toByte() &&
                buffer[offset + 1] == 0x45.toByte() &&
                buffer[offset + 2] == 0xDF.toByte() &&
                buffer[offset + 3] == 0xA3.toByte()

            AVI -> availableBytes >= 12 &&
                buffer[offset] == 0x52.toByte() && // R
                buffer[offset + 1] == 0x49.toByte() && // I
                buffer[offset + 2] == 0x46.toByte() && // F
                buffer[offset + 3] == 0x46.toByte() && // F
                buffer[offset + 8] == 0x41.toByte() && // A
                buffer[offset + 9] == 0x56.toByte() && // V
                buffer[offset + 10] == 0x49.toByte() && // I
                buffer[offset + 11] == 0x20.toByte() // ' '

            FLV -> availableBytes >= 4 &&
                buffer[offset] == 0x46.toByte() && // F
                buffer[offset + 1] == 0x4C.toByte() && // L
                buffer[offset + 2] == 0x56.toByte() && // V
                buffer[offset + 3] == 0x01.toByte()
        }
    }

    /**
     * Detects specific container extension (e.g., mov/3gp/mp4 or webm/mkv) from the header bytes.
     */
    fun resolveExtensionFromHeader(headerBytes: ByteArray): String {
        return when (this) {
            MP4_MOV_3GP -> {
                if (headerBytes.size >= 12) {
                    val brand = String(headerBytes, 8, 4, Charsets.US_ASCII).lowercase(Locale.ROOT)
                    when {
                        brand.startsWith("qt") -> "mov"
                        brand.startsWith("3gp") -> "3gp"
                        else -> "mp4"
                    }
                } else {
                    "mp4"
                }
            }
            MKV_WEBM -> {
                val ascii = String(headerBytes, Charsets.US_ASCII).lowercase(Locale.ROOT)
                if (ascii.contains("webm")) "webm" else "mkv"
            }
            AVI -> "avi"
            FLV -> "flv"
        }
    }

    /**
     * For AVI (RIFF container), parses exact file length from bytes 4..7 (little-endian) + 8.
     */
    fun parseAviRiffTotalSize(header12: ByteArray): Long? {
        if (this != AVI || header12.size < 12) return null
        val b0 = header12[4].toLong() and 0xFF
        val b1 = header12[5].toLong() and 0xFF
        val b2 = header12[6].toLong() and 0xFF
        val b3 = header12[7].toLong() and 0xFF
        val chunkSize = b0 or (b1 shl 8) or (b2 shl 16) or (b3 shl 24)
        val total = chunkSize + 8L
        return if (total in 1024L..maxCarveBytes) total else null
    }

    companion object {
        val SUPPORTED_VIDEO_EXTENSIONS = setOf("mp4", "mkv", "3gp", "avi", "mov", "webm", "flv")

        private fun isReasonableFtypBoxSize(buffer: ByteArray, offset: Int): Boolean {
            val size = ((buffer[offset].toLong() and 0xFF) shl 24) or
                ((buffer[offset + 1].toLong() and 0xFF) shl 16) or
                ((buffer[offset + 2].toLong() and 0xFF) shl 8) or
                (buffer[offset + 3].toLong() and 0xFF)
            return size in 16L..128L
        }

        fun isSupportedVideoExtension(ext: String): Boolean =
            ext.lowercase(Locale.ROOT) in SUPPORTED_VIDEO_EXTENSIONS

        fun fromExtension(ext: String): FileSignature? {
            return when (ext.lowercase(Locale.ROOT)) {
                "mp4", "mov", "3gp" -> MP4_MOV_3GP
                "mkv", "webm" -> MKV_WEBM
                "avi" -> AVI
                "flv" -> FLV
                else -> null
            }
        }

        fun mimeTypeForExtension(ext: String): String {
            return when (ext.lowercase(Locale.ROOT)) {
                "mp4" -> "video/mp4"
                "mkv" -> "video/x-matroska"
                "3gp" -> "video/3gpp"
                "avi" -> "video/x-msvideo"
                "mov" -> "video/quicktime"
                "webm" -> "video/webm"
                "flv" -> "video/x-flv"
                else -> "video/*"
            }
        }

        fun validateVideoHeader(file: File, extension: String): Boolean {
            if (!file.exists() || !file.isFile || file.length() < 32L) return false
            val sig = fromExtension(extension) ?: return false
            return runCatching {
                RandomAccessFile(file, "r").use { raf ->
                    val head = ByteArray(32)
                    val read = raf.read(head)
                    read >= 12 && sig.matchesHeaderAt(head, 0, read)
                }
            }.getOrDefault(false)
        }
    }
}
