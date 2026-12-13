package com.example.viewmodel

import android.app.Application
import android.graphics.Bitmap
import android.net.Uri
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.audio.AudioMetadataHelper
import com.example.audio.PartyPlaybackService
import com.example.audio.SyncAudioEngine
import com.example.audio.TrailGroovePreset
import com.example.data.SavedTracksRepository
import com.example.data.UserPreferencesRepository
import com.example.data.UserProfile
import com.example.model.DiscoveredParty
import com.example.model.PartyMember
import com.example.model.PartyRole
import com.example.model.PartySnapshot
import com.example.model.PartyTrack
import com.example.model.QueueMode
import com.example.model.SavedTrack
import com.example.model.SyncLockStatus
import com.example.model.SyncTelemetry
import com.example.model.TransferProgress
import com.example.network.LanDiscoveryManager
import com.example.network.LocalMediaHttpServer
import com.example.network.LocalNetworkInfo
import com.example.network.NetworkUtils
import com.example.network.PartyCodeTranslator
import com.example.network.PartyGuestClient
import com.example.network.PartyHostServer
import com.example.network.PartyProtocol
import com.example.network.PartyQrPayload
import com.example.network.QrCodeHelper
import com.example.network.SetupReadinessManager
import com.example.network.SetupReadinessState
import com.example.network.WifiDirectManager
import com.example.network.WifiDirectPeer
import com.example.network.WifiDirectState
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap

data class TrailSyncUiState(
    val profile: UserProfile = UserProfile(
        memberId = "",
        displayName = "Trail Hiker",
        avatarColor = 0xFFFF8A3DL,
        defaultPartyName = "Summit Campfire",
        darkTheme = true
    ),
    val networkInfo: LocalNetworkInfo = LocalNetworkInfo(null, null, false, false, null),
    val readiness: SetupReadinessState = SetupReadinessState(),
    val wifiDirect: WifiDirectState = WifiDirectState(),
    val role: PartyRole = PartyRole.NONE,
    val party: PartySnapshot? = null,
    val partyCode: String = "",
    val partyQrBitmap: Bitmap? = null,
    val discoveredParties: List<DiscoveredParty> = emptyList(),
    val isScanning: Boolean = false,
    val isConnecting: Boolean = false,
    val isGeneratingTrack: Boolean = false,
    val playbackPositionMs: Long = 0L,
    val playbackDurationMs: Long = 0L,
    val isPlaying: Boolean = false,
    val syncTelemetry: SyncTelemetry = SyncTelemetry(),
    val currentAlbumArt: Bitmap? = null,
    val activeTransfers: Map<String, TransferProgress> = emptyMap(),
    val savedTracks: List<SavedTrack> = emptyList(),
    val standalonePlayingTrackId: String? = null
) {
    val isInParty: Boolean get() = role != PartyRole.NONE && party != null

    val isMyTurn: Boolean
        get() {
            val snap = party ?: return false
            return PartyProtocol.canMemberAddTrack(
                memberId = profile.memberId,
                queueMode = snap.queueMode,
                currentTurnMemberId = snap.currentTurnMemberId,
                members = snap.members
            )
        }

    val currentDjName: String?
        get() {
            val snap = party ?: return null
            return snap.members.firstOrNull { it.id == snap.currentTurnMemberId }?.name
        }

    val savedTrackIds: Set<String>
        get() = savedTracks.map { it.id }.toSet()
}

class TrailSyncViewModel(application: Application) : AndroidViewModel(application) {

    private val appContext = application.applicationContext
    private val partyCacheDir = File(appContext.cacheDir, "party_cache").apply { mkdirs() }

    private val prefsRepo = UserPreferencesRepository(appContext)
    val savedTracksRepo = SavedTracksRepository(appContext)

    private val discoveryManager = LanDiscoveryManager(appContext, viewModelScope)
    private val wifiDirectManager = WifiDirectManager(appContext)
    private val mediaHttpServer = LocalMediaHttpServer(partyCacheDir, viewModelScope)
    private val hostServer = PartyHostServer(viewModelScope)
    private val guestClient = PartyGuestClient(viewModelScope)

    private val audioEngine = SyncAudioEngine(viewModelScope) {
        handleTrackCompleted()
    }

    private val _uiState = MutableStateFlow(TrailSyncUiState())
    val uiState: StateFlow<TrailSyncUiState> = _uiState.asStateFlow()

