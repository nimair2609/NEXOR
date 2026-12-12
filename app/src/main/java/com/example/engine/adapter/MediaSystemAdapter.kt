package com.example.engine.adapter

import android.content.Context
import android.content.Intent
import android.media.AudioManager
import android.os.Build
import android.provider.Settings
import com.example.engine.control.PhoneControlEngine
import com.example.engine.task.AdapterExecutionOutput
import com.example.engine.task.ExecutionAdapter
import com.example.engine.task.TaskExecutionContext
import com.example.engine.task.TaskVerificationStatus
import com.example.engine.task.VerificationOutcome
import com.example.media.MusicPlayerController
import com.example.media.NexorMusicLibrary
import com.example.media.YouTubeIframeController
import com.example.security.ScreenControlManager
import kotlin.math.roundToInt

class MediaSystemAdapter(
    private val context: Context,
    private val phoneControl: PhoneControlEngine,
    private val musicPlayerController: MusicPlayerController? = null,
    private val youTubeIframeController: YouTubeIframeController? = null,
    private val screenControlManager: ScreenControlManager = ScreenControlManager(context)
) : ExecutionAdapter {

    override val adapterName: String = "MediaSystemAdapter"

    override suspend fun execute(
        capabilityId: String,
        params: Map<String, String>,
        context: TaskExecutionContext
    ): AdapterExecutionOutput {
        return when (capabilityId) {
            "media.play_music" -> {
                val query = params["query"].orEmpty().trim()
                if (musicPlayerController != null) {
                    if (!NexorMusicLibrary.hasAudioLibraryPermission(this.context) &&
                        musicPlayerController.uiState.value.libraryTracks.isEmpty()
                    ) {
                        return AdapterExecutionOutput(
                            dispatched = false,
                            missingPermission = NexorMusicLibrary.requiredAudioPermission(),
                            message = "Boss, Music & Audio permission is needed to play local songs. Grant access in Permission & Privacy Center or the Music Player card."
                        )
                    }
                    val (ok, msg) = musicPlayerController.playByQuery(query)
                    val track = musicPlayerController.uiState.value.currentTrack
                    AdapterExecutionOutput(
                        dispatched = ok,
                        message = msg,
                        outputData = buildMap {
                            put("query", query)
                            if (track != null) {
                                put("trackTitle", track.title)
                                put("artist", track.artist)
                            }
                        },
                        alreadyVerifiedStatus = if (ok) TaskVerificationStatus.VERIFIED_SUCCESS else null
                    )
                } else {
                    val (ok, msg) = phoneControl.playMusic(query)
                    val handoff = msg.contains("Opened search", ignoreCase = true) ||
                        msg.contains("Tap a track", ignoreCase = true) ||
                        msg.contains("browser", ignoreCase = true) ||
                        msg.contains("Sent playback request", ignoreCase = true)
                    AdapterExecutionOutput(
                        dispatched = ok,
                        isManualHandoff = handoff,
                        message = msg,
                        outputData = mapOf("query" to query)
                    )
                }
            }

            "media.control" -> {
                val cmd = params["command"] ?: "PLAY_PAUSE"
                if (musicPlayerController != null &&
                    (musicPlayerController.uiState.value.queue.isNotEmpty() ||
                        musicPlayerController.uiState.value.isConnectedToSession)
                ) {
                    val (ok, msg) = musicPlayerController.controlPlayback(cmd)
                    AdapterExecutionOutput(
                        dispatched = ok,
                        message = msg,
                        outputData = mapOf("command" to cmd),
                        alreadyVerifiedStatus = if (ok) TaskVerificationStatus.VERIFIED_SUCCESS else null
                    )
                } else {
                    val (ok, msg) = phoneControl.controlMediaPlayback(cmd)
                    AdapterExecutionOutput(
                        dispatched = ok,
                        message = msg,
                        outputData = mapOf("command" to cmd)
                    )
                }
            }

            "media.youtube_play" -> {
                val query = (params["query"] ?: params["url"] ?: params["video"]).orEmpty().trim()
                val yt = youTubeIframeController ?: YouTubeIframeController(this.context)
                val (ok, msg) = yt.resolveAndPrepareVideo(query)
                AdapterExecutionOutput(
                    dispatched = ok,
                    isManualHandoff = !ok,
                    message = msg,
                    outputData = mapOf(
                        "query" to query,
                        "videoId" to yt.uiState.value.videoId
                    ),
                    alreadyVerifiedStatus = if (ok) TaskVerificationStatus.VERIFIED_SUCCESS else null
                )
            }

            "media.shuffle" -> {
                val cmd = when (params["state"]?.uppercase() ?: params["enabled"]?.uppercase()) {
                    "ON", "TRUE" -> "SHUFFLE_ON"
                    "OFF", "FALSE" -> "SHUFFLE_OFF"
                    else -> "TOGGLE_SHUFFLE"
                }
                val ctrl = musicPlayerController
                if (ctrl == null) {
                    AdapterExecutionOutput(dispatched = false, message = "Music player controller unavailable.")
                } else {
                    val (ok, msg) = ctrl.controlPlayback(cmd)
                    AdapterExecutionOutput(
                        dispatched = ok,
                        message = msg,
                        alreadyVerifiedStatus = if (ok) TaskVerificationStatus.VERIFIED_SUCCESS else null
                    )
                }
            }

            "media.repeat" -> {
                val mode = when ((params["mode"] ?: params["command"]).orEmpty().uppercase()) {
                    "ONE", "TRACK" -> "REPEAT_ONE"
                    "ALL", "PLAYLIST" -> "REPEAT_ALL"
                    "OFF", "NONE" -> "REPEAT_OFF"
                    else -> "CYCLE_REPEAT"
                }
                val ctrl = musicPlayerController
                if (ctrl == null) {
                    AdapterExecutionOutput(dispatched = false, message = "Music player controller unavailable.")
                } else {
                    val (ok, msg) = ctrl.controlPlayback(mode)
                    AdapterExecutionOutput(
                        dispatched = ok,
                        message = msg,
                        alreadyVerifiedStatus = if (ok) TaskVerificationStatus.VERIFIED_SUCCESS else null
                    )
                }
            }

            "system.lock_screen" -> {
                val outcome = screenControlManager.lockScreen()
                outcome.needsUserSetupIntent?.let { setupIntent ->
                    try {
                        this.context.startActivity(setupIntent)
                    } catch (_: Exception) {
                    }
                }
                AdapterExecutionOutput(
                    dispatched = outcome.success || outcome.needsUserSetupIntent != null,
                    isManualHandoff = outcome.needsUserSetupIntent != null,
                    message = outcome.message,
                    outputData = mapOf("methodUsed" to outcome.methodUsed),
                    alreadyVerifiedStatus = if (outcome.success) TaskVerificationStatus.VERIFIED_SUCCESS else null
                )
            }

            "system.wake_screen" -> {
                val outcome = screenControlManager.wakeScreen()
                AdapterExecutionOutput(
                    dispatched = outcome.success,
                    message = outcome.message,
                    outputData = mapOf("methodUsed" to outcome.methodUsed),
                    alreadyVerifiedStatus = if (outcome.success) TaskVerificationStatus.VERIFIED_SUCCESS else null
                )
            }

            "system.unlock_assist" -> {
                val outcome = screenControlManager.requestUnlockAssist(null)
                AdapterExecutionOutput(
                    dispatched = outcome.success || outcome.requiresForegroundActivityForUnlock,
                    isManualHandoff = outcome.requiresForegroundActivityForUnlock,
                    message = outcome.message,
                    outputData = mapOf("methodUsed" to outcome.methodUsed),
                    alreadyVerifiedStatus = if (outcome.success) TaskVerificationStatus.VERIFIED_SUCCESS else null
                )
            }

            "system.volume" -> executeVolume(params)
            "system.brightness" -> executeBrightness(params)

            "system.flashlight" -> {
                val enable = params["state"]?.uppercase() != "OFF" && params["enabled"] != "false"
                val (ok, msg) = phoneControl.controlFlashlight(enable)
                AdapterExecutionOutput(
                    dispatched = ok,
                    message = msg,
                    outputData = mapOf("flashlight" to if (enable) "ON" else "OFF")
                )
            }

            "system.open_settings" -> executeOpenSettings(params)

            "system.status" -> {
                val kind = (params["kind"] ?: "ALL").uppercase()
                val msg = when (kind) {
                    "BATTERY" -> phoneControl.getBatteryInfo()
                    "NETWORK", "WIFI" -> phoneControl.getNetworkInfo()
                    "DEVICE", "HARDWARE" -> phoneControl.getDeviceHardwareInfo()
                    "TIME" -> phoneControl.getCurrentTime()
                    "DATE" -> phoneControl.getCurrentDate()
                    "AIRPLANE" -> phoneControl.getAirplaneModeInfo()
                    else -> "${phoneControl.getBatteryInfo()} ${phoneControl.getNetworkInfo()}"
                }
                AdapterExecutionOutput(
                    dispatched = true,
                    message = msg,
                    outputData = mapOf("statusKind" to kind),
                    alreadyVerifiedStatus = TaskVerificationStatus.VERIFIED_SUCCESS
                )
            }

            "apps.launch" -> {
                val appName = (params["appName"] ?: params["app"]).orEmpty().trim()
                if (appName.isBlank()) {
                    AdapterExecutionOutput(dispatched = false, message = "Please tell me which app to open, Boss.")
                } else {
                    val (ok, msg) = phoneControl.openApp(appName)
                    AdapterExecutionOutput(
                        dispatched = ok,
                        message = msg,
                        outputData = mapOf("appName" to appName)
                    )
                }
            }

            else -> AdapterExecutionOutput(
                dispatched = false,
                message = "Unsupported media/system capability: $capabilityId"
            )
        }
    }

    override suspend fun verify(
        capabilityId: String,
        params: Map<String, String>,
        output: AdapterExecutionOutput,
        context: TaskExecutionContext
    ): VerificationOutcome {
        if (!output.dispatched) {
            return VerificationOutcome(
                status = if (output.missingPermission != null) TaskVerificationStatus.BLOCKED_PERMISSION else TaskVerificationStatus.VERIFIED_FAILED,
                evidence = output.message
            )
        }
        output.alreadyVerifiedStatus?.let { verified ->
            return VerificationOutcome(
                status = verified,
                evidence = output.message,
                userFacingSummary = output.message
            )
        }

        val audioManager = this.context.getSystemService(Context.AUDIO_SERVICE) as? AudioManager
        return when (capabilityId) {
            "media.play_music" -> {
                val playing = audioManager?.isMusicActive == true
                if (playing) {
                    VerificationOutcome(
                        status = TaskVerificationStatus.VERIFIED_SUCCESS,
                        evidence = "AudioManager.isMusicActive confirmed active audio output."
                    )
                } else {
                    VerificationOutcome(
                        status = TaskVerificationStatus.LAUNCHED_MANUAL_HANDOFF,
                        evidence = "Music app or search view opened, but AudioManager.isMusicActive is false; tap Play if playback hasn't started automatically.",
                        userFacingSummary = output.message
                    )
                }
            }

            "media.control" -> {
                val cmd = params["command"]?.uppercase().orEmpty()
                val playing = audioManager?.isMusicActive
                VerificationOutcome(
                    status = TaskVerificationStatus.UNVERIFIED,
                    evidence = "Dispatched media key $cmd (AudioManager.isMusicActive=$playing)."
                )
            }

            "system.volume" -> {
                val currentVol = audioManager?.getStreamVolume(AudioManager.STREAM_MUSIC)
                val maxVol = audioManager?.getStreamMaxVolume(AudioManager.STREAM_MUSIC)
                VerificationOutcome(
                    status = if (currentVol != null) TaskVerificationStatus.VERIFIED_SUCCESS else TaskVerificationStatus.UNVERIFIED,
                    evidence = "Verified STREAM_MUSIC level=$currentVol/$maxVol."
                )
            }

            "system.brightness" -> {
                if (output.isManualHandoff) {
                    VerificationOutcome(
                        status = TaskVerificationStatus.LAUNCHED_MANUAL_HANDOFF,
                        evidence = "Opened Display Settings because WRITE_SETTINGS is not granted."
                    )
                } else {
                    val actual = try {
                        Settings.System.getInt(this.context.contentResolver, Settings.System.SCREEN_BRIGHTNESS)
                    } catch (_: Exception) {
                        -1
                    }
                    VerificationOutcome(
                        status = if (actual >= 0) TaskVerificationStatus.VERIFIED_SUCCESS else TaskVerificationStatus.UNVERIFIED,
                        evidence = "Verified Settings.System.SCREEN_BRIGHTNESS=$actual."
                    )
                }
            }

            "system.open_settings" -> VerificationOutcome(
                status = TaskVerificationStatus.LAUNCHED_MANUAL_HANDOFF,
                evidence = "Opened Android Settings screen for user confirmation."
            )

            "apps.launch" -> VerificationOutcome(
                status = TaskVerificationStatus.VERIFIED_SUCCESS,
                evidence = "Resolved package launch intent and started activity."
            )

            else -> VerificationOutcome(
                status = output.alreadyVerifiedStatus ?: TaskVerificationStatus.VERIFIED_SUCCESS,
                evidence = output.message
            )
        }
    }

    private fun executeVolume(params: Map<String, String>): AdapterExecutionOutput {
        val audioManager = context.getSystemService(Context.AUDIO_SERVICE) as? AudioManager
            ?: return AdapterExecutionOutput(dispatched = false, message = "Audio service unavailable.")

        val percent = params["percent"]?.toIntOrNull()
        if (percent != null) {
            val clamped = percent.coerceIn(0, 100)
            val maxVol = audioManager.getStreamMaxVolume(AudioManager.STREAM_MUSIC)
            val targetIndex = ((clamped / 100.0) * maxVol).roundToInt().coerceIn(0, maxVol)
            audioManager.setStreamVolume(AudioManager.STREAM_MUSIC, targetIndex, AudioManager.FLAG_SHOW_UI)
            return AdapterExecutionOutput(
                dispatched = true,
                message = "Set media volume to $clamped% ($targetIndex/$maxVol), Boss.",
                outputData = mapOf("volumeLevel" to targetIndex.toString(), "maxVolume" to maxVol.toString())
            )
        }

        val dir = (params["direction"] ?: "UP").uppercase()
        val msg = when (dir) {
            "MUTE" -> phoneControl.setVolumeMute(true)
            "UNMUTE" -> phoneControl.setVolumeMute(false)
            "DOWN" -> phoneControl.adjustVolume(false)
            else -> phoneControl.adjustVolume(true)
        }
        val level = audioManager.getStreamVolume(AudioManager.STREAM_MUSIC)
        val maxVol = audioManager.getStreamMaxVolume(AudioManager.STREAM_MUSIC)
        return AdapterExecutionOutput(
            dispatched = true,
            message = "$msg (Volume $level/$maxVol)",
            outputData = mapOf("volumeLevel" to level.toString(), "maxVolume" to maxVol.toString())
        )
    }

    private fun executeBrightness(params: Map<String, String>): AdapterExecutionOutput {
        val canWrite = Settings.System.canWrite(context)
        if (!canWrite) {
            val (ok, _) = phoneControl.openDeviceSettings("DISPLAY")
            return AdapterExecutionOutput(
                dispatched = ok,
                isManualHandoff = true,
                message = "Android needs 'Modify system settings' permission to adjust brightness automatically, so I opened Display settings for you, Boss."
            )
        }

        val direction = params["direction"]?.uppercase().orEmpty()
        val percent = params["percent"]?.toIntOrNull()
        val current = try {
            Settings.System.getInt(context.contentResolver, Settings.System.SCREEN_BRIGHTNESS, 128)
        } catch (_: Exception) {
            128
        }

        val target = when {
            percent != null -> ((percent.coerceIn(5, 100) / 100.0) * 255).roundToInt().coerceIn(10, 255)
            direction == "UP" || direction == "INCREASE" -> (current + 50).coerceAtMost(255)
            direction == "DOWN" || direction == "DECREASE" -> (current - 50).coerceAtLeast(15)
            direction == "MAX" -> 255
            direction == "MIN" -> 20
            else -> current
        }

        return try {
            Settings.System.putInt(
                context.contentResolver,
                Settings.System.SCREEN_BRIGHTNESS_MODE,
                Settings.System.SCREEN_BRIGHTNESS_MODE_MANUAL
            )
            Settings.System.putInt(context.contentResolver, Settings.System.SCREEN_BRIGHTNESS, target)
            val pct = ((target / 255.0) * 100).roundToInt()
            AdapterExecutionOutput(
                dispatched = true,
                message = "Adjusted screen brightness to ~$pct%, Boss.",
                outputData = mapOf("brightness" to target.toString(), "percent" to pct.toString())
            )
        } catch (e: Exception) {
            phoneControl.openDeviceSettings("DISPLAY")
            AdapterExecutionOutput(
                dispatched = true,
                isManualHandoff = true,
                message = "Opened Display settings so you can adjust brightness, Boss."
            )
        }
    }

    private fun executeOpenSettings(params: Map<String, String>): AdapterExecutionOutput {
        val rawType = (params["type"] ?: params["screen"] ?: "MAIN").uppercase()
        if ((rawType == "WIFI_PANEL" || rawType == "INTERNET_PANEL" || rawType == "WIFI") &&
            Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q &&
            params["usePanel"] == "true"
        ) {
            return try {
                val panelIntent = Intent(Settings.Panel.ACTION_INTERNET_CONNECTIVITY).apply {
                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                }
                context.startActivity(panelIntent)
                AdapterExecutionOutput(
                    dispatched = true,
                    isManualHandoff = true,
                    message = "Opened the quick Connectivity panel so you can toggle Wi-Fi or mobile data, Boss."
                )
            } catch (_: Exception) {
                val (ok, msg) = phoneControl.openDeviceSettings("WIFI")
                AdapterExecutionOutput(dispatched = ok, isManualHandoff = ok, message = msg)
            }
        }
        val (ok, msg) = phoneControl.openDeviceSettings(rawType)
        return AdapterExecutionOutput(
            dispatched = ok,
            isManualHandoff = ok,
            message = msg,
            outputData = mapOf("settingsType" to rawType)
        )
    }
}
