package pro.devapp.walkietalkiek.engine

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.After
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import pro.devapp.walkietalkiek.protocol.FloorState
import pro.devapp.walkietalkiek.protocol.Identity
import java.util.concurrent.CopyOnWriteArrayList
import kotlin.math.PI
import kotlin.math.sin

class FakeAudioIo : AudioIo {
    @Volatile var sink: ((ShortArray) -> Unit)? = null
    @Volatile var source: (() -> ShortArray?)? = null

    override fun startCapture(sink: (ShortArray) -> Unit) { this.sink = sink }
    override fun stopCapture() { sink = null }
    override fun startPlayback(source: () -> ShortArray?) { this.source = source }
    override fun stopPlayback() { source = null }

    private var phase = 0
    fun emitTone(frames: Int) = repeat(frames) {
        val frame = ShortArray(AudioFormat.FRAME_SAMPLES) {
            (8000 * sin(2 * PI * 440 * (phase++) / AudioFormat.SAMPLE_RATE)).toInt().toShort()
        }
        sink?.invoke(frame)
    }

    /** Zero crossings of up to [max] pulled frames: ~17 for the 440 Hz test tone, 100+ for noise. */
    fun pullCrossings(max: Int): List<Int> {
        val out = mutableListOf<Int>()
        repeat(max) {
            val frame = source?.invoke() ?: return out
            if (frame.maxOf { kotlin.math.abs(it.toInt()) } > 1000) {
                out += (1 until frame.size).count { (frame[it - 1] < 0) != (frame[it] < 0) }
            }
        }
        return out
    }

    /** Pulls up to [max] frames like a playback thread would; returns how many were audible. */
    fun pullAudible(max: Int): Int {
        var audible = 0
        repeat(max) {
            val frame = source?.invoke() ?: return audible
            if (frame.maxOf { kotlin.math.abs(it.toInt()) } > 1000) audible++
        }
        return audible
    }
}

class LinkEngineTest {

    private val fast = EngineTiming(
        backoffMs = listOf(50L, 100L, 200L),
        stableSessionMs = 500L
    )
    private val engines = mutableListOf<LinkEngine>()
    private val collectors = CoroutineScope(SupervisorJob() + Dispatchers.Default)

    private fun engine(identity: Identity = Identity.generate(), name: String, io: AudioIo = FakeAudioIo(), port: Int = 0, manual: Boolean = false, timing: EngineTiming = fast) =
        LinkEngine(identity, name, io, listenPort = port, timing = timing, log = { println("[$name] $it") }, manualSessions = manual)
            .also { engines += it }

    private fun recordEvents(engine: LinkEngine): MutableList<LinkEvent> {
        val list = CopyOnWriteArrayList<LinkEvent>()
        collectors.launch { engine.events.collect { list += it } }
        return list
    }

    private fun awaitState(engine: LinkEngine, timeoutMs: Long = 5_000, predicate: (LinkState) -> Boolean): LinkState =
        runBlocking { withTimeout(timeoutMs) { engine.state.first(predicate) } }

    private fun awaitCondition(timeoutMs: Long = 5_000, condition: () -> Boolean) = runBlocking {
        withTimeout(timeoutMs) { while (!condition()) delay(10) }
    }

    private fun peerOf(engine: LinkEngine) = PeerConfig(host = "127.0.0.1", port = engine.boundTcpPort)

    private fun connectedPair(): Triple<LinkEngine, LinkEngine, Pair<FakeAudioIo, FakeAudioIo>> {
        val ioA = FakeAudioIo()
        val ioB = FakeAudioIo()
        val a = engine(name = "A", io = ioA)
        val b = engine(name = "B", io = ioB)
        b.setAcceptNewPeers(true)
        b.start()
        a.start()
        a.setPeer(peerOf(b))
        awaitState(a) { (it as? LinkState.Connected)?.chatCode != null }
        awaitState(b) { (it as? LinkState.Connected)?.chatCode != null }
        return Triple(a, b, ioA to ioB)
    }

    @After
    fun tearDown() {
        engines.forEach { it.stop() }
        collectors.cancel()
    }

