package com.example.engine

import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.media.MediaScannerConnection
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.os.StatFs
import android.provider.MediaStore
import androidx.core.content.FileProvider
import com.example.model.RecoverableVideo
import com.example.model.StorageStats
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import java.io.BufferedInputStream
import java.io.BufferedOutputStream
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import kotlin.coroutines.coroutineContext

data class VideoRecoveryBatchResult(
    val succeededCount: Int,
    val failedCount: Int,
    val destinationPath: String,
    val recoveredPaths: List<String>,
)

/**
 * Restores selected videos (> 1 MB) into `/storage/emulated/0/RecoveredVideos/`
 * without overwriting existing files, and invokes [MediaScannerConnection] so restored
 * videos appear immediately in the device Gallery.
 */
class RecoveryManager(private val context: Context) {

    companion object {
        private const val COPY_BUFFER_SIZE = 32 * 1024 // 32 KB streaming buffer
    }

    fun getRecoveredVideosDirectory(): File {
        val extRoot = Environment.getExternalStorageDirectory()
        val publicDir = File(extRoot, StorageScanner.RECOVERED_VIDEOS_FOLDER)
        if (canWriteToDirectory(publicDir)) {
            return publicDir
        }
        return File(
            context.getExternalFilesDir(Environment.DIRECTORY_MOVIES) ?: context.filesDir,
            StorageScanner.RECOVERED_VIDEOS_FOLDER,
        ).apply { mkdirs() }
    }

    fun getStorageStats(): StorageStats {
        val statFs = StatFs(Environment.getDataDirectory().path)
        val total = statFs.totalBytes
        val free = statFs.availableBytes
        val used = (total - free).coerceAtLeast(0L)

        val recoveredDir = getRecoveredVideosDirectory()
        var recoveredCount = 0
        var recoveredBytes = 0L
        if (recoveredDir.exists()) {
            recoveredDir.walkTopDown().forEach { file ->
                if (file.isFile) {
                    recoveredCount++
                    recoveredBytes += file.length()
                }
            }
        }
        return StorageStats(
            totalBytes = total,
            usedBytes = used,
            freeBytes = free,
            recoveredVideosCount = recoveredCount,
            recoveredVideosBytes = recoveredBytes,
        )
    }

    suspend fun recoverVideos(videos: List<RecoverableVideo>): VideoRecoveryBatchResult =
        withContext(Dispatchers.IO) {
            if (videos.isEmpty()) {
                return@withContext VideoRecoveryBatchResult(
                    0,
                    0,
                    getRecoveredVideosDirectory().absolutePath,
                    emptyList(),
                )
            }

            val destDir = getRecoveredVideosDirectory()
            val canDirectWrite = canWriteToDirectory(destDir)
            val scannedPaths = mutableListOf<String>()
            var succeeded = 0
            var failed = 0

            for (video in videos) {
                coroutineContext.ensureActive()
                val restoredPath = if (canDirectWrite) {
                    recoverToDirectFile(video, destDir)
                } else {
                    recoverViaMediaStoreOrAppDir(video, destDir)
                }

                if (restoredPath != null) {
                    succeeded++
                    if (!restoredPath.startsWith("content://")) {
                        scannedPaths.add(restoredPath)
                    }
                } else {
                    failed++
                }
            }

            if (scannedPaths.isNotEmpty()) {
                MediaScannerConnection.scanFile(
                    context,
                    scannedPaths.toTypedArray(),
                    null,
                    null,
                )
            }

            VideoRecoveryBatchResult(
                succeededCount = succeeded,
                failedCount = failed,
                destinationPath = destDir.absolutePath,
                recoveredPaths = scannedPaths,
            )
        }

