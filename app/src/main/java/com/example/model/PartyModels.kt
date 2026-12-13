package com.example.model

import org.json.JSONArray
import org.json.JSONObject

enum class QueueMode {
    TURN_BY_TURN,
    OPEN_QUEUE
}

enum class PartyRole {
    NONE,
    HOST,
    GUEST
}

enum class SyncLockStatus {
    IDLE,
    HOST_MASTER,
    LOCKED,
    ADJUSTING,
    BUFFERING
}

enum class TransferDirection {
    DOWNLOAD,
    UPLOAD
}

data class PartyMember(
    val id: String,
    val name: String,
    val avatarColor: Long,
    val isHost: Boolean,
    val rttMs: Long = 0L,
    val joinedAtMs: Long = 0L
) {
    fun toJson(): JSONObject = JSONObject().apply {
        put("id", id)
        put("name", name)
        put("avatarColor", avatarColor)
        put("isHost", isHost)
        put("rttMs", rttMs)
        put("joinedAtMs", joinedAtMs)
    }

    companion object {
        fun fromJson(obj: JSONObject): PartyMember = PartyMember(
            id = obj.optString("id"),
            name = obj.optString("name", "Hiker"),
            avatarColor = obj.optLong("avatarColor", 0xFFFF8A3DL),
            isHost = obj.optBoolean("isHost", false),
            rttMs = obj.optLong("rttMs", 0L),
            joinedAtMs = obj.optLong("joinedAtMs", 0L)
        )
    }
}

data class PartyTrack(
    val id: String,
    val title: String,
    val artist: String,
    val durationMs: Long,
    val fileSizeBytes: Long,
    val mimeType: String,
    val fileName: String,
    val addedById: String,
    val addedByName: String,
    val likedByIds: Set<String> = emptySet(),
    val addedAtMs: Long = 0L
) {
    fun toJson(): JSONObject = JSONObject().apply {
        put("id", id)
        put("title", title)
        put("artist", artist)
        put("durationMs", durationMs)
        put("fileSizeBytes", fileSizeBytes)
        put("mimeType", mimeType)
        put("fileName", fileName)
        put("addedById", addedById)
        put("addedByName", addedByName)
        put("likedByIds", JSONArray(likedByIds.toList()))
        put("addedAtMs", addedAtMs)
    }

    companion object {
        fun fromJson(obj: JSONObject): PartyTrack {
            val likesArray = obj.optJSONArray("likedByIds")
            val likes = buildSet {
                if (likesArray != null) {
                    for (i in 0 until likesArray.length()) {
                        add(likesArray.optString(i))
                    }
                }
            }
            return PartyTrack(
                id = obj.optString("id"),
                title = obj.optString("title", "Untitled Track"),
                artist = obj.optString("artist", "Unknown Artist"),
                durationMs = obj.optLong("durationMs", 0L),
                fileSizeBytes = obj.optLong("fileSizeBytes", 0L),
                mimeType = obj.optString("mimeType", "audio/mpeg"),
                fileName = obj.optString("fileName", "track.mp3"),
                addedById = obj.optString("addedById"),
                addedByName = obj.optString("addedByName", "Hiker"),
                likedByIds = likes,
                addedAtMs = obj.optLong("addedAtMs", 0L)
            )
        }
    }
}

data class PlaybackSyncState(
    val trackId: String? = null,
    val isPlaying: Boolean = false,
    val anchorHostTimeMs: Long = 0L,
    val anchorPositionMs: Long = 0L,
    val revision: Long = 0L
) {
    fun toJson(): JSONObject = JSONObject().apply {
        put("trackId", trackId ?: JSONObject.NULL)
        put("isPlaying", isPlaying)
        put("anchorHostTimeMs", anchorHostTimeMs)
        put("anchorPositionMs", anchorPositionMs)
        put("revision", revision)
    }

    companion object {
        fun fromJson(obj: JSONObject): PlaybackSyncState = PlaybackSyncState(
            trackId = if (obj.isNull("trackId")) null else obj.optString("trackId"),
            isPlaying = obj.optBoolean("isPlaying", false),
            anchorHostTimeMs = obj.optLong("anchorHostTimeMs", 0L),
            anchorPositionMs = obj.optLong("anchorPositionMs", 0L),
            revision = obj.optLong("revision", 0L)
        )
    }
}

