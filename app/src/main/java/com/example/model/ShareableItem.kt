package com.example.model

import android.net.Uri

enum class FileCategory(val arabicLabel: String) {
    APP("تطبيق"),
    PHOTO("صورة"),
    VIDEO("فيديو"),
    AUDIO("موسيقى"),
    OTHER("ملف"),
}

sealed interface ItemSource {
    data class ContentUri(val uri: Uri) : ItemSource
    data class LocalFile(val path: String) : ItemSource
}

data class ShareableItem(
    val id: String,
    val name: String,
    val sizeBytes: Long,
    val mimeType: String,
    val category: FileCategory,
    val source: ItemSource,
    val packageName: String? = null,
    val versionName: String? = null,
)

data class InstalledAppInfo(
    val packageName: String,
    val appName: String,
    val versionName: String,
    val apkPath: String,
    val sizeBytes: Long,
)

data class TransferEvent(
    val id: String,
    val fileName: String,
    val clientIp: String,
    val bytesSent: Long,
    val timestampMs: Long,
)

sealed interface HotspotStatus {
    data object Idle : HotspotStatus
    data object Starting : HotspotStatus
    data class Active(
        val ssid: String,
        val password: String,
    ) : HotspotStatus

    data class UnavailableFallback(
        val reasonArabic: String,
    ) : HotspotStatus
}

data class SharingSessionState(
    val isSharing: Boolean = false,
    val hotspotStatus: HotspotStatus = HotspotStatus.Idle,
    val serverUrl: String = "",
    val alternativeUrls: List<String> = emptyList(),
    val port: Int = 8080,
    val downloadCount: Int = 0,
    val recentTransfers: List<TransferEvent> = emptyList(),
    val errorMessage: String? = null,
)
