package com.example.engine

import android.content.Context
import android.net.Uri
import android.os.Environment
import android.provider.MediaStore
import androidx.documentfile.provider.DocumentFile
import com.example.model.RecoverableVideo
import com.example.model.VideoOrigin
import com.example.model.VideoScanProgress
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import java.io.File
import java.util.Locale
import java.util.UUID
import kotlin.coroutines.coroutineContext

/**
 * Recursive No-Root Video Storage & Cache Scanner.
 * Strictly filters for videos larger than [minSizeBytes] (default > 1 MB = 1,048,576 bytes),
 * inspecting shared storage, hidden dot-directories (e.g. .thumbnails, .trash),
 * app cache directories, MediaStore Video, and optional SAF trees.
 */
class StorageScanner(private val context: Context) {

    companion object {
        const val RECOVERED_VIDEOS_FOLDER = "RecoveredVideos"
        const val DEFAULT_MIN_VIDEO_BYTES = 1024L * 1024L // 1 MB strict filter
        private const val MAX_SCAN_DEPTH = 14
    }

    suspend fun scanVideos(
        minSizeBytes: Long = DEFAULT_MIN_VIDEO_BYTES,
        hiddenAndCacheOnly: Boolean = false,
        safTreeUri: Uri? = null,
        onProgress: (VideoScanProgress) -> Unit,
    ): List<RecoverableVideo> = withContext(Dispatchers.IO) {
        val discovered = LinkedHashMap<String, RecoverableVideo>()
        var inspectedCount = 0
        var skippedSmallCount = 0
        var hiddenOrCacheCount = 0
        var lastEmitMs = 0L

        fun maybeEmit(path: String, phase: String, force: Boolean = false) {
            val now = System.currentTimeMillis()
            if (force || now - lastEmitMs >= 90L) {
                lastEmitMs = now
                onProgress(
                    VideoScanProgress(
                        isScanning = true,
                        phaseLabel = phase,
                        currentPath = path,
                        totalFilesInspected = inspectedCount,
                        skippedUnder1MbCount = skippedSmallCount,
                        foundVideosCount = discovered.size,
                        hiddenOrCacheCount = hiddenOrCacheCount,
                    )
                )
            }
        }

        fun recordCandidate(candidate: RecoverableVideo) {
            if (candidate.sizeBytes <= minSizeBytes) {
                skippedSmallCount++
                return
            }
            val key = candidate.contentUriString ?: candidate.path
            if (discovered.containsKey(key)) return
            discovered[key] = candidate
            if (candidate.origin == VideoOrigin.HIDDEN_FOLDER ||
                candidate.origin == VideoOrigin.THUMBNAIL_CACHE ||
                candidate.origin == VideoOrigin.APP_CACHE
            ) {
                hiddenOrCacheCount++
            }
        }

        // 1. Direct filesystem recursive scan (uses requestLegacyExternalStorage on Android 10 & MANAGE_EXTERNAL_STORAGE on 11+)
        val roots = buildScanRoots()
        for ((rootDir, defaultOrigin) in roots) {
            coroutineContext.ensureActive()
            if (!rootDir.exists() || !rootDir.canRead()) continue
            traverseDirectory(
                dir = rootDir,
                depth = 0,
                inheritedOrigin = defaultOrigin,
                minSizeBytes = minSizeBytes,
                hiddenAndCacheOnly = hiddenAndCacheOnly,
                onInspectFile = { file, origin ->
                    inspectedCount++
                    maybeEmit(file.absolutePath, "فحص التخزين والمجلدات المخفية (+1MB)")
                    classifyVideoFile(file, origin, minSizeBytes)?.let(::recordCandidate)
                        ?: run {
                            if (file.length() in 1L..minSizeBytes &&
                                FileSignature.isSupportedVideoExtension(file.extension)
                            ) {
                                skippedSmallCount++
                            }
                        }
                },
                onEnterDir = { dir ->
                    coroutineContext.ensureActive()
                    maybeEmit(dir.absolutePath, "مسح المجلدات والملفات المؤقتة")
                },
            )
        }

        // 2. SAF tree scan if user granted a folder via Storage Access Framework
        if (safTreeUri != null && !hiddenAndCacheOnly) {
            coroutineContext.ensureActive()
            DocumentFile.fromTreeUri(context, safTreeUri)?.let { tree ->
                traverseDocumentTree(tree, 0) { doc ->
                    inspectedCount++
                    val name = doc.name ?: "video"
                    maybeEmit(name, "فحص مجلد SAF المختار")
                    classifyDocumentVideo(doc, minSizeBytes)?.let(::recordCandidate)
                        ?: run {
                            val ext = name.substringAfterLast('.', "")
                            if (doc.length() in 1L..minSizeBytes &&
                                FileSignature.isSupportedVideoExtension(ext)
                            ) {
                                skippedSmallCount++
                            }
                        }
                }
            }
        }

        // 3. MediaStore Video query (supplemental for scoped storage when full file access isn't enabled)
        if (!hiddenAndCacheOnly) {
            coroutineContext.ensureActive()
            queryMediaStoreVideos(minSizeBytes) { item ->
                inspectedCount++
                maybeEmit(item.path, "فحص فهرس MediaStore للفيديوهات")
                recordCandidate(item)
            }
        }

        val rawList = discovered.values.toList()
        maybeEmit("", "جاري استخراج المدة وفحص سلامة الفيديوهات…", force = true)

        val analyzed = VideoMetadataAnalyzer.analyzeVideos(context, rawList) { done, total ->
            maybeEmit(
                "$done / $total",
                "تحليل المدة والدقة وفحص الترويسة",
                force = done == total,
            )
        }

        onProgress(
            VideoScanProgress(
                isScanning = false,
                phaseLabel = "اكتمل الفحص",
                currentPath = "",
                totalFilesInspected = inspectedCount,
                skippedUnder1MbCount = skippedSmallCount,
                foundVideosCount = analyzed.size,
                hiddenOrCacheCount = hiddenOrCacheCount,
            )
        )

        analyzed
    }

