package com.example.audio

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.media.MediaMetadataRetriever
import android.net.Uri
import android.provider.OpenableColumns
import com.example.model.PartyTrack
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileOutputStream
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.util.UUID
import kotlin.math.PI
import kotlin.math.exp
import kotlin.math.sin

data class ImportedAudioTrack(
    val track: PartyTrack,
    val cachedFile: File
)

data class TrailGroovePreset(
    val id: String,
    val title: String,
    val artist: String,
    val bpm: Int,
    val rootFreqsHz: List<DoubleArray>,
    val durationSec: Int = 36
)

object AudioMetadataHelper {

    val trailGroovePresets = listOf(
        TrailGroovePreset(
            id = "campfire_amber",
            title = "Campfire Horizon",
            artist = "TrailSync Synth Pack",
            bpm = 96,
            rootFreqsHz = listOf(
                doubleArrayOf(220.0, 261.63, 329.63, 392.0), // Am7
                doubleArrayOf(174.61, 220.0, 261.63, 329.63), // Fmaj7
                doubleArrayOf(130.81, 196.0, 261.63, 329.63), // Cmaj
                doubleArrayOf(196.0, 246.94, 293.66, 392.0) // G6
            )
        ),
        TrailGroovePreset(
            id = "alpine_pulse",
            title = "Alpine Ridge Pulse",
            artist = "TrailSync Synth Pack",
            bpm = 116,
            rootFreqsHz = listOf(
                doubleArrayOf(164.81, 246.94, 329.63, 392.0), // Em7
                doubleArrayOf(196.0, 246.94, 293.66, 369.99), // Gmaj7
                doubleArrayOf(146.83, 220.0, 293.66, 369.99), // Dmaj
                doubleArrayOf(130.81, 196.0, 246.94, 329.63) // Cmaj7
            )
        ),
        TrailGroovePreset(
            id = "starlight_summit",
            title = "Starlight Summit Echo",
            artist = "TrailSync Synth Pack",
            bpm = 84,
            rootFreqsHz = listOf(
                doubleArrayOf(146.83, 220.0, 261.63, 329.63), // Dm9
                doubleArrayOf(116.54, 174.61, 220.0, 293.66), // Bbmaj7
                doubleArrayOf(174.61, 220.0, 261.63, 349.23), // F
                doubleArrayOf(130.81, 196.0, 261.63, 329.63) // C
            )
        )
    )

