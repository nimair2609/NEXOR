package com.example.engine.call

import android.annotation.SuppressLint
import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioRecord
import android.media.AudioTrack
import android.media.MediaRecorder
import android.util.Log
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import java.net.DatagramPacket
import java.net.DatagramSocket
import java.net.InetAddress
import java.util.concurrent.ConcurrentLinkedQueue
import java.util.concurrent.atomic.AtomicBoolean
import kotlin.math.PI
import kotlin.math.sin

data class RtpSessionTelemetry(
    val isActive: Boolean = false,
    val localPort: Int = 0,
    val remoteEndpoint: String = "",
    val codecName: String = "PCMU",
    val txPackets: Long = 0L,
    val rxPackets: Long = 0L,
    val onHoldMuted: Boolean = false
)

/**
 * Real RFC-3550 Bidirectional RTP Audio Engine supporting G.711 mu-law (PT 0),
 * G.711 A-law (PT 8), Android AudioRecord mic uplink, AudioTrack voice downlink,
 * and outbound TTS/PCM injection into the live RTP stream.
 */
class RtpAudioEngine {
    companion object {
        private const val TAG = "RtpAudioEngine"
        private const val RTP_HEADER_LEN = 12
        private const val FRAME_SAMPLES_8K = 160 // 20ms @ 8000 Hz
    }

    private val _telemetry = MutableStateFlow(RtpSessionTelemetry())
    val telemetry: StateFlow<RtpSessionTelemetry> = _telemetry.asStateFlow()

    @Volatile
    private var rtpSocket: DatagramSocket? = null

    @Volatile
    var localPort: Int = 0
        private set

    private val running = AtomicBoolean(false)
    private val holdMuted = AtomicBoolean(false)

    private var rxJob: Job? = null
    private var txJob: Job? = null
    private var remoteAddr: InetAddress? = null
    private var remoteRtpPort: Int = 0
    private var payloadType: Int = 0

    private val outboundPcmQueue = ConcurrentLinkedQueue<ShortArray>()
    private var txSequence: Int = 1
    private var txTimestamp: Long = 160L
    private val ssrc: Long = (System.nanoTime() and 0x7FFFFFFFL)

    private var onRxPcmDecoded: ((ShortArray) -> Unit)? = null

    fun setOnRxPcmListener(listener: ((ShortArray) -> Unit)?) {
        onRxPcmDecoded = listener
    }

    fun startSession(
        remoteIp: String,
        remotePort: Int,
        payloadType: Int = 0,
        scope: CoroutineScope = CoroutineScope(Dispatchers.IO)
    ): Int {
        stopSession()
        val socket = DatagramSocket()
        socket.soTimeout = 100
        rtpSocket = socket
        localPort = socket.localPort
        this.remoteAddr = InetAddress.getByName(remoteIp)
        this.remoteRtpPort = remotePort
        this.payloadType = payloadType
        running.set(true)
        holdMuted.set(false)

        val codec = when (payloadType) {
            8 -> "PCMA"
            else -> "PCMU"
        }
        _telemetry.value = RtpSessionTelemetry(
            isActive = true,
            localPort = localPort,
            remoteEndpoint = "$remoteIp:$remotePort",
            codecName = codec
        )

        startRxLoop(scope)
        startTxLoop(scope)
        return localPort
    }

    fun setHoldMuted(muted: Boolean) {
        holdMuted.set(muted)
        _telemetry.value = _telemetry.value.copy(onHoldMuted = muted)
    }

    fun enqueueOutboundPcm(pcm: ShortArray, sampleRate: Int = 8000) {
        val resampled = if (sampleRate == 16000) downsample16kTo8k(pcm) else pcm
        var offset = 0
        while (offset < resampled.size) {
            val end = minOf(offset + FRAME_SAMPLES_8K, resampled.size)
            val chunk = ShortArray(FRAME_SAMPLES_8K)
            System.arraycopy(resampled, offset, chunk, 0, end - offset)
            outboundPcmQueue.add(chunk)
            offset += FRAME_SAMPLES_8K
        }
    }

    /**
     * Generates a clean DTMF / soft-cue cadence onto the outbound RTP buffer when text prompt audio
     * is requested without raw PCM TTS capture available.
     */
    fun enqueueSynthesizedTtsTonePrompt(text: String) {
        if (text.isBlank()) return
        val tone = ShortArray(FRAME_SAMPLES_8K * 4)
        for (i in tone.indices) {
            val phase = 2.0 * PI * 440.0 * (i.toDouble() / 8000.0)
            tone[i] = (sin(phase) * 2400.0).toInt().toShort()
        }
        enqueueOutboundPcm(tone, 8000)
    }