    @Test
    fun `pairing connects both sides and pins keys`() {
        val a = engine(name = "A")
        val b = engine(name = "B")
        val eventsA = recordEvents(a)
        val eventsB = recordEvents(b)
        b.setAcceptNewPeers(true)
        b.start()
        a.start()
        a.setPeer(peerOf(b))

        val stateA = awaitState(a) { it is LinkState.Connected } as LinkState.Connected
        val stateB = awaitState(b) { it is LinkState.Connected } as LinkState.Connected
        assertArrayEquals(b.localPeerKey, stateA.peer.identityKey)
        assertArrayEquals(a.localPeerKey, stateB.peer.identityKey)
        assertEquals("B", stateA.peer.displayName)
        awaitCondition { eventsA.any { it is LinkEvent.PeerTrusted } && eventsB.any { it is LinkEvent.PeerTrusted } }
        awaitCondition { (a.state.value as? LinkState.Connected)?.rttMs != null }
    }

    @Test
    fun `unknown device is rejected when not pairing`() {
        val a = engine(name = "A")
        val b = engine(name = "B")
        val eventsA = recordEvents(a)
        val eventsB = recordEvents(b)
        b.start()
        a.start()
        a.setPeer(peerOf(b))

        awaitCondition { eventsB.any { it is LinkEvent.ConnectionRequest } }
        awaitCondition { eventsA.any { it is LinkEvent.RejectedByPeer } }
        Thread.sleep(300)
        assertTrue("A must never think it is connected", eventsA.none { it is LinkEvent.PeerTrusted })
        assertTrue(a.state.value !is LinkState.Connected)
        assertTrue(b.state.value is LinkState.Waiting)
    }

    @Test
    fun `pairing mode admits a new device even when another contact is selected`() {
        val aId = Identity.generate()
        val b = engine(name = "B")
        val a = engine(identity = aId, name = "A")
        val eventsB = recordEvents(b)
        // B has selected some other, unrelated contact.
        b.start()
        b.setPeer(PeerConfig(host = "127.0.0.1", port = 1, pinnedKey = Identity.generate().publicKey))
        a.start()
        a.setPeer(peerOf(b))

        // Not in pairing mode: refused, as before.
        awaitCondition { eventsB.any { it is LinkEvent.ConnectionRequest } }
        assertTrue(b.state.value !is LinkState.Connected)

        // The add-contact screen opens: pairing mode admits A and B reports it as a new contact.
        b.setAcceptNewPeers(true)
        awaitState(b) { it is LinkState.Connected }
        awaitCondition { eventsB.any { it is LinkEvent.PeerTrusted } }
        assertTrue((b.state.value as LinkState.Connected).peer.keyHex == Identity.toHex(aId.publicKey))
    }

    @Test
    fun `an unknown device that dials is reported as a connection request with its identity`() {
        val aId = Identity.generate()
        val a = engine(identity = aId, name = "Ahmad")
        val b = engine(name = "B")
        val eventsB = recordEvents(b)
        b.start()
        a.start()
        a.setPeer(peerOf(b))

        awaitCondition { eventsB.any { it is LinkEvent.ConnectionRequest } }
        val request = eventsB.filterIsInstance<LinkEvent.ConnectionRequest>().first().peer
        assertEquals("Ahmad", request.displayName)
        assertEquals(Identity.toHex(aId.publicKey), request.keyHex)
        assertTrue(b.state.value !is LinkState.Connected)
    }

    @Test
    fun `accepting a request lets the device connect on its next attempt`() {
        val aId = Identity.generate()
        val a = engine(identity = aId, name = "A")
        val b = engine(name = "B")
        val eventsB = recordEvents(b)
        b.start()
        a.start()
        a.setPeer(peerOf(b))
        awaitCondition { eventsB.any { it is LinkEvent.ConnectionRequest } }

        // The user on B taps Accept: A's key is pinned as B's contact.
        b.setPeer(PeerConfig(host = "127.0.0.1", port = a.boundTcpPort, pinnedKey = aId.publicKey))

        awaitState(b, timeoutMs = 10_000) { it is LinkState.Connected }
        awaitState(a, timeoutMs = 10_000) { it is LinkState.Connected }
    }

