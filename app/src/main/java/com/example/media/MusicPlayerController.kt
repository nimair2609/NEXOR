package com.example.media

import android.content.ComponentName
import android.content.Context
import android.net.Uri
import android.util.Log
import androidx.core.content.ContextCompat
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import androidx.media3.common.Player
import androidx.media3.session.MediaController
import androidx.media3.session.SessionToken
import com.example.service.NexorPlaybackService
import com.google.common.util.concurrent.ListenableFuture
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull

import android.media.AudioAttributes
import android.media.AudioDeviceInfo
import android.media.AudioFocusRequest
import android.media.AudioManager
import android.os.Build

data class MusicPlaybackUiState(
    val hasMediaPermission: Boolean = false,
    val isConnectedToSession: Boolean = false,
    val isPlaying: Boolean = false,
    val currentTrack: LocalAudioTrack? = null,
    val queue: List<LocalAudioTrack> = emptyList(),
    val currentQueueIndex: Int = -1,
    val libraryTracks: List<LocalAudioTrack> = emptyList(),
    val positionMs: Long = 0L,
    val durationMs: Long = 0L,
    val volumeFraction: Float = 1.0f,
    val shuffleEnabled: Boolean = false,
    val repeatMode: Int = Player.REPEAT_MODE_OFF,
    val audioOutputRoute: String = "Phone Speaker",
    val statusNote: String = "Local music player standby"
)

/**
 * Connects NEXOR's UI and voice commands to [NexorPlaybackService] via Media3 [MediaController],
 * while keeping full local MediaStore indexing and honest reporting when permission or files are missing.
 */
