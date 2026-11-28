package com.example.trashguard

import android.content.Context
import android.media.MediaScannerConnection
import android.os.Environment
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.example.engine.FileSignature
import com.example.engine.HashAndIntegrityAnalyzer
import com.example.engine.RecoveryManager
import com.example.model.RecoveryCategory
import com.example.model.TrashVaultItem
import com.example.model.WatchedFolder
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.util.Locale
import java.util.UUID

private val Context.trashGuardDataStore by preferencesDataStore(name = "diskvault_trash_guard")

/**
 * Manages the Smart Recycle Bin & Trash Guard private app vault.
 * Maintains shadow backups of watched directories so deleted files are preserved
 * in [vaultDir] and can be restored on demand.
 */
class TrashGuardRepository(private val context: Context) {

    companion object {
        private val KEY_ENABLED = booleanPreferencesKey("trash_guard_enabled")
        private val KEY_FOLDERS = stringPreferencesKey("watched_folders_json")
        private const val MAX_SHADOW_FILE_BYTES = 25L * 1024L * 1024L
        private const val MAX_TOTAL_SHADOW_BYTES = 200L * 1024L * 1024L
        private val lock = Mutex()
    }

    private val shadowDir: File
        get() = File(context.filesDir, "trash_shadow").apply { mkdirs() }

    private val vaultDir: File
        get() = File(context.filesDir, "trash_vault").apply { mkdirs() }

    private val snapshotIndexFile: File
        get() = File(context.filesDir, "trash_snapshot_index.json")

    private val vaultIndexFile: File
        get() = File(context.filesDir, "trash_vault_index.json")

    val isEnabledFlow: Flow<Boolean> = context.trashGuardDataStore.data.map { prefs ->
        prefs[KEY_ENABLED] ?: true
    }

    val watchedFoldersFlow: Flow<List<WatchedFolder>> = context.trashGuardDataStore.data.map { prefs ->
        val raw = prefs[KEY_FOLDERS]
        if (raw.isNullOrBlank()) defaultWatchedFolders() else decodeFolders(raw)
    }

    suspend fun setEnabled(enabled: Boolean) {
        context.trashGuardDataStore.edit { prefs ->
            prefs[KEY_ENABLED] = enabled
        }
    }

    suspend fun setFolderEnabled(folderId: String, enabled: Boolean) {
        val updated = watchedFoldersFlow.first().map { folder ->
            if (folder.id == folderId) folder.copy(isEnabled = enabled) else folder
        }
        saveFolders(updated)
    }

    suspend fun addWatchedFolder(path: String, displayName: String? = null) {
        val cleanPath = path.trim()
        if (cleanPath.isBlank()) return
        val existing = watchedFoldersFlow.first()
        if (existing.any { it.path == cleanPath }) return
        val folder = WatchedFolder(
            id = UUID.nameUUIDFromBytes(cleanPath.toByteArray()).toString(),
            displayName = displayName ?: File(cleanPath).name.ifBlank { cleanPath },
            path = cleanPath,
            isEnabled = true,
        )
        saveFolders(existing + folder)
    }

    suspend fun removeWatchedFolder(folderId: String) {
        val updated = watchedFoldersFlow.first().filterNot { it.id == folderId }
        saveFolders(updated)
    }

    suspend fun getVaultItems(): List<TrashVaultItem> = withContext(Dispatchers.IO) {
        lock.withLock {
            readVaultIndexLocked().filter { File(it.vaultFilePath).exists() }
                .sortedByDescending { it.deletedAtMs }
        }
    }