    @Test
    fun `removing a contact tells the other phone before disconnecting`() {
        val (a, b, _) = connectedPair()
        val eventsB = recordEvents(b)
        val bKey = (a.state.value as LinkState.Connected).peer.identityKey

        a.removePeer(bKey, null)

        awaitCondition { eventsB.any { it is LinkEvent.RemovedByPeer } }
        awaitState(a) { it !is LinkState.Connected }
    }

    @Test
    fun `the chosen avatar is announced on connect`() {
        val a = engine(name = "A")
        val b = engine(name = "B")
        a.setAvatar(7)
        val eventsB = recordEvents(b)
        b.setAcceptNewPeers(true)
        b.start()
        a.start()
        a.setPeer(peerOf(b))

        awaitCondition { eventsB.any { it is LinkEvent.PeerAvatar } }
        assertEquals(7, eventsB.filterIsInstance<LinkEvent.PeerAvatar>().first().avatarId)
    }

    @Test
    fun `changing the avatar while connected tells the contact`() {
        val (a, b, _) = connectedPair()
        val eventsB = recordEvents(b)
        a.setAvatar(5)
        awaitCondition { eventsB.any { it is LinkEvent.PeerAvatar && it.avatarId == 5 } }
    }

    @Test
    fun `discovery finds a discoverable phone and never lists itself`() {
        val a = engine(name = "alice")
        val b = engine(name = "bob")
        a.setAvatar(5)
        a.start(); b.start()
        try {
            val found = runBlocking { b.discover(listOf("127.0.0.1"), listenMs = 600, udpPort = a.boundUdpPort) }
            assertEquals(1, found.size)
            assertEquals("alice", found[0].name)
            assertEquals(a.boundTcpPort, found[0].port)
            assertEquals(5, found[0].avatarId)
            assertEquals(Identity.toHex(a.localPeerKey), found[0].keyHex)
            // probing yourself finds nobody
            assertEquals(0, runBlocking { b.discover(listOf("127.0.0.1"), listenMs = 600, udpPort = b.boundUdpPort) }.size)
        } finally {
            a.stop(); b.stop()
        }
    }

    @Test
    fun `a hidden phone does not answer discovery`() {
        val a = engine(name = "alice")
        val b = engine(name = "bob")
        a.discoverable = false
        a.start(); b.start()
        try {
            assertEquals(0, runBlocking { b.discover(listOf("127.0.0.1"), listenMs = 600, udpPort = a.boundUdpPort) }.size)
            a.discoverable = true
            assertEquals(1, runBlocking { b.discover(listOf("127.0.0.1"), listenMs = 2000, udpPort = a.boundUdpPort) }.size)
        } finally {
            a.stop(); b.stop()
        }
    }

    @Test
    fun `pinned key mismatch is rejected by the dialer`() {
        val a = engine(name = "A")
        val b = engine(name = "B")
        val eventsA = recordEvents(a)
        b.setAcceptNewPeers(true)
        b.start()
        a.start()
        a.setPeer(peerOf(b).copy(pinnedKey = Identity.generate().publicKey))

        awaitCondition { eventsA.any { it is LinkEvent.PeerRejected } }
        awaitState(a) { it is LinkState.Reconnecting }
    }

    @Test
    fun `push to talk carries audio and releases cleanly`() {
        val (a, b, io) = connectedPair()
        val (ioA, ioB) = io

        a.pressTalk()
        awaitState(a) { (it as? LinkState.Connected)?.floor is FloorState.Talking }
        awaitState(b) { (it as? LinkState.Connected)?.floor is FloorState.Listening }

        ioA.emitTone(25)
        awaitCondition { b.stats().receivedAudioPackets >= 20 }
        assertTrue("expected audible playback", ioB.pullAudible(25) >= 15)

        // The listener cannot grab the floor meanwhile.
        b.pressTalk()
        assertTrue((b.state.value as LinkState.Connected).floor is FloorState.Listening)

        a.releaseTalk()
        awaitState(a) { (it as? LinkState.Connected)?.floor == FloorState.Idle }
        awaitState(b) { (it as? LinkState.Connected)?.floor == FloorState.Idle }
    }

    private fun collectBursts(engine: LinkEngine): MutableList<RecordedBurst> {
        val out = java.util.concurrent.CopyOnWriteArrayList<RecordedBurst>()
        collectors.launch(Dispatchers.Unconfined) { engine.bursts.collect { out += it } }
        return out
    }

