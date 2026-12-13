package com.example.audio

import android.media.AudioAttributes
import android.media.MediaPlayer
import android.os.Build
import android.util.Log
import com.example.model.PlaybackSyncState
import com.example.model.SyncLockStatus
import com.example.network.PartyProtocol
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import java.io.File
import kotlin.math.abs

class SyncAudioEngine(
    private val scope: CoroutineScope,
    private val onTrackCompleted: () -> Unit
) {
    private val tag = "SyncAudioEngine"

    private var mediaPlayer: MediaPlayer? = null
    private var loadedTrackId: String? = null
    private var loadedFilePath: String? = null
    private var isPrepared = false

    private var targetPlayback: PlaybackSyncState? = null
    private var isHostMaster: Boolean = false
    private var clockOffsetProvider: () -> Long = { 0L }

    private var syncJob: Job? = null

    private val _positionMs = MutableStateFlow(0L)
    val positionMs: StateFlow<Long> = _positionMs.asStateFlow()

    private val _durationMs = MutableStateFlow(0L)
    val durationMs: StateFlow<Long> = _durationMs.asStateFlow()

    private val _isPlaying = MutableStateFlow(false)
    val isPlaying: StateFlow<Boolean> = _isPlaying.asStateFlow()

    private val _driftMs = MutableStateFlow(0L)
    val driftMs: StateFlow<Long> = _driftMs.asStateFlow()

    private val _syncStatus = MutableStateFlow(SyncLockStatus.IDLE)
    val syncStatus: StateFlow<SyncLockStatus> = _syncStatus.asStateFlow()

    fun setSyncMode(isHost: Boolean, clockOffsetSupplier: () -> Long) {
        isHostMaster = isHost
        clockOffsetProvider = clockOffsetSupplier
    }

    fun applySyncState(
        playback: PlaybackSyncState,
        localAudioFile: File?,
        knownDurationMs: Long
    ) {
        targetPlayback = playback
        val trackId = playback.trackId
        if (trackId == null || localAudioFile == null || !localAudioFile.exists()) {
            _syncStatus.value = if (trackId != null) SyncLockStatus.BUFFERING else SyncLockStatus.IDLE
            if (trackId == null) {
                stopPlayback()
            }
            return
        }

        if (loadedTrackId != trackId || loadedFilePath != localAudioFile.absolutePath) {
            prepareFile(trackId, localAudioFile, knownDurationMs)
        } else if (isPrepared) {
            enforceSyncImmediate()
        }
        startSyncLoopIfNeeded()
    }

    /**
     * Plays a standalone local file (used by the Saved Offline Library when not in a party).
     */
    fun playStandaloneFile(file: File, trackId: String, knownDurationMs: Long) {
        isHostMaster = true
        targetPlayback = PlaybackSyncState(
            trackId = trackId,
            isPlaying = true,
            anchorHostTimeMs = System.currentTimeMillis(),
            anchorPositionMs = 0L,
            revision = System.currentTimeMillis()
        )
        prepareFile(trackId, file, knownDurationMs)
        startSyncLoopIfNeeded()
    }

    fun toggleStandalonePlayPause() {
        val player = mediaPlayer ?: return
        if (!isPrepared) return
        val currentPos = runCatching { player.currentPosition.toLong() }.getOrDefault(0L)
        val currentlyPlaying = runCatching { player.isPlaying }.getOrDefault(false)
        if (currentlyPlaying) {
            runCatching { player.pause() }
            _isPlaying.value = false
            targetPlayback = targetPlayback?.copy(isPlaying = false, anchorPositionMs = currentPos)
        } else {
            runCatching { player.start() }
            _isPlaying.value = true
            targetPlayback = targetPlayback?.copy(
                isPlaying = true,
                anchorHostTimeMs = System.currentTimeMillis(),
                anchorPositionMs = currentPos
            )
        }
    }

    fun seekStandalone(positionMs: Long) {
        val player = mediaPlayer ?: return
        if (!isPrepared) return
        val clamped = positionMs.coerceIn(0L, _durationMs.value.coerceAtLeast(1L))
        runCatching { player.seekTo(clamped.toInt()) }
        _positionMs.value = clamped
        targetPlayback = targetPlayback?.copy(
            anchorHostTimeMs = System.currentTimeMillis(),
            anchorPositionMs = clamped
        )
    }

    fun getCurrentPositionMs(): Long {
        val player = mediaPlayer ?: return _positionMs.value
        return if (isPrepared) {
            runCatching { player.currentPosition.toLong() }.getOrDefault(_positionMs.value)
        } else {
            _positionMs.value
        }
    }

    fun stopPlayback() {
        syncJob?.cancel()
        syncJob = null
        releasePlayer()
        targetPlayback = null
        loadedTrackId = null
        loadedFilePath = null
        _isPlaying.value = false
        _positionMs.value = 0L
        _durationMs.value = 0L
        _driftMs.value = 0L
        _syncStatus.value = SyncLockStatus.IDLE
    }

    private fun prepareFile(trackId: String, file: File, knownDurationMs: Long) {
        releasePlayer()
        loadedTrackId = trackId
        loadedFilePath = file.absolutePath
        isPrepared = false
        _durationMs.value = knownDurationMs
        _syncStatus.value = SyncLockStatus.BUFFERING

        try {
            val mp = MediaPlayer().apply {
                setAudioAttributes(
                    AudioAttributes.Builder()
                        .setUsage(AudioAttributes.USAGE_MEDIA)
                        .setContentType(AudioAttributes.CONTENT_TYPE_MUSIC)
                        .build()
                )
                setDataSource(file.absolutePath)
                setOnPreparedListener { prepared ->
                    isPrepared = true
                    val dur = runCatching { prepared.duration.toLong() }.getOrDefault(knownDurationMs)
                    if (dur > 0L) _durationMs.value = dur
                    enforceSyncImmediate()
                }
                setOnCompletionListener {
                    _isPlaying.value = false
                    if (isHostMaster) {
                        onTrackCompleted()
                    }
                }
                setOnErrorListener { _, what, extra ->
                    Log.w(tag, "MediaPlayer error what=$what extra=$extra")
                    isPrepared = false
                    true
                }
                prepareAsync()
            }
            mediaPlayer = mp
        } catch (e: Exception) {
            Log.e(tag, "Failed to prepare audio file: ${e.message}")
            _syncStatus.value = SyncLockStatus.IDLE
        }
    }

    private fun startSyncLoopIfNeeded() {
        if (syncJob?.isActive == true) return
        syncJob = scope.launch(Dispatchers.Main) {
            while (isActive) {
                val player = mediaPlayer
                val pb = targetPlayback
                if (player != null && isPrepared && pb != null) {
                    val localPos = runCatching { player.currentPosition.toLong() }.getOrDefault(0L)
                    _positionMs.value = localPos
                    val playingNow = runCatching { player.isPlaying }.getOrDefault(false)
                    _isPlaying.value = playingNow

                    if (isHostMaster) {
                        _driftMs.value = 0L
                        _syncStatus.value = SyncLockStatus.HOST_MASTER
                        enforceHostStartIfScheduled(player, pb)
                    } else {
                        performGuestDriftCorrection(player, pb, localPos)
                    }
                }
                delay(280L)
            }
        }
    }

    private fun enforceHostStartIfScheduled(player: MediaPlayer, pb: PlaybackSyncState) {
        val playingNow = runCatching { player.isPlaying }.getOrDefault(false)
        if (pb.isPlaying && !playingNow) {
            val now = System.currentTimeMillis()
            if (now >= pb.anchorHostTimeMs - 25L) {
                val targetPos = PartyProtocol.computeExpectedPositionMs(
                    playback = pb,
                    localNowMs = now,
                    clockOffsetMs = 0L,
                    durationMs = _durationMs.value
                )
                runCatching {
                    player.seekTo(targetPos.toInt())
                    setPlaybackSpeed(player, 1.0f)
                    player.start()
                    _isPlaying.value = true
                }
            }
        } else if (!pb.isPlaying && playingNow) {
            runCatching {
                player.pause()
                _isPlaying.value = false
            }
        }
    }

    private fun enforceSyncImmediate() {
        val player = mediaPlayer ?: return
        val pb = targetPlayback ?: return
        if (!isPrepared) return

        val now = System.currentTimeMillis()
        val offset = if (isHostMaster) 0L else clockOffsetProvider()
        val expectedPos = PartyProtocol.computeExpectedPositionMs(
            playback = pb,
            localNowMs = now,
            clockOffsetMs = offset,
            durationMs = _durationMs.value
        )

        runCatching {
            if (pb.isPlaying) {
                val hostNow = now + offset
                val waitMs = pb.anchorHostTimeMs - hostNow
                if (waitMs > 40L && waitMs < 2500L) {
                    // Scheduled synchronized start slightly in the future
                    if (player.isPlaying) player.pause()
                    player.seekTo(pb.anchorPositionMs.toInt())
                    _positionMs.value = pb.anchorPositionMs
                } else {
                    if (abs(player.currentPosition.toLong() - expectedPos) > 120L) {
                        player.seekTo(expectedPos.toInt())
                    }
                    setPlaybackSpeed(player, 1.0f)
                    if (!player.isPlaying) player.start()
                    _isPlaying.value = true
                    _positionMs.value = expectedPos
                }
            } else {
                if (player.isPlaying) player.pause()
                if (abs(player.currentPosition.toLong() - expectedPos) > 80L) {
                    player.seekTo(expectedPos.toInt())
                }
                setPlaybackSpeed(player, 1.0f)
                _isPlaying.value = false
                _positionMs.value = expectedPos
            }
        }
    }

    private fun performGuestDriftCorrection(
        player: MediaPlayer,
        pb: PlaybackSyncState,
        localPos: Long
    ) {
        val now = System.currentTimeMillis()
        val offset = clockOffsetProvider()
        val hostNow = now + offset
        val expectedPos = PartyProtocol.computeExpectedPositionMs(
            playback = pb,
            localNowMs = now,
            clockOffsetMs = offset,
            durationMs = _durationMs.value
        )

        if (!pb.isPlaying) {
            if (runCatching { player.isPlaying }.getOrDefault(false)) {
                runCatching { player.pause() }
                _isPlaying.value = false
            }
            if (abs(localPos - expectedPos) > 120L) {
                runCatching { player.seekTo(expectedPos.toInt()) }
            }
            _driftMs.value = 0L
            _syncStatus.value = SyncLockStatus.LOCKED
            return
        }

        // Wait until scheduled future anchor if we're early
        if (hostNow < pb.anchorHostTimeMs - 30L) {
            _syncStatus.value = SyncLockStatus.ADJUSTING
            return
        }

        if (!runCatching { player.isPlaying }.getOrDefault(false)) {
            runCatching {
                player.seekTo(expectedPos.toInt())
                setPlaybackSpeed(player, 1.0f)
                player.start()
                _isPlaying.value = true
            }
            _driftMs.value = 0L
            _syncStatus.value = SyncLockStatus.LOCKED
            return
        }

        val drift = localPos - expectedPos
        _driftMs.value = drift
        val absDrift = abs(drift)

        when {
            absDrift > 220L -> {
                // Hard resync seek
                runCatching {
                    setPlaybackSpeed(player, 1.0f)
                    player.seekTo(expectedPos.toInt())
                }
                _syncStatus.value = SyncLockStatus.ADJUSTING
            }
            absDrift in 50L..220L -> {
                // Smooth phase-lock nudge without audible skip
                val nudge = if (drift > 0L) 0.97f else 1.03f
                setPlaybackSpeed(player, nudge)
                _syncStatus.value = SyncLockStatus.ADJUSTING
            }
            else -> {
                setPlaybackSpeed(player, 1.0f)
                _syncStatus.value = SyncLockStatus.LOCKED
            }
        }
    }

    private fun setPlaybackSpeed(player: MediaPlayer, speed: Float) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
            runCatching {
                val params = player.playbackParams
                if (abs(params.speed - speed) > 0.005f) {
                    params.speed = speed
                    player.playbackParams = params
                }
            }
        }
    }

    private fun releasePlayer() {
        isPrepared = false
        mediaPlayer?.let { mp ->
            runCatching {
                if (mp.isPlaying) mp.stop()
                mp.reset()
                mp.release()
            }
        }
        mediaPlayer = null
    }
}
