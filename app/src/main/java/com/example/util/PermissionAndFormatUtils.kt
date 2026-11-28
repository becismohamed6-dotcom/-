package com.example.util

import android.Manifest
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.DocumentsContract
import android.provider.Settings
import androidx.core.content.ContextCompat
import com.example.model.PermissionState
import java.text.DateFormat
import java.util.Date
import java.util.Locale

object PermissionHelper {

    fun checkPermissionState(context: Context): PermissionState {
        val isAndroid11Plus = Build.VERSION.SDK_INT >= Build.VERSION_CODES.R
        val isAndroid13Plus = Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU

        val hasAllFiles = if (isAndroid11Plus) {
            Environment.isExternalStorageManager()
        } else {
            hasLegacyStoragePermission(context)
        }

        val hasLegacyOrMedia = if (isAndroid13Plus) {
            hasPermission(context, Manifest.permission.READ_MEDIA_IMAGES) ||
                hasPermission(context, Manifest.permission.READ_MEDIA_VIDEO) ||
                hasPermission(context, Manifest.permission.READ_MEDIA_AUDIO)
        } else {
            hasLegacyStoragePermission(context)
        }

        return PermissionState(
            hasAllFilesAccess = hasAllFiles,
            hasLegacyOrMediaStorage = hasLegacyOrMedia,
            isAndroid11Plus = isAndroid11Plus,
            isAndroid13Plus = isAndroid13Plus,
        )
    }

    fun requiredRuntimePermissions(): Array<String> {
        return when {
            Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU -> arrayOf(
                Manifest.permission.READ_MEDIA_IMAGES,
                Manifest.permission.READ_MEDIA_VIDEO,
                Manifest.permission.READ_MEDIA_AUDIO,
            )
            Build.VERSION.SDK_INT <= Build.VERSION_CODES.P -> arrayOf(
                Manifest.permission.READ_EXTERNAL_STORAGE,
                Manifest.permission.WRITE_EXTERNAL_STORAGE,
            )
            else -> arrayOf(Manifest.permission.READ_EXTERNAL_STORAGE)
        }
    }

    fun buildAllFilesAccessIntent(context: Context): Intent {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            Intent(Settings.ACTION_MANAGE_APP_ALL_FILES_ACCESS_PERMISSION).apply {
                data = Uri.parse("package:${context.packageName}")
            }
        } else {
            Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS).apply {
                data = Uri.parse("package:${context.packageName}")
            }
        }
    }

    private fun hasLegacyStoragePermission(context: Context): Boolean {
        val readOk = hasPermission(context, Manifest.permission.READ_EXTERNAL_STORAGE)
        val writeOk = if (Build.VERSION.SDK_INT <= Build.VERSION_CODES.P) {
            hasPermission(context, Manifest.permission.WRITE_EXTERNAL_STORAGE)
        } else {
            true
        }
        return readOk && writeOk
    }

    private fun hasPermission(context: Context, permission: String): Boolean {
        return ContextCompat.checkSelfPermission(context, permission) == PackageManager.PERMISSION_GRANTED
    }
}

object FormatUtils {
    fun formatBytes(bytes: Long): String {
        if (bytes <= 0L) return "0 B"
        val units = arrayOf("B", "KB", "MB", "GB", "TB")
        var value = bytes.toDouble()
        var unitIdx = 0
        while (value >= 1024.0 && unitIdx < units.lastIndex) {
            value /= 1024.0
            unitIdx++
        }
        return if (unitIdx == 0) {
            "${bytes} B"
        } else {
            String.format(Locale.US, "%.1f %s", value, units[unitIdx])
        }
    }

    fun formatDate(timestampMs: Long): String {
        if (timestampMs <= 0L) return "Unknown date"
        return DateFormat.getDateTimeInstance(DateFormat.MEDIUM, DateFormat.SHORT)
            .format(Date(timestampMs))
    }

    fun formatHexOffset(offsetBytes: Long): String {
        return "0x%08X".format(offsetBytes)
    }

    /**
     * Resolves a primary-storage SAF tree URI (e.g., `primary:DCIM/Camera`) into a filesystem path
     * when direct file access is available.
     */
    fun resolveTreeUriToPath(uri: Uri): String? {
        return runCatching {
            val docId = DocumentsContract.getTreeDocumentId(uri)
            val parts = docId.split(":")
            if (parts.size == 2 && parts[0].equals("primary", ignoreCase = true)) {
                val root = Environment.getExternalStorageDirectory().absolutePath
                if (parts[1].isBlank()) root else "$root/${parts[1]}"
            } else {
                null
            }
        }.getOrNull()
    }
}
