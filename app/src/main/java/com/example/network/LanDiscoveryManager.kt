package com.example.network

import android.content.Context
import android.net.nsd.NsdManager
import android.net.nsd.NsdServiceInfo
import android.net.wifi.WifiManager
import android.util.Log
import com.example.model.DiscoveredParty
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import org.json.JSONObject
import java.net.DatagramPacket
import java.net.DatagramSocket
import java.net.InetSocketAddress
import java.net.SocketTimeoutException

class LanDiscoveryManager(
    private val context: Context,
    private val scope: CoroutineScope
) {
    private val tag = "LanDiscoveryManager"
    private val nsdManager: NsdManager? =
        context.applicationContext.getSystemService(Context.NSD_SERVICE) as? NsdManager

    private val _discoveredParties = MutableStateFlow<List<DiscoveredParty>>(emptyList())
    val discoveredParties: StateFlow<List<DiscoveredParty>> = _discoveredParties.asStateFlow()

    private val _isScanning = MutableStateFlow(false)
    val isScanning: StateFlow<Boolean> = _isScanning.asStateFlow()

    private var broadcastJob: Job? = null
    private var listenerJob: Job? = null
    private var pruneJob: Job? = null
    private var multicastLock: WifiManager.MulticastLock? = null
    private var nsdRegistrationListener: NsdManager.RegistrationListener? = null
    private var nsdDiscoveryListener: NsdManager.DiscoveryListener? = null
    private var currentBroadcastPayloadProvider: (() -> JSONObject?)? = null

    fun startBroadcasting(
        serviceName: String,
        controlPort: Int,
        payloadProvider: () -> JSONObject?
    ) {
        stopBroadcasting()
        currentBroadcastPayloadProvider = payloadProvider
        multicastLock = NetworkUtils.acquireMulticastLock(context)

        // 1. Register mDNS/NSD service
        runCatching {
            val serviceInfo = NsdServiceInfo().apply {
                this.serviceName = "TrailSync_${serviceName.take(18)}"
                this.serviceType = PartyProtocol.NSD_SERVICE_TYPE
                this.port = controlPort
            }
            val listener = object : NsdManager.RegistrationListener {
                override fun onServiceRegistered(info: NsdServiceInfo) {
                    Log.d(tag, "NSD registered: ${info.serviceName}")
                }
                override fun onRegistrationFailed(info: NsdServiceInfo, errorCode: Int) {
                    Log.w(tag, "NSD registration failed: $errorCode")
                }
                override fun onServiceUnregistered(info: NsdServiceInfo) = Unit
                override fun onUnregistrationFailed(info: NsdServiceInfo, errorCode: Int) = Unit
            }
            nsdRegistrationListener = listener
            nsdManager?.registerService(serviceInfo, NsdManager.PROTOCOL_DNS_SD, listener)
        }

        // 2. Broadcast UDP discovery beacon every 1.5s across all local/hotspot interfaces
        broadcastJob = scope.launch(Dispatchers.IO) {
            var socket: DatagramSocket? = null
            try {
                socket = DatagramSocket().apply { broadcast = true }
                while (isActive) {
                    val payload = currentBroadcastPayloadProvider?.invoke()
                    if (payload != null) {
                        val bytes = payload.toString().toByteArray(Charsets.UTF_8)
                        val targets = NetworkUtils.getBroadcastAddresses()
                        for (addr in targets) {
                            runCatching {
                                val packet = DatagramPacket(
                                    bytes,
                                    bytes.size,
                                    addr,
                                    PartyProtocol.UDP_DISCOVERY_PORT
                                )
                                socket.send(packet)
                            }
                        }
                    }
                    delay(1500L)
                }
            } catch (e: Exception) {
                Log.w(tag, "UDP broadcast loop ended: ${e.message}")
            } finally {
                runCatching { socket?.close() }
            }
        }
    }

    fun stopBroadcasting() {
        broadcastJob?.cancel()
        broadcastJob = null
        currentBroadcastPayloadProvider = null
        nsdRegistrationListener?.let { listener ->
            runCatching { nsdManager?.unregisterService(listener) }
        }
        nsdRegistrationListener = null
        if (listenerJob == null) {
            NetworkUtils.releaseMulticastLock(multicastLock)
            multicastLock = null
        }
    }

    fun startScanning(ignorePartyId: String? = null) {
        if (_isScanning.value) return
        _isScanning.value = true
        if (multicastLock == null) {
            multicastLock = NetworkUtils.acquireMulticastLock(context)
        }

        // 1. UDP listener for instant hotspot & LAN beacons
        listenerJob = scope.launch(Dispatchers.IO) {
            var socket: DatagramSocket? = null
            try {
                socket = DatagramSocket(null).apply {
                    reuseAddress = true
                    broadcast = true
                    soTimeout = 1200
                    bind(InetSocketAddress(PartyProtocol.UDP_DISCOVERY_PORT))
                }
                val buffer = ByteArray(4096)
                while (isActive) {
                    try {
                        val packet = DatagramPacket(buffer, buffer.size)
                        socket.receive(packet)
                        val text = String(packet.data, 0, packet.length, Charsets.UTF_8)
                        val json = JSONObject(text)
                        if (json.optString("magic") == "TRAILSYNC_BEACON") {
                            val partyId = json.optString("partyId")
                            if (partyId.isNotEmpty() && partyId != ignorePartyId) {
                                val senderIp = packet.address?.hostAddress
                                    ?: json.optString("hostIp")
                                if (senderIp.isNotEmpty()) {
                                    upsertDiscoveredParty(
                                        DiscoveredParty(
                                            partyId = partyId,
                                            partyName = json.optString("partyName", "Trail Party"),
                                            hostName = json.optString("hostName", "Host"),
                                            hostIp = senderIp,
                                            controlPort = json.optInt("controlPort", PartyProtocol.DEFAULT_CONTROL_PORT),
                                            mediaPort = json.optInt("mediaPort", PartyProtocol.DEFAULT_MEDIA_PORT),
                                            memberCount = json.optInt("memberCount", 1),
                                            lastSeenMs = System.currentTimeMillis()
                                        )
                                    )
                                }
                            }
                        }
                    } catch (_: SocketTimeoutException) {
                        // Normal read timeout to check coroutine cancellation
                    } catch (e: Exception) {
                        if (isActive) Log.w(tag, "Beacon parse error: ${e.message}")
                    }
                }
            } catch (e: Exception) {
                Log.w(tag, "UDP listener failed: ${e.message}")
            } finally {
                runCatching { socket?.close() }
            }
        }

        // 2. NSD mDNS browsing fallback
        runCatching {
            val discoveryListener = object : NsdManager.DiscoveryListener {
                override fun onDiscoveryStarted(regType: String) = Unit
                override fun onServiceFound(serviceInfo: NsdServiceInfo) {
                    if (serviceInfo.serviceType.contains("trailsync")) {
                        runCatching {
                            @Suppress("DEPRECATION")
                            nsdManager?.resolveService(serviceInfo, object : NsdManager.ResolveListener {
                                override fun onResolveFailed(info: NsdServiceInfo, errorCode: Int) = Unit
                                override fun onServiceResolved(info: NsdServiceInfo) {
                                    @Suppress("DEPRECATION")
                                    val ip = info.host?.hostAddress ?: return
                                    val cleanName = info.serviceName.removePrefix("TrailSync_")
                                    upsertDiscoveredParty(
                                        DiscoveredParty(
                                            partyId = "nsd_$ip",
                                            partyName = cleanName.ifBlank { "Nearby Party" },
                                            hostName = "LAN Host",
                                            hostIp = ip,
                                            controlPort = info.port,
                                            mediaPort = PartyProtocol.DEFAULT_MEDIA_PORT,
                                            memberCount = 1,
                                            lastSeenMs = System.currentTimeMillis()
                                        )
                                    )
                                }
                            })
                        }
                    }
                }

                override fun onServiceLost(serviceInfo: NsdServiceInfo) = Unit
                override fun onDiscoveryStopped(serviceType: String) = Unit
                override fun onStartDiscoveryFailed(serviceType: String, errorCode: Int) = Unit
                override fun onStopDiscoveryFailed(serviceType: String, errorCode: Int) = Unit
            }
            nsdDiscoveryListener = discoveryListener
            nsdManager?.discoverServices(
                PartyProtocol.NSD_SERVICE_TYPE,
                NsdManager.PROTOCOL_DNS_SD,
                discoveryListener
            )
        }

        // 3. Prune stale parties every 2 seconds
        pruneJob = scope.launch(Dispatchers.Default) {
            while (isActive) {
                delay(2000L)
                val cutoff = System.currentTimeMillis() - 6500L
                _discoveredParties.update { list -> list.filter { it.lastSeenMs >= cutoff } }
            }
        }
    }

    fun stopScanning() {
        _isScanning.value = false
        listenerJob?.cancel()
        listenerJob = null
        pruneJob?.cancel()
        pruneJob = null
        nsdDiscoveryListener?.let { listener ->
            runCatching { nsdManager?.stopServiceDiscovery(listener) }
        }
        nsdDiscoveryListener = null
        if (broadcastJob == null) {
            NetworkUtils.releaseMulticastLock(multicastLock)
            multicastLock = null
        }
    }

    private fun upsertDiscoveredParty(party: DiscoveredParty) {
        _discoveredParties.update { current ->
            val filtered = current.filterNot {
                it.partyId == party.partyId || (it.hostIp == party.hostIp && it.controlPort == party.controlPort)
            }
            (filtered + party).sortedByDescending { it.lastSeenMs }
        }
    }
}
