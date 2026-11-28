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
import com.example.model.RecoverableFile
import com.example.model.RecoveryCategory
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

data class RecoveryBatchResult(
    val succeededCount: Int,
    val failedCount: Int,
    val destinationSummary: String,
    val recoveredPaths: List<String>,
)

/**
 * Restores selected recoverable or carved files into `/storage/emulated/0/RecoveredFiles/[Category]/`
 * without overwriting existing files, and invokes MediaScannerConnection so restored media
 * immediately appears in the device Gallery.
 */
class RecoveryManager(private val context: Context) {

    companion object {
        private const val COPY_BUFFER_SIZE = 32 * 1024
    }

    fun getRecoveryRootDirectory(): File {
        val extRoot = Environment.getExternalStorageDirectory()
        val publicDir = File(extRoot, StorageScanner.RECOVERED_ROOT_FOLDER)
        if (canWriteToDirectory(publicDir)) {
            return publicDir
        }
        // Fallback to app-specific external files dir if scoped storage prevents public root write
        return File(
            context.getExternalFilesDir(null) ?: context.filesDir,
            StorageScanner.RECOVERED_ROOT_FOLDER,
        ).apply { mkdirs() }
    }

    fun getStorageStats(): StorageStats {
        val dataDir = Environment.getDataDirectory()
        val statFs = StatFs(dataDir.path)
        val total = statFs.totalBytes
        val free = statFs.availableBytes
        val used = (total - free).coerceAtLeast(0L)

        val recoveredDir = getRecoveryRootDirectory()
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
            recoveredCount = recoveredCount,
            recoveredBytes = recoveredBytes,
        )
    }

    suspend fun recoverFiles(files: List<RecoverableFile>): RecoveryBatchResult =
        withContext(Dispatchers.IO) {
            if (files.isEmpty()) {
                return@withContext RecoveryBatchResult(0, 0, getRecoveryRootDirectory().absolutePath, emptyList())
            }

            val rootDir = getRecoveryRootDirectory()
            val canDirectWrite = canWriteToDirectory(rootDir)
            val scannedPaths = mutableListOf<String>()
            var succeeded = 0
            var failed = 0

            for (item in files) {
                coroutineContext.ensureActive()
                val categoryDir = File(rootDir, item.category.folderName).apply { mkdirs() }
                val okPath = if (canDirectWrite && categoryDir.exists()) {
                    recoverToDirectFile(item, categoryDir)
                } else {
                    recoverViaMediaStoreOrAppDir(item, categoryDir)
                }

                if (okPath != null) {
                    succeeded++
                    if (!okPath.startsWith("content://")) {
                        scannedPaths.add(okPath)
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

            RecoveryBatchResult(
                succeededCount = succeeded,
                failedCount = failed,
                destinationSummary = rootDir.absolutePath,
                recoveredPaths = scannedPaths,
            )
        }

    private fun recoverToDirectFile(item: RecoverableFile, categoryDir: File): String? {
        val targetFile = resolveCollisionFreeFile(categoryDir, ensureExtension(item.name, item.extension))
        return runCatching {
            openSourceStream(item)?.use { rawIn ->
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

    private fun recoverViaMediaStoreOrAppDir(item: RecoverableFile, fallbackDir: File): String? {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            val collection = when (item.category) {
                RecoveryCategory.IMAGES -> MediaStore.Images.Media.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY)
                RecoveryCategory.VIDEOS -> MediaStore.Video.Media.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY)
                RecoveryCategory.AUDIO -> MediaStore.Audio.Media.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY)
                RecoveryCategory.DOCUMENTS -> MediaStore.Downloads.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY)
            }
            val relativeDir = when (item.category) {
                RecoveryCategory.IMAGES -> "${Environment.DIRECTORY_PICTURES}/RecoveredFiles"
                RecoveryCategory.VIDEOS -> "${Environment.DIRECTORY_MOVIES}/RecoveredFiles"
                RecoveryCategory.AUDIO -> "${Environment.DIRECTORY_MUSIC}/RecoveredFiles"
                RecoveryCategory.DOCUMENTS -> "${Environment.DIRECTORY_DOWNLOADS}/RecoveredFiles"
            }
            val mime = FileSignature.fromExtension(item.extension)?.mimeType ?: "*/*"
            val values = ContentValues().apply {
                put(MediaStore.MediaColumns.DISPLAY_NAME, ensureExtension(item.name, item.extension))
                put(MediaStore.MediaColumns.MIME_TYPE, mime)
                put(MediaStore.MediaColumns.RELATIVE_PATH, relativeDir)
                put(MediaStore.MediaColumns.IS_PENDING, 1)
            }
            val insertedUri = runCatching {
                context.contentResolver.insert(collection, values)
            }.getOrNull()

            if (insertedUri != null) {
                val copied = runCatching {
                    openSourceStream(item)?.use { input ->
                        context.contentResolver.openOutputStream(insertedUri)?.use { output ->
                            input.copyTo(output, COPY_BUFFER_SIZE)
                        }
                    }
                    values.clear()
                    values.put(MediaStore.MediaColumns.IS_PENDING, 0)
                    context.contentResolver.update(insertedUri, values, null, null)
                    true
                }.getOrDefault(false)
                if (copied) return insertedUri.toString()
            }
        }
        return recoverToDirectFile(item, fallbackDir)
    }

    private fun openSourceStream(item: RecoverableFile) =
        File(item.path).takeIf { it.exists() && it.isFile && it.canRead() }?.let { FileInputStream(it) }
            ?: item.contentUriString?.let { context.contentResolver.openInputStream(Uri.parse(it)) }

    fun resolveCollisionFreeFile(directory: File, desiredName: String): File {
        directory.mkdirs()
        var candidate = File(directory, desiredName)
        if (!candidate.exists()) return candidate

        val dotIdx = desiredName.lastIndexOf('.')
        val base = if (dotIdx > 0) desiredName.substring(0, dotIdx) else desiredName
        val ext = if (dotIdx > 0) desiredName.substring(dotIdx) else ""
        var counter = 1
        while (candidate.exists()) {
            candidate = File(directory, "$base ($counter)$ext")
            counter++
        }
        return candidate
    }

    private fun ensureExtension(name: String, extension: String): String {
        val cleanName = name.ifBlank { "recovered_file" }
        return if (cleanName.contains('.')) cleanName else "$cleanName.$extension"
    }

    private fun canWriteToDirectory(dir: File): Boolean {
        return runCatching {
            if (!dir.exists()) dir.mkdirs()
            dir.exists() && dir.isDirectory && dir.canWrite()
        }.getOrDefault(false)
    }

    fun buildOpenIntent(item: RecoverableFile): Intent? {
        val uri = resolveShareableUri(item) ?: return null
        val mime = FileSignature.fromExtension(item.extension)?.mimeType ?: "*/*"
        return Intent(Intent.ACTION_VIEW).apply {
            setDataAndType(uri, mime)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
    }

    fun buildShareIntent(item: RecoverableFile): Intent? {
        val uri = resolveShareableUri(item) ?: return null
        val mime = FileSignature.fromExtension(item.extension)?.mimeType ?: "*/*"
        return Intent(Intent.ACTION_SEND).apply {
            type = mime
            putExtra(Intent.EXTRA_STREAM, uri)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
    }

    private fun resolveShareableUri(item: RecoverableFile): Uri? {
        val file = File(item.path)
        if (file.exists() && file.isFile) {
            return runCatching {
                FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", file)
            }.getOrNull()
        }
        return item.contentUriString?.let { Uri.parse(it) }
    }
}