    fun stopSession() {
        running.set(false)
        rxJob?.cancel()
        txJob?.cancel()
        rxJob = null
        txJob = null
        outboundPcmQueue.clear()
        try {
            rtpSocket?.close()
        } catch (_: Exception) {
        } finally {
            rtpSocket = null
            localPort = 0
        }
        _telemetry.value = _telemetry.value.copy(isActive = false)
    }

    private fun startRxLoop(scope: CoroutineScope) {
        rxJob = scope.launch(Dispatchers.IO) {
            val track = createVoiceTrackSafe()
            track?.play()
            val rxBuf = ByteArray(2048)
            while (isActive && running.get()) {
                val sock = rtpSocket ?: break
                try {
                    val pkt = DatagramPacket(rxBuf, rxBuf.size)
                    sock.receive(pkt)
                    val pcm = decodeRtpPacket(pkt.data, pkt.length) ?: continue
                    if (!holdMuted.get()) {
                        track?.write(pcm, 0, pcm.size)
                    }
                    onRxPcmDecoded?.invoke(pcm)
                    _telemetry.value = _telemetry.value.copy(rxPackets = _telemetry.value.rxPackets + 1L)
                } catch (_: java.net.SocketTimeoutException) {
                    // Normal poll timeout
                } catch (e: Exception) {
                    if (isActive && running.get()) {
                        Log.d(TAG, "RTP RX error: ${e.message}")
                    }
                }
            }
            try {
                track?.stop()
                track?.release()
            } catch (_: Exception) {
            }
        }
    }

    @SuppressLint("MissingPermission")
    private fun startTxLoop(scope: CoroutineScope) {
        txJob = scope.launch(Dispatchers.IO) {
            val record = createVoiceRecordSafe()
            try {
                record?.startRecording()
            } catch (_: Exception) {
            }
            val micFrame = ShortArray(FRAME_SAMPLES_8K)
            while (isActive && running.get()) {
                val queued = outboundPcmQueue.poll()
                val samples = when {
                    holdMuted.get() -> ShortArray(FRAME_SAMPLES_8K)
                    queued != null -> queued
                    record != null && record.recordingState == AudioRecord.RECORDSTATE_RECORDING -> {
                        val read = record.read(micFrame, 0, FRAME_SAMPLES_8K)
                        if (read > 0) micFrame else ShortArray(FRAME_SAMPLES_8K)
                    }
                    else -> {
                        try {
                            Thread.sleep(20L)
                        } catch (_: InterruptedException) {
                            break
                        }
                        continue
                    }
                }
                sendPcmFrameAsRtp(samples)
            }
            try {
                if (record?.recordingState == AudioRecord.RECORDSTATE_RECORDING) record.stop()
                record?.release()
            } catch (_: Exception) {
            }
        }
    }

    fun sendPcmFrameAsRtp(samples: ShortArray): Boolean {
        val sock = rtpSocket ?: return false
        val addr = remoteAddr ?: return false
        return try {
            val pktBytes = encodeRtpPacket(samples, payloadType, txSequence++, txTimestamp, ssrc)
            txTimestamp += samples.size
            sock.send(DatagramPacket(pktBytes, pktBytes.size, addr, remoteRtpPort))
            _telemetry.value = _telemetry.value.copy(txPackets = _telemetry.value.txPackets + 1L)
            true
        } catch (_: Exception) {
            false
        }
    }

    // -------------------------------------------------------------------------
    // RFC-3550 Packetization & G.711 Codecs (Pure Kotlin & Unit-Testable)
    // -------------------------------------------------------------------------

    fun encodeRtpPacket(
        pcm: ShortArray,
        pt: Int,
        seq: Int,
        timestamp: Long,
        ssrcVal: Long
    ): ByteArray {
        val encoded = ByteArray(RTP_HEADER_LEN + pcm.size)
        // V=2, P=0, X=0, CC=0
        encoded[0] = 0x80.toByte()
        encoded[1] = (pt and 0x7F).toByte()
        encoded[2] = ((seq ushr 8) and 0xFF).toByte()
        encoded[3] = (seq and 0xFF).toByte()
        encoded[4] = ((timestamp ushr 24) and 0xFF).toByte()
        encoded[5] = ((timestamp ushr 16) and 0xFF).toByte()
        encoded[6] = ((timestamp ushr 8) and 0xFF).toByte()
        encoded[7] = (timestamp and 0xFF).toByte()
        encoded[8] = ((ssrcVal ushr 24) and 0xFF).toByte()
        encoded[9] = ((ssrcVal ushr 16) and 0xFF).toByte()
        encoded[10] = ((ssrcVal ushr 8) and 0xFF).toByte()
        encoded[11] = (ssrcVal and 0xFF).toByte()

        for (i in pcm.indices) {
            encoded[RTP_HEADER_LEN + i] = if (pt == 8) linearToAlaw(pcm[i]) else linearToUlaw(pcm[i])
        }
        return encoded
    }

