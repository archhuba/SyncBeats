package com.example.network

import android.util.Log
import com.example.model.PartyMember
import com.example.model.PartySnapshot
import com.example.model.PartyTrack
import com.example.model.TransferDirection
import com.example.model.TransferProgress
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.io.BufferedInputStream
import java.io.BufferedReader
import java.io.BufferedWriter
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.io.InputStreamReader
import java.io.OutputStreamWriter
import java.net.HttpURLConnection
import java.net.InetSocketAddress
import java.net.Socket
import java.net.URL

class PartyGuestClient(
    private val scope: CoroutineScope
) {
    private val tag = "PartyGuestClient"

    private val _snapshot = MutableStateFlow<PartySnapshot?>(null)
    val snapshot: StateFlow<PartySnapshot?> = _snapshot.asStateFlow()

    private val _isConnected = MutableStateFlow(false)
    val isConnected: StateFlow<Boolean> = _isConnected.asStateFlow()

    private val _clockOffsetMs = MutableStateFlow(0L)
    val clockOffsetMs: StateFlow<Long> = _clockOffsetMs.asStateFlow()

    private val _rttMs = MutableStateFlow(0L)
    val rttMs: StateFlow<Long> = _rttMs.asStateFlow()

    private val _events = MutableSharedFlow<String>(extraBufferCapacity = 16)
    val events: SharedFlow<String> = _events.asSharedFlow()

    private var socket: Socket? = null
    private var writer: BufferedWriter? = null
    private var readJob: Job? = null
    private var pingJob: Job? = null
    private var currentMemberId: String? = null
    private val recentSamples = ArrayDeque<PartyProtocol.ClockSample>()

    suspend fun connect(
        hostIp: String,
        controlPort: Int,
        member: PartyMember
    ): Result<Unit> = withContext(Dispatchers.IO) {
        disconnect()
        currentMemberId = member.id
        recentSamples.clear()
        try {
            val s = Socket()
            s.tcpNoDelay = true
            s.connect(InetSocketAddress(hostIp, controlPort), 5000)
            socket = s
            val w = BufferedWriter(OutputStreamWriter(s.getOutputStream(), Charsets.UTF_8))
            writer = w
            val reader = BufferedReader(InputStreamReader(s.getInputStream(), Charsets.UTF_8))

            sendRaw(PartyProtocol.buildHello(member))
            _isConnected.value = true

            // Burst 3 fast pings immediately for tight initial clock lock
            pingJob = scope.launch(Dispatchers.IO) {
                repeat(3) {
                    if (!isActive || !_isConnected.value) return@launch
                    sendPing()
                    delay(300L)
                }
                while (isActive && _isConnected.value) {
                    delay(2500L)
                    sendPing()
                }
            }

            readJob = scope.launch(Dispatchers.IO) {
                try {
                    while (isActive && !s.isClosed) {
                        val line = reader.readLine() ?: break
                        handleMessage(line)
                    }
                } catch (e: Exception) {
                    if (isActive) Log.d(tag, "Guest read loop closed: ${e.message}")
                } finally {
                    val wasConnected = _isConnected.value
                    _isConnected.value = false
                    if (wasConnected) {
                        _events.tryEmit("Disconnected from party host")
                    }
                }
            }
            Result.success(Unit)
        } catch (e: Exception) {
            disconnect()
            Result.failure(e)
        }
    }

    fun disconnect() {
        val memberId = currentMemberId
        if (_isConnected.value && memberId != null) {
            scope.launch(Dispatchers.IO) {
                runCatching { sendRaw(PartyProtocol.buildLeave(memberId)) }
            }
        }
        _isConnected.value = false
        pingJob?.cancel()
        pingJob = null
        readJob?.cancel()
        readJob = null
        runCatching { socket?.close() }
        socket = null
        writer = null
        _snapshot.value = null
        recentSamples.clear()
    }

    fun sendAddTrack(track: PartyTrack) {
        scope.launch(Dispatchers.IO) { sendRaw(PartyProtocol.buildAddTrack(track)) }
    }

    fun sendVoteSkip(memberId: String) {
        scope.launch(Dispatchers.IO) { sendRaw(PartyProtocol.buildVoteSkip(memberId)) }
    }

    fun sendToggleLike(memberId: String, trackId: String) {
        scope.launch(Dispatchers.IO) { sendRaw(PartyProtocol.buildToggleLike(memberId, trackId)) }
    }

    fun sendPassTurn(memberId: String) {
        scope.launch(Dispatchers.IO) { sendRaw(PartyProtocol.buildPassTurn(memberId)) }
    }

    suspend fun uploadTrackToHost(
        hostIp: String,
        mediaPort: Int,
        track: PartyTrack,
        sourceFile: File,
        onProgress: (TransferProgress) -> Unit
    ): Result<Unit> = withContext(Dispatchers.IO) {
        val total = sourceFile.length().coerceAtLeast(1L)
        var conn: HttpURLConnection? = null
        try {
            val url = URL("http://$hostIp:$mediaPort/upload/${track.id}")
            conn = (url.openConnection() as HttpURLConnection).apply {
                requestMethod = "POST"
                doOutput = true
                connectTimeout = 8000
                readTimeout = 30000
                setFixedLengthStreamingMode(total)
                setRequestProperty("Content-Type", track.mimeType.ifBlank { "audio/mpeg" })
            }
            val startTime = System.currentTimeMillis()
            var sent = 0L
            var lastEmit = 0L
            FileInputStream(sourceFile).use { fis ->
                conn.outputStream.use { out ->
                    val buffer = ByteArray(64 * 1024)
                    while (true) {
                        val read = fis.read(buffer)
                        if (read <= 0) break
                        out.write(buffer, 0, read)
                        sent += read
                        val now = System.currentTimeMillis()
                        if (now - lastEmit >= 120L || sent >= total) {
                            lastEmit = now
                            val elapsedSec = ((now - startTime).coerceAtLeast(1L)) / 1000.0
                            onProgress(
                                TransferProgress(
                                    trackId = track.id,
                                    title = track.title,
                                    bytesTransferred = sent,
                                    totalBytes = total,
                                    speedBytesPerSec = (sent / elapsedSec).toLong(),
                                    direction = TransferDirection.UPLOAD,
                                    isComplete = false
                                )
                            )
                        }
                    }
                    out.flush()
                }
            }
            val code = conn.responseCode
            if (code in 200..299) {
                onProgress(
                    TransferProgress(
                        trackId = track.id,
                        title = track.title,
                        bytesTransferred = total,
                        totalBytes = total,
                        speedBytesPerSec = 0L,
                        direction = TransferDirection.UPLOAD,
                        isComplete = true
                    )
                )
                Result.success(Unit)
            } else {
                Result.failure(IllegalStateException("Host rejected upload (HTTP $code)"))
            }
        } catch (e: Exception) {
            Result.failure(e)
        } finally {
            conn?.disconnect()
        }
    }

    suspend fun downloadTrackFromHost(
        hostIp: String,
        mediaPort: Int,
        track: PartyTrack,
        destFile: File,
        onProgress: (TransferProgress) -> Unit
    ): Result<File> = withContext(Dispatchers.IO) {
        var conn: HttpURLConnection? = null
        val tempFile = File(destFile.parentFile, "${destFile.name}.part")
        try {
            destFile.parentFile?.mkdirs()
            val url = URL("http://$hostIp:$mediaPort/tracks/${track.id}")
            conn = (url.openConnection() as HttpURLConnection).apply {
                requestMethod = "GET"
                connectTimeout = 8000
                readTimeout = 30000
            }
            val code = conn.responseCode
            if (code !in 200..299) {
                return@withContext Result.failure(IllegalStateException("Track unavailable (HTTP $code)"))
            }
            val total = conn.contentLengthLong.takeIf { it > 0L } ?: track.fileSizeBytes.coerceAtLeast(1L)
            val startTime = System.currentTimeMillis()
            var received = 0L
            var lastEmit = 0L

            BufferedInputStream(conn.inputStream).use { input ->
                FileOutputStream(tempFile).use { fos ->
                    val buffer = ByteArray(64 * 1024)
                    while (true) {
                        val read = input.read(buffer)
                        if (read <= 0) break
                        fos.write(buffer, 0, read)
                        received += read
                        val now = System.currentTimeMillis()
                        if (now - lastEmit >= 120L || received >= total) {
                            lastEmit = now
                            val elapsedSec = ((now - startTime).coerceAtLeast(1L)) / 1000.0
                            onProgress(
                                TransferProgress(
                                    trackId = track.id,
                                    title = track.title,
                                    bytesTransferred = received,
                                    totalBytes = total,
                                    speedBytesPerSec = (received / elapsedSec).toLong(),
                                    direction = TransferDirection.DOWNLOAD,
                                    isComplete = false
                                )
                            )
                        }
                    }
                    fos.flush()
                }
            }
            if (destFile.exists()) destFile.delete()
            if (!tempFile.renameTo(destFile)) {
                tempFile.copyTo(destFile, overwrite = true)
                tempFile.delete()
            }
            onProgress(
                TransferProgress(
                    trackId = track.id,
                    title = track.title,
                    bytesTransferred = destFile.length(),
                    totalBytes = destFile.length().coerceAtLeast(1L),
                    speedBytesPerSec = 0L,
                    direction = TransferDirection.DOWNLOAD,
                    isComplete = true
                )
            )
            Result.success(destFile)
        } catch (e: Exception) {
            tempFile.delete()
            Result.failure(e)
        } finally {
            conn?.disconnect()
        }
    }

    private fun handleMessage(line: String) {
        val msg = runCatching { JSONObject(line) }.getOrNull() ?: return
        when (msg.optString("type")) {
            PartyProtocol.TYPE_WELCOME, PartyProtocol.TYPE_STATE_UPDATE -> {
                val snapObj = msg.optJSONObject("snapshot") ?: return
                _snapshot.value = PartySnapshot.fromJson(snapObj)
            }
            PartyProtocol.TYPE_PONG -> {
                val t4 = System.currentTimeMillis()
                val t1 = msg.optLong("t1", 0L)
                val t2 = msg.optLong("t2", 0L)
                val t3 = msg.optLong("t3", 0L)
                if (t1 > 0L && t2 > 0L && t3 > 0L) {
                    val sample = PartyProtocol.computeClockSample(t1, t2, t3, t4)
                    recordClockSample(sample)
                }
            }
            PartyProtocol.TYPE_ERROR -> {
                val err = msg.optString("message")
                if (err.isNotEmpty()) _events.tryEmit(err)
            }
        }
    }

    private fun recordClockSample(sample: PartyProtocol.ClockSample) {
        recentSamples.addLast(sample)
        while (recentSamples.size > 7) {
            recentSamples.removeFirst()
        }
        // Pick the minimum-RTT samples (least queuing jitter) for tightest audio sync
        val bestSamples = recentSamples.sortedBy { it.rttMs }.take(3)
        val smoothedOffset = bestSamples.map { it.offsetMs }.average().toLong()
        val bestRtt = bestSamples.first().rttMs
        _clockOffsetMs.value = smoothedOffset
        _rttMs.value = bestRtt
    }

    private fun sendPing() {
        val memberId = currentMemberId ?: return
        val now = System.currentTimeMillis()
        sendRaw(PartyProtocol.buildPing(t1 = now, memberId = memberId, lastRttMs = _rttMs.value))
    }

    private fun sendRaw(line: String) {
        val w = writer ?: return
        synchronized(w) {
            runCatching {
                w.write(line)
                w.newLine()
                w.flush()
            }
        }
    }
}
