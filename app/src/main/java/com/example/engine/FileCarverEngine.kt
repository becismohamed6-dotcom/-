package com.example.engine

import android.content.Context
import android.net.Uri
import android.provider.OpenableColumns
import com.example.model.RecoverableVideo
import com.example.model.VideoCarveProgress
import com.example.model.VideoOrigin
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import java.io.BufferedInputStream
import java.io.BufferedOutputStream
import java.io.File
import java.io.FileOutputStream
import java.io.InputStream
import java.util.UUID
import kotlin.coroutines.coroutineContext

/**
 * Video Binary Carving Engine (Magic-Byte Stream Scanner).
 *
 * Streams raw byte images (.img, .dd, .bin) or SAF files in 64 KB chunks with overlap
 * boundary handling, detecting video headers (MP4/MOV/3GP `ftyp`, MKV/WEBM `1A 45 DF A3`,
 * AVI `RIFF...AVI `, FLV `FLV\x01`) and strictly retaining only carved videos larger than [minSizeBytes] (> 1 MB).
 */
class FileCarverEngine(private val context: Context) {

    companion object {
        const val CHUNK_SIZE = 64 * 1024 // 64 KB buffer
        private const val OVERLAP_SIZE = 64
        private const val ZERO_SECTOR_RUN_TERMINATOR = 4096 // Ends heuristic carve when 4 KB zero padding reached
    }

    private val carvedCacheDir: File
        get() = File(context.cacheDir, "carved_videos").apply { mkdirs() }

    suspend fun carveVideosFromUri(
        sourceUri: Uri,
        enabledSignatures: Set<FileSignature>,
        minSizeBytes: Long = StorageScanner.DEFAULT_MIN_VIDEO_BYTES,
        onProgress: (VideoCarveProgress) -> Unit,
    ): List<RecoverableVideo> = withContext(Dispatchers.IO) {
        val (displayName, totalBytes) = resolveUriMetadata(sourceUri)
        context.contentResolver.openInputStream(sourceUri)?.use { rawStream ->
            carveStream(
                rawStream = rawStream,
                sourceDisplayName = displayName,
                totalBytes = totalBytes,
                enabledSignatures = enabledSignatures,
                minSizeBytes = minSizeBytes,
                onProgress = onProgress,
            )
        } ?: throw IllegalStateException("تعذر فتح الملف المختار: $displayName")
    }

    suspend fun carveVideosFromFile(
        sourceFile: File,
        enabledSignatures: Set<FileSignature>,
        minSizeBytes: Long = StorageScanner.DEFAULT_MIN_VIDEO_BYTES,
        onProgress: (VideoCarveProgress) -> Unit,
    ): List<RecoverableVideo> = withContext(Dispatchers.IO) {
        sourceFile.inputStream().use { rawStream ->
            carveStream(
                rawStream = rawStream,
                sourceDisplayName = sourceFile.name,
                totalBytes = sourceFile.length(),
                enabledSignatures = enabledSignatures,
                minSizeBytes = minSizeBytes,
                onProgress = onProgress,
            )
        }
    }