data class PartySnapshot(
    val partyId: String,
    val partyName: String,
    val hostId: String,
    val hostIp: String,
    val controlPort: Int,
    val mediaPort: Int,
    val members: List<PartyMember> = emptyList(),
    val queue: List<PartyTrack> = emptyList(),
    val currentTrackIndex: Int = -1,
    val playback: PlaybackSyncState = PlaybackSyncState(),
    val queueMode: QueueMode = QueueMode.TURN_BY_TURN,
    val currentTurnMemberId: String? = null,
    val skipVotes: Set<String> = emptySet(),
    val stateRevision: Long = 0L
) {
    val currentTrack: PartyTrack?
        get() = queue.getOrNull(currentTrackIndex)

    val skipThreshold: Int
        get() = (members.size / 2) + 1

    fun toJson(): JSONObject = JSONObject().apply {
        put("partyId", partyId)
        put("partyName", partyName)
        put("hostId", hostId)
        put("hostIp", hostIp)
        put("controlPort", controlPort)
        put("mediaPort", mediaPort)
        put("members", JSONArray().apply { members.forEach { put(it.toJson()) } })
        put("queue", JSONArray().apply { queue.forEach { put(it.toJson()) } })
        put("currentTrackIndex", currentTrackIndex)
        put("playback", playback.toJson())
        put("queueMode", queueMode.name)
        put("currentTurnMemberId", currentTurnMemberId ?: JSONObject.NULL)
        put("skipVotes", JSONArray(skipVotes.toList()))
        put("stateRevision", stateRevision)
    }

    companion object {
        fun fromJson(obj: JSONObject): PartySnapshot {
            val membersArr = obj.optJSONArray("members")
            val members = buildList {
                if (membersArr != null) {
                    for (i in 0 until membersArr.length()) {
                        add(PartyMember.fromJson(membersArr.getJSONObject(i)))
                    }
                }
            }
            val queueArr = obj.optJSONArray("queue")
            val queue = buildList {
                if (queueArr != null) {
                    for (i in 0 until queueArr.length()) {
                        add(PartyTrack.fromJson(queueArr.getJSONObject(i)))
                    }
                }
            }
            val votesArr = obj.optJSONArray("skipVotes")
            val votes = buildSet {
                if (votesArr != null) {
                    for (i in 0 until votesArr.length()) {
                        add(votesArr.optString(i))
                    }
                }
            }
            val modeName = obj.optString("queueMode", QueueMode.TURN_BY_TURN.name)
            val mode = runCatching { QueueMode.valueOf(modeName) }.getOrDefault(QueueMode.TURN_BY_TURN)
            return PartySnapshot(
                partyId = obj.optString("partyId"),
                partyName = obj.optString("partyName", "Trail Party"),
                hostId = obj.optString("hostId"),
                hostIp = obj.optString("hostIp"),
                controlPort = obj.optInt("controlPort", 45679),
                mediaPort = obj.optInt("mediaPort", 45680),
                members = members,
                queue = queue,
                currentTrackIndex = obj.optInt("currentTrackIndex", -1),
                playback = obj.optJSONObject("playback")?.let { PlaybackSyncState.fromJson(it) }
                    ?: PlaybackSyncState(),
                queueMode = mode,
                currentTurnMemberId = if (obj.isNull("currentTurnMemberId")) null else obj.optString("currentTurnMemberId"),
                skipVotes = votes,
                stateRevision = obj.optLong("stateRevision", 0L)
            )
        }
    }
}

data class DiscoveredParty(
    val partyId: String,
    val partyName: String,
    val hostName: String,
    val hostIp: String,
    val controlPort: Int,
    val mediaPort: Int,
    val memberCount: Int,
    val lastSeenMs: Long
)

data class TransferProgress(
    val trackId: String,
    val title: String,
    val bytesTransferred: Long,
    val totalBytes: Long,
    val speedBytesPerSec: Long,
    val direction: TransferDirection,
    val isComplete: Boolean = false,
    val error: String? = null
) {
    val fraction: Float
        get() = if (totalBytes > 0) (bytesTransferred.toFloat() / totalBytes).coerceIn(0f, 1f) else 0f
}

data class SavedTrack(
    val id: String,
    val title: String,
    val artist: String,
    val durationMs: Long,
    val fileSizeBytes: Long,
    val mimeType: String,
    val localPath: String,
    val fromPartyName: String,
    val sharedByName: String,
    val savedAtMs: Long,
    val exportedToMusic: Boolean = false
) {
    fun toJson(): JSONObject = JSONObject().apply {
        put("id", id)
        put("title", title)
        put("artist", artist)
        put("durationMs", durationMs)
        put("fileSizeBytes", fileSizeBytes)
        put("mimeType", mimeType)
        put("localPath", localPath)
        put("fromPartyName", fromPartyName)
        put("sharedByName", sharedByName)
        put("savedAtMs", savedAtMs)
        put("exportedToMusic", exportedToMusic)
    }

    companion object {
        fun fromJson(obj: JSONObject): SavedTrack = SavedTrack(
            id = obj.optString("id"),
            title = obj.optString("title", "Saved Track"),
            artist = obj.optString("artist", "Unknown Artist"),
            durationMs = obj.optLong("durationMs", 0L),
            fileSizeBytes = obj.optLong("fileSizeBytes", 0L),
            mimeType = obj.optString("mimeType", "audio/mpeg"),
            localPath = obj.optString("localPath"),
            fromPartyName = obj.optString("fromPartyName", "TrailSync Party"),
            sharedByName = obj.optString("sharedByName", "Crew"),
            savedAtMs = obj.optLong("savedAtMs", 0L),
            exportedToMusic = obj.optBoolean("exportedToMusic", false)
        )
    }
}

data class SyncTelemetry(
    val clockOffsetMs: Long = 0L,
    val rttMs: Long = 0L,
    val driftMs: Long = 0L,
    val status: SyncLockStatus = SyncLockStatus.IDLE
)
