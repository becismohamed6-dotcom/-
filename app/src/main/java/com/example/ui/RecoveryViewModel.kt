package com.example.ui

import android.app.Application
import android.content.Intent
import android.net.Uri
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.data.VideoPreferencesRepository
import com.example.engine.FileCarverEngine
import com.example.engine.FileSignature
import com.example.engine.RecoveryManager
import com.example.engine.StorageScanner
import com.example.model.PermissionState
import com.example.model.RecoverableVideo
import com.example.model.SizeThresholdMode
import com.example.model.StorageStats
import com.example.model.VideoCarveProgress
import com.example.model.VideoFormatFilter
import com.example.model.VideoIntegrityStatus
import com.example.model.VideoScanProgress
import com.example.model.VideoSortOption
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

data class RecoveryUiState(
    val permissionState: PermissionState = PermissionState(),
    val onboardingDismissed: Boolean = false,
    val storageStats: StorageStats = StorageStats(),
    val thresholdMode: SizeThresholdMode = SizeThresholdMode.BINARY_MIB,
    val scanProgress: VideoScanProgress = VideoScanProgress(),
    val discoveredVideos: List<RecoverableVideo> = emptyList(),
    val formatFilter: VideoFormatFilter = VideoFormatFilter.ALL,
    val sortOption: VideoSortOption = VideoSortOption.SIZE_DESC,
    val verifiedOnly: Boolean = false,
    val selectedIds: Set<String> = emptySet(),
    val previewVideo: RecoverableVideo? = null,
    val isRecovering: Boolean = false,
    val safScanTreeUri: Uri? = null,
    // Video Binary Carver State
    val carveProgress: VideoCarveProgress = VideoCarveProgress(),
    val carvedVideos: List<RecoverableVideo> = emptyList(),
    val selectedCarveSignatures: Set<FileSignature> = FileSignature.entries.toSet(),
    val selectedCarvedIds: Set<String> = emptySet(),
) {
    val filteredVideos: List<RecoverableVideo>
        get() {
            val base = discoveredVideos.filter { video ->
                if (formatFilter != VideoFormatFilter.ALL &&
                    video.extension.lowercase() !in formatFilter.extensions
                ) {
                    return@filter false
                }
                if (verifiedOnly && video.integrityStatus != VideoIntegrityStatus.VERIFIED) {
                    return@filter false
                }
                true
            }
            return when (sortOption) {
                VideoSortOption.SIZE_DESC -> base.sortedByDescending { it.sizeBytes }
                VideoSortOption.DATE_DESC -> base.sortedByDescending { it.lastModifiedMs }
                VideoSortOption.TYPE_ASC -> base.sortedBy { it.extension }
                VideoSortOption.DURATION_DESC -> base.sortedByDescending { it.durationMs }
            }
        }

    val verifiedCount: Int
        get() = discoveredVideos.count { it.integrityStatus == VideoIntegrityStatus.VERIFIED }
}

sealed interface RecoveryEvent {
    data class ShowMessage(val message: String) : RecoveryEvent
    data object NavigateToResults : RecoveryEvent
}

class RecoveryViewModel(application: Application) : AndroidViewModel(application) {

    private val storageScanner = StorageScanner(application)
    private val fileCarver = FileCarverEngine(application)
    private val recoveryManager = RecoveryManager(application)
    private val prefsRepository = VideoPreferencesRepository(application)

    private val _uiState = MutableStateFlow(RecoveryUiState())
    val uiState: StateFlow<RecoveryUiState> = _uiState.asStateFlow()

    private val _events = MutableSharedFlow<RecoveryEvent>(extraBufferCapacity = 8)
    val events: SharedFlow<RecoveryEvent> = _events.asSharedFlow()

    private var scanJob: Job? = null
    private var carveJob: Job? = null

    init {
        refreshPermissionsAndStorage()
        observePreferences()
    }

