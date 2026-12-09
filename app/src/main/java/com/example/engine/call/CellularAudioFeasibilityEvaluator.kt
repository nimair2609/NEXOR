package com.example.engine.call

import android.content.Context
import android.content.pm.PackageManager
import android.media.AudioManager
import android.media.MediaRecorder
import android.os.Build
import android.telecom.TelecomManager
import androidx.core.content.ContextCompat

enum class CellularAudioSupportStatus {
    SUPPORTED,
    PARTIAL_SIGNALING_ONLY,
    BLOCKED
}

data class CapabilityProbeResult(
    val title: String,
    val status: CellularAudioSupportStatus,
    val detail: String
)

data class CellularAudioFeasibilityReport(
    val overallTwoWayAiStatus: CellularAudioSupportStatus,
    val canReceiveCallerAudio: Boolean,
    val canInjectAiAudioToCaller: Boolean,
    val supportsTelecomSignalingAndRouting: Boolean,
    val supportsBluetoothAndSpeakerRouting: Boolean,
    val hasCaptureAudioOutputPermission: Boolean,
    val hasRecordAudioPermission: Boolean,
    val hasCallEndpointApi: Boolean,
    val deviceLabel: String,
    val receiveCallerProbe: CapabilityProbeResult,
    val sendAiSpeechProbe: CapabilityProbeResult,
    val simultaneousTwoWayProbe: CapabilityProbeResult,
    val speakerAndBluetoothProbe: CapabilityProbeResult,
    val summaryMessage: String
) {
    fun canRunTwoWayAiCall(): Boolean =
        canReceiveCallerAudio &&
            canInjectAiAudioToCaller &&
            overallTwoWayAiStatus == CellularAudioSupportStatus.SUPPORTED
}

/**
 * Honest runtime evaluator for Android SIM/cellular audio capabilities.
 *
 * Facts enforced by Android platform architecture (including OPPO CPH2667 ColorOS):
 * 1. Holding RoleManager.ROLE_DIALER + InCallService gives full Telecom call signaling,
 *    answer/reject/hold/disconnect, mute, and audio-route control (earpiece/speaker/Bluetooth).
 * 2. Capturing cellular downlink voice (MediaRecorder.AudioSource.VOICE_DOWNLINK / VOICE_CALL)
 *    requires android.permission.CAPTURE_AUDIO_OUTPUT (signature|privileged system permission),
 *    which standard third-party/dialer APKs cannot obtain on unrooted Android devices.
 * 3. Android provides NO public Telecom, AudioTrack, or AudioManager API for a third-party dialer
 *    to inject PCM/TTS audio directly into the cellular carrier uplink TX path.
 * 4. Acoustic speakerphone bleed into the local mic is suppressed by hardware AEC, fails completely
 *    on earpiece and Bluetooth routes, and is never substituted as a fake cellular AI voice path.
 */