    /**
     * Captures shadow backups for newly created/modified files and moves deleted files
     * into the permanent Trash Vault. Called periodically by WorkManager or manually.
     */
    suspend fun syncSnapshotsAndDetectDeletions(): List<TrashVaultItem> = withContext(Dispatchers.IO) {
        lock.withLock {
            val enabled = isEnabledFlow.first()
            val folders = watchedFoldersFlow.first()
            if (!enabled) return@withLock readVaultIndexLocked()

            val snapshotMap = readSnapshotIndexLocked().toMutableMap()
            val vaultList = readVaultIndexLocked().toMutableList()
            val updatedFolderCounts = mutableMapOf<String, Int>()
            var totalShadowBytes = shadowDir.listFiles()?.sumOf { it.length() } ?: 0L

            for (folder in folders) {
                if (!folder.isEnabled) continue
                val dir = File(folder.path)
                if (!dir.exists() || !dir.isDirectory || !dir.canRead()) continue

                val files = dir.listFiles()?.filter { it.isFile && !it.name.startsWith(".") } ?: emptyList()
                updatedFolderCounts[folder.id] = files.size
                val currentPaths = files.map { it.absolutePath }.toHashSet()

                // 1. Detect deletions for this folder
                val previousEntriesForFolder = snapshotMap.entries
                    .filter { it.value.folderPath == folder.path }
                    .toList()

                for ((origPath, meta) in previousEntriesForFolder) {
                    if (!currentPaths.contains(origPath)) {
                        val shadowFile = File(meta.shadowPath)
                        if (shadowFile.exists()) {
                            promoteShadowToVaultLocked(origPath, shadowFile, meta.sizeBytes, meta.sha256, vaultList)
                        }
                        snapshotMap.remove(origPath)
                    }
                }

                // 2. Snapshot current files into shadow storage
                for (file in files) {
                    if (file.length() <= 0L || file.length() > MAX_SHADOW_FILE_BYTES) continue
                    val existing = snapshotMap[file.absolutePath]
                    if (existing != null &&
                        existing.lastModifiedMs == file.lastModified() &&
                        existing.sizeBytes == file.length() &&
                        File(existing.shadowPath).exists()
                    ) {
                        continue
                    }

                    if (totalShadowBytes + file.length() > MAX_TOTAL_SHADOW_BYTES) {
                        continue
                    }

                    val shadowName = "${UUID.nameUUIDFromBytes(file.absolutePath.toByteArray())}.bak"
                    val shadowFile = File(shadowDir, shadowName)
                    val copied = runCatching {
                        file.inputStream().use { input ->
                            shadowFile.outputStream().use { output -> input.copyTo(output, 16 * 1024) }
                        }
                        true
                    }.getOrDefault(false)

                    if (copied) {
                        totalShadowBytes += shadowFile.length()
                        val hash = HashAndIntegrityAnalyzer.computeSha256(context, shadowFile).orEmpty()
                        snapshotMap[file.absolutePath] = SnapshotEntry(
                            folderPath = folder.path,
                            shadowPath = shadowFile.absolutePath,
                            sizeBytes = file.length(),
                            lastModifiedMs = file.lastModified(),
                            sha256 = hash,
                        )
                    }
                }
            }

            writeSnapshotIndexLocked(snapshotMap)
            writeVaultIndexLocked(vaultList)

            // Update tracked counts cleanly
            val refreshedFolders = folders.map { f ->
                updatedFolderCounts[f.id]?.let { count -> f.copy(trackedFileCount = count) } ?: f
            }
            saveFolders(refreshedFolders)

            vaultList.filter { File(it.vaultFilePath).exists() }.sortedByDescending { it.deletedAtMs }
        }
    }

    suspend fun handleObservedWrite(folderPath: String, file: File) = withContext(Dispatchers.IO) {
        if (!file.exists() || !file.isFile || file.name.startsWith(".")) return@withContext
        if (file.length() <= 0L || file.length() > MAX_SHADOW_FILE_BYTES) return@withContext
        lock.withLock {
            if (!isEnabledFlow.first()) return@withLock
            val snapshotMap = readSnapshotIndexLocked().toMutableMap()
            val shadowName = "${UUID.nameUUIDFromBytes(file.absolutePath.toByteArray())}.bak"
            val shadowFile = File(shadowDir, shadowName)
            val copied = runCatching {
                file.inputStream().use { input ->
                    shadowFile.outputStream().use { output -> input.copyTo(output, 16 * 1024) }
                }
                true
            }.getOrDefault(false)

            if (copied) {
                val hash = HashAndIntegrityAnalyzer.computeSha256(context, shadowFile).orEmpty()
                snapshotMap[file.absolutePath] = SnapshotEntry(
                    folderPath = folderPath,
                    shadowPath = shadowFile.absolutePath,
                    sizeBytes = file.length(),
                    lastModifiedMs = file.lastModified(),
                    sha256 = hash,
                )
                writeSnapshotIndexLocked(snapshotMap)
            }
        }
    }

