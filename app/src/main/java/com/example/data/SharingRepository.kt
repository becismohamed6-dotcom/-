package com.example.data

import com.example.model.HotspotStatus
import com.example.model.ItemSource
import com.example.model.ShareableItem
import com.example.model.SharingSessionState
import com.example.model.TransferEvent
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import java.util.UUID

object SharingRepository {
    private val _selectedFiles = MutableStateFlow<List<ShareableItem>>(emptyList())
    val selectedFiles: StateFlow<List<ShareableItem>> = _selectedFiles.asStateFlow()

    private val _sessionState = MutableStateFlow(SharingSessionState())
    val sessionState: StateFlow<SharingSessionState> = _sessionState.asStateFlow()

    fun addItems(items: List<ShareableItem>) {
        if (items.isEmpty()) return
        _selectedFiles.update { current ->
            val result = current.toMutableList()
            for (item in items) {
                val duplicate = result.any { existing ->
                    when {
                        existing.packageName != null && existing.packageName == item.packageName -> true
                        existing.source is ItemSource.ContentUri && item.source is ItemSource.ContentUri ->
                            existing.source.uri == item.source.uri
                        existing.source is ItemSource.LocalFile && item.source is ItemSource.LocalFile ->
                            existing.source.path == item.source.path
                        else -> false
                    }
                }
                if (!duplicate) {
                    result.add(item)
                }
            }
            result
        }
    }

    fun removeItem(itemId: String) {
        _selectedFiles.update { current -> current.filterNot { it.id == itemId } }
    }

    fun clearItems() {
        _selectedFiles.value = emptyList()
    }

    fun updateSession(transform: (SharingSessionState) -> SharingSessionState) {
        _sessionState.update(transform)
    }

    fun recordTransfer(fileName: String, clientIp: String, bytesSent: Long) {
        val event = TransferEvent(
            id = UUID.randomUUID().toString().take(8),
            fileName = fileName,
            clientIp = clientIp,
            bytesSent = bytesSent,
            timestampMs = System.currentTimeMillis(),
        )
        _sessionState.update { state ->
            state.copy(
                downloadCount = state.downloadCount + 1,
                recentTransfers = (listOf(event) + state.recentTransfers).take(25),
            )
        }
    }

    fun resetSession() {
        _sessionState.value = SharingSessionState(
            isSharing = false,
            hotspotStatus = HotspotStatus.Idle,
        )
    }
}
