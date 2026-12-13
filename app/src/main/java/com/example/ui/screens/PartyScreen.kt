package com.example.ui.screens

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowForward
import androidx.compose.material.icons.automirrored.rounded.ExitToApp
import androidx.compose.material.icons.automirrored.rounded.HelpOutline
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Devices
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.FastForward
import androidx.compose.material.icons.rounded.Favorite
import androidx.compose.material.icons.rounded.FavoriteBorder
import androidx.compose.material.icons.rounded.Groups
import androidx.compose.material.icons.rounded.Headphones
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.QrCode2
import androidx.compose.material.icons.rounded.QrCodeScanner
import androidx.compose.material.icons.rounded.RadioButtonChecked
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.SkipNext
import androidx.compose.material.icons.rounded.Wifi
import androidx.compose.material.icons.rounded.WifiOff
import androidx.compose.material.icons.rounded.WifiTethering
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilledIconButton
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.model.DiscoveredParty
import com.example.model.PartyRole
import com.example.model.QueueMode
import com.example.network.WifiDirectPeer
import com.example.ui.components.MemberAvatar
import com.example.ui.components.SyncStatusPill
import com.example.ui.components.TransferProgressCard
import com.example.ui.components.formatDuration
import com.example.viewmodel.TrailSyncUiState

@Composable
fun PartyScreen(
    state: TrailSyncUiState,
    onHostPartyClick: () -> Unit,
    onJoinPartyClick: () -> Unit,
    onOpenQrScanner: () -> Unit,
    onOpenSetupReadiness: () -> Unit,
    onOpenHotspotGuide: () -> Unit,
    onOpenProfileSheet: () -> Unit,
    onOpenPartyQrSheet: () -> Unit,
    onRefreshNearby: () -> Unit,
    onJoinDiscoveredParty: (DiscoveredParty) -> Unit,
    onConnectWifiDirectPeer: (WifiDirectPeer) -> Unit,
    onLeaveParty: () -> Unit,
    onOpenAddTrackSheet: () -> Unit,
    onTogglePlayPause: () -> Unit,
    onSeekTo: (Long) -> Unit,
    onHostSkipNext: () -> Unit,
    onToggleVoteSkip: () -> Unit,
    onToggleLike: (String) -> Unit,
    onSaveTrackOffline: () -> Unit,
    onPassTurn: () -> Unit
) {
    Box(
        contentAlignment = Alignment.TopCenter,
        modifier = Modifier.fillMaxSize()
    ) {
        if (state.isInParty) {
            LivePartyStage(
                state = state,
                onOpenPartyQrSheet = onOpenPartyQrSheet,
                onLeaveParty = onLeaveParty,
                onOpenAddTrackSheet = onOpenAddTrackSheet,
                onTogglePlayPause = onTogglePlayPause,
                onSeekTo = onSeekTo,
                onHostSkipNext = onHostSkipNext,
                onToggleVoteSkip = onToggleVoteSkip,
                onToggleLike = onToggleLike,
                onSaveTrackOffline = onSaveTrackOffline,
                onPassTurn = onPassTurn,
                modifier = Modifier.widthIn(max = 640.dp)
            )
        } else {
            SimplifiedPartyLobby(
                state = state,
                onHostPartyClick = onHostPartyClick,
                onJoinPartyClick = onJoinPartyClick,
                onOpenQrScanner = onOpenQrScanner,
                onOpenSetupReadiness = onOpenSetupReadiness,
                onOpenHotspotGuide = onOpenHotspotGuide,
                onOpenProfileSheet = onOpenProfileSheet,
                onRefreshNearby = onRefreshNearby,
                onJoinDiscoveredParty = onJoinDiscoveredParty,
                onConnectWifiDirectPeer = onConnectWifiDirectPeer,
                modifier = Modifier.widthIn(max = 640.dp)
            )
        }
    }
}

/**
 * Clean, simplified Lobby:
 * Giant HOST PARTY & JOIN PARTY action cards front and center;
 * Nearby radar, quick setup pill, and guide tucked neatly below.
 */
