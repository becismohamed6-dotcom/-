package com.example

import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Dashboard
import androidx.compose.material.icons.filled.DeleteSweep
import androidx.compose.material.icons.filled.FolderCopy
import androidx.compose.material.icons.filled.Memory
import androidx.compose.material.icons.outlined.Dashboard
import androidx.compose.material.icons.outlined.DeleteSweep
import androidx.compose.material.icons.outlined.FolderCopy
import androidx.compose.material.icons.outlined.Memory
import androidx.compose.material3.Icon
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationRail
import androidx.compose.material3.NavigationRailItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import com.example.ui.RecoveryEvent
import com.example.ui.RecoveryViewModel
import com.example.ui.components.FilePreviewDialog
import com.example.ui.screens.CarverScreen
import com.example.ui.screens.DashboardScreen
import com.example.ui.screens.OnboardingScreen
import com.example.ui.screens.ResultsScreen
import com.example.ui.screens.ScanningScreen
import com.example.ui.screens.TrashGuardScreen
import com.example.ui.theme.DiskVaultTheme
import com.example.util.PermissionHelper

object AppRoutes {
    const val ONBOARDING = "onboarding"
    const val DASHBOARD = "dashboard"
    const val SCANNING = "scanning"
    const val RESULTS = "results"
    const val CARVER = "carver"
    const val TRASH_GUARD = "trash_guard"
}

private data class TopNavItem(
    val route: String,
    val labelRes: Int,
    val selectedIcon: ImageVector,
    val unselectedIcon: ImageVector,
    val testTag: String,
)

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            DiskVaultTheme {
                DiskVaultApp()
            }
        }
    }
}

