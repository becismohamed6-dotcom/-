package com.example.trashguard

import android.os.Build
import android.os.FileObserver
import com.example.model.WatchedFolder
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import java.io.File

/**
 * Watches enabled user directories via Android [FileObserver] for real-time creation,
 * modification, and deletion events while the app is running, complementing [TrashGuardWorker].
 */
class TrashFolderObserverManager(
    private val repository: TrashGuardRepository,
    private val onVaultUpdated: () -> Unit,
) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val activeObservers = mutableListOf<FileObserver>()

    fun updateWatchedFolders(enabled: Boolean, folders: List<WatchedFolder>) {
        stopAll()
        if (!enabled) return

        for (folder in folders.filter { it.isEnabled }) {
            val dir = File(folder.path)
            if (!dir.exists() || !dir.isDirectory || !dir.canRead()) continue
            val observer = createObserver(dir)
            observer.startWatching()
            activeObservers.add(observer)
        }
    }

    fun stopAll() {
        activeObservers.forEach { runCatching { it.stopWatching() } }
        activeObservers.clear()
    }

    private fun createObserver(dir: File): FileObserver {
        val eventMask = FileObserver.CLOSE_WRITE or
            FileObserver.MOVED_TO or
            FileObserver.DELETE or
            FileObserver.MOVED_FROM

        val handler: (Int, String?) -> Unit = { event, relativePath ->
            if (!relativePath.isNullOrBlank() && !relativePath.startsWith(".")) {
                val fullPath = File(dir, relativePath).absolutePath
                val masked = event and FileObserver.ALL_EVENTS
                when {
                    (masked and (FileObserver.DELETE or FileObserver.MOVED_FROM)) != 0 -> {
                        scope.launch {
                            repository.handleObservedDelete(fullPath)
                            onVaultUpdated()
                        }
                    }
                    (masked and (FileObserver.CLOSE_WRITE or FileObserver.MOVED_TO)) != 0 -> {
                        scope.launch {
                            repository.handleObservedWrite(dir.absolutePath, File(fullPath))
                        }
                    }
                }
            }
        }

        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            object : FileObserver(dir, eventMask) {
                override fun onEvent(event: Int, path: String?) = handler(event, path)
            }
        } else {
            @Suppress("DEPRECATION")
            object : FileObserver(dir.absolutePath, eventMask) {
                override fun onEvent(event: Int, path: String?) = handler(event, path)
            }
        }
    }
}