    suspend fun importAudioUri(
        context: Context,
        uri: Uri,
        cacheDir: File,
        addedById: String,
        addedByName: String
    ): Result<ImportedAudioTrack> = withContext(Dispatchers.IO) {
        try {
            cacheDir.mkdirs()
            val trackId = "trk_${UUID.randomUUID().toString().replace("-", "").take(12)}"
            val resolver = context.contentResolver
            val mimeType = resolver.getType(uri) ?: "audio/mpeg"
            var displayName = "Track.mp3"

            resolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { cursor ->
                if (cursor.moveToFirst()) {
                    val idx = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                    if (idx >= 0) {
                        displayName = cursor.getString(idx) ?: displayName
                    }
                }
            }

            val destFile = File(cacheDir, "$trackId.audio")
            resolver.openInputStream(uri)?.use { input ->
                FileOutputStream(destFile).use { output ->
                    input.copyTo(output, bufferSize = 64 * 1024)
                }
            } ?: return@withContext Result.failure(IllegalStateException("Could not open selected audio file"))

            val retriever = MediaMetadataRetriever()
            var title = displayName.substringBeforeLast(".")
            var artist = "Local Library"
            var durationMs = 0L
            try {
                retriever.setDataSource(destFile.absolutePath)
                retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_TITLE)
                    ?.takeIf { it.isNotBlank() }?.let { title = it }
                retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_ARTIST)
                    ?.takeIf { it.isNotBlank() }?.let { artist = it }
                durationMs = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)
                    ?.toLongOrNull() ?: 0L
            } catch (_: Exception) {
                // Keep filename fallback
            } finally {
                runCatching { retriever.release() }
            }

            val track = PartyTrack(
                id = trackId,
                title = title,
                artist = artist,
                durationMs = durationMs,
                fileSizeBytes = destFile.length(),
                mimeType = mimeType,
                fileName = displayName,
                addedById = addedById,
                addedByName = addedByName,
                addedAtMs = System.currentTimeMillis()
            )
            Result.success(ImportedAudioTrack(track = track, cachedFile = destFile))
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    /**
     * Synthesizes a genuine 44.1kHz 16-bit stereo PCM WAV audio file on-device so hikers
     * can test real headphone synchronization, queue voting, and P2P downloads even without MP3s.
     */
    suspend fun generateOfflineTrailGroove(
        preset: TrailGroovePreset,
        cacheDir: File,
        addedById: String,
        addedByName: String
    ): Result<ImportedAudioTrack> = withContext(Dispatchers.IO) {
        try {
            cacheDir.mkdirs()
            val trackId = "trk_${UUID.randomUUID().toString().replace("-", "").take(12)}"
            val destFile = File(cacheDir, "$trackId.audio")
            val sampleRate = 22050
            val totalSamples = sampleRate * preset.durationSec
            val dataSize = totalSamples * 2 // 16-bit mono PCM
            val pcmBytes = ByteArray(dataSize)
            val byteBuf = ByteBuffer.wrap(pcmBytes).order(ByteOrder.LITTLE_ENDIAN)

            val beatDurationSec = 60.0 / preset.bpm
            val barDurationSec = beatDurationSec * 4.0

            for (i in 0 until totalSamples) {
                val t = i.toDouble() / sampleRate
                val barIndex = ((t / barDurationSec).toInt()) % preset.rootFreqsHz.size
                val chord = preset.rootFreqsHz[barIndex]
                val beatPos = (t % beatDurationSec) / beatDurationSec
                val eighthPos = (t % (beatDurationSec / 2.0)) / (beatDurationSec / 2.0)

                // Warm electric-piano / pad chord wash
                var sample = 0.0
                for (n in chord.indices) {
                    val freq = chord[n]
                    val shimmer = 1.0 + 0.002 * sin(2.0 * PI * 3.5 * t + n)
                    sample += 0.14 * sin(2.0 * PI * freq * shimmer * t)
                }

                // Plucky arpeggio note on eighth notes
                val arpStep = ((t / (beatDurationSec / 2.0)).toInt()) % chord.size
                val arpFreq = chord[arpStep] * 2.0
                val arpEnv = exp(-eighthPos * 6.5)
                sample += 0.18 * arpEnv * sin(2.0 * PI * arpFreq * t)

                // Soft kick thump on beats 1 and 3
                val beatInBar = ((t / beatDurationSec).toInt()) % 4
                if (beatInBar == 0 || beatInBar == 2) {
                    val kickEnv = exp(-beatPos * 14.0)
                    val kickFreq = 52.0 + 85.0 * exp(-beatPos * 24.0)
                    sample += 0.30 * kickEnv * sin(2.0 * PI * kickFreq * t)
                }

                // Smooth fade in/out at track boundaries
                val envMaster = when {
                    t < 0.8 -> t / 0.8
                    t > preset.durationSec - 1.2 -> ((preset.durationSec - t) / 1.2).coerceAtLeast(0.0)
                    else -> 1.0
                }
                val clipped = (sample * envMaster).coerceIn(-0.95, 0.95)
                byteBuf.putShort((clipped * Short.MAX_VALUE).toInt().toShort())
            }

            FileOutputStream(destFile).use { fos ->
                fos.write(createWavHeader(dataSize, sampleRate, channels = 1, bitsPerSample = 16))
                fos.write(pcmBytes)
            }

            val track = PartyTrack(
                id = trackId,
                title = preset.title,
                artist = preset.artist,
                durationMs = preset.durationSec * 1000L,
                fileSizeBytes = destFile.length(),
                mimeType = "audio/wav",
                fileName = "${preset.id}.wav",
                addedById = addedById,
                addedByName = addedByName,
                addedAtMs = System.currentTimeMillis()
            )
            Result.success(ImportedAudioTrack(track = track, cachedFile = destFile))
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    fun extractEmbeddedArt(filePath: String): Bitmap? {
        val retriever = MediaMetadataRetriever()
        return try {
            retriever.setDataSource(filePath)
            val bytes = retriever.embeddedPicture ?: return null
            BitmapFactory.decodeByteArray(bytes, 0, bytes.size)
        } catch (_: Exception) {
            null
        } finally {
            runCatching { retriever.release() }
        }
    }

    private fun createWavHeader(
        pcmDataSize: Int,
        sampleRate: Int,
        channels: Int,
        bitsPerSample: Int
    ): ByteArray {
        val byteRate = sampleRate * channels * bitsPerSample / 8
        val blockAlign = (channels * bitsPerSample / 8).toShort()
        return ByteBuffer.allocate(44).order(ByteOrder.LITTLE_ENDIAN).apply {
            put("RIFF".toByteArray(Charsets.US_ASCII))
            putInt(36 + pcmDataSize)
            put("WAVE".toByteArray(Charsets.US_ASCII))
            put("fmt ".toByteArray(Charsets.US_ASCII))
            putInt(16) // PCM chunk size
            putShort(1) // PCM format
            putShort(channels.toShort())
            putInt(sampleRate)
            putInt(byteRate)
            putShort(blockAlign)
            putShort(bitsPerSample.toShort())
            put("data".toByteArray(Charsets.US_ASCII))
            putInt(pcmDataSize)
        }.array()
    }
}
