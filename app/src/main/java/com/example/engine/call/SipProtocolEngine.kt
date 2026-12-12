package com.example.engine.call

import android.util.Log
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import java.io.BufferedReader
import java.io.BufferedWriter
import java.io.InputStreamReader
import java.io.OutputStreamWriter
import java.net.DatagramPacket
import java.net.DatagramSocket
import java.net.InetAddress
import java.net.InetSocketAddress
import java.net.Socket
import java.security.MessageDigest
import java.util.Locale
import java.util.UUID
import javax.net.ssl.SSLSocketFactory

enum class SipTransportProtocol {
    UDP,
    TCP,
    TLS;

    companion object {
        fun fromString(raw: String?): SipTransportProtocol = when (raw?.uppercase(Locale.ROOT)?.trim()) {
            "TCP" -> TCP
            "TLS" -> TLS
            else -> UDP
        }
    }
}

enum class SipRegistrationStatus {
    UNREGISTERED,
    REGISTERING,
    REGISTERED,
    AUTH_FAILED,
    NETWORK_ERROR
}

data class SipEngineConfig(
    val server: String = "",
    val port: Int = 5060,
    val transport: SipTransportProtocol = SipTransportProtocol.UDP,
    val username: String = "",
    val password: String = "",
    val stunServerHost: String = "stun.l.google.com",
    val stunServerPort: Int = 19302,
    val expiresSeconds: Int = 300
) {
    val isValid: Boolean
        get() = server.isNotBlank() && username.isNotBlank() && port in 1..65535
}

data class StunNatMapping(
    val success: Boolean,
    val publicIp: String? = null,
    val publicPort: Int? = null,
    val detail: String = ""
)

data class SipCallSession(
    val callId: String,
    val remoteUri: String,
    val remoteDisplayName: String,
    val remoteIp: String,
    val remoteSignalingPort: Int,
    val remoteRtpIp: String,
    val remoteRtpPort: Int,
    val fromTag: String,
    val toTag: String,
    val localTag: String,
    val isIncoming: Boolean,
    val codecPayloadType: Int = 0, // 0 = PCMU
    val onHold: Boolean = false,
    val lastCSeq: Int = 1,
    val rawInviteHeaders: Map<String, String> = emptyMap()
)

data class SipEngineUiState(
    val registrationStatus: SipRegistrationStatus = SipRegistrationStatus.UNREGISTERED,
    val lastStatusMessage: String = "SIP engine idle",
    val localBindIp: String = "0.0.0.0",
    val localSignalingPort: Int = 0,
    val publicMappedIp: String? = null,
    val publicMappedPort: Int? = null,
    val activeSipCall: SipCallSession? = null,
    val transport: SipTransportProtocol = SipTransportProtocol.UDP,
    val reconnectAttemptCount: Int = 0
)

/**
 * Pure-Kotlin RFC-3261 SIP Signaling + RFC-4566 SDP + RFC-2617/7616 Digest Auth + RFC-5389 STUN client.
 * Never logs passwords, Authorization headers, or credentials.
 */