    private val _snackbarMessages = MutableSharedFlow<String>(extraBufferCapacity = 16)
    val snackbarMessages: SharedFlow<String> = _snackbarMessages.asSharedFlow()

    private val downloadingTrackIds = ConcurrentHashMap.newKeySet<String>()
    private var lastArtTrackId: String? = null
    private var lastQrSignature: String? = null
    private var pendingQrJoinPort: Int = PartyProtocol.DEFAULT_CONTROL_PORT
    private var networkRefreshJob: Job? = null

    init {
        viewModelScope.launch {
            prefsRepo.ensureMemberIdPersisted()
            savedTracksRepo.load()
        }
        wifiDirectManager.initialize { ownerIp, isOwner ->
            handleWifiDirectConnectionFormed(ownerIp, isOwner)
        }
        observeStreams()
        refreshReadinessAndNetwork()
        discoveryManager.startScanning()

        networkRefreshJob = viewModelScope.launch {
            while (isActive) {
                delay(4000L)
                refreshReadinessAndNetwork()
            }
        }
    }

    private fun observeStreams() {
        viewModelScope.launch {
            prefsRepo.userProfile.collect { profile ->
                _uiState.update { it.copy(profile = profile) }
            }
        }
        viewModelScope.launch {
            savedTracksRepo.savedTracks.collect { saved ->
                _uiState.update { it.copy(savedTracks = saved) }
            }
        }
        viewModelScope.launch {
            wifiDirectManager.state.collect { p2pState ->
                _uiState.update { it.copy(wifiDirect = p2pState) }
                // Regenerate QR code automatically if Host's Wi-Fi Direct SSID/passphrase/IP updates
                val currentParty = _uiState.value.party
                if (_uiState.value.role == PartyRole.HOST && currentParty != null) {
                    val effectiveIp = p2pState.groupOwnerIp?.takeIf { it.isNotBlank() } ?: currentParty.hostIp
                    if (effectiveIp != currentParty.hostIp) {
                        hostServer.updateHostIp(effectiveIp)
                    }
                    regeneratePartyCodeAndQr(
                        partyName = currentParty.partyName,
                        hostIp = effectiveIp,
                        controlPort = currentParty.controlPort,
                        p2pSsid = p2pState.groupSsid,
                        p2pPassphrase = p2pState.groupPassphrase
                    )
                }
            }
        }
        viewModelScope.launch {
            wifiDirectManager.events.collect { msg ->
                _snackbarMessages.tryEmit(msg)
            }
        }
        viewModelScope.launch {
            combine(
                discoveryManager.discoveredParties,
                discoveryManager.isScanning
            ) { parties, scanning -> parties to scanning }
                .collect { (parties, scanning) ->
                    _uiState.update { it.copy(discoveredParties = parties, isScanning = scanning) }
                }
        }
        viewModelScope.launch {
            hostServer.snapshot.collect { snap ->
                if (_uiState.value.role == PartyRole.HOST && snap != null) {
                    onPartySnapshotUpdated(snap, isHost = true)
                }
            }
        }
        viewModelScope.launch {
            guestClient.snapshot.collect { snap ->
                if (_uiState.value.role == PartyRole.GUEST && snap != null) {
                    onPartySnapshotUpdated(snap, isHost = false)
                }
            }
        }
        viewModelScope.launch {
            guestClient.events.collect { msg ->
                _snackbarMessages.tryEmit(msg)
            }
        }
        viewModelScope.launch {
            guestClient.isConnected.collect { connected ->
                if (!connected && _uiState.value.role == PartyRole.GUEST && !_uiState.value.isConnecting) {
                    leavePartyInternal(notifyMessage = "Lost connection to host")
                }
            }
        }
        viewModelScope.launch {
            combine(
                audioEngine.positionMs,
                audioEngine.durationMs,
                audioEngine.isPlaying,
                audioEngine.driftMs,
                audioEngine.syncStatus
            ) { pos, dur, playing, drift, status ->
                listOf(pos, dur, playing, drift, status)
            }.collect { values ->
                val pos = values[0] as Long
                val dur = values[1] as Long
                val playing = values[2] as Boolean
                val drift = values[3] as Long
                val status = values[4] as SyncLockStatus
                _uiState.update { state ->
                    state.copy(
                        playbackPositionMs = pos,
                        playbackDurationMs = dur,
                        isPlaying = playing,
                        syncTelemetry = SyncTelemetry(
                            clockOffsetMs = if (state.role == PartyRole.GUEST) guestClient.clockOffsetMs.value else 0L,
                            rttMs = if (state.role == PartyRole.GUEST) guestClient.rttMs.value else 0L,
                            driftMs = drift,
                            status = status
                        )
                    )
                }
            }
        }
    }

