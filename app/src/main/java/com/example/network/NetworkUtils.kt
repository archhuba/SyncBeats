package com.example.network

import android.content.Context
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.net.wifi.WifiManager
import java.net.Inet4Address
import java.net.InetAddress
import java.net.NetworkInterface

data class LocalNetworkInfo(
    val localIp: String?,
    val hotspotGatewayIp: String?,
    val isHotspotLikely: Boolean,
    val isWifiConnected: Boolean,
    val interfaceName: String?
)

object NetworkUtils {

    private val preferredInterfaceOrder = listOf("p2p", "ap", "swlan", "softap", "wlan", "wifi", "eth")

    fun inspectLocalNetwork(context: Context): LocalNetworkInfo {
        var bestIp: String? = null
        var bestIfaceName: String? = null
        var bestPriority = Int.MAX_VALUE
        var hotspotLikely = false

        runCatching {
            val interfaces = NetworkInterface.getNetworkInterfaces()?.toList().orEmpty()
            for (iface in interfaces) {
                if (!iface.isUp || iface.isLoopback || iface.isVirtual) continue
                val name = iface.name.lowercase()
                if (name.startsWith("rmnet") || name.startsWith("ccmni") || name.startsWith("tun") || name.startsWith("dummy")) {
                    continue
                }
                val priority = preferredInterfaceOrder.indexOfFirst { name.startsWith(it) }
                    .let { if (it == -1) 50 else it }

                for (addr in iface.inetAddresses.toList()) {
                    if (addr is Inet4Address && !addr.isLoopbackAddress && addr.isSiteLocalAddress) {
                        val ip = addr.hostAddress ?: continue
                        if (name.startsWith("ap") || name.startsWith("swlan") || name.startsWith("softap") ||
                            ip.startsWith("192.168.43.") || ip.startsWith("192.168.137.")
                        ) {
                            hotspotLikely = true
                        }
                        if (priority < bestPriority) {
                            bestPriority = priority
                            bestIp = ip
                            bestIfaceName = iface.name
                        }
                    }
                }
            }
        }

        val cm = context.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager
        var isWifi = false
        var gatewayIp: String? = null

        if (cm != null) {
            runCatching {
                val activeNetwork = cm.activeNetwork
                val caps = activeNetwork?.let { cm.getNetworkCapabilities(it) }
                isWifi = caps?.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) == true
                val linkProps = activeNetwork?.let { cm.getLinkProperties(it) }
                if (linkProps != null) {
                    val gw = linkProps.routes
                        .firstOrNull { it.isDefaultRoute && it.gateway is Inet4Address }
                        ?.gateway as? Inet4Address
                    gatewayIp = gw?.hostAddress
                }
            }
        }

        // Fallback gateway derivation for Wi-Fi hotspot clients (usually x.x.x.1)
        if (gatewayIp == null && bestIp != null && !hotspotLikely) {
            val parts = bestIp!!.split(".")
            if (parts.size == 4 && parts[3] != "1") {
                gatewayIp = "${parts[0]}.${parts[1]}.${parts[2]}.1"
            }
        }

        return LocalNetworkInfo(
            localIp = bestIp,
            hotspotGatewayIp = gatewayIp,
            isHotspotLikely = hotspotLikely,
            isWifiConnected = isWifi,
            interfaceName = bestIfaceName
        )
    }

    fun getBroadcastAddresses(): List<InetAddress> {
        val result = linkedSetOf<InetAddress>()
        runCatching {
            val interfaces = NetworkInterface.getNetworkInterfaces()?.toList().orEmpty()
            for (iface in interfaces) {
                if (!iface.isUp || iface.isLoopback) continue
                val name = iface.name.lowercase()
                if (name.startsWith("rmnet") || name.startsWith("ccmni") || name.startsWith("tun")) continue
                for (ifaceAddr in iface.interfaceAddresses) {
                    val broadcast = ifaceAddr.broadcast
                    if (broadcast is Inet4Address) {
                        result.add(broadcast)
                    }
                }
            }
        }
        runCatching { result.add(InetAddress.getByName("255.255.255.255")) }
        return result.toList()
    }

    fun acquireMulticastLock(context: Context): WifiManager.MulticastLock? {
        return runCatching {
            val wifiManager = context.applicationContext.getSystemService(Context.WIFI_SERVICE) as? WifiManager
            wifiManager?.createMulticastLock("TrailSyncDiscoveryLock")?.apply {
                setReferenceCounted(true)
                acquire()
            }
        }.getOrNull()
    }

    fun releaseMulticastLock(lock: WifiManager.MulticastLock?) {
        runCatching {
            if (lock != null && lock.isHeld) {
                lock.release()
            }
        }
    }
}