    /** Plays the listener's audio out like the playback thread, until the burst ends. */
    private fun playOut(io: FakeAudioIo) {
        val deadline = System.currentTimeMillis() + 4_000
        while (System.currentTimeMillis() < deadline) {
            io.source?.invoke() ?: return
            Thread.sleep(5)
        }
    }

    @Test
    fun `both phones keep the audio of a burst and it can be saved and read back`() {
        val (a, b, io) = connectedPair()
        val sent = collectBursts(a)
        val heard = collectBursts(b)
        talkOnce(a, b, io.first)
        a.releaseTalk()
        awaitState(a) { (it as? LinkState.Connected)?.floor == FloorState.Idle }
        awaitState(b) { (it as? LinkState.Connected)?.floor == FloorState.Idle }
        playOut(io.second)
        awaitCondition { sent.size == 1 && heard.size == 1 }

        assertTrue(sent[0].outgoing)
        assertFalse(heard[0].outgoing)
        assertEquals(Identity.toHex(b.localPeerKey), sent[0].peerKey)
        assertEquals(Identity.toHex(a.localPeerKey), heard[0].peerKey)
        assertTrue("sender kept ${sent[0].frames?.size}", (sent[0].frames?.size ?: 0) >= 25)
        assertTrue("listener kept ${heard[0].frames?.size}", (heard[0].frames?.size ?: 0) >= 10)

        val file = java.io.ByteArrayOutputStream().also { RecordingFormat.write(it, heard[0].frames!!) }.toByteArray()
        val back = RecordingFormat.read(file.inputStream())!!
        assertEquals(heard[0].frames!!.size, back.size)
        assertTrue(back.indices.all { back[it].contentEquals(heard[0].frames!![it]) })
    }

    @Test
    fun `with recording off a burst is still reported but without audio`() {
        val (a, b, io) = connectedPair()
        a.recordAudio = false
        b.recordAudio = false
        val sent = collectBursts(a)
        val heard = collectBursts(b)
        talkOnce(a, b, io.first)
        a.releaseTalk()
        awaitState(b) { (it as? LinkState.Connected)?.floor == FloorState.Idle }
        playOut(io.second)
        awaitCondition { sent.size == 1 && heard.size == 1 }
        assertNull(sent[0].frames)
        assertNull(heard[0].frames)
    }

    private fun talkOnce(a: LinkEngine, b: LinkEngine, ioA: FakeAudioIo) {
        a.pressTalk()
        awaitState(a) { (it as? LinkState.Connected)?.floor is FloorState.Talking }
        awaitState(b) { (it as? LinkState.Connected)?.floor is FloorState.Listening }
        ioA.emitTone(30)
        awaitCondition { b.stats().receivedAudioPackets >= 25 }
    }

    private val sharedKey = pro.devapp.walkietalkiek.protocol.AudioCipher.deriveKey("test passphrase one")
    private val otherKey = pro.devapp.walkietalkiek.protocol.AudioCipher.deriveKey("test passphrase two")

    @Test
    fun `encrypted audio with the same key is heard as the tone`() {
        val (a, b, io) = connectedPair()
        a.setAudioKey(sharedKey)
        b.setAudioKey(sharedKey)
        talkOnce(a, b, io.first)
        val crossings = io.second.pullCrossings(30)
        assertTrue("expected audible audio", crossings.size >= 15)
        assertTrue("expected the clean tone, got $crossings", crossings.all { it < 40 })
        assertEquals(AudioSecurity.ON, b.audioSecurity.value)
    }

    @Test
    fun `a different key is heard as noise and flagged`() {
        val (a, b, io) = connectedPair()
        a.setAudioKey(sharedKey)
        b.setAudioKey(otherKey)
        talkOnce(a, b, io.first)
        val crossings = io.second.pullCrossings(30)
        assertTrue("expected audible static", crossings.size >= 15)
        assertTrue("expected noise, got $crossings", crossings.all { it > 60 })
        assertEquals(AudioSecurity.MISMATCH, b.audioSecurity.value)
    }

    @Test
    fun `encrypted sender and plain receiver gives noise on the plain side`() {
        val (a, b, io) = connectedPair()
        a.setAudioKey(sharedKey)
        talkOnce(a, b, io.first)
        val crossings = io.second.pullCrossings(30)
        assertTrue(crossings.size >= 15)
        assertTrue("expected noise, got $crossings", crossings.all { it > 60 })
        assertEquals(AudioSecurity.MISMATCH, b.audioSecurity.value)
    }