    fun refreshReadinessAndNetwork() {
        viewModelScope.launch(Dispatchers.IO) {
            val readiness = SetupReadinessManager.inspect(appContext)
            val info = NetworkUtils.inspectLocalNetwork(appContext)
            _uiState.update { it.copy(readiness = readiness, networkInfo = info) }
            if (readiness.isReadyForWifiDirect && !_uiState.value.isInParty && !_uiState.value.wifiDirect.isDiscoveringPeers) {
                wifiDirectManager.startPeerDiscovery()
            }
        }
    }

    fun refreshWifiDirectScan() {
        refreshReadinessAndNetwork()
        wifiDirectManager.startPeerDiscovery()
    }

    fun connectToWifiDirectPeer(peer: WifiDirectPeer) {
        pendingQrJoinPort = PartyProtocol.DEFAULT_CONTROL_PORT
        wifiDirectManager.connectToPeer(peer)
    }

    private fun handleWifiDirectConnectionFormed(ownerIp: String, isOwner: Boolean) {
        val state = _uiState.value
        if (isOwner && state.role == PartyRole.HOST) {
            hostServer.updateHostIp(ownerIp)
        } else if (!isOwner && state.role == PartyRole.NONE && !state.isConnecting) {
            // Guest phone joined the Host's Wi-Fi Direct group — auto-connect sync client!
            viewModelScope.launch {
                delay(450L)
                joinPartyByIp(ownerIp, pendingQrJoinPort)
            }
        }
    }

    fun updateProfile(displayName: String, avatarColor: Long) {
        viewModelScope.launch {
            prefsRepo.updateProfile(displayName, avatarColor)
            _snackbarMessages.tryEmit("Profile updated")
        }
    }

    fun toggleTheme() {
        viewModelScope.launch {
            prefsRepo.setDarkTheme(!_uiState.value.profile.darkTheme)
        }
    }

    fun startHostingParty(
        partyNameInput: String,
        queueMode: QueueMode,
        useWifiDirect: Boolean = true
    ) {
        viewModelScope.launch {
            val cleanName = partyNameInput.trim().ifBlank { "Summit Campfire" }.take(28)
            prefsRepo.updateDefaultPartyName(cleanName)
            leavePartyInternal(notifyMessage = null)

            val netInfo = withContext(Dispatchers.IO) { NetworkUtils.inspectLocalNetwork(appContext) }
            val initialHostIp = netInfo.localIp
                ?: if (useWifiDirect) "192.168.49.1" else "192.168.43.1"
            val profile = _uiState.value.profile
            val partyId = "pty_${UUID.randomUUID().toString().take(8)}"

            val mediaPort = withContext(Dispatchers.IO) { mediaHttpServer.start() }
            val hostMember = PartyMember(
                id = profile.memberId,
                name = profile.displayName,
                avatarColor = profile.avatarColor,
                isHost = true,
                rttMs = 0L,
                joinedAtMs = System.currentTimeMillis()
            )
            val controlPort = withContext(Dispatchers.IO) {
                hostServer.start(
                    partyId = partyId,
                    partyName = cleanName,
                    hostMember = hostMember,
                    hostIp = initialHostIp,
                    mediaPort = mediaPort,
                    initialQueueMode = queueMode
                )
            }

            audioEngine.setSyncMode(isHost = true) { 0L }
            discoveryManager.stopScanning()
            discoveryManager.startBroadcasting(
                serviceName = cleanName,
                controlPort = controlPort,
                payloadProvider = { hostServer.buildBeaconPayload() }
            )

            if (useWifiDirect && SetupReadinessManager.inspect(appContext).isReadyForWifiDirect) {
                wifiDirectManager.createPartyGroup(cleanName, controlPort)
            }

            regeneratePartyCodeAndQr(
                partyName = cleanName,
                hostIp = initialHostIp,
                controlPort = controlPort,
                p2pSsid = wifiDirectManager.state.value.groupSsid,
                p2pPassphrase = wifiDirectManager.state.value.groupPassphrase
            )

            _uiState.update {
                it.copy(
                    networkInfo = netInfo,
                    role = PartyRole.HOST,
                    party = hostServer.snapshot.value,
                    standalonePlayingTrackId = null
                )
            }
            PartyPlaybackService.startOrUpdate(
                appContext,
                partyName = cleanName,
                trackTitle = "Party Code: ${_uiState.value.partyCode}",
                roleLabel = "Host Master"
            )
            _snackbarMessages.tryEmit("Party \"$cleanName\" live! Share QR or code ${_uiState.value.partyCode}")
        }
    }

