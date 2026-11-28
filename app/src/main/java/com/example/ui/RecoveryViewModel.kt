package com.example.ui

import android.app.Application
import android.net.Uri
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.engine.FileCarverEngine
import com.example.engine.FileSignature
import com.example.engine.RecoveryManager
import com.example.engine.StorageScanner
import com.example.model.CarveProgress
import com.example.model.IntegrityStatus
import com.example.model.PermissionState
import com.example.model.RecoverableFile
import com.example.model.RecoveryCategory
import com.example.model.ScanProgress
import com.example.model.SortOption
import com.example.model.StorageStats
import com.example.model.TrashVaultItem
import com.example.model.WatchedFolder
import com.example.trashguard.TrashFolderObserverManager
import com.example.trashguard.TrashGuardRepository
import com.example.trashguard.TrashGuardWorker
import com.example.util.FormatUtils
import com.example.util.PermissionHelper
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.io.File

data class RecoveryUiState(
    val permissionState: PermissionState = PermissionState(),
    val onboardingDismissed: Boolean = false,
    val storageStats: StorageStats = StorageStats(),
    val scanProgress: ScanProgress = ScanProgress(),
    val allScannedFiles: List<RecoverableFile> = emptyList(),
    val selectedFilter: RecoveryCategory? = null,
    val sortOption: SortOption = SortOption.DATE_DESC,
    val hideDuplicates: Boolean = false,
    val hideCorrupted: Boolean = false,
    val selectedIds: Set<String> = emptySet(),
    val previewFile: RecoverableFile? = null,
    val isRecovering: Boolean = false,
    val safScanTreeUri: Uri? = null,
    // Binary Carving State
    val carveProgress: CarveProgress = CarveProgress(),
    val carvedFiles: List<RecoverableFile> = emptyList(),
    val selectedCarveSignatures: Set<FileSignature> = setOf(
        FileSignature.JPEG,
        FileSignature.PNG,
        FileSignature.WEBP,
        FileSignature.PDF,
        FileSignature.ZIP_DOCX,
        FileSignature.WAV,
    ),
    val selectedCarvedIds: Set<String> = emptySet(),
    // Trash Guard / Recycle Bin State
    val trashGuardEnabled: Boolean = true,
    val watchedFolders: List<WatchedFolder> = emptyList(),
    val vaultItems: List<TrashVaultItem> = emptyList(),
    val isSyncingTrash: Boolean = false,
) {
    val filteredResults: List<RecoverableFile>
        get() {
            val seenDuplicateHashes = HashSet<String>()
            val base = allScannedFiles.filter { item ->
                if (selectedFilter != null && item.category != selectedFilter) return@filter false
                if (hideCorrupted && item.integrityStatus == IntegrityStatus.CORRUPTED) return@filter false
                if (hideDuplicates && item.duplicateCount > 1 && !item.sha256Hash.isNullOrBlank()) {
                    if (!seenDuplicateHashes.add(item.sha256Hash)) return@filter false
                }
                true
            }
            return when (sortOption) {
                SortOption.DATE_DESC -> base.sortedByDescending { it.lastModifiedMs }
                SortOption.SIZE_DESC -> base.sortedByDescending { it.sizeBytes }
                SortOption.TYPE_ASC -> base.sortedBy { it.extension }
            }
        }

    val duplicateCount: Int
        get() {
            val seen = HashSet<String>()
            var dups = 0
            allScannedFiles.forEach { item ->
                val hash = item.sha256Hash
                if (item.duplicateCount > 1 && !hash.isNullOrBlank()) {
                    if (!seen.add(hash)) dups++
                }
            }
            return dups
        }

    val corruptedCount: Int
        get() = allScannedFiles.count { it.integrityStatus == IntegrityStatus.CORRUPTED }
}

sealed interface RecoveryEvent {
    data class ShowMessage(val message: String) : RecoveryEvent
    data object NavigateToResults : RecoveryEvent
}

class RecoveryViewModel(application: Application) : AndroidViewModel(application) {

    private val storageScanner = StorageScanner(application)
    private val fileCarver = FileCarverEngine(application)
    private val recoveryManager = RecoveryManager(application)
    private val trashRepository = TrashGuardRepository(application)

    private val _uiState = MutableStateFlow(RecoveryUiState())
    val uiState: StateFlow<RecoveryUiState> = _uiState.asStateFlow()

    private val _events = MutableSharedFlow<RecoveryEvent>(extraBufferCapacity = 8)
    val events: SharedFlow<RecoveryEvent> = _events.asSharedFlow()

    private var scanJob: Job? = null
    private var carveJob: Job? = null