    private fun buildScanRoots(): List<Pair<File, VideoOrigin>> {
        val roots = mutableListOf<Pair<File, VideoOrigin>>()
        Environment.getExternalStorageDirectory()?.let { ext ->
            roots.add(ext to VideoOrigin.SHARED_STORAGE)
        }
        context.cacheDir?.let { roots.add(it to VideoOrigin.APP_CACHE) }
        context.externalCacheDir?.let { roots.add(it to VideoOrigin.APP_CACHE) }
        context.externalCacheDirs?.filterNotNull()?.forEach { dir ->
            if (roots.none { it.first.absolutePath == dir.absolutePath }) {
                roots.add(dir to VideoOrigin.APP_CACHE)
            }
        }
        return roots
    }

    private suspend fun traverseDirectory(
        dir: File,
        depth: Int,
        inheritedOrigin: VideoOrigin,
        minSizeBytes: Long,
        hiddenAndCacheOnly: Boolean,
        onInspectFile: (File, VideoOrigin) -> Unit,
        onEnterDir: suspend (File) -> Unit,
    ) {
        if (depth > MAX_SCAN_DEPTH) return
        val dirName = dir.name
        if (dirName.equals(RECOVERED_VIDEOS_FOLDER, ignoreCase = true)) return
        if (dir.absolutePath.contains("/Android/data/") && !dir.canRead()) return

        onEnterDir(dir)

        val originForChildren = when {
            dirName.equals(".thumbnails", ignoreCase = true) -> VideoOrigin.THUMBNAIL_CACHE
            dirName.startsWith(".") -> VideoOrigin.HIDDEN_FOLDER
            dirName.contains("cache", ignoreCase = true) -> VideoOrigin.APP_CACHE
            else -> inheritedOrigin
        }

        val children = dir.listFiles() ?: return
        for (child in children) {
            coroutineContext.ensureActive()
            if (child.isDirectory) {
                traverseDirectory(
                    dir = child,
                    depth = depth + 1,
                    inheritedOrigin = originForChildren,
                    minSizeBytes = minSizeBytes,
                    hiddenAndCacheOnly = hiddenAndCacheOnly,
                    onInspectFile = onInspectFile,
                    onEnterDir = onEnterDir,
                )
            } else if (child.isFile && child.length() > 0L) {
                val fileOrigin = if (child.name.startsWith(".") && originForChildren == VideoOrigin.SHARED_STORAGE) {
                    VideoOrigin.HIDDEN_FOLDER
                } else {
                    originForChildren
                }
                if (hiddenAndCacheOnly && fileOrigin == VideoOrigin.SHARED_STORAGE) {
                    continue
                }
                onInspectFile(child, fileOrigin)
            }
        }
    }

    private suspend fun traverseDocumentTree(
        doc: DocumentFile,
        depth: Int,
        onInspect: suspend (DocumentFile) -> Unit,
    ) {
        if (depth > MAX_SCAN_DEPTH) return
        for (child in doc.listFiles()) {
            coroutineContext.ensureActive()
            if (child.isDirectory) {
                if (!child.name.equals(RECOVERED_VIDEOS_FOLDER, ignoreCase = true)) {
                    traverseDocumentTree(child, depth + 1, onInspect)
                }
            } else if (child.isFile && child.length() > 0L) {
                onInspect(child)
            }
        }
    }

    private fun classifyVideoFile(
        file: File,
        origin: VideoOrigin,
        minSizeBytes: Long,
    ): RecoverableVideo? {
        // Strict > 1 MB filter BEFORE inspecting headers for maximum scanning speed
        if (file.length() <= minSizeBytes) return null
        val ext = resolveVideoExtension(file) ?: return null
        return RecoverableVideo(
            id = UUID.nameUUIDFromBytes(file.absolutePath.toByteArray()).toString(),
            name = file.name,
            path = file.absolutePath,
            extension = ext,
            sizeBytes = file.length(),
            lastModifiedMs = file.lastModified(),
            origin = origin,
        )
    }