    fun joinByPartyCode(codeInput: String): Boolean {
        val decoded = PartyCodeTranslator.decode(codeInput)
        if (decoded == null) {
            _snackbarMessages.tryEmit("Check code — that party code doesn't look right")
            return false
        }
        joinPartyByIp(decoded.ip, decoded.port)
        return true
    }

    fun joinFromQrRawText(rawQrText: String): Boolean {
        val payload = QrCodeHelper.decodePayload(rawQrText)
        if (payload == null) {
            _snackbarMessages.tryEmit("That QR code isn't a TrailSync party code")
            return false
        }
        pendingQrJoinPort = payload.controlPort

        // If the QR carries Wi-Fi Direct group credentials and we aren't already on that subnet,
        // connect via Wi-Fi Direct automatically (Android 10+), which then auto-connects TCP!
        val localIp = _uiState.value.networkInfo.localIp
        val sameSubnet = localIp != null && localIp.substringBeforeLast('.') == payload.hostIp.substringBeforeLast('.')
        if (!sameSubnet && !payload.p2pSsid.isNullOrBlank() && !payload.p2pPassphrase.isNullOrBlank()) {
            val startedP2p = wifiDirectManager.connectToGroupByCredentials(
                ssid = payload.p2pSsid,
                passphrase = payload.p2pPassphrase
            )
            if (startedP2p) {
                _snackbarMessages.tryEmit("Joining \"${payload.partyName}\" over Wi-Fi Direct...")
                // Also try direct socket connect after a short grace period in case already linked
                viewModelScope.launch {
                    delay(2800L)
                    if (_uiState.value.role == PartyRole.NONE && !_uiState.value.isConnecting) {
                        joinPartyByIp(payload.hostIp, payload.controlPort)
                    }
                }
                return true
            }
        }

        joinPartyByIp(payload.hostIp, payload.controlPort)
        return true
    }

    fun joinDiscoveredParty(party: DiscoveredParty) {
        joinPartyByIp(party.hostIp, party.controlPort)
    }

    fun joinHotspotGateway() {
        val gateway = _uiState.value.networkInfo.hotspotGatewayIp ?: "192.168.43.1"
        joinPartyByIp(gateway, PartyProtocol.DEFAULT_CONTROL_PORT)
    }

    fun joinPartyByIp(hostIpRaw: String, controlPort: Int = PartyProtocol.DEFAULT_CONTROL_PORT) {
        val hostIp = hostIpRaw.trim()
        if (hostIp.isBlank()) {
            _snackbarMessages.tryEmit("Enter a valid Party Code")
            return
        }
        viewModelScope.launch {
            leavePartyInternal(notifyMessage = null, keepWifiDirectGroup = true)
            _uiState.update { it.copy(isConnecting = true) }
            val profile = _uiState.value.profile
            val member = PartyMember(
                id = profile.memberId,
                name = profile.displayName,
                avatarColor = profile.avatarColor,
                isHost = false,
                joinedAtMs = System.currentTimeMillis()
            )

            val result = guestClient.connect(hostIp, controlPort, member)
            if (result.isSuccess) {
                audioEngine.setSyncMode(isHost = false) { guestClient.clockOffsetMs.value }
                discoveryManager.stopScanning()
                wifiDirectManager.stopPeerDiscovery()
                val shortCode = PartyCodeTranslator.encode(hostIp, controlPort)
                _uiState.update {
                    it.copy(
                        role = PartyRole.GUEST,
                        partyCode = shortCode,
                        isConnecting = false,
                        standalonePlayingTrackId = null
                    )
                }
                PartyPlaybackService.startOrUpdate(
                    appContext,
                    partyName = "TrailSync Party",
                    trackTitle = "Synced • Code $shortCode",
                    roleLabel = "Synced Guest"
                )
                _snackbarMessages.tryEmit("Connected to party ($shortCode)")
            } else {
                _uiState.update { it.copy(isConnecting = false) }
                _snackbarMessages.tryEmit(
                    "Couldn't reach host — make sure Wi-Fi Direct or the same Hotspot is connected"
                )
            }
        }
    }