    private val observerManager = TrashFolderObserverManager(
        repository = trashRepository,
        onVaultUpdated = { refreshVaultItems() },
    )

    init {
        refreshPermissionsAndStorage()
        observeTrashGuard()
        refreshVaultItems()
    }

    fun refreshPermissionsAndStorage() {
        val context = getApplication<Application>()
        val perms = PermissionHelper.checkPermissionState(context)
        val stats = recoveryManager.getStorageStats()
        _uiState.update { state ->
            state.copy(
                permissionState = perms,
                onboardingDismissed = state.onboardingDismissed || perms.hasAnyAccess,
                storageStats = stats,
            )
        }
    }

    fun continueWithLimitedMode(safUri: Uri? = null) {
        _uiState.update {
            it.copy(
                onboardingDismissed = true,
                safScanTreeUri = safUri ?: it.safScanTreeUri,
            )
        }
    }

    fun setSafScanTreeUri(uri: Uri) {
        _uiState.update { it.copy(safScanTreeUri = uri, onboardingDismissed = true) }
        _events.tryEmit(RecoveryEvent.ShowMessage("SAF folder connected for scanning"))
    }

    fun startScan(targetCategory: RecoveryCategory? = null) {
        if (scanJob?.isActive == true) return
        val safUri = _uiState.value.safScanTreeUri
        _uiState.update {
            it.copy(
                selectedFilter = targetCategory,
                selectedIds = emptySet(),
                scanProgress = ScanProgress(
                    isScanning = true,
                    phaseLabel = "Initializing forensic scanner…",
                    targetCategory = targetCategory,
                ),
            )
        }

        scanJob = viewModelScope.launch {
            try {
                val results = storageScanner.scanStorage(
                    targetCategory = targetCategory,
                    safTreeUri = safUri,
                ) { progress ->
                    _uiState.update { it.copy(scanProgress = progress) }
                }
                _uiState.update {
                    it.copy(
                        allScannedFiles = results,
                        scanProgress = it.scanProgress.copy(isScanning = false),
                    )
                }
                _events.emit(RecoveryEvent.NavigateToResults)
            } catch (_: CancellationException) {
                _uiState.update {
                    it.copy(
                        scanProgress = it.scanProgress.copy(
                            isScanning = false,
                            phaseLabel = "Scan cancelled",
                        ),
                    )
                }
            } catch (t: Throwable) {
                _uiState.update {
                    it.copy(
                        scanProgress = it.scanProgress.copy(
                            isScanning = false,
                            errorMessage = t.message ?: "Scan error",
                        ),
                    )
                }
                _events.emit(RecoveryEvent.ShowMessage("Scan interrupted: ${t.localizedMessage ?: "Permission denied"}"))
            }
        }
    }

    fun cancelScan() {
        scanJob?.cancel()
        scanJob = null
        _uiState.update {
            it.copy(scanProgress = it.scanProgress.copy(isScanning = false))
        }
    }

    fun setFilterCategory(category: RecoveryCategory?) {
        _uiState.update { it.copy(selectedFilter = category) }
    }

    fun setSortOption(option: SortOption) {
        _uiState.update { it.copy(sortOption = option) }
    }

    fun toggleHideDuplicates() {
        _uiState.update { it.copy(hideDuplicates = !it.hideDuplicates) }
    }

    fun toggleHideCorrupted() {
        _uiState.update { it.copy(hideCorrupted = !it.hideCorrupted) }
    }

    fun toggleSelection(fileId: String) {
        _uiState.update { state ->
            val next = if (fileId in state.selectedIds) {
                state.selectedIds - fileId
            } else {
                state.selectedIds + fileId
            }
            state.copy(selectedIds = next)
        }
    }

    fun selectAllFiltered() {
        _uiState.update { state ->
            val ids = state.filteredResults.map { it.id }.toSet()
            state.copy(selectedIds = ids)
        }
    }

    fun clearSelection() {
        _uiState.update { it.copy(selectedIds = emptySet()) }
    }

    fun openPreview(file: RecoverableFile?) {
        _uiState.update { it.copy(previewFile = file) }
    }

    fun recoverSelectedFiles() {
        val state = _uiState.value
        val targets = state.allScannedFiles.filter { it.id in state.selectedIds }
        recoverBatch(targets)
    }

    fun recoverSingleFile(file: RecoverableFile) {
        recoverBatch(listOf(file))
    }