    private fun observePreferences() {
        viewModelScope.launch {
            combine(
                prefsRepository.thresholdModeFlow,
                prefsRepository.sortOptionFlow,
            ) { threshold, sort -> threshold to sort }
                .collect { (threshold, sort) ->
                    _uiState.update {
                        it.copy(
                            thresholdMode = threshold,
                            sortOption = sort,
                        )
                    }
                }
        }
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

    fun setThresholdMode(mode: SizeThresholdMode) {
        viewModelScope.launch {
            prefsRepository.setThresholdMode(mode)
        }
    }

    fun setSortOption(option: VideoSortOption) {
        _uiState.update { it.copy(sortOption = option) }
        viewModelScope.launch {
            prefsRepository.setSortOption(option)
        }
    }

    fun setSafScanTreeUri(uri: Uri) {
        _uiState.update { it.copy(safScanTreeUri = uri, onboardingDismissed = true) }
        _events.tryEmit(RecoveryEvent.ShowMessage("تم ربط مجلد SAF للفحص بنجاح"))
    }

    fun continueToDashboard() {
        _uiState.update { it.copy(onboardingDismissed = true) }
    }

    fun startVideoScan(hiddenAndCacheOnly: Boolean = false) {
        if (scanJob?.isActive == true) return
        val state = _uiState.value
        val minBytes = state.thresholdMode.minBytes
        val safUri = state.safScanTreeUri

        _uiState.update {
            it.copy(
                formatFilter = VideoFormatFilter.ALL,
                selectedIds = emptySet(),
                scanProgress = VideoScanProgress(
                    isScanning = true,
                    phaseLabel = if (hiddenAndCacheOnly) {
                        "فحص المجلدات المخفية والكاش (+1MB)…"
                    } else {
                        "جاري فحص الفيديوهات الأكبر من 1 ميجابايت…"
                    },
                ),
            )
        }

        scanJob = viewModelScope.launch {
            try {
                val results = storageScanner.scanVideos(
                    minSizeBytes = minBytes,
                    hiddenAndCacheOnly = hiddenAndCacheOnly,
                    safTreeUri = safUri,
                ) { progress ->
                    _uiState.update { it.copy(scanProgress = progress) }
                }
                _uiState.update {
                    it.copy(
                        discoveredVideos = results,
                        scanProgress = it.scanProgress.copy(isScanning = false),
                    )
                }
                _events.emit(RecoveryEvent.NavigateToResults)
            } catch (_: CancellationException) {
                _uiState.update {
                    it.copy(
                        scanProgress = it.scanProgress.copy(
                            isScanning = false,
                            phaseLabel = "تم إيقاف الفحص",
                        ),
                    )
                }
            } catch (t: Throwable) {
                _uiState.update {
                    it.copy(
                        scanProgress = it.scanProgress.copy(
                            isScanning = false,
                            errorMessage = t.message,
                        ),
                    )
                }
                _events.emit(RecoveryEvent.ShowMessage("تعذر إكمال الفحص: ${t.localizedMessage ?: "خطأ في الوصول"}"))
            }
        }
    }

    fun cancelScan() {
        scanJob?.cancel()
        scanJob = null
        _uiState.update { it.copy(scanProgress = it.scanProgress.copy(isScanning = false)) }
    }

    fun setFormatFilter(filter: VideoFormatFilter) {
        _uiState.update { it.copy(formatFilter = filter) }
    }

    fun toggleVerifiedOnly() {
        _uiState.update { it.copy(verifiedOnly = !it.verifiedOnly) }
    }

    fun toggleSelection(videoId: String) {
        _uiState.update { state ->
            val next = if (videoId in state.selectedIds) state.selectedIds - videoId else state.selectedIds + videoId
            state.copy(selectedIds = next)
        }
    }

    fun selectAllFiltered() {
        _uiState.update { state ->
            state.copy(selectedIds = state.filteredVideos.map { it.id }.toSet())
        }
    }

    fun clearSelection() {
        _uiState.update { it.copy(selectedIds = emptySet()) }
    }

    fun openPreview(video: RecoverableVideo?) {
        _uiState.update { it.copy(previewVideo = video) }
    }

    fun recoverSelectedVideos() {
        val state = _uiState.value
        val targets = state.discoveredVideos.filter { it.id in state.selectedIds }
        recoverBatch(targets)
    }

    fun recoverSingleVideo(video: RecoverableVideo) {
        recoverBatch(listOf(video))
    }

    private fun recoverBatch(targets: List<RecoverableVideo>) {
        if (targets.isEmpty() || _uiState.value.isRecovering) return
        _uiState.update { it.copy(isRecovering = true) }
        viewModelScope.launch {
            val result = recoveryManager.recoverVideos(targets)
            val stats = recoveryManager.getStorageStats()
            _uiState.update {
                it.copy(
                    isRecovering = false,
                    selectedIds = emptySet(),
                    previewVideo = null,
                    storageStats = stats,
                )
            }
            val msg = if (result.failedCount == 0) {
                "تمت استعادة ${result.succeededCount} فيديو بنجاح إلى ${result.destinationPath}"
            } else {
                "تمت استعادة ${result.succeededCount} فيديو، وفشل ${result.failedCount}"
            }
            _events.emit(RecoveryEvent.ShowMessage(msg))
        }
    }

    // --- Video Binary Carver ---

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
            _events.tryEmit(RecoveryEvent.ShowMessage("اختر توقيع فيديو واحداً على الأقل"))
            return
        }
        val minBytes = _uiState.value.thresholdMode.minBytes
        _uiState.update {
            it.copy(
                carvedVideos = emptyList(),
                selectedCarvedIds = emptySet(),
                carveProgress = VideoCarveProgress(isCarving = true, currentSignature = "جاري فتح التدفق…"),
            )
        }
        carveJob = viewModelScope.launch {
            try {
                val carved = fileCarver.carveVideosFromUri(uri, signatures, minBytes) { progress ->
                    _uiState.update { it.copy(carveProgress = progress) }
                }
                _uiState.update {
                    it.copy(
                        carvedVideos = carved,
                        selectedCarvedIds = carved.map { v -> v.id }.toSet(),
                        carveProgress = it.carveProgress.copy(isCarving = false),
                    )
                }
                _events.emit(RecoveryEvent.ShowMessage("تم نحت ${carved.size} فيديو (> 1MB)"))
            } catch (_: CancellationException) {
                _uiState.update { it.copy(carveProgress = it.carveProgress.copy(isCarving = false)) }
            } catch (t: Throwable) {
                _uiState.update {
                    it.copy(carveProgress = it.carveProgress.copy(isCarving = false, errorMessage = t.message))
                }
                _events.emit(RecoveryEvent.ShowMessage("فشل النحت الثنائي: ${t.localizedMessage ?: "خطأ"}"))
            }
        }
    }

    fun generateAndCarveSampleVideoImage() {
        if (carveJob?.isActive == true) return
        val signatures = _uiState.value.selectedCarveSignatures.ifEmpty { FileSignature.entries.toSet() }
        val minBytes = _uiState.value.thresholdMode.minBytes
        _uiState.update {
            it.copy(
                carvedVideos = emptyList(),
                selectedCarvedIds = emptySet(),
                carveProgress = VideoCarveProgress(
                    isCarving = true,
                    sourceDisplayName = "sample_video_dump.img",
                    currentSignature = "إنشاء صورة اختبارية (+1.2 MB)…",
                ),
            )
        }
        carveJob = viewModelScope.launch {
            try {
                val sample = fileCarver.createForensicSampleVideoImage()
                val carved = fileCarver.carveVideosFromFile(sample, signatures, minBytes) { progress ->
                    _uiState.update { it.copy(carveProgress = progress) }
                }
                _uiState.update {
                    it.copy(
                        carvedVideos = carved,
                        selectedCarvedIds = carved.map { v -> v.id }.toSet(),
                        carveProgress = it.carveProgress.copy(isCarving = false),
                    )
                }
                _events.emit(
                    RecoveryEvent.ShowMessage(
                        "تم نحت ${carved.size} فيديو (> 1MB) واستبعاد ${_uiState.value.carveProgress.discardedSmallCount} مقطع صغير",
                    ),
                )
            } catch (t: Throwable) {
                _uiState.update { it.copy(carveProgress = it.carveProgress.copy(isCarving = false)) }
                _events.emit(RecoveryEvent.ShowMessage("فشل إنشاء الصورة الاختبارية"))
            }
        }
    }

    fun cancelCarving() {
        carveJob?.cancel()
        carveJob = null
        _uiState.update { it.copy(carveProgress = it.carveProgress.copy(isCarving = false)) }
    }

    fun toggleCarvedSelection(videoId: String) {
        _uiState.update { state ->
            val next = if (videoId in state.selectedCarvedIds) state.selectedCarvedIds - videoId else state.selectedCarvedIds + videoId
            state.copy(selectedCarvedIds = next)
        }
    }

    fun recoverCarvedVideos() {
        val state = _uiState.value
        val targets = state.carvedVideos.filter { it.id in state.selectedCarvedIds }
        recoverBatch(targets)
    }

    fun openVideoExternally(video: RecoverableVideo) {
        val intent = recoveryManager.buildOpenIntent(video) ?: run {
            _events.tryEmit(RecoveryEvent.ShowMessage("تعذر فتح هذا الفيديو خارجياً"))
            return
        }
        viewModelScope.launch(Dispatchers.Main) {
            runCatching {
                intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                getApplication<Application>().startActivity(intent)
            }.onFailure {
                _events.tryEmit(RecoveryEvent.ShowMessage("لا يوجد مشغل فيديو مثبت يدعم صيغة .${video.extension}"))
            }
        }
    }

    fun shareVideoExternally(video: RecoverableVideo) {
        val intent = recoveryManager.buildShareIntent(video) ?: return
        viewModelScope.launch(Dispatchers.Main) {
            val chooser = Intent.createChooser(intent, "مشاركة ${video.name}").apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            runCatching { getApplication<Application>().startActivity(chooser) }
        }
    }
}
