package com.example.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AudioFile
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.DarkMode
import androidx.compose.material.icons.rounded.GraphicEq
import androidx.compose.material.icons.rounded.Headphones
import androidx.compose.material.icons.rounded.LightMode
import androidx.compose.material.icons.rounded.MusicNote
import androidx.compose.material.icons.rounded.Router
import androidx.compose.material.icons.rounded.SignalWifiOff
import androidx.compose.material.icons.rounded.WifiTethering
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.example.audio.AudioMetadataHelper
import com.example.audio.TrailGroovePreset
import com.example.data.UserProfile
import com.example.model.QueueMode
import com.example.network.PartyProtocol
import com.example.ui.theme.MemberAvatarColors

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun HostPartySheet(
    defaultPartyName: String,
    isWifiDirectSupported: Boolean,
    onDismiss: () -> Unit,
    onStartHost: (partyName: String, mode: QueueMode, useWifiDirect: Boolean) -> Unit
) {
    var partyName by remember(defaultPartyName) { mutableStateOf(defaultPartyName) }
    var selectedMode by remember { mutableStateOf(QueueMode.TURN_BY_TURN) }
    var useWifiDirect by remember(isWifiDirectSupported) { mutableStateOf(isWifiDirectSupported) }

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
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            Text(
                text = "Start a Music Party",
                style = MaterialTheme.typography.headlineSmall
            )
            Text(
                text = "We'll generate a QR code and short Party Code so your crew can join in seconds — zero mobile data.",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )

            OutlinedTextField(
                value = partyName,
                onValueChange = { partyName = it },
                label = { Text("Party Name") },
                singleLine = true,
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("host_party_name_input")
            )

            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    text = "Who Picks Songs?",
                    style = MaterialTheme.typography.titleSmall
                )
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    FilterChip(
                        selected = selectedMode == QueueMode.TURN_BY_TURN,
                        onClick = { selectedMode = QueueMode.TURN_BY_TURN },
                        label = { Text("Take Turns (DJ)") },
                        modifier = Modifier.testTag("mode_turn_by_turn_chip")
                    )
                    FilterChip(
                        selected = selectedMode == QueueMode.OPEN_QUEUE,
                        onClick = { selectedMode = QueueMode.OPEN_QUEUE },
                        label = { Text("Open Queue") },
                        modifier = Modifier.testTag("mode_open_queue_chip")
                    )
                }
                Text(
                    text = if (selectedMode == QueueMode.TURN_BY_TURN) {
                        "Everyone takes turns picking the next song clockwise."
                    } else {
                        "Any friend can add tracks to the queue anytime."
                    },
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }

            if (isWifiDirectSupported) {
                Surface(
                    shape = MaterialTheme.shapes.medium,
                    color = MaterialTheme.colorScheme.surfaceContainer
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween,
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 14.dp, vertical = 10.dp)
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier.weight(1f)
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.WifiTethering,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.secondary
                            )
                            Spacer(modifier = Modifier.width(12.dp))
                            Column {
                                Text(
                                    text = "Auto Wi-Fi Direct Group",
                                    style = MaterialTheme.typography.titleSmall
                                )
                                Text(
                                    text = "Friends scan your QR to connect directly without Hotspot",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                        Spacer(modifier = Modifier.width(8.dp))
                        Switch(
                            checked = useWifiDirect,
                            onCheckedChange = { useWifiDirect = it },
                            modifier = Modifier.testTag("host_wifi_direct_switch")
                        )
                    }
                }
            }

            Button(
                onClick = { onStartHost(partyName, selectedMode, useWifiDirect) },
                modifier = Modifier
                    .fillMaxWidth()
                    .height(54.dp)
                    .testTag("confirm_host_party_button")
            ) {
                Text("Start Party & Show QR", style = MaterialTheme.typography.titleMedium)
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AddTrackSheet(
    isGenerating: Boolean,
    onDismiss: () -> Unit,
    onPickFromPhone: () -> Unit,
    onGenerateGroove: (TrailGroovePreset) -> Unit
) {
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
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            Text(
                text = "Add Music to Party Queue",
                style = MaterialTheme.typography.headlineSmall
            )
            Text(
                text = "Pick MP3, M4A, WAV, OGG, or FLAC tracks from your device. Your phone beams the file directly over local Wi-Fi.",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )

            Button(
                onClick = {
                    onDismiss()
                    onPickFromPhone()
                },
                modifier = Modifier
                    .fillMaxWidth()
                    .height(54.dp)
                    .testTag("pick_audio_files_button")
            ) {
                Icon(Icons.Rounded.AudioFile, contentDescription = null)
                Spacer(modifier = Modifier.width(10.dp))
                Text("Pick Audio Files from Device", style = MaterialTheme.typography.labelLarge)
            }

            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)

            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(
                        text = "Instant Offline Synth Loops (WAV)",
                        style = MaterialTheme.typography.titleSmall
                    )
                    if (isGenerating) {
                        CircularProgressIndicator(modifier = Modifier.size(18.dp), strokeWidth = 2.dp)
                    }
                }
                Text(
                    text = "No MP3s handy? Synthesize a real 36-second offline WAV loop right on-device to test group headphone sync & downloads.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )

                AudioMetadataHelper.trailGroovePresets.forEach { preset ->
                    Surface(
                        shape = MaterialTheme.shapes.medium,
                        color = MaterialTheme.colorScheme.surfaceContainer,
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(MaterialTheme.shapes.medium)
                            .clickable(enabled = !isGenerating) {
                                onGenerateGroove(preset)
                                onDismiss()
                            }
                            .testTag("synth_preset_${preset.id}")
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier.padding(14.dp)
                        ) {
                            Box(
                                contentAlignment = Alignment.Center,
                                modifier = Modifier
                                    .size(40.dp)
                                    .clip(RoundedCornerShape(10.dp))
                                    .background(MaterialTheme.colorScheme.primaryContainer)
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.GraphicEq,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.primary
                                )
                            }
                            Spacer(modifier = Modifier.width(12.dp))
                            Column(modifier = Modifier.weight(1f)) {
                                Text(preset.title, style = MaterialTheme.typography.titleSmall)
                                Text(
                                    text = "${preset.bpm} BPM • ${preset.durationSec}s WAV • Offline",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            Icon(
                                imageVector = Icons.Rounded.MusicNote,
                                contentDescription = "Add synthesized groove",
                                tint = MaterialTheme.colorScheme.secondary
                            )
                        }
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun DirectIpConnectSheet(
    suggestedGatewayIp: String?,
    onDismiss: () -> Unit,
    onConnect: (ip: String, port: Int) -> Unit
) {
    var ipText by remember(suggestedGatewayIp) {
        mutableStateOf(suggestedGatewayIp ?: "192.168.43.1")
    }
    var portText by remember { mutableStateOf(PartyProtocol.DEFAULT_CONTROL_PORT.toString()) }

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
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            Text(
                text = "Connect by Local IP",
                style = MaterialTheme.typography.headlineSmall
            )
            Text(
                text = "Enter the Host IP shown on the Host phone's Crew tab. On an Android hotspot, the host is usually the gateway IP.",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )

            if (suggestedGatewayIp != null) {
                FilledTonalButton(
                    onClick = { ipText = suggestedGatewayIp },
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("fill_hotspot_gateway_button")
                ) {
                    Icon(Icons.Rounded.Router, contentDescription = null)
                    Spacer(modifier = Modifier.width(8.dp))
                    Text("Use Detected Hotspot Host ($suggestedGatewayIp)")
                }
            }

            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                OutlinedTextField(
                    value = ipText,
                    onValueChange = { ipText = it },
                    label = { Text("Host IP Address") },
                    singleLine = true,
                    modifier = Modifier
                        .weight(2f)
                        .testTag("direct_ip_input")
                )
                OutlinedTextField(
                    value = portText,
                    onValueChange = { portText = it.filter { ch -> ch.isDigit() } },
                    label = { Text("Port") },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    modifier = Modifier
                        .weight(1f)
                        .testTag("direct_port_input")
                )
            }

            Button(
                onClick = {
                    val parsedPort = portText.toIntOrNull() ?: PartyProtocol.DEFAULT_CONTROL_PORT
                    onConnect(ipText.trim(), parsedPort)
                    onDismiss()
                },
                modifier = Modifier
                    .fillMaxWidth()
                    .height(52.dp)
                    .testTag("confirm_direct_connect_button")
            ) {
                Text("Join Party", style = MaterialTheme.typography.labelLarge)
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun HotspotGuideSheet(onDismiss: () -> Unit) {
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
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            Text(
                text = "Zero-Data Hiking Hotspot Guide",
                style = MaterialTheme.typography.headlineSmall
            )
            Text(
                text = "Listen together deep in the mountains with zero cell signal and zero mobile data usage.",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )

            GuideStepCard(
                step = "1",
                icon = Icons.Rounded.SignalWifiOff,
                title = "Turn Mobile Data OFF & Hotspot ON",
                body = "One hiker enables Android Mobile Hotspot (even with Airplane Mode / Mobile Data turned off). This creates a private local Wi-Fi bubble."
            )
            GuideStepCard(
                step = "2",
                icon = Icons.Rounded.WifiTethering,
                title = "Crew Joins the Hotspot Wi-Fi",
                body = "Friends connect their Wi-Fi to that hotspot. Tap 'Keep Connected' if Android says 'No internet access'."
            )
            GuideStepCard(
                step = "3",
                icon = Icons.Rounded.Headphones,
                title = "Host & Sync Headphones",
                body = "Host taps 'Host a Party'. Friends tap the discovered party (or 'Connect to Hotspot Host'), plug in headphones, take turns queuing tracks, and save favorites offline!"
            )

            OutlinedButton(
                onClick = onDismiss,
                modifier = Modifier
                    .fillMaxWidth()
                    .height(48.dp)
                    .testTag("close_hotspot_guide_button")
            ) {
                Text("Got It")
            }
        }
    }
}

@Composable
private fun GuideStepCard(
    step: String,
    icon: ImageVector,
    title: String,
    body: String
) {
    Surface(
        shape = MaterialTheme.shapes.medium,
        color = MaterialTheme.colorScheme.surfaceContainer
    ) {
        Row(
            verticalAlignment = Alignment.Top,
            modifier = Modifier
                .fillMaxWidth()
                .padding(14.dp)
        ) {
            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier
                    .size(36.dp)
                    .clip(CircleShape)
                    .background(MaterialTheme.colorScheme.primaryContainer)
            ) {
                Icon(
                    imageVector = icon,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(20.dp)
                )
            }
            Spacer(modifier = Modifier.width(12.dp))
            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(
                    text = "Step $step • $title",
                    style = MaterialTheme.typography.titleSmall
                )
                Text(
                    text = body,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ProfileSheet(
    profile: UserProfile,
    onDismiss: () -> Unit,
    onSave: (name: String, color: Long) -> Unit,
    onToggleTheme: () -> Unit
) {
    var name by remember(profile.displayName) { mutableStateOf(profile.displayName) }
    var selectedColor by remember(profile.avatarColor) { mutableLongStateOf(profile.avatarColor) }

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
            verticalArrangement = Arrangement.spacedBy(18.dp)
        ) {
            Text(
                text = "Hiker Profile & Display",
                style = MaterialTheme.typography.headlineSmall
            )

            Row(verticalAlignment = Alignment.CenterVertically) {
                MemberAvatar(name = name, colorLong = selectedColor, size = 56.dp, highlightBorder = true)
                Spacer(modifier = Modifier.width(16.dp))
                OutlinedTextField(
                    value = name,
                    onValueChange = { name = it },
                    label = { Text("Trail Nickname") },
                    singleLine = true,
                    modifier = Modifier
                        .weight(1f)
                        .testTag("profile_name_input")
                )
            }

            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text("Crew Badge Color", style = MaterialTheme.typography.titleSmall)
                Row(
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    MemberAvatarColors.forEach { hex ->
                        val isSelected = selectedColor == hex
                        Box(
                            contentAlignment = Alignment.Center,
                            modifier = Modifier
                                .size(34.dp)
                                .clip(CircleShape)
                                .background(Color(hex))
                                .border(
                                    width = if (isSelected) 3.dp else 0.dp,
                                    color = MaterialTheme.colorScheme.onSurface,
                                    shape = CircleShape
                                )
                                .clickable { selectedColor = hex }
                        ) {
                            if (isSelected) {
                                Icon(
                                    imageVector = Icons.Rounded.Check,
                                    contentDescription = "Selected color",
                                    tint = Color.Black,
                                    modifier = Modifier.size(18.dp)
                                )
                            }
                        }
                    }
                }
            }

            Surface(
                shape = MaterialTheme.shapes.medium,
                color = MaterialTheme.colorScheme.surfaceContainer
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 12.dp)
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(
                            imageVector = if (profile.darkTheme) Icons.Rounded.DarkMode else Icons.Rounded.LightMode,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary
                        )
                        Spacer(modifier = Modifier.width(12.dp))
                        Column {
                            Text("Night Campfire Theme", style = MaterialTheme.typography.titleSmall)
                            Text(
                                text = "Battery-friendly dark pine palette",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                    Switch(
                        checked = profile.darkTheme,
                        onCheckedChange = { onToggleTheme() },
                        modifier = Modifier.testTag("theme_toggle_switch")
                    )
                }
            }

            Button(
                onClick = {
                    onSave(name, selectedColor)
                    onDismiss()
                },
                modifier = Modifier
                    .fillMaxWidth()
                    .height(52.dp)
                    .testTag("save_profile_button")
            ) {
                Text("Save Profile")
            }
        }
    }
}
