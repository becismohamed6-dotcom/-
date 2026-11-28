package com.example.engine

import android.content.Context
import android.net.Uri
import android.os.Environment
import android.provider.MediaStore
import androidx.documentfile.provider.DocumentFile
import com.example.model.FileOrigin
import com.example.model.RecoverableFile
import com.example.model.RecoveryCategory
import com.example.model.ScanProgress
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import java.io.File
import java.util.Locale
import java.util.UUID
import kotlin.coroutines.coroutineContext

/**
 * Recursive No-Root Storage & Cache Scanner.
 * Scans shared storage, hidden dot-directories (e.g., .thumbnails, .trash, .Statuses),
 * app cache directories, MediaStore fallback, and optional SAF DocumentFile trees.
 */
class StorageScanner(private val context: Context) {

    companion object {
        const val RECOVERED_ROOT_FOLDER = "RecoveredFiles"
        private const val MAX_SCAN_DEPTH = 14
    }

    suspend fun scanStorage(
        targetCategory: RecoveryCategory? = null,
        safTreeUri: Uri? = null,
        onProgress: (ScanProgress) -> Unit,
    ): List<RecoverableFile> = withContext(Dispatchers.IO) {
        val discovered = LinkedHashMap<String, RecoverableFile>()
        val categoryCounts = RecoveryCategory.entries.associateWith { 0 }.toMutableMap()
        var inspectedCount = 0
        var hiddenHits = 0
        var lastEmitMs = 0L

        fun maybeEmit(path: String, phase: String, force: Boolean = false) {
            val now = System.currentTimeMillis()
            if (force || now - lastEmitMs >= 90L) {
                lastEmitMs = now
                onProgress(
                    ScanProgress(
                        isScanning = true,
                        phaseLabel = phase,
                        currentPath = path,
                        totalFilesInspected = inspectedCount,
                        hiddenOrCacheHits = hiddenHits,
                        categoryCounts = categoryCounts.toMap(),
                        targetCategory = targetCategory,
                    )
                )
            }
        }

        fun recordCandidate(candidate: RecoverableFile) {
            val dedupKey = candidate.contentUriString ?: candidate.path
            if (discovered.containsKey(dedupKey)) return
            discovered[dedupKey] = candidate
            categoryCounts[candidate.category] = (categoryCounts[candidate.category] ?: 0) + 1
            if (candidate.origin == FileOrigin.HIDDEN_FOLDER ||
                candidate.origin == FileOrigin.THUMBNAIL_CACHE ||
                candidate.origin == FileOrigin.APP_CACHE
            ) {
                hiddenHits++
            }
        }

        // 1. Scan direct filesystem roots (effective with MANAGE_EXTERNAL_STORAGE or legacy storage)
        val scanRoots = buildScanRoots()
        for ((rootDir, defaultOrigin) in scanRoots) {
            coroutineContext.ensureActive()
            if (!rootDir.exists() || !rootDir.canRead()) continue
            scanDirectoryRecursively(
                dir = rootDir,
                depth = 0,
                inheritedOrigin = defaultOrigin,
                targetCategory = targetCategory,
                onInspectFile = { file, origin ->
                    inspectedCount++
                    maybeEmit(file.absolutePath, "Scanning shared & hidden storage")
                    classifyFile(file, origin, targetCategory)?.let(::recordCandidate)
                },
                onEnterDir = { dir ->
                    coroutineContext.ensureActive()
                    maybeEmit(dir.absolutePath, "Traversing directories")
                },
            )
        }

        // 2. Scan SAF tree if user selected a folder in Limited SAF Mode
        if (safTreeUri != null) {
            coroutineContext.ensureActive()
            DocumentFile.fromTreeUri(context, safTreeUri)?.let { tree ->
                scanDocumentTree(
                    doc = tree,
                    depth = 0,
                    targetCategory = targetCategory,
                    onInspect = { doc ->
                        inspectedCount++
                        val name = doc.name ?: "unknown"
                        maybeEmit(name, "Scanning SAF folder")
                        classifyDocumentFile(doc, targetCategory)?.let(::recordCandidate)
                    },
                )
            }
        }

        // 3. Query MediaStore as supplemental source (important on Android 11+ when only media perms granted)
        coroutineContext.ensureActive()
        scanMediaStore(targetCategory) { item ->
            inspectedCount++
            maybeEmit(item.path, "Querying MediaStore index")
            recordCandidate(item)
        }

        val rawList = discovered.values.toList()
        maybeEmit("", "Computing SHA-256 hashes & verifying headers", force = true)

        val enriched = HashAndIntegrityAnalyzer.enrichFiles(context, rawList) { done, total ->
            maybeEmit(
                "Analyzed $done / $total files",
                "Computing SHA-256 & validating file integrity",
                force = done == total,
            )
        }

        onProgress(
            ScanProgress(
                isScanning = false,
                phaseLabel = "Scan complete",
                currentPath = "",
                totalFilesInspected = inspectedCount,
                hiddenOrCacheHits = hiddenHits,
                categoryCounts = categoryCounts.toMap(),
                targetCategory = targetCategory,
            )
        )

        enriched
    }