@Composable
private fun SimplifiedPartyLobby(
    state: TrailSyncUiState,
    onHostPartyClick: () -> Unit,
    onJoinPartyClick: () -> Unit,
    onOpenQrScanner: () -> Unit,
    onOpenSetupReadiness: () -> Unit,
    onOpenHotspotGuide: () -> Unit,
    onOpenProfileSheet: () -> Unit,
    onRefreshNearby: () -> Unit,
    onJoinDiscoveredParty: (DiscoveredParty) -> Unit,
    onConnectWifiDirectPeer: (WifiDirectPeer) -> Unit,
    modifier: Modifier = Modifier
) {
    LazyColumn(
        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 14.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
        modifier = modifier.fillMaxSize()
    ) {
        // 1. Minimal Top Bar
        item {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
                modifier = Modifier.fillMaxWidth()
            ) {
                Column {
                    Text(
                        text = "TrailSync",
                        style = MaterialTheme.typography.headlineMedium
                    )
                    Text(
                        text = "Zero-data group headphone sync",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    IconButton(
                        onClick = onOpenHotspotGuide,
                        modifier = Modifier.testTag("hotspot_guide_icon_button")
                    ) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Rounded.HelpOutline,
                            contentDescription = "Offline setup guide",
                            tint = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    Surface(
                        shape = RoundedCornerShape(50),
                        color = MaterialTheme.colorScheme.surfaceContainerHigh,
                        modifier = Modifier
                            .clip(RoundedCornerShape(50))
                            .clickable(onClick = onOpenProfileSheet)
                            .testTag("open_profile_button")
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier.padding(start = 4.dp, end = 12.dp, top = 4.dp, bottom = 4.dp)
                        ) {
                            MemberAvatar(
                                name = state.profile.displayName,
                                colorLong = state.profile.avatarColor,
                                size = 32.dp
                            )
                            Spacer(modifier = Modifier.width(8.dp))
                            Text(
                                text = state.profile.displayName,
                                style = MaterialTheme.typography.labelLarge,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                }
            }
        }

        // Automated SHAREit-style readiness alert banner ONLY when Wi-Fi or permission needs 1 tap
        if (!state.readiness.isReadyForWifiDirect) {
            item {
                Surface(
                    shape = MaterialTheme.shapes.large,
                    color = MaterialTheme.colorScheme.primaryContainer,
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(MaterialTheme.shapes.large)
                        .clickable(onClick = onOpenSetupReadiness)
                        .testTag("quick_setup_banner")
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp)
                    ) {
                        Icon(
                            imageVector = if (!state.readiness.isWifiEnabled) Icons.Rounded.WifiOff else Icons.Rounded.Wifi,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary
                        )
                        Spacer(modifier = Modifier.width(12.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = if (!state.readiness.isWifiEnabled) {
                                    "Wi-Fi is turned off"
                                } else {
                                    "Enable Nearby Wi-Fi Direct (${state.readiness.missingStepsCount} step)"
                                },
                                style = MaterialTheme.typography.titleSmall,
                                color = MaterialTheme.colorScheme.onPrimaryContainer
                            )
                            Text(
                                text = "Tap here to turn it on automatically",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.8f)
                            )
                        }
                        Button(
                            onClick = onOpenSetupReadiness,
                            contentPadding = PaddingValues(horizontal = 14.dp, vertical = 6.dp),
                            modifier = Modifier.testTag("banner_fix_setup_button")
                        ) {
                            Text("Turn On")
                        }
                    }
                }
            }
        }

        // 2. GIANT PRIMARY ACTION #1: HOST PARTY
        item {
            BigLobbyActionCard(
                title = "Host a Party",
                subtitle = "Start synced music over Wi-Fi Direct or Hotspot and show your QR code",
                badgeText = "CREATOR • QR & SHORT CODE",
                icon = Icons.Rounded.WifiTethering,
                gradientColors = listOf(Color(0xFFFF8A3D), Color(0xFFD95B16)),
                contentColor = Color(0xFF210E00),
                badgeBg = Color(0x33210E00),
                onClick = onHostPartyClick,
                testTag = "host_party_button"
            )
        }

        // 3. GIANT PRIMARY ACTION #2: JOIN PARTY
        item {
            BigLobbyActionCard(
                title = "Join a Party",
                subtitle = "Scan the host's QR code, enter their short code, or tap a nearby phone",
                badgeText = "LISTENER • SCAN QR OR CODE",
                icon = Icons.Rounded.QrCodeScanner,
                gradientColors = listOf(Color(0xFF194B40), Color(0xFF0E2C26)),
                contentColor = Color(0xFFE5FFF6),
                badgeBg = Color(0x333BE8B0),
                accentTint = Color(0xFF3BE8B0),
                onClick = onJoinPartyClick,
                testTag = "join_party_button"
            )
        }

        // Quick 1-tap Scan QR pill right beneath the big cards
        item {
            Row(
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                FilledTonalButton(
                    onClick = onOpenQrScanner,
                    modifier = Modifier
                        .weight(1f)
                        .height(48.dp)
                        .testTag("quick_scan_qr_button")
                ) {
                    Icon(Icons.Rounded.QrCodeScanner, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(modifier = Modifier.width(8.dp))
                    Text("Instant QR Scan")
                }
                FilledTonalButton(
                    onClick = onOpenSetupReadiness,
                    modifier = Modifier
                        .weight(1f)
                        .height(48.dp)
                        .testTag("quick_wifi_tools_button")
                ) {
                    Icon(Icons.Rounded.Wifi, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(modifier = Modifier.width(8.dp))
                    Text("Wi-Fi / Hotspot")
                }
            }
        }

        // 4. SECONDARY SECTION BELOW: Nearby Auto-Discovered Parties & Wi-Fi Direct Phones
        item {
            Spacer(modifier = Modifier.height(4.dp))
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    ScanningRadarDot(active = state.isScanning || state.wifiDirect.isDiscoveringPeers)
                    Text(
                        text = "Nearby Parties & Phones",
                        style = MaterialTheme.typography.titleLarge
                    )
                }
                IconButton(
                    onClick = onRefreshNearby,
                    modifier = Modifier.testTag("lobby_refresh_scan_button")
                ) {
                    Icon(Icons.Rounded.Refresh, contentDescription = "Scan for nearby phones")
                }
            }
        }

        if (state.discoveredParties.isEmpty() && state.wifiDirect.peers.isEmpty()) {
            item {
                Surface(
                    shape = MaterialTheme.shapes.large,
                    color = MaterialTheme.colorScheme.surfaceContainerLow,
                    modifier = Modifier
                        .fillMaxWidth()
                        .border(1.dp, MaterialTheme.colorScheme.outlineVariant, MaterialTheme.shapes.large)
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier.padding(16.dp)
                    ) {
                        RadarPulseGraphic()
                        Spacer(modifier = Modifier.width(14.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "Scanning Wi-Fi Direct & Hotspot...",
                                style = MaterialTheme.typography.titleSmall
                            )
                            Text(
                                text = "Nearby TrailSync hosts appear here automatically. You can also scan their QR code above.",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }
            }
        } else {
            items(state.discoveredParties, key = { "lan_${it.partyId}" }) { party ->
                DiscoveredPartyCard(
                    party = party,
                    isConnecting = state.isConnecting,
                    onJoin = { onJoinDiscoveredParty(party) }
                )
            }
            items(state.wifiDirect.peers, key = { "p2p_${it.deviceAddress}" }) { peer ->
                WifiDirectPeerCard(
                    peer = peer,
                    isConnecting = state.isConnecting,
                    onConnect = { onConnectWifiDirectPeer(peer) }
                )
            }
        }

        // 5. Atmospheric Trail Banner tucked cleanly at the bottom
        item {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(148.dp)
                    .clip(MaterialTheme.shapes.large)
                    .clickable(onClick = onOpenHotspotGuide)
                    .testTag("bottom_trail_guide_card")
            ) {
                Image(
                    painter = painterResource(id = R.drawable.img_hero_trail_party),
                    contentDescription = "Hikers wearing synchronized headphones under starry night sky",
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize()
                )
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(
                            Brush.horizontalGradient(
                                colors = listOf(Color(0xDD0E1418), Color(0x660E1418))
                            )
                        )
                )
                Column(
                    verticalArrangement = Arrangement.Center,
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(18.dp)
                ) {
                    Text(
                        text = "Built for Trails & Off-Grid Trips",
                        style = MaterialTheme.typography.titleMedium,
                        color = Color(0xFFF5F1E9)
                    )
                    Spacer(modifier = Modifier.height(4.dp))
                    Text(
                        text = "100% offline • Real-time headphone sync • Take turns being DJ • Save songs like SHAREit.",
                        style = MaterialTheme.typography.bodySmall,
                        color = Color(0xFFD5E1E8)
                    )
                }
            }
        }

        item { Spacer(modifier = Modifier.height(14.dp)) }
    }
}