    suspend fun handleObservedDelete(filePath: String) = withContext(Dispatchers.IO) {
        lock.withLock {
            if (!isEnabledFlow.first()) return@withLock
            val snapshotMap = readSnapshotIndexLocked().toMutableMap()
            val entry = snapshotMap.remove(filePath) ?: return@withLock
            val shadowFile = File(entry.shadowPath)
            if (shadowFile.exists()) {
                val vaultList = readVaultIndexLocked().toMutableList()
                promoteShadowToVaultLocked(filePath, shadowFile, entry.sizeBytes, entry.sha256, vaultList)
                writeVaultIndexLocked(vaultList)
            }
            writeSnapshotIndexLocked(snapshotMap)
        }
    }

    suspend fun restoreVaultItem(item: TrashVaultItem): String? = withContext(Dispatchers.IO) {
        val source = File(item.vaultFilePath)
        if (!source.exists()) return@withContext null

        val recoveryManager = RecoveryManager(context)
        val originalParent = File(item.originalPath).parentFile
        val targetDir = if (originalParent != null && (originalParent.exists() || originalParent.mkdirs()) && originalParent.canWrite()) {
            originalParent
        } else {
            File(recoveryManager.getRecoveryRootDirectory(), item.category.folderName).apply { mkdirs() }
        }

        val destination = recoveryManager.resolveCollisionFreeFile(targetDir, item.originalName)
        val ok = runCatching {
            source.inputStream().use { input ->
                destination.outputStream().use { output -> input.copyTo(output, 32 * 1024) }
            }
            true
        }.getOrDefault(false)

        if (ok) {
            MediaScannerConnection.scanFile(context, arrayOf(destination.absolutePath), null, null)
            deleteVaultItem(item)
            destination.absolutePath
        } else {
            null
        }
    }

    suspend fun deleteVaultItem(item: TrashVaultItem) = withContext(Dispatchers.IO) {
        lock.withLock {
            runCatching { File(item.vaultFilePath).delete() }
            val updated = readVaultIndexLocked().filterNot { it.id == item.id }
            writeVaultIndexLocked(updated)
        }
    }

    private fun promoteShadowToVaultLocked(
        originalPath: String,
        shadowFile: File,
        sizeBytes: Long,
        sha256: String,
        vaultList: MutableList<TrashVaultItem>,
    ) {
        val originalFile = File(originalPath)
        val name = originalFile.name.ifBlank { "deleted_file" }
        val ext = name.substringAfterLast('.', "").lowercase(Locale.ROOT)
        val category = FileSignature.categoryForExtension(ext) ?: RecoveryCategory.DOCUMENTS
        val id = UUID.randomUUID().toString()
        val vaultDest = File(vaultDir, "${id}_$name")
        val moved = shadowFile.renameTo(vaultDest) || runCatching {
            shadowFile.copyTo(vaultDest, overwrite = true)
            shadowFile.delete()
            true
        }.getOrDefault(false)

        if (moved) {
            vaultList.add(
                TrashVaultItem(
                    id = id,
                    originalName = name,
                    originalPath = originalPath,
                    vaultFilePath = vaultDest.absolutePath,
                    category = category,
                    extension = ext.ifBlank { "bin" },
                    sizeBytes = if (sizeBytes > 0L) sizeBytes else vaultDest.length(),
                    deletedAtMs = System.currentTimeMillis(),
                    sha256Hash = sha256,
                )
            )
        }
    }

    private suspend fun saveFolders(folders: List<WatchedFolder>) {
        context.trashGuardDataStore.edit { prefs ->
            prefs[KEY_FOLDERS] = encodeFolders(folders)
        }
    }