    @Test
    fun `plain sender and encrypting receiver gives noise on the encrypted side`() {
        val (a, b, io) = connectedPair()
        b.setAudioKey(sharedKey)
        talkOnce(a, b, io.first)
        val crossings = io.second.pullCrossings(30)
        assertTrue(crossings.size >= 15)
        assertTrue("expected noise, got $crossings", crossings.all { it > 60 })
        assertEquals(AudioSecurity.MISMATCH, b.audioSecurity.value)
    }

    @Test
    fun `audio captured before the grant is not lost`() {
        val (a, b, io) = connectedPair()
        val (ioA, _) = io
        a.pressTalk()
        awaitCondition { ioA.sink != null }
        // Capture has started; the grant may not have arrived yet.
        ioA.emitTone(5)
        awaitState(a) { (it as? LinkState.Connected)?.floor is FloorState.Talking }
        awaitCondition { b.stats().receivedAudioPackets >= 5 }
    }

    @Test
    fun `text messages are delivered and acknowledged`() {
        val (a, b, _) = connectedPair()
        val eventsA = recordEvents(a)
        val eventsB = recordEvents(b)
        val id = a.sendText("hello from A")!!
        awaitCondition { eventsB.any { it is LinkEvent.TextReceived && it.text == "hello from A" && it.messageId == id } }
        awaitCondition { eventsA.any { it is LinkEvent.TextDelivered && it.messageId == id } }
    }

    @Test
    fun `both phones show the same end to end code`() {
        val (a, b, _) = connectedPair()
        val codeA = (a.state.value as LinkState.Connected).chatCode
        val codeB = (b.state.value as LinkState.Connected).chatCode
        assertEquals(codeA, codeB)
        assertTrue(Regex("[0-9A-F]{4} [0-9A-F]{4} [0-9A-F]{4}").matches(codeA!!))
    }

    @Test
    fun `an audio key offer arrives only through the encrypted channel`() {
        val (a, b, _) = connectedPair()
        val eventsB = recordEvents(b)
        assertTrue(a.sendAudioKey("K7QF-2MXD-9RTA-HJ4N-W8PC"))
        awaitCondition { eventsB.any { it is LinkEvent.AudioKeyReceived && it.passphrase == "K7QF-2MXD-9RTA-HJ4N-W8PC" } }
    }

    @Test
    fun `chat is refused while the end to end key is missing`() {
        val a = engine(name = "A")
        assertNull(a.sendText("nobody to hear this"))
        assertFalse(a.sendAudioKey("K7QF-2MXD-9RTA-HJ4N-W8PC"))
    }

    // ------------------------------------------------------------ sessions on request

    /** Two phones that know each other as contacts but are not connected: nothing dials by itself. */
    private fun contactsPair(timing: EngineTiming = fast): Triple<LinkEngine, LinkEngine, Pair<FakeAudioIo, FakeAudioIo>> {
        val ioA = FakeAudioIo()
        val ioB = FakeAudioIo()
        val idA = Identity.generate()
        val idB = Identity.generate()
        val a = engine(idA, name = "A", io = ioA, manual = true, timing = timing)
        val b = engine(idB, name = "B", io = ioB, manual = true, timing = timing)
        a.setTrustedKeys(listOf(idB.publicKey))
        b.setTrustedKeys(listOf(idA.publicKey))
        b.start()
        a.start()
        a.setPeer(PeerConfig(host = "127.0.0.1", port = b.boundTcpPort, pinnedKey = idB.publicKey))
        b.setPeer(PeerConfig(host = "127.0.0.1", port = a.boundTcpPort, pinnedKey = idA.publicKey))
        return Triple(a, b, ioA to ioB)
    }

    @Test
    fun `nothing connects until someone calls`() {
        val (a, b, _) = contactsPair()
        Thread.sleep(1_200)
        assertTrue(a.state.value is LinkState.Waiting)
        assertTrue(b.state.value is LinkState.Waiting)
    }

