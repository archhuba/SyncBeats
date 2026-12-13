package com.example.network

import android.annotation.SuppressLint
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.net.NetworkInfo
import android.net.wifi.WpsInfo
import android.net.wifi.p2p.WifiP2pConfig
import android.net.wifi.p2p.WifiP2pDevice
import android.net.wifi.p2p.WifiP2pGroup
import android.net.wifi.p2p.WifiP2pInfo
import android.net.wifi.p2p.WifiP2pManager
import android.net.wifi.p2p.nsd.WifiP2pDnsSdServiceInfo
import android.os.Build
import android.os.Looper
import android.util.Log
import androidx.core.content.ContextCompat
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update

data class WifiDirectPeer(
    val deviceName: String,
    val deviceAddress: String,
    val isGroupOwner: Boolean,
    val status: Int
)

data class WifiDirectState(
    val isSupported: Boolean = false,
    val isP2pEnabled: Boolean = false,
    val isDiscoveringPeers: Boolean = false,
    val isGroupFormed: Boolean = false,
    val isGroupOwner: Boolean = false,
    val groupOwnerIp: String? = null,
    val groupSsid: String? = null,
    val groupPassphrase: String? = null,
    val p2pClientsCount: Int = 0,
    val peers: List<WifiDirectPeer> = emptyList(),
    val statusLabel: String = "Wi-Fi Direct ready"
)

/**
 * Full Android Wi-Fi P2P (Wi-Fi Direct) manager enabling direct offline phone-to-phone
 * party groups without needing a cellular signal, router, or manual hotspot setup.
 */
class WifiDirectManager(private val context: Context) {

    private val tag = "WifiDirectManager"
    private val appContext = context.applicationContext

    private val manager: WifiP2pManager? =
        appContext.getSystemService(Context.WIFI_P2P_SERVICE) as? WifiP2pManager
    private var channel: WifiP2pManager.Channel? = null

    private val _state = MutableStateFlow(WifiDirectState(isSupported = manager != null))
    val state: StateFlow<WifiDirectState> = _state.asStateFlow()

    private val _events = MutableSharedFlow<String>(extraBufferCapacity = 16)
    val events: SharedFlow<String> = _events.asSharedFlow()

    private var isRegistered = false
    private var activeServiceInfo: WifiP2pDnsSdServiceInfo? = null
    private var onGroupOwnerIpDiscovered: ((ip: String, isOwner: Boolean) -> Unit)? = null

    private val peerListListener = WifiP2pManager.PeerListListener { peerList ->
        val mapped = peerList.deviceList.map { device ->
            WifiDirectPeer(
                deviceName = device.deviceName.ifBlank { "Nearby Android" },
                deviceAddress = device.deviceAddress,
                isGroupOwner = device.isGroupOwner,
                status = device.status
            )
        }.sortedByDescending { it.isGroupOwner }
        _state.update { it.copy(peers = mapped) }
    }

    private val connectionInfoListener = WifiP2pManager.ConnectionInfoListener { info: WifiP2pInfo? ->
        if (info == null) return@ConnectionInfoListener
        val ownerIp = info.groupOwnerAddress?.hostAddress
        _state.update {
            it.copy(
                isGroupFormed = info.groupFormed,
                isGroupOwner = info.isGroupOwner,
                groupOwnerIp = ownerIp,
                statusLabel = when {
                    info.groupFormed && info.isGroupOwner -> "Wi-Fi Direct Host active (${ownerIp ?: "192.168.49.1"})"
                    info.groupFormed -> "Connected via Wi-Fi Direct (${ownerIp ?: "Host"})"
                    else -> "Wi-Fi Direct idle"
                }
            )
        }
        if (info.groupFormed && !ownerIp.isNullOrBlank()) {
            requestGroupCredentials()
            onGroupOwnerIpDiscovered?.invoke(ownerIp, info.isGroupOwner)
        }
    }

    private val p2pReceiver = object : BroadcastReceiver() {
        @SuppressLint("MissingPermission")
        override fun onReceive(ctx: Context?, intent: Intent?) {
            when (intent?.action) {
                WifiP2pManager.WIFI_P2P_STATE_CHANGED_ACTION -> {
                    val p2pState = intent.getIntExtra(WifiP2pManager.EXTRA_WIFI_STATE, -1)
                    val enabled = p2pState == WifiP2pManager.WIFI_P2P_STATE_ENABLED
                    _state.update {
                        it.copy(
                            isP2pEnabled = enabled,
                            statusLabel = if (enabled) "Wi-Fi Direct ready" else "Turn on Wi-Fi for Wi-Fi Direct"
                        )
                    }
                }

                WifiP2pManager.WIFI_P2P_PEERS_CHANGED_ACTION -> {
                    if (SetupReadinessManager.hasNearbyWifiPermission(appContext)) {
                        runCatching {
                            channel?.let { ch -> manager?.requestPeers(ch, peerListListener) }
                        }
                    }
                }

                WifiP2pManager.WIFI_P2P_CONNECTION_CHANGED_ACTION -> {
                    @Suppress("DEPRECATION")
                    val netInfo = intent.getParcelableExtra<NetworkInfo>(WifiP2pManager.EXTRA_NETWORK_INFO)
                    if (netInfo?.isConnected == true) {
                        runCatching {
                            channel?.let { ch -> manager?.requestConnectionInfo(ch, connectionInfoListener) }
                        }
                    } else {
                        _state.update {
                            it.copy(
                                isGroupFormed = false,
                                isGroupOwner = false,
                                groupOwnerIp = null,
                                groupSsid = null,
                                groupPassphrase = null,
                                p2pClientsCount = 0
                            )
                        }
                    }
                }
            }
        }
    }

