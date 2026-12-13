package com.example.network

import android.graphics.Bitmap
import android.graphics.Color
import com.google.zxing.BarcodeFormat
import com.google.zxing.EncodeHintType
import com.google.zxing.qrcode.QRCodeWriter
import org.json.JSONObject

data class PartyQrPayload(
    val partyName: String,
    val hostIp: String,
    val controlPort: Int,
    val partyCode: String,
    val p2pSsid: String? = null,
    val p2pPassphrase: String? = null
)

object QrCodeHelper {

    private const val MAGIC = "TSYNC1"

    fun encodePayload(payload: PartyQrPayload): String = JSONObject().apply {
        put("m", MAGIC)
        put("n", payload.partyName)
        put("i", payload.hostIp)
        put("p", payload.controlPort)
        put("c", payload.partyCode)
        if (!payload.p2pSsid.isNullOrBlank()) put("s", payload.p2pSsid)
        if (!payload.p2pPassphrase.isNullOrBlank()) put("k", payload.p2pPassphrase)
    }.toString()

    fun decodePayload(rawText: String): PartyQrPayload? {
        val text = rawText.trim()
        if (text.isEmpty()) return null

        // 1. Structured TrailSync QR JSON payload
        if (text.startsWith("{")) {
            val parsed = runCatching {
                val obj = JSONObject(text)
                if (obj.optString("m") != MAGIC) return null
                val ip = obj.optString("i")
                val port = obj.optInt("p", PartyProtocol.DEFAULT_CONTROL_PORT)
                if (ip.isBlank()) return null
                PartyQrPayload(
                    partyName = obj.optString("n", "TrailSync Party"),
                    hostIp = ip,
                    controlPort = port,
                    partyCode = obj.optString("c").ifBlank { PartyCodeTranslator.encode(ip, port) },
                    p2pSsid = obj.optString("s").takeIf { it.isNotBlank() },
                    p2pPassphrase = obj.optString("k").takeIf { it.isNotBlank() }
                )
            }.getOrNull()
            if (parsed != null) return parsed
        }

        // 2. Fallback: QR containing a plain short Party Code or raw IP
        val endpoint = PartyCodeTranslator.decode(text) ?: return null
        return PartyQrPayload(
            partyName = "TrailSync Party",
            hostIp = endpoint.ip,
            controlPort = endpoint.port,
            partyCode = PartyCodeTranslator.encode(endpoint.ip, endpoint.port)
        )
    }

    fun generateQrBitmap(content: String, sizePx: Int = 640): Bitmap? {
        return runCatching {
            val hints = mapOf(
                EncodeHintType.MARGIN to 2,
                EncodeHintType.CHARACTER_SET to "UTF-8"
            )
            val bitMatrix = QRCodeWriter().encode(
                content,
                BarcodeFormat.QR_CODE,
                sizePx,
                sizePx,
                hints
            )
            val width = bitMatrix.width
            val height = bitMatrix.height
            val pixels = IntArray(width * height)
            val darkColor = Color.parseColor("#0E1418")
            val lightColor = Color.WHITE
            for (y in 0 until height) {
                val offset = y * width
                for (x in 0 until width) {
                    pixels[offset + x] = if (bitMatrix[x, y]) darkColor else lightColor
                }
            }
            Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888).apply {
                setPixels(pixels, 0, width, 0, 0, width, height)
            }
        }.getOrNull()
    }
}