@Composable
private fun BigLobbyActionCard(
    title: String,
    subtitle: String,
    badgeText: String,
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    gradientColors: List<Color>,
    contentColor: Color,
    badgeBg: Color,
    accentTint: Color = contentColor,
    onClick: () -> Unit,
    testTag: String
) {
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .clip(MaterialTheme.shapes.extraLarge)
            .background(Brush.linearGradient(gradientColors))
            .clickable(onClick = onClick)
            .testTag(testTag)
            .padding(22.dp)
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
                modifier = Modifier.fillMaxWidth()
            ) {
                Surface(
                    shape = RoundedCornerShape(50),
                    color = badgeBg
                ) {
                    Text(
                        text = badgeText,
                        style = MaterialTheme.typography.labelSmall,
                        color = accentTint,
                        fontWeight = FontWeight.Bold,
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp)
                    )
                }
                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier
                        .size(48.dp)
                        .clip(CircleShape)
                        .background(badgeBg)
                ) {
                    Icon(
                        imageVector = icon,
                        contentDescription = null,
                        tint = accentTint,
                        modifier = Modifier.size(26.dp)
                    )
                }
            }

            Row(
                verticalAlignment = Alignment.Bottom,
                horizontalArrangement = Arrangement.SpaceBetween,
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = title,
                        style = MaterialTheme.typography.headlineLarge,
                        color = contentColor
                    )
                    Spacer(modifier = Modifier.height(4.dp))
                    Text(
                        text = subtitle,
                        style = MaterialTheme.typography.bodyMedium,
                        color = contentColor.copy(alpha = 0.85f)
                    )
                }
                Spacer(modifier = Modifier.width(12.dp))
                Icon(
                    imageVector = Icons.AutoMirrored.Rounded.ArrowForward,
                    contentDescription = null,
                    tint = accentTint,
                    modifier = Modifier.size(28.dp)
                )
            }
        }
    }
}