    fun leaveParty() {
        leavePartyInternal(notifyMessage = "Left the party")
    }

    private fun leavePartyInternal(notifyMessage: String?, keepWifiDirectGroup: Boolean = false) {
        audioEngine.stopPlayback()
        hostServer.stop()
        mediaHttpServer.stop()
        guestClient.disconnect()
        discoveryManager.stopBroadcasting()
        if (!keepWifiDirectGroup) {
            wifiDirectManager.leaveGroup()
        }
        PartyPlaybackService.stop(appContext)
        lastArtTrackId = null
        lastQrSignature = null
        downloadingTrackIds.clear()

        _uiState.update {
            it.copy(
                role = PartyRole.NONE,
                party = null,
                partyCode = "",
                partyQrBitmap = null,
                isConnecting = false,
                currentAlbumArt = null,
                activeTransfers = emptyMap()
            )
        }
        discoveryManager.startScanning()
        if (SetupReadinessManager.inspect(appContext).isReadyForWifiDirect) {
            wifiDirectManager.startPeerDiscovery()
        }
        if (notifyMessage != null) {
            _snackbarMessages.tryEmit(notifyMessage)
        }
    }

    private fun regeneratePartyCodeAndQr(
        partyName: String,
        hostIp: String,
        controlPort: Int,
        p2pSsid: String?,
        p2pPassphrase: String?
    ) {
        val code = PartyCodeTranslator.encode(hostIp, controlPort)
        val sig = "$partyName|$hostIp|$controlPort|$p2pSsid|$p2pPassphrase"
        if (sig == lastQrSignature && _uiState.value.partyQrBitmap != null) {
            _uiState.update { it.copy(partyCode = code) }
            return
        }
        lastQrSignature = sig
        _uiState.update { it.copy(partyCode = code) }
        viewModelScope.launch(Dispatchers.Default) {
            val payload = PartyQrPayload(
                partyName = partyName,
                hostIp = hostIp,
                controlPort = controlPort,
                partyCode = code,
                p2pSsid = p2pSsid,
                p2pPassphrase = p2pPassphrase
            )
            val qrText = QrCodeHelper.encodePayload(payload)
            val bmp = QrCodeHelper.generateQrBitmap(qrText, sizePx = 640)
            _uiState.update { it.copy(partyCode = code, partyQrBitmap = bmp) }
        }
    }

    fun addLocalAudioUris(uris: List<Uri>) {
        if (uris.isEmpty()) return
        val state = _uiState.value
        val party = state.party ?: return
        if (!state.isMyTurn) {
            val dj = state.currentDjName ?: "another crew member"
            _snackbarMessages.tryEmit("Hold up — it's $dj's turn to pick a track!")
            return
        }

        viewModelScope.launch {
            val toImport = if (party.queueMode == QueueMode.TURN_BY_TURN && party.members.size > 1) {
                uris.take(1)
            } else {
                uris
            }
            for (uri in toImport) {
                val res = AudioMetadataHelper.importAudioUri(
                    context = appContext,
                    uri = uri,
                    cacheDir = partyCacheDir,
                    addedById = state.profile.memberId,
                    addedByName = state.profile.displayName
                )
                res.onSuccess { imported ->
                    submitImportedTrack(imported.track, imported.cachedFile)
                }.onFailure { err ->
                    _snackbarMessages.tryEmit("Failed to read audio: ${err.message}")
                }
            }
        }
    }

    fun addGeneratedTrailGroove(preset: TrailGroovePreset) {
        val state = _uiState.value
        if (state.party == null) return
        if (!state.isMyTurn) {
            val dj = state.currentDjName ?: "another crew member"
            _snackbarMessages.tryEmit("Wait for your turn — $dj is DJ right now")
            return
        }
        viewModelScope.launch {
            _uiState.update { it.copy(isGeneratingTrack = true) }
            val res = AudioMetadataHelper.generateOfflineTrailGroove(
                preset = preset,
                cacheDir = partyCacheDir,
                addedById = state.profile.memberId,
                addedByName = state.profile.displayName
            )
            _uiState.update { it.copy(isGeneratingTrack = false) }
            res.onSuccess { imported ->
                submitImportedTrack(imported.track, imported.cachedFile)
            }.onFailure { err ->
                _snackbarMessages.tryEmit("Could not synthesize track: ${err.message}")
            }
        }
    }

