package com.example.network

import android.util.Log
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import java.io.BufferedInputStream
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.FileOutputStream
import java.io.InputStream
import java.io.OutputStream
import java.io.RandomAccessFile
import java.net.ServerSocket
import java.net.Socket
import java.util.concurrent.ConcurrentHashMap

/**
 * Lightweight, zero-dependency local HTTP/1.1 audio server running on the Host phone.
 * Supports:
 * - GET /tracks/{trackId} with full HTTP Range (206 Partial Content) for instant streaming & downloads
 * - POST /upload/{trackId} for SHAREit-style P2P guest audio uploads over Wi-Fi / Hotspot
 */
class LocalMediaHttpServer(
    private val cacheDir: File,
    private val scope: CoroutineScope
) {
    private val tag = "LocalMediaHttpServer"
    private val trackFiles = ConcurrentHashMap<String, File>()
    private val trackMimes = ConcurrentHashMap<String, String>()

    private var serverSocket: ServerSocket? = null
    private var acceptJob: Job? = null

    var port: Int = PartyProtocol.DEFAULT_MEDIA_PORT
        private set

    fun registerTrackFile(trackId: String, file: File, mimeType: String) {
        trackFiles[trackId] = file
        trackMimes[trackId] = mimeType.ifBlank { "audio/mpeg" }
    }

    fun getTrackFile(trackId: String): File? = trackFiles[trackId]?.takeIf { it.exists() }

    fun start(preferredPort: Int = PartyProtocol.DEFAULT_MEDIA_PORT): Int {
        stop()
        cacheDir.mkdirs()
        val socket = runCatching { ServerSocket(preferredPort) }
            .getOrElse { ServerSocket(0) }
        serverSocket = socket
        port = socket.localPort

        acceptJob = scope.launch(Dispatchers.IO) {
            while (isActive && !socket.isClosed) {
                try {
                    val client = socket.accept()
                    launch(Dispatchers.IO) { handleClient(client) }
                } catch (e: Exception) {
                    if (isActive && !socket.isClosed) {
                        Log.w(tag, "Accept error: ${e.message}")
                    }
                }
            }
        }
        return port
    }

    fun stop() {
        acceptJob?.cancel()
        acceptJob = null
        runCatching { serverSocket?.close() }
        serverSocket = null
    }

    private fun handleClient(socket: Socket) {
        socket.use { client ->
            client.soTimeout = 30_000
            val input = BufferedInputStream(client.getInputStream())
            val output = client.getOutputStream()

            val requestLine = readLineCrlf(input) ?: return
            val parts = requestLine.split(" ")
            if (parts.size < 2) return
            val method = parts[0].uppercase()
            val rawPath = parts[1].substringBefore("?")

            val headers = mutableMapOf<String, String>()
            while (true) {
                val line = readLineCrlf(input) ?: break
                if (line.isEmpty()) break
                val colonIdx = line.indexOf(':')
                if (colonIdx > 0) {
                    val key = line.substring(0, colonIdx).trim().lowercase()
                    val value = line.substring(colonIdx + 1).trim()
                    headers[key] = value
                }
            }

            when {
                method == "GET" && rawPath.startsWith("/tracks/") -> {
                    val trackId = sanitizeId(rawPath.removePrefix("/tracks/"))
                    handleDownload(trackId, headers["range"], output)
                }
                method == "POST" && rawPath.startsWith("/upload/") -> {
                    val trackId = sanitizeId(rawPath.removePrefix("/upload/"))
                    val contentLength = headers["content-length"]?.toLongOrNull() ?: -1L
                    val mimeType = headers["content-type"] ?: "audio/mpeg"
                    handleUpload(trackId, contentLength, mimeType, input, output)
                }
                else -> {
                    writeSimpleResponse(output, 404, "Not Found", "Unknown endpoint")
                }
            }
        }
    }

    private fun handleDownload(trackId: String, rangeHeader: String?, output: OutputStream) {
        val file = trackFiles[trackId]
        if (file == null || !file.exists()) {
            writeSimpleResponse(output, 404, "Not Found", "Track not found")
            return
        }
        val mime = trackMimes[trackId] ?: "audio/mpeg"
        val fileLength = file.length()

        var start = 0L
        var end = (fileLength - 1L).coerceAtLeast(0L)
        var isPartial = false

        if (rangeHeader != null && rangeHeader.startsWith("bytes=")) {
            val spec = rangeHeader.removePrefix("bytes=").substringBefore(",")
            val rangeParts = spec.split("-")
            val parsedStart = rangeParts.getOrNull(0)?.toLongOrNull()
            val parsedEnd = rangeParts.getOrNull(1)?.toLongOrNull()
            if (parsedStart != null) {
                start = parsedStart.coerceIn(0L, fileLength - 1L)
                end = (parsedEnd ?: (fileLength - 1L)).coerceIn(start, fileLength - 1L)
                isPartial = true
            }
        }

        val contentLength = (end - start + 1L).coerceAtLeast(0L)
        val headerBuilder = StringBuilder().apply {
            if (isPartial) {
                append("HTTP/1.1 206 Partial Content\r\n")
                append("Content-Range: bytes $start-$end/$fileLength\r\n")
            } else {
                append("HTTP/1.1 200 OK\r\n")
            }
            append("Content-Type: $mime\r\n")
            append("Accept-Ranges: bytes\r\n")
            append("Content-Length: $contentLength\r\n")
            append("Connection: close\r\n\r\n")
        }
        output.write(headerBuilder.toString().toByteArray(Charsets.US_ASCII))

        RandomAccessFile(file, "r").use { raf ->
            raf.seek(start)
            val buffer = ByteArray(64 * 1024)
            var remaining = contentLength
            while (remaining > 0) {
                val toRead = minOf(buffer.size.toLong(), remaining).toInt()
                val read = raf.read(buffer, 0, toRead)
                if (read <= 0) break
                output.write(buffer, 0, read)
                remaining -= read
            }
        }
        output.flush()
    }

    private fun handleUpload(
        trackId: String,
        contentLength: Long,
        mimeType: String,
        input: InputStream,
        output: OutputStream
    ) {
        if (trackId.isBlank() || contentLength <= 0L || contentLength > 150L * 1024L * 1024L) {
            writeSimpleResponse(output, 400, "Bad Request", "Invalid upload parameters")
            return
        }
        cacheDir.mkdirs()
        val destFile = File(cacheDir, "$trackId.audio")
        try {
            FileOutputStream(destFile).use { fos ->
                val buffer = ByteArray(64 * 1024)
                var remaining = contentLength
                while (remaining > 0) {
                    val toRead = minOf(buffer.size.toLong(), remaining).toInt()
                    val read = input.read(buffer, 0, toRead)
                    if (read <= 0) break
                    fos.write(buffer, 0, read)
                    remaining -= read
                }
            }
            registerTrackFile(trackId, destFile, mimeType)
            writeSimpleResponse(output, 200, "OK", "Uploaded")
        } catch (e: Exception) {
            destFile.delete()
            writeSimpleResponse(output, 500, "Internal Server Error", e.message ?: "Upload failed")
        }
    }

    private fun writeSimpleResponse(output: OutputStream, code: Int, reason: String, body: String) {
        val bodyBytes = body.toByteArray(Charsets.UTF_8)
        val headers = "HTTP/1.1 $code $reason\r\n" +
            "Content-Type: text/plain; charset=utf-8\r\n" +
            "Content-Length: ${bodyBytes.size}\r\n" +
            "Connection: close\r\n\r\n"
        output.write(headers.toByteArray(Charsets.US_ASCII))
        output.write(bodyBytes)
        output.flush()
    }

    private fun readLineCrlf(input: InputStream): String? {
        val out = ByteArrayOutputStream()
        var b = input.read()
        if (b == -1) return null
        while (b != -1) {
            if (b == '\n'.code) break
            if (b != '\r'.code) out.write(b)
            b = input.read()
        }
        return out.toString("UTF-8")
    }

    private fun sanitizeId(raw: String): String =
        raw.replace(Regex("[^a-zA-Z0-9_-]"), "")
}
