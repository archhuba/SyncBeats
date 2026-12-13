package com.example

import com.example.model.PartyMember
import com.example.model.PlaybackSyncState
import com.example.model.QueueMode
import com.example.network.PartyCodeTranslator
import com.example.network.PartyProtocol
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class PartyProtocolTest {

    @Test
    fun `ntp clock sample computes offset and rtt accurately`() {
        val t1 = 1000L
        val t2 = 1515L
        val t3 = 1525L
        val t4 = 1040L
        val sample = PartyProtocol.computeClockSample(t1, t2, t3, t4)
        assertEquals(30L, sample.rttMs)
        assertEquals(500L, sample.offsetMs)
    }

    @Test
    fun `expected playback position accounts for clock offset and clamps to duration`() {
        val playback = PlaybackSyncState(
            trackId = "t1",
            isPlaying = true,
            anchorHostTimeMs = 10_000L,
            anchorPositionMs = 5_000L,
            revision = 1L
        )
        val expected = PartyProtocol.computeExpectedPositionMs(
            playback = playback,
            localNowMs = 11_000L,
            clockOffsetMs = 500L,
            durationMs = 180_000L
        )
        assertEquals(6_500L, expected)

        val paused = PartyProtocol.computeExpectedPositionMs(
            playback = playback.copy(isPlaying = false),
            localNowMs = 20_000L,
            clockOffsetMs = 500L,
            durationMs = 180_000L
        )
        assertEquals(5_000L, paused)
    }

    @Test
    fun `turn rotation advances clockwise across crew members`() {
        val crew = listOf(
            PartyMember("m1", "Maya", 0xFFFF8A3DL, isHost = true),
            PartyMember("m2", "Liam", 0xFF3BE8B0L, isHost = false),
            PartyMember("m3", "Zoe", 0xFF56B4FFL, isHost = false)
        )
        assertEquals("m2", PartyProtocol.nextTurnMemberId(crew, "m1"))
        assertEquals("m3", PartyProtocol.nextTurnMemberId(crew, "m2"))
        assertEquals("m1", PartyProtocol.nextTurnMemberId(crew, "m3"))

        assertTrue(PartyProtocol.canMemberAddTrack("m2", QueueMode.TURN_BY_TURN, "m2", crew))
        assertFalse(PartyProtocol.canMemberAddTrack("m3", QueueMode.TURN_BY_TURN, "m2", crew))
        assertTrue(PartyProtocol.canMemberAddTrack("m3", QueueMode.OPEN_QUEUE, "m2", crew))
    }

    @Test
    fun `majority vote to skip threshold works for any group size`() {
        assertEquals(1, PartyProtocol.requiredSkipVotes(1))
        assertEquals(2, PartyProtocol.requiredSkipVotes(2))
        assertEquals(2, PartyProtocol.requiredSkipVotes(3))
        assertEquals(3, PartyProtocol.requiredSkipVotes(4))
        assertEquals(3, PartyProtocol.requiredSkipVotes(5))

        assertFalse(PartyProtocol.shouldSkipTrack(skipVotesCount = 1, memberCount = 3))
        assertTrue(PartyProtocol.shouldSkipTrack(skipVotesCount = 2, memberCount = 3))
    }

    @Test
    fun `party code translator encodes common offline IPs into short 4 to 9 char codes and round-trips`() {
        val samples = listOf(
            "192.168.49.1" to PartyProtocol.DEFAULT_CONTROL_PORT, // Wi-Fi Direct -> 4 chars
            "192.168.43.1" to PartyProtocol.DEFAULT_CONTROL_PORT, // Mobile Hotspot -> 4 chars
            "192.168.1.42" to PartyProtocol.DEFAULT_CONTROL_PORT, // Local Wi-Fi -> 6 chars
            "10.0.2.15" to PartyProtocol.DEFAULT_CONTROL_PORT, // 10.x LAN -> 7 chars
            "172.16.8.12" to PartyProtocol.DEFAULT_CONTROL_PORT, // Arbitrary private IP -> 9 chars
            "192.168.49.1" to 48000 // Custom port -> 9 chars
        )

        for ((ip, port) in samples) {
            val code = PartyCodeTranslator.encode(ip, port)
            val stripped = code.replace("-", "")
            assertTrue("Expected short code for $ip:$port, got $code", stripped.length in 4..10)

            val decoded = PartyCodeTranslator.decode(code)
            assertNotNull("Failed to decode $code", decoded)
            assertEquals(ip, decoded!!.ip)
            assertEquals(port, decoded.port)

            // Also verify lowercase without dashes decodes identically
            val decodedLower = PartyCodeTranslator.decode(stripped.lowercase())
            assertEquals(decoded, decodedLower)
        }
    }

    @Test
    fun `party code translator catches single character typos and accepts raw IPs`() {
        val validCode = PartyCodeTranslator.encode("192.168.49.1").replace("-", "")
        val corrupted = validCode.dropLast(1) + if (validCode.last() == 'A') 'B' else 'A'
        assertNull("Checksum should reject typo $corrupted", PartyCodeTranslator.decode(corrupted))

        val rawIpDecoded = PartyCodeTranslator.decode("192.168.43.1")
        assertEquals("192.168.43.1", rawIpDecoded?.ip)
        assertEquals(PartyProtocol.DEFAULT_CONTROL_PORT, rawIpDecoded?.port)
    }
}