    private fun recoverBatch(targets: List<RecoverableFile>) {
        if (targets.isEmpty() || _uiState.value.isRecovering) return
        _uiState.update { it.copy(isRecovering = true) }
        viewModelScope.launch {
            val result = recoveryManager.recoverFiles(targets)
            val updatedStats = recoveryManager.getStorageStats()
            _uiState.update {
                it.copy(
                    isRecovering = false,
                    selectedIds = emptySet(),
                    previewFile = null,
                    storageStats = updatedStats,
                )
            }
            val msg = if (result.failedCount == 0) {
                "Recovered ${result.succeededCount} file(s) to ${result.destinationSummary}"
            } else {
                "Recovered ${result.succeededCount} file(s), ${result.failedCount} failed"
            }
            _events.emit(RecoveryEvent.ShowMessage(msg))
        }
    }

    // --- Binary File Carving ---

    fun toggleCarveSignature(signature: FileSignature) {
        _uiState.update { state ->
            val next = if (signature in state.selectedCarveSignatures) {
                state.selectedCarveSignatures - signature
            } else {
                state.selectedCarveSignatures + signature
            }
            state.copy(selectedCarveSignatures = next)
        }
    }

    fun startCarvingFromUri(uri: Uri) {
        if (carveJob?.isActive == true) return
        val signatures = _uiState.value.selectedCarveSignatures
        if (signatures.isEmpty()) {
            _events.tryEmit(RecoveryEvent.ShowMessage("Select at least one magic-byte signature first"))
            return
        }
        _uiState.update {
            it.copy(
                carvedFiles = emptyList(),
                selectedCarvedIds = emptySet(),
                carveProgress = CarveProgress(isCarving = true, currentSignature = "Opening stream…"),
            )
        }
        carveJob = viewModelScope.launch {
            try {
                val carved = fileCarver.carveFromUri(uri, signatures) { progress ->
                    _uiState.update { it.copy(carveProgress = progress) }
                }
                _uiState.update {
                    it.copy(
                        carvedFiles = carved,
                        selectedCarvedIds = carved.map { f -> f.id }.toSet(),
                        carveProgress = it.carveProgress.copy(isCarving = false),
                    )
                }
                _events.emit(RecoveryEvent.ShowMessage("Carved ${carved.size} file(s) from raw stream"))
            } catch (_: CancellationException) {
                _uiState.update { it.copy(carveProgress = it.carveProgress.copy(isCarving = false)) }
            } catch (t: Throwable) {
                _uiState.update {
                    it.copy(
                        carveProgress = it.carveProgress.copy(
                            isCarving = false,
                            errorMessage = t.message,
                        ),
                    )
                }
                _events.emit(RecoveryEvent.ShowMessage("Carving error: ${t.localizedMessage ?: "Failed"}"))
            }
        }
    }

    fun generateAndCarveSampleImage() {
        if (carveJob?.isActive == true) return
        val signatures = _uiState.value.selectedCarveSignatures.ifEmpty {
            setOf(FileSignature.JPEG, FileSignature.PNG, FileSignature.PDF, FileSignature.WAV)
        }
        _uiState.update {
            it.copy(
                carvedFiles = emptyList(),
                selectedCarvedIds = emptySet(),
                carveProgress = CarveProgress(
                    isCarving = true,
                    sourceDisplayName = "sample_forensic_dump.img",
                    currentSignature = "Creating raw forensic dump…",
                ),
            )
        }
        carveJob = viewModelScope.launch {
            try {
                val sample = fileCarver.createForensicSampleImage()
                val carved = fileCarver.carveFromFile(sample, signatures) { progress ->
                    _uiState.update { it.copy(carveProgress = progress) }
                }
                _uiState.update {
                    it.copy(
                        carvedFiles = carved,
                        selectedCarvedIds = carved.map { f -> f.id }.toSet(),
                        carveProgress = it.carveProgress.copy(isCarving = false),
                    )
                }
                _events.emit(RecoveryEvent.ShowMessage("Carved ${carved.size} embedded file(s) from forensic sample"))
            } catch (t: Throwable) {
                _uiState.update { it.copy(carveProgress = it.carveProgress.copy(isCarving = false)) }
                _events.emit(RecoveryEvent.ShowMessage("Sample carving failed: ${t.localizedMessage}"))
            }
        }
    }

    fun cancelCarving() {
        carveJob?.cancel()
        carveJob = null
        _uiState.update { it.copy(carveProgress = it.carveProgress.copy(isCarving = false)) }
    }

    fun toggleCarvedSelection(fileId: String) {
        _uiState.update { state ->
            val next = if (fileId in state.selectedCarvedIds) {
                state.selectedCarvedIds - fileId
            } else {
                state.selectedCarvedIds + fileId
            }
            state.copy(selectedCarvedIds = next)
        }
    }