    private fun defaultWatchedFolders(): List<WatchedFolder> {
        val root = Environment.getExternalStorageDirectory()
        val candidates = listOf(
            "DCIM/Camera" to File(root, "DCIM/Camera"),
            "Download" to Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS),
            "Pictures" to Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_PICTURES),
        )
        return candidates.map { (label, file) ->
            WatchedFolder(
                id = UUID.nameUUIDFromBytes(file.absolutePath.toByteArray()).toString(),
                displayName = label,
                path = file.absolutePath,
                isEnabled = true,
            )
        }
    }

    private fun encodeFolders(folders: List<WatchedFolder>): String {
        val arr = JSONArray()
        folders.forEach { folder ->
            arr.put(
                JSONObject().apply {
                    put("id", folder.id)
                    put("displayName", folder.displayName)
                    put("path", folder.path)
                    put("isEnabled", folder.isEnabled)
                    put("trackedFileCount", folder.trackedFileCount)
                }
            )
        }
        return arr.toString()
    }

    private fun decodeFolders(raw: String): List<WatchedFolder> = runCatching {
        val arr = JSONArray(raw)
        List(arr.length()) { idx ->
            val obj = arr.getJSONObject(idx)
            WatchedFolder(
                id = obj.getString("id"),
                displayName = obj.getString("displayName"),
                path = obj.getString("path"),
                isEnabled = obj.optBoolean("isEnabled", true),
                trackedFileCount = obj.optInt("trackedFileCount", 0),
            )
        }
    }.getOrElse { defaultWatchedFolders() }

    private data class SnapshotEntry(
        val folderPath: String,
        val shadowPath: String,
        val sizeBytes: Long,
        val lastModifiedMs: Long,
        val sha256: String,
    )

    private fun readSnapshotIndexLocked(): Map<String, SnapshotEntry> {
        if (!snapshotIndexFile.exists()) return emptyMap()
        return runCatching {
            val obj = JSONObject(snapshotIndexFile.readText())
            val map = LinkedHashMap<String, SnapshotEntry>()
            val keys = obj.keys()
            while (keys.hasNext()) {
                val key = keys.next()
                val item = obj.getJSONObject(key)
                map[key] = SnapshotEntry(
                    folderPath = item.getString("folderPath"),
                    shadowPath = item.getString("shadowPath"),
                    sizeBytes = item.getLong("sizeBytes"),
                    lastModifiedMs = item.getLong("lastModifiedMs"),
                    sha256 = item.optString("sha256", ""),
                )
            }
            map
        }.getOrDefault(emptyMap())
    }

    private fun writeSnapshotIndexLocked(map: Map<String, SnapshotEntry>) {
        val root = JSONObject()
        map.forEach { (origPath, entry) ->
            root.put(
                origPath,
                JSONObject().apply {
                    put("folderPath", entry.folderPath)
                    put("shadowPath", entry.shadowPath)
                    put("sizeBytes", entry.sizeBytes)
                    put("lastModifiedMs", entry.lastModifiedMs)
                    put("sha256", entry.sha256)
                }
            )
        }
        snapshotIndexFile.writeText(root.toString())
    }

    private fun readVaultIndexLocked(): List<TrashVaultItem> {
        if (!vaultIndexFile.exists()) return emptyList()
        return runCatching {
            val arr = JSONArray(vaultIndexFile.readText())
            List(arr.length()) { idx ->
                val obj = arr.getJSONObject(idx)
                TrashVaultItem(
                    id = obj.getString("id"),
                    originalName = obj.getString("originalName"),
                    originalPath = obj.getString("originalPath"),
                    vaultFilePath = obj.getString("vaultFilePath"),
                    category = RecoveryCategory.valueOf(obj.getString("category")),
                    extension = obj.getString("extension"),
                    sizeBytes = obj.getLong("sizeBytes"),
                    deletedAtMs = obj.getLong("deletedAtMs"),
                    sha256Hash = obj.optString("sha256Hash", ""),
                )
            }
        }.getOrDefault(emptyList())
    }

    private fun writeVaultIndexLocked(items: List<TrashVaultItem>) {
        val arr = JSONArray()
        items.forEach { item ->
            arr.put(
                JSONObject().apply {
                    put("id", item.id)
                    put("originalName", item.originalName)
                    put("originalPath", item.originalPath)
                    put("vaultFilePath", item.vaultFilePath)
                    put("category", item.category.name)
                    put("extension", item.extension)
                    put("sizeBytes", item.sizeBytes)
                    put("deletedAtMs", item.deletedAtMs)
                    put("sha256Hash", item.sha256Hash)
                }
            )
        }
        vaultIndexFile.writeText(arr.toString())
    }
}