    private suspend fun carveStream(
        rawStream: InputStream,
        sourceDisplayName: String,
        totalBytes: Long,
        enabledSignatures: Set<FileSignature>,
        minSizeBytes: Long,
        onProgress: (VideoCarveProgress) -> Unit,
    ): List<RecoverableVideo> {
        if (enabledSignatures.isEmpty()) return emptyList()
        carvedCacheDir.listFiles()?.forEach { it.delete() }

        val carvedVideos = mutableListOf<RecoverableVideo>()
        val activeSignatures = enabledSignatures.toList()

        var currentSig: FileSignature? = null
        var currentOutFile: File? = null
        var currentOutStream: BufferedOutputStream? = null
        var currentStartOffset = 0L
        var currentWrittenBytes = 0L
        var currentExpectedLength: Long? = null
        var currentHeaderBuffer = ByteArray(0)
        var consecutiveZeroCount = 0

        var bytesScanned = 0L
        var discardedSmallCount = 0
        var lastEmitMs = 0L
        var nextIndex = 1

        val readBuffer = ByteArray(CHUNK_SIZE)
        var carryBuffer = ByteArray(0)

        fun finalizeActiveCarve() {
            val sig = currentSig ?: return
            val outFile = currentOutFile ?: return
            runCatching { currentOutStream?.flush(); currentOutStream?.close() }
            currentOutStream = null

            val finalSize = outFile.length()
            if (finalSize > minSizeBytes) {
                val resolvedExt = sig.resolveExtensionFromHeader(currentHeaderBuffer)
                val renamedFile = File(
                    carvedCacheDir,
                    "carved_video_%03d_0x%08X.%s".format(nextIndex++, currentStartOffset, resolvedExt),
                )
                val targetFile = if (outFile.renameTo(renamedFile)) renamedFile else outFile
                val analyzed = VideoMetadataAnalyzer.inspectSingleVideo(
                    context = context,
                    video = RecoverableVideo(
                        id = UUID.randomUUID().toString(),
                        name = targetFile.name,
                        path = targetFile.absolutePath,
                        extension = resolvedExt,
                        sizeBytes = finalSize,
                        lastModifiedMs = System.currentTimeMillis(),
                        origin = VideoOrigin.CARVED_IMAGE,
                        carvedOffsetBytes = currentStartOffset,
                    ),
                )
                carvedVideos.add(analyzed)
            } else {
                // Strictly discard carved clips <= 1 MB
                discardedSmallCount++
                outFile.delete()
            }

            currentSig = null
            currentOutFile = null
            currentWrittenBytes = 0L
            currentExpectedLength = null
            currentHeaderBuffer = ByteArray(0)
            consecutiveZeroCount = 0
        }

        try {
            BufferedInputStream(rawStream, CHUNK_SIZE).use { buffered ->
                while (true) {
                    coroutineContext.ensureActive()
                    val bytesRead = buffered.read(readBuffer)
                    if (bytesRead <= 0) break

                    val combined = ByteArray(carryBuffer.size + bytesRead)
                    System.arraycopy(carryBuffer, 0, combined, 0, carryBuffer.size)
                    System.arraycopy(readBuffer, 0, combined, carryBuffer.size, bytesRead)

                    val processLimit = if (bytesRead == CHUNK_SIZE) {
                        maxOf(0, combined.size - OVERLAP_SIZE)
                    } else {
                        combined.size
                    }

                    var i = 0
                    while (i < processLimit) {
                        coroutineContext.ensureActive()
                        val absoluteOffset = bytesScanned - carryBuffer.size + i
                        val active = currentSig

                        if (active == null) {
                            val available = combined.size - i
                            val matched = activeSignatures.firstOrNull { sig ->
                                sig.matchesHeaderAt(combined, i, available)
                            }
                            if (matched != null) {
                                val tempFile = File(carvedCacheDir, "tmp_carve_${System.nanoTime()}.bin")
                                currentSig = matched
                                currentOutFile = tempFile
                                currentOutStream = BufferedOutputStream(FileOutputStream(tempFile), 32 * 1024)
                                currentStartOffset = absoluteOffset
                                currentWrittenBytes = 0L
                                consecutiveZeroCount = 0

                                val headSlice = combined.copyOfRange(i, minOf(combined.size, i + 64))
                                currentHeaderBuffer = headSlice
                                currentExpectedLength = if (matched == FileSignature.AVI) {
                                    matched.parseAviRiffTotalSize(headSlice)
                                } else {
                                    null
                                }

                                currentOutStream?.write(combined[i].toInt())
                                currentWrittenBytes++
                            }
                            i++
                        } else {
                            // Check if a brand-new video header starts right after sufficient payload
                            if (currentWrittenBytes > 512L && currentExpectedLength == null) {
                                val available = combined.size - i
                                val nextHeader = activeSignatures.any { sig ->
                                    sig.matchesHeaderAt(combined, i, available)
                                }
                                if (nextHeader) {
                                    finalizeActiveCarve()
                                    continue // Re-evaluate index i as start of next video
                                }
                            }

                            val b = combined[i]
                            currentOutStream?.write(b.toInt())
                            currentWrittenBytes++
                            consecutiveZeroCount = if (b == 0.toByte()) consecutiveZeroCount + 1 else 0

                            val expectedLen = currentExpectedLength
                            if (expectedLen != null && currentWrittenBytes >= expectedLen) {
                                finalizeActiveCarve()
                            } else if (currentWrittenBytes >= active.maxCarveBytes) {
                                finalizeActiveCarve()
                            } else if (currentExpectedLength == null && consecutiveZeroCount >= ZERO_SECTOR_RUN_TERMINATOR) {
                                finalizeActiveCarve()
                            }
                            i++
                        }
                    }

                    bytesScanned += bytesRead
                    carryBuffer = if (processLimit < combined.size) {
                        combined.copyOfRange(processLimit, combined.size)
                    } else {
                        ByteArray(0)
                    }

                    val now = System.currentTimeMillis()
                    if (now - lastEmitMs >= 90L) {
                        lastEmitMs = now
                        onProgress(
                            VideoCarveProgress(
                                isCarving = true,
                                sourceDisplayName = sourceDisplayName,
                                bytesScanned = bytesScanned,
                                totalBytes = totalBytes,
                                carvedVideosCount = carvedVideos.size,
                                discardedSmallCount = discardedSmallCount,
                                currentSignature = currentSig?.displayName ?: "مسح البايتات الخام…",
                            )
                        )
                    }
                }

                // Process remaining overlap bytes at EOF
                for (i in carryBuffer.indices) {
                    coroutineContext.ensureActive()
                    val active = currentSig
                    if (active == null) {
                        val available = carryBuffer.size - i
                        val matched = activeSignatures.firstOrNull { it.matchesHeaderAt(carryBuffer, i, available) }
                        if (matched != null) {
                            val absoluteOffset = bytesScanned - carryBuffer.size + i
                            val tempFile = File(carvedCacheDir, "tmp_carve_${System.nanoTime()}.bin")
                            currentSig = matched
                            currentOutFile = tempFile
                            currentOutStream = BufferedOutputStream(FileOutputStream(tempFile), 32 * 1024)
                            currentStartOffset = absoluteOffset
                            currentWrittenBytes = 1L
                            currentHeaderBuffer = carryBuffer.copyOfRange(i, minOf(carryBuffer.size, i + 64))
                            currentOutStream?.write(carryBuffer[i].toInt())
                        }
                    } else {
                        currentOutStream?.write(carryBuffer[i].toInt())
                        currentWrittenBytes++
                        val expectedLen = currentExpectedLength
                        if (expectedLen != null && currentWrittenBytes >= expectedLen) {
                            finalizeActiveCarve()
                        }
                    }
                }

                if (currentSig != null) {
                    finalizeActiveCarve()
                }
            }
        } finally {
            runCatching { currentOutStream?.close() }
        }

        onProgress(
            VideoCarveProgress(
                isCarving = false,
                sourceDisplayName = sourceDisplayName,
                bytesScanned = bytesScanned,
                totalBytes = maxOf(totalBytes, bytesScanned),
                carvedVideosCount = carvedVideos.size,
                discardedSmallCount = discardedSmallCount,
                currentSignature = "اكتمل النحت الثنائي",
            )
        )

        return carvedVideos
    }