    private fun buildScanRoots(): List<Pair<File, FileOrigin>> {
        val roots = mutableListOf<Pair<File, FileOrigin>>()
        val externalStorage = Environment.getExternalStorageDirectory()
        if (externalStorage != null) {
            roots.add(externalStorage to FileOrigin.SHARED_STORAGE)
        }
        context.cacheDir?.let { roots.add(it to FileOrigin.APP_CACHE) }
        context.externalCacheDir?.let { roots.add(it to FileOrigin.APP_CACHE) }
        context.externalCacheDirs?.filterNotNull()?.forEach { dir ->
            if (roots.none { it.first.absolutePath == dir.absolutePath }) {
                roots.add(dir to FileOrigin.APP_CACHE)
            }
        }
        return roots
    }

    private suspend fun scanDirectoryRecursively(
        dir: File,
        depth: Int,
        inheritedOrigin: FileOrigin,
        targetCategory: RecoveryCategory?,
        onInspectFile: (File, FileOrigin) -> Unit,
        onEnterDir: suspend (File) -> Unit,
    ) {
        if (depth > MAX_SCAN_DEPTH) return
        val dirName = dir.name
        // Skip our own output directory and Android/data system protected loops if unreadable
        if (dirName == RECOVERED_ROOT_FOLDER) return
        if (dir.absolutePath.contains("/Android/data/") && !dir.canRead()) return

        onEnterDir(dir)

        val originForChildren = when {
            dirName.equals(".thumbnails", ignoreCase = true) -> FileOrigin.THUMBNAIL_CACHE
            dirName.startsWith(".") -> FileOrigin.HIDDEN_FOLDER
            dirName.contains("cache", ignoreCase = true) -> FileOrigin.APP_CACHE
            else -> inheritedOrigin
        }

        val children = dir.listFiles() ?: return
        for (child in children) {
            coroutineContext.ensureActive()
            if (child.isDirectory) {
                scanDirectoryRecursively(
                    dir = child,
                    depth = depth + 1,
                    inheritedOrigin = originForChildren,
                    targetCategory = targetCategory,
                    onInspectFile = onInspectFile,
                    onEnterDir = onEnterDir,
                )
            } else if (child.isFile && child.length() > 0L) {
                val fileOrigin = if (child.name.startsWith(".") && originForChildren == FileOrigin.SHARED_STORAGE) {
                    FileOrigin.HIDDEN_FOLDER
                } else {
                    originForChildren
                }
                onInspectFile(child, fileOrigin)
            }
        }
    }

    private suspend fun scanDocumentTree(
        doc: DocumentFile,
        depth: Int,
        targetCategory: RecoveryCategory?,
        onInspect: suspend (DocumentFile) -> Unit,
    ) {
        if (depth > MAX_SCAN_DEPTH) return
        val children = doc.listFiles()
        for (child in children) {
            coroutineContext.ensureActive()
            if (child.isDirectory) {
                if (child.name != RECOVERED_ROOT_FOLDER) {
                    scanDocumentTree(child, depth + 1, targetCategory, onInspect)
                }
            } else if (child.isFile && child.length() > 0L) {
                onInspect(child)
            }
        }
    }

    private fun classifyFile(
        file: File,
        origin: FileOrigin,
        targetCategory: RecoveryCategory?,
    ): RecoverableFile? {
        val ext = resolveExtension(file) ?: return null
        val category = FileSignature.categoryForExtension(ext) ?: return null
        if (targetCategory != null && category != targetCategory) return null

        return RecoverableFile(
            id = UUID.nameUUIDFromBytes(file.absolutePath.toByteArray()).toString(),
            name = file.name,
            path = file.absolutePath,
            category = category,
            extension = ext,
            sizeBytes = file.length(),
            lastModifiedMs = file.lastModified(),
            origin = origin,
        )
    }

    private fun classifyDocumentFile(
        doc: DocumentFile,
        targetCategory: RecoveryCategory?,
    ): RecoverableFile? {
        val name = doc.name ?: return null
        val ext = name.substringAfterLast('.', "").lowercase(Locale.ROOT)
        if (ext.isBlank()) return null
        val category = FileSignature.categoryForExtension(ext) ?: return null
        if (targetCategory != null && category != targetCategory) return null

        val origin = if (name.startsWith(".")) FileOrigin.HIDDEN_FOLDER else FileOrigin.SHARED_STORAGE
        return RecoverableFile(
            id = UUID.nameUUIDFromBytes(doc.uri.toString().toByteArray()).toString(),
            name = name,
            path = doc.uri.toString(),
            contentUriString = doc.uri.toString(),
            category = category,
            extension = ext,
            sizeBytes = doc.length(),
            lastModifiedMs = doc.lastModified(),
            origin = origin,
        )
    }

