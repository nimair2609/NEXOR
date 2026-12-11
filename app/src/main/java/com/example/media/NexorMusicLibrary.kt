package com.example.media

import android.Manifest
import android.content.ContentUris
import android.content.Context
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.provider.MediaStore
import android.util.Log
import androidx.core.content.ContextCompat
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.util.Locale

data class LocalAudioTrack(
    val id: Long,
    val title: String,
    val artist: String,
    val album: String,
    val durationMs: Long,
    val contentUriString: String,
    val albumArtUriString: String? = null
)

/**
 * Real Android MediaStore.Audio indexer and fuzzy track/artist/album matcher for NEXOR's
 * local Music Player. Zero mock tracks: strictly reads what exists on the device.
 */
object NexorMusicLibrary {
    private const val TAG = "NexorMusicLibrary"

    fun requiredAudioPermission(): String? =
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            Manifest.permission.READ_MEDIA_AUDIO
        } else {
            null
        }

    fun hasAudioLibraryPermission(context: Context): Boolean {
        val perm = requiredAudioPermission() ?: return true
        return ContextCompat.checkSelfPermission(context, perm) == PackageManager.PERMISSION_GRANTED
    }

    suspend fun queryLocalTracks(context: Context): List<LocalAudioTrack> = withContext(Dispatchers.IO) {
        if (!hasAudioLibraryPermission(context)) return@withContext emptyList()

        val tracks = mutableListOf<LocalAudioTrack>()
        val projection = arrayOf(
            MediaStore.Audio.Media._ID,
            MediaStore.Audio.Media.TITLE,
            MediaStore.Audio.Media.ARTIST,
            MediaStore.Audio.Media.ALBUM,
            MediaStore.Audio.Media.DURATION,
            MediaStore.Audio.Media.ALBUM_ID
        )
        val selection = "${MediaStore.Audio.Media.IS_MUSIC} != 0"
        val sortOrder = "${MediaStore.Audio.Media.TITLE} ASC"

        try {
            context.contentResolver.query(
                MediaStore.Audio.Media.EXTERNAL_CONTENT_URI,
                projection,
                selection,
                null,
                sortOrder
            )?.use { cursor ->
                val idCol = cursor.getColumnIndexOrThrow(MediaStore.Audio.Media._ID)
                val titleCol = cursor.getColumnIndexOrThrow(MediaStore.Audio.Media.TITLE)
                val artistCol = cursor.getColumnIndexOrThrow(MediaStore.Audio.Media.ARTIST)
                val albumCol = cursor.getColumnIndexOrThrow(MediaStore.Audio.Media.ALBUM)
                val durationCol = cursor.getColumnIndexOrThrow(MediaStore.Audio.Media.DURATION)
                val albumIdCol = cursor.getColumnIndex(MediaStore.Audio.Media.ALBUM_ID)

                while (cursor.moveToNext()) {
                    val id = cursor.getLong(idCol)
                    val title = cursor.getString(titleCol).orEmpty().trim().ifBlank { "Track $id" }
                    val rawArtist = cursor.getString(artistCol).orEmpty().trim()
                    val artist = if (rawArtist.isBlank() || rawArtist == "<unknown>") "Unknown Artist" else rawArtist
                    val rawAlbum = cursor.getString(albumCol).orEmpty().trim()
                    val album = if (rawAlbum.isBlank() || rawAlbum == "<unknown>") "Local Music" else rawAlbum
                    val durationMs = cursor.getLong(durationCol).coerceAtLeast(0L)
                    if (durationMs in 1..4999) continue // skip short UI notification tones

                    val contentUri = ContentUris.withAppendedId(
                        MediaStore.Audio.Media.EXTERNAL_CONTENT_URI,
                        id
                    )
                    val albumArtUri = if (albumIdCol >= 0) {
                        val albumId = cursor.getLong(albumIdCol)
                        if (albumId > 0L) {
                            ContentUris.withAppendedId(
                                Uri.parse("content://media/external/audio/albumart"),
                                albumId
                            ).toString()
                        } else null
                    } else null

                    tracks.add(
                        LocalAudioTrack(
                            id = id,
                            title = title,
                            artist = artist,
                            album = album,
                            durationMs = durationMs,
                            contentUriString = contentUri.toString(),
                            albumArtUriString = albumArtUri
                        )
                    )
                }
            }
        } catch (se: SecurityException) {
            Log.w(TAG, "MediaStore audio query blocked without permission: ${se.message}")
        } catch (e: Exception) {
            Log.e(TAG, "Error querying MediaStore audio library: ${e.message}", e)
        }
        tracks
    }

    fun searchTracks(tracks: List<LocalAudioTrack>, rawQuery: String): List<LocalAudioTrack> {
        val clean = rawQuery.trim()
            .replace(Regex("^(?:play|song|music|track|gaana|bajao|chalao)\\s+", RegexOption.IGNORE_CASE), "")
            .trim()
        if (clean.isBlank()) return tracks
        val lower = clean.lowercase(Locale.ROOT)
        val tokens = lower.split(Regex("\\s+")).filter { it.length >= 2 }

        return tracks.mapNotNull { track ->
            val tLower = track.title.lowercase(Locale.ROOT)
            val aLower = track.artist.lowercase(Locale.ROOT)
            val alLower = track.album.lowercase(Locale.ROOT)
            val score = when {
                tLower == lower -> 100
                aLower == lower -> 90
                tLower.startsWith(lower) -> 80
                tLower.contains(lower) -> 70
                aLower.contains(lower) -> 65
                alLower.contains(lower) -> 55
                tokens.isNotEmpty() && tokens.all { tok ->
                    tLower.contains(tok) || aLower.contains(tok) || alLower.contains(tok)
                } -> 45
                tokens.isNotEmpty() && tokens.any { tok ->
                    tLower.contains(tok) || aLower.contains(tok)
                } -> 25
                else -> 0
            }
            if (score > 0) track to score else null
        }.sortedByDescending { it.second }.map { it.first }
    }
}
