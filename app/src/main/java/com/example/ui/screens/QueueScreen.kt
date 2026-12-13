package com.example.ui.screens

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
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.Favorite
import androidx.compose.material.icons.rounded.FavoriteBorder
import androidx.compose.material.icons.rounded.GraphicEq
import androidx.compose.material.icons.rounded.QueueMusic
import androidx.compose.material.icons.rounded.SkipNext
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.model.PartyRole
import com.example.model.PartyTrack
import com.example.model.QueueMode
import com.example.ui.components.MemberAvatar
import com.example.ui.components.formatDuration
import com.example.ui.components.formatFileSize
import com.example.viewmodel.TrailSyncUiState

@Composable
fun QueueScreen(
    state: TrailSyncUiState,
    onOpenHostSheet: () -> Unit,
    onOpenAddTrackSheet: () -> Unit,
    onSetQueueMode: (QueueMode) -> Unit,
    onPassTurn: () -> Unit,
    onPlayTrackAt: (Int) -> Unit,
    onToggleLike: (String) -> Unit,
    onSaveTrackOffline: (PartyTrack) -> Unit
) {
    val party = state.party

    Box(
        contentAlignment = Alignment.TopCenter,
        modifier = Modifier.fillMaxSize()
    ) {
        if (party == null) {
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.Center,
                modifier = Modifier
                    .fillMaxSize()
                    .widthIn(max = 460.dp)
                    .padding(28.dp)
            ) {
                Icon(
                    imageVector = Icons.Rounded.QueueMusic,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(60.dp)
                )
                Spacer(modifier = Modifier.height(14.dp))
                Text(
                    text = "Shared Trail Queue",
                    style = MaterialTheme.typography.headlineSmall
                )
                Spacer(modifier = Modifier.height(6.dp))
                Text(
                    text = "Host or join a local party to take turns putting on songs, vote to skip, and download crew favorites.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    textAlign = TextAlign.Center
                )
                Spacer(modifier = Modifier.height(18.dp))
                Button(
                    onClick = onOpenHostSheet,
                    modifier = Modifier.testTag("queue_empty_host_button")
                ) {
                    Text("Host a Party")
                }
            }
            return@Box
        }

        val isHost = state.role == PartyRole.HOST
        val myId = state.profile.memberId

        LazyColumn(
            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 14.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
            modifier = Modifier
                .widthIn(max = 640.dp)
                .fillMaxSize()
        ) {
            // Header + Add Track CTA
            item {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column {
                        Text("Shared Queue", style = MaterialTheme.typography.headlineMedium)
                        Text(
                            text = "${party.queue.size} tracks • ${if (party.queueMode == QueueMode.TURN_BY_TURN) "Turn-by-Turn DJ" else "Open Queue"}",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    Button(
                        onClick = onOpenAddTrackSheet,
                        enabled = state.isMyTurn,
                        modifier = Modifier
                            .height(48.dp)
                            .testTag("queue_add_track_button")
                    ) {
                        Icon(Icons.Rounded.Add, contentDescription = null)
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(if (state.isMyTurn) "Add Song" else "Wait Turn")
                    }
                }
            }

            // DJ Turn Order Carousel & Mode Controls
            item {
                Surface(
                    shape = MaterialTheme.shapes.large,
                    color = MaterialTheme.colorScheme.surfaceContainer,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        verticalArrangement = Arrangement.spacedBy(12.dp),
                        modifier = Modifier.padding(16.dp)
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween,
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Text(
                                text = "DJ Turn Rotation",
                                style = MaterialTheme.typography.titleMedium
                            )
                            if (party.queueMode == QueueMode.TURN_BY_TURN &&
                                (state.isMyTurn || isHost) &&
                                party.members.size > 1
                            ) {
                                OutlinedButton(
                                    onClick = onPassTurn,
                                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                                    modifier = Modifier.testTag("queue_pass_turn_button")
                                ) {
                                    Icon(
                                        imageVector = Icons.Rounded.SkipNext,
                                        contentDescription = null,
                                        modifier = Modifier.size(16.dp)
                                    )
                                    Spacer(modifier = Modifier.width(4.dp))
                                    Text("Pass Turn", style = MaterialTheme.typography.labelLarge)
                                }
                            }
                        }

                        if (isHost) {
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                FilterChip(
                                    selected = party.queueMode == QueueMode.TURN_BY_TURN,
                                    onClick = { onSetQueueMode(QueueMode.TURN_BY_TURN) },
                                    label = { Text("Turn-by-Turn DJ") },
                                    modifier = Modifier.testTag("queue_mode_turn_chip")
                                )
                                FilterChip(
                                    selected = party.queueMode == QueueMode.OPEN_QUEUE,
                                    onClick = { onSetQueueMode(QueueMode.OPEN_QUEUE) },
                                    label = { Text("Open Queue") },
                                    modifier = Modifier.testTag("queue_mode_open_chip")
                                )
                            }
                        }

                        LazyRow(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                            itemsIndexed(party.members, key = { _, m -> m.id }) { idx, member ->
                                val isCurrentDj = party.queueMode == QueueMode.TURN_BY_TURN &&
                                    party.currentTurnMemberId == member.id
                                Column(
                                    horizontalAlignment = Alignment.CenterHorizontally,
                                    modifier = Modifier.width(68.dp)
                                ) {
                                    MemberAvatar(
                                        name = member.name,
                                        colorLong = member.avatarColor,
                                        size = 46.dp,
                                        highlightBorder = isCurrentDj
                                    )
                                    Spacer(modifier = Modifier.height(6.dp))
                                    Text(
                                        text = if (member.id == myId) "You" else member.name,
                                        style = MaterialTheme.typography.labelMedium,
                                        fontWeight = if (isCurrentDj) FontWeight.Bold else FontWeight.Normal,
                                        color = if (isCurrentDj) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    Text(
                                        text = if (isCurrentDj) "ON DECK" else "#${idx + 1}",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = if (isCurrentDj) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                            }
                        }
                    }
                }
            }

            // Track List
            if (party.queue.isEmpty()) {
                item {
                    Surface(
                        shape = MaterialTheme.shapes.large,
                        color = MaterialTheme.colorScheme.surfaceContainerLow,
                        modifier = Modifier
                            .fillMaxWidth()
                            .border(
                                1.dp,
                                MaterialTheme.colorScheme.outlineVariant,
                                MaterialTheme.shapes.large
                            )
                    ) {
                        Column(
                            horizontalAlignment = Alignment.CenterHorizontally,
                            modifier = Modifier.padding(24.dp)
                        ) {
                            Text("No songs queued yet", style = MaterialTheme.typography.titleMedium)
                            Spacer(modifier = Modifier.height(6.dp))
                            Text(
                                text = "Tap 'Add Song' to pick local tracks or generate an offline trail groove.",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                textAlign = TextAlign.Center
                            )
                        }
                    }
                }
            } else {
                itemsIndexed(party.queue, key = { _, track -> track.id }) { index, track ->
                    val isCurrent = index == party.currentTrackIndex
                    val isLiked = myId in track.likedByIds
                    val isSaved = track.id in state.savedTrackIds

                    QueueTrackRow(
                        index = index,
                        track = track,
                        isCurrent = isCurrent,
                        isHost = isHost,
                        isLiked = isLiked,
                        isSaved = isSaved,
                        onSelect = { if (isHost) onPlayTrackAt(index) },
                        onToggleLike = { onToggleLike(track.id) },
                        onSaveOffline = { onSaveTrackOffline(track) }
                    )
                }
            }

            item { Spacer(modifier = Modifier.height(16.dp)) }
        }
    }
}