@Composable
private fun DiscoveredPartyCard(
    party: DiscoveredParty,
    isConnecting: Boolean,
    onJoin: () -> Unit
) {
    Surface(
        shape = MaterialTheme.shapes.medium,
        color = MaterialTheme.colorScheme.surfaceContainerHigh,
        tonalElevation = 2.dp,
        modifier = Modifier
            .fillMaxWidth()
            .testTag("discovered_party_${party.partyId}")
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.padding(14.dp)
        ) {
            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier
                    .size(44.dp)
                    .clip(RoundedCornerShape(12.dp))
                    .background(MaterialTheme.colorScheme.secondaryContainer)
            ) {
                Icon(
                    imageVector = Icons.Rounded.Headphones,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.secondary
                )
            }
            Spacer(modifier = Modifier.width(12.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = party.partyName,
                    style = MaterialTheme.typography.titleMedium,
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
                onClick = onJoin,
                enabled = !isConnecting,
                modifier = Modifier.testTag("join_discovered_${party.partyId}")
            ) {
                Text("Join")
            }
        }
    }
}

@Composable
private fun WifiDirectPeerCard(
    peer: WifiDirectPeer,
    isConnecting: Boolean,
    onConnect: () -> Unit
) {
    Surface(
        shape = MaterialTheme.shapes.medium,
        color = MaterialTheme.colorScheme.surfaceContainer,
        modifier = Modifier
            .fillMaxWidth()
            .testTag("p2p_peer_${peer.deviceAddress}")
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.padding(14.dp)
        ) {
            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier
                    .size(44.dp)
                    .clip(RoundedCornerShape(12.dp))
                    .background(MaterialTheme.colorScheme.primaryContainer)
            ) {
                Icon(
                    imageVector = Icons.Rounded.Devices,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary
                )
            }
            Spacer(modifier = Modifier.width(12.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = peer.deviceName,
                    style = MaterialTheme.typography.titleMedium,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = if (peer.isGroupOwner) "Wi-Fi Direct Party Host" else "Nearby Wi-Fi Direct Phone",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            FilledTonalButton(
                onClick = onConnect,
                enabled = !isConnecting
            ) {
                Text("Connect")
            }
        }
    }
}

