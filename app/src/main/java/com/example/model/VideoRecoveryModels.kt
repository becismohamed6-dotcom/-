package com.example.model

enum class SizeThresholdMode(
    val minBytes: Long,
    val arabicLabel: String,
) {
    BINARY_MIB(1024L * 1024L, "1 MiB صارم (> 1,048,576 بايت)"),
    DECIMAL_MB(1_000_000L, "1 MB عشري (> 1,000,000 بايت)");

    companion object {
        fun fromName(name: String?): SizeThresholdMode =
            entries.firstOrNull { it.name == name } ?: BINARY_MIB
    }
}

enum class VideoSortOption(val arabicLabel: String) {
    SIZE_DESC("الأكبر حجماً"),
    DATE_DESC("الأحدث تاريخاً"),
    TYPE_ASC("حسب الصيغة"),
    DURATION_DESC("الأطول مدة");

    companion object {
        fun fromName(name: String?): VideoSortOption =
            entries.firstOrNull { it.name == name } ?: SIZE_DESC
    }
}

enum class VideoFormatFilter(val arabicLabel: String, val extensions: Set<String>) {
    ALL("الكل", emptySet()),
    MP4("MP4", setOf("mp4")),
    MKV("MKV", setOf("mkv")),
    MOV_3GP("MOV / 3GP", setOf("mov", "3gp")),
    AVI_WEBM_FLV("AVI / WEBM / FLV", setOf("avi", "webm", "flv")),
}

enum class VideoOrigin(val arabicLabel: String) {
    SHARED_STORAGE("التخزين العام"),
    HIDDEN_FOLDER("مجلد مخفي"),
    THUMBNAIL_CACHE("مجلد مصغرات"),
    APP_CACHE("ذاكرة الكاش"),
    CARVED_IMAGE("نحت ثنائي"),
}

enum class VideoIntegrityStatus {
    VERIFIED,
    CORRUPTED,
    UNKNOWN,
}

data class RecoverableVideo(
    val id: String,
    val name: String,
    val path: String,
    val contentUriString: String? = null,
    val extension: String,
    val sizeBytes: Long,
    val lastModifiedMs: Long,
    val durationMs: Long = 0L,
    val width: Int = 0,
    val height: Int = 0,
    val origin: VideoOrigin = VideoOrigin.SHARED_STORAGE,
    val integrityStatus: VideoIntegrityStatus = VideoIntegrityStatus.UNKNOWN,
    val carvedOffsetBytes: Long? = null,
) {
    val sizeMegabytes: Double
        get() = sizeBytes / (1024.0 * 1024.0)

    val resolutionLabel: String
        get() = if (width > 0 && height > 0) "${width}x${height}" else ""
}

data class VideoScanProgress(
    val isScanning: Boolean = false,
    val phaseLabel: String = "",
    val currentPath: String = "",
    val totalFilesInspected: Int = 0,
    val skippedUnder1MbCount: Int = 0,
    val foundVideosCount: Int = 0,
    val hiddenOrCacheCount: Int = 0,
    val errorMessage: String? = null,
)

data class VideoCarveProgress(
    val isCarving: Boolean = false,
    val sourceDisplayName: String = "",
    val bytesScanned: Long = 0L,
    val totalBytes: Long = 0L,
    val carvedVideosCount: Int = 0,
    val discardedSmallCount: Int = 0,
    val currentSignature: String = "",
    val errorMessage: String? = null,
)

data class StorageStats(
    val totalBytes: Long = 0L,
    val usedBytes: Long = 0L,
    val freeBytes: Long = 0L,
    val recoveredVideosCount: Int = 0,
    val recoveredVideosBytes: Long = 0L,
) {
    val usedFraction: Float
        get() = if (totalBytes > 0L) (usedBytes.toFloat() / totalBytes.toFloat()).coerceIn(0f, 1f) else 0f
}

data class PermissionState(
    val hasAllFilesAccess: Boolean = false,
    val hasLegacyOrMediaVideo: Boolean = false,
    val isAndroid10Legacy: Boolean = false,
    val isAndroid11Plus: Boolean = false,
    val isAndroid13Plus: Boolean = false,
) {
    val hasAnyAccess: Boolean
        get() = hasAllFilesAccess || hasLegacyOrMediaVideo
}