    fun addSavedTrackToParty(saved: SavedTrack) {
        val state = _uiState.value
        if (state.party == null) {
            _snackbarMessages.tryEmit("Host or join a party first to share this track")
            return
        }
        if (!state.isMyTurn) {
            val dj = state.currentDjName ?: "another hiker"
            _snackbarMessages.tryEmit("Wait for your turn — $dj is DJ right now")
            return
        }
        val file = File(saved.localPath)
        if (!file.exists()) {
            _snackbarMessages.tryEmit("Saved audio file is missing")
            return
        }
        viewModelScope.launch {
            val trackId = "trk_${UUID.randomUUID().toString().replace("-", "").take(12)}"
            val dest = File(partyCacheDir, "$trackId.audio")
            withContext(Dispatchers.IO) { file.copyTo(dest, overwrite = true) }
            val track = PartyTrack(
                id = trackId,
                title = saved.title,
                artist = saved.artist,
                durationMs = saved.durationMs,
                fileSizeBytes = dest.length(),
                mimeType = saved.mimeType,
                fileName = file.name,
                addedById = state.profile.memberId,
                addedByName = state.profile.displayName,
                addedAtMs = System.currentTimeMillis()
            )
            submitImportedTrack(track, dest)
        }
    }

    private suspend fun submitImportedTrack(track: PartyTrack, cachedFile: File) {
        val state = _uiState.value
        val party = state.party ?: return
        if (state.role == PartyRole.HOST) {
            mediaHttpServer.registerTrackFile(track.id, cachedFile, track.mimeType)
            val addRes = hostServer.addTrack(track)
            if (addRes.isSuccess) {
                _snackbarMessages.tryEmit("Added \"${track.title}\" to party queue")
            } else {
                _snackbarMessages.tryEmit(addRes.exceptionOrNull()?.message ?: "Could not add track")
            }
        } else if (state.role == PartyRole.GUEST) {
            val uploadRes = guestClient.uploadTrackToHost(
                hostIp = party.hostIp,
                mediaPort = party.mediaPort,
                track = track,
                sourceFile = cachedFile,
                onProgress = { progress -> updateTransferProgress(progress) }
            )
            clearTransferLater(track.id)
            if (uploadRes.isSuccess) {
                guestClient.sendAddTrack(track)
                _snackbarMessages.tryEmit("Beamed \"${track.title}\" to the crew!")
            } else {
                _snackbarMessages.tryEmit("Upload failed: ${uploadRes.exceptionOrNull()?.message}")
            }
        }
    }

    fun togglePlayPause() {
        val state = _uiState.value
        if (state.role == PartyRole.HOST) {
            hostServer.hostTogglePlayPause(audioEngine.getCurrentPositionMs())
        } else if (state.standalonePlayingTrackId != null) {
            audioEngine.toggleStandalonePlayPause()
        }
    }

    fun seekTo(positionMs: Long) {
        val state = _uiState.value
        if (state.role == PartyRole.HOST) {
            hostServer.hostSeekTo(positionMs)
        } else if (state.standalonePlayingTrackId != null) {
            audioEngine.seekStandalone(positionMs)
        }
    }

    fun skipToNextAsHost() {
        if (_uiState.value.role == PartyRole.HOST) {
            hostServer.hostAdvanceNextTrack(autoPlay = true)
        }
    }

    fun playQueueIndexAsHost(index: Int) {
        if (_uiState.value.role == PartyRole.HOST) {
            hostServer.hostPlayTrackAt(index)
        }
    }

    fun toggleVoteSkip() {
        val state = _uiState.value
        val memberId = state.profile.memberId
        when (state.role) {
            PartyRole.HOST -> {
                val skipped = hostServer.toggleVoteSkip(memberId)
                if (skipped) _snackbarMessages.tryEmit("Vote passed — skipping track!")
            }
            PartyRole.GUEST -> guestClient.sendVoteSkip(memberId)
            PartyRole.NONE -> Unit
        }
    }

