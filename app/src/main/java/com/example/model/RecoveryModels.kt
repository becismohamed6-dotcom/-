package com.example.model

enum class RecoveryCategory(val label: String, val folderName: String) {
    IMAGES("Images", "Images"),
    VIDEOS("Videos", "Videos"),
    AUDIO("Audio", "Audio"),
    DOCUMENTS("Documents", "Documents"),
}

enum class FileOrigin(val badgeLabel: String) {
    SHARED_STORAGE("Storage"),
    HIDDEN_FOLDER("Hidden"),
    THUMBNAIL_CACHE(".thumbnails"),
    APP_CACHE("Cache"),
    CARVED_IMAGE("Carved"),
    TRASH_VAULT("Vault"),
}

enum class IntegrityStatus {
    VERIFIED,
    CORRUPTED,
    UNKNOWN,
}

enum class SortOption(val label: String) {
    DATE_DESC("Newest"),
    SIZE_DESC("Largest"),
    TYPE_ASC("Type"),
}

data class RecoverableFile(
    val id: String,
    val name: String,
    val path: String,
    val contentUriString: String? = null,
    val category: RecoveryCategory,
    val extension: String,
    val sizeBytes: Long,
    val lastModifiedMs: Long,
    val origin: FileOrigin,
    val integrityStatus: IntegrityStatus = IntegrityStatus.UNKNOWN,
    val sha256Hash: String? = null,
    val duplicateGroupId: String? = null,
    val duplicateCount: Int = 1,
    val carvedOffsetBytes: Long? = null,
)

data class ScanProgress(
    val isScanning: Boolean = false,
    val phaseLabel: String = "",
    val currentPath: String = "",
    val totalFilesInspected: Int = 0,
    val hiddenOrCacheHits: Int = 0,
    val categoryCounts: Map<RecoveryCategory, Int> = emptyMap(),
    val targetCategory: RecoveryCategory? = null,
    val errorMessage: String? = null,
)

data class CarveProgress(
    val isCarving: Boolean = false,
    val sourceDisplayName: String = "",
    val bytesScanned: Long = 0L,
    val totalBytes: Long = 0L,
    val carvedCount: Int = 0,
    val currentSignature: String = "",
    val errorMessage: String? = null,
)

data class StorageStats(
    val totalBytes: Long = 0L,
    val usedBytes: Long = 0L,
    val freeBytes: Long = 0L,
    val recoveredCount: Int = 0,
    val recoveredBytes: Long = 0L,
) {
    val usedFraction: Float
        get() = if (totalBytes > 0L) (usedBytes.toFloat() / totalBytes.toFloat()).coerceIn(0f, 1f) else 0f
}

data class WatchedFolder(
    val id: String,
    val displayName: String,
    val path: String,
    val isEnabled: Boolean = true,
    val trackedFileCount: Int = 0,
)

data class TrashVaultItem(
    val id: String,
    val originalName: String,
    val originalPath: String,
    val vaultFilePath: String,
    val category: RecoveryCategory,
    val extension: String,
    val sizeBytes: Long,
    val deletedAtMs: Long,
    val sha256Hash: String,
)

data class PermissionState(
    val hasAllFilesAccess: Boolean = false,
    val hasLegacyOrMediaStorage: Boolean = false,
    val isAndroid11Plus: Boolean = false,
    val isAndroid13Plus: Boolean = false,
) {
    val hasAnyAccess: Boolean
        get() = hasAllFilesAccess || hasLegacyOrMediaStorage
}