    private fun classifyDocumentVideo(
        doc: DocumentFile,
        minSizeBytes: Long,
    ): RecoverableVideo? {
        if (doc.length() <= minSizeBytes) return null
        val name = doc.name ?: return null
        val ext = name.substringAfterLast('.', "").lowercase(Locale.ROOT)
        if (!FileSignature.isSupportedVideoExtension(ext)) return null
        val origin = if (name.startsWith(".")) VideoOrigin.HIDDEN_FOLDER else VideoOrigin.SHARED_STORAGE
        return RecoverableVideo(
            id = UUID.nameUUIDFromBytes(doc.uri.toString().toByteArray()).toString(),
            name = name,
            path = doc.uri.toString(),
            contentUriString = doc.uri.toString(),
            extension = ext,
            sizeBytes = doc.length(),
            lastModifiedMs = doc.lastModified(),
            origin = origin,
        )
    }

    /**
     * Checks extension first, then falls back to inspecting Magic Bytes for extensionless
     * cached/hidden video blobs larger than 1 MB.
     */
    private fun resolveVideoExtension(file: File): String? {
        val rawExt = file.extension.lowercase(Locale.ROOT)
        if (FileSignature.isSupportedVideoExtension(rawExt)) return rawExt

        if (file.canRead()) {
            val head = ByteArray(64)
            val read = runCatching { file.inputStream().use { it.read(head) } }.getOrDefault(0)
            if (read >= 12) {
                for (sig in FileSignature.entries) {
                    if (sig.matchesHeaderAt(head, 0, read)) {
                        return sig.resolveExtensionFromHeader(head.copyOf(read))
                    }
                }
            }
        }
        return null
    }

    private suspend fun queryMediaStoreVideos(
        minSizeBytes: Long,
        onCandidate: (RecoverableVideo) -> Unit,
    ) {
        val projection = arrayOf(
            MediaStore.Video.Media._ID,
            MediaStore.Video.Media.DISPLAY_NAME,
            MediaStore.Video.Media.DATA,
            MediaStore.Video.Media.SIZE,
            MediaStore.Video.Media.DATE_MODIFIED,
            MediaStore.Video.Media.DURATION,
        )
        val selection = "${MediaStore.Video.Media.SIZE} > ?"
        val selectionArgs = arrayOf(minSizeBytes.toString())

        runCatching {
            context.contentResolver.query(
                MediaStore.Video.Media.EXTERNAL_CONTENT_URI,
                projection,
                selection,
                selectionArgs,
                "${MediaStore.Video.Media.SIZE} DESC",
            )?.use { cursor ->
                val idCol = cursor.getColumnIndex(MediaStore.Video.Media._ID)
                val nameCol = cursor.getColumnIndex(MediaStore.Video.Media.DISPLAY_NAME)
                val dataCol = cursor.getColumnIndex(MediaStore.Video.Media.DATA)
                val sizeCol = cursor.getColumnIndex(MediaStore.Video.Media.SIZE)
                val dateCol = cursor.getColumnIndex(MediaStore.Video.Media.DATE_MODIFIED)
                val durCol = cursor.getColumnIndex(MediaStore.Video.Media.DURATION)

                while (cursor.moveToNext()) {
                    coroutineContext.ensureActive()
                    val mediaId = if (idCol >= 0) cursor.getLong(idCol) else continue
                    val name = if (nameCol >= 0) cursor.getString(nameCol) ?: "video_$mediaId.mp4" else "video_$mediaId.mp4"
                    val dataPath = if (dataCol >= 0) cursor.getString(dataCol) ?: "" else ""
                    if (dataPath.contains("/$RECOVERED_VIDEOS_FOLDER/")) continue
                    val size = if (sizeCol >= 0) cursor.getLong(sizeCol) else 0L
                    if (size <= minSizeBytes) continue
                    val modifiedSec = if (dateCol >= 0) cursor.getLong(dateCol) else 0L
                    val durationMs = if (durCol >= 0) cursor.getLong(durCol) else 0L
                    val ext = name.substringAfterLast('.', "mp4").lowercase(Locale.ROOT)
                    if (!FileSignature.isSupportedVideoExtension(ext)) continue

                    val contentUri = Uri.withAppendedPath(
                        MediaStore.Video.Media.EXTERNAL_CONTENT_URI,
                        mediaId.toString(),
                    ).toString()

                    val origin = when {
                        dataPath.contains(".thumbnails", ignoreCase = true) -> VideoOrigin.THUMBNAIL_CACHE
                        dataPath.contains("/.") -> VideoOrigin.HIDDEN_FOLDER
                        else -> VideoOrigin.SHARED_STORAGE
                    }

                    onCandidate(
                        RecoverableVideo(
                            id = UUID.nameUUIDFromBytes(contentUri.toByteArray()).toString(),
                            name = name,
                            path = dataPath.ifBlank { contentUri },
                            contentUriString = contentUri,
                            extension = ext,
                            sizeBytes = size,
                            lastModifiedMs = modifiedSec * 1000L,
                            durationMs = durationMs,
                            origin = origin,
                        )
                    )
                }
            }
        }
    }
}