    fun initialize(onConnectionFormed: (ownerIp: String, isOwner: Boolean) -> Unit) {
        onGroupOwnerIpDiscovered = onConnectionFormed
        if (manager == null) {
            _state.update { it.copy(isSupported = false, statusLabel = "Wi-Fi Direct unavailable on device") }
            return
        }
        if (channel == null) {
            channel = manager.initialize(appContext, Looper.getMainLooper()) {
                Log.w(tag, "Wi-Fi Direct channel disconnected")
            }
        }
        if (!isRegistered) {
            val filter = IntentFilter().apply {
                addAction(WifiP2pManager.WIFI_P2P_STATE_CHANGED_ACTION)
                addAction(WifiP2pManager.WIFI_P2P_PEERS_CHANGED_ACTION)
                addAction(WifiP2pManager.WIFI_P2P_CONNECTION_CHANGED_ACTION)
                addAction(WifiP2pManager.WIFI_P2P_THIS_DEVICE_CHANGED_ACTION)
            }
            runCatching {
                ContextCompat.registerReceiver(
                    appContext,
                    p2pReceiver,
                    filter,
                    ContextCompat.RECEIVER_NOT_EXPORTED
                )
                isRegistered = true
            }
        }
        refreshConnectionInfo()
    }

    @SuppressLint("MissingPermission")
    fun createPartyGroup(partyName: String, controlPort: Int) {
        val mgr = manager ?: return
        val ch = channel ?: return
        if (!SetupReadinessManager.hasNearbyWifiPermission(appContext)) {
            _events.tryEmit("Grant Nearby Wi-Fi permission to start Wi-Fi Direct")
            return
        }

        _state.update { it.copy(statusLabel = "Creating Wi-Fi Direct party group...") }

        // Register a local P2P DNS-SD service record so peers identify TrailSync immediately
        runCatching {
            activeServiceInfo?.let { mgr.removeLocalService(ch, it, null) }
            val txtRecord = mapOf(
                "party" to partyName.take(24),
                "port" to controlPort.toString()
            )
            val svc = WifiP2pDnsSdServiceInfo.newInstance(
                "TrailSync",
                "_trailsync._tcp",
                txtRecord
            )
            activeServiceInfo = svc
            mgr.addLocalService(ch, svc, null)
        }

        // Remove any stale group first, then create a fresh Group Owner network
        mgr.removeGroup(ch, object : WifiP2pManager.ActionListener {
            override fun onSuccess() = createGroupNow(mgr, ch)
            override fun onFailure(reason: Int) = createGroupNow(mgr, ch)
        })
    }

    @SuppressLint("MissingPermission")
    private fun createGroupNow(mgr: WifiP2pManager, ch: WifiP2pManager.Channel) {
        mgr.createGroup(ch, object : WifiP2pManager.ActionListener {
            override fun onSuccess() {
                _state.update { it.copy(statusLabel = "Wi-Fi Direct Group Owner active") }
                refreshConnectionInfo()
                requestGroupCredentials()
            }

            override fun onFailure(reason: Int) {
                val msg = p2pReasonToText(reason)
                Log.w(tag, "createGroup failed: $msg")
                _state.update { it.copy(statusLabel = "LAN / Hotspot ready (P2P: $msg)") }
            }
        })
    }

    @SuppressLint("MissingPermission")
    fun startPeerDiscovery() {
        val mgr = manager ?: return
        val ch = channel ?: return
        if (!SetupReadinessManager.hasNearbyWifiPermission(appContext)) return

        _state.update { it.copy(isDiscoveringPeers = true, statusLabel = "Scanning nearby Wi-Fi Direct phones...") }
        mgr.discoverPeers(ch, object : WifiP2pManager.ActionListener {
            override fun onSuccess() {
                runCatching { mgr.requestPeers(ch, peerListListener) }
            }

            override fun onFailure(reason: Int) {
                _state.update {
                    it.copy(
                        isDiscoveringPeers = false,
                        statusLabel = "Wi-Fi Direct scan paused (${p2pReasonToText(reason)})"
                    )
                }
            }
        })
    }