@Composable
private fun LivePartyStage(
    state: TrailSyncUiState,
    onOpenPartyQrSheet: () -> Unit,
    onLeaveParty: () -> Unit,
    onOpenAddTrackSheet: () -> Unit,
    onTogglePlayPause: () -> Unit,
    onSeekTo: (Long) -> Unit,
    onHostSkipNext: () -> Unit,
    onToggleVoteSkip: () -> Unit,
    onToggleLike: (String) -> Unit,
    onSaveTrackOffline: () -> Unit,
    onPassTurn: () -> Unit,
    modifier: Modifier = Modifier
) {
    val party = state.party ?: return
    val currentTrack = party.currentTrack
    val isHost = state.role == PartyRole.HOST
    val myId = state.profile.memberId
    val hasVotedSkip = myId in party.skipVotes
    val isLiked = currentTrack != null && myId in currentTrack.likedByIds
    val isSaved = currentTrack != null && currentTrack.id in state.savedTrackIds

    LazyColumn(
        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
        modifier = modifier.fillMaxSize()
    ) {
        // Active Party Header + Instant QR / Short Code Button
        item {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = party.partyName,
                        style = MaterialTheme.typography.headlineSmall,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Spacer(modifier = Modifier.height(4.dp))
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        SyncStatusPill(telemetry = state.syncTelemetry)
                        Surface(
                            shape = RoundedCornerShape(50),
                            color = MaterialTheme.colorScheme.surfaceContainerHigh
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.Groups,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.size(14.dp)
                                )
                                Spacer(modifier = Modifier.width(4.dp))
                                Text(
                                    text = "${party.members.size}",
                                    style = MaterialTheme.typography.labelSmall
                                )
                            }
                        }
                    }
                }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    if (isHost) {
                        FilledTonalButton(
                            onClick = onOpenPartyQrSheet,
                            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                            modifier = Modifier
                                .height(40.dp)
                                .testTag("live_show_qr_button")
                        ) {
                            Icon(Icons.Rounded.QrCode2, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(
                                text = state.partyCode.ifBlank { "QR" },
                                style = MaterialTheme.typography.labelMedium
                            )
                        }
                    }
                    IconButton(
                        onClick = onLeaveParty,
                        modifier = Modifier.testTag("leave_party_button")
                    ) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Rounded.ExitToApp,
                            contentDescription = if (isHost) "End party" else "Leave party",
                            tint = MaterialTheme.colorScheme.error
                        )
                    }
                }
            }
        }

        // DJ Turn Banner
        item {
            val isTurnMode = party.queueMode == QueueMode.TURN_BY_TURN
            val bannerBg = if (state.isMyTurn) {
                MaterialTheme.colorScheme.primaryContainer
            } else {
                MaterialTheme.colorScheme.surfaceContainer
            }
            Surface(
                shape = MaterialTheme.shapes.medium,
                color = bannerBg,
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp)
                ) {
                    Icon(
                        imageVector = Icons.Rounded.RadioButtonChecked,
                        contentDescription = null,
                        tint = if (state.isMyTurn) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(18.dp)
                    )
                    Spacer(modifier = Modifier.width(10.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = when {
                                !isTurnMode -> "Open Queue • Anyone Can Add Music"
                                state.isMyTurn -> "Your DJ Turn — Put on a Track!"
                                else -> "Current DJ: ${state.currentDjName ?: "Crew"}"
                            },
                            style = MaterialTheme.typography.titleSmall,
                            color = if (state.isMyTurn) MaterialTheme.colorScheme.onPrimaryContainer else MaterialTheme.colorScheme.onSurface
                        )
                        Text(
                            text = if (isTurnMode) "Turn rotates clockwise after each pick" else "Host can switch back to Turn-by-Turn in Queue",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    if (isTurnMode && state.isMyTurn && party.members.size > 1) {
                        TextButton(
                            onClick = onPassTurn,
                            modifier = Modifier.testTag("pass_turn_banner_button")
                        ) {
                            Text("Pass")
                        }
                    }
                }
            }
        }

        // Active Wi-Fi P2P Transfer Progress Banners (SHAREit-style)
        items(state.activeTransfers.values.toList(), key = { it.trackId }) { transfer ->
            TransferProgressCard(transfer = transfer)
        }

        // Main Vinyl / Now Playing Stage
        item {
            Surface(
                shape = MaterialTheme.shapes.extraLarge,
                color = MaterialTheme.colorScheme.surfaceContainerLow,
                modifier = Modifier
                    .fillMaxWidth()
                    .border(
                        1.dp,
                        MaterialTheme.colorScheme.outlineVariant,
                        MaterialTheme.shapes.extraLarge
                    )
            ) {
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(20.dp)
                ) {
                    AcousticVinylStage(
                        isPlaying = state.isPlaying,
                        albumArt = state.currentAlbumArt
                    )

                    Spacer(modifier = Modifier.height(18.dp))

                    if (currentTrack != null) {
                        Text(
                            text = currentTrack.title,
                            style = MaterialTheme.typography.headlineSmall,
                            textAlign = TextAlign.Center,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis
                        )
                        Spacer(modifier = Modifier.height(4.dp))
                        Text(
                            text = "${currentTrack.artist} • Picked by ${currentTrack.addedByName}",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            textAlign = TextAlign.Center,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )

                        Spacer(modifier = Modifier.height(16.dp))

                        val durationMs = state.playbackDurationMs
                            .takeIf { it > 0L }
                            ?: currentTrack.durationMs.coerceAtLeast(1L)
                        var isDragging by remember { mutableStateOf(false) }
                        var dragFraction by remember { mutableFloatStateOf(0f) }
                        val liveFraction = (state.playbackPositionMs.toFloat() / durationMs.toFloat())
                            .coerceIn(0f, 1f)

                        Slider(
                            value = if (isDragging) dragFraction else liveFraction,
                            onValueChange = { value ->
                                if (isHost) {
                                    isDragging = true
                                    dragFraction = value
                                }
                            },
                            onValueChangeFinished = {
                                if (isHost && isDragging) {
                                    isDragging = false
                                    onSeekTo((dragFraction * durationMs).toLong())
                                }
                            },
                            enabled = isHost,
                            colors = SliderDefaults.colors(
                                thumbColor = MaterialTheme.colorScheme.primary,
                                activeTrackColor = MaterialTheme.colorScheme.primary,
                                disabledThumbColor = MaterialTheme.colorScheme.secondary,
                                disabledActiveTrackColor = MaterialTheme.colorScheme.secondary
                            ),
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("playback_seek_slider")
                        )

                        Row(
                            horizontalArrangement = Arrangement.SpaceBetween,
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Text(
                                text = formatDuration(
                                    if (isDragging) (dragFraction * durationMs).toLong()
                                    else state.playbackPositionMs
                                ),
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            Text(
                                text = formatDuration(durationMs),
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }

                        Spacer(modifier = Modifier.height(14.dp))

                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(16.dp)
                        ) {
                            FilledTonalButton(
                                onClick = onOpenAddTrackSheet,
                                enabled = state.isMyTurn,
                                modifier = Modifier
                                    .height(48.dp)
                                    .testTag("stage_add_track_button")
                            ) {
                                Icon(Icons.Rounded.Add, contentDescription = null)
                                Spacer(modifier = Modifier.width(6.dp))
                                Text("Add")
                            }

                            if (isHost) {
                                FilledIconButton(
                                    onClick = onTogglePlayPause,
                                    colors = IconButtonDefaults.filledIconButtonColors(
                                        containerColor = MaterialTheme.colorScheme.primary,
                                        contentColor = MaterialTheme.colorScheme.onPrimary
                                    ),
                                    modifier = Modifier
                                        .size(64.dp)
                                        .testTag("play_pause_button")
                                ) {
                                    Icon(
                                        imageVector = if (state.isPlaying) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
                                        contentDescription = if (state.isPlaying) "Pause" else "Play",
                                        modifier = Modifier.size(34.dp)
                                    )
                                }

                                FilledIconButton(
                                    onClick = onHostSkipNext,
                                    colors = IconButtonDefaults.filledIconButtonColors(
                                        containerColor = MaterialTheme.colorScheme.surfaceContainerHigh
                                    ),
                                    modifier = Modifier
                                        .size(48.dp)
                                        .testTag("host_next_track_button")
                                ) {
                                    Icon(
                                        imageVector = Icons.Rounded.SkipNext,
                                        contentDescription = "Skip to next track"
                                    )
                                }
                            } else {
                                Surface(
                                    shape = RoundedCornerShape(50),
                                    color = MaterialTheme.colorScheme.secondaryContainer
                                ) {
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp)
                                    ) {
                                        Icon(
                                            imageVector = Icons.Rounded.Headphones,
                                            contentDescription = null,
                                            tint = MaterialTheme.colorScheme.secondary,
                                            modifier = Modifier.size(18.dp)
                                        )
                                        Spacer(modifier = Modifier.width(8.dp))
                                        Text(
                                            text = if (state.isPlaying) "Synced Live" else "Paused by Host",
                                            style = MaterialTheme.typography.labelLarge,
                                            color = MaterialTheme.colorScheme.onSecondaryContainer
                                        )
                                    }
                                }
                            }
                        }

                        Spacer(modifier = Modifier.height(18.dp))

                        Row(
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            FilledTonalButton(
                                onClick = onToggleVoteSkip,
                                colors = ButtonDefaults.filledTonalButtonColors(
                                    containerColor = if (hasVotedSkip) {
                                        MaterialTheme.colorScheme.errorContainer
                                    } else {
                                        MaterialTheme.colorScheme.surfaceContainerHigh
                                    },
                                    contentColor = if (hasVotedSkip) {
                                        MaterialTheme.colorScheme.error
                                    } else {
                                        MaterialTheme.colorScheme.onSurface
                                    }
                                ),
                                contentPadding = PaddingValues(horizontal = 10.dp, vertical = 10.dp),
                                modifier = Modifier
                                    .weight(1.25f)
                                    .height(48.dp)
                                    .testTag("vote_skip_button")
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.FastForward,
                                    contentDescription = null,
                                    modifier = Modifier.size(18.dp)
                                )
                                Spacer(modifier = Modifier.width(6.dp))
                                Text(
                                    text = "Skip ${party.skipVotes.size}/${party.skipThreshold}",
                                    style = MaterialTheme.typography.labelLarge,
                                    maxLines = 1
                                )
                            }

                            FilledTonalButton(
                                onClick = { onToggleLike(currentTrack.id) },
                                colors = ButtonDefaults.filledTonalButtonColors(
                                    containerColor = if (isLiked) {
                                        MaterialTheme.colorScheme.primaryContainer
                                    } else {
                                        MaterialTheme.colorScheme.surfaceContainerHigh
                                    },
                                    contentColor = if (isLiked) {
                                        MaterialTheme.colorScheme.primary
                                    } else {
                                        MaterialTheme.colorScheme.onSurface
                                    }
                                ),
                                contentPadding = PaddingValues(horizontal = 10.dp, vertical = 10.dp),
                                modifier = Modifier
                                    .weight(0.85f)
                                    .height(48.dp)
                                    .testTag("like_track_button")
                            ) {
                                Icon(
                                    imageVector = if (isLiked) Icons.Rounded.Favorite else Icons.Rounded.FavoriteBorder,
                                    contentDescription = "Like track",
                                    modifier = Modifier.size(18.dp)
                                )
                                Spacer(modifier = Modifier.width(4.dp))
                                Text("${currentTrack.likedByIds.size}")
                            }

                            FilledTonalButton(
                                onClick = onSaveTrackOffline,
                                colors = ButtonDefaults.filledTonalButtonColors(
                                    containerColor = if (isSaved) {
                                        MaterialTheme.colorScheme.secondaryContainer
                                    } else {
                                        MaterialTheme.colorScheme.surfaceContainerHigh
                                    },
                                    contentColor = if (isSaved) {
                                        MaterialTheme.colorScheme.secondary
                                    } else {
                                        MaterialTheme.colorScheme.onSurface
                                    }
                                ),
                                contentPadding = PaddingValues(horizontal = 10.dp, vertical = 10.dp),
                                modifier = Modifier
                                    .weight(1.1f)
                                    .height(48.dp)
                                    .testTag("save_track_offline_button")
                            ) {
                                Icon(
                                    imageVector = if (isSaved) Icons.Rounded.CheckCircle else Icons.Rounded.Download,
                                    contentDescription = "Save track offline",
                                    modifier = Modifier.size(18.dp)
                                )
                                Spacer(modifier = Modifier.width(6.dp))
                                Text(
                                    text = if (isSaved) "Saved" else "Save",
                                    maxLines = 1
                                )
                            }
                        }
                    } else {
                        Text(
                            text = "Queue is empty",
                            style = MaterialTheme.typography.headlineSmall
                        )
                        Spacer(modifier = Modifier.height(6.dp))
                        Text(
                            text = "Drop in a song from your phone or generate an offline trail groove to kick off the synced listening session.",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            textAlign = TextAlign.Center
                        )
                        Spacer(modifier = Modifier.height(18.dp))
                        Button(
                            onClick = onOpenAddTrackSheet,
                            enabled = state.isMyTurn,
                            modifier = Modifier
                                .height(50.dp)
                                .testTag("add_first_track_button")
                        ) {
                            Icon(Icons.Rounded.Add, contentDescription = null)
                            Spacer(modifier = Modifier.width(8.dp))
                            Text("Add First Track")
                        }
                    }
                }
            }
        }

        val upNext = party.queue.getOrNull(party.currentTrackIndex + 1)
        if (upNext != null) {
            item {
                AnimatedVisibility(visible = true) {
                    Surface(
                        shape = MaterialTheme.shapes.medium,
                        color = MaterialTheme.colorScheme.surfaceContainer
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 16.dp, vertical = 12.dp)
                        ) {
                            Text(
                                text = "UP NEXT",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.primary
                            )
                            Spacer(modifier = Modifier.width(12.dp))
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = upNext.title,
                                    style = MaterialTheme.typography.titleSmall,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Text(
                                    text = "${upNext.artist} • Picked by ${upNext.addedByName}",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                            Text(
                                text = formatDuration(upNext.durationMs),
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }
            }
        }

        item { Spacer(modifier = Modifier.height(16.dp)) }
    }
}

