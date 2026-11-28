package com.example.engine

import android.content.Context
import android.net.Uri
import com.example.model.IntegrityStatus
import com.example.model.RecoverableFile
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import java.io.BufferedInputStream
import java.io.File
import java.io.FileInputStream
import java.security.MessageDigest
import kotlin.coroutines.coroutineContext

/**
 * Computes streaming SHA-256 digests using 32 KB buffers (safe against OutOfMemoryError),
 * validates file headers/footers to flag corrupted items, and groups exact duplicates.
 */
object HashAndIntegrityAnalyzer {

    private const val BUFFER_SIZE = 32 * 1024

    suspend fun enrichFiles(
        context: Context,
        files: List<RecoverableFile>,
        onProgress: ((Int, Int) -> Unit)? = null,
    ): List<RecoverableFile> = withContext(Dispatchers.IO) {
        val analyzed = ArrayList<RecoverableFile>(files.size)
        val total = files.size

        for ((index, item) in files.withIndex()) {
            coroutineContext.ensureActive()
            val hash = computeSha256(context, item)
            val integrity = validateIntegrity(context, item)
            analyzed.add(
                item.copy(
                    sha256Hash = hash,
                    integrityStatus = integrity,
                )
            )
            if (index % 15 == 0 || index == total - 1) {
                onProgress?.invoke(index + 1, total)
            }
        }

        // Group exact duplicates by non-null SHA-256 hash when file size > 0
        val hashCounts = analyzed
            .filter { !it.sha256Hash.isNullOrBlank() && it.sizeBytes > 0L }
            .groupingBy { it.sha256Hash!! }
            .eachCount()

        analyzed.map { item ->
            val hash = item.sha256Hash
            val count = if (hash != null) hashCounts[hash] ?: 1 else 1
            if (count > 1) {
                item.copy(
                    duplicateGroupId = hash?.take(12),
                    duplicateCount = count,
                )
            } else {
                item
            }
        }
    }

    fun computeSha256(context: Context, file: File): String? {
        if (!file.exists() || !file.isFile || !file.canRead()) return null
        return runCatching {
            val digest = MessageDigest.getInstance("SHA-256")
            val buffer = ByteArray(BUFFER_SIZE)
            BufferedInputStream(FileInputStream(file), BUFFER_SIZE).use { input ->
                while (true) {
                    val read = input.read(buffer)
                    if (read <= 0) break
                    digest.update(buffer, 0, read)
                }
            }
            digest.digest().joinToString("") { "%02x".format(it) }
        }.getOrNull()
    }

    private fun computeSha256(context: Context, item: RecoverableFile): String? {
        val file = File(item.path)
        if (file.exists() && file.isFile && file.canRead()) {
            return computeSha256(context, file)
        }
        val uriStr = item.contentUriString ?: return null
        return runCatching {
            val digest = MessageDigest.getInstance("SHA-256")
            val buffer = ByteArray(BUFFER_SIZE)
            context.contentResolver.openInputStream(Uri.parse(uriStr))?.use { raw ->
                BufferedInputStream(raw, BUFFER_SIZE).use { input ->
                    while (true) {
                        val read = input.read(buffer)
                        if (read <= 0) break
                        digest.update(buffer, 0, read)
                    }
                }
            } ?: return null
            digest.digest().joinToString("") { "%02x".format(it) }
        }.getOrNull()
    }

    private fun validateIntegrity(context: Context, item: RecoverableFile): IntegrityStatus {
        val file = File(item.path)
        if (file.exists() && file.isFile && file.canRead()) {
            return if (FileSignature.validateFileStructure(file, item.extension)) {
                IntegrityStatus.VERIFIED
            } else {
                IntegrityStatus.CORRUPTED
            }
        }
        val uriStr = item.contentUriString ?: return IntegrityStatus.UNKNOWN
        return runCatching {
            val sig = FileSignature.fromExtension(item.extension) ?: return IntegrityStatus.UNKNOWN
            context.contentResolver.openInputStream(Uri.parse(uriStr))?.use { input ->
                val head = ByteArray(64)
                val read = input.read(head)
                if (read <= 0) return@use IntegrityStatus.CORRUPTED
                if (sig.matchesHeaderAt(head, 0, read)) IntegrityStatus.VERIFIED else IntegrityStatus.CORRUPTED
            } ?: IntegrityStatus.UNKNOWN
        }.getOrDefault(IntegrityStatus.UNKNOWN)
    }
}