    @Test
    fun `a call rings the other phone and an accepted call opens the session`() {
        val (a, b, io) = contactsPair()
        val eventsB = recordEvents(b)
        a.call()
        awaitState(a) { it is LinkState.Calling }
        awaitState(b) { it is LinkState.Ringing }
        assertTrue(eventsB.any { it is LinkEvent.IncomingCall })
        // Nothing works before the answer.
        assertNull(a.sendText("too early"))
        b.acceptCall()
        awaitState(a) { (it as? LinkState.Connected)?.chatCode != null }
        awaitState(b) { (it as? LinkState.Connected)?.chatCode != null }
        // And now push-to-talk works.
        talkOnce(a, b, io.first)
    }

    @Test
    fun `a declined call ends without a session`() {
        val (a, b, _) = contactsPair()
        val eventsA = recordEvents(a)
        a.call()
        awaitState(b) { it is LinkState.Ringing }
        b.declineCall()
        awaitCondition { eventsA.any { it is LinkEvent.CallEnded && it.outcome == CallOutcome.DECLINED } }
        awaitState(a) { it is LinkState.Waiting }
        awaitState(b) { it is LinkState.Waiting }
    }

    @Test
    fun `cancelling tells the other phone so the ring stops`() {
        val (a, b, _) = contactsPair()
        val eventsB = recordEvents(b)
        a.call()
        awaitState(b) { it is LinkState.Ringing }
        a.cancelCall()
        awaitCondition { eventsB.any { it is LinkEvent.CallEnded && it.outcome == CallOutcome.MISSED } }
        awaitState(a) { it is LinkState.Waiting }
        awaitState(b) { it is LinkState.Waiting }
    }

    @Test
    fun `ending a session leaves both phones idle and the contact stays`() {
        val (a, b, _) = contactsPair()
        val eventsB = recordEvents(b)
        a.call()
        awaitState(b) { it is LinkState.Ringing }
        b.acceptCall()
        awaitState(a) { it is LinkState.Connected }
        awaitState(b) { it is LinkState.Connected }
        a.endSession()
        awaitState(a) { it is LinkState.Waiting }
        awaitState(b) { it is LinkState.Waiting }
        assertTrue(eventsB.any { it is LinkEvent.CallEnded && it.outcome == CallOutcome.ENDED_BY_PEER })
        // They can call again right away.
        b.call()
        awaitState(a) { it is LinkState.Ringing }
        a.acceptCall()
        awaitState(b) { it is LinkState.Connected }
    }

    @Test
    fun `an unanswered call is withdrawn after the timeout`() {
        val (a, b, _) = contactsPair(fast.copy(callTimeoutMs = 600))
        val eventsA = recordEvents(a)
        val eventsB = recordEvents(b)
        a.call()
        awaitState(b) { it is LinkState.Ringing }
        awaitCondition { eventsA.any { it is LinkEvent.CallEnded && it.outcome == CallOutcome.NO_ANSWER } }
        awaitCondition { eventsB.any { it is LinkEvent.CallEnded && it.outcome == CallOutcome.MISSED } }
        awaitState(b) { it is LinkState.Waiting }
    }

    @Test
    fun `calling someone who is offline is reported`() {
        val (a, b, _) = contactsPair()
        val eventsA = recordEvents(a)
        b.stop()
        a.call()
        awaitCondition { eventsA.any { it is LinkEvent.CallEnded && it.outcome == CallOutcome.UNREACHABLE } }
        awaitState(a) { it is LinkState.Waiting }
    }

    @Test
    fun `a phone in a session is busy for other callers`() {
        val ioA = FakeAudioIo()
        val idA = Identity.generate(); val idB = Identity.generate(); val idC = Identity.generate()
        val a = engine(idA, name = "A", io = ioA, manual = true)
        val b = engine(idB, name = "B", manual = true)
        val c = engine(idC, name = "C", manual = true)
        a.setTrustedKeys(listOf(idB.publicKey, idC.publicKey))
        b.setTrustedKeys(listOf(idA.publicKey)); c.setTrustedKeys(listOf(idA.publicKey))
        a.start(); b.start(); c.start()
        b.setPeer(PeerConfig("127.0.0.1", a.boundTcpPort, idA.publicKey))
        c.setPeer(PeerConfig("127.0.0.1", a.boundTcpPort, idA.publicKey))
        val eventsC = recordEvents(c)
        b.call()
        awaitState(a) { it is LinkState.Ringing }
        a.acceptCall()
        awaitState(a) { it is LinkState.Connected }
        c.call()
        awaitCondition { eventsC.any { it is LinkEvent.CallEnded && it.outcome == CallOutcome.BUSY } }
        assertTrue(a.state.value is LinkState.Connected)
    }