    fun recoverCarvedFiles() {
        val state = _uiState.value
        val targets = state.carvedFiles.filter { it.id in state.selectedCarvedIds }
        recoverBatch(targets)
    }

    // --- Smart Recycle Bin / Trash Guard ---

    private fun observeTrashGuard() {
        viewModelScope.launch {
            combine(
                trashRepository.isEnabledFlow,
                trashRepository.watchedFoldersFlow,
            ) { enabled, folders -> enabled to folders }
                .collect { (enabled, folders) ->
                    _uiState.update {
                        it.copy(
                            trashGuardEnabled = enabled,
                            watchedFolders = folders,
                        )
                    }
                    observerManager.updateWatchedFolders(enabled, folders)
                    val ctx = getApplication<Application>()
                    if (enabled) {
                        TrashGuardWorker.schedule(ctx)
                    } else {
                        TrashGuardWorker.cancel(ctx)
                    }
                }
        }
    }

    fun refreshVaultItems() {
        viewModelScope.launch {
            val items = trashRepository.getVaultItems()
            _uiState.update { it.copy(vaultItems = items) }
        }
    }

    fun setTrashGuardEnabled(enabled: Boolean) {
        viewModelScope.launch {
            trashRepository.setEnabled(enabled)
            if (enabled) {
                syncTrashGuardNow()
            }
        }
    }

    fun toggleWatchedFolder(folderId: String, enabled: Boolean) {
        viewModelScope.launch {
            trashRepository.setFolderEnabled(folderId, enabled)
        }
    }

    fun addWatchedFolderFromTreeUri(uri: Uri) {
        val resolvedPath = FormatUtils.resolveTreeUriToPath(uri)
        if (resolvedPath == null) {
            _events.tryEmit(RecoveryEvent.ShowMessage("Please choose a folder on primary internal storage"))
            return
        }
        viewModelScope.launch {
            trashRepository.addWatchedFolder(resolvedPath, File(resolvedPath).name)
            syncTrashGuardNow()
        }
    }

    fun removeWatchedFolder(folderId: String) {
        viewModelScope.launch {
            trashRepository.removeWatchedFolder(folderId)
        }
    }

    fun syncTrashGuardNow() {
        if (_uiState.value.isSyncingTrash) return
        _uiState.update { it.copy(isSyncingTrash = true) }
        viewModelScope.launch {
            val updated = trashRepository.syncSnapshotsAndDetectDeletions()
            _uiState.update { it.copy(vaultItems = updated, isSyncingTrash = false) }
            _events.emit(RecoveryEvent.ShowMessage("Trash Guard snapshot synced (${updated.size} vaulted)"))
        }
    }

    fun restoreTrashItem(item: TrashVaultItem) {
        viewModelScope.launch {
            val restoredPath = trashRepository.restoreVaultItem(item)
            val remaining = trashRepository.getVaultItems()
            val stats = recoveryManager.getStorageStats()
            _uiState.update { it.copy(vaultItems = remaining, storageStats = stats) }
            if (restoredPath != null) {
                _events.emit(RecoveryEvent.ShowMessage("Restored ${item.originalName} to $restoredPath"))
            } else {
                _events.emit(RecoveryEvent.ShowMessage("Could not restore ${item.originalName}"))
            }
        }
    }

    fun purgeTrashItem(item: TrashVaultItem) {
        viewModelScope.launch {
            trashRepository.deleteVaultItem(item)
            val remaining = trashRepository.getVaultItems()
            _uiState.update { it.copy(vaultItems = remaining) }
            _events.emit(RecoveryEvent.ShowMessage("Removed ${item.originalName} from vault"))
        }
    }

    fun openFileExternally(file: RecoverableFile) {
        val intent = recoveryManager.buildOpenIntent(file) ?: run {
            _events.tryEmit(RecoveryEvent.ShowMessage("File cannot be opened directly"))
            return
        }
        viewModelScope.launch(Dispatchers.Main) {
            runCatching {
                intent.addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK)
                getApplication<Application>().startActivity(intent)
            }.onFailure {
                _events.tryEmit(RecoveryEvent.ShowMessage("No installed app can open .${file.extension}"))
            }
        }
    }

    fun shareFileExternally(file: RecoverableFile) {
        val intent = recoveryManager.buildShareIntent(file) ?: return
        viewModelScope.launch(Dispatchers.Main) {
            val chooser = android.content.Intent.createChooser(intent, "Share ${file.name}").apply {
                addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            runCatching { getApplication<Application>().startActivity(chooser) }
        }
    }

    override fun onCleared() {
        super.onCleared()
        observerManager.stopAll()
    }
}