class CellularAudioFeasibilityEvaluator(
    private val context: Context,
    private val permissionChecker: (String) -> Boolean = { permission ->
        ContextCompat.checkSelfPermission(context, permission) == PackageManager.PERMISSION_GRANTED
    },
    private val sdkInt: Int = Build.VERSION.SDK_INT
) {
    companion object {
        const val PERMISSION_CAPTURE_AUDIO_OUTPUT = "android.permission.CAPTURE_AUDIO_OUTPUT"
    }

    fun evaluate(): CellularAudioFeasibilityReport {
        val hasCaptureOutput = permissionChecker(PERMISSION_CAPTURE_AUDIO_OUTPUT)
        val hasRecordAudio = permissionChecker(android.Manifest.permission.RECORD_AUDIO)
        val hasCallEndpoint = sdkInt >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE

        val audioManager = context.getSystemService(Context.AUDIO_SERVICE) as? AudioManager
        val telecomManager = context.getSystemService(Context.TELECOM_SERVICE) as? TelecomManager
        val telecomAvailable = telecomManager != null
        val audioManagerAvailable = audioManager != null

        // Downlink caller audio capture requires system/privileged CAPTURE_AUDIO_OUTPUT
        val canReceiveDownlink = hasCaptureOutput

        // Even with CAPTURE_AUDIO_OUTPUT, standard Android SDK exposes no public API to inject
        // third-party PCM directly into cellular telephony uplink TX DSP without VoIP or OEM HAL.
        val canInjectUplink = false

        val receiveProbe = CapabilityProbeResult(
            title = "Receive Caller Voice (Downlink PCM)",
            status = if (canReceiveDownlink) CellularAudioSupportStatus.SUPPORTED else CellularAudioSupportStatus.BLOCKED,
            detail = if (canReceiveDownlink) {
                "CAPTURE_AUDIO_OUTPUT granted."
            } else {
                "BLOCKED: AudioSource.VOICE_DOWNLINK / VOICE_CALL requires system-privileged android.permission.CAPTURE_AUDIO_OUTPUT, unavailable to standard apps on Android ${Build.VERSION.RELEASE} / OPPO CPH2667."
            }
        )

        val sendProbe = CapabilityProbeResult(
            title = "Send AI Speech to Caller (Uplink TX)",
            status = CellularAudioSupportStatus.BLOCKED,
            detail = "BLOCKED: Android Telecom & AudioTrack expose no public API to inject synthesized TTS/PCM into cellular telephony uplink TX. Acoustic speakerphone bleed is unreliable and disabled."
        )

        val simultaneousProbe = CapabilityProbeResult(
            title = "Simultaneous Two-Way SIM Audio + Earpiece/BT Isolation",
            status = CellularAudioSupportStatus.BLOCKED,
            detail = "BLOCKED: Without OEM/system telephony media DSP access, isolated two-way AI conversation cannot run over carrier SIM calls on earpiece, speaker, or Bluetooth."
        )

        val routingProbe = CapabilityProbeResult(
            title = "Telecom Call Signaling & Audio Route Switching",
            status = if (telecomAvailable && audioManagerAvailable) {
                CellularAudioSupportStatus.SUPPORTED
            } else {
                CellularAudioSupportStatus.PARTIAL_SIGNALING_ONLY
            },
            detail = if (telecomAvailable) {
                "SUPPORTED via RoleManager.ROLE_DIALER + InCallService (Answer, Reject, Hold, Mute, Earpiece, Speaker, Bluetooth${if (hasCallEndpoint) ", CallEndpoint API 34+" else ""})."
            } else {
                "TelecomManager service unavailable in current environment."
            }
        )

        val manufacturer = Build.MANUFACTURER.orEmpty().trim()
        val model = Build.MODEL.orEmpty().trim()
        val deviceLabel = "$manufacturer $model (Android ${Build.VERSION.RELEASE} • API $sdkInt)".trim()

        val summary = "Telecom Default Dialer & call controls are supported, but two-way AI SIM voice conversation is BLOCKED by Android platform restrictions (no public VOICE_DOWNLINK capture or VOICE_UPLINK PCM injection on stock Android / OPPO CPH2667)."

        return CellularAudioFeasibilityReport(
            overallTwoWayAiStatus = if (canReceiveDownlink && canInjectUplink) {
                CellularAudioSupportStatus.SUPPORTED
            } else {
                CellularAudioSupportStatus.BLOCKED
            },
            canReceiveCallerAudio = canReceiveDownlink,
            canInjectAiAudioToCaller = canInjectUplink,
            supportsTelecomSignalingAndRouting = telecomAvailable,
            supportsBluetoothAndSpeakerRouting = audioManagerAvailable && telecomAvailable,
            hasCaptureAudioOutputPermission = hasCaptureOutput,
            hasRecordAudioPermission = hasRecordAudio,
            hasCallEndpointApi = hasCallEndpoint,
            deviceLabel = deviceLabel,
            receiveCallerProbe = receiveProbe,
            sendAiSpeechProbe = sendProbe,
            simultaneousTwoWayProbe = simultaneousProbe,
            speakerAndBluetoothProbe = routingProbe,
            summaryMessage = summary
        )
    }

    /**
     * Documents why standard MediaRecorder sources are insufficient for two-way SIM call audio.
     */
    fun getUnavailableTelecomAudioSourceNotes(): List<String> = listOf(
        "AudioSource.VOICE_CALL (${MediaRecorder.AudioSource.VOICE_CALL}): Requires privileged CAPTURE_AUDIO_OUTPUT.",
        "AudioSource.VOICE_DOWNLINK (${MediaRecorder.AudioSource.VOICE_DOWNLINK}): Requires privileged CAPTURE_AUDIO_OUTPUT.",
        "AudioSource.VOICE_UPLINK (${MediaRecorder.AudioSource.VOICE_UPLINK}): Requires privileged CAPTURE_AUDIO_OUTPUT; only captures local mic in VoIP/carrier HAL.",
        "AudioSource.VOICE_COMMUNICATION (${MediaRecorder.AudioSource.VOICE_COMMUNICATION}): Local microphone with AEC only; does not capture remote SIM caller voice."
    )
}
