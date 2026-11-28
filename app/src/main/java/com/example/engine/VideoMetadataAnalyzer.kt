package com.example.engine

import android.content.Context
import android.media.MediaMetadataRetriever
import android.net.Uri
import com.example.model.RecoverableVideo
import com.example.model.VideoIntegrityStatus
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import java.io.File
import kotlin.coroutines.coroutineContext

/**
 * Inspects discovered videos using magic-byte header validation and [MediaMetadataRetriever]
 * to extract actual duration, video resolution, and playability integrity status.
 */
object VideoMetadataAnalyzer {

    suspend fun analyzeVideos(
        context: Context,
        videos: List<RecoverableVideo>,
        onProgress: ((Int, Int) -> Unit)? = null,
    ): List<RecoverableVideo> = withContext(Dispatchers.IO) {
        val total = videos.size
        val enriched = ArrayList<RecoverableVideo>(total)

        for ((index, video) in videos.withIndex()) {
            coroutineContext.ensureActive()
            enriched.add(inspectSingleVideo(context, video))
            if (index % 10 == 0 || index == total - 1) {
                onProgress?.invoke(index + 1, total)
            }
        }

        enriched
    }

    fun inspectSingleVideo(context: Context, video: RecoverableVideo): RecoverableVideo {
        val file = File(video.path)
        val headerValid = if (file.exists() && file.isFile && file.canRead()) {
            FileSignature.validateVideoHeader(file, video.extension)
        } else {
            validateUriHeader(context, video)
        }

        var durationMs = 0L
        var width = 0
        var height = 0
        var hasVideoTrack = false

        val retriever = MediaMetadataRetriever()
        try {
            val sourceReady = if (file.exists() && file.isFile && file.canRead()) {
                runCatching { retriever.setDataSource(file.absolutePath); true }.getOrDefault(false)
            } else if (video.contentUriString != null) {
                runCatching { retriever.setDataSource(context, Uri.parse(video.contentUriString)); true }
                    .getOrDefault(false)
            } else {
                false
            }

            if (sourceReady) {
                durationMs = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)
                    ?.toLongOrNull() ?: 0L
                width = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_WIDTH)
                    ?.toIntOrNull() ?: 0
                height = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_HEIGHT)
                    ?.toIntOrNull() ?: 0
                val hasVideoMeta = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_HAS_VIDEO)
                hasVideoTrack = hasVideoMeta.equals("yes", ignoreCase = true) || width > 0 || durationMs > 0L
            }
        } catch (_: Throwable) {
        } finally {
            runCatching { retriever.release() }
        }

        val status = when {
            headerValid && (hasVideoTrack || durationMs > 0L) -> VideoIntegrityStatus.VERIFIED
            headerValid && video.sizeBytes > 0L -> VideoIntegrityStatus.VERIFIED
            else -> VideoIntegrityStatus.CORRUPTED
        }

        return video.copy(
            durationMs = durationMs,
            width = width,
            height = height,
            integrityStatus = status,
        )
    }

    private fun validateUriHeader(context: Context, video: RecoverableVideo): Boolean {
        val uriStr = video.contentUriString ?: return false
        val sig = FileSignature.fromExtension(video.extension) ?: return false
        return runCatching {
            context.contentResolver.openInputStream(Uri.parse(uriStr))?.use { input ->
                val head = ByteArray(32)
                val read = input.read(head)
                read >= 12 && sig.matchesHeaderAt(head, 0, read)
            } ?: false
        }.getOrDefault(false)
    }
}
