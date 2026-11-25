package com.example.ui

import android.app.Application
import android.net.Uri
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.data.FileResolver
import com.example.data.SharingRepository
import com.example.model.FileCategory
import com.example.model.InstalledAppInfo
import com.example.model.ShareableItem
import com.example.model.SharingSessionState
import com.example.network.HotspotController
import com.example.service.SharingForegroundService
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

data class SharingUiState(
    val selectedFiles: List<ShareableItem> = emptyList(),
    val session: SharingSessionState = SharingSessionState(),
    val installedApps: List<InstalledAppInfo> = emptyList(),
    val isLoadingApps: Boolean = false,
    val appSearchQuery: String = "",
    val showAppsSheet: Boolean = false,
    val showPermissionRationale: Boolean = false,
    val isAddingFiles: Boolean = false,
) {
    val totalSelectedBytes: Long
        get() = selectedFiles.sumOf { it.sizeBytes.coerceAtLeast(0L) }

    val filteredApps: List<InstalledAppInfo>
        get() = if (appSearchQuery.isBlank()) {
            installedApps
        } else {
            val q = appSearchQuery.trim().lowercase()
            installedApps.filter {
                it.appName.lowercase().contains(q) || it.packageName.lowercase().contains(q)
            }
        }
}

class SharingViewModel(application: Application) : AndroidViewModel(application) {

    private val hotspotController = HotspotController(application)

    private val installedApps = MutableStateFlow<List<InstalledAppInfo>>(emptyList())
    private val isLoadingApps = MutableStateFlow(false)
    private val appSearchQuery = MutableStateFlow("")
    private val showAppsSheet = MutableStateFlow(false)
    private val showPermissionRationale = MutableStateFlow(false)
    private val isAddingFiles = MutableStateFlow(false)

    val uiState: StateFlow<SharingUiState> = combine(
        SharingRepository.selectedFiles,
        SharingRepository.sessionState,
        installedApps,
        isLoadingApps,
        appSearchQuery,
        showAppsSheet,
        showPermissionRationale,
        isAddingFiles,
    ) { values ->
        @Suppress("UNCHECKED_CAST")
        SharingUiState(
            selectedFiles = values[0] as List<ShareableItem>,
            session = values[1] as SharingSessionState,
            installedApps = values[2] as List<InstalledAppInfo>,
            isLoadingApps = values[3] as Boolean,
            appSearchQuery = values[4] as String,
            showAppsSheet = values[5] as Boolean,
            showPermissionRationale = values[6] as Boolean,
            isAddingFiles = values[7] as Boolean,
        )
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5000),
        initialValue = SharingUiState(),
    )

    fun addPickedUris(uris: List<Uri>, suggestedCategory: FileCategory? = null) {
        if (uris.isEmpty()) return
        viewModelScope.launch {
            isAddingFiles.value = true
            val context = getApplication<Application>()
            val resolved = withContext(Dispatchers.IO) {
                uris.mapNotNull { uri ->
                    FileResolver.resolveUri(context, uri, suggestedCategory)
                }
            }
            SharingRepository.addItems(resolved)
            isAddingFiles.value = false
        }
    }

    fun openAppsPicker() {
        showAppsSheet.value = true
        if (installedApps.value.isEmpty() && !isLoadingApps.value) {
            viewModelScope.launch {
                isLoadingApps.value = true
                installedApps.value = FileResolver.loadInstalledApps(getApplication())
                isLoadingApps.value = false
            }
        }
    }

    fun closeAppsPicker() {
        showAppsSheet.value = false
    }

    fun updateAppSearchQuery(query: String) {
        appSearchQuery.value = query
    }

    fun addInstalledApps(selectedApps: List<InstalledAppInfo>) {
        val items = selectedApps.map { FileResolver.fromInstalledApp(it) }
        SharingRepository.addItems(items)
        showAppsSheet.value = false
    }

    fun removeFile(id: String) {
        SharingRepository.removeItem(id)
    }

    fun clearAllFiles() {
        SharingRepository.clearItems()
    }

    fun hasHotspotPermission(): Boolean = hotspotController.hasRequiredPermission()

    fun setShowPermissionRationale(show: Boolean) {
        showPermissionRationale.value = show
    }

    fun startSharingSession() {
        showPermissionRationale.value = false
        SharingForegroundService.start(getApplication())
    }

    fun retryHotspot() {
        SharingForegroundService.start(getApplication())
    }

    fun stopSharingSession() {
        SharingForegroundService.stop(getApplication())
    }
}