    @Test
    fun `when both phones call each other the session opens without asking`() {
        val (a, b, _) = contactsPair()
        a.call()
        b.call()
        awaitState(a, 8_000) { it is LinkState.Connected }
        awaitState(b, 8_000) { it is LinkState.Connected }
    }

    @Test
    fun `a contact other than the selected one can call`() {
        val idA = Identity.generate(); val idB = Identity.generate(); val idOther = Identity.generate()
        val a = engine(idA, name = "A", manual = true)
        val b = engine(idB, name = "B", manual = true)
        a.setTrustedKeys(listOf(idB.publicKey, idOther.publicKey))
        b.setTrustedKeys(listOf(idA.publicKey))
        a.start(); b.start()
        // A has selected someone else; B is only a saved contact.
        a.setPeer(PeerConfig("127.0.0.1", 1, idOther.publicKey))
        b.setPeer(PeerConfig("127.0.0.1", a.boundTcpPort, idA.publicKey))
        b.call()
        awaitState(a) { it is LinkState.Ringing }
        a.acceptCall()
        awaitState(a) { it is LinkState.Connected }
        awaitState(b) { it is LinkState.Connected }
    }

    @Test
    fun `dialer reconnects after the peer restarts`() {
        val identityB = Identity.generate()
        val a = engine(name = "A")
        val b = engine(identityB, name = "B")
        b.setAcceptNewPeers(true)
        b.start()
        a.start()
        val port = b.boundTcpPort
        a.setPeer(peerOf(b))
        awaitState(a) { it is LinkState.Connected }

        b.stop()
        awaitState(a) { it !is LinkState.Connected }

        val b2 = engine(identityB, name = "B2", port = port)
        b2.setPeer(PeerConfig(host = null, pinnedKey = a.localPeerKey))
        b2.start()
        val state = awaitState(a, 10_000) { it is LinkState.Connected } as LinkState.Connected
        assertArrayEquals(identityB.publicKey, state.peer.identityKey)
    }

    @Test
    fun `simultaneous dialing settles on one stable connection`() {
        val identityA = Identity.generate()
        val identityB = Identity.generate()
        val a = engine(identityA, name = "A")
        val b = engine(identityB, name = "B")
        val eventsA = recordEvents(a)
        a.start()
        b.start()
        a.setPeer(peerOf(b).copy(pinnedKey = identityB.publicKey))
        b.setPeer(peerOf(a).copy(pinnedKey = identityA.publicKey))

        awaitState(a) { it is LinkState.Connected }
        awaitState(b) { it is LinkState.Connected }
        Thread.sleep(1_500)
        assertTrue(a.state.value is LinkState.Connected)
        assertTrue(b.state.value is LinkState.Connected)
        // At most one replacement during glare resolution, then stable.
        assertTrue(eventsA.count { it is LinkEvent.Disconnected } <= 1)

        // And the surviving connection really works.
        val id = a.sendText("still here")!!
        awaitCondition { eventsA.any { it is LinkEvent.TextDelivered && it.messageId == id } }
    }

    @Test
    fun `opus round trip keeps a tone audible`() {
        val encoder = OpusFrameEncoder()
        val decoder = OpusFrameDecoder()
        var phase = 0
        var audible = 0
        repeat(20) {
            val pcm = ShortArray(AudioFormat.FRAME_SAMPLES) {
                (8000 * sin(2 * PI * 440 * (phase++) / AudioFormat.SAMPLE_RATE)).toInt().toShort()
            }
            val packet = encoder.encode(pcm)
            assertTrue("packet ${packet.size} bytes", packet.size in 1..200)
            if (decoder.decode(packet).maxOf { kotlin.math.abs(it.toInt()) } > 1000) audible++
        }
        assertTrue(audible >= 15)
        assertEquals(AudioFormat.FRAME_SAMPLES, decoder.conceal().size)
    }
}
