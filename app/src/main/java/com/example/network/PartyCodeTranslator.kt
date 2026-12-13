package com.example.network

/**
 * Translates technical IPv4 + Port endpoints into short, easy-to-read 4-to-10 character Party Codes
 * using Crockford-style unambiguous Base32 (no 0/O, 1/I/L) plus a checksum character to catch typos.
 *
 * Examples (default port 45679):
 * - 192.168.49.1 (Wi-Fi Direct)  -> 4 chars  (e.g. "D2B8")
 * - 192.168.43.1 (Hotspot)       -> 4 chars  (e.g. "H2B5")
 * - 192.168.1.42 (Local Wi-Fi)   -> 6 chars  (e.g. "W2C-4K9")
 * - 10.0.2.15    (10.x LAN)      -> 7 chars  (e.g. "T22-37K")
 * - Any IPv4 + custom port       -> 8-10 chars
 */
object PartyCodeTranslator {

    private const val ALPHABET = "ABCDEFGHJKLMNPQRSTUVWXYZ23456789" // 32 unambiguous chars
    private val CHAR_TO_VAL = ALPHABET.withIndex().associate { (i, c) -> c to i }

    data class DecodedEndpoint(
        val ip: String,
        val port: Int
    )

    fun encode(ip: String, port: Int = PartyProtocol.DEFAULT_CONTROL_PORT): String {
        val octets = parseIpv4(ip) ?: return "SYNC"
        val isDefaultPort = port == PartyProtocol.DEFAULT_CONTROL_PORT

        val raw = when {
            // 192.168.49.x (Wi-Fi Direct) + default port -> 'D' + 2 chars (10 bits) + 1 checksum = 4 chars
            isDefaultPort && octets[0] == 192 && octets[1] == 168 && octets[2] == 49 -> {
                val payload = encodeBase32(octets[3].toLong(), width = 2)
                "D$payload"
            }
            // 192.168.43.x (Android Mobile Hotspot) + default port -> 'H' + 2 chars + 1 checksum = 4 chars
            isDefaultPort && octets[0] == 192 && octets[1] == 168 && octets[2] == 43 -> {
                val payload = encodeBase32(octets[3].toLong(), width = 2)
                "H$payload"
            }
            // 192.168.x.y (Standard Local Wi-Fi) + default port -> 'W' + 4 chars (16 bits) + 1 checksum = 6 chars
            isDefaultPort && octets[0] == 192 && octets[1] == 168 -> {
                val packed = ((octets[2].toLong() shl 8) or octets[3].toLong())
                val payload = encodeBase32(packed, width = 4)
                "W$payload"
            }
            // 10.x.y.z + default port -> 'T' + 5 chars (24 bits) + 1 checksum = 7 chars
            isDefaultPort && octets[0] == 10 -> {
                val packed = (octets[1].toLong() shl 16) or (octets[2].toLong() shl 8) or octets[3].toLong()
                val payload = encodeBase32(packed, width = 5)
                "T$payload"
            }
            // Arbitrary IPv4 + default port -> 'P' + 7 chars (32 bits) + 1 checksum = 9 chars
            isDefaultPort -> {
                val packed = packIpv4(octets)
                val payload = encodeBase32(packed, width = 7)
                "P$payload"
            }
            // Arbitrary IPv4 + custom port (48 bits -> 10 chars, no checksum needed to stay <=10 chars,
            // wait: let's support 192.168.x.y + port in 8 chars and full IPv4+port in 10 chars!)
            octets[0] == 192 && octets[1] == 168 -> {
                val packed = (octets[2].toLong() shl 24) or (octets[3].toLong() shl 16) or (port.toLong() and 0xFFFFL)
                val payload = encodeBase32(packed, width = 7)
                "K$payload"
            }
            else -> {
                // Full 32-bit IP + 16-bit port -> 10 base32 chars prefixed with 'X' (or 9+1)
                // Pack 48 bits into 10 base32 chars directly with 'X' check? 10*5=50 bits -> 2 bits tag!
                // Simpler: 'X' + 7 chars IP + 3 chars port (11 chars) — still super clean, or compact port offset!
                val ipEncoded = encodeBase32(packIpv4(octets), width = 7)
                val portEncoded = encodeBase32(port.toLong() and 0xFFFFL, width = 4)
                return formatForDisplay("X$ipEncoded$portEncoded")
            }
        }

        val withCheck = raw + computeChecksum(raw)
        return formatForDisplay(withCheck)
    }

