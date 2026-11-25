package com.example

import android.Manifest
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.example.model.FileCategory
import com.example.ui.ActiveSharingScreen
import com.example.ui.FileSelectionScreen
import com.example.ui.InstalledAppsSheet
import com.example.ui.SharingViewModel
import com.example.ui.theme.MyApplicationTheme

private enum class AppScreen {
    SELECTION,
    ACTIVE_SHARING,
}

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            MyApplicationTheme {
                QuickShareApp()
            }
        }
    }
}

@Composable
fun QuickShareApp(
    viewModel: SharingViewModel = viewModel(),
) {
    val context = LocalContext.current
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    var currentScreen by rememberSaveable { mutableStateOf(AppScreen.SELECTION) }

    val photosLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickMultipleVisualMedia(),
    ) { uris ->
        viewModel.addPickedUris(uris, FileCategory.PHOTO)
    }

    val videosLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickMultipleVisualMedia(),
    ) { uris ->
        viewModel.addPickedUris(uris, FileCategory.VIDEO)
    }

    val audioLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenMultipleDocuments(),
    ) { uris ->
        viewModel.addPickedUris(uris, FileCategory.AUDIO)
    }

    val otherFilesLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenMultipleDocuments(),
    ) { uris ->
        viewModel.addPickedUris(uris, null)
    }

    val notificationPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission(),
    ) { _ ->
        viewModel.startSharingSession()
        currentScreen = AppScreen.ACTIVE_SHARING
    }

    fun launchSessionWithNotificationCheck() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
            ContextCompat.checkSelfPermission(
                context,
                Manifest.permission.POST_NOTIFICATIONS,
            ) != PackageManager.PERMISSION_GRANTED
        ) {
            notificationPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
        } else {
            viewModel.startSharingSession()
            currentScreen = AppScreen.ACTIVE_SHARING
        }
    }

    val hotspotPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission(),
    ) { granted ->
        if (granted) {
            launchSessionWithNotificationCheck()
        } else {
            // Even if hotspot permission is denied, still start local HTTP server fallback cleanly
            launchSessionWithNotificationCheck()
        }
    }

    fun requestHotspotPermissionAndStart() {
        if (viewModel.hasHotspotPermission()) {
            launchSessionWithNotificationCheck()
        } else {
            viewModel.setShowPermissionRationale(true)
        }
    }

    AnimatedContent(
        targetState = currentScreen,
        transitionSpec = { fadeIn() togetherWith fadeOut() },
        label = "screen_transition",
    ) { screen ->
        when (screen) {
            AppScreen.SELECTION -> {
                FileSelectionScreen(
                    uiState = uiState,
                    onPickApps = { viewModel.openAppsPicker() },
                    onPickPhotos = {
                        photosLauncher.launch(
                            PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly),
                        )
                    },
                    onPickVideos = {
                        videosLauncher.launch(
                            PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.VideoOnly),
                        )
                    },
                    onPickAudio = {
                        audioLauncher.launch(arrayOf("audio/*"))
                    },
                    onPickOtherFiles = {
                        otherFilesLauncher.launch(arrayOf("*/*"))
                    },
                    onRemoveFile = { id -> viewModel.removeFile(id) },
                    onClearAll = { viewModel.clearAllFiles() },
                    onStartSharing = { requestHotspotPermissionAndStart() },
                    onResumeActiveSession = { currentScreen = AppScreen.ACTIVE_SHARING },
                )
            }

            AppScreen.ACTIVE_SHARING -> {
                ActiveSharingScreen(
                    uiState = uiState,
                    onAddMoreFiles = { currentScreen = AppScreen.SELECTION },
                    onRetryHotspot = { requestHotspotPermissionAndStart() },
                    onStopSharing = {
                        viewModel.stopSharingSession()
                        currentScreen = AppScreen.SELECTION
                    },
                )
            }
        }
    }

    if (uiState.showAppsSheet) {
        InstalledAppsSheet(
            apps = uiState.filteredApps,
            isLoading = uiState.isLoadingApps,
            searchQuery = uiState.appSearchQuery,
            alreadySelectedPackages = uiState.selectedFiles.mapNotNull { it.packageName }.toSet(),
            onSearchChange = { viewModel.updateAppSearchQuery(it) },
            onConfirmSelection = { selectedApps -> viewModel.addInstalledApps(selectedApps) },
            onDismiss = { viewModel.closeAppsPicker() },
        )
    }

    if (uiState.showPermissionRationale) {
        AlertDialog(
            onDismissRequest = { viewModel.setShowPermissionRationale(false) },
            title = { Text(stringResource(R.string.permission_needed_title)) },
            text = { Text(stringResource(R.string.permission_needed_body)) },
            confirmButton = {
                Button(
                    onClick = {
                        viewModel.setShowPermissionRationale(false)
                        val permission = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                            Manifest.permission.NEARBY_WIFI_DEVICES
                        } else {
                            Manifest.permission.ACCESS_FINE_LOCATION
                        }
                        hotspotPermissionLauncher.launch(permission)
                    },
                    modifier = Modifier.testTag("grant_hotspot_permission_button"),
                ) {
                    Text(stringResource(R.string.grant_permission))
                }
            },
            dismissButton = {
                TextButton(
                    onClick = {
                        viewModel.setShowPermissionRationale(false)
                        launchSessionWithNotificationCheck()
                    },
                ) {
                    Text("متابعة بدون نقطة اتصال")
                }
            },
        )
    }
}