    fun toggleLikeTrack(trackId: String) {
        val state = _uiState.value
        val memberId = state.profile.memberId
        when (state.role) {
            PartyRole.HOST -> hostServer.toggleLikeTrack(memberId, trackId)
            PartyRole.GUEST -> guestClient.sendToggleLike(memberId, trackId)
            PartyRole.NONE -> Unit
        }
    }

    fun setQueueMode(mode: QueueMode) {
        if (_uiState.value.role == PartyRole.HOST) {
            hostServer.setQueueMode(mode)
            val label = if (mode == QueueMode.TURN_BY_TURN) "Turn-by-Turn DJ" else "Open Queue"
            _snackbarMessages.tryEmit("Switched to $label mode")
        }
    }

    fun passDjTurn() {
        val state = _uiState.value
        val memberId = state.profile.memberId
        when (state.role) {
            PartyRole.HOST -> hostServer.passTurn(memberId)
            PartyRole.GUEST -> guestClient.sendPassTurn(memberId)
            PartyRole.NONE -> Unit
        }
    }

    fun saveTrackOffline(track: PartyTrack) {
        val state = _uiState.value
        val party = state.party ?: return
        viewModelScope.launch {
            val cached = getLocalCachedFile(track.id)
            val sourceFile = if (cached != null && cached.exists()) {
                cached
            } else if (state.role == PartyRole.GUEST) {
                val target = File(partyCacheDir, "${track.id}.audio")
                val dl = guestClient.downloadTrackFromHost(
                    hostIp = party.hostIp,
                    mediaPort = party.mediaPort,
                    track = track,
                    destFile = target,
                    onProgress = { progress -> updateTransferProgress(progress) }
                )
                clearTransferLater(track.id)
                dl.getOrElse { err ->
                    _snackbarMessages.tryEmit("Download failed: ${err.message}")
                    return@launch
                }
            } else {
                _snackbarMessages.tryEmit("Track audio not found locally")
                return@launch
            }

            val savedRes = savedTracksRepo.saveFromLocalFile(
                track = track,
                sourceFile = sourceFile,
                partyName = party.partyName
            )
            savedRes.onSuccess { saved ->
                val extra = if (saved.exportedToMusic) " & Music/TrailSync" else ""
                _snackbarMessages.tryEmit("Saved \"${saved.title}\" offline$extra")
            }.onFailure { err ->
                _snackbarMessages.tryEmit("Save failed: ${err.message}")
            }
        }
    }

    fun playSavedTrackStandalone(saved: SavedTrack) {
        if (_uiState.value.isInParty) {
            _snackbarMessages.tryEmit("Leave the current party to play saved tracks solo, or add it to the party queue")
            return
        }
        val file = File(saved.localPath)
        if (!file.exists()) {
            _snackbarMessages.tryEmit("Audio file missing")
            return
        }
        if (_uiState.value.standalonePlayingTrackId == saved.id) {
            audioEngine.toggleStandalonePlayPause()
        } else {
            _uiState.update { it.copy(standalonePlayingTrackId = saved.id) }
            audioEngine.playStandaloneFile(file, saved.id, saved.durationMs)
        }
    }

    fun stopStandalonePlayback() {
        if (!_uiState.value.isInParty) {
            audioEngine.stopPlayback()
            _uiState.update { it.copy(standalonePlayingTrackId = null) }
        }
    }

    fun deleteSavedTrack(trackId: String) {
        viewModelScope.launch {
            if (_uiState.value.standalonePlayingTrackId == trackId) {
                stopStandalonePlayback()
            }
            savedTracksRepo.deleteTrack(trackId)
            _snackbarMessages.tryEmit("Removed saved track")
        }
    }