    @SuppressLint("MissingPermission")
    fun stopPeerDiscovery() {
        val mgr = manager ?: return
        val ch = channel ?: return
        _state.update { it.copy(isDiscoveringPeers = false) }
        runCatching { mgr.stopPeerDiscovery(ch, null) }
    }

    @SuppressLint("MissingPermission")
    fun connectToPeer(peer: WifiDirectPeer) {
        val mgr = manager ?: return
        val ch = channel ?: return
        if (!SetupReadinessManager.hasNearbyWifiPermission(appContext)) {
            _events.tryEmit("Nearby Wi-Fi permission is required for Wi-Fi Direct")
            return
        }

        val config = WifiP2pConfig().apply {
            deviceAddress = peer.deviceAddress
            wps.setup = WpsInfo.PBC
            groupOwnerIntent = 0 // Prefer joining the Host as a guest client
        }
        _state.update { it.copy(statusLabel = "Connecting to ${peer.deviceName}...") }
        mgr.connect(ch, config, object : WifiP2pManager.ActionListener {
            override fun onSuccess() {
                _events.tryEmit("Wi-Fi Direct invite sent to ${peer.deviceName}")
            }

            override fun onFailure(reason: Int) {
                _events.tryEmit("Wi-Fi Direct connect failed: ${p2pReasonToText(reason)}")
            }
        })
    }

    /**
     * Joins a Host's Wi-Fi Direct group directly via SSID + Passphrase embedded in the Host's QR code
     * (Android 10+ / API 29+). Zero manual Wi-Fi password typing!
     */
    @SuppressLint("MissingPermission")
    fun connectToGroupByCredentials(ssid: String, passphrase: String): Boolean {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.Q) return false
        val mgr = manager ?: return false
        val ch = channel ?: return false
        if (!SetupReadinessManager.hasNearbyWifiPermission(appContext)) return false

        return try {
            val config = WifiP2pConfig.Builder()
                .setNetworkName(ssid)
                .setPassphrase(passphrase)
                .build()
            _state.update { it.copy(statusLabel = "Joining Wi-Fi Direct group...") }
            mgr.connect(ch, config, object : WifiP2pManager.ActionListener {
                override fun onSuccess() {
                    _events.tryEmit("Joining Host's Wi-Fi Direct network...")
                }

                override fun onFailure(reason: Int) {
                    _events.tryEmit("Wi-Fi Direct QR join failed (${p2pReasonToText(reason)}) — trying direct LAN")
                }
            })
            true
        } catch (e: Exception) {
            Log.w(tag, "Credential connect error: ${e.message}")
            false
        }
    }

    @SuppressLint("MissingPermission")
    fun leaveGroup() {
        val mgr = manager ?: return
        val ch = channel ?: return
        runCatching {
            activeServiceInfo?.let { mgr.removeLocalService(ch, it, null) }
            activeServiceInfo = null
            mgr.cancelConnect(ch, null)
            mgr.removeGroup(ch, null)
        }
        _state.update {
            it.copy(
                isGroupFormed = false,
                isGroupOwner = false,
                groupOwnerIp = null,
                groupSsid = null,
                groupPassphrase = null,
                p2pClientsCount = 0,
                statusLabel = "Wi-Fi Direct ready"
            )
        }
    }

    @SuppressLint("MissingPermission")
    fun refreshConnectionInfo() {
        val mgr = manager ?: return
        val ch = channel ?: return
        if (!SetupReadinessManager.hasNearbyWifiPermission(appContext)) return
        runCatching { mgr.requestConnectionInfo(ch, connectionInfoListener) }
    }

    @SuppressLint("MissingPermission")
    private fun requestGroupCredentials() {
        val mgr = manager ?: return
        val ch = channel ?: return
        if (!SetupReadinessManager.hasNearbyWifiPermission(appContext)) return
        runCatching {
            mgr.requestGroupInfo(ch) { group: WifiP2pGroup? ->
                if (group != null) {
                    _state.update {
                        it.copy(
                            groupSsid = group.networkName,
                            groupPassphrase = group.passphrase,
                            p2pClientsCount = group.clientList?.size ?: 0
                        )
                    }
                }
            }
        }
    }

    fun release() {
        stopPeerDiscovery()
        leaveGroup()
        if (isRegistered) {
            runCatching { appContext.unregisterReceiver(p2pReceiver) }
            isRegistered = false
        }
    }

    private fun p2pReasonToText(reason: Int): String = when (reason) {
        WifiP2pManager.P2P_UNSUPPORTED -> "Unsupported on device"
        WifiP2pManager.BUSY -> "Wi-Fi busy, retrying"
        else -> "Check Wi-Fi is ON"
    }
}
