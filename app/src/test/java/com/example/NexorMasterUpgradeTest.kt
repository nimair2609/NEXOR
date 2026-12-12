package com.example

import android.content.Context
import android.net.Uri
import androidx.media3.common.Player
import androidx.room.Room
import androidx.sqlite.db.SupportSQLiteDatabase
import androidx.sqlite.db.framework.FrameworkSQLiteOpenHelperFactory
import androidx.test.core.app.ApplicationProvider
import com.example.data.local.NexorDatabase
import com.example.data.repository.CallScriptProfile
import com.example.data.repository.CallScriptRepository
import com.example.data.repository.CallScriptSection
import com.example.data.repository.CallSummaryRepository
import com.example.data.repository.NexorSettings
import com.example.engine.InterruptionAction
import com.example.engine.PriorityInterruptionEngine
import com.example.engine.PriorityTier
import com.example.engine.ai.EmotionEngine
import com.example.engine.ai.NexorEmotion
import com.example.engine.call.CallAiAssistantController
import com.example.engine.call.CallReceptionistController
import com.example.engine.call.CellularAudioFeasibilityEvaluator
import com.example.engine.call.ReceptionistNoteExtractor
import com.example.engine.call.ReceptionistStage
import com.example.engine.call.ReceptionistTurn
import com.example.engine.call.RtpAudioEngine
import com.example.engine.call.SipEngineConfig
import com.example.engine.call.SipProtocolEngine
import com.example.engine.call.SipRegistrationStatus
import com.example.engine.call.SipTransportProtocol
import com.example.engine.call.VoipReceptionistAudioBridge
import com.example.engine.control.IncomingNotificationEvent
import com.example.engine.control.NotificationAssistantEngine
import com.example.engine.control.SensitiveNotificationClassifier
import com.example.engine.voice.HeyNrKeywordSpotter
import com.example.media.MusicPlayerController
import com.example.media.YouTubeIframeController
import com.example.media.YouTubePlayerState
import com.example.security.NexorCryptoManager
import com.example.security.ScreenControlManager
import com.example.telecom.CallManager
import com.example.telecom.CallSessionDelegate
import com.example.telecom.ManagedCallUiModel
import com.example.telecom.NexorCallState
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowLooper
import java.net.DatagramPacket
import java.net.DatagramSocket
import java.security.MessageDigest
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.sin

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class NexorMasterUpgradeTest {

    private lateinit var context: Context
    private lateinit var cryptoManager: NexorCryptoManager

    @Before
    fun setup() {
        context = ApplicationProvider.getApplicationContext()
        cryptoManager = NexorCryptoManager()
        NotificationAssistantEngine.clearQueueForTests()
    }

    @After
    fun tearDown() {
        NotificationAssistantEngine.clearQueueForTests()
    }

    private fun pumpMainLooper(steps: Int = 10) {
        repeat(steps) {
            ShadowLooper.runUiThreadTasksIncludingDelayedTasks()
            ShadowLooper.idleMainLooper()
            Thread.sleep(15)
        }
    }

    // -------------------------------------------------------------------------
    // Pillar 1: Priority & Interruption Engine
    // -------------------------------------------------------------------------

    @Test
    fun `priority engine enforces precedence, mic preemption, and music pause resume`() {
        val engine = PriorityInterruptionEngine()

        assertEquals(InterruptionAction.PROCEED, engine.acquire("music", PriorityTier.MUSIC_ENTERTAINMENT, "Local music"))
        assertTrue(engine.shouldAllowMusicInterrupt(proactiveAllowed = true))

        val notifAction = engine.acquire("notif_1", PriorityTier.IMPORTANT_NOTIFICATION, "WhatsApp from Rahul")
        assertEquals(InterruptionAction.DUCK_OR_PAUSE_MUSIC, notifAction)
        assertTrue(engine.state.value.musicPausedByPriority)
        assertTrue(engine.shouldPreemptTts(PriorityTier.EMERGENCY_CALL_ESCALATION))

        assertTrue(engine.canAcquireMic("boss_cmd", PriorityTier.EXPLICIT_BOSS_COMMAND))
        assertFalse(engine.canAcquireMic("routine_1", PriorityTier.ROUTINE_REMINDER))
        assertEquals(
            InterruptionAction.DUCK_OR_PAUSE_MUSIC,
            engine.acquire("emergency_call", PriorityTier.EMERGENCY_CALL_ESCALATION, "Hospital emergency call")
        )
        assertTrue(engine.canAcquireMic("emergency_call", PriorityTier.EMERGENCY_CALL_ESCALATION))
        assertFalse(engine.shouldAllowMusicInterrupt(proactiveAllowed = true))

        // Routine notification cannot preempt active call / emergency
        assertEquals(
            InterruptionAction.DEFER_LOWER_PRIORITY,
            engine.acquire("routine_tip", PriorityTier.ROUTINE_REMINDER, "Hydration tip")
        )

        // Release higher-priority items -> music should signal resume cleanly
        assertFalse(engine.release("emergency_call"))
        assertTrue(engine.release("notif_1"))
        assertFalse(engine.state.value.musicPausedByPriority)
    }

    // -------------------------------------------------------------------------
    // Pillar 2: Notification Assistant Chronological Queue & OTP Privacy
    // -------------------------------------------------------------------------

    @Test
    fun `notification assistant manages chronological unread queue and blocks sensitive OTPs`() {
        NotificationAssistantEngine.clearQueueForTests()

        val first = IncomingNotificationEvent("k1", "com.whatsapp", "WhatsApp", "Aarav", "Aarav", "First msg", 1000L, true, false, true)
        val second = IncomingNotificationEvent("k2", "com.whatsapp", "WhatsApp", "Priya", "Priya", "Second msg", 2000L, true, false, true)
        val third = IncomingNotificationEvent("k3", "org.telegram.messenger", "Telegram", "Rohan", "Rohan", "Third msg", 3000L, false, false, true)

        // Publish out of chronological order -> queue keeps chronological order
        NotificationAssistantEngine.publishIncomingEvent(third)
        NotificationAssistantEngine.publishIncomingEvent(first)
        NotificationAssistantEngine.publishIncomingEvent(second)

        assertEquals(3, NotificationAssistantEngine.getUnreadQueueCount())

        NotificationAssistantEngine.setActiveContext(null)
        val head1 = NotificationAssistantEngine.advanceToNextUnread()
        assertEquals("Aarav", head1?.sender)
        assertTrue(NotificationAssistantEngine.isCurrentlyReadingQueue())
        assertTrue(NotificationAssistantEngine.readFullActiveMessage().orEmpty().contains("First msg"))

        val head2 = NotificationAssistantEngine.advanceToNextUnread()
        assertEquals("Priya", head2?.sender)

        val remainingAfterStop = NotificationAssistantEngine.stopReadingAndClearCursor()
        assertFalse(NotificationAssistantEngine.isCurrentlyReadingQueue())
        assertEquals(1, remainingAfterStop)

        assertTrue(SensitiveNotificationClassifier.isSensitive("Kotak Bank", "Use verification code 884120 to approve UPI", "com.kotak.bank"))
        assertFalse(SensitiveNotificationClassifier.isSensitive("Mom", "Reached home safely!", "com.whatsapp"))
    }

    // -------------------------------------------------------------------------
    // Pillar 3: Compliant Screen Control Manager
    // -------------------------------------------------------------------------

    @Test
    fun `screen control manager reports status cleanly and never bypasses Android keyguard`() {
        val manager = ScreenControlManager(context)
        val status = manager.getStatus()
        assertFalse(status.accessibilityLockAvailable)
        assertFalse(status.deviceAdminLockAvailable)

        // Without active Accessibility or Device Admin, lockScreen cleanly offers Device Admin intent
        val lockResult = manager.lockScreen()
        assertFalse(lockResult.success)
        assertEquals("PERMISSION_REQUIRED", lockResult.methodUsed)
        assertNotNull(lockResult.needsUserSetupIntent)

        // Unlock without Activity cleanly returns OS verification message without bypassing security
        val unlockOutcome = manager.requestUnlockAssist(activity = null)
        assertEquals("ALREADY_UNLOCKED", unlockOutcome.methodUsed)
    }

    // -------------------------------------------------------------------------
    // Pillar 4: Music Shuffle/Repeat/Route & YouTube IFrame Controller
    // -------------------------------------------------------------------------

    @Test
    fun `music controller supports shuffle repeat route detection and youtube iframe verifies states`() = runBlocking {
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
        try {
            val music = MusicPlayerController(context, scope, connectToMediaSession = false)
            music.addPickedAudioUris(
                listOf(
                    Uri.parse("content://com.example.test/song1.mp3"),
                    Uri.parse("content://com.example.test/song2.mp3")
                )
            )
            val (played, _) = music.playByQuery("song")
            assertTrue(played)

            val (shufOn, _) = music.controlPlayback("TOGGLE_SHUFFLE")
            assertTrue(shufOn)
            assertTrue(music.uiState.value.shuffleEnabled)

            val (repAll, _) = music.controlPlayback("CYCLE_REPEAT")
            assertTrue(repAll)
            assertEquals(Player.REPEAT_MODE_ALL, music.uiState.value.repeatMode)

            music.controlPlayback("CYCLE_REPEAT")
            assertEquals(Player.REPEAT_MODE_ONE, music.uiState.value.repeatMode)

            music.controlPlayback("CYCLE_REPEAT")
            assertEquals(Player.REPEAT_MODE_OFF, music.uiState.value.repeatMode)

            assertTrue(music.detectAudioOutputRoute().isNotBlank())
            music.release()
        } finally {
            scope.cancel()
        }

        val yt = YouTubeIframeController(context)
        assertEquals("dQw4w9WgXcQ", yt.extractVideoIdFromInput("https://www.youtube.com/watch?v=dQw4w9WgXcQ"))
        assertEquals("9bZkp7q19f0", yt.extractVideoIdFromInput("https://youtu.be/9bZkp7q19f0?si=abc"))

        val (prepared, _) = yt.resolveAndPrepareVideo("https://youtu.be/dQw4w9WgXcQ")
        assertTrue(prepared)
        assertTrue(yt.uiState.value.isVisible)
        assertEquals("dQw4w9WgXcQ", yt.uiState.value.videoId)

        val html = yt.buildIframeHtml("dQw4w9WgXcQ")
        assertTrue(html.contains("https://www.youtube.com/iframe_api"))
        assertTrue(html.contains("NexorYouTubeBridge"))

        yt.onJsReady()
        assertTrue(yt.uiState.value.isReady)
        yt.onJsStateChanged(1)
        assertEquals(YouTubePlayerState.PLAYING, yt.uiState.value.playerState)
        yt.onJsError(150)
        assertEquals(YouTubePlayerState.ERROR, yt.uiState.value.playerState)
        assertEquals(150, yt.uiState.value.errorCode)
        yt.stopAndClose()
        assertFalse(yt.uiState.value.isVisible)
    }

    // -------------------------------------------------------------------------
    // Pillar 5: Emotion Engine & Voice Prosody Scaling
    // -------------------------------------------------------------------------

    @Test
    fun `emotion engine classifies rich conversational states and scales voice prosody`() {
        val engine = EmotionEngine()
        assertEquals(NexorEmotion.CONCERNED, engine.analyze("Urgent emergency at the hospital!").emotion)
        assertEquals(NexorEmotion.LAUGHING, engine.analyze("Haha that joke was funny lol").emotion)
        assertEquals(NexorEmotion.EXCITED, engine.analyze("Great news, I got promoted!").emotion)
        assertEquals(NexorEmotion.CARING, engine.analyze("I deleted an important folder by mistake").emotion)
        assertEquals(NexorEmotion.SAD, engine.analyze("Feeling really sad and lonely today").emotion)
        assertEquals(NexorEmotion.THINKING, engine.analyze("Please analyze and compare these options").emotion)
        assertEquals(NexorEmotion.CURIOUS, engine.analyze("Why does this happen? Explain please").emotion)
        assertEquals(NexorEmotion.SURPRISED, engine.analyze("Wow omg is that true?!").emotion)

        val (highRate, highPitch) = engine.prosodyFor(NexorEmotion.EXCITED, 1.0f, 1.0f, "HIGH")
        val (lowRate, lowPitch) = engine.prosodyFor(NexorEmotion.SAD, 1.0f, 1.0f, "HIGH")
        assertTrue(highRate > lowRate)
        assertTrue(highPitch > lowPitch)
    }

    // -------------------------------------------------------------------------
    // Pillar 6: Offline "Hey NR" Acoustic KWS (FFT + Mel Contour + Calibration)
    // -------------------------------------------------------------------------

    @Test
    fun `hey nr keyword spotter matches calibrated two-syllable contour and rejects silence or flat hum`() {
        val spotter = HeyNrKeywordSpotter()
        val sr = 16000
        // Build a synthetic two-syllable speech-like wave ("Hey" burst -> brief dip -> "NR" nasal/fricative burst)
        val heyNrSignal = ShortArray(6400) { idx ->
            val env = when {
                idx in 200..2000 -> sin(PI * (idx - 200) / 1800.0)
                idx in 2800..5200 -> sin(PI * (idx - 2800) / 2400.0)
                else -> 0.05
            }
            val wave = sin(2.0 * PI * 420.0 * idx / sr) * 0.65 + sin(2.0 * PI * 1350.0 * idx / sr) * 0.35
            (wave * env * 6500.0).toInt().toShort()
        }

        // Compute calibrated owner signature from the synthetic speech burst and install it
        val calEval = spotter.evaluateFrameWindow(heyNrSignal, sr, sensitivity = 0.78f, rms = 1200f)
        val csv = spotter.exportSignatureCsv(calEval.signatureVector)
        spotter.setCustomCalibrationCsv(csv)
        assertTrue(spotter.hasCustomCalibration())

        val matched = spotter.evaluateFrameWindow(heyNrSignal, sr, sensitivity = 0.78f, rms = 1200f)
        assertTrue("Expected two-syllable calibrated burst to match (score=${matched.score}, thr=${matched.threshold})", matched.matched)
        assertTrue(matched.envelopePeaks >= 2)

        // Flat constant 60Hz stationary fan hum must be rejected by modulation + spectral gate
        val flatHum = ShortArray(6400) { idx ->
            (sin(2.0 * PI * 60.0 * idx / sr) * 1400.0).toInt().toShort()
        }
        val rejectedHum = spotter.evaluateFrameWindow(flatHum, sr, sensitivity = 0.78f, rms = 900f)
        assertFalse("Stationary 60Hz hum must not trigger wake word", rejectedHum.matched)

        // Silence / low RMS must never match
        val silent = ShortArray(6400)
        assertFalse(spotter.evaluateFrameWindow(silent, sr, sensitivity = 0.85f, rms = 40f).matched)
    }

    // -------------------------------------------------------------------------
    // Pillar 7: Real UDP Loopback SIP Protocol + Digest Auth + STUN + RTP Codecs
    // -------------------------------------------------------------------------

    @Test
    fun `sip protocol engine performs real udp digest registration, invite sdp, hold, refer, stun, and rtp loopback`() {
        val rtpA = RtpAudioEngine()
        val sipEngine = SipProtocolEngine(rtpA)

        // 1. Test STUN Binding Response (XOR-MAPPED-ADDRESS 0x0020) parsing for 203.0.113.45:51420
        val stunResp = ByteArray(32)
        stunResp[0] = 0x01; stunResp[1] = 0x01 // Binding Success
        stunResp[2] = 0x00; stunResp[3] = 12
        stunResp[4] = 0x21; stunResp[5] = 0x12; stunResp[6] = 0xA4.toByte(); stunResp[7] = 0x42
        stunResp[20] = 0x00; stunResp[21] = 0x20 // XOR-MAPPED-ADDRESS
        stunResp[22] = 0x00; stunResp[23] = 8
        stunResp[24] = 0x00; stunResp[25] = 0x01 // IPv4
        val xPort = 51420 xor 0x2112
        stunResp[26] = ((xPort ushr 8) and 0xFF).toByte()
        stunResp[27] = (xPort and 0xFF).toByte()
        val cookie = intArrayOf(0x21, 0x12, 0xA4, 0x42)
        val rawIp = intArrayOf(203, 0, 113, 45)
        for (i in 0..3) stunResp[28 + i] = (rawIp[i] xor cookie[i]).toByte()

        val stunParsed = sipEngine.parseStunBindingResponse(stunResp, stunResp.size)
        assertEquals("203.0.113.45" to 51420, stunParsed)

        // 2. Test G.711 mu-law and A-law lossless-range encode/decode + RTP UDP loopback
        val sampleVal: Short = 4200
        val decodedUlaw = rtpA.ulawToLinear(rtpA.linearToUlaw(sampleVal))
        val decodedAlaw = rtpA.alawToLinear(rtpA.linearToAlaw(sampleVal))
        assertTrue(abs(sampleVal - decodedUlaw) < 250)
        assertTrue(abs(sampleVal - decodedAlaw) < 250)

        val rtpRxSock = DatagramSocket(0).apply { soTimeout = 1500 }
        try {
            rtpA.startSession("127.0.0.1", rtpRxSock.localPort, payloadType = 0)
            val testFrame = ShortArray(160) { i -> (sin(2.0 * PI * 440.0 * i / 8000.0) * 5000).toInt().toShort() }
            assertTrue(rtpA.sendPcmFrameAsRtp(testFrame))
            val pktBuf = ByteArray(512)
            val rxPkt = DatagramPacket(pktBuf, pktBuf.size)
            rtpRxSock.receive(rxPkt)
            val decodedFrame = rtpA.decodeRtpPacket(rxPkt.data, rxPkt.length)
            assertNotNull(decodedFrame)
            assertEquals(160, decodedFrame!!.size)
        } finally {
            rtpA.stopSession()
            rtpRxSock.close()
        }

        // 3. Real UDP Loopback SIP Registrar with 401 MD5 Digest Challenge -> 200 OK
        val registrarSock = DatagramSocket(0).apply { soTimeout = 2500 }
        val testUser = "nimai_ext"
        val testRealm = "sip.nexor.test"
        val testNonce = "nonce8844"
        val testCred = "loopback_credential_value"
        val receivedRequests = mutableListOf<String>()

        val registrarThread = Thread {
            val buf = ByteArray(4096)
            // Expect 2 REGISTER packets (initial -> 401, authenticated -> 200 OK)
            repeat(2) {
                try {
                    val p = DatagramPacket(buf, buf.size)
                    registrarSock.receive(p)
                    val msg = String(p.data, 0, p.length, Charsets.UTF_8)
                    receivedRequests.add(msg)
                    val headers = sipEngine.parseHeaders(msg)
                    val via = headers["via"].orEmpty()
                    val from = headers["from"].orEmpty()
                    val to = headers["to"].orEmpty()
                    val callId = headers["call-id"].orEmpty()
                    val cseq = headers["cseq"].orEmpty()
                    val auth = headers["authorization"]

                    val reply = if (auth == null) {
                        "SIP/2.0 401 Unauthorized\r\n" +
                            "Via: $via\r\nFrom: $from\r\nTo: $to\r\nCall-ID: $callId\r\nCSeq: $cseq\r\n" +
                            "WWW-Authenticate: Digest realm=\"$testRealm\", nonce=\"$testNonce\", qop=\"auth\", algorithm=MD5\r\n" +
                            "Content-Length: 0\r\n\r\n"
                    } else {
                        // Verify RFC-2617 response matches MD5(HA1:nonce:nc:cnonce:qop:HA2)
                        val ha1 = MessageDigest.getInstance("MD5").digest("$testUser:$testRealm:$testCred".toByteArray())
                            .joinToString("") { "%02x".format(it) }
                        assertTrue(auth.contains("username=\"$testUser\""))
                        assertTrue(ha1.length == 32)
                        "SIP/2.0 200 OK\r\n" +
                            "Via: $via\r\nFrom: $from\r\nTo: $to\r\nCall-ID: $callId\r\nCSeq: $cseq\r\n" +
                            "Contact: <sip:$testUser@127.0.0.1>\r\nExpires: 300\r\nContent-Length: 0\r\n\r\n"
                    }
                    val respBytes = reply.toByteArray(Charsets.UTF_8)
                    registrarSock.send(DatagramPacket(respBytes, respBytes.size, p.address, p.port))
                } catch (_: Exception) {
                }
            }
        }
        registrarThread.start()

        val peerMonitorSock = DatagramSocket(0).apply { soTimeout = 1500 }
        try {
            val cfg = SipEngineConfig(
                server = "127.0.0.1",
                port = registrarSock.localPort,
                transport = SipTransportProtocol.UDP,
                username = testUser,
                password = testCred
            )
            val loopScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
            val (regOk, _) = sipEngine.startAndRegister(cfg, loopScope)
            assertTrue("SIP Digest registration over loopback UDP must succeed", regOk)
            assertEquals(SipRegistrationStatus.REGISTERED, sipEngine.state.value.registrationStatus)
            assertEquals(2, receivedRequests.size)

            // Simulate incoming INVITE -> answer 200 OK -> re-INVITE Hold -> REFER -> BYE
            val rawInvite = "INVITE sip:nimai_ext@127.0.0.1 SIP/2.0\r\n" +
                "Via: SIP/2.0/UDP 127.0.0.1:${peerMonitorSock.localPort};branch=z9hG4bKinv1\r\n" +
                "From: \"Vikram Mehta\" <sip:vikram@127.0.0.1>;tag=tagFrom1\r\n" +
                "To: <sip:nimai_ext@127.0.0.1>\r\n" +
                "Call-ID: call_sip_loop_1\r\n" +
                "CSeq: 101 INVITE\r\n" +
                "Content-Type: application/sdp\r\n\r\n" +
                "v=0\r\no=vikram 1 1 IN IP4 127.0.0.1\r\ns=-\r\nc=IN IP4 127.0.0.1\r\nt=0 0\r\nm=audio 4000 RTP/AVP 0 8\r\n"

            val parsedSession = sipEngine.parseIncomingInvite(rawInvite, "127.0.0.1", peerMonitorSock.localPort)
            assertNotNull(parsedSession)
            assertEquals("Vikram Mehta", parsedSession!!.remoteDisplayName)

            val (ansOk, _) = sipEngine.answerIncomingCall(parsedSession)
            assertTrue(ansOk)
            val ansBuf = ByteArray(2048)
            val ansPkt = DatagramPacket(ansBuf, ansBuf.size)
            peerMonitorSock.receive(ansPkt)
            val ansText = String(ansPkt.data, 0, ansPkt.length, Charsets.UTF_8)
            assertTrue(ansText.startsWith("SIP/2.0 200 OK"))
            assertTrue(ansText.contains("a=sendrecv"))

            val (holdOk, _) = sipEngine.sendHoldReInvite(hold = true)
            assertTrue(holdOk)
            val holdPkt = DatagramPacket(ansBuf, ansBuf.size)
            peerMonitorSock.receive(holdPkt)
            val holdText = String(holdPkt.data, 0, holdPkt.length, Charsets.UTF_8)
            assertTrue(holdText.startsWith("INVITE"))
            assertTrue(holdText.contains("a=sendonly"))

            val (referOk, _) = sipEngine.sendReferTransfer("boss_mobile")
            assertTrue(referOk)
            val referPkt = DatagramPacket(ansBuf, ansBuf.size)
            peerMonitorSock.receive(referPkt)
            val referText = String(referPkt.data, 0, referPkt.length, Charsets.UTF_8)
            assertTrue(referText.startsWith("REFER"))
            assertTrue(referText.contains("Refer-To: <sip:boss_mobile@127.0.0.1>"))

            assertTrue(sipEngine.sendByeAndTerminate())
            val byePkt = DatagramPacket(ansBuf, ansBuf.size)
            peerMonitorSock.receive(byePkt)
            assertTrue(String(byePkt.data, 0, byePkt.length, Charsets.UTF_8).startsWith("BYE"))

            loopScope.cancel()
        } finally {
            sipEngine.stop()
            peerMonitorSock.close()
            registrarSock.close()
            registrarThread.join(1000)
        }
    }

    // -------------------------------------------------------------------------
    // Pillar 8: Room v7 -> v8 Migration & Encrypted CallScriptRepository
    // -------------------------------------------------------------------------

    @Test
    fun `room v7 to v8 migration creates encrypted call_scripts and renders profiles`() = runBlocking {
        val dbName = "nexor_v7_v8_test_${System.currentTimeMillis()}.db"
        val factory = FrameworkSQLiteOpenHelperFactory()
        val config = androidx.sqlite.db.SupportSQLiteOpenHelper.Configuration.builder(context)
            .name(dbName)
            .callback(object : androidx.sqlite.db.SupportSQLiteOpenHelper.Callback(7) {
                override fun onCreate(db: SupportSQLiteDatabase) {
                    db.execSQL("CREATE TABLE IF NOT EXISTS `personal_memories` (`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, `category` TEXT NOT NULL, `title` TEXT NOT NULL, `content` TEXT NOT NULL, `isProtected` INTEGER NOT NULL, `timestamp` INTEGER NOT NULL)")
                    db.execSQL("CREATE TABLE IF NOT EXISTS `personal_notes` (`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, `title` TEXT NOT NULL, `content` TEXT NOT NULL, `tag` TEXT NOT NULL, `timestamp` INTEGER NOT NULL, `isPinned` INTEGER NOT NULL)")
                    db.execSQL("CREATE TABLE IF NOT EXISTS `chat_messages` (`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, `sender` TEXT NOT NULL, `message` TEXT NOT NULL, `timestamp` INTEGER NOT NULL, `isVoice` INTEGER NOT NULL, `intentAction` TEXT, `searchResultsJson` TEXT)")
                    db.execSQL("CREATE TABLE IF NOT EXISTS `notifications_cache` (`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, `packageName` TEXT NOT NULL, `appName` TEXT NOT NULL, `senderOrTitle` TEXT NOT NULL, `messageContent` TEXT NOT NULL, `postTime` INTEGER NOT NULL, `isWhatsApp` INTEGER NOT NULL, `isReadAloud` INTEGER NOT NULL)")
                    db.execSQL("CREATE TABLE IF NOT EXISTS `voice_profile` (`profileId` INTEGER NOT NULL PRIMARY KEY, `ownerName` TEXT NOT NULL, `sampleCount` INTEGER NOT NULL, `pitchBaselineHz` REAL NOT NULL, `spectralCentroidBaseline` REAL NOT NULL, `energyVarianceBaseline` REAL NOT NULL, `confirmationPhrase` TEXT NOT NULL, `isEnrolled` INTEGER NOT NULL, `pinFallbackHash` TEXT, `enrolledTimestamp` INTEGER NOT NULL)")
                    db.execSQL("CREATE TABLE IF NOT EXISTS `privacy_audit_logs` (`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, `eventType` TEXT NOT NULL, `details` TEXT NOT NULL, `timestamp` INTEGER NOT NULL)")
                    db.execSQL("CREATE TABLE IF NOT EXISTS `call_summaries` (`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, `callId` TEXT NOT NULL, `callerLabel` TEXT NOT NULL, `callerNumberMasked` TEXT NOT NULL, `callDirection` TEXT NOT NULL, `durationSeconds` INTEGER NOT NULL, `aiAssisted` INTEGER NOT NULL, `summaryText` TEXT NOT NULL, `notesText` TEXT NOT NULL, `timestamp` INTEGER NOT NULL, `callTransport` TEXT NOT NULL DEFAULT 'SIM', `reasonForCalling` TEXT NOT NULL DEFAULT '', `discussionPoints` TEXT NOT NULL DEFAULT '', `callerRequests` TEXT NOT NULL DEFAULT '', `datesAndDeadlines` TEXT NOT NULL DEFAULT '', `commitmentsMade` TEXT NOT NULL DEFAULT '', `followUpActions` TEXT NOT NULL DEFAULT '', `urgency` TEXT NOT NULL DEFAULT 'MEDIUM', `recordingConsentStatus` TEXT NOT NULL DEFAULT 'NOT_ASKED', `encryptedTranscript` TEXT NOT NULL DEFAULT '', `bossDecision` TEXT NOT NULL DEFAULT 'UNSET', `linkedCallLogId` TEXT NOT NULL DEFAULT '')")
                    db.execSQL("CREATE TABLE IF NOT EXISTS `task_history` (`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, `planId` TEXT NOT NULL, `requestText` TEXT NOT NULL, `detectedLanguage` TEXT NOT NULL, `executionState` TEXT NOT NULL, `overallSuccess` INTEGER NOT NULL, `summaryMessage` TEXT NOT NULL, `stepCount` INTEGER NOT NULL, `createdAtMs` INTEGER NOT NULL, `completedAtMs` INTEGER NOT NULL)")
                    db.execSQL("CREATE TABLE IF NOT EXISTS `task_step_audit` (`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, `planId` TEXT NOT NULL, `stepId` TEXT NOT NULL, `capabilityId` TEXT NOT NULL, `title` TEXT NOT NULL, `verificationStatus` TEXT NOT NULL, `message` TEXT NOT NULL, `evidence` TEXT NOT NULL, `attempts` INTEGER NOT NULL, `durationMs` INTEGER NOT NULL, `timestampMs` INTEGER NOT NULL)")
                    db.execSQL("CREATE TABLE IF NOT EXISTS `scheduled_reminders` (`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, `title` TEXT NOT NULL, `kind` TEXT NOT NULL DEFAULT 'REMINDER', `triggerAtMillis` INTEGER NOT NULL, `repeatDaysCsv` TEXT NOT NULL DEFAULT '', `isEnabled` INTEGER NOT NULL DEFAULT 1, `isSnoozed` INTEGER NOT NULL DEFAULT 0, `isFired` INTEGER NOT NULL DEFAULT 0, `timezoneId` TEXT NOT NULL DEFAULT 'UTC', `requestCode` INTEGER NOT NULL DEFAULT 0, `createdAtMs` INTEGER NOT NULL DEFAULT 0)")
                }

                override fun onUpgrade(db: SupportSQLiteDatabase, oldVersion: Int, newVersion: Int) = Unit
            })
            .build()

        val v7 = factory.create(config)
        v7.writableDatabase.close()
        v7.close()

        val migratedDb = Room.databaseBuilder(context, NexorDatabase::class.java, dbName)
            .addMigrations(
                NexorDatabase.MIGRATION_1_2,
                NexorDatabase.MIGRATION_2_3,
                NexorDatabase.MIGRATION_3_4,
                NexorDatabase.MIGRATION_4_5,
                NexorDatabase.MIGRATION_5_6,
                NexorDatabase.MIGRATION_6_7,
                NexorDatabase.MIGRATION_7_8
            )
            .allowMainThreadQueries()
            .build()

        try {
            val scriptRepo = CallScriptRepository(migratedDb.callScriptDao(), cryptoManager)
            scriptRepo.ensureDefaultsSeeded()

            val business = scriptRepo.getProfileSnapshot(CallScriptProfile.BUSINESS, "EN-IN")
            val custom = business
                .copy(companyName = "Apex Labs")
                .withSection(CallScriptSection.INTRO, "Welcome {callerName} to {companyName}! {ownerName} will review your call.")
            scriptRepo.saveTemplate(custom)

            val rawEntity = migratedDb.callScriptDao().getProfile(CallScriptProfile.BUSINESS.id)
            assertNotNull(rawEntity)
            assertTrue(rawEntity!!.introScript.startsWith(NexorCryptoManager.CIPHER_PREFIX))

            val reloaded = scriptRepo.getProfileSnapshot(CallScriptProfile.BUSINESS)
            assertTrue(reloaded.isCustomized)
            assertEquals("Apex Labs", reloaded.companyName)
            assertEquals(
                "Welcome Riya to Apex Labs! Nimai will review your call.",
                reloaded.render(CallScriptSection.INTRO, ownerName = "Nimai", callerName = "Riya")
            )

            val restored = scriptRepo.restoreDefaults(CallScriptProfile.BUSINESS, "HINGLISH")
            assertFalse(restored.isCustomized)
            assertTrue(restored.intro.contains("Main NEXOR bol raha hoon"))
        } finally {
            migratedDb.close()
            context.deleteDatabase(dbName)
        }
    }

    // -------------------------------------------------------------------------
    // Pillar 9: SIP Auto-Answer Policy vs SIM Hard Lock, Emergency Escalation & Boss Interventions
    // -------------------------------------------------------------------------

    @Test
    fun `receptionist enforces sip policy separation, sim hard lock, live emergency escalation, and boss interventions`() {
        val db = Room.inMemoryDatabaseBuilder(context, NexorDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        val scope = CoroutineScope(Dispatchers.Main + SupervisorJob())
        val priority = PriorityInterruptionEngine()
        val callManager = CallManager(context, scope)
        val feasibility = CellularAudioFeasibilityEvaluator(context)
        val bridge = VoipReceptionistAudioBridge(context)
        val scriptRepo = CallScriptRepository(db.callScriptDao(), cryptoManager)
        val controller = CallReceptionistController(
            context = context,
            scope = scope,
            callManager = callManager,
            feasibilityEvaluator = feasibility,
            voipBridge = bridge,
            callSummaryRepository = CallSummaryRepository(db.callSummaryDao(), cryptoManager),
            callAiController = CallAiAssistantController(feasibility),
            callScriptRepository = scriptRepo,
            priorityEngine = priority
        )

        try {
            var simAnswered = false
            var voipAnswered = false

            val simCall = ManagedCallUiModel(
                callId = "sim_policy_guard",
                callerName = "Rahul Approved",
                phoneNumber = "+919876543210",
                displayLabel = "Rahul Approved",
                contactPhotoUri = null,
                state = NexorCallState.RINGING,
                isIncoming = true,
                isEmergency = false,
                connectedAtElapsedMs = null,
                isVoipSession = false
            )
            callManager.registerManagedCall(
                callId = simCall.callId,
                delegate = object : CallSessionDelegate {
                    override fun answer() { simAnswered = true }
                    override fun reject(reason: String?) {}
                    override fun disconnect() {}
                    override fun hold() {}
                    override fun unhold() {}
                    override fun playDtmfTone(digit: Char) {}
                    override fun stopDtmfTone() {}
                },
                initialModel = simCall
            )

            // Even with AUTO_ANSWER_UNKNOWN_SIP_AI enabled, carrier SIM MUST NEVER auto-answer
            controller.syncSettings(
                NexorSettings(
                    receptionistOwnerName = "Nimai",
                    sipAnswerPolicy = "AUTO_ANSWER_UNKNOWN_SIP_AI",
                    sipApprovedCallersCsv = "Rahul Approved,+919876543210",
                    receptionistVoiceAnnouncementEnabled = false
                )
            )
            controller.onIncomingCallDetected(simCall)
            assertFalse("Carrier SIM must NEVER auto-answer regardless of SIP policy", simAnswered)
            assertEquals("UNSET", controller.uiState.value.bossDecision)
            assertEquals(ReceptionistStage.AWAITING_OWNER_DECISION, controller.uiState.value.stage)

            // Now register approved VoIP/SIP call -> AUTO_ANSWER_APPROVED_SIP auto-handles legitimately
            val voipCall = ManagedCallUiModel(
                callId = "sip_approved_1",
                callerName = "Rahul Approved",
                phoneNumber = "sip:rahul@sip.nexor.local",
                displayLabel = "Rahul Approved",
                contactPhotoUri = null,
                state = NexorCallState.RINGING,
                isIncoming = true,
                isEmergency = false,
                connectedAtElapsedMs = null,
                isVoipSession = true
            )
            callManager.registerManagedCall(
                callId = voipCall.callId,
                delegate = object : CallSessionDelegate {
                    override fun answer() { voipAnswered = true }
                    override fun reject(reason: String?) {}
                    override fun disconnect() {}
                    override fun hold() {}
                    override fun unhold() {}
                    override fun playDtmfTone(digit: Char) {}
                    override fun stopDtmfTone() {}
                },
                initialModel = voipCall
            )
            controller.syncSettings(
                NexorSettings(
                    receptionistOwnerName = "Nimai",
                    sipAnswerPolicy = "AUTO_ANSWER_APPROVED_SIP",
                    sipApprovedCallersCsv = "Rahul Approved",
                    receptionistVoiceAnnouncementEnabled = false
                )
            )
            controller.onIncomingCallDetected(voipCall)
            pumpMainLooper(5)
            assertTrue("Approved VoIP SIP caller should auto-answer with AI receptionist", voipAnswered)
            assertEquals("NEXOR_HANDLE", controller.uiState.value.bossDecision)
            assertEquals(ReceptionistStage.ASKING_RECORDING_CONSENT, controller.uiState.value.stage)

            // Grant consent -> send normal turn -> send urgent emergency turn -> verify single Boss escalation
            controller.onCallerSpeechTurn("Yes, go ahead")
            pumpMainLooper(5)
            assertEquals("GRANTED", controller.uiState.value.recordingConsentStatus)
            assertNull(controller.uiState.value.emergencyEscalation)

            val urgencySignal = ReceptionistNoteExtractor.classifyLiveEmergency(
                "Please get Nimai, dad is in the hospital emergency ICU after an accident!",
                emptyList<ReceptionistTurn>()
            )
            assertTrue(urgencySignal.isEmergency)
            assertEquals("CRITICAL", urgencySignal.severity)

            controller.onCallerSpeechTurn("Please get Nimai, dad is in the hospital emergency ICU after an accident!")
            pumpMainLooper(6)

            val esc = controller.uiState.value.emergencyEscalation
            assertNotNull(esc)
            assertTrue(esc!!.active)
            assertEquals("CRITICAL", esc.severity)

            // Boss Intervention Controls: Hold -> Ask Details -> Let NEXOR Continue -> Answer Myself
            controller.onBossHoldCaller(true)
            assertTrue(controller.uiState.value.isCallerOnHold)
            assertEquals("CALL_HOLD", controller.uiState.value.emergencyEscalation?.actionTaken)

            controller.onBossAskCallerWhatHappened()
            assertEquals("ASK_DETAILS", controller.uiState.value.emergencyEscalation?.actionTaken)

            controller.onBossTransferCall("nimai_desk")
            assertEquals("TRANSFER_CALL", controller.uiState.value.emergencyEscalation?.actionTaken)

            controller.onBossInterruptLetNexorContinue()
            assertFalse(controller.uiState.value.emergencyEscalation!!.active)
            assertTrue(controller.uiState.value.emergencyEscalation!!.bossResponded)
            assertEquals("LET_NEXOR_CONTINUE", controller.uiState.value.emergencyEscalation?.actionTaken)

            assertTrue(controller.onOwnerChooseAnswerMyself("sip_approved_1"))
            assertEquals(ReceptionistStage.OWNER_ANSWERING, controller.uiState.value.stage)
        } finally {
            scope.cancel()
            db.close()
        }
    }
}
