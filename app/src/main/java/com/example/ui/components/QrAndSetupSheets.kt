package com.example.ui.components

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.graphics.Bitmap
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.Devices
import androidx.compose.material.icons.rounded.Headphones
import androidx.compose.material.icons.rounded.LocationOn
import androidx.compose.material.icons.rounded.QrCodeScanner
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Router
import androidx.compose.material.icons.rounded.Security
import androidx.compose.material.icons.rounded.Wifi
import androidx.compose.material.icons.rounded.WifiTethering
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.model.DiscoveredParty
import com.example.network.SetupReadinessManager
import com.example.network.SetupReadinessState
import com.example.network.WifiDirectPeer
import com.example.network.WifiDirectState
import com.example.ui.theme.JetBrainsMonoFontFamily

/**
 * SHAREit-style automated preflight checklist:
 * Detects off toggles / missing permissions and provides 1-tap "Turn On" / "Allow" buttons
 * that either flip them directly or open the exact Android panel so you simply return to TrailSync.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SetupReadinessSheet(
    actionTitle: String,
    readiness: SetupReadinessState,
    onDismiss: () -> Unit,
    onRequestNearbyPermission: () -> Unit,
    onContinueNow: () -> Unit
) {
    val context = LocalContext.current

    // Auto-proceed smoothly the moment all required checks turn green!
    LaunchedEffect(readiness.isReadyForWifiDirect) {
        if (readiness.isReadyForWifiDirect) {
            onContinueNow()
        }
    }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        containerColor = MaterialTheme.colorScheme.surface
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .padding(horizontal = 24.dp)
                .padding(bottom = 28.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            Text(
                text = "Quick Offline Setup",
                style = MaterialTheme.typography.headlineSmall
            )
            Text(
                text = "Before you $actionTitle, tap each button below. TrailSync opens the exact switch for you — just tap back when done.",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )

            ReadinessCheckRow(
                icon = Icons.Rounded.Wifi,
                title = "Wi-Fi Radio",
                subtitle = if (readiness.isWifiEnabled) "Wi-Fi is ON (zero mobile data)" else "Required for Wi-Fi Direct & local sync",
                isReady = readiness.isWifiEnabled,
                actionLabel = "Turn On",
                testTag = "readiness_turn_on_wifi_button",
                onAction = { SetupReadinessManager.turnOnWifiOrOpenPanel(context) }
            )

            ReadinessCheckRow(
                icon = Icons.Rounded.Security,
                title = "Nearby Devices Permission",
                subtitle = if (readiness.hasNearbyPermission) "Allowed" else "Lets phones discover each other offline",
                isReady = readiness.hasNearbyPermission,
                actionLabel = "Allow",
                testTag = "readiness_allow_nearby_button",
                onAction = onRequestNearbyPermission
            )

            if (readiness.needsLocationToggle) {
                ReadinessCheckRow(
                    icon = Icons.Rounded.LocationOn,
                    title = "Location Service (Android Wi-Fi Direct)",
                    subtitle = if (readiness.isLocationEnabled) "Enabled" else "Android requires this toggle for Wi-Fi Direct",
                    isReady = readiness.isLocationEnabled,
                    actionLabel = "Turn On",
                    testTag = "readiness_turn_on_location_button",
                    onAction = { SetupReadinessManager.openLocationSettings(context) }
                )
            }

            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)

            Row(
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                OutlinedButton(
                    onClick = { SetupReadinessManager.openHotspotSettings(context) },
                    modifier = Modifier
                        .weight(1f)
                        .height(48.dp)
                        .testTag("readiness_open_hotspot_button")
                ) {
                    Icon(Icons.Rounded.WifiTethering, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(modifier = Modifier.width(6.dp))
                    Text("Hotspot", maxLines = 1)
                }
                Button(
                    onClick = onContinueNow,
                    modifier = Modifier
                        .weight(1.2f)
                        .height(48.dp)
                        .testTag("readiness_continue_anyway_button")
                ) {
                    Text(if (readiness.isReadyForWifiDirect) "Continue" else "Continue Anyway")
                }
            }
        }
    }
}

@Composable
private fun ReadinessCheckRow(
    icon: ImageVector,
    title: String,
    subtitle: String,
    isReady: Boolean,
    actionLabel: String,
    testTag: String,
    onAction: () -> Unit
) {
    Surface(
        shape = MaterialTheme.shapes.medium,
        color = if (isReady) {
            MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.55f)
        } else {
            MaterialTheme.colorScheme.surfaceContainerHigh
        },
        modifier = Modifier.fillMaxWidth()
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.padding(14.dp)
        ) {
            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier
                    .size(40.dp)
                    .clip(CircleShape)
                    .background(
                        if (isReady) MaterialTheme.colorScheme.secondary
                        else MaterialTheme.colorScheme.primaryContainer
                    )
            ) {
                Icon(
                    imageVector = if (isReady) Icons.Rounded.CheckCircle else icon,
                    contentDescription = null,
                    tint = if (isReady) MaterialTheme.colorScheme.onSecondary else MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(22.dp)
                )
            }
            Spacer(modifier = Modifier.width(12.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(title, style = MaterialTheme.typography.titleSmall)
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            if (!isReady) {
                Spacer(modifier = Modifier.width(8.dp))
                Button(
                    onClick = onAction,
                    modifier = Modifier.testTag(testTag)
                ) {
                    Text(actionLabel)
                }
            }
        }
    }
}

/**
 * Host Invite Sheet showing the crisp scannable QR code + simple 4-to-10 character Party Code.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun PartyQrShareSheet(
    partyName: String,
    partyCode: String,
    qrBitmap: Bitmap?,
    wifiDirect: WifiDirectState,
    onDismiss: () -> Unit,
    onCopiedMessage: (String) -> Unit
) {
    val context = LocalContext.current

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        containerColor = MaterialTheme.colorScheme.surface
    ) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(14.dp),
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .navigationBarsPadding()
                .padding(horizontal = 24.dp)
                .padding(bottom = 28.dp)
        ) {
            Text(
                text = "Invite Friends to $partyName",
                style = MaterialTheme.typography.headlineSmall,
                textAlign = TextAlign.Center
            )
            Text(
                text = "Have friends tap 'Join Party' and scan this QR code, or type the short code below.",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center
            )

            // Crisp high-contrast QR code card
            Surface(
                shape = MaterialTheme.shapes.large,
                color = Color.White,
                tonalElevation = 4.dp,
                modifier = Modifier
                    .size(236.dp)
                    .border(2.dp, MaterialTheme.colorScheme.primary, MaterialTheme.shapes.large)
            ) {
                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier.padding(14.dp)
                ) {
                    if (qrBitmap != null) {
                        Image(
                            bitmap = qrBitmap.asImageBitmap(),
                            contentDescription = "Party invite QR code",
                            modifier = Modifier.size(208.dp)
                        )
                    } else {
                        CircularProgressIndicator()
                    }
                }
            }

            // Giant Easy-to-Read Short Party Code
            Surface(
                shape = MaterialTheme.shapes.large,
                color = MaterialTheme.colorScheme.primaryContainer,
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                    modifier = Modifier.padding(horizontal = 18.dp, vertical = 14.dp)
                ) {
                    Column {
                        Text(
                            text = "SHORT PARTY CODE",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.primary
                        )
                        Text(
                            text = partyCode.ifBlank { "SYNC" },
                            fontFamily = JetBrainsMonoFontFamily,
                            fontWeight = FontWeight.Bold,
                            fontSize = 26.sp,
                            letterSpacing = 2.sp,
                            color = MaterialTheme.colorScheme.onPrimaryContainer,
                            modifier = Modifier.testTag("host_party_code_text")
                        )
                    }
                    FilledTonalButton(
                        onClick = {
                            val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
                            cm?.setPrimaryClip(ClipData.newPlainText("TrailSync Party Code", partyCode))
                            onCopiedMessage("Copied Party Code $partyCode")
                        },
                        modifier = Modifier.testTag("copy_party_code_button")
                    ) {
                        Icon(Icons.Rounded.ContentCopy, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("Copy")
                    }
                }
            }

            // Wi-Fi Direct Group Status Pill
            Surface(
                shape = MaterialTheme.shapes.medium,
                color = MaterialTheme.colorScheme.surfaceContainer,
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.padding(12.dp)
                ) {
                    Icon(
                        imageVector = Icons.Rounded.WifiTethering,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.secondary
                    )
                    Spacer(modifier = Modifier.width(10.dp))
                    Column {
                        Text(
                            text = if (wifiDirect.isGroupFormed && wifiDirect.isGroupOwner) {
                                "Wi-Fi Direct Group Active (Auto-joins via QR)"
                            } else {
                                wifiDirect.statusLabel
                            },
                            style = MaterialTheme.typography.titleSmall
                        )
                        if (!wifiDirect.groupSsid.isNullOrBlank()) {
                            Text(
                                text = "Direct Network: ${wifiDirect.groupSsid}",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.secondary
                            )
                        }
                    }
                }
            }

            OutlinedButton(
                onClick = onDismiss,
                modifier = Modifier
                    .fillMaxWidth()
                    .height(48.dp)
                    .testTag("close_qr_share_button")
            ) {
                Text("Done")
            }
        }
    }
}

/**
 * Simple, friendly Join Party Hub Sheet:
 * 1. Big Scan QR Code CTA
 * 2. Easy 4-to-10 character Party Code input (no scary IP addresses!)
 * 3. Tap any Nearby Wi-Fi Direct phone or Hotspot Party
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun JoinPartyHubSheet(
    isConnecting: Boolean,
    hotspotGatewayIp: String?,
    discoveredParties: List<DiscoveredParty>,
    wifiDirectPeers: List<WifiDirectPeer>,
    onDismiss: () -> Unit,
    onOpenQrScanner: () -> Unit,
    onJoinByCode: (String) -> Boolean,
    onJoinDiscovered: (DiscoveredParty) -> Unit,
    onConnectWifiDirectPeer: (WifiDirectPeer) -> Unit,
    onJoinHotspotGateway: () -> Unit,
    onRefreshScan: () -> Unit
) {
    var codeText by remember { mutableStateOf("") }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        containerColor = MaterialTheme.colorScheme.surface
    ) {
        Column(
            verticalArrangement = Arrangement.spacedBy(16.dp),
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .navigationBarsPadding()
                .padding(horizontal = 24.dp)
                .padding(bottom = 28.dp)
        ) {
            Text(
                text = "Join a TrailSync Party",
                style = MaterialTheme.typography.headlineSmall
            )

            // 1. Big Scan QR Code Action
            Button(
                onClick = {
                    onDismiss()
                    onOpenQrScanner()
                },
                colors = ButtonDefaults.buttonColors(
                    containerColor = MaterialTheme.colorScheme.secondary,
                    contentColor = MaterialTheme.colorScheme.onSecondary
                ),
                modifier = Modifier
                    .fillMaxWidth()
                    .height(56.dp)
                    .testTag("join_scan_qr_button")
            ) {
                Icon(Icons.Rounded.QrCodeScanner, contentDescription = null, modifier = Modifier.size(22.dp))
                Spacer(modifier = Modifier.width(10.dp))
                Text("Scan Host's QR Code", style = MaterialTheme.typography.titleMedium)
            }

            // 2. Short Party Code Entry
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    text = "Or Enter Short Party Code",
                    style = MaterialTheme.typography.titleSmall
                )
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    OutlinedTextField(
                        value = codeText,
                        onValueChange = { codeText = it.uppercase().take(18) },
                        placeholder = { Text("e.g. D2AC or W2K-49M") },
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(
                            capitalization = KeyboardCapitalization.Characters,
                            imeAction = ImeAction.Go
                        ),
                        keyboardActions = KeyboardActions(
                            onGo = {
                                if (onJoinByCode(codeText)) onDismiss()
                            }
                        ),
                        modifier = Modifier
                            .weight(1f)
                            .testTag("party_code_input")
                    )
                    Button(
                        onClick = {
                            if (onJoinByCode(codeText)) onDismiss()
                        },
                        enabled = codeText.isNotBlank() && !isConnecting,
                        modifier = Modifier
                            .height(54.dp)
                            .testTag("join_by_code_button")
                    ) {
                        if (isConnecting) {
                            CircularProgressIndicator(modifier = Modifier.size(18.dp), strokeWidth = 2.dp)
                        } else {
                            Text("Join")
                        }
                    }
                }
                Text(
                    text = "No IP addresses needed — just ask the host for their short code.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }

            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)

            // 3. Nearby Auto-Discovered Parties & Wi-Fi Direct Devices
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
                modifier = Modifier.fillMaxWidth()
            ) {
                Text("Nearby Phones & Parties", style = MaterialTheme.typography.titleSmall)
                IconButton(
                    onClick = onRefreshScan,
                    modifier = Modifier.testTag("join_refresh_nearby_button")
                ) {
                    Icon(Icons.Rounded.Refresh, contentDescription = "Scan again")
                }
            }

            if (discoveredParties.isEmpty() && wifiDirectPeers.isEmpty()) {
                Surface(
                    shape = MaterialTheme.shapes.medium,
                    color = MaterialTheme.colorScheme.surfaceContainer,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(
                        text = "Searching over Wi-Fi Direct & Hotspot... Make sure the Host tapped 'Host Party'.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(14.dp)
                    )
                }
            } else {
                discoveredParties.forEach { party ->
                    Surface(
                        shape = MaterialTheme.shapes.medium,
                        color = MaterialTheme.colorScheme.surfaceContainerHigh,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier.padding(12.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Headphones,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.secondary
                            )
                            Spacer(modifier = Modifier.width(10.dp))
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = party.partyName,
                                    style = MaterialTheme.typography.titleSmall,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Text(
                                    text = "Host: ${party.hostName} • ${party.memberCount} crew",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            Button(
                                onClick = {
                                    onJoinDiscovered(party)
                                    onDismiss()
                                }
                            ) {
                                Text("Join")
                            }
                        }
                    }
                }

                wifiDirectPeers.forEach { peer ->
                    Surface(
                        shape = MaterialTheme.shapes.medium,
                        color = MaterialTheme.colorScheme.surfaceContainer,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier.padding(12.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Devices,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.primary
                            )
                            Spacer(modifier = Modifier.width(10.dp))
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = peer.deviceName,
                                    style = MaterialTheme.typography.titleSmall,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Text(
                                    text = if (peer.isGroupOwner) "Wi-Fi Direct Party Host" else "Wi-Fi Direct Device",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            FilledTonalButton(
                                onClick = {
                                    onConnectWifiDirectPeer(peer)
                                    onDismiss()
                                }
                            ) {
                                Text("Connect")
                            }
                        }
                    }
                }
            }

            if (hotspotGatewayIp != null) {
                TextButton(
                    onClick = {
                        onJoinHotspotGateway()
                        onDismiss()
                    },
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("join_hotspot_shortcut_button")
                ) {
                    Icon(Icons.Rounded.Router, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(modifier = Modifier.width(8.dp))
                    Text("Connected to Host's Hotspot? Tap to Auto-Join")
                }
            }
        }
    }
}
