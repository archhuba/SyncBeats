package com.example.data

import android.content.ContentValues
import android.content.Context
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import androidx.core.content.FileProvider
import com.example.model.PartyTrack
import com.example.model.SavedTrack
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.withContext
import org.json.JSONArray
import java.io.File
import java.io.FileInputStream

class SavedTracksRepository(private val context: Context) {

    private val savedDir: File = File(context.filesDir, "saved_tracks").apply { mkdirs() }
    private val indexFile: File = File(savedDir, "saved_tracks.json")

    private val _savedTracks = MutableStateFlow<List<SavedTrack>>(emptyList())
    val savedTracks: StateFlow<List<SavedTrack>> = _savedTracks.asStateFlow()

    suspend fun load() = withContext(Dispatchers.IO) {
        if (!indexFile.exists()) {
            _savedTracks.value = emptyList()
            return@withContext
        }
        val list = runCatching {
            val arr = JSONArray(indexFile.readText(Charsets.UTF_8))
            buildList {
                for (i in 0 until arr.length()) {
                    val item = SavedTrack.fromJson(arr.getJSONObject(i))
                    if (File(item.localPath).exists()) {
                        add(item)
                    }
                }
            }
        }.getOrDefault(emptyList())
        _savedTracks.value = list.sortedByDescending { it.savedAtMs }
    }

    suspend fun saveFromLocalFile(
        track: PartyTrack,
        sourceFile: File,
        partyName: String
    ): Result<SavedTrack> = withContext(Dispatchers.IO) {
        try {
            savedDir.mkdirs()
            val ext = guessExtension(track.fileName, track.mimeType)
            val safeTitle = track.title.replace(Regex("[^a-zA-Z0-9._-]"), "_").take(36)
            val destFile = File(savedDir, "${safeTitle}_${track.id}.$ext")
            if (sourceFile.absolutePath != destFile.absolutePath) {
                sourceFile.copyTo(destFile, overwrite = true)
            }

            val exported = exportToDeviceMusic(destFile, track)
            val saved = SavedTrack(
                id = track.id,
                title = track.title,
                artist = track.artist,
                durationMs = track.durationMs,
                fileSizeBytes = destFile.length(),
                mimeType = track.mimeType,
                localPath = destFile.absolutePath,
                fromPartyName = partyName,
                sharedByName = track.addedByName,
                savedAtMs = System.currentTimeMillis(),
                exportedToMusic = exported
            )
            val updated = (_savedTracks.value.filterNot { it.id == saved.id } + saved)
                .sortedByDescending { it.savedAtMs }
            _savedTracks.value = updated
            persistIndex(updated)
            Result.success(saved)
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    suspend fun deleteTrack(trackId: String) = withContext(Dispatchers.IO) {
        val target = _savedTracks.value.firstOrNull { it.id == trackId }
        if (target != null) {
            runCatching { File(target.localPath).delete() }
            val updated = _savedTracks.value.filterNot { it.id == trackId }
            _savedTracks.value = updated
            persistIndex(updated)
        }
    }

    fun getShareUri(savedTrack: SavedTrack): Uri? {
        val file = File(savedTrack.localPath)
        if (!file.exists()) return null
        return runCatching {
            FileProvider.getUriForFile(
                context,
                "${context.packageName}.fileprovider",
                file
            )
        }.getOrNull()
    }

    private fun exportToDeviceMusic(file: File, track: PartyTrack): Boolean {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.Q) return false
        return runCatching {
            val ext = guessExtension(track.fileName, track.mimeType)
            val cleanName = "${track.title.replace(Regex("[^a-zA-Z0-9 _-]"), "").ifBlank { "TrailTrack" }}.$ext"
            val values = ContentValues().apply {
                put(MediaStore.MediaColumns.DISPLAY_NAME, cleanName)
                put(MediaStore.MediaColumns.MIME_TYPE, track.mimeType.ifBlank { "audio/mpeg" })
                put(
                    MediaStore.MediaColumns.RELATIVE_PATH,
                    "${Environment.DIRECTORY_MUSIC}/TrailSync"
                )
            }
            val resolver = context.contentResolver
            val uri = resolver.insert(MediaStore.Audio.Media.EXTERNAL_CONTENT_URI, values)
                ?: return@runCatching false
            resolver.openOutputStream(uri)?.use { out ->
                FileInputStream(file).use { input ->
                    input.copyTo(out, bufferSize = 64 * 1024)
                }
            }
            true
        }.getOrDefault(false)
    }

    private fun persistIndex(tracks: List<SavedTrack>) {
        val arr = JSONArray().apply { tracks.forEach { put(it.toJson()) } }
        indexFile.writeText(arr.toString(), Charsets.UTF_8)
    }

    private fun guessExtension(fileName: String, mimeType: String): String {
        val fromName = fileName.substringAfterLast('.', "").lowercase()
        if (fromName in setOf("mp3", "m4a", "wav", "ogg", "flac", "aac", "opus")) {
            return fromName
        }
        return when {
            mimeType.contains("wav") -> "wav"
            mimeType.contains("ogg") -> "ogg"
            mimeType.contains("flac") -> "flac"
            mimeType.contains("mp4") || mimeType.contains("m4a") || mimeType.contains("aac") -> "m4a"
            else -> "mp3"
        }
    }
}