@Composable
private fun AcousticVinylStage(
    isPlaying: Boolean,
    albumArt: android.graphics.Bitmap?
) {
    val infiniteTransition = rememberInfiniteTransition(label = "vinyl_spin")
    val spinAngle by infiniteTransition.animateFloat(
        initialValue = 0f,
        targetValue = 360f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 14_000, easing = LinearEasing),
            repeatMode = RepeatMode.Restart
        ),
        label = "spin_angle"
    )
    val pulse by infiniteTransition.animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 2200, easing = LinearEasing),
            repeatMode = RepeatMode.Restart
        ),
        label = "wave_pulse"
    )

    val amber = MaterialTheme.colorScheme.primary
    val mint = MaterialTheme.colorScheme.secondary

    Box(
        contentAlignment = Alignment.Center,
        modifier = Modifier.size(216.dp)
    ) {
        Canvas(modifier = Modifier.fillMaxSize()) {
            val baseRadius = size.minDimension * 0.36f
            val maxExtra = size.minDimension * 0.14f
            if (isPlaying) {
                val r1 = baseRadius + maxExtra * pulse
                val r2 = baseRadius + maxExtra * ((pulse + 0.5f) % 1f)
                drawCircle(
                    color = amber.copy(alpha = (1f - pulse) * 0.38f),
                    radius = r1,
                    style = Stroke(width = 3.dp.toPx())
                )
                drawCircle(
                    color = mint.copy(alpha = (1f - ((pulse + 0.5f) % 1f)) * 0.35f),
                    radius = r2,
                    style = Stroke(width = 2.5.dp.toPx())
                )
            } else {
                drawCircle(
                    color = amber.copy(alpha = 0.16f),
                    radius = baseRadius + 8.dp.toPx(),
                    style = Stroke(width = 2.dp.toPx())
                )
            }
        }

        Box(
            modifier = Modifier
                .size(164.dp)
                .clip(CircleShape)
                .border(2.dp, MaterialTheme.colorScheme.outline, CircleShape)
                .rotate(if (isPlaying) spinAngle else 0f)
        ) {
            if (albumArt != null) {
                Image(
                    bitmap = albumArt.asImageBitmap(),
                    contentDescription = "Current track artwork",
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize()
                )
            } else {
                Image(
                    painter = painterResource(id = R.drawable.img_album_vinyl),
                    contentDescription = "TrailSync vinyl disc",
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize()
                )
            }
        }
    }
}

