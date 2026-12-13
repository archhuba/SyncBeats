package com.example.network

import android.util.Log
import com.example.model.PartyMember
import com.example.model.PartySnapshot
import com.example.model.PartyTrack
import com.example.model.PlaybackSyncState
import com.example.model.QueueMode
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import org.json.JSONObject
import java.io.BufferedReader
import java.io.BufferedWriter
import java.io.InputStreamReader
import java.io.OutputStreamWriter
import java.net.ServerSocket
import java.net.Socket
import java.util.concurrent.ConcurrentHashMap

class PartyHostServer(
    private val scope: CoroutineScope
) {
    private val tag = "PartyHostServer"

    private data class ClientSession(
        val socket: Socket,
        val writer: BufferedWriter,
        var memberId: String? = null
    )

    private val clients = ConcurrentHashMap<String, ClientSession>()
    private val stateLock = Any()

    private val _snapshot = MutableStateFlow<PartySnapshot?>(null)
    val snapshot: StateFlow<PartySnapshot?> = _snapshot.asStateFlow()

    private var serverSocket: ServerSocket? = null
    private var acceptJob: Job? = null

    var controlPort: Int = PartyProtocol.DEFAULT_CONTROL_PORT
        private set

    fun start(
        partyId: String,
        partyName: String,
        hostMember: PartyMember,
        hostIp: String,
        mediaPort: Int,
        initialQueueMode: QueueMode = QueueMode.TURN_BY_TURN,
        preferredPort: Int = PartyProtocol.DEFAULT_CONTROL_PORT
    ): Int {
        stop()
        val socket = runCatching { ServerSocket(preferredPort) }
            .getOrElse { ServerSocket(0) }
        serverSocket = socket
        controlPort = socket.localPort

        synchronized(stateLock) {
            _snapshot.value = PartySnapshot(
                partyId = partyId,
                partyName = partyName,
                hostId = hostMember.id,
                hostIp = hostIp,
                controlPort = controlPort,
                mediaPort = mediaPort,
                members = listOf(hostMember),
                queue = emptyList(),
                currentTrackIndex = -1,
                playback = PlaybackSyncState(),
                queueMode = initialQueueMode,
                currentTurnMemberId = hostMember.id,
                skipVotes = emptySet(),
                stateRevision = 1L
            )
        }

        acceptJob = scope.launch(Dispatchers.IO) {
            while (isActive && !socket.isClosed) {
                try {
                    val clientSocket = socket.accept()
                    clientSocket.tcpNoDelay = true
                    launch(Dispatchers.IO) { handleClient(clientSocket) }
                } catch (e: Exception) {
                    if (isActive && !socket.isClosed) {
                        Log.w(tag, "TCP accept error: ${e.message}")
                    }
                }
            }
        }
        return controlPort
    }

    fun stop() {
        acceptJob?.cancel()
        acceptJob = null
        clients.values.forEach { runCatching { it.socket.close() } }
        clients.clear()
        runCatching { serverSocket?.close() }
        serverSocket = null
        synchronized(stateLock) {
            _snapshot.value = null
        }
    }

    fun updateHostIp(newIp: String) {
        if (newIp.isBlank()) return
        updateSnapshot { current ->
            if (current.hostIp == newIp) current else current.copy(hostIp = newIp)
        }
    }

    fun buildBeaconPayload(): JSONObject? {
        val snap = _snapshot.value ?: return null
        val hostName = snap.members.firstOrNull { it.isHost }?.name ?: "Host"
        return JSONObject().apply {
            put("magic", "TRAILSYNC_BEACON")
            put("partyId", snap.partyId)
            put("partyName", snap.partyName)
            put("hostName", hostName)
            put("hostIp", snap.hostIp)
            put("controlPort", snap.controlPort)
            put("mediaPort", snap.mediaPort)
            put("memberCount", snap.members.size)
        }
    }

    fun addTrack(track: PartyTrack): Result<PartySnapshot> {
        var resultError: String? = null
        val updated = updateSnapshot { current ->
            val allowed = PartyProtocol.canMemberAddTrack(
                memberId = track.addedById,
                queueMode = current.queueMode,
                currentTurnMemberId = current.currentTurnMemberId,
                members = current.members
            )
            if (!allowed) {
                val djName = current.members.firstOrNull { it.id == current.currentTurnMemberId }?.name ?: "another hiker"
                resultError = "Wait for your turn — $djName is DJ right now"
                return@updateSnapshot current
            }

            val newQueue = current.queue + track
            val wasEmpty = current.currentTrackIndex < 0 || current.currentTrack == null
            val newIndex = if (wasEmpty) 0 else current.currentTrackIndex
            val newPlayback = if (wasEmpty) {
                PlaybackSyncState(
                    trackId = track.id,
                    isPlaying = true,
                    anchorHostTimeMs = System.currentTimeMillis() + 350L,
                    anchorPositionMs = 0L,
                    revision = current.playback.revision + 1L
                )
            } else {
                current.playback
            }

            val nextTurn = if (current.queueMode == QueueMode.TURN_BY_TURN) {
                PartyProtocol.nextTurnMemberId(current.members, track.addedById)
            } else {
                current.currentTurnMemberId
            }

            current.copy(
                queue = newQueue,
                currentTrackIndex = newIndex,
                playback = newPlayback,
                currentTurnMemberId = nextTurn,
                skipVotes = if (wasEmpty) emptySet() else current.skipVotes
            )
        }
        return if (resultError != null || updated == null) {
            Result.failure(IllegalStateException(resultError ?: "Party not active"))
        } else {
            Result.success(updated)
        }
    }

    fun hostTogglePlayPause(currentPositionMs: Long) {
        updateSnapshot { current ->
            val activeTrack = current.currentTrack ?: return@updateSnapshot current
            val nowPlaying = !current.playback.isPlaying
            current.copy(
                playback = PlaybackSyncState(
                    trackId = activeTrack.id,
                    isPlaying = nowPlaying,
                    anchorHostTimeMs = System.currentTimeMillis() + if (nowPlaying) 250L else 0L,
                    anchorPositionMs = currentPositionMs.coerceAtLeast(0L),
                    revision = current.playback.revision + 1L
                )
            )
        }
    }

    fun hostSeekTo(positionMs: Long) {
        updateSnapshot { current ->
            val activeTrack = current.currentTrack ?: return@updateSnapshot current
            val clamped = if (activeTrack.durationMs > 0L) {
                positionMs.coerceIn(0L, activeTrack.durationMs)
            } else {
                positionMs.coerceAtLeast(0L)
            }
            current.copy(
                playback = PlaybackSyncState(
                    trackId = activeTrack.id,
                    isPlaying = current.playback.isPlaying,
                    anchorHostTimeMs = System.currentTimeMillis() + if (current.playback.isPlaying) 220L else 0L,
                    anchorPositionMs = clamped,
                    revision = current.playback.revision + 1L
                )
            )
        }
    }

    fun hostPlayTrackAt(index: Int) {
        updateSnapshot { current ->
            val track = current.queue.getOrNull(index) ?: return@updateSnapshot current
            current.copy(
                currentTrackIndex = index,
                skipVotes = emptySet(),
                playback = PlaybackSyncState(
                    trackId = track.id,
                    isPlaying = true,
                    anchorHostTimeMs = System.currentTimeMillis() + 350L,
                    anchorPositionMs = 0L,
                    revision = current.playback.revision + 1L
                )
            )
        }
    }

    fun hostAdvanceNextTrack(autoPlay: Boolean = true) {
        updateSnapshot { current ->
            advanceToNextInternal(current, autoPlay)
        }
    }

    fun setQueueMode(mode: QueueMode) {
        updateSnapshot { current ->
            current.copy(
                queueMode = mode,
                currentTurnMemberId = current.currentTurnMemberId ?: current.members.firstOrNull()?.id
            )
        }
    }

    fun passTurn(memberId: String) {
        updateSnapshot { current ->
            if (current.queueMode != QueueMode.TURN_BY_TURN) return@updateSnapshot current
            if (current.currentTurnMemberId != memberId && memberId != current.hostId) {
                return@updateSnapshot current
            }
            val nextId = PartyProtocol.nextTurnMemberId(current.members, current.currentTurnMemberId)
            current.copy(currentTurnMemberId = nextId)
        }
    }

    fun toggleVoteSkip(memberId: String): Boolean {
        var didSkip = false
        updateSnapshot { current ->
            if (current.currentTrack == null) return@updateSnapshot current
            val newVotes = if (memberId in current.skipVotes) {
                current.skipVotes - memberId
            } else {
                current.skipVotes + memberId
            }
            if (PartyProtocol.shouldSkipTrack(newVotes.size, current.members.size)) {
                didSkip = true
                advanceToNextInternal(current.copy(skipVotes = emptySet()), autoPlay = true)
            } else {
                current.copy(skipVotes = newVotes)
            }
        }
        return didSkip
    }

    fun toggleLikeTrack(memberId: String, trackId: String) {
        updateSnapshot { current ->
            val updatedQueue = current.queue.map { track ->
                if (track.id == trackId) {
                    val newLikes = if (memberId in track.likedByIds) {
                        track.likedByIds - memberId
                    } else {
                        track.likedByIds + memberId
                    }
                    track.copy(likedByIds = newLikes)
                } else {
                    track
                }
            }
            current.copy(queue = updatedQueue)
        }
    }

    private fun advanceToNextInternal(current: PartySnapshot, autoPlay: Boolean): PartySnapshot {
        if (current.queue.isEmpty()) {
            return current.copy(
                currentTrackIndex = -1,
                skipVotes = emptySet(),
                playback = PlaybackSyncState(revision = current.playback.revision + 1L)
            )
        }
        val nextIndex = current.currentTrackIndex + 1
        return if (nextIndex < current.queue.size) {
            val nextTrack = current.queue[nextIndex]
            current.copy(
                currentTrackIndex = nextIndex,
                skipVotes = emptySet(),
                playback = PlaybackSyncState(
                    trackId = nextTrack.id,
                    isPlaying = autoPlay,
                    anchorHostTimeMs = System.currentTimeMillis() + if (autoPlay) 350L else 0L,
                    anchorPositionMs = 0L,
                    revision = current.playback.revision + 1L
                )
            )
        } else {
            // Reached end of queue — pause at end of last track
            val lastTrack = current.queue.last()
            current.copy(
                currentTrackIndex = current.queue.lastIndex,
                skipVotes = emptySet(),
                playback = PlaybackSyncState(
                    trackId = lastTrack.id,
                    isPlaying = false,
                    anchorHostTimeMs = System.currentTimeMillis(),
                    anchorPositionMs = 0L,
                    revision = current.playback.revision + 1L
                )
            )
        }
    }

    private fun handleClient(socket: Socket) {
        var registeredMemberId: String? = null
        try {
            val reader = BufferedReader(InputStreamReader(socket.getInputStream(), Charsets.UTF_8))
            val writer = BufferedWriter(OutputStreamWriter(socket.getOutputStream(), Charsets.UTF_8))
            val session = ClientSession(socket = socket, writer = writer)

            while (!socket.isClosed) {
                val line = reader.readLine() ?: break
                val msg = runCatching { JSONObject(line) }.getOrNull() ?: continue
                when (msg.optString("type")) {
                    PartyProtocol.TYPE_HELLO -> {
                        val memberObj = msg.optJSONObject("member") ?: continue
                        val incoming = PartyMember.fromJson(memberObj).copy(
                            isHost = false,
                            joinedAtMs = System.currentTimeMillis()
                        )
                        registeredMemberId = incoming.id
                        session.memberId = incoming.id
                        clients[incoming.id] = session

                        val snap = updateSnapshot(broadcast = false) { current ->
                            val filtered = current.members.filterNot { it.id == incoming.id }
                            current.copy(members = filtered + incoming)
                        }
                        if (snap != null) {
                            sendLine(session, PartyProtocol.buildWelcome(snap))
                            broadcastSnapshot(snap, excludeMemberId = incoming.id)
                        }
                    }

                    PartyProtocol.TYPE_PING -> {
                        val t2 = System.currentTimeMillis()
                        val t1 = msg.optLong("t1", 0L)
                        val memberId = msg.optString("memberId")
                        val lastRtt = msg.optLong("lastRttMs", 0L)
                        val t3 = System.currentTimeMillis()
                        sendLine(session, PartyProtocol.buildPong(t1, t2, t3))

                        if (memberId.isNotEmpty() && lastRtt >= 0L) {
                            updateMemberRtt(memberId, lastRtt)
                        }
                    }

                    PartyProtocol.TYPE_ADD_TRACK -> {
                        val trackObj = msg.optJSONObject("track") ?: continue
                        val track = PartyTrack.fromJson(trackObj)
                        val res = addTrack(track)
                        if (res.isFailure) {
                            sendLine(
                                session,
                                PartyProtocol.buildError(res.exceptionOrNull()?.message ?: "Cannot add track")
                            )
                        }
                    }

                    PartyProtocol.TYPE_VOTE_SKIP -> {
                        val memberId = msg.optString("memberId")
                        if (memberId.isNotEmpty()) toggleVoteSkip(memberId)
                    }

                    PartyProtocol.TYPE_TOGGLE_LIKE -> {
                        val memberId = msg.optString("memberId")
                        val trackId = msg.optString("trackId")
                        if (memberId.isNotEmpty() && trackId.isNotEmpty()) {
                            toggleLikeTrack(memberId, trackId)
                        }
                    }

                    PartyProtocol.TYPE_PASS_TURN -> {
                        val memberId = msg.optString("memberId")
                        if (memberId.isNotEmpty()) passTurn(memberId)
                    }

                    PartyProtocol.TYPE_LEAVE -> break
                }
            }
        } catch (e: Exception) {
            Log.d(tag, "Client disconnected: ${e.message}")
        } finally {
            runCatching { socket.close() }
            registeredMemberId?.let { id ->
                clients.remove(id)
                updateSnapshot { current ->
                    val remaining = current.members.filterNot { it.id == id }
                    val newTurn = if (current.currentTurnMemberId == id) {
                        remaining.firstOrNull()?.id
                    } else {
                        current.currentTurnMemberId
                    }
                    val newVotes = current.skipVotes - id
                    current.copy(
                        members = remaining,
                        currentTurnMemberId = newTurn,
                        skipVotes = newVotes
                    )
                }
            }
        }
    }

    private fun updateMemberRtt(memberId: String, rttMs: Long) {
        synchronized(stateLock) {
            val current = _snapshot.value ?: return
            val existing = current.members.firstOrNull { it.id == memberId } ?: return
            if (kotlin.math.abs(existing.rttMs - rttMs) < 3L) return
            val updated = current.copy(
                members = current.members.map {
                    if (it.id == memberId) it.copy(rttMs = rttMs) else it
                }
            )
            _snapshot.value = updated
        }
    }

    private fun updateSnapshot(
        broadcast: Boolean = true,
        transform: (PartySnapshot) -> PartySnapshot
    ): PartySnapshot? {
        val next = synchronized(stateLock) {
            val current = _snapshot.value ?: return null
            val candidate = transform(current)
            if (candidate == current) return current
            val bumped = candidate.copy(stateRevision = current.stateRevision + 1L)
            _snapshot.value = bumped
            bumped
        }
        if (broadcast) {
            broadcastSnapshot(next)
        }
        return next
    }

    private fun broadcastSnapshot(snapshot: PartySnapshot, excludeMemberId: String? = null) {
        val payload = PartyProtocol.buildStateUpdate(snapshot)
        scope.launch(Dispatchers.IO) {
            for ((memberId, session) in clients) {
                if (memberId == excludeMemberId) continue
                sendLine(session, payload)
            }
        }
    }

    private fun sendLine(session: ClientSession, line: String) {
        synchronized(session.writer) {
            runCatching {
                session.writer.write(line)
                session.writer.newLine()
                session.writer.flush()
            }
        }
    }
}