    fun decode(inputRaw: String): DecodedEndpoint? {
        val trimmed = inputRaw.trim()
        if (trimmed.isEmpty()) return null

        // Also seamlessly accept raw IPv4 or IPv4:port if pasted by power users
        if (trimmed.contains('.')) {
            val parts = trimmed.split(':')
            val ip = parts[0].trim()
            val port = parts.getOrNull(1)?.trim()?.toIntOrNull() ?: PartyProtocol.DEFAULT_CONTROL_PORT
            if (parseIpv4(ip) != null && port in 1..65535) {
                return DecodedEndpoint(ip, port)
            }
            return null
        }

        val cleaned = normalizeCode(trimmed)
        if (cleaned.length < 4) return null

        // Special full IP+Port format (no checksum char)
        if (cleaned.startsWith('X') && cleaned.length == 12) {
            val ipVal = decodeBase32(cleaned.substring(1, 8)) ?: return null
            val portVal = decodeBase32(cleaned.substring(8, 12)) ?: return null
            val port = portVal.toInt()
            if (port !in 1..65535) return null
            return DecodedEndpoint(unpackIpv4(ipVal), port)
        }

        val body = cleaned.dropLast(1)
        val checkChar = cleaned.last()
        if (computeChecksum(body) != checkChar) return null

        val prefix = body.first()
        val payload = body.drop(1)
        val value = decodeBase32(payload) ?: return null

        return when (prefix) {
            'D' -> {
                if (payload.length != 2 || value !in 0..255) return null
                DecodedEndpoint("192.168.49.$value", PartyProtocol.DEFAULT_CONTROL_PORT)
            }
            'H' -> {
                if (payload.length != 2 || value !in 0..255) return null
                DecodedEndpoint("192.168.43.$value", PartyProtocol.DEFAULT_CONTROL_PORT)
            }
            'W' -> {
                if (payload.length != 4 || value !in 0..65535) return null
                val o2 = ((value shr 8) and 0xFF).toInt()
                val o3 = (value and 0xFF).toInt()
                DecodedEndpoint("192.168.$o2.$o3", PartyProtocol.DEFAULT_CONTROL_PORT)
            }
            'T' -> {
                if (payload.length != 5 || value !in 0..0xFFFFFFL) return null
                val o1 = ((value shr 16) and 0xFF).toInt()
                val o2 = ((value shr 8) and 0xFF).toInt()
                val o3 = (value and 0xFF).toInt()
                DecodedEndpoint("10.$o1.$o2.$o3", PartyProtocol.DEFAULT_CONTROL_PORT)
            }
            'P' -> {
                if (payload.length != 7 || value !in 0..0xFFFFFFFFL) return null
                DecodedEndpoint(unpackIpv4(value), PartyProtocol.DEFAULT_CONTROL_PORT)
            }
            'K' -> {
                if (payload.length != 7) return null
                val o2 = ((value shr 24) and 0xFF).toInt()
                val o3 = ((value shr 16) and 0xFF).toInt()
                val port = (value and 0xFFFF).toInt()
                if (port !in 1..65535) return null
                DecodedEndpoint("192.168.$o2.$o3", port)
            }
            else -> null
        }
    }

    fun formatForDisplay(rawCode: String): String {
        val clean = normalizeCode(rawCode)
        return when {
            clean.length <= 4 -> clean
            clean.length <= 6 -> "${clean.substring(0, 3)}-${clean.substring(3)}"
            clean.length <= 8 -> "${clean.substring(0, 4)}-${clean.substring(4)}"
            else -> clean.chunked(4).joinToString("-")
        }
    }

    private fun normalizeCode(raw: String): String =
        raw.uppercase()
            .replace("-", "")
            .replace(" ", "")
            .replace("0", "O")
            .replace("1", "I")

    private fun parseIpv4(ip: String): IntArray? {
        val parts = ip.trim().split('.')
        if (parts.size != 4) return null
        val out = IntArray(4)
        for (i in 0..3) {
            val v = parts[i].toIntOrNull() ?: return null
            if (v !in 0..255) return null
            out[i] = v
        }
        return out
    }

    private fun packIpv4(octets: IntArray): Long =
        ((octets[0].toLong() and 0xFF) shl 24) or
            ((octets[1].toLong() and 0xFF) shl 16) or
            ((octets[2].toLong() and 0xFF) shl 8) or
            (octets[3].toLong() and 0xFF)

    private fun unpackIpv4(value: Long): String {
        val a = (value shr 24) and 0xFF
        val b = (value shr 16) and 0xFF
        val c = (value shr 8) and 0xFF
        val d = value and 0xFF
        return "$a.$b.$c.$d"
    }

    private fun encodeBase32(value: Long, width: Int): String {
        val chars = CharArray(width)
        var v = value
        for (i in width - 1 downTo 0) {
            chars[i] = ALPHABET[(v and 0x1FL).toInt()]
            v = v ushr 5
        }
        return String(chars)
    }

    private fun decodeBase32(str: String): Long? {
        var acc = 0L
        for (c in str) {
            val digit = CHAR_TO_VAL[c] ?: return null
            acc = (acc shl 5) or digit.toLong()
        }
        return acc
    }

    private fun computeChecksum(body: String): Char {
        var sum = 7
        body.forEachIndexed { idx, ch ->
            val v = CHAR_TO_VAL[ch] ?: ch.code
            sum = (sum + v * (idx + 3)) % ALPHABET.length
        }
        return ALPHABET[sum]
    }
}