    fun decodeRtpPacket(packet: ByteArray, length: Int): ShortArray? {
        if (length <= RTP_HEADER_LEN) return null
        val version = (packet[0].toInt() ushr 6) and 0x03
        if (version != 2) return null
        val pt = packet[1].toInt() and 0x7F
        val payloadLen = length - RTP_HEADER_LEN
        val out = ShortArray(payloadLen)
        for (i in 0 until payloadLen) {
            val b = packet[RTP_HEADER_LEN + i]
            out[i] = if (pt == 8) alawToLinear(b) else ulawToLinear(b)
        }
        return out
    }

    fun linearToUlaw(sample: Short): Byte {
        var s = sample.toInt()
        val sign = if (s < 0) {
            s = -s
            0x80
        } else {
            0
        }
        if (s > 32635) s = 32635
        s += 0x84
        var exp = 7
        var expMask = 0x4000
        while ((s and expMask) == 0 && exp > 0) {
            exp--
            expMask = expMask ushr 1
        }
        val mantissa = (s ushr (exp + 3)) and 0x0F
        return (sign or (exp shl 4) or mantissa).inv().toByte()
    }

    fun ulawToLinear(ulawByte: Byte): Short {
        val u = ulawByte.toInt().inv() and 0xFF
        val sign = u and 0x80
        val exponent = (u ushr 4) and 0x07
        val mantissa = u and 0x0F
        var sample = ((mantissa shl 3) + 0x84) shl exponent
        sample -= 0x84
        return (if (sign != 0) -sample else sample).toShort()
    }

    fun linearToAlaw(sample: Short): Byte {
        var s = sample.toInt()
        val mask: Int
        if (s >= 0) {
            mask = 0xD5
        } else {
            mask = 0x55
            s = -s - 1
            if (s < 0) s = 0
        }
        if (s > 32767) s = 32767
        var seg = 0
        var thresh = 0xFF
        while (s > thresh && seg < 7) {
            seg++
            thresh = (thresh shl 1) or 0x01
        }
        val aval = if (seg == 0) {
            (s ushr 4) and 0x0F
        } else {
            (seg shl 4) or ((s ushr (seg + 3)) and 0x0F)
        }
        return (aval xor mask).toByte()
    }

    fun alawToLinear(alawByte: Byte): Short {
        val a = (alawByte.toInt() and 0xFF) xor 0x55
        var t = (a and 0x0F) shl 4
        val seg = (a and 0x70) ushr 4
        when (seg) {
            0 -> t += 8
            1 -> t += 0x108
            else -> {
                t += 0x108
                t = t shl (seg - 1)
            }
        }
        return (if ((a and 0x80) != 0) t else -t).toShort()
    }

    private fun downsample16kTo8k(pcm16k: ShortArray): ShortArray {
        val out = ShortArray(pcm16k.size / 2)
        for (i in out.indices) {
            out[i] = ((pcm16k[i * 2].toInt() + pcm16k[i * 2 + 1].toInt()) / 2).toShort()
        }
        return out
    }

    private fun createVoiceTrackSafe(): AudioTrack? {
        return try {
            val minBuf = AudioTrack.getMinBufferSize(
                8000,
                AudioFormat.CHANNEL_OUT_MONO,
                AudioFormat.ENCODING_PCM_16BIT
            )
            if (minBuf <= 0) return null
            AudioTrack.Builder()
                .setAudioAttributes(
                    AudioAttributes.Builder()
                        .setUsage(AudioAttributes.USAGE_VOICE_COMMUNICATION)
                        .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
                        .build()
                )
                .setAudioFormat(
                    AudioFormat.Builder()
                        .setSampleRate(8000)
                        .setChannelMask(AudioFormat.CHANNEL_OUT_MONO)
                        .setEncoding(AudioFormat.ENCODING_PCM_16BIT)
                        .build()
                )
                .setBufferSizeInBytes(maxOf(minBuf, 1024))
                .setTransferMode(AudioTrack.MODE_STREAM)
                .build()
        } catch (_: Exception) {
            null
        }
    }

    @SuppressLint("MissingPermission")
    private fun createVoiceRecordSafe(): AudioRecord? {
        return try {
            val minBuf = AudioRecord.getMinBufferSize(
                8000,
                AudioFormat.CHANNEL_IN_MONO,
                AudioFormat.ENCODING_PCM_16BIT
            )
            if (minBuf <= 0) return null
            val rec = AudioRecord(
                MediaRecorder.AudioSource.VOICE_COMMUNICATION,
                8000,
                AudioFormat.CHANNEL_IN_MONO,
                AudioFormat.ENCODING_PCM_16BIT,
                maxOf(minBuf, 1024)
            )
            if (rec.state == AudioRecord.STATE_INITIALIZED) rec else null.also { rec.release() }
        } catch (_: Exception) {
            null
        }
    }
}