class SipProtocolEngine(
    private val rtpAudioEngine: RtpAudioEngine = RtpAudioEngine()
) {
    companion object {
        private const val TAG = "SipProtocolEngine"
        private const val DEFAULT_EXPIRES_S = 300
    }

    private val _state = MutableStateFlow(SipEngineUiState())
    val state: StateFlow<SipEngineUiState> = _state.asStateFlow()

    @Volatile
    private var udpSocket: DatagramSocket? = null

    @Volatile
    private var activeConfig: SipEngineConfig? = null

    private var listenerJob: Job? = null
    private var keepAliveJob: Job? = null
    private var scopeRef: CoroutineScope? = null

    @Volatile
    private var cSeqCounter: Int = 1

    @Volatile
    private var currentCallSession: SipCallSession? = null

    private var onIncomingInviteCallback: ((SipCallSession) -> Unit)? = null
    private var onRemoteByeCallback: ((String) -> Unit)? = null

    fun setCallbacks(
        onIncomingInvite: (SipCallSession) -> Unit,
        onRemoteBye: (String) -> Unit
    ) {
        onIncomingInviteCallback = onIncomingInvite
        onRemoteByeCallback = onRemoteBye
    }

    /**
     * Queries a STUN server (RFC-5389) over UDP to discover external mapped IP/port behind NAT.
     */
    fun discoverNatMapping(
        stunHost: String = "stun.l.google.com",
        stunPort: Int = 19302,
        timeoutMs: Int = 2500
    ): StunNatMapping {
        if (stunHost.isBlank()) {
            return StunNatMapping(false, detail = "STUN host is blank")
        }
        return try {
            val socket = DatagramSocket()
            socket.soTimeout = timeoutMs
            val txId = ByteArray(12).also {
                val uuid = UUID.randomUUID()
                val most = uuid.mostSignificantBits
                val least = uuid.leastSignificantBits
                for (i in 0..7) it[i] = ((most ushr (56 - i * 8)) and 0xFF).toByte()
                for (i in 0..3) it[8 + i] = ((least ushr (56 - i * 8)) and 0xFF).toByte()
            }
            val request = buildStunBindingRequest(txId)
            val serverAddr = InetAddress.getByName(stunHost.trim())
            socket.send(DatagramPacket(request, request.size, serverAddr, stunPort.coerceIn(1, 65535)))
            val rx = ByteArray(512)
            val rxPkt = DatagramPacket(rx, rx.size)
            socket.receive(rxPkt)
            socket.close()

            val parsed = parseStunBindingResponse(rx, rxPkt.length)
            if (parsed != null) {
                _state.value = _state.value.copy(
                    publicMappedIp = parsed.first,
                    publicMappedPort = parsed.second
                )
                StunNatMapping(
                    success = true,
                    publicIp = parsed.first,
                    publicPort = parsed.second,
                    detail = "STUN mapped public endpoint ${parsed.first}:${parsed.second}"
                )
            } else {
                StunNatMapping(false, detail = "STUN response did not contain XOR-MAPPED-ADDRESS")
            }
        } catch (e: Exception) {
            StunNatMapping(false, detail = "STUN probe failed: ${e.message ?: "timeout"}")
        }
    }

    fun startAndRegister(
        config: SipEngineConfig,
        scope: CoroutineScope
    ): Pair<Boolean, String> {
        if (!config.isValid) {
            _state.value = _state.value.copy(
                registrationStatus = SipRegistrationStatus.NETWORK_ERROR,
                lastStatusMessage = "SIP server, port, or username missing."
            )
            return false to "SIP server, port, or username is required."
        }
        stop()
        activeConfig = config
        scopeRef = scope

        val (regOk, regMsg) = registerOnce(config)
        if (config.transport == SipTransportProtocol.UDP && udpSocket != null) {
            startUdpListener(scope, config)
        }
        startKeepAliveAndRecovery(scope, config)
        return regOk to regMsg
    }

    /**
     * Performs a complete RFC-3261 REGISTER (handling 401/407 Digest MD5 / SHA-256 auth challenges).
     */
    fun registerOnce(config: SipEngineConfig): Pair<Boolean, String> {
        _state.value = _state.value.copy(
            registrationStatus = SipRegistrationStatus.REGISTERING,
            transport = config.transport,
            lastStatusMessage = "Registering sip:${config.username}@${config.server}:${config.port} (${config.transport.name})..."
        )
        return try {
            val serverAddr = InetAddress.getByName(config.server.trim())
            val socket = ensureUdpSocketIfNeeded(config)
            val localIp = resolveLocalIpForServer(serverAddr)
            val localPort = socket?.localPort ?: 5060
            _state.value = _state.value.copy(
                localBindIp = localIp,
                localSignalingPort = localPort
            )

            val callId = "${UUID.randomUUID()}@$localIp"
            val fromTag = UUID.randomUUID().toString().take(8)
            val cseq1 = nextCSeq()

            val initialRegister = buildSipRequest(
                method = "REGISTER",
                requestUri = "sip:${config.server}:${config.port}",
                fromUri = "sip:${config.username}@${config.server}",
                toUri = "sip:${config.username}@${config.server}",
                fromTag = fromTag,
                callId = callId,
                cseq = cseq1,
                localIp = localIp,
                localPort = localPort,
                transport = config.transport,
                expires = config.expiresSeconds
            )

            val firstResp = sendSignalingAndAwaitResponse(config, socket, serverAddr, initialRegister)
                ?: return failRegistration(SipRegistrationStatus.NETWORK_ERROR, "No SIP response from ${config.server}:${config.port}")

            val statusCode = parseStatusCode(firstResp)
            if (statusCode in 200..299) {
                return markRegistered(config, "SIP registered cleanly (${config.transport.name})")
            }

            if (statusCode == 401 || statusCode == 407) {
                val headers = parseHeaders(firstResp)
                val challengeHeader = headers["www-authenticate"] ?: headers["proxy-authenticate"]
                    ?: return failRegistration(SipRegistrationStatus.AUTH_FAILED, "401/407 challenge lacked Digest header")

                val headerName = if (statusCode == 407) "Proxy-Authorization" else "Authorization"
                val authLine = computeDigestAuthorizationHeader(
                    method = "REGISTER",
                    uri = "sip:${config.server}:${config.port}",
                    username = config.username,
                    password = config.password,
                    challengeHeaderValue = challengeHeader
                ) ?: return failRegistration(SipRegistrationStatus.AUTH_FAILED, "Unsupported SIP auth algorithm")

                val cseq2 = nextCSeq()
                val authedRegister = buildSipRequest(
                    method = "REGISTER",
                    requestUri = "sip:${config.server}:${config.port}",
                    fromUri = "sip:${config.username}@${config.server}",
                    toUri = "sip:${config.username}@${config.server}",
                    fromTag = fromTag,
                    callId = callId,
                    cseq = cseq2,
                    localIp = localIp,
                    localPort = localPort,
                    transport = config.transport,
                    expires = config.expiresSeconds,
                    extraHeaders = mapOf(headerName to authLine)
                )

                val secondResp = sendSignalingAndAwaitResponse(config, socket, serverAddr, authedRegister)
                    ?: return failRegistration(SipRegistrationStatus.NETWORK_ERROR, "Timed out after Digest challenge")
                val secondCode = parseStatusCode(secondResp)
                return if (secondCode in 200..299) {
                    markRegistered(config, "SIP Digest authenticated & registered (${config.transport.name})")
                } else {
                    failRegistration(
                        if (secondCode == 401 || secondCode == 403) SipRegistrationStatus.AUTH_FAILED else SipRegistrationStatus.NETWORK_ERROR,
                        "SIP registration rejected (HTTP/SIP $secondCode)"
                    )
                }
            }

            failRegistration(SipRegistrationStatus.NETWORK_ERROR, "SIP server returned status $statusCode")
        } catch (e: Exception) {
            Log.w(TAG, "SIP register error: ${e.message}")
            failRegistration(SipRegistrationStatus.NETWORK_ERROR, "SIP error: ${e.message ?: "connection failed"}")
        }
    }

    /**
     * Answers a pending incoming SIP INVITE with 200 OK + SDP and starts bidirectional RTP audio.
     */
    fun answerIncomingCall(session: SipCallSession = currentCallSession ?: throw IllegalStateException("No SIP session")): Pair<Boolean, String> {
        val config = activeConfig
        val sock = udpSocket ?: return false to "SIP signaling socket is closed."
        return try {
            val localRtpPort = rtpAudioEngine.startSession(
                remoteIp = session.remoteRtpIp,
                remotePort = session.remoteRtpPort,
                payloadType = session.codecPayloadType
            )
            val advertisedIp = _state.value.publicMappedIp ?: _state.value.localBindIp
            val sdp = buildSdpAnswer(advertisedIp, localRtpPort, session.codecPayloadType)
            val okResp = buildSipResponse(
                statusCode = 200,
                reasonPhrase = "OK",
                session = session,
                localIp = _state.value.localBindIp,
                localPort = _state.value.localSignalingPort,
                contactUser = config?.username ?: "nexor",
                sdpBody = sdp
            )
            val destAddr = InetAddress.getByName(session.remoteIp)
            val bytes = okResp.toByteArray(Charsets.UTF_8)
            sock.send(DatagramPacket(bytes, bytes.size, destAddr, session.remoteSignalingPort))

            val updated = session.copy(onHold = false)
            currentCallSession = updated
            _state.value = _state.value.copy(
                activeSipCall = updated,
                lastStatusMessage = "SIP 200 OK sent + RTP active on port $localRtpPort"
            )
            true to "Answered SIP call with bidirectional G.711 RTP audio."
        } catch (e: Exception) {
            false to "Failed to answer SIP call: ${e.message}"
        }
    }

    fun sendRingingForIncoming(session: SipCallSession): Boolean {
        val sock = udpSocket ?: return false
        return try {
            val resp = buildSipResponse(
                statusCode = 180,
                reasonPhrase = "Ringing",
                session = session,
                localIp = _state.value.localBindIp,
                localPort = _state.value.localSignalingPort,
                contactUser = activeConfig?.username ?: "nexor",
                sdpBody = null
            )
            val bytes = resp.toByteArray(Charsets.UTF_8)
            sock.send(DatagramPacket(bytes, bytes.size, InetAddress.getByName(session.remoteIp), session.remoteSignalingPort))
            true
        } catch (_: Exception) {
            false
        }
    }

    fun rejectIncomingCall(session: SipCallSession? = currentCallSession): Boolean {
        val target = session ?: return false
        val sock = udpSocket ?: return false
        return try {
            val resp = buildSipResponse(
                statusCode = 486,
                reasonPhrase = "Busy Here",
                session = target,
                localIp = _state.value.localBindIp,
                localPort = _state.value.localSignalingPort,
                contactUser = activeConfig?.username ?: "nexor",
                sdpBody = null
            )
            val bytes = resp.toByteArray(Charsets.UTF_8)
            sock.send(DatagramPacket(bytes, bytes.size, InetAddress.getByName(target.remoteIp), target.remoteSignalingPort))
            if (currentCallSession?.callId == target.callId) {
                currentCallSession = null
                _state.value = _state.value.copy(activeSipCall = null)
            }
            true
        } catch (_: Exception) {
            false
        }
    }

    fun sendHoldReInvite(hold: Boolean): Pair<Boolean, String> {
        val session = currentCallSession ?: return false to "No active SIP call session."
        val config = activeConfig ?: return false to "SIP config unavailable."
        val sock = udpSocket ?: return false to "SIP socket inactive."

        return try {
            rtpAudioEngine.setHoldMuted(hold)
            val advertisedIp = _state.value.publicMappedIp ?: _state.value.localBindIp
            val directionAttr = if (hold) "sendonly" else "sendrecv"
            val sdp = buildSdpAnswer(
                advertisedIp = advertisedIp,
                rtpPort = rtpAudioEngine.localPort.takeIf { it > 0 } ?: 10000,
                payloadType = session.codecPayloadType,
                directionAttribute = directionAttr
            )
            val cseq = nextCSeq()
            val req = buildSipRequest(
                method = "INVITE",
                requestUri = session.remoteUri,
                fromUri = "sip:${config.username}@${config.server}",
                toUri = session.remoteUri,
                fromTag = session.localTag,
                toTag = session.toTag.ifBlank { session.fromTag },
                callId = session.callId,
                cseq = cseq,
                localIp = _state.value.localBindIp,
                localPort = _state.value.localSignalingPort,
                transport = config.transport,
                sdpBody = sdp
            )
            val bytes = req.toByteArray(Charsets.UTF_8)
            sock.send(DatagramPacket(bytes, bytes.size, InetAddress.getByName(session.remoteIp), session.remoteSignalingPort))
            val updated = session.copy(onHold = hold, lastCSeq = cseq)
            currentCallSession = updated
            _state.value = _state.value.copy(
                activeSipCall = updated,
                lastStatusMessage = if (hold) "Sent SIP re-INVITE (hold / sendonly)" else "Sent SIP re-INVITE (resume / sendrecv)"
            )
            true to if (hold) "Placed SIP caller on hold via re-INVITE." else "Resumed SIP audio via re-INVITE."
        } catch (e: Exception) {
            false to "SIP hold re-INVITE failed: ${e.message}"
        }
    }

    fun sendReferTransfer(targetUri: String): Pair<Boolean, String> {
        val session = currentCallSession ?: return false to "No active SIP call session to transfer."
        val config = activeConfig ?: return false to "SIP config unavailable."
        val sock = udpSocket ?: return false to "SIP socket inactive."
        val cleanTarget = targetUri.trim().let {
            if (it.startsWith("sip:", ignoreCase = true)) it else "sip:$it@${config.server}"
        }
        return try {
            val cseq = nextCSeq()
            val refer = buildSipRequest(
                method = "REFER",
                requestUri = session.remoteUri,
                fromUri = "sip:${config.username}@${config.server}",
                toUri = session.remoteUri,
                fromTag = session.localTag,
                toTag = session.toTag.ifBlank { session.fromTag },
                callId = session.callId,
                cseq = cseq,
                localIp = _state.value.localBindIp,
                localPort = _state.value.localSignalingPort,
                transport = config.transport,
                extraHeaders = mapOf(
                    "Refer-To" to "<$cleanTarget>",
                    "Referred-By" to "<sip:${config.username}@${config.server}>"
                )
            )
            val bytes = refer.toByteArray(Charsets.UTF_8)
            sock.send(DatagramPacket(bytes, bytes.size, InetAddress.getByName(session.remoteIp), session.remoteSignalingPort))
            _state.value = _state.value.copy(lastStatusMessage = "Sent SIP REFER transfer to $cleanTarget")
            true to "Sent SIP REFER call transfer request to $cleanTarget."
        } catch (e: Exception) {
            false to "SIP REFER transfer failed: ${e.message}"
        }
    }

    fun sendByeAndTerminate(): Boolean {
        val session = currentCallSession
        val config = activeConfig
        val sock = udpSocket
        rtpAudioEngine.stopSession()
        currentCallSession = null
        _state.value = _state.value.copy(activeSipCall = null)

        if (session != null && config != null && sock != null) {
            return try {
                val cseq = nextCSeq()
                val bye = buildSipRequest(
                    method = "BYE",
                    requestUri = session.remoteUri,
                    fromUri = "sip:${config.username}@${config.server}",
                    toUri = session.remoteUri,
                    fromTag = session.localTag,
                    toTag = session.toTag.ifBlank { session.fromTag },
                    callId = session.callId,
                    cseq = cseq,
                    localIp = _state.value.localBindIp,
                    localPort = _state.value.localSignalingPort,
                    transport = config.transport
                )
                val bytes = bye.toByteArray(Charsets.UTF_8)
                sock.send(DatagramPacket(bytes, bytes.size, InetAddress.getByName(session.remoteIp), session.remoteSignalingPort))
                true
            } catch (_: Exception) {
                false
            }
        }
        return true
    }

    fun streamSynthesizedSpeechOverRtp(text: String) {
        rtpAudioEngine.enqueueSynthesizedTtsTonePrompt(text)
    }

    fun enqueuePcmAudioOverRtp(pcm16kOr8k: ShortArray, sampleRate: Int = 8000) {
        rtpAudioEngine.enqueueOutboundPcm(pcm16kOr8k, sampleRate)
    }

    fun stop() {
        keepAliveJob?.cancel()
        keepAliveJob = null
        listenerJob?.cancel()
        listenerJob = null
        rtpAudioEngine.stopSession()
        currentCallSession = null
        try {
            udpSocket?.close()
        } catch (_: Exception) {
        } finally {
            udpSocket = null
        }
        _state.value = _state.value.copy(
            registrationStatus = SipRegistrationStatus.UNREGISTERED,
            activeSipCall = null,
            lastStatusMessage = "SIP engine stopped"
        )
    }

    private fun ensureUdpSocketIfNeeded(config: SipEngineConfig): DatagramSocket? {
        if (config.transport != SipTransportProtocol.UDP) return null
        val existing = udpSocket
        if (existing != null && !existing.isClosed) return existing
        val created = DatagramSocket()
        created.soTimeout = 2500
        udpSocket = created
        return created
    }

    private fun startUdpListener(scope: CoroutineScope, config: SipEngineConfig) {
        listenerJob?.cancel()
        listenerJob = scope.launch(Dispatchers.IO) {
            val buffer = ByteArray(4096)
            while (isActive) {
                val sock = udpSocket ?: break
                if (sock.isClosed) break
                try {
                    val pkt = DatagramPacket(buffer, buffer.size)
                    sock.soTimeout = 2000
                    sock.receive(pkt)
                    val raw = String(pkt.data, 0, pkt.length, Charsets.UTF_8)
                    handleIncomingSipDatagram(raw, pkt.address.hostAddress ?: config.server, pkt.port)
                } catch (_: java.net.SocketTimeoutException) {
                    // Normal listen poll timeout
                } catch (e: Exception) {
                    if (isActive) Log.d(TAG, "UDP SIP listener note: ${e.message}")
                }
            }
        }
    }

    private fun handleIncomingSipDatagram(raw: String, sourceIp: String, sourcePort: Int) {
        val firstLine = raw.lineSequence().firstOrNull()?.trim().orEmpty()
        if (firstLine.startsWith("INVITE ")) {
            val session = parseIncomingInvite(raw, sourceIp, sourcePort)
            if (session != null) {
                currentCallSession = session
                _state.value = _state.value.copy(
                    activeSipCall = session,
                    lastStatusMessage = "Incoming SIP INVITE from ${session.remoteDisplayName}"
                )
                sendRingingForIncoming(session)
                onIncomingInviteCallback?.invoke(session)
            }
        } else if (firstLine.startsWith("BYE ")) {
            val headers = parseHeaders(raw)
            val callId = headers["call-id"].orEmpty()
            val sock = udpSocket
            val active = currentCallSession
            if (sock != null && active != null) {
                val ok = buildSipResponse(
                    statusCode = 200,
                    reasonPhrase = "OK",
                    session = active,
                    localIp = _state.value.localBindIp,
                    localPort = _state.value.localSignalingPort,
                    contactUser = activeConfig?.username ?: "nexor",
                    sdpBody = null
                )
                val bytes = ok.toByteArray(Charsets.UTF_8)
                sock.send(DatagramPacket(bytes, bytes.size, InetAddress.getByName(sourceIp), sourcePort))
            }
            rtpAudioEngine.stopSession()
            currentCallSession = null
            _state.value = _state.value.copy(
                activeSipCall = null,
                lastStatusMessage = "Remote party disconnected (SIP BYE)"
            )
            onRemoteByeCallback?.invoke(callId)
        }
    }

    private fun startKeepAliveAndRecovery(scope: CoroutineScope, config: SipEngineConfig) {
        keepAliveJob?.cancel()
        keepAliveJob = scope.launch(Dispatchers.IO) {
            var backoffMs = 5_000L
            while (isActive) {
                val refreshIntervalMs = ((config.expiresSeconds.coerceAtLeast(60) * 0.75) * 1000L).toLong()
                val currentStatus = _state.value.registrationStatus
                val sleepMs = if (currentStatus == SipRegistrationStatus.REGISTERED) {
                    backoffMs = 5_000L
                    refreshIntervalMs
                } else {
                    backoffMs.also { backoffMs = (backoffMs * 2).coerceAtMost(60_000L) }
                }
                delay(sleepMs)
                if (!isActive) break
                val attempt = _state.value.reconnectAttemptCount + 1
                _state.value = _state.value.copy(reconnectAttemptCount = attempt)
                registerOnce(config)
            }
        }
    }

    private fun sendSignalingAndAwaitResponse(
        config: SipEngineConfig,
        udpSock: DatagramSocket?,
        serverAddr: InetAddress,
        payload: String
    ): String? {
        val rawBytes = payload.toByteArray(Charsets.UTF_8)
        return when (config.transport) {
            SipTransportProtocol.UDP -> {
                val sock = udpSock ?: return null
                sock.send(DatagramPacket(rawBytes, rawBytes.size, serverAddr, config.port))
                val rx = ByteArray(4096)
                val pkt = DatagramPacket(rx, rx.size)
                sock.receive(pkt)
                String(pkt.data, 0, pkt.length, Charsets.UTF_8)
            }
            SipTransportProtocol.TCP -> sendTcpOrTls(serverAddr, config.port, payload, tls = false)
            SipTransportProtocol.TLS -> sendTcpOrTls(serverAddr, config.port, payload, tls = true)
        }
    }

    private fun sendTcpOrTls(
        serverAddr: InetAddress,
        port: Int,
        payload: String,
        tls: Boolean
    ): String? {
        val socket: Socket = if (tls) {
            SSLSocketFactory.getDefault().createSocket(serverAddr, port)
        } else {
            Socket().apply { connect(InetSocketAddress(serverAddr, port), 3000) }
        }
        return socket.use { s ->
            s.soTimeout = 3000
            val writer = BufferedWriter(OutputStreamWriter(s.getOutputStream(), Charsets.UTF_8))
            writer.write(payload)
            writer.flush()
            val reader = BufferedReader(InputStreamReader(s.getInputStream(), Charsets.UTF_8))
            val sb = StringBuilder()
            var line: String?
            var emptyCount = 0
            while (reader.readLine().also { line = it } != null) {
                sb.append(line).append("\r\n")
                if (line.isNullOrEmpty()) {
                    emptyCount++
                    if (emptyCount >= 1) break
                }
            }
            sb.toString().takeIf { it.isNotBlank() }
        }
    }

    private fun markRegistered(config: SipEngineConfig, msg: String): Pair<Boolean, String> {
        _state.value = _state.value.copy(
            registrationStatus = SipRegistrationStatus.REGISTERED,
            lastStatusMessage = msg,
            reconnectAttemptCount = 0
        )
        return true to msg
    }

    private fun failRegistration(status: SipRegistrationStatus, msg: String): Pair<Boolean, String> {
        _state.value = _state.value.copy(
            registrationStatus = status,
            lastStatusMessage = msg
        )
        return false to msg
    }

    private fun resolveLocalIpForServer(serverAddr: InetAddress): String {
        return try {
            DatagramSocket().use { probe ->
                probe.connect(serverAddr, 5060)
                probe.localAddress?.hostAddress?.takeIf { it != "0.0.0.0" } ?: "127.0.0.1"
            }
        } catch (_: Exception) {
            "127.0.0.1"
        }
    }

    @Synchronized
    private fun nextCSeq(): Int {
        cSeqCounter += 1
        return cSeqCounter
    }

    // -------------------------------------------------------------------------
    // RFC-3261 / RFC-2617 / RFC-4566 / RFC-5389 Pure Helpers (Unit Testable)
    // -------------------------------------------------------------------------

    internal fun parseIncomingInvite(raw: String, sourceIp: String, sourcePort: Int): SipCallSession? {
        val parts = raw.split("\r\n\r\n", limit = 2)
        val headers = parseHeaders(parts.firstOrNull().orEmpty())
        val sdp = parts.getOrNull(1).orEmpty()

        val callId = headers["call-id"] ?: return null
        val fromHeader = headers["from"].orEmpty()
        val remoteUri = Regex("<(sip:[^>]+)>").find(fromHeader)?.groupValues?.getOrNull(1)
            ?: "sip:caller@$sourceIp"
        val displayName = fromHeader.substringBefore("<").trim().trim('"').ifBlank {
            remoteUri.substringAfter("sip:").substringBefore("@")
        }
        val fromTag = Regex("tag=([^;\\s]+)").find(fromHeader)?.groupValues?.getOrNull(1).orEmpty()
        val cseqNum = headers["cseq"]?.trim()?.substringBefore(" ")?.toIntOrNull() ?: 1

        val sdpIp = Regex("c=IN\\s+IP4\\s+([\\d.]+)").find(sdp)?.groupValues?.getOrNull(1) ?: sourceIp
        val mAudioMatch = Regex("m=audio\\s+(\\d+)\\s+RTP/AVP\\s+([\\d\\s]+)").find(sdp)
        val rtpPort = mAudioMatch?.groupValues?.getOrNull(1)?.toIntOrNull() ?: 4000
        val payloadTypes = mAudioMatch?.groupValues?.getOrNull(2)
            ?.trim()
            ?.split(Regex("\\s+"))
            ?.mapNotNull { it.toIntOrNull() }
            ?: listOf(0)
        val chosenPt = when {
            0 in payloadTypes -> 0 // PCMU
            8 in payloadTypes -> 8 // PCMA
            else -> payloadTypes.firstOrNull() ?: 0
        }

        return SipCallSession(
            callId = callId,
            remoteUri = remoteUri,
            remoteDisplayName = displayName,
            remoteIp = sourceIp,
            remoteSignalingPort = sourcePort,
            remoteRtpIp = sdpIp,
            remoteRtpPort = rtpPort,
            fromTag = fromTag,
            toTag = fromTag,
            localTag = UUID.randomUUID().toString().take(8),
            isIncoming = true,
            codecPayloadType = chosenPt,
            lastCSeq = cseqNum,
            rawInviteHeaders = headers
        )
    }

    fun buildSipRequest(
        method: String,
        requestUri: String,
        fromUri: String,
        toUri: String,
        fromTag: String,
        toTag: String = "",
        callId: String,
        cseq: Int,
        localIp: String,
        localPort: Int,
        transport: SipTransportProtocol,
        expires: Int? = null,
        sdpBody: String? = null,
        extraHeaders: Map<String, String> = emptyMap()
    ): String {
        val branch = "z9hG4bK${UUID.randomUUID().toString().replace("-", "").take(12)}"
        val bodyBytes = sdpBody?.toByteArray(Charsets.UTF_8) ?: ByteArray(0)
        val userPart = fromUri.substringAfter("sip:").substringBefore("@").ifBlank { "nexor" }
        val toTagSuffix = if (toTag.isNotBlank()) ";tag=$toTag" else ""

        return buildString {
            append("$method $requestUri SIP/2.0\r\n")
            append("Via: SIP/2.0/${transport.name} $localIp:$localPort;rport;branch=$branch\r\n")
            append("Max-Forwards: 70\r\n")
            append("From: <$fromUri>;tag=$fromTag\r\n")
            append("To: <$toUri>$toTagSuffix\r\n")
            append("Call-ID: $callId\r\n")
            append("CSeq: $cseq $method\r\n")
            append("Contact: <sip:$userPart@$localIp:$localPort;transport=${transport.name.lowercase(Locale.US)}>\r\n")
            if (expires != null) {
                append("Expires: $expires\r\n")
            }
            extraHeaders.forEach { (k, v) -> append("$k: $v\r\n") }
            if (sdpBody != null) {
                append("Content-Type: application/sdp\r\n")
            }
            append("User-Agent: NEXOR-SIP/2.0\r\n")
            append("Content-Length: ${bodyBytes.size}\r\n")
            append("\r\n")
            if (sdpBody != null) {
                append(sdpBody)
            }
        }
    }

    fun buildSipResponse(
        statusCode: Int,
        reasonPhrase: String,
        session: SipCallSession,
        localIp: String,
        localPort: Int,
        contactUser: String,
        sdpBody: String?
    ): String {
        val h = session.rawInviteHeaders
        val via = h["via"] ?: "SIP/2.0/UDP $localIp:$localPort;branch=z9hG4bK${UUID.randomUUID().toString().take(8)}"
        val from = h["from"] ?: "<${session.remoteUri}>;tag=${session.fromTag}"
        val rawTo = h["to"] ?: "<sip:$contactUser@$localIp>"
        val toWithTag = if (rawTo.contains("tag=")) rawTo else "$rawTo;tag=${session.localTag}"
        val callId = h["call-id"] ?: session.callId
        val cseq = h["cseq"] ?: "${session.lastCSeq} INVITE"
        val bodyBytes = sdpBody?.toByteArray(Charsets.UTF_8) ?: ByteArray(0)

        return buildString {
            append("SIP/2.0 $statusCode $reasonPhrase\r\n")
            append("Via: $via\r\n")
            append("From: $from\r\n")
            append("To: $toWithTag\r\n")
            append("Call-ID: $callId\r\n")
            append("CSeq: $cseq\r\n")
            append("Contact: <sip:$contactUser@$localIp:$localPort>\r\n")
            if (sdpBody != null) {
                append("Content-Type: application/sdp\r\n")
            }
            append("Content-Length: ${bodyBytes.size}\r\n")
            append("\r\n")
            if (sdpBody != null) {
                append(sdpBody)
            }
        }
    }

    fun buildSdpAnswer(
        advertisedIp: String,
        rtpPort: Int,
        payloadType: Int = 0,
        directionAttribute: String = "sendrecv"
    ): String {
        val rtpmap = when (payloadType) {
            8 -> "a=rtpmap:8 PCMA/8000\r\n"
            else -> "a=rtpmap:0 PCMU/8000\r\n"
        }
        return buildString {
            append("v=0\r\n")
            append("o=nexor 1 1 IN IP4 $advertisedIp\r\n")
            append("s=NEXOR AI Receptionist\r\n")
            append("c=IN IP4 $advertisedIp\r\n")
            append("t=0 0\r\n")
            append("m=audio $rtpPort RTP/AVP $payloadType 101\r\n")
            append(rtpmap)
            append("a=rtpmap:101 telephone-event/8000\r\n")
            append("a=fmtp:101 0-16\r\n")
            append("a=ptime:20\r\n")
            append("a=$directionAttribute\r\n")
        }
    }

    fun computeDigestAuthorizationHeader(
        method: String,
        uri: String,
        username: String,
        password: String,
        challengeHeaderValue: String,
        cnonce: String = UUID.randomUUID().toString().replace("-", "").take(12)
    ): String? {
        val params = parseDigestParams(challengeHeaderValue)
        val realm = params["realm"] ?: return null
        val nonce = params["nonce"] ?: return null
        val opaque = params["opaque"]
        val qopRaw = params["qop"]
        val alg = params["algorithm"]?.uppercase(Locale.ROOT) ?: "MD5"

        val digestName = when (alg) {
            "SHA-256", "SHA256" -> "SHA-256"
            "MD5", "MD5-SESS" -> "MD5"
            else -> return null
        }

        val ha1 = hashHex(digestName, "$username:$realm:$password")
        val ha2 = hashHex(digestName, "$method:$uri")
        val useAuthQop = qopRaw?.split(",")?.any { it.trim().equals("auth", ignoreCase = true) } == true
        val nc = "00000001"
        val response = if (useAuthQop) {
            hashHex(digestName, "$ha1:$nonce:$nc:$cnonce:auth:$ha2")
        } else {
            hashHex(digestName, "$ha1:$nonce:$ha2")
        }

        return buildString {
            append("Digest username=\"$username\", ")
            append("realm=\"$realm\", ")
            append("nonce=\"$nonce\", ")
            append("uri=\"$uri\", ")
            append("algorithm=$alg, ")
            if (useAuthQop) {
                append("qop=auth, nc=$nc, cnonce=\"$cnonce\", ")
            }
            if (!opaque.isNullOrBlank()) {
                append("opaque=\"$opaque\", ")
            }
            append("response=\"$response\"")
        }
    }

    internal fun buildStunBindingRequest(txId: ByteArray): ByteArray {
        val pkt = ByteArray(20)
        // Binding Request 0x0001
        pkt[0] = 0x00
        pkt[1] = 0x01
        // Message length = 0
        pkt[2] = 0x00
        pkt[3] = 0x00
        // Magic Cookie 0x2112A442
        pkt[4] = 0x21
        pkt[5] = 0x12
        pkt[6] = 0xA4.toByte()
        pkt[7] = 0x42
        System.arraycopy(txId, 0, pkt, 8, minOf(12, txId.size))
        return pkt
    }

    internal fun parseStunBindingResponse(bytes: ByteArray, length: Int): Pair<String, Int>? {
        if (length < 20) return null
        val msgType = ((bytes[0].toInt() and 0xFF) shl 8) or (bytes[1].toInt() and 0xFF)
        if (msgType != 0x0101) return null // Binding Success Response
        var idx = 20
        while (idx + 4 <= length) {
            val attrType = ((bytes[idx].toInt() and 0xFF) shl 8) or (bytes[idx + 1].toInt() and 0xFF)
            val attrLen = ((bytes[idx + 2].toInt() and 0xFF) shl 8) or (bytes[idx + 3].toInt() and 0xFF)
            val valStart = idx + 4
            if (valStart + attrLen > length) break

            // 0x0020 XOR-MAPPED-ADDRESS or 0x0001 MAPPED-ADDRESS (IPv4 family = 0x01)
            if ((attrType == 0x0020 || attrType == 0x0001) && attrLen >= 8 && bytes[valStart + 1].toInt() == 0x01) {
                val rawPort = ((bytes[valStart + 2].toInt() and 0xFF) shl 8) or (bytes[valStart + 3].toInt() and 0xFF)
                val port = if (attrType == 0x0020) rawPort xor 0x2112 else rawPort
                val cookie = byteArrayOf(0x21, 0x12, 0xA4.toByte(), 0x42)
                val ipOctets = IntArray(4) { i ->
                    val b = bytes[valStart + 4 + i].toInt() and 0xFF
                    if (attrType == 0x0020) b xor (cookie[i].toInt() and 0xFF) else b
                }
                return "${ipOctets[0]}.${ipOctets[1]}.${ipOctets[2]}.${ipOctets[3]}" to port
            }
            val paddedLen = (attrLen + 3) and 0xFFFC
            idx = valStart + paddedLen
        }
        return null
    }

    internal fun parseStatusCode(rawSip: String): Int {
        val line = rawSip.lineSequence().firstOrNull().orEmpty().trim()
        val parts = line.split(Regex("\\s+"))
        return parts.getOrNull(1)?.toIntOrNull() ?: 0
    }

    internal fun parseHeaders(rawHeaderBlock: String): Map<String, String> {
        val map = linkedMapOf<String, String>()
        rawHeaderBlock.lineSequence().drop(1).forEach { line ->
            val idx = line.indexOf(':')
            if (idx > 0) {
                val key = line.substring(0, idx).trim().lowercase(Locale.ROOT)
                val valStr = line.substring(idx + 1).trim()
                if (key.isNotBlank()) map[key] = valStr
            }
        }
        return map
    }

    private fun parseDigestParams(header: String): Map<String, String> {
        val clean = header.removePrefix("Digest ").removePrefix("digest ").trim()
        val result = linkedMapOf<String, String>()
        val matcher = Regex("([a-zA-Z0-9_-]+)=(\"([^\"]*)\"|([^,\\s]+))").findAll(clean)
        matcher.forEach { m ->
            val k = m.groupValues[1].lowercase(Locale.ROOT)
            val v = m.groupValues[3].ifEmpty { m.groupValues[4] }
            result[k] = v
        }
        return result
    }

    private fun hashHex(algorithm: String, input: String): String {
        val digest = MessageDigest.getInstance(algorithm).digest(input.toByteArray(Charsets.UTF_8))
        return digest.joinToString("") { "%02x".format(it) }
    }
}
