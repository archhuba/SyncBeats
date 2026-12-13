package com.example.ui

import android.Manifest
import android.os.Build
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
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
import androidx.compose.material.icons.outlined.DownloadDone
import androidx.compose.material.icons.outlined.Groups
import androidx.compose.material.icons.outlined.Headphones
import androidx.compose.material.icons.outlined.QueueMusic
import androidx.compose.material.icons.rounded.DownloadDone
import androidx.compose.material.icons.rounded.Groups
import androidx.compose.material.icons.rounded.Headphones
import androidx.compose.material.icons.rounded.QueueMusic
import androidx.compose.material3.Badge
import androidx.compose.material3.BadgedBox
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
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
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.network.SetupReadinessManager
import com.example.ui.components.AddTrackSheet
import com.example.ui.components.HostPartySheet
import com.example.ui.components.HotspotGuideSheet
import com.example.ui.components.JoinPartyHubSheet
import com.example.ui.components.PartyQrShareSheet
import com.example.ui.components.ProfileSheet
import com.example.ui.components.QrScannerSheet
import com.example.ui.components.SetupReadinessSheet
import com.example.ui.screens.CrewScreen
import com.example.ui.screens.PartyScreen
import com.example.ui.screens.QueueScreen
import com.example.ui.screens.SavedScreen
import com.example.ui.theme.TrailSyncTheme
import com.example.viewmodel.TrailSyncViewModel
import kotlinx.coroutines.launch

private enum class TrailTab(
    val label: String,
    val selectedIcon: ImageVector,
    val unselectedIcon: ImageVector,
    val testTag: String
) {
    PARTY("Party", Icons.Rounded.Headphones, Icons.Outlined.Headphones, "nav_tab_party"),
    QUEUE("Queue", Icons.Rounded.QueueMusic, Icons.Outlined.QueueMusic, "nav_tab_queue"),
    CREW("Crew", Icons.Rounded.Groups, Icons.Outlined.Groups, "nav_tab_crew"),
    SAVED("Saved", Icons.Rounded.DownloadDone, Icons.Outlined.DownloadDone, "nav_tab_saved")
}

private enum class PendingReadinessAction {
    NONE,
    HOST,
    JOIN,
    SCAN_QR
}