@Composable
private fun ScanningRadarDot(active: Boolean) {
    val transition = rememberInfiniteTransition(label = "scan_dot")
    val alpha by transition.animateFloat(
        initialValue = 0.3f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(tween(900), RepeatMode.Reverse),
        label = "dot_alpha"
    )
    Box(
        modifier = Modifier
            .size(8.dp)
            .clip(CircleShape)
            .background(
                if (active) MaterialTheme.colorScheme.secondary.copy(alpha = alpha)
                else MaterialTheme.colorScheme.outline
            )
    )
}

@Composable
private fun RadarPulseGraphic() {
    val transition = rememberInfiniteTransition(label = "radar")
    val progress by transition.animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(tween(2400, easing = LinearEasing)),
        label = "radar_progress"
    )
    val mint = MaterialTheme.colorScheme.secondary
    val amber = MaterialTheme.colorScheme.primary

    Box(
        contentAlignment = Alignment.Center,
        modifier = Modifier.size(56.dp)
    ) {
        Canvas(modifier = Modifier.fillMaxSize()) {
            val r = (size.minDimension / 2f) * progress
            drawCircle(
                color = mint.copy(alpha = (1f - progress) * 0.45f),
                radius = r,
                style = Stroke(width = 2.dp.toPx())
            )
            val r2 = (size.minDimension / 2f) * ((progress + 0.5f) % 1f)
            drawCircle(
                color = amber.copy(alpha = (1f - ((progress + 0.5f) % 1f)) * 0.35f),
                radius = r2,
                style = Stroke(width = 2.dp.toPx())
            )
        }
        Icon(
            imageVector = Icons.Rounded.WifiTethering,
            contentDescription = null,
            tint = mint,
            modifier = Modifier.size(24.dp)
        )
    }
}