    private fun recoverToDirectFile(video: RecoverableVideo, destDir: File): String? {
        val targetFile = resolveCollisionFreeFile(destDir, ensureExtension(video.name, video.extension))
        return runCatching {
            openSourceStream(video)?.use { rawIn ->
                BufferedInputStream(rawIn, COPY_BUFFER_SIZE).use { input ->
                    BufferedOutputStream(FileOutputStream(targetFile), COPY_BUFFER_SIZE).use { output ->
                        val buffer = ByteArray(COPY_BUFFER_SIZE)
                        while (true) {
                            val read = input.read(buffer)
                            if (read <= 0) break
                            output.write(buffer, 0, read)
                        }
                        output.flush()
                    }
                }
                targetFile.absolutePath
            }
        }.getOrNull()
    }

    private fun recoverViaMediaStoreOrAppDir(video: RecoverableVideo, fallbackDir: File): String? {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            val collection = MediaStore.Video.Media.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY)
            val mime = FileSignature.mimeTypeForExtension(video.extension)
            val values = ContentValues().apply {
                put(MediaStore.Video.Media.DISPLAY_NAME, ensureExtension(video.name, video.extension))
                put(MediaStore.Video.Media.MIME_TYPE, mime)
                put(MediaStore.Video.Media.RELATIVE_PATH, "${Environment.DIRECTORY_MOVIES}/${StorageScanner.RECOVERED_VIDEOS_FOLDER}")
                put(MediaStore.Video.Media.IS_PENDING, 1)
            }
            val insertedUri = runCatching {
                context.contentResolver.insert(collection, values)
            }.getOrNull()

            if (insertedUri != null) {
                val ok = runCatching {
                    openSourceStream(video)?.use { input ->
                        context.contentResolver.openOutputStream(insertedUri)?.use { output ->
                            input.copyTo(output, COPY_BUFFER_SIZE)
                        }
                    }
                    values.clear()
                    values.put(MediaStore.Video.Media.IS_PENDING, 0)
                    context.contentResolver.update(insertedUri, values, null, null)
                    true
                }.getOrDefault(false)
                if (ok) return insertedUri.toString()
            }
        }
        return recoverToDirectFile(video, fallbackDir)
    }

    private fun openSourceStream(video: RecoverableVideo) =
        File(video.path).takeIf { it.exists() && it.isFile && it.canRead() }?.let { FileInputStream(it) }
            ?: video.contentUriString?.let { context.contentResolver.openInputStream(Uri.parse(it)) }

    fun resolveCollisionFreeFile(directory: File, desiredName: String): File {
        directory.mkdirs()
        var candidate = File(directory, desiredName)
        if (!candidate.exists()) return candidate

        val dotIdx = desiredName.lastIndexOf('.')
        val base = if (dotIdx > 0) desiredName.substring(0, dotIdx) else desiredName
        val ext = if (dotIdx > 0) desiredName.substring(dotIdx) else ""
        var counter = 1
        while (candidate.exists()) {
            candidate = File(directory, "${base}_$counter$ext")
            counter++
        }
        return candidate
    }

    private fun ensureExtension(name: String, extension: String): String {
        val cleanName = name.ifBlank { "recovered_video" }
        return if (cleanName.contains('.')) cleanName else "$cleanName.$extension"
    }

    private fun canWriteToDirectory(dir: File): Boolean {
        return runCatching {
            if (!dir.exists()) dir.mkdirs()
            dir.exists() && dir.isDirectory && dir.canWrite()
        }.getOrDefault(false)
    }

    fun buildOpenIntent(video: RecoverableVideo): Intent? {
        val uri = resolveShareableUri(video) ?: return null
        return Intent(Intent.ACTION_VIEW).apply {
            setDataAndType(uri, FileSignature.mimeTypeForExtension(video.extension))
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
    }

    fun buildShareIntent(video: RecoverableVideo): Intent? {
        val uri = resolveShareableUri(video) ?: return null
        return Intent(Intent.ACTION_SEND).apply {
            type = FileSignature.mimeTypeForExtension(video.extension)
            putExtra(Intent.EXTRA_STREAM, uri)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
    }

    private fun resolveShareableUri(video: RecoverableVideo): Uri? {
        val file = File(video.path)
        if (file.exists() && file.isFile) {
            return runCatching {
                FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", file)
            }.getOrNull()
        }
        return video.contentUriString?.let { Uri.parse(it) }
    }
}