    private fun resolveUriMetadata(uri: Uri): Pair<String, Long> {
        var name = uri.lastPathSegment ?: "storage_dump.img"
        var size = 0L
        runCatching {
            context.contentResolver.query(uri, null, null, null, null)?.use { cursor ->
                if (cursor.moveToFirst()) {
                    val nameIdx = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                    val sizeIdx = cursor.getColumnIndex(OpenableColumns.SIZE)
                    if (nameIdx >= 0) name = cursor.getString(nameIdx) ?: name
                    if (sizeIdx >= 0) size = cursor.getLong(sizeIdx)
                }
            }
        }
        return name to size
    }

    /**
     * Generates a synthetic ~1.4 MB forensic disk image (.img) containing:
     * 1) A small 120 KB MP4 segment (which MUST be discarded by the > 1 MB filter)
     * 2) A 1.15 MB AVI (`RIFF...AVI `) video payload (which MUST be carved and kept!)
     */
    suspend fun createForensicSampleVideoImage(): File = withContext(Dispatchers.IO) {
        val sampleFile = File(context.cacheDir, "sample_video_dump.img")
        val noiseSector = ByteArray(8 * 1024) { idx -> ((idx * 29 + 7) and 0x7F).toByte() }
        val zeroGap = ByteArray(8 * 1024)

        // Small 120 KB ftyp MP4 segment (< 1 MB -> should be discarded)
        val smallMp4 = ByteArray(120 * 1024) { 0x11 }
        smallMp4[3] = 0x18 // box size 24
        smallMp4[4] = 'f'.code.toByte()
        smallMp4[5] = 't'.code.toByte()
        smallMp4[6] = 'y'.code.toByte()
        smallMp4[7] = 'p'.code.toByte()
        smallMp4[8] = 'm'.code.toByte()
        smallMp4[9] = 'p'.code.toByte()
        smallMp4[10] = '4'.code.toByte()
        smallMp4[11] = '2'.code.toByte()

        // Large 1.18 MB AVI RIFF payload (> 1 MB -> should be carved!)
        val aviTotalBytes = 1_240_000
        val aviRiffPayloadMinus8 = aviTotalBytes - 8
        val aviHeader = byteArrayOf(
            'R'.code.toByte(), 'I'.code.toByte(), 'F'.code.toByte(), 'F'.code.toByte(),
            (aviRiffPayloadMinus8 and 0xFF).toByte(),
            ((aviRiffPayloadMinus8 shr 8) and 0xFF).toByte(),
            ((aviRiffPayloadMinus8 shr 16) and 0xFF).toByte(),
            ((aviRiffPayloadMinus8 shr 24) and 0xFF).toByte(),
            'A'.code.toByte(), 'V'.code.toByte(), 'I'.code.toByte(), ' '.code.toByte(),
            'L'.code.toByte(), 'I'.code.toByte(), 'S'.code.toByte(), 'T'.code.toByte(),
        )
        val aviBodyChunk = ByteArray(64 * 1024) { 0x5A }

        BufferedOutputStream(FileOutputStream(sampleFile), 32 * 1024).use { out ->
            out.write(noiseSector)
            out.write(smallMp4)
            out.write(zeroGap)
            out.write(noiseSector)
            out.write(aviHeader)
            var remaining = aviTotalBytes - aviHeader.size
            while (remaining > 0) {
                val writeNow = minOf(remaining, aviBodyChunk.size)
                out.write(aviBodyChunk, 0, writeNow)
                remaining -= writeNow
            }
            out.write(noiseSector)
        }
        sampleFile
    }
}