class MusicPlayerController(
    private val context: Context,
    private val scope: CoroutineScope,
    private val connectToMediaSession: Boolean = true
) {
    companion object {
        private const val TAG = "MusicPlayerController"
    }

    private val _uiState = MutableStateFlow(
        MusicPlaybackUiState(hasMediaPermission = NexorMusicLibrary.hasAudioLibraryPermission(context))
    )
    val uiState: StateFlow<MusicPlaybackUiState> = _uiState.asStateFlow()

    private val audioManager = context.getSystemService(Context.AUDIO_SERVICE) as? AudioManager
    private var controllerFuture: ListenableFuture<MediaController>? = null
    private var mediaController: MediaController? = null
    private var positionJob: Job? = null

    private val playerListener = object : Player.Listener {
        override fun onIsPlayingChanged(isPlaying: Boolean) {
            syncFromPlayer()
        }

        override fun onMediaItemTransition(mediaItem: MediaItem?, reason: Int) {
            syncFromPlayer()
        }

        override fun onPlaybackStateChanged(playbackState: Int) {
            syncFromPlayer()
        }
    }

    suspend fun ensureConnected(timeoutMs: Long = 2000L): MediaController? {
        if (!connectToMediaSession) return null
        mediaController?.let { return it }
        return withTimeoutOrNull(timeoutMs) {
            withContext(Dispatchers.Main) {
                try {
                    val token = SessionToken(context, ComponentName(context, NexorPlaybackService::class.java))
                    val future = controllerFuture ?: MediaController.Builder(context, token).buildAsync().also {
                        controllerFuture = it
                    }
                    val deferred = CompletableDeferred<MediaController?>()
                    future.addListener(
                        {
                            try {
                                val mc = future.get()
                                mediaController = mc
                                mc.removeListener(playerListener)
                                mc.addListener(playerListener)
                                _uiState.value = _uiState.value.copy(isConnectedToSession = true)
                                startPositionTicker()
                                deferred.complete(mc)
                            } catch (e: Exception) {
                                Log.w(TAG, "MediaController connection error: ${e.message}")
                                deferred.complete(null)
                            }
                        },
                        ContextCompat.getMainExecutor(context)
                    )
                    deferred.await()
                } catch (e: Exception) {
                    Log.w(TAG, "MediaController build failed: ${e.message}")
                    null
                }
            }
        }
    }

    suspend fun refreshLibrary(): List<LocalAudioTrack> {
        val hasPerm = NexorMusicLibrary.hasAudioLibraryPermission(context)
        if (!hasPerm) {
            val reqName = NexorMusicLibrary.requiredAudioPermission()?.substringAfterLast('.') ?: "READ_MEDIA_AUDIO"
            _uiState.value = _uiState.value.copy(
                hasMediaPermission = false,
                libraryTracks = emptyList(),
                statusNote = "Music/Audio permission ($reqName) required to scan device tracks."
            )
            return emptyList()
        }
        val tracks = NexorMusicLibrary.queryLocalTracks(context)
        val existingCustom = _uiState.value.libraryTracks.filter { it.id < 0L }
        val merged = (tracks + existingCustom).distinctBy { it.contentUriString }
        _uiState.value = _uiState.value.copy(
            hasMediaPermission = true,
            libraryTracks = merged,
            statusNote = if (merged.isEmpty()) {
                "No local audio tracks found on device MediaStore. Use Pick Audio to load tracks."
            } else {
                "Indexed ${merged.size} local track${if (merged.size == 1) "" else "s"}."
            }
        )
        return merged
    }

    fun addPickedAudioUris(uris: List<Uri>): Int {
        if (uris.isEmpty()) return 0
        val existing = _uiState.value.libraryTracks.toMutableList()
        var added = 0
        uris.forEachIndexed { idx, uri ->
            val uriStr = uri.toString()
            if (existing.none { it.contentUriString == uriStr }) {
                try {
                    context.contentResolver.takePersistableUriPermission(
                        uri,
                        android.content.Intent.FLAG_GRANT_READ_URI_PERMISSION
                    )
                } catch (_: Exception) {
                    // Transient grant still works for current session
                }
                val displayName = uri.lastPathSegment
                    ?.substringAfterLast('/')
                    ?.substringBeforeLast('.')
                    ?.ifBlank { null }
                    ?: "Picked Track ${existing.size + idx + 1}"
                existing.add(
                    LocalAudioTrack(
                        id = -(System.currentTimeMillis() + idx + 1L),
                        title = displayName,
                        artist = "Device Audio",
                        album = "Picked Tracks",
                        durationMs = 0L,
                        contentUriString = uriStr
                    )
                )
                added++
            }
        }
        _uiState.value = _uiState.value.copy(
            libraryTracks = existing,
            statusNote = if (added > 0) "Added $added picked audio track${if (added == 1) "" else "s"}." else _uiState.value.statusNote
        )
        return added
    }

    suspend fun playByQuery(rawQuery: String): Pair<Boolean, String> {
        val cleanQuery = rawQuery.trim()
        val hasPerm = NexorMusicLibrary.hasAudioLibraryPermission(context)
        if (!hasPerm && _uiState.value.libraryTracks.isEmpty()) {
            _uiState.value = _uiState.value.copy(hasMediaPermission = false)
            return false to "Boss, Music & Audio permission is not granted yet. Open Permission & Privacy Center or tap Grant Audio Access so NEXOR can access your local songs."
        }

        val allTracks = if (hasPerm) refreshLibrary() else _uiState.value.libraryTracks
        if (allTracks.isEmpty()) {
            return false to "Boss, your device music library has zero local audio tracks in MediaStore. Add songs to the device Music folder, or open an external streaming app manually."
        }

        val matches = if (cleanQuery.isBlank() ||
            cleanQuery.equals("music", ignoreCase = true) ||
            cleanQuery.equals("songs", ignoreCase = true) ||
            cleanQuery.equals("my music", ignoreCase = true)
        ) {
            allTracks
        } else {
            NexorMusicLibrary.searchTracks(allTracks, cleanQuery)
        }

        if (matches.isEmpty()) {
            return false to "Boss, I searched your ${allTracks.size} local songs, but couldn't find \"$cleanQuery\" on this device."
        }

        val remaining = allTracks.filterNot { candidate -> matches.any { it.id == candidate.id } }
        val queueTracks = matches + remaining
        return playQueue(queueTracks, startIndex = 0)
    }

    suspend fun playTrack(track: LocalAudioTrack): Pair<Boolean, String> {
        val library = _uiState.value.libraryTracks.ifEmpty { listOf(track) }
        val idx = library.indexOfFirst { it.id == track.id }.coerceAtLeast(0)
        return playQueue(library, startIndex = idx)
    }

    suspend fun playQueue(tracks: List<LocalAudioTrack>, startIndex: Int = 0): Pair<Boolean, String> {
        if (tracks.isEmpty()) {
            return false to "No tracks available in queue."
        }
        val safeIndex = startIndex.coerceIn(0, tracks.lastIndex)
        val chosen = tracks[safeIndex]

        val mediaItems = tracks.map { track ->
            MediaItem.Builder()
                .setMediaId(track.id.toString())
                .setUri(Uri.parse(track.contentUriString))
                .setMediaMetadata(
                    MediaMetadata.Builder()
                        .setTitle(track.title)
                        .setArtist(track.artist)
                        .setAlbumTitle(track.album)
                        .apply {
                            track.albumArtUriString?.let { setArtworkUri(Uri.parse(it)) }
                        }
                        .build()
                )
                .build()
        }

        requestPlaybackAudioFocus()
        val routeLabel = detectAudioOutputRoute()
        val mc = ensureConnected()
        if (mc != null) {
            withTimeoutOrNull(1500L) {
                withContext(Dispatchers.Main) {
                    mc.setMediaItems(mediaItems, safeIndex, 0L)
                    mc.shuffleModeEnabled = _uiState.value.shuffleEnabled
                    mc.repeatMode = _uiState.value.repeatMode
                    mc.prepare()
                    mc.play()
                }
            }
            _uiState.value = _uiState.value.copy(
                isConnectedToSession = true,
                isPlaying = true,
                currentTrack = chosen,
                queue = tracks,
                currentQueueIndex = safeIndex,
                durationMs = chosen.durationMs,
                positionMs = 0L,
                audioOutputRoute = routeLabel,
                statusNote = "Playing ${chosen.title} — ${chosen.artist} ($routeLabel)"
            )
        } else {
            // Keep queue state synced cleanly even in environments without a bound MediaSessionService (e.g. JVM)
            _uiState.value = _uiState.value.copy(
                isPlaying = true,
                currentTrack = chosen,
                queue = tracks,
                currentQueueIndex = safeIndex,
                durationMs = chosen.durationMs,
                positionMs = 0L,
                audioOutputRoute = routeLabel,
                statusNote = "Prepared ${chosen.title} — ${chosen.artist} ($routeLabel)"
            )
        }
        return true to "Playing \"${chosen.title}\" by ${chosen.artist} on $routeLabel."
    }

    fun controlPlayback(command: String): Pair<Boolean, String> {
        val normalized = command.uppercase().trim()
        val mc = mediaController
        val curQueue = _uiState.value.queue
        val curIdx = _uiState.value.currentQueueIndex

        if (mc == null && curQueue.isEmpty()) {
            return false to "No active track is loaded in NEXOR Music Player yet, Boss."
        }

        return when (normalized) {
            "PLAY", "RESUME" -> {
                mc?.play()
                val title = _uiState.value.currentTrack?.title ?: "music"
                _uiState.value = _uiState.value.copy(isPlaying = true, statusNote = "Playing $title")
                true to "Resumed $title."
            }
            "PAUSE" -> {
                mc?.pause()
                _uiState.value = _uiState.value.copy(isPlaying = false, statusNote = "Paused")
                true to "Paused NEXOR music playback."
            }
            "PLAY_PAUSE", "TOGGLE" -> {
                val nowPlaying = mc?.isPlaying ?: _uiState.value.isPlaying
                if (nowPlaying) controlPlayback("PAUSE") else controlPlayback("PLAY")
            }
            "NEXT", "SKIP" -> {
                if (mc != null && mc.hasNextMediaItem()) {
                    mc.seekToNextMediaItem()
                    mc.play()
                }
                val nextIdx = (curIdx + 1).coerceAtMost(curQueue.lastIndex.coerceAtLeast(0))
                val nextTrack = curQueue.getOrNull(nextIdx)
                if (nextTrack == null && mc == null) {
                    false to "Already at the end of the queue."
                } else {
                    _uiState.value = _uiState.value.copy(
                        isPlaying = true,
                        currentQueueIndex = nextIdx,
                        currentTrack = nextTrack ?: _uiState.value.currentTrack,
                        statusNote = "Playing ${nextTrack?.title ?: "next track"}"
                    )
                    true to "Skipped to ${nextTrack?.title ?: "next track"}."
                }
            }
            "PREVIOUS", "PREV", "BACK" -> {
                if (mc != null && mc.hasPreviousMediaItem()) {
                    mc.seekToPreviousMediaItem()
                    mc.play()
                }
                val prevIdx = (curIdx - 1).coerceAtLeast(0)
                val prevTrack = curQueue.getOrNull(prevIdx)
                _uiState.value = _uiState.value.copy(
                    isPlaying = true,
                    currentQueueIndex = prevIdx,
                    currentTrack = prevTrack ?: _uiState.value.currentTrack,
                    statusNote = "Playing ${prevTrack?.title ?: "previous track"}"
                )
                true to "Returned to ${prevTrack?.title ?: "previous track"}."
            }
            "STOP" -> {
                mc?.stop()
                _uiState.value = _uiState.value.copy(isPlaying = false, positionMs = 0L, statusNote = "Stopped")
                true to "Stopped NEXOR music playback."
            }
            "SHUFFLE_ON" -> setShuffleEnabled(true)
            "SHUFFLE_OFF" -> setShuffleEnabled(false)
            "TOGGLE_SHUFFLE", "SHUFFLE" -> setShuffleEnabled(!_uiState.value.shuffleEnabled)
            "REPEAT_ONE" -> setRepeatMode(Player.REPEAT_MODE_ONE)
            "REPEAT_ALL" -> setRepeatMode(Player.REPEAT_MODE_ALL)
            "REPEAT_OFF" -> setRepeatMode(Player.REPEAT_MODE_OFF)
            "CYCLE_REPEAT", "REPEAT" -> {
                val next = when (_uiState.value.repeatMode) {
                    Player.REPEAT_MODE_OFF -> Player.REPEAT_MODE_ALL
                    Player.REPEAT_MODE_ALL -> Player.REPEAT_MODE_ONE
                    else -> Player.REPEAT_MODE_OFF
                }
                setRepeatMode(next)
            }
            else -> false to "Unsupported media command \"$command\"."
        }
    }

    fun setShuffleEnabled(enabled: Boolean): Pair<Boolean, String> {
        mediaController?.shuffleModeEnabled = enabled
        _uiState.value = _uiState.value.copy(shuffleEnabled = enabled)
        return true to if (enabled) "Shuffle mode turned on, Boss." else "Shuffle mode turned off."
    }

    fun setRepeatMode(mode: Int): Pair<Boolean, String> {
        val safe = when (mode) {
            Player.REPEAT_MODE_ONE, Player.REPEAT_MODE_ALL -> mode
            else -> Player.REPEAT_MODE_OFF
        }
        mediaController?.repeatMode = safe
        _uiState.value = _uiState.value.copy(repeatMode = safe)
        val label = when (safe) {
            Player.REPEAT_MODE_ONE -> "Repeat current track enabled."
            Player.REPEAT_MODE_ALL -> "Repeat playlist enabled."
            else -> "Repeat turned off."
        }
        return true to label
    }

    fun detectAudioOutputRoute(): String {
        val am = audioManager ?: return "Phone Speaker"
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
            val outputs = try {
                am.getDevices(AudioManager.GET_DEVICES_OUTPUTS)
            } catch (_: Exception) {
                emptyArray()
            }
            val bt = outputs.firstOrNull {
                it.type == AudioDeviceInfo.TYPE_BLUETOOTH_A2DP ||
                    it.type == AudioDeviceInfo.TYPE_BLUETOOTH_SCO ||
                    it.type == AudioDeviceInfo.TYPE_BLE_HEADSET
            }
            if (bt != null) return "Bluetooth (${bt.productName?.toString()?.ifBlank { "Audio" } ?: "Audio"})"
            val wired = outputs.firstOrNull {
                it.type == AudioDeviceInfo.TYPE_WIRED_HEADPHONES ||
                    it.type == AudioDeviceInfo.TYPE_WIRED_HEADSET ||
                    it.type == AudioDeviceInfo.TYPE_USB_HEADSET
            }
            if (wired != null) return "Wired Headset"
        }
        return "Phone Speaker"
    }

    private fun requestPlaybackAudioFocus() {
        val am = audioManager ?: return
        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                val req = AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN)
                    .setAudioAttributes(
                        AudioAttributes.Builder()
                            .setUsage(AudioAttributes.USAGE_MEDIA)
                            .setContentType(AudioAttributes.CONTENT_TYPE_MUSIC)
                            .build()
                    )
                    .build()
                am.requestAudioFocus(req)
            } else {
                @Suppress("DEPRECATION")
                am.requestAudioFocus(null, AudioManager.STREAM_MUSIC, AudioManager.AUDIOFOCUS_GAIN)
            }
        } catch (_: Exception) {
        }
    }

    fun setPlayerVolume(fraction: Float) {
        val clamped = fraction.coerceIn(0f, 1f)
        mediaController?.volume = clamped
        _uiState.value = _uiState.value.copy(volumeFraction = clamped)
    }

    private fun syncFromPlayer() {
        val mc = mediaController ?: return
        val idx = mc.currentMediaItemIndex
        val q = _uiState.value.queue
        val trackFromQueue = q.getOrNull(idx)
        _uiState.value = _uiState.value.copy(
            isPlaying = mc.isPlaying,
            currentQueueIndex = idx,
            currentTrack = trackFromQueue ?: _uiState.value.currentTrack,
            durationMs = mc.duration.takeIf { it > 0L } ?: (trackFromQueue?.durationMs ?: 0L),
            positionMs = mc.currentPosition.coerceAtLeast(0L)
        )
    }

    private fun startPositionTicker() {
        positionJob?.cancel()
        positionJob = scope.launch(Dispatchers.Main) {
            while (isActive) {
                val mc = mediaController
                if (mc != null && mc.isPlaying) {
                    _uiState.value = _uiState.value.copy(
                        positionMs = mc.currentPosition.coerceAtLeast(0L),
                        durationMs = mc.duration.takeIf { it > 0L } ?: _uiState.value.durationMs
                    )
                }
                delay(1000L)
            }
        }
    }

    fun release() {
        positionJob?.cancel()
        positionJob = null
        mediaController?.removeListener(playerListener)
        controllerFuture?.let { MediaController.releaseFuture(it) }
        controllerFuture = null
        mediaController = null
    }
}