@Composable
private fun QueueTrackRow(
    index: Int,
    track: PartyTrack,
    isCurrent: Boolean,
    isHost: Boolean,
    isLiked: Boolean,
    isSaved: Boolean,
    onSelect: () -> Unit,
    onToggleLike: () -> Unit,
    onSaveOffline: () -> Unit
) {
    Surface(
        shape = MaterialTheme.shapes.medium,
        color = if (isCurrent) {
            MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.55f)
        } else {
            MaterialTheme.colorScheme.surfaceContainer
        },
        modifier = Modifier
            .fillMaxWidth()
            .clip(MaterialTheme.shapes.medium)
            .then(
                if (isCurrent) {
                    Modifier.border(
                        1.5.dp,
                        MaterialTheme.colorScheme.primary,
                        MaterialTheme.shapes.medium
                    )
                } else {
                    Modifier
                }
            )
            .clickable(enabled = isHost, onClick = onSelect)
            .testTag("queue_track_item_$index")
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp)
        ) {
            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier
                    .size(40.dp)
                    .clip(RoundedCornerShape(10.dp))
                    .background(
                        if (isCurrent) MaterialTheme.colorScheme.primary
                        else MaterialTheme.colorScheme.surfaceContainerHigh
                    )
            ) {
                if (isCurrent) {
                    Icon(
                        imageVector = Icons.Rounded.GraphicEq,
                        contentDescription = "Now playing",
                        tint = MaterialTheme.colorScheme.onPrimary,
                        modifier = Modifier.size(20.dp)
                    )
                } else {
                    Text(
                        text = "${index + 1}",
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }

            Spacer(modifier = Modifier.width(12.dp))

            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = track.title,
                    style = MaterialTheme.typography.titleSmall,
                    color = if (isCurrent) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = "${track.artist} • by ${track.addedByName}",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = "${formatDuration(track.durationMs)} • ${formatFileSize(track.fileSizeBytes)}",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }

            IconButton(
                onClick = onToggleLike,
                modifier = Modifier.testTag("queue_like_${track.id}")
            ) {
                Icon(
                    imageVector = if (isLiked) Icons.Rounded.Favorite else Icons.Rounded.FavoriteBorder,
                    contentDescription = "Like track",
                    tint = if (isLiked) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant
                )
            }

            IconButton(
                onClick = onSaveOffline,
                modifier = Modifier.testTag("queue_save_${track.id}")
            ) {
                Icon(
                    imageVector = if (isSaved) Icons.Rounded.CheckCircle else Icons.Rounded.Download,
                    contentDescription = if (isSaved) "Track saved offline" else "Download track offline",
                    tint = if (isSaved) MaterialTheme.colorScheme.secondary else MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
    }
}
