package com.example.sdr.ui

import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Bookmarks
import androidx.compose.material.icons.filled.GraphicEq
import androidx.compose.material.icons.filled.Radar
import androidx.compose.material.icons.filled.Usb
import androidx.compose.material.icons.outlined.Bookmarks
import androidx.compose.material.icons.outlined.GraphicEq
import androidx.compose.material.icons.outlined.Radar
import androidx.compose.material.icons.outlined.Usb
import androidx.compose.material3.Badge
import androidx.compose.material3.BadgedBox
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
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation.NavGraph.Companion.findStartDestination
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import com.example.R
import com.example.sdr.ui.screens.AnalyzerScreen
import com.example.sdr.ui.screens.DriversAndBookmarksScreen
import com.example.sdr.ui.screens.SignalLibraryScreen
import com.example.sdr.ui.screens.SweepAndRfScreen

const val ROUTE_ANALYZER = "analyzer"
const val ROUTE_SWEEP = "sweep"
const val ROUTE_LIBRARY = "library"
const val ROUTE_DRIVERS = "drivers"

private data class NavDestinationItem(
    val route: String,
    val labelRes: Int,
    val selectedIcon: ImageVector,
    val unselectedIcon: ImageVector
)

@Composable
fun SpectraSdrApp(
    viewModel: SdrViewModel = viewModel()
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val navController = rememberNavController()
    val backStackEntry by navController.currentBackStackEntryAsState()
    val currentRoute = backStackEntry?.destination?.route ?: ROUTE_ANALYZER
    val snackbarHostState = remember { SnackbarHostState() }

    LaunchedEffect(uiState.statusMessage) {
        val msg = uiState.statusMessage
        if (!msg.isNullOrBlank()) {
            snackbarHostState.showSnackbar(msg)
            viewModel.clearStatusMessage()
        }
    }

    val destinations = remember {
        listOf(
            NavDestinationItem(
                route = ROUTE_ANALYZER,
                labelRes = R.string.nav_analyzer,
                selectedIcon = Icons.Filled.GraphicEq,
                unselectedIcon = Icons.Outlined.GraphicEq
            ),
            NavDestinationItem(
                route = ROUTE_SWEEP,
                labelRes = R.string.nav_sweep,
                selectedIcon = Icons.Filled.Radar,
                unselectedIcon = Icons.Outlined.Radar
            ),
            NavDestinationItem(
                route = ROUTE_LIBRARY,
                labelRes = R.string.nav_library,
                selectedIcon = Icons.Filled.Bookmarks,
                unselectedIcon = Icons.Outlined.Bookmarks
            ),
            NavDestinationItem(
                route = ROUTE_DRIVERS,
                labelRes = R.string.nav_drivers,
                selectedIcon = Icons.Filled.Usb,
                unselectedIcon = Icons.Outlined.Usb
            )
        )
    }

    fun navigateTo(route: String) {
        navController.navigate(route) {
            popUpTo(navController.graph.findStartDestination().id) {
                saveState = true
            }
            launchSingleTop = true
            restoreState = true
        }
    }

    BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
        val useRail = maxWidth >= 840.dp

        Scaffold(
            contentWindowInsets = WindowInsets.safeDrawing,
            snackbarHost = { SnackbarHost(hostState = snackbarHostState) },
            bottomBar = {
                if (!useRail) {
                    NavigationBar(windowInsets = WindowInsets.navigationBars) {
                        destinations.forEach { dest ->
                            val selected = currentRoute == dest.route
                            val label = stringResource(dest.labelRes)
                            NavigationBarItem(
                                selected = selected,
                                onClick = { navigateTo(dest.route) },
                                icon = {
                                    NavItemIcon(
                                        dest = dest,
                                        selected = selected,
                                        label = label,
                                        libraryCount = uiState.savedSignals.size
                                    )
                                },
                                label = { Text(label) },
                                modifier = Modifier.testTag("nav_${dest.route}")
                            )
                        }
                    }
                }
            }
        ) { innerPadding ->
            Row(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding)
            ) {
                if (useRail) {
                    NavigationRail {
                        destinations.forEach { dest ->
                            val selected = currentRoute == dest.route
                            val label = stringResource(dest.labelRes)
                            NavigationRailItem(
                                selected = selected,
                                onClick = { navigateTo(dest.route) },
                                icon = {
                                    NavItemIcon(
                                        dest = dest,
                                        selected = selected,
                                        label = label,
                                        libraryCount = uiState.savedSignals.size
                                    )
                                },
                                label = { Text(label) },
                                modifier = Modifier.testTag("nav_${dest.route}")
                            )
                        }
                    }
                }

                NavHost(
                    navController = navController,
                    startDestination = ROUTE_ANALYZER,
                    modifier = Modifier.weight(1f)
                ) {
                    composable(ROUTE_ANALYZER) {
                        AnalyzerScreen(
                            uiState = uiState,
                            onToggleStream = viewModel::toggleStreaming,
                            onStartMinMaxScan = {
                                if (!viewModel.startMinToMaxScan()) {
                                    navigateTo(ROUTE_DRIVERS)
                                }
                            },
                            onStopScan = viewModel::stopScan,
                            onNavigateToDrivers = { navigateTo(ROUTE_DRIVERS) },
                            onNavigateToLibrary = { navigateTo(ROUTE_LIBRARY) },
                            onSetMode = viewModel::setAnalyzerMode,
                            onSetCenterFreq = viewModel::setCenterFrequency,
                            onSetSplitMode = viewModel::setSplitMode,
                            onApplyPreset = viewModel::applyPreset,
                            onPlaceMarker = viewModel::setMarkerFreq,
                            onSnapPeak = viewModel::snapMarkerToPeak,
                            onBookmark = { viewModel.bookmarkMarkerOrPeak() },
                            onZoomIn = { viewModel.adjustZoom(2f) },
                            onZoomOut = { viewModel.adjustZoom(0.5f) },
                            onZoomReset = viewModel::resetZoom,
                            onPanDelta = viewModel::panByFraction,
                            onResetPeakHold = viewModel::resetPeakHold,
                            onToggleAudio = viewModel::toggleAudioEnabled,
                            onSetDemodMode = viewModel::setAudioDemodMode,
                            onSetAudioVolume = viewModel::setAudioVolume,
                            onSetAudioSquelch = viewModel::setAudioSquelch,
                            onRetryTcp = viewModel::retryRtlTcpConnection
                        )
                    }

                    composable(ROUTE_SWEEP) {
                        SweepAndRfScreen(
                            uiState = uiState,
                            onStartScan = { minHz, maxHz, minSnr, autoSave, onlyStrongest, loop ->
                                viewModel.updateScanConfig(minHz, maxHz, minSnr, autoSave, onlyStrongest, loop)
                                if (viewModel.startMinToMaxScan(minHz, maxHz)) {
                                    navigateTo(ROUTE_ANALYZER)
                                } else {
                                    navigateTo(ROUTE_DRIVERS)
                                }
                            },
                            onStopScan = viewModel::stopScan,
                            onUpdateScanConfig = viewModel::updateScanConfig,
                            onApplySweep = { start, stop, overlap, dwell, bins ->
                                viewModel.updateSweepConfig(start, stop, overlap, dwell, bins)
                                navigateTo(ROUTE_ANALYZER)
                            },
                            onSetSampleRate = viewModel::setSampleRate,
                            onSetFftSize = viewModel::setFftSize,
                            onSetWindowType = viewModel::setWindowType,
                            onSetColormap = viewModel::setColormap,
                            onSetManualGainMode = viewModel::setManualGainMode,
                            onSetGainTenthsDb = viewModel::setGainTenthsDb,
                            onSetRtlAgc = viewModel::setRtlAgc,
                            onSetBiasTee = viewModel::setBiasTee,
                            onSetDirectSampling = viewModel::setDirectSampling,
                            onSetPpm = viewModel::setPpmCorrection,
                            onSetSmoothing = viewModel::setSmoothingAlpha,
                            onSetShowPeakHold = viewModel::setShowPeakHold,
                            onSetShowAverage = viewModel::setShowAverageTrace,
                            onSetDbRange = viewModel::setDbRange,
                            onSetAudioEnabled = viewModel::setAudioEnabled,
                            onSetDemodMode = viewModel::setAudioDemodMode,
                            onSetAudioVolume = viewModel::setAudioVolume,
                            onSetAudioSquelch = viewModel::setAudioSquelch
                        )
                    }

                    composable(ROUTE_LIBRARY) {
                        SignalLibraryScreen(
                            uiState = uiState,
                            onStartFullScan = {
                                if (viewModel.startMinToMaxScan()) {
                                    navigateTo(ROUTE_ANALYZER)
                                } else {
                                    navigateTo(ROUTE_DRIVERS)
                                }
                            },
                            onTuneSignal = { entry ->
                                viewModel.tuneToSavedSignal(entry)
                                navigateTo(ROUTE_ANALYZER)
                            },
                            onTogglePin = viewModel::toggleSavedSignalPin,
                            onDeleteSignal = viewModel::deleteSavedSignal,
                            onDeleteSignals = viewModel::deleteSavedSignals,
                            onClearUnpinned = viewModel::clearUnpinnedSavedSignals,
                            onClearAllSignals = viewModel::clearAllSavedSignals,
                            onKeepOnlyStrongest = viewModel::keepOnlyStrongestSavedSignal,
                            onToggleOnlyStrongest = {
                                viewModel.setOnlySaveStrongest(!uiState.settings.scanConfig.onlySaveStrongest)
                            },
                            onSaveDetectedManually = viewModel::saveDetectedSignalManually
                        )
                    }

                    composable(ROUTE_DRIVERS) {
                        DriversAndBookmarksScreen(
                            uiState = uiState,
                            onRefreshUsb = viewModel::refreshUsbDevices,
                            onConnectUsb = { devName ->
                                viewModel.requestUsbConnection(devName)
                                navigateTo(ROUTE_ANALYZER)
                            },
                            onConnectTcp = { host, port ->
                                viewModel.connectRtlTcp(host, port)
                                navigateTo(ROUTE_ANALYZER)
                            },
                            onDisconnect = viewModel::disconnectSource,
                            onTuneBookmark = { bm ->
                                viewModel.tuneToBookmark(bm)
                                navigateTo(ROUTE_ANALYZER)
                            },
                            onDeleteBookmark = viewModel::deleteBookmark
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun NavItemIcon(
    dest: NavDestinationItem,
    selected: Boolean,
    label: String,
    libraryCount: Int
) {
    val icon = if (selected) dest.selectedIcon else dest.unselectedIcon
    if (dest.route == ROUTE_LIBRARY && libraryCount > 0) {
        BadgedBox(
            badge = {
                Badge {
                    Text(if (libraryCount > 99) "99+" else libraryCount.toString())
                }
            }
        ) {
            Icon(imageVector = icon, contentDescription = label)
        }
    } else {
        Icon(imageVector = icon, contentDescription = label)
    }
}
