package com.example.network

import android.Manifest
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.location.LocationManager
import android.net.wifi.WifiManager
import android.os.Build
import android.provider.Settings
import androidx.core.content.ContextCompat

data class SetupReadinessState(
    val isWifiEnabled: Boolean = true,
    val hasNearbyPermission: Boolean = true,
    val needsLocationToggle: Boolean = false,
    val isLocationEnabled: Boolean = true,
    val hasCameraPermission: Boolean = false
) {
    val isReadyForWifiDirect: Boolean
        get() = isWifiEnabled && hasNearbyPermission && (!needsLocationToggle || isLocationEnabled)

    val missingStepsCount: Int
        get() {
            var count = 0
            if (!isWifiEnabled) count++
            if (!hasNearbyPermission) count++
            if (needsLocationToggle && !isLocationEnabled) count++
            return count
        }
}

/**
 * SHAREit-style automated readiness inspector & one-tap fixer.
 * Enables Wi-Fi automatically where Android allows, or opens the exact system quick-panel / settings
 * page so the user taps one toggle and returns straight to TrailSync.
 */
object SetupReadinessManager {

    fun inspect(context: Context): SetupReadinessState {
        val appCtx = context.applicationContext
        val wifiMgr = appCtx.getSystemService(Context.WIFI_SERVICE) as? WifiManager
        val wifiOn = runCatching { wifiMgr?.isWifiEnabled == true }.getOrDefault(false)
        val nearbyOk = hasNearbyWifiPermission(appCtx)
        val needsLoc = Build.VERSION.SDK_INT <= Build.VERSION_CODES.S_V2
        val locOn = if (needsLoc) isLocationServiceEnabled(appCtx) else true
        val cameraOk = ContextCompat.checkSelfPermission(
            appCtx,
            Manifest.permission.CAMERA
        ) == PackageManager.PERMISSION_GRANTED

        return SetupReadinessState(
            isWifiEnabled = wifiOn,
            hasNearbyPermission = nearbyOk,
            needsLocationToggle = needsLoc,
            isLocationEnabled = locOn,
            hasCameraPermission = cameraOk
        )
    }

    fun hasNearbyWifiPermission(context: Context): Boolean {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            ContextCompat.checkSelfPermission(
                context,
                Manifest.permission.NEARBY_WIFI_DEVICES
            ) == PackageManager.PERMISSION_GRANTED
        } else {
            ContextCompat.checkSelfPermission(
                context,
                Manifest.permission.ACCESS_FINE_LOCATION
            ) == PackageManager.PERMISSION_GRANTED
        }
    }

    fun requiredNearbyPermissions(): Array<String> {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            arrayOf(Manifest.permission.NEARBY_WIFI_DEVICES)
        } else {
            arrayOf(Manifest.permission.ACCESS_FINE_LOCATION)
        }
    }

    /**
     * Turns on Wi-Fi directly on Android 9 and below, or pops open the floating Android Wi-Fi Quick Panel
     * (Android 10+) so the user flips one switch without leaving TrailSync.
     */
    fun turnOnWifiOrOpenPanel(context: Context): Boolean {
        val wifiMgr = context.applicationContext.getSystemService(Context.WIFI_SERVICE) as? WifiManager
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.Q) {
            @Suppress("DEPRECATION")
            val ok = runCatching { wifiMgr?.setWifiEnabled(true) == true }.getOrDefault(false)
            if (ok) return true
        }
        val intent = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            Intent(Settings.Panel.ACTION_WIFI)
        } else {
            Intent(Settings.ACTION_WIFI_SETTINGS)
        }.apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        return runCatching {
            context.startActivity(intent)
            true
        }.getOrElse {
            runCatching {
                context.startActivity(
                    Intent(Settings.ACTION_WIFI_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                )
                true
            }.getOrDefault(false)
        }
    }

    fun openLocationSettings(context: Context) {
        runCatching {
            context.startActivity(
                Intent(Settings.ACTION_LOCATION_SOURCE_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            )
        }
    }

    fun openHotspotSettings(context: Context) {
        val tetherIntent = Intent(Intent.ACTION_MAIN).apply {
            component = ComponentName(
                "com.android.settings",
                "com.android.settings.TetherSettings"
            )
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        runCatching {
            context.startActivity(tetherIntent)
        }.onFailure {
            runCatching {
                context.startActivity(
                    Intent(Settings.ACTION_WIRELESS_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                )
            }
        }
    }

    private fun isLocationServiceEnabled(context: Context): Boolean {
        val lm = context.getSystemService(Context.LOCATION_SERVICE) as? LocationManager ?: return true
        return runCatching {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                lm.isLocationEnabled
            } else {
                @Suppress("DEPRECATION")
                lm.isProviderEnabled(LocationManager.GPS_PROVIDER) ||
                    lm.isProviderEnabled(LocationManager.NETWORK_PROVIDER)
            }
        }.getOrDefault(true)
    }
}