@Composable
fun TrailSyncApp(viewModel: TrailSyncViewModel) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val snackbarHostState = remember { SnackbarHostState() }
    val uiScope = rememberCoroutineScope()
    val lifecycleOwner = LocalLifecycleOwner.current

    var currentTab by rememberSaveable { mutableStateOf(TrailTab.PARTY) }
    var showHostSheet by remember { mutableStateOf(false) }
    var showJoinHubSheet by remember { mutableStateOf(false) }
    var showQrScannerSheet by remember { mutableStateOf(false) }
    var showPartyQrShareSheet by remember { mutableStateOf(false) }
    var showAddTrackSheet by remember { mutableStateOf(false) }
    var showHotspotGuide by remember { mutableStateOf(false) }
    var showProfileSheet by remember { mutableStateOf(false) }
    var pendingReadiness by remember { mutableStateOf(PendingReadinessAction.NONE) }
    var manualSetupSheetOpen by remember { mutableStateOf(false) }

    // Auto-refresh Wi-Fi / Location / Permission readiness immediately when returning from Android Settings!
    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                viewModel.refreshReadinessAndNetwork()
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    // Return to Party tab on system Back when viewing secondary tabs
    BackHandler(enabled = currentTab != TrailTab.PARTY) {
        currentTab = TrailTab.PARTY
    }

    // Zero-permission SAF multi-audio picker (Google Play compliant)
    val audioPickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenMultipleDocuments()
    ) { uris ->
        if (uris.isNotEmpty()) {
            viewModel.addLocalAudioUris(uris)
        }
    }

    // Nearby Wi-Fi Devices (API 33+) or Fine Location (API <= 32) runtime permission launcher
    val nearbyWifiPermLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestMultiplePermissions()
    ) { _ ->
        viewModel.refreshReadinessAndNetwork()
    }

    // Optional notification permission on Android 13+ for pocket playback foreground service
    val notificationPermLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { _ -> }

    LaunchedEffect(Unit) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            notificationPermLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
        }
    }

    LaunchedEffect(Unit) {
        viewModel.snackbarMessages.collect { message ->
            snackbarHostState.showSnackbar(message)
        }
    }

    fun launchHostFlow() {
        viewModel.refreshReadinessAndNetwork()
        if (state.readiness.isReadyForWifiDirect) {
            showHostSheet = true
        } else {
            pendingReadiness = PendingReadinessAction.HOST
        }
    }

    fun launchJoinFlow() {
        viewModel.refreshReadinessAndNetwork()
        if (state.readiness.isReadyForWifiDirect) {
            viewModel.refreshWifiDirectScan()
            showJoinHubSheet = true
        } else {
            pendingReadiness = PendingReadinessAction.JOIN
        }
    }

    fun launchQrScanFlow() {
        viewModel.refreshReadinessAndNetwork()
        if (state.readiness.isReadyForWifiDirect) {
            showQrScannerSheet = true
        } else {
            pendingReadiness = PendingReadinessAction.SCAN_QR
        }
    }

    TrailSyncTheme(darkTheme = state.profile.darkTheme) {
        BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
            val useNavRail = maxWidth >= 600.dp

            Scaffold(
                containerColor = MaterialTheme.colorScheme.background,
                contentWindowInsets = WindowInsets.safeDrawing,
                snackbarHost = { SnackbarHost(hostState = snackbarHostState) },
                bottomBar = {
                    if (!useNavRail) {
                        NavigationBar(
                            containerColor = MaterialTheme.colorScheme.surfaceContainerLow
                        ) {
                            TrailTab.entries.forEach { tab ->
                                val selected = currentTab == tab
                                val badgeCount = badgeForTab(
                                    tab,
                                    state.party?.queue?.size ?: 0,
                                    state.party?.members?.size ?: 0,
                                    state.savedTracks.size
                                )
                                NavigationBarItem(
                                    selected = selected,
                                    onClick = { currentTab = tab },
                                    icon = {
                                        TabIconWithBadge(
                                            icon = if (selected) tab.selectedIcon else tab.unselectedIcon,
                                            label = tab.label,
                                            badgeCount = badgeCount
                                        )
                                    },
                                    label = { Text(tab.label) },
                                    modifier = Modifier.testTag(tab.testTag)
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
                    if (useNavRail) {
                        NavigationRail(
                            containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
                            modifier = Modifier.fillMaxHeight()
                        ) {
                            TrailTab.entries.forEach { tab ->
                                val selected = currentTab == tab
                                val badgeCount = badgeForTab(
                                    tab,
                                    state.party?.queue?.size ?: 0,
                                    state.party?.members?.size ?: 0,
                                    state.savedTracks.size
                                )
                                NavigationRailItem(
                                    selected = selected,
                                    onClick = { currentTab = tab },
                                    icon = {
                                        TabIconWithBadge(
                                            icon = if (selected) tab.selectedIcon else tab.unselectedIcon,
                                            label = tab.label,
                                            badgeCount = badgeCount
                                        )
                                    },
                                    label = { Text(tab.label) },
                                    modifier = Modifier.testTag(tab.testTag)
                                )
                            }
                        }
                    }

                    Box(modifier = Modifier.weight(1f)) {
                        when (currentTab) {
                            TrailTab.PARTY -> PartyScreen(
                                state = state,
                                onHostPartyClick = { launchHostFlow() },
                                onJoinPartyClick = { launchJoinFlow() },
                                onOpenQrScanner = { launchQrScanFlow() },
                                onOpenSetupReadiness = {
                                    viewModel.refreshReadinessAndNetwork()
                                    manualSetupSheetOpen = true
                                },
                                onOpenHotspotGuide = { showHotspotGuide = true },
                                onOpenProfileSheet = { showProfileSheet = true },
                                onOpenPartyQrSheet = { showPartyQrShareSheet = true },
                                onRefreshNearby = { viewModel.refreshWifiDirectScan() },
                                onJoinDiscoveredParty = { viewModel.joinDiscoveredParty(it) },
                                onConnectWifiDirectPeer = { viewModel.connectToWifiDirectPeer(it) },
                                onLeaveParty = { viewModel.leaveParty() },
                                onOpenAddTrackSheet = { showAddTrackSheet = true },
                                onTogglePlayPause = { viewModel.togglePlayPause() },
                                onSeekTo = { viewModel.seekTo(it) },
                                onHostSkipNext = { viewModel.skipToNextAsHost() },
                                onToggleVoteSkip = { viewModel.toggleVoteSkip() },
                                onToggleLike = { viewModel.toggleLikeTrack(it) },
                                onSaveTrackOffline = {
                                    state.party?.currentTrack?.let { viewModel.saveTrackOffline(it) }
                                },
                                onPassTurn = { viewModel.passDjTurn() }
                            )

                            TrailTab.QUEUE -> QueueScreen(
                                state = state,
                                onOpenHostSheet = { launchHostFlow() },
                                onOpenAddTrackSheet = { showAddTrackSheet = true },
                                onSetQueueMode = { viewModel.setQueueMode(it) },
                                onPassTurn = { viewModel.passDjTurn() },
                                onPlayTrackAt = { viewModel.playQueueIndexAsHost(it) },
                                onToggleLike = { viewModel.toggleLikeTrack(it) },
                                onSaveTrackOffline = { viewModel.saveTrackOffline(it) }
                            )

                            TrailTab.CREW -> CrewScreen(
                                state = state,
                                onRefreshNetwork = { viewModel.refreshWifiDirectScan() },
                                onOpenHotspotGuide = { showHotspotGuide = true },
                                onOpenHostSheet = { launchHostFlow() },
                                onOpenPartyQrSheet = { showPartyQrShareSheet = true },
                                onLeaveParty = { viewModel.leaveParty() },
                                onShowMessage = { msg ->
                                    uiScope.launch { snackbarHostState.showSnackbar(msg) }
                                }
                            )

                            TrailTab.SAVED -> SavedScreen(
                                state = state,
                                savedTracksRepo = viewModel.savedTracksRepo,
                                onPlayStandalone = { viewModel.playSavedTrackStandalone(it) },
                                onStopStandalone = { viewModel.stopStandalonePlayback() },
                                onAddToPartyQueue = { viewModel.addSavedTrackToParty(it) },
                                onDeleteTrack = { viewModel.deleteSavedTrack(it) }
                            )
                        }
                    }
                }
            }

            // SHAREit-Style Automated Preflight Setup Sheet
            if (pendingReadiness != PendingReadinessAction.NONE || manualSetupSheetOpen) {
                val actionLabel = when (pendingReadiness) {
                    PendingReadinessAction.HOST -> "host a party"
                    PendingReadinessAction.JOIN -> "join a party"
                    PendingReadinessAction.SCAN_QR -> "scan a party QR code"
                    PendingReadinessAction.NONE -> "connect offline"
                }
                SetupReadinessSheet(
                    actionTitle = actionLabel,
                    readiness = state.readiness,
                    onDismiss = {
                        pendingReadiness = PendingReadinessAction.NONE
                        manualSetupSheetOpen = false
                    },
                    onRequestNearbyPermission = {
                        nearbyWifiPermLauncher.launch(SetupReadinessManager.requiredNearbyPermissions())
                    },
                    onContinueNow = {
                        val next = pendingReadiness
                        pendingReadiness = PendingReadinessAction.NONE
                        manualSetupSheetOpen = false
                        when (next) {
                            PendingReadinessAction.HOST -> showHostSheet = true
                            PendingReadinessAction.JOIN -> {
                                viewModel.refreshWifiDirectScan()
                                showJoinHubSheet = true
                            }
                            PendingReadinessAction.SCAN_QR -> showQrScannerSheet = true
                            PendingReadinessAction.NONE -> Unit
                        }
                    }
                )
            }

            if (showHostSheet) {
                HostPartySheet(
                    defaultPartyName = state.profile.defaultPartyName,
                    isWifiDirectSupported = state.wifiDirect.isSupported,
                    onDismiss = { showHostSheet = false },
                    onStartHost = { name, mode, useWifiDirect ->
                        showHostSheet = false
                        viewModel.startHostingParty(name, mode, useWifiDirect)
                        currentTab = TrailTab.PARTY
                        showPartyQrShareSheet = true
                    }
                )
            }

            if (showJoinHubSheet) {
                JoinPartyHubSheet(
                    isConnecting = state.isConnecting,
                    hotspotGatewayIp = state.networkInfo.hotspotGatewayIp,
                    discoveredParties = state.discoveredParties,
                    wifiDirectPeers = state.wifiDirect.peers,
                    onDismiss = { showJoinHubSheet = false },
                    onOpenQrScanner = { showQrScannerSheet = true },
                    onJoinByCode = { code ->
                        val ok = viewModel.joinByPartyCode(code)
                        if (ok) currentTab = TrailTab.PARTY
                        ok
                    },
                    onJoinDiscovered = { party ->
                        viewModel.joinDiscoveredParty(party)
                        currentTab = TrailTab.PARTY
                    },
                    onConnectWifiDirectPeer = { peer ->
                        viewModel.connectToWifiDirectPeer(peer)
                        currentTab = TrailTab.PARTY
                    },
                    onJoinHotspotGateway = {
                        viewModel.joinHotspotGateway()
                        currentTab = TrailTab.PARTY
                    },
                    onRefreshScan = { viewModel.refreshWifiDirectScan() }
                )
            }

            if (showQrScannerSheet) {
                QrScannerSheet(
                    onDismiss = { showQrScannerSheet = false },
                    onQrCodeScanned = { rawText ->
                        val ok = viewModel.joinFromQrRawText(rawText)
                        if (ok) currentTab = TrailTab.PARTY
                    }
                )
            }

            if (showPartyQrShareSheet && state.party != null) {
                PartyQrShareSheet(
                    partyName = state.party!!.partyName,
                    partyCode = state.partyCode,
                    qrBitmap = state.partyQrBitmap,
                    wifiDirect = state.wifiDirect,
                    onDismiss = { showPartyQrShareSheet = false },
                    onCopiedMessage = { msg ->
                        uiScope.launch { snackbarHostState.showSnackbar(msg) }
                    }
                )
            }

            if (showAddTrackSheet) {
                AddTrackSheet(
                    isGenerating = state.isGeneratingTrack,
                    onDismiss = { showAddTrackSheet = false },
                    onPickFromPhone = { audioPickerLauncher.launch(arrayOf("audio/*")) },
                    onGenerateGroove = { preset -> viewModel.addGeneratedTrailGroove(preset) }
                )
            }

            if (showHotspotGuide) {
                HotspotGuideSheet(onDismiss = { showHotspotGuide = false })
            }

            if (showProfileSheet) {
                ProfileSheet(
                    profile = state.profile,
                    onDismiss = { showProfileSheet = false },
                    onSave = { name, color -> viewModel.updateProfile(name, color) },
                    onToggleTheme = { viewModel.toggleTheme() }
                )
            }
        }
    }
}

private fun badgeForTab(tab: TrailTab, queueSize: Int, crewSize: Int, savedSize: Int): Int =
    when (tab) {
        TrailTab.PARTY -> 0
        TrailTab.QUEUE -> queueSize
        TrailTab.CREW -> crewSize
        TrailTab.SAVED -> savedSize
    }

@Composable
private fun TabIconWithBadge(
    icon: ImageVector,
    label: String,
    badgeCount: Int
) {
    if (badgeCount > 0) {
        BadgedBox(
            badge = {
                Badge(
                    containerColor = MaterialTheme.colorScheme.primary,
                    contentColor = MaterialTheme.colorScheme.onPrimary
                ) {
                    Text(if (badgeCount > 99) "99+" else badgeCount.toString())
                }
            }
        ) {
            Icon(imageVector = icon, contentDescription = label)
        }
    } else {
        Icon(imageVector = icon, contentDescription = label)
    }
}