    /**
     * Resolves file extension by filename first, and falls back to reading Magic Bytes
     * for extensionless files in .thumbnails or cache folders.
     */
    private fun resolveExtension(file: File): String? {
        val rawExt = file.extension.lowercase(Locale.ROOT)
        if (rawExt.isNotBlank() && FileSignature.categoryForExtension(rawExt) != null) {
            return rawExt
        }
        // Check magic bytes on extensionless thumbnail/cache blobs
        if (file.length() >= 12L && file.canRead()) {
            val head = ByteArray(16)
            val read = runCatching {
                file.inputStream().use { it.read(head) }
            }.getOrDefault(0)
            if (read > 0) {
                for (sig in FileSignature.entries) {
                    if (sig.matchesHeaderAt(head, 0, read)) {
                        return sig.extension
                    }
                }
            }
        }
        return null
    }

    private suspend fun scanMediaStore(
        targetCategory: RecoveryCategory?,
        onCandidate: (RecoverableFile) -> Unit,
    ) {
        val queries = mutableListOf<Pair<Uri, RecoveryCategory>>()
        if (targetCategory == null || targetCategory == RecoveryCategory.IMAGES) {
            queries.add(MediaStore.Images.Media.EXTERNAL_CONTENT_URI to RecoveryCategory.IMAGES)
        }
        if (targetCategory == null || targetCategory == RecoveryCategory.VIDEOS) {
            queries.add(MediaStore.Video.Media.EXTERNAL_CONTENT_URI to RecoveryCategory.VIDEOS)
        }
        if (targetCategory == null || targetCategory == RecoveryCategory.AUDIO) {
            queries.add(MediaStore.Audio.Media.EXTERNAL_CONTENT_URI to RecoveryCategory.AUDIO)
        }

        val projection = arrayOf(
            MediaStore.MediaColumns._ID,
            MediaStore.MediaColumns.DISPLAY_NAME,
            MediaStore.MediaColumns.DATA,
            MediaStore.MediaColumns.SIZE,
            MediaStore.MediaColumns.DATE_MODIFIED,
        )

        for ((uri, category) in queries) {
            coroutineContext.ensureActive()
            runCatching {
                context.contentResolver.query(
                    uri,
                    projection,
                    null,
                    null,
                    "${MediaStore.MediaColumns.DATE_MODIFIED} DESC",
                )?.use { cursor ->
                    val idCol = cursor.getColumnIndex(MediaStore.MediaColumns._ID)
                    val nameCol = cursor.getColumnIndex(MediaStore.MediaColumns.DISPLAY_NAME)
                    val dataCol = cursor.getColumnIndex(MediaStore.MediaColumns.DATA)
                    val sizeCol = cursor.getColumnIndex(MediaStore.MediaColumns.SIZE)
                    val dateCol = cursor.getColumnIndex(MediaStore.MediaColumns.DATE_MODIFIED)

                    while (cursor.moveToNext()) {
                        coroutineContext.ensureActive()
                        val mediaId = if (idCol >= 0) cursor.getLong(idCol) else continue
                        val name = if (nameCol >= 0) cursor.getString(nameCol) ?: "media_$mediaId" else "media_$mediaId"
                        val dataPath = if (dataCol >= 0) cursor.getString(dataCol) ?: "" else ""
                        if (dataPath.contains("/$RECOVERED_ROOT_FOLDER/")) continue
                        val size = if (sizeCol >= 0) cursor.getLong(sizeCol) else 0L
                        if (size <= 0L) continue
                        val modifiedSec = if (dateCol >= 0) cursor.getLong(dateCol) else 0L
                        val ext = name.substringAfterLast('.', "").lowercase(Locale.ROOT).ifBlank {
                            when (category) {
                                RecoveryCategory.IMAGES -> "jpg"
                                RecoveryCategory.VIDEOS -> "mp4"
                                RecoveryCategory.AUDIO -> "mp3"
                                RecoveryCategory.DOCUMENTS -> "pdf"
                            }
                        }
                        val contentUri = Uri.withAppendedPath(uri, mediaId.toString()).toString()
                        val origin = when {
                            dataPath.contains(".thumbnails", ignoreCase = true) -> FileOrigin.THUMBNAIL_CACHE
                            dataPath.contains("/.") -> FileOrigin.HIDDEN_FOLDER
                            else -> FileOrigin.SHARED_STORAGE
                        }
                        onCandidate(
                            RecoverableFile(
                                id = UUID.nameUUIDFromBytes(contentUri.toByteArray()).toString(),
                                name = name,
                                path = dataPath.ifBlank { contentUri },
                                contentUriString = contentUri,
                                category = category,
                                extension = ext,
                                sizeBytes = size,
                                lastModifiedMs = modifiedSec * 1000L,
                                origin = origin,
                            )
                        )
                    }
                }
            }
        }
    }
}
