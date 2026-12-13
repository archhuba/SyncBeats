package com.example.network

import com.example.model.PartyMember
import com.example.model.PartySnapshot
import com.example.model.PartyTrack
import com.example.model.PlaybackSyncState
import com.example.model.QueueMode
import org.json.JSONObject

object PartyProtocol {
    const val UDP_DISCOVERY_PORT = 45678
    const val DEFAULT_CONTROL_PORT = 45679
    const val DEFAULT_MEDIA_PORT = 45680
    const val NSD_SERVICE_TYPE = "_trailsync._tcp."

    const val TYPE_HELLO = "HELLO"
    const val TYPE_WELCOME = "WELCOME"
    const val TYPE_STATE_UPDATE = "STATE_UPDATE"
    const val TYPE_PING = "PING"
    const val TYPE_PONG = "PONG"
    const val TYPE_ADD_TRACK = "ADD_TRACK"
    const val TYPE_VOTE_SKIP = "VOTE_SKIP"
    const val TYPE_TOGGLE_LIKE = "TOGGLE_LIKE"
    const val TYPE_PASS_TURN = "PASS_TURN"
    const val TYPE_LEAVE = "LEAVE"
    const val TYPE_ERROR = "ERROR"

    data class ClockSample(
        val offsetMs: Long,
        val rttMs: Long
    )

    /**
     * NTP-style 4-timestamp clock offset estimation:
     * t1 = client send time, t2 = host receive time, t3 = host send time, t4 = client receive time.
     * Estimated hostTime = localTime + offsetMs.
     */
    fun computeClockSample(t1: Long, t2: Long, t3: Long, t4: Long): ClockSample {
        val rtt = ((t4 - t1) - (t3 - t2)).coerceAtLeast(0L)
        val offset = ((t2 - t1) + (t3 - t4)) / 2L
        return ClockSample(offsetMs = offset, rttMs = rtt)
    }

    /**
     * Computes where playback should be right now on a device given Host anchor & clock offset.
     */
    fun computeExpectedPositionMs(
        playback: PlaybackSyncState,
        localNowMs: Long,
        clockOffsetMs: Long,
        durationMs: Long
    ): Long {
        if (!playback.isPlaying) {
            return playback.anchorPositionMs.coerceAtLeast(0L)
        }
        val estimatedHostNow = localNowMs + clockOffsetMs
        val elapsed = (estimatedHostNow - playback.anchorHostTimeMs).coerceAtLeast(0L)
        val raw = playback.anchorPositionMs + elapsed
        return if (durationMs > 0L) raw.coerceIn(0L, durationMs) else raw.coerceAtLeast(0L)
    }

    /**
     * Returns the next DJ member ID in clockwise turn order.
     */
    fun nextTurnMemberId(members: List<PartyMember>, currentTurnMemberId: String?): String? {
        if (members.isEmpty()) return null
        val currentIdx = members.indexOfFirst { it.id == currentTurnMemberId }
        if (currentIdx == -1) return members.first().id
        return members[(currentIdx + 1) % members.size].id
    }

    /**
     * Checks if a member is currently permitted to add a track to the queue.
     */
    fun canMemberAddTrack(
        memberId: String,
        queueMode: QueueMode,
        currentTurnMemberId: String?,
        members: List<PartyMember>
    ): Boolean {
        if (queueMode == QueueMode.OPEN_QUEUE) return true
        if (members.size <= 1) return true
        return currentTurnMemberId == null || currentTurnMemberId == memberId
    }

    /**
     * Majority vote-to-skip rule: strictly more than half of connected crew members.
     */
    fun requiredSkipVotes(memberCount: Int): Int = (memberCount.coerceAtLeast(1) / 2) + 1

    fun shouldSkipTrack(skipVotesCount: Int, memberCount: Int): Boolean {
        return skipVotesCount >= requiredSkipVotes(memberCount)
    }

    fun buildHello(member: PartyMember): String = JSONObject().apply {
        put("type", TYPE_HELLO)
        put("member", member.toJson())
    }.toString()

    fun buildWelcome(snapshot: PartySnapshot): String = JSONObject().apply {
        put("type", TYPE_WELCOME)
        put("snapshot", snapshot.toJson())
    }.toString()

    fun buildStateUpdate(snapshot: PartySnapshot): String = JSONObject().apply {
        put("type", TYPE_STATE_UPDATE)
        put("snapshot", snapshot.toJson())
    }.toString()

    fun buildPing(t1: Long, memberId: String, lastRttMs: Long): String = JSONObject().apply {
        put("type", TYPE_PING)
        put("t1", t1)
        put("memberId", memberId)
        put("lastRttMs", lastRttMs)
    }.toString()

    fun buildPong(t1: Long, t2: Long, t3: Long): String = JSONObject().apply {
        put("type", TYPE_PONG)
        put("t1", t1)
        put("t2", t2)
        put("t3", t3)
    }.toString()

    fun buildAddTrack(track: PartyTrack): String = JSONObject().apply {
        put("type", TYPE_ADD_TRACK)
        put("track", track.toJson())
    }.toString()

    fun buildVoteSkip(memberId: String): String = JSONObject().apply {
        put("type", TYPE_VOTE_SKIP)
        put("memberId", memberId)
    }.toString()

    fun buildToggleLike(memberId: String, trackId: String): String = JSONObject().apply {
        put("type", TYPE_TOGGLE_LIKE)
        put("memberId", memberId)
        put("trackId", trackId)
    }.toString()

    fun buildPassTurn(memberId: String): String = JSONObject().apply {
        put("type", TYPE_PASS_TURN)
        put("memberId", memberId)
    }.toString()

    fun buildLeave(memberId: String): String = JSONObject().apply {
        put("type", TYPE_LEAVE)
        put("memberId", memberId)
    }.toString()

    fun buildError(message: String): String = JSONObject().apply {
        put("type", TYPE_ERROR)
        put("message", message)
    }.toString()
}