@Composable
fun DiskVaultApp(
    viewModel: RecoveryViewModel = viewModel(),
) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val navController = rememberNavController()
    val snackbarHostState = remember { SnackbarHostState() }

    // Refresh permissions & storage stats whenever returning from System Settings
    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                viewModel.refreshPermissionsAndStorage()
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    // Permission & SAF Launchers
    val runtimePermissionsLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestMultiplePermissions(),
    ) {
        viewModel.refreshPermissionsAndStorage()
    }

    val allFilesSettingsLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.StartActivityForResult(),
    ) {
        viewModel.refreshPermissionsAndStorage()
    }

    val safScanTreeLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocumentTree(),
    ) { uri ->
        if (uri != null) {
            runCatching {
                context.contentResolver.takePersistableUriPermission(
                    uri,
                    Intent.FLAG_GRANT_READ_URI_PERMISSION,
                )
            }
            viewModel.setSafScanTreeUri(uri)
            if (navController.currentDestination?.route == AppRoutes.ONBOARDING) {
                navController.navigate(AppRoutes.DASHBOARD) {
                    popUpTo(AppRoutes.ONBOARDING) { inclusive = true }
                }
            }
        }
    }

    val trashFolderTreeLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocumentTree(),
    ) { uri ->
        if (uri != null) {
            viewModel.addWatchedFolderFromTreeUri(uri)
        }
    }

    val carveImagePickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument(),
    ) { uri ->
        if (uri != null) {
            viewModel.startCarvingFromUri(uri)
        }
    }

    // Listen for one-shot events (snackbars & scan completion navigation)
    LaunchedEffect(Unit) {
        viewModel.events.collect { event ->
            when (event) {
                is RecoveryEvent.ShowMessage -> snackbarHostState.showSnackbar(event.message)
                RecoveryEvent.NavigateToResults -> {
                    navController.navigate(AppRoutes.RESULTS) {
                        popUpTo(AppRoutes.SCANNING) { inclusive = true }
                        launchSingleTop = true
                    }
                }
            }
        }
    }

    val navBackStackEntry by navController.currentBackStackEntryAsState()
    val currentRoute = navBackStackEntry?.destination?.route

    val topDestinations = remember {
        listOf(
            TopNavItem(
                route = AppRoutes.DASHBOARD,
                labelRes = R.string.nav_dashboard,
                selectedIcon = Icons.Filled.Dashboard,
                unselectedIcon = Icons.Outlined.Dashboard,
                testTag = "nav_dashboard",
            ),
            TopNavItem(
                route = AppRoutes.RESULTS,
                labelRes = R.string.nav_results,
                selectedIcon = Icons.Filled.FolderCopy,
                unselectedIcon = Icons.Outlined.FolderCopy,
                testTag = "nav_results",
            ),
            TopNavItem(
                route = AppRoutes.CARVER,
                labelRes = R.string.nav_carver,
                selectedIcon = Icons.Filled.Memory,
                unselectedIcon = Icons.Outlined.Memory,
                testTag = "nav_carver",
            ),
            TopNavItem(
                route = AppRoutes.TRASH_GUARD,
                labelRes = R.string.nav_trash_guard,
                selectedIcon = Icons.Filled.DeleteSweep,
                unselectedIcon = Icons.Outlined.DeleteSweep,
                testTag = "nav_trash_guard",
            ),
        )
    }

    val showChrome = currentRoute in setOf(
        AppRoutes.DASHBOARD,
        AppRoutes.RESULTS,
        AppRoutes.CARVER,
        AppRoutes.TRASH_GUARD,
    )

    val startDestination = remember {
        if (PermissionHelper.checkPermissionState(context).hasAnyAccess) {
            AppRoutes.DASHBOARD
        } else {
            AppRoutes.ONBOARDING
        }
    }

    BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
        val useNavigationRail = maxWidth >= 600.dp

        Scaffold(
            contentWindowInsets = WindowInsets.safeDrawing,
            snackbarHost = { SnackbarHost(hostState = snackbarHostState) },
            bottomBar = {
                if (showChrome && !useNavigationRail) {
                    NavigationBar {
                        topDestinations.forEach { dest ->
                            val selected = currentRoute == dest.route
                            NavigationBarItem(
                                selected = selected,
                                onClick = {
                                    navController.navigate(dest.route) {
                                        popUpTo(AppRoutes.DASHBOARD) { saveState = true }
                                        launchSingleTop = true
                                        restoreState = true
                                    }
                                },
                                icon = {
                                    Icon(
                                        imageVector = if (selected) dest.selectedIcon else dest.unselectedIcon,
                                        contentDescription = stringResource(dest.labelRes),
                                    )
                                },
                                label = { Text(stringResource(dest.labelRes)) },
                                modifier = Modifier.testTag(dest.testTag),
                            )
                        }
                    }
                }
            },
        ) { innerPadding ->
            Row(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding),
            ) {
                if (showChrome && useNavigationRail) {
                    NavigationRail(modifier = Modifier.fillMaxHeight()) {
                        topDestinations.forEach { dest ->
                            val selected = currentRoute == dest.route
                            NavigationRailItem(
                                selected = selected,
                                onClick = {
                                    navController.navigate(dest.route) {
                                        popUpTo(AppRoutes.DASHBOARD) { saveState = true }
                                        launchSingleTop = true
                                        restoreState = true
                                    }
                                },
                                icon = {
                                    Icon(
                                        imageVector = if (selected) dest.selectedIcon else dest.unselectedIcon,
                                        contentDescription = stringResource(dest.labelRes),
                                    )
                                },
                                label = { Text(stringResource(dest.labelRes)) },
                                modifier = Modifier.testTag(dest.testTag),
                            )
                        }
                    }
                }

                Box(modifier = Modifier.weight(1f).fillMaxHeight()) {
                    NavHost(
                        navController = navController,
                        startDestination = startDestination,
                    ) {
                        composable(AppRoutes.ONBOARDING) {
                            OnboardingScreen(
                                permissionState = uiState.permissionState,
                                onRequestAllFilesAccess = {
                                    allFilesSettingsLauncher.launch(
                                        PermissionHelper.buildAllFilesAccessIntent(context),
                                    )
                                },
                                onRequestRuntimePermissions = {
                                    runtimePermissionsLauncher.launch(
                                        PermissionHelper.requiredRuntimePermissions(),
                                    )
                                },
                                onPickSafFolder = {
                                    safScanTreeLauncher.launch(null)
                                },
                                onContinueToDashboard = {
                                    viewModel.continueWithLimitedMode()
                                    navController.navigate(AppRoutes.DASHBOARD) {
                                        popUpTo(AppRoutes.ONBOARDING) { inclusive = true }
                                    }
                                },
                            )
                        }

                        composable(AppRoutes.DASHBOARD) {
                            DashboardScreen(
                                storageStats = uiState.storageStats,
                                permissionState = uiState.permissionState,
                                trashGuardEnabled = uiState.trashGuardEnabled,
                                watchedFoldersCount = uiState.watchedFolders.count { it.isEnabled },
                                vaultItemsCount = uiState.vaultItems.size,
                                lastResultCount = uiState.allScannedFiles.size,
                                onStartDeepScan = {
                                    viewModel.startScan(targetCategory = null)
                                    navController.navigate(AppRoutes.SCANNING)
                                },
                                onQuickScanCategory = { category ->
                                    viewModel.startScan(targetCategory = category)
                                    navController.navigate(AppRoutes.SCANNING)
                                },
                                onOpenCarver = {
                                    navController.navigate(AppRoutes.CARVER) {
                                        launchSingleTop = true
                                    }
                                },
                                onOpenTrashGuard = {
                                    navController.navigate(AppRoutes.TRASH_GUARD) {
                                        launchSingleTop = true
                                    }
                                },
                                onOpenResults = {
                                    navController.navigate(AppRoutes.RESULTS) {
                                        launchSingleTop = true
                                    }
                                },
                                onOpenPermissions = {
                                    navController.navigate(AppRoutes.ONBOARDING)
                                },
                            )
                        }

                        composable(AppRoutes.SCANNING) {
                            ScanningScreen(
                                scanProgress = uiState.scanProgress,
                                onCancelScan = {
                                    viewModel.cancelScan()
                                    navController.popBackStack()
                                },
                            )
                        }

                        composable(AppRoutes.RESULTS) {
                            ResultsScreen(
                                uiState = uiState,
                                onSelectFilter = viewModel::setFilterCategory,
                                onSelectSort = viewModel::setSortOption,
                                onToggleHideDuplicates = viewModel::toggleHideDuplicates,
                                onToggleHideCorrupted = viewModel::toggleHideCorrupted,
                                onToggleSelection = viewModel::toggleSelection,
                                onSelectAll = viewModel::selectAllFiltered,
                                onClearSelection = viewModel::clearSelection,
                                onPreviewFile = { file -> viewModel.openPreview(file) },
                                onRecoverSelected = viewModel::recoverSelectedFiles,
                            )
                        }

                        composable(AppRoutes.CARVER) {
                            CarverScreen(
                                uiState = uiState,
                                onPickDiskImage = {
                                    carveImagePickerLauncher.launch(arrayOf("*/*"))
                                },
                                onGenerateSampleAndCarve = viewModel::generateAndCarveSampleImage,
                                onToggleSignature = viewModel::toggleCarveSignature,
                                onCancelCarving = viewModel::cancelCarving,
                                onToggleCarvedSelection = viewModel::toggleCarvedSelection,
                                onPreviewFile = { file -> viewModel.openPreview(file) },
                                onRecoverCarved = viewModel::recoverCarvedFiles,
                            )
                        }

                        composable(AppRoutes.TRASH_GUARD) {
                            TrashGuardScreen(
                                uiState = uiState,
                                onToggleTrashGuard = viewModel::setTrashGuardEnabled,
                                onToggleFolder = viewModel::toggleWatchedFolder,
                                onAddWatchedFolder = {
                                    trashFolderTreeLauncher.launch(null)
                                },
                                onSyncNow = viewModel::syncTrashGuardNow,
                                onRestoreVaultItem = viewModel::restoreTrashItem,
                                onPurgeVaultItem = viewModel::purgeTrashItem,
                            )
                        }
                    }
                }
            }
        }
    }

    // Global File Inspection / Preview Dialog
    uiState.previewFile?.let { previewTarget ->
        FilePreviewDialog(
            file = previewTarget,
            onDismiss = { viewModel.openPreview(null) },
            onRecover = { viewModel.recoverSingleFile(previewTarget) },
            onOpenExternally = { viewModel.openFileExternally(previewTarget) },
            onShare = { viewModel.shareFileExternally(previewTarget) },
        )
    }
}
