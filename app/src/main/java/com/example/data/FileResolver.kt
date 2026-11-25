package com.example.data

import android.content.ContentResolver
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.provider.OpenableColumns
import android.webkit.MimeTypeMap
import com.example.model.FileCategory
import com.example.model.InstalledAppInfo
import com.example.model.ItemSource
import com.example.model.ShareableItem
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.util.UUID

object FileResolver {

    fun resolveUri(
        context: Context,
        uri: Uri,
        suggestedCategory: FileCategory? = null,
    ): ShareableItem? {
        val resolver = context.contentResolver
        var displayName: String? = null
        var sizeBytes = -1L

        runCatching {
            resolver.query(
                uri,
                arrayOf(OpenableColumns.DISPLAY_NAME, OpenableColumns.SIZE),
                null,
                null,
                null,
            )?.use { cursor ->
                if (cursor.moveToFirst()) {
                    val nameIdx = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                    val sizeIdx = cursor.getColumnIndex(OpenableColumns.SIZE)
                    if (nameIdx >= 0) displayName = cursor.getString(nameIdx)
                    if (sizeIdx >= 0 && !cursor.isNull(sizeIdx)) {
                        sizeBytes = cursor.getLong(sizeIdx)
                    }
                }
            }
        }

        if (sizeBytes < 0L) {
            sizeBytes = runCatching {
                resolver.openAssetFileDescriptor(uri, "r")?.use { it.length } ?: 0L
            }.getOrDefault(0L).coerceAtLeast(0L)
        }

        val detectedMime = resolver.getType(uri)
            ?: guessMimeFromName(displayName)
            ?: "application/octet-stream"

        val safeName = ensureExtension(
            name = displayName?.takeIf { it.isNotBlank() } ?: "file_${System.currentTimeMillis()}",
            mimeType = detectedMime,
        )

        val category = suggestedCategory ?: classifyMime(detectedMime, safeName)

        return ShareableItem(
            id = UUID.randomUUID().toString().take(8),
            name = safeName,
            sizeBytes = sizeBytes,
            mimeType = detectedMime,
            category = category,
            source = ItemSource.ContentUri(uri),
        )
    }

    fun fromInstalledApp(app: InstalledAppInfo): ShareableItem {
        val cleanAppName = app.appName
            .replace(Regex("[\\\\/:*?\"<>|]"), "_")
            .trim()
            .ifBlank { app.packageName }
        val versionPart = app.versionName.takeIf { it.isNotBlank() }?.let { "_v$it" } ?: ""
        val apkName = "${cleanAppName}${versionPart}.apk"

        return ShareableItem(
            id = "app_${app.packageName.hashCode().toUInt()}",
            name = apkName,
            sizeBytes = app.sizeBytes,
            mimeType = "application/vnd.android.package-archive",
            category = FileCategory.APP,
            source = ItemSource.LocalFile(app.apkPath),
            packageName = app.packageName,
            versionName = app.versionName,
        )
    }

    suspend fun loadInstalledApps(context: Context): List<InstalledAppInfo> =
        withContext(Dispatchers.IO) {
            val pm = context.packageManager
            val launcherIntent = Intent(Intent.ACTION_MAIN).apply {
                addCategory(Intent.CATEGORY_LAUNCHER)
            }
            val resolveInfos = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                pm.queryIntentActivities(
                    launcherIntent,
                    PackageManager.ResolveInfoFlags.of(0L),
                )
            } else {
                @Suppress("DEPRECATION")
                pm.queryIntentActivities(launcherIntent, 0)
            }

            val seenPackages = HashSet<String>()
            val apps = ArrayList<InstalledAppInfo>()

            for (resolveInfo in resolveInfos) {
                val activityInfo = resolveInfo.activityInfo ?: continue
                val appInfo = activityInfo.applicationInfo ?: continue
                val pkg = appInfo.packageName ?: continue
                if (!seenPackages.add(pkg)) continue

                val apkPath = appInfo.publicSourceDir ?: appInfo.sourceDir ?: continue
                val apkFile = File(apkPath)
                if (!apkFile.exists() || !apkFile.canRead()) continue

                val label = runCatching {
                    resolveInfo.loadLabel(pm)?.toString()
                }.getOrNull()?.takeIf { it.isNotBlank() } ?: pkg

                val pkgInfo = runCatching {
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                        pm.getPackageInfo(pkg, PackageManager.PackageInfoFlags.of(0L))
                    } else {
                        @Suppress("DEPRECATION")
                        pm.getPackageInfo(pkg, 0)
                    }
                }.getOrNull()

                val versionName = pkgInfo?.versionName ?: ""
                apps.add(
                    InstalledAppInfo(
                        packageName = pkg,
                        appName = label,
                        versionName = versionName,
                        apkPath = apkPath,
                        sizeBytes = apkFile.length(),
                    ),
                )
            }

            apps.sortedBy { it.appName.lowercase() }
        }

    fun openInputStream(contentResolver: ContentResolver, item: ShareableItem) =
        when (val src = item.source) {
            is ItemSource.ContentUri -> contentResolver.openInputStream(src.uri)
            is ItemSource.LocalFile -> File(src.path).takeIf { it.exists() }?.inputStream()
        }

    private fun classifyMime(mime: String, name: String): FileCategory {
        val lowerMime = mime.lowercase()
        val lowerName = name.lowercase()
        return when {
            lowerMime == "application/vnd.android.package-archive" || lowerName.endsWith(".apk") ->
                FileCategory.APP
            lowerMime.startsWith("image/") -> FileCategory.PHOTO
            lowerMime.startsWith("video/") -> FileCategory.VIDEO
            lowerMime.startsWith("audio/") -> FileCategory.AUDIO
            else -> FileCategory.OTHER
        }
    }

    private fun guessMimeFromName(name: String?): String? {
        if (name.isNullOrBlank()) return null
        val ext = name.substringAfterLast('.', "").lowercase()
        if (ext.isBlank()) return null
        return if (ext == "apk") {
            "application/vnd.android.package-archive"
        } else {
            MimeTypeMap.getSingleton().getMimeTypeFromExtension(ext)
        }
    }

    private fun ensureExtension(name: String, mimeType: String): String {
        if (name.contains('.') && name.substringAfterLast('.').length in 1..6) {
            return name
        }
        val ext = MimeTypeMap.getSingleton().getExtensionFromMimeType(mimeType)
        return if (!ext.isNullOrBlank()) "$name.$ext" else name
    }
}