    private fun onPartySnapshotUpdated(snap: PartySnapshot, isHost: Boolean) {
        val code = PartyCodeTranslator.encode(snap.hostIp, snap.controlPort)
        _uiState.update { it.copy(party = snap, partyCode = code) }
        if (isHost) {
            regeneratePartyCodeAndQr(
                partyName = snap.partyName,
                hostIp = snap.hostIp,
                controlPort = snap.controlPort,
                p2pSsid = _uiState.value.wifiDirect.groupSsid,
                p2pPassphrase = _uiState.value.wifiDirect.groupPassphrase
            )
        }
        val activeTrack = snap.currentTrack
        PartyPlaybackService.startOrUpdate(
            appContext,
            partyName = snap.partyName,
            trackTitle = activeTrack?.let { "${it.title} — ${it.artist}" } ?: "Code: $code • Waiting for tracks",
            roleLabel = if (isHost) "Host • ${snap.members.size} crew" else "Synced • ${snap.members.size} crew"
        )

        if (activeTrack == null) {
            audioEngine.stopPlayback()
            lastArtTrackId = null
            _uiState.update { it.copy(currentAlbumArt = null) }
            return
        }

        val localFile = getLocalCachedFile(activeTrack.id)
        if (localFile != null && localFile.exists()) {
            loadAlbumArtIfNeeded(activeTrack.id, localFile)
            audioEngine.applySyncState(
                playback = snap.playback,
                localAudioFile = localFile,
                knownDurationMs = activeTrack.durationMs
            )
        } else if (!isHost) {
            audioEngine.applySyncState(
                playback = snap.playback,
                localAudioFile = null,
                knownDurationMs = activeTrack.durationMs
            )
            prefetchTrackFromHost(snap, activeTrack, applyImmediately = true)
        }

        if (!isHost) {
            val nextTrack = snap.queue.getOrNull(snap.currentTrackIndex + 1)
            if (nextTrack != null && getLocalCachedFile(nextTrack.id) == null) {
                prefetchTrackFromHost(snap, nextTrack, applyImmediately = false)
            }
        }
    }

    private fun prefetchTrackFromHost(
        snap: PartySnapshot,
        track: PartyTrack,
        applyImmediately: Boolean
    ) {
        if (!downloadingTrackIds.add(track.id)) return
        viewModelScope.launch {
            try {
                val dest = File(partyCacheDir, "${track.id}.audio")
                val res = guestClient.downloadTrackFromHost(
                    hostIp = snap.hostIp,
                    mediaPort = snap.mediaPort,
                    track = track,
                    destFile = dest,
                    onProgress = { progress -> updateTransferProgress(progress) }
                )
                clearTransferLater(track.id)
                res.onSuccess { file ->
                    val latest = _uiState.value.party
                    if (applyImmediately && latest != null && latest.currentTrack?.id == track.id) {
                        loadAlbumArtIfNeeded(track.id, file)
                        audioEngine.applySyncState(
                            playback = latest.playback,
                            localAudioFile = file,
                            knownDurationMs = track.durationMs
                        )
                    }
                }
            } finally {
                downloadingTrackIds.remove(track.id)
            }
        }
    }

    private fun handleTrackCompleted() {
        val state = _uiState.value
        if (state.role == PartyRole.HOST) {
            hostServer.hostAdvanceNextTrack(autoPlay = true)
        } else if (!state.isInParty && state.standalonePlayingTrackId != null) {
            _uiState.update { it.copy(standalonePlayingTrackId = null) }
        }
    }

    private fun getLocalCachedFile(trackId: String): File? {
        mediaHttpServer.getTrackFile(trackId)?.let { return it }
        val file = File(partyCacheDir, "$trackId.audio")
        return file.takeIf { it.exists() && it.length() > 0L }
    }

    private fun loadAlbumArtIfNeeded(trackId: String, file: File) {
        if (lastArtTrackId == trackId) return
        lastArtTrackId = trackId
        viewModelScope.launch(Dispatchers.IO) {
            val art = AudioMetadataHelper.extractEmbeddedArt(file.absolutePath)
            _uiState.update { it.copy(currentAlbumArt = art) }
        }
    }

    private fun updateTransferProgress(progress: TransferProgress) {
        _uiState.update { state ->
            state.copy(activeTransfers = state.activeTransfers + (progress.trackId to progress))
        }
    }

    private fun clearTransferLater(trackId: String) {
        viewModelScope.launch {
            delay(1800L)
            _uiState.update { state ->
                state.copy(activeTransfers = state.activeTransfers - trackId)
            }
        }
    }

    override fun onCleared() {
        super.onCleared()
        networkRefreshJob?.cancel()
        audioEngine.stopPlayback()
        hostServer.stop()
        mediaHttpServer.stop()
        guestClient.disconnect()
        discoveryManager.stopBroadcasting()
        discoveryManager.stopScanning()
        wifiDirectManager.release()
        PartyPlaybackService.stop(appContext)
    }
}
