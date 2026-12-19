package pro.devapp.walkietalkiek.engine

import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.withContext
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull
import pro.devapp.walkietalkiek.protocol.AudioCipher
import pro.devapp.walkietalkiek.protocol.AudioPacket
import pro.devapp.walkietalkiek.protocol.Discovery
import pro.devapp.walkietalkiek.protocol.ControlMessage
import pro.devapp.walkietalkiek.protocol.FloorController
import pro.devapp.walkietalkiek.protocol.ChatCipher
import pro.devapp.walkietalkiek.protocol.FloorEffect
import pro.devapp.walkietalkiek.protocol.FloorFailure
import pro.devapp.walkietalkiek.protocol.FloorState
import pro.devapp.walkietalkiek.protocol.GoodbyeReason
import pro.devapp.walkietalkiek.protocol.Identity
import pro.devapp.walkietalkiek.protocol.ProtocolInfo
import java.io.IOException
import java.security.SecureRandom
import java.util.concurrent.atomic.AtomicLong

/** How long the "unreadable audio" warning stays after the last bad packet. */
private const val MISMATCH_HOLD_MS = 4_000L

data class EngineTiming(
    val pingIntervalMs: Long = 2_000L,
    val idleTimeoutMs: Long = 15_000L,
    val handshakeTimeoutMs: Int = 10_000,
    val connectTimeoutMs: Int = 10_000,
    val tickMs: Long = 100L,
    val backoffMs: List<Long> = listOf(500L, 1_000L, 2_000L, 4_000L, 8_000L, 15_000L),
    val stableSessionMs: Long = 10_000L,
    /** An existing connection silent for this long loses to a new duplicate. */
    val staleConnectionMs: Long = 3_000L,
    /** An outgoing session request nobody answered is withdrawn after this long. */
    val callTimeoutMs: Long = 45_000L,
    /** A connection that opened but never asked for a session is dropped after this long. */
    val requestWaitMs: Long = 5_000L
)

/**
 * The phase-1 link: one authenticated peer, TCP control + UDP Opus audio.
 *
 * All session state lives on a single actor coroutine; sockets run on IO threads and
 * post [Cmd]s to it. Public methods are thread-safe and non-blocking.
 */
class LinkEngine(
    private val identity: Identity,
    displayName: String,
    private val audioIo: AudioIo,
    private val listenPort: Int = ProtocolInfo.DEFAULT_PORT,
    private val timing: EngineTiming = EngineTiming(),
    private val clock: () -> Long = { System.nanoTime() / 1_000_000L },
    private val log: (String) -> Unit = {},
    /**
     * true (the app): nothing connects by itself. The user calls a contact, the contact accepts, and only
     * then do push-to-talk and chat work. false: the older behaviour, a link that dials and reconnects on its own.
     */
    private val manualSessions: Boolean = false
) {
    private val _state = MutableStateFlow<LinkState>(LinkState.Stopped)
    val state: StateFlow<LinkState> = _state.asStateFlow()

    private val _events = MutableSharedFlow<LinkEvent>(extraBufferCapacity = 64)
    val events: SharedFlow<LinkEvent> = _events.asSharedFlow()

    val localPeerKey: ByteArray get() = identity.publicKey
    val localFingerprint: String = Identity.fingerprint(identity.publicKey)

    /** Bound TCP port while running (useful when [listenPort] is 0). */
    @Volatile
    var boundTcpPort: Int = -1
        private set

    /** Bound UDP port while running (the discovery target in tests; real phones all use the default port). */
    @Volatile
    var boundUdpPort: Int = -1
        private set

    @Volatile private var displayName: String = displayName
    @Volatile private var peerConfig: PeerConfig? = null
    @Volatile private var acceptNewPeers: Boolean = false
    @Volatile private var trustedKeys: Set<String> = emptySet()
    @Volatile private var maxTalkMs: Long = 60_000L

    private val random = SecureRandom()
    private val textIds = AtomicLong(System.currentTimeMillis() shl 8)

    private var run: Running? = null

    // ---------------------------------------------------------------- public API

    @Synchronized
    fun start(transport: Transport = SocketTransport()) {
        if (run != null) return
        val server = transport.listenTcp(listenPort)
        val udp = try {
            transport.openUdp(listenPort)
        } catch (e: IOException) {
            server.close()
            throw e
        }
        boundTcpPort = server.localPort
        boundUdpPort = udp.localPort
        run = Running(transport, server, udp).also { it.launch() }
        log("engine started tcp=${server.localPort} udp=${udp.localPort} fp=$localFingerprint")
    }

    @Synchronized
    fun stop() {
        val r = run ?: return
        run = null
        r.shutdown()
        boundTcpPort = -1
        boundUdpPort = -1
        _state.value = LinkState.Stopped
        log("engine stopped")
    }

    /** Sets (or clears) the peer to talk to. Dropping or changing it closes a mismatched session. */
    /**
     * Removes the current contact: tells it (if connected) that we removed it, then switches to [next].
     * The message is queued ahead of the disconnect, so the other phone can drop us as well.
     */
    fun removePeer(removedKey: ByteArray?, next: PeerConfig?) {
        run?.post(Cmd.NotifyRemoved(removedKey))
        setPeer(next)
    }

    @Volatile private var avatarId: Int = 0

    /** Whether other phones may find this one. Off: discovery probes get no answer. */
    @Volatile var discoverable: Boolean = true

    private val discoveryReplies = MutableSharedFlow<Pair<String, Discovery.Reply>>(extraBufferCapacity = 64)
    private val lastProbeAnswer = HashMap<String, Long>()

    /**
     * Asks each of [hosts] "who are you?" and collects the answers for about [listenMs]. Probes go out
     * twice, because a UDP datagram can be lost and an idle NetBird peer needs a moment to wake up.
     * Returns nothing when the engine is not running. Never includes this phone itself.
     */
    suspend fun discover(
        hosts: List<String>,
        listenMs: Long = 3_000L,
        udpPort: Int = ProtocolInfo.DEFAULT_PORT
    ): List<DiscoveredPeer> {
        val r = run ?: return emptyList()
        val nonce = random.nextInt()
        val own = Identity.toHex(identity.publicKey)
        val found = LinkedHashMap<String, DiscoveredPeer>()
        coroutineScope {
            val collector = launch(start = CoroutineStart.UNDISPATCHED) {
                discoveryReplies.collect { (host, reply) ->
                    if (reply.nonce != nonce) return@collect
                    val peer = DiscoveredPeer(reply.key, reply.name, host, reply.tcpPort, reply.avatarId)
                    if (peer.keyHex != own) found[peer.keyHex] = peer
                }
            }
            repeat(2) {
                withContext(Dispatchers.IO) { hosts.forEach { r.sendProbe(it, udpPort, nonce) } }
                delay(listenMs / 2)
            }
            collector.cancel()
        }
        return found.values.toList()
    }

    /** Which built-in avatar we use; the connected contact is told right away, others on connect. */
    fun setAvatar(id: Int) {
        avatarId = id.coerceIn(0, 0xFFFF)
        run?.post(Cmd.ProfileChanged)
    }

    fun setPeer(config: PeerConfig?) {
        peerConfig = config
        run?.post(Cmd.ConfigChanged)
    }

    /** Every contact's key: these may open a session with us, not only the selected one. */
    fun setTrustedKeys(keys: Collection<ByteArray>) {
        trustedKeys = keys.map(Identity::toHex).toSet()
        run?.post(Cmd.ConfigChanged)
    }

    /** Asks the selected contact for a session. They answer with accept or decline; see [LinkState.Calling]. */
    fun call() {
        val r = run
        if (r == null) _events.tryEmit(LinkEvent.CallEnded(null, CallOutcome.UNREACHABLE, "offline")) else r.post(Cmd.Call)
    }

    /** Withdraws a request that was not answered yet; the other phone is told. */
    fun cancelCall() { run?.post(Cmd.CancelCall) }

    fun acceptCall() { run?.post(Cmd.AcceptCall) }

    fun declineCall() { run?.post(Cmd.DeclineCall) }

    /** Ends the open session (or withdraws or declines a pending one). The contact stays. */
    fun endSession() { run?.post(Cmd.EndSession) }

    /** Pairing mode: accept and pin an unknown device that connects to us. */
    fun setAcceptNewPeers(accept: Boolean) {
        acceptNewPeers = accept
        run?.post(Cmd.ConfigChanged)
    }

    fun setDisplayName(name: String) {
        displayName = name
    }

    fun setMaxTalkMs(ms: Long) {
        maxTalkMs = ms
        run?.post(Cmd.ConfigChanged)
    }

    fun pressTalk() {
        run?.post(Cmd.Press) ?: _events.tryEmit(LinkEvent.FloorFailed(FloorFailure.NOT_CONNECTED))
    }

    fun releaseTalk() {
        run?.post(Cmd.Release)
    }

    @Volatile private var audioCipher: AudioCipher? = null

    /** Keep the Opus frames of each push-to-talk burst and report them in [bursts]. */
    @Volatile var recordAudio = true

    private val _bursts = MutableSharedFlow<RecordedBurst>(extraBufferCapacity = 16)

    /** One entry per finished burst, sent or received, with its audio when [recordAudio] is on. */
    val bursts: SharedFlow<RecordedBurst> = _bursts.asSharedFlow()

    /** Wall-clock time of the last packet that could not be read (wrong key or the other side differs). */
    @Volatile private var lastUnreadableMs = 0L

    private val _audioSecurity = MutableStateFlow(AudioSecurity.OFF)
    val audioSecurity: StateFlow<AudioSecurity> = _audioSecurity.asStateFlow()

    /** The 32-byte audio key, or null to send and accept plain audio. Takes effect from the next burst. */
    fun setAudioKey(key: ByteArray?) {
        audioCipher = key?.let { AudioCipher(it) }
        lastUnreadableMs = 0L
        refreshAudioSecurity()
    }

    private fun refreshAudioSecurity() {
        _audioSecurity.value = when {
            System.currentTimeMillis() - lastUnreadableMs < MISMATCH_HOLD_MS -> AudioSecurity.MISMATCH
            audioCipher != null -> AudioSecurity.ON
            else -> AudioSecurity.OFF
        }
    }

    /** Returns the message id, or null if there is no connected peer. */
    fun sendText(text: String): Long? {
        val r = run ?: return null
        // Never in the clear: without the end-to-end key there is nothing to send with.
        if ((_state.value as? LinkState.Connected)?.chatCode == null) return null
        val id = textIds.incrementAndGet()
        r.post(Cmd.SendText(id, text))
        return id
    }

    /** Offers [passphrase] (the audio key) to the connected contact, encrypted end to end. False if that is not possible now. */
    fun sendAudioKey(passphrase: String): Boolean {
        val r = run ?: return false
        if ((_state.value as? LinkState.Connected)?.chatCode == null) return false
        r.post(Cmd.SendAudioKey(passphrase))
        return true
    }

    /** Tells the peer that message [id] (sent by them) has been seen. No-op when not connected. */
    fun sendRead(id: Long) {
        run?.post(Cmd.SendRead(id))
    }

    /** Call on Android network changes / app foreground: probes the link and retries dialing now. */
    fun onNetworkChanged() {
        run?.post(Cmd.NetworkChanged)
    }

    fun stats(): LinkStats {
        val r = run ?: return LinkStats()
        return LinkStats(
            sentAudioPackets = r.transmitter.sentPackets.get(),
            receivedAudioPackets = r.receiver.receivedPackets.get(),
            droppedAudioFrames = r.receiver.jitter.droppedFrames,
            jitterTargetFrames = r.receiver.jitter.target
        )
    }

    // ---------------------------------------------------------------- internals

    private sealed interface Cmd {
        class Authenticated(val conn: Connection, val accepted: CompletableDeferred<Boolean>) : Cmd
        class Frame(val conn: Connection, val message: ControlMessage) : Cmd
        class Closed(val conn: Connection, val cause: Throwable?) : Cmd
        class DialStatus(val state: LinkState?) : Cmd
        class SendText(val id: Long, val text: String) : Cmd
        class SendRead(val id: Long) : Cmd
        class SendAudioKey(val passphrase: String) : Cmd
        class NotifyRemoved(val removedKey: ByteArray?) : Cmd
        data object ProfileChanged : Cmd
        data object Press : Cmd
        data object Release : Cmd
        data object Tick : Cmd
        data object ConfigChanged : Cmd
        data object NetworkChanged : Cmd
        data object Call : Cmd
        data object CancelCall : Cmd
        data object AcceptCall : Cmd
        data object DeclineCall : Cmd
        data object EndSession : Cmd
        class DialDone(val error: Throwable?, val accepted: Boolean) : Cmd
    }

    private class Session(
        val conn: Connection,
        val peer: PeerInfo,
        val floor: FloorController,
        val localAudioToken: Int,
        var phase: Phase,
        /** We were calling this peer when its own call arrived: both want it, so accept without asking. */
        val mutualCall: Boolean = false,
        var phaseSinceMs: Long = 0L
    ) {
        /** Where a session stands. Without [manualSessions] it is ACTIVE from the start. */
        enum class Phase { AWAITING_REQUEST, OUTGOING, INCOMING, ACTIVE }

        /** The reason in the peer's GOODBYE, if it sent one. */
        @Volatile var lastGoodbye: GoodbyeReason? = null
        var rttMs: Long? = null
        var lastPingSentMs: Long = 0L
        var pingId: Int = 0

        /** This connection's one-off key pair for the end-to-end encrypted chat. */
        val ephemeral = ChatCipher.Ephemeral.generate()

        /** Set once the peer's signed key arrived and checked out; null = chat is not available. */
        @Volatile var chat: ChatCipher? = null
    }

    private data class DialerInput(val config: PeerConfig?, val sessionActive: Boolean, val generation: Int)

    private inner class Running(
        private val transport: Transport,
        private val server: TcpServer,
        private val udp: UdpEndpoint
    ) {
        @OptIn(ExperimentalCoroutinesApi::class)
        private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO.limitedParallelism(64))
        private val commands = Channel<Cmd>(Channel.UNLIMITED)
        private val kick = Channel<Unit>(Channel.CONFLATED)
        private val dialerInput = MutableStateFlow(DialerInput(peerConfig, false, 0))

        /** A call is being dialled (TCP and handshake in progress). Actor-confined. */
        private var dialing = false
        @Volatile private var dialCancelled = false

        val transmitter = AudioTransmitter(
            cipher = { audioCipher },
            record = { recordAudio },
            onFinished = { start, end, frames -> emitBurst(true, start, end, frames) }
        ) { bytes, host, port ->
            udp.send(bytes, host, port)
        }
        val receiver = AudioReceiver(
            audioIo, clock, cipher = { audioCipher },
            onUnreadable = {
                lastUnreadableMs = System.currentTimeMillis()
                _audioSecurity.value = AudioSecurity.MISMATCH
            },
            record = { recordAudio },
            onFinished = { start, end, frames -> emitBurst(false, start, end, frames) }
        )

        /** The contact of the burst in progress, set when it begins (the receiver finishes on another thread). */
        @Volatile private var burstPeer: PeerInfo? = null

        /** The burst belongs to the connected contact; with no session there is nobody to file it under. */
        private fun emitBurst(outgoing: Boolean, start: Long, end: Long, frames: List<ByteArray>?) {
            val peer = burstPeer ?: return
            _bursts.tryEmit(RecordedBurst(outgoing, peer.keyHex, start, end, frames))
        }

        // Actor-confined state.
        private var session: Session? = null
        private var dialStatus: LinkState? = null
        private val resolvedHosts: MutableSet<String> = java.util.concurrent.ConcurrentHashMap.newKeySet()
        @Volatile private var activeAudioToken: Int? = null

        fun post(cmd: Cmd) {
            commands.trySend(cmd)
        }

        fun launch() {
            scope.launch { actorLoop() }
            scope.launch { acceptLoop() }
            scope.launch { udpLoop() }
            if (!manualSessions) scope.launch { dialLoop() }
            scope.launch {
                while (isActive) {
                    delay(timing.tickMs)
                    post(Cmd.Tick)
                }
            }
            post(Cmd.ConfigChanged)
        }

        /** Set first thing in [shutdown]: from then on this run may no longer publish state. */
        @Volatile private var stopped = false

        fun shutdown() {
            stopped = true
            session?.conn?.close(GoodbyeReason.SHUTDOWN)
            runCatching { audioIo.stopCapture() }
            runCatching { receiver.stop() }
            transmitter.stop()
            // Release both ports now, so switching off and straight back on can rebind them.
            runCatching { server.close() }
            runCatching { udp.close() }
            // Only the already-queued GOODBYE needs a moment to flush before the scope goes away.
            scope.launch {
                delay(300)
                scope.cancel()
            }
        }

        // ------------------------------------------------------------ actor

        private suspend fun actorLoop() {
            for (cmd in commands) {
                try {
                    handle(cmd)
                } catch (e: Exception) {
                    log("actor error on $cmd: $e")
                }
                publish()
            }
        }

        private fun handle(cmd: Cmd) {
            when (cmd) {
                is Cmd.Authenticated -> onAuthenticated(cmd.conn, cmd.accepted)
                is Cmd.Frame -> onFrame(cmd.conn, cmd.message)
                is Cmd.Closed -> onClosed(cmd.conn, cmd.cause)
                is Cmd.DialStatus -> dialStatus = cmd.state
                is Cmd.SendText -> session?.takeIf { it.phase == Session.Phase.ACTIVE }?.let { s ->
                    s.chat?.let { s.conn.send(it.seal(ControlMessage.Text(cmd.id, System.currentTimeMillis(), cmd.text))) }
                }
                is Cmd.SendAudioKey -> session?.takeIf { it.phase == Session.Phase.ACTIVE }?.let { s ->
                    s.chat?.let { s.conn.send(it.seal(ControlMessage.AudioKeyShare(cmd.passphrase))) }
                }
                is Cmd.SendRead -> session?.conn?.send(ControlMessage.TextRead(cmd.id))
                Cmd.ProfileChanged -> session?.let(::sendProfile)
                is Cmd.NotifyRemoved -> session?.let { s ->
                    if (cmd.removedKey != null && s.peer.identityKey.contentEquals(cmd.removedKey)) {
                        s.conn.send(ControlMessage.ContactRemoved) // queued before the GOODBYE that follows
                    }
                }
                Cmd.Press -> {
                    val s = session?.takeIf { it.phase == Session.Phase.ACTIVE }
                    if (s == null) {
                        _events.tryEmit(LinkEvent.FloorFailed(FloorFailure.NOT_CONNECTED))
                    } else {
                        apply(s, s.floor.onPress(clock()))
                    }
                }
                Cmd.Release -> session?.takeIf { it.phase == Session.Phase.ACTIVE }?.let { apply(it, it.floor.onRelease()) }
                Cmd.Call -> onCall()
                Cmd.CancelCall, Cmd.DeclineCall, Cmd.EndSession -> session?.let { endLocal(it) } ?: run { dialCancelled = dialing }
                Cmd.AcceptCall -> session?.let { s ->
                    if (s.phase == Session.Phase.INCOMING) {
                        s.conn.send(ControlMessage.SessionAccept)
                        becomeActive(s)
                    }
                }
                is Cmd.DialDone -> {
                    dialing = false
                    val e = cmd.error
                    if (e != null || !cmd.accepted) onDialFailed(e)
                }
                Cmd.Tick -> onTick()
                Cmd.ConfigChanged -> onConfigChanged()
                Cmd.NetworkChanged -> {
                    session?.let { sendPing(it) }
                    kick.trySend(Unit)
                }
            }
        }

        private fun onConfigChanged() {
            val config = peerConfig
            val s = session
            if (s != null) {
                val pinned = config?.pinnedKey
                val known = Identity.toHex(s.peer.identityKey) in trustedKeys
                val mismatch = !known && (config == null || (pinned != null && !pinned.contentEquals(s.peer.identityKey)))
                if (mismatch) {
                    log("peer config changed; closing session with ${s.peer}")
                    if (manualSessions) endLocal(s) else s.conn.close(GoodbyeReason.NORMAL, "peer removed")
                }
                s.floor.maxTalkMs = maxTalkMs
            }
            resolvedHosts.clear()
            dialStatus = null
            updateDialer()
            kick.trySend(Unit)
        }

        private fun onAuthenticated(conn: Connection, accepted: CompletableDeferred<Boolean>) {
            val key = conn.handshake.peerKey
            val peer = PeerInfo(key, conn.handshake.peerName, conn.remoteHost)
            val config = peerConfig
            val pinned = config?.pinnedKey

            // Re-checked here: the config may have changed while the handshake ran.
            if (!isTrusted(key, conn.remoteHost, conn.dialedByLocal)) {
                log("rejecting untrusted peer $peer")
                conn.close(GoodbyeReason.UNTRUSTED_PEER)
                _events.tryEmit(LinkEvent.PeerRejected(conn.remoteHost, "untrusted identity ${peer.fingerprint}"))
                accepted.complete(false)
                return
            }

            val existing = session
            var mutual = false
            if (existing != null) {
                if (!existing.peer.identityKey.contentEquals(key)) {
                    if (acceptNewPeers && !conn.dialedByLocal) {
                        // The user is adding a contact right now: that wins over the current link.
                        closeSession(existing, "pairing a new device")
                        existing.conn.close(GoodbyeReason.NORMAL, "pairing another device")
                    } else {
                        conn.refuse(GoodbyeReason.DUPLICATE_CONNECTION, "busy with another peer")
                        accepted.complete(false)
                        return
                    }
                } else {
                    val localIsLower = Identity.compareKeys(identity.publicKey, key) < 0
                    val existingStale = clock() - existing.conn.lastReceivedMs > timing.staleConnectionMs
                    val keepNew = existingStale || conn.dialedByLocal == localIsLower
                    log("duplicate connection with $peer: keepNew=$keepNew stale=$existingStale")
                    if (!keepNew) {
                        conn.refuse(GoodbyeReason.DUPLICATE_CONNECTION)
                        accepted.complete(false)
                        return
                    }
                    // Both phones called each other: the surviving connection counts as accepted on both sides.
                    mutual = manualSessions && existing.phase == Session.Phase.OUTGOING
                    // Tear the old one down synchronously so its Closed event is ignored.
                    closeSession(existing, "replaced by a newer connection", emit = false)
                    existing.conn.close(GoodbyeReason.DUPLICATE_CONNECTION)
                }
            }

            if (!manualSessions && (pinned == null || !pinned.contentEquals(key))) {
                // Not the pinned device: either first contact (TOFU) or a new one admitted by pairing mode.
                val newDevice = pinned != null
                val host = if (newDevice) conn.remoteHost else config?.host ?: conn.remoteHost
                peerConfig = PeerConfig(host = host, port = if (newDevice) ProtocolInfo.DEFAULT_PORT else config?.port ?: ProtocolInfo.DEFAULT_PORT, pinnedKey = key)
                _events.tryEmit(LinkEvent.PeerTrusted(peer))
            }

            val floor = FloorController(
                localKey = identity.publicKey,
                peerKey = key,
                maxTalkMs = maxTalkMs,
                nextBurstId = { random.nextInt().let { if (it == 0) 1 else it } }
            )
            val phase = when {
                !manualSessions -> Session.Phase.ACTIVE
                conn.dialedByLocal -> Session.Phase.OUTGOING
                else -> Session.Phase.AWAITING_REQUEST
            }
            val s = Session(conn, peer, floor, conn.localAudioToken, phase, mutual, clock())
            session = s
            activeAudioToken = if (phase == Session.Phase.ACTIVE) s.localAudioToken else null
            dialStatus = null
            accepted.complete(true)
            conn.start(clock) { c, message -> post(Cmd.Frame(c, message)) }
            scope.launch { post(Cmd.Closed(conn, conn.closed.await())) }
            sendPing(s)
            sendProfile(s)
            runCatching { s.conn.send(s.ephemeral.offer(identity, s.peer.identityKey)) }
                .onFailure { log("key exchange offer failed: $it") }
            if (phase == Session.Phase.OUTGOING) {
                s.conn.send(ControlMessage.SessionRequest)
                if (dialCancelled) post(Cmd.CancelCall)
            }
            updateDialer()
            log("connected to $peer (dialed=${conn.dialedByLocal}, v${conn.handshake.version}, $phase)")
        }

        /** The user pressed call: dial the selected contact once. */
        private fun onCall() {
            val s = session
            if (s != null) {
                // They are already calling us: answering their call is what the user means.
                if (s.phase == Session.Phase.INCOMING) {
                    s.conn.send(ControlMessage.SessionAccept)
                    becomeActive(s)
                }
                return
            }
            val config = peerConfig
            val host = config?.host
            if (host == null) {
                _events.tryEmit(LinkEvent.CallEnded(null, CallOutcome.UNREACHABLE, "no contact selected"))
                return
            }
            if (dialing) return
            dialing = true
            dialCancelled = false
            scope.launch { dialOnce(host, config.port) }
        }

        private suspend fun dialOnce(host: String, port: Int) {
            var socket: TcpStream? = null
            var error: Throwable? = null
            var accepted = false
            try {
                socket = transport.connectTcp(host, port, timing.connectTimeoutMs)
                resolvedHosts += socket.remoteHost
                accepted = authenticate(socket, dialedByLocal = true) != null
            } catch (e: Exception) {
                runCatching { socket?.close() }
                error = e
                log("call to $host:$port failed: ${e.message}")
            }
            post(Cmd.DialDone(error, accepted))
        }

        private fun onDialFailed(error: Throwable?) {
            val outcome = when {
                error is HandshakeException && error.remote && error.reason == GoodbyeReason.UNTRUSTED_PEER -> CallOutcome.UNKNOWN_TO_PEER
                error is HandshakeException && error.remote && error.reason == GoodbyeReason.DUPLICATE_CONNECTION -> CallOutcome.BUSY
                else -> CallOutcome.UNREACHABLE
            }
            if (!dialCancelled) _events.tryEmit(LinkEvent.CallEnded(null, outcome, error?.message.orEmpty()))
        }

        /** The session is open: audio and chat may flow, and a new or unpinned peer is pinned. */
        private fun becomeActive(s: Session) {
            s.phase = Session.Phase.ACTIVE
            s.phaseSinceMs = clock()
            activeAudioToken = s.localAudioToken
            val config = peerConfig
            val pinned = config?.pinnedKey
            if (pinned == null || !pinned.contentEquals(s.peer.identityKey)) {
                // First contact by address (TOFU), or a contact that is not the selected one calling us.
                val newDevice = pinned != null
                val host = if (newDevice) s.conn.remoteHost else config?.host ?: s.conn.remoteHost
                val port = if (newDevice) ProtocolInfo.DEFAULT_PORT else config?.port ?: ProtocolInfo.DEFAULT_PORT
                peerConfig = PeerConfig(host = host, port = port, pinnedKey = s.peer.identityKey)
                _events.tryEmit(LinkEvent.PeerTrusted(s.peer))
            }
            log("session with ${s.peer} is open")
        }

        /** The user ends, withdraws or declines. The other phone is told first, then the connection closes. */
        private fun endLocal(s: Session) {
            when (s.phase) {
                Session.Phase.ACTIVE -> s.conn.send(ControlMessage.SessionEnd)
                Session.Phase.OUTGOING -> s.conn.send(ControlMessage.SessionCancel)
                Session.Phase.INCOMING -> s.conn.send(ControlMessage.SessionDecline)
                Session.Phase.AWAITING_REQUEST -> Unit
            }
            closeSession(s, "ended here", emit = false)
            s.conn.close(GoodbyeReason.NORMAL, "session ended")
        }

        /** Trust policy (docs/protocol-v1.md §3). Reads only thread-safe state. */
        fun isTrusted(key: ByteArray, remoteHost: String, dialedByLocal: Boolean): Boolean {
            val config = peerConfig
            val pinned = config?.pinnedKey
            return when {
                Identity.toHex(key) in trustedKeys -> true
                pinned != null && pinned.contentEquals(key) -> true
                // Pairing mode (the "add contact" screen is open): let a new device in even though
                // another contact is selected. Only for connections it opens itself.
                pinned != null -> acceptNewPeers && !dialedByLocal
                dialedByLocal -> true // TOFU on the address the user gave us
                config?.host != null && (config.host == remoteHost || remoteHost in resolvedHosts) -> true
                else -> acceptNewPeers
            }
        }

        private fun onFrame(conn: Connection, message: ControlMessage) {
            val s = session ?: return
            if (s.conn !== conn) return
            // Before the session is open only housekeeping and the session messages themselves are handled.
            if (s.phase != Session.Phase.ACTIVE) {
                when (message) {
                    ControlMessage.SessionRequest -> onSessionRequest(s)
                    ControlMessage.SessionAccept -> if (s.phase == Session.Phase.OUTGOING) becomeActive(s)
                    ControlMessage.SessionDecline -> if (s.phase == Session.Phase.OUTGOING) endRemote(s, CallOutcome.DECLINED, "declined")
                    ControlMessage.SessionCancel -> if (s.phase == Session.Phase.INCOMING) endRemote(s, CallOutcome.MISSED, "cancelled")
                    is ControlMessage.Ping -> conn.send(ControlMessage.Pong(message.id, message.sentAtNanos))
                    is ControlMessage.Pong -> s.rttMs = (clock() - message.echoedNanos / 1_000_000L).coerceAtLeast(0)
                    is ControlMessage.KeyExchange -> onKeyExchange(s, message)
                    is ControlMessage.Profile -> _events.tryEmit(LinkEvent.PeerAvatar(s.peer, message.avatarId))
                    is ControlMessage.Goodbye -> s.lastGoodbye = message.reason
                    else -> Unit
                }
                return
            }
            when (message) {
                ControlMessage.SessionEnd -> endRemote(s, CallOutcome.ENDED_BY_PEER, "ended by the other phone")
                ControlMessage.SessionRequest, ControlMessage.SessionAccept,
                ControlMessage.SessionDecline, ControlMessage.SessionCancel -> Unit
                is ControlMessage.Ping -> conn.send(ControlMessage.Pong(message.id, message.sentAtNanos))
                is ControlMessage.Pong -> s.rttMs = (clock() - message.echoedNanos / 1_000_000L).coerceAtLeast(0)
                // Plain text is never accepted: chat only travels inside the end-to-end envelope.
                is ControlMessage.Text -> log("ignored a plain text message from ${s.peer}")
                is ControlMessage.AudioKeyShare -> log("ignored a plain audio key from ${s.peer}")
                is ControlMessage.KeyExchange -> onKeyExchange(s, message)
                is ControlMessage.Secure -> onSecure(s, message)
                is ControlMessage.TextAck -> _events.tryEmit(LinkEvent.TextDelivered(message.messageId))
                is ControlMessage.TextRead -> _events.tryEmit(LinkEvent.TextRead(message.messageId))
                ControlMessage.ContactRemoved -> _events.tryEmit(LinkEvent.RemovedByPeer(s.peer))
                is ControlMessage.Profile -> _events.tryEmit(LinkEvent.PeerAvatar(s.peer, message.avatarId))
                is ControlMessage.Goodbye -> { s.lastGoodbye = message.reason; log("peer goodbye: ${message.reason} ${message.detail}") }
                is ControlMessage.FloorRequest,
                is ControlMessage.FloorGrant,
                is ControlMessage.FloorDeny,
                is ControlMessage.FloorRelease -> apply(s, s.floor.onMessage(message, clock()))
                else -> Unit // HELLO/AUTH after handshake, or unknown types: ignore
            }
        }

        private fun onSessionRequest(s: Session) {
            if (s.phase != Session.Phase.AWAITING_REQUEST) return
            if (s.mutualCall) {
                s.conn.send(ControlMessage.SessionAccept)
                becomeActive(s)
            } else {
                s.phase = Session.Phase.INCOMING
                s.phaseSinceMs = clock()
                _events.tryEmit(LinkEvent.IncomingCall(s.peer))
            }
        }

        /** The other phone ended, declined or withdrew: report it and close. */
        private fun endRemote(s: Session, outcome: CallOutcome, reason: String) {
            closeSession(s, reason, emit = false)
            _events.tryEmit(LinkEvent.CallEnded(s.peer, outcome, reason))
            s.conn.close(GoodbyeReason.NORMAL, reason)
        }

        private fun onKeyExchange(s: Session, message: ControlMessage.KeyExchange) {
            if (s.chat != null) return // one exchange per connection
            val cipher = try {
                s.ephemeral.complete(identity, s.peer.identityKey, message)
            } catch (e: Exception) {
                null
            }
            if (cipher == null) {
                log("key exchange with ${s.peer} refused")
                return
            }
            s.chat = cipher
            log("end-to-end chat ready with ${s.peer}, code ${cipher.code}")
        }

        private fun onSecure(s: Session, message: ControlMessage.Secure) {
            val chat = s.chat ?: return
            val inner = try {
                chat.open(message)
            } catch (e: Exception) {
                null
            } ?: run {
                log("dropped an unreadable encrypted message from ${s.peer}")
                return
            }
            when (inner) {
                is ControlMessage.Text -> {
                    s.conn.send(ControlMessage.TextAck(inner.messageId))
                    _events.tryEmit(LinkEvent.TextReceived(inner.messageId, inner.sentAtEpochMs, inner.text, s.peer))
                }
                is ControlMessage.AudioKeyShare ->
                    _events.tryEmit(LinkEvent.AudioKeyReceived(s.peer, inner.passphrase))
                else -> Unit // only chat content travels in an envelope
            }
        }

        private fun onClosed(conn: Connection, cause: Throwable?) {
            val s = session ?: return
            if (s.conn !== conn) return
            closeSession(s, cause?.message ?: "connection closed")
        }

        private fun closeSession(s: Session, reason: String, emit: Boolean = true) {
            if (session !== s) return
            apply(s, s.floor.onDisconnected())
            runCatching { audioIo.stopCapture() }
            transmitter.stop()
            receiver.stop()
            session = null
            activeAudioToken = null
            _events.tryEmit(LinkEvent.Disconnected(reason))
            if (manualSessions && emit) {
                val outcome = when (s.phase) {
                    Session.Phase.OUTGOING -> when (s.lastGoodbye) {
                        GoodbyeReason.DUPLICATE_CONNECTION -> CallOutcome.BUSY
                        else -> CallOutcome.UNREACHABLE
                    }
                    Session.Phase.INCOMING -> CallOutcome.MISSED
                    Session.Phase.ACTIVE -> CallOutcome.LOST
                    Session.Phase.AWAITING_REQUEST -> null
                }
                if (outcome != null) _events.tryEmit(LinkEvent.CallEnded(s.peer, outcome, reason))
            }
            log("disconnected from ${s.peer}: $reason")
            updateDialer()
        }

        private fun onTick() {
            refreshAudioSecurity()
            val s = session ?: return
            val now = clock()
            if (manualSessions) {
                when (s.phase) {
                    Session.Phase.AWAITING_REQUEST ->
                        if (now - s.phaseSinceMs > timing.requestWaitMs) {
                            closeSession(s, "no session request", emit = false)
                            s.conn.close(GoodbyeReason.NORMAL, "no request")
                        }
                    Session.Phase.OUTGOING ->
                        if (now - s.phaseSinceMs > timing.callTimeoutMs) {
                            s.conn.send(ControlMessage.SessionCancel)
                            closeSession(s, "no answer", emit = false)
                            _events.tryEmit(LinkEvent.CallEnded(s.peer, CallOutcome.NO_ANSWER, "no answer"))
                            s.conn.close(GoodbyeReason.NORMAL, "no answer")
                        }
                    else -> Unit
                }
                if (session !== s) return
            }
            val floorState = s.floor.state
            if (floorState is FloorState.Listening) {
                s.floor.onRemoteAudio(floorState.burstId, receiver.lastAudioMs)
            }
            apply(s, s.floor.onTick(now))
            if (now - s.lastPingSentMs >= timing.pingIntervalMs) sendPing(s)
            if (now - s.conn.lastReceivedMs > timing.idleTimeoutMs) {
                closeSession(s, "peer timed out")
                s.conn.close(GoodbyeReason.NORMAL, "idle timeout")
            }
        }

        private fun sendProfile(s: Session) {
            s.conn.send(ControlMessage.Profile(avatarId))
        }

        private fun sendPing(s: Session) {
            s.lastPingSentMs = clock()
            s.conn.send(ControlMessage.Ping(++s.pingId, s.lastPingSentMs * 1_000_000L))
        }

        private fun apply(s: Session, effects: List<FloorEffect>) {
            for (effect in effects) {
                when (effect) {
                    is FloorEffect.Send -> s.conn.send(effect.message)
                    is FloorEffect.BeginCapture -> {
                        burstPeer = s.peer
                        transmitter.begin(
                            effect.burstId,
                            AudioTarget(s.conn.remoteHost, s.conn.handshake.peerUdpPort, s.conn.handshake.peerAudioToken)
                        )
                        runCatching { audioIo.startCapture(transmitter::onPcm) }
                            .onFailure { log("startCapture failed: $it") }
                    }
                    is FloorEffect.GoLive -> transmitter.goLive(effect.burstId)
                    is FloorEffect.EndCapture -> {
                        runCatching { audioIo.stopCapture() }
                        transmitter.end(effect.burstId, effect.wasLive)
                    }
                    is FloorEffect.BeginPlayback -> { burstPeer = s.peer; receiver.begin(effect.burstId) }
                    FloorEffect.EndPlayback -> receiver.finish()
                    is FloorEffect.Failed -> _events.tryEmit(LinkEvent.FloorFailed(effect.reason))
                }
            }
        }

        private fun publish() {
            // The scope lives on for ~300 ms after shutdown so GOODBYE can flush; without this
            // guard a late tick overwrote Stopped with Reconnecting, and it stayed that way.
            if (stopped) return
            val s = session
            val config = peerConfig
            _state.value = when {
                s != null && s.phase == Session.Phase.OUTGOING -> LinkState.Calling(s.peer)
                s != null && s.phase == Session.Phase.INCOMING -> LinkState.Ringing(s.peer)
                s != null && s.phase == Session.Phase.AWAITING_REQUEST -> LinkState.Waiting(acceptNewPeers)
                s != null -> LinkState.Connected(s.peer, s.rttMs, s.floor.state, s.chat?.code)
                manualSessions -> if (dialing && !dialCancelled && config?.host != null) LinkState.Connecting("${config.host}:${config.port}", 1) else LinkState.Waiting(acceptNewPeers)
                config?.host != null -> dialStatus ?: LinkState.Connecting(config.host, 0)
                else -> LinkState.Waiting(acceptNewPeers)
            }
        }

        private fun updateDialer() {
            val current = dialerInput.value
            dialerInput.value = DialerInput(peerConfig, session != null, current.generation + 1)
        }

        // ------------------------------------------------------------ IO loops

        private fun acceptLoop() {
            while (scope.isActive) {
                val socket = try {
                    server.accept()
                } catch (e: IOException) {
                    if (server.isClosed) return
                    log("accept failed: $e")
                    continue
                }
                scope.launch { authenticate(socket, dialedByLocal = false) }
            }
        }

        /** Handshakes on [socket] and hands it to the actor. Returns the connection if accepted. */
        private suspend fun authenticate(socket: TcpStream, dialedByLocal: Boolean): Connection? {
            val token = random.nextInt()
            val remoteHost = socket.remoteHost
            return try {
                val handshake = performHandshake(
                    socket, identity, displayName, udp.localPort, token, timing.handshakeTimeoutMs, random
                ) { key -> isTrusted(key, remoteHost, dialedByLocal) }
                val conn = Connection(socket, handshake, dialedByLocal, clock(), scope, token)
                val accepted = CompletableDeferred<Boolean>()
                post(Cmd.Authenticated(conn, accepted))
                if (accepted.await()) conn else null
            } catch (e: Exception) {
                runCatching { socket.close() }
                if (e is HandshakeException && e.reason == GoodbyeReason.UNTRUSTED_PEER) {
                    val event = when {
                        e.remote -> LinkEvent.RejectedByPeer(remoteHost, e.message ?: "untrusted")
                        // An unknown device that dialled us and proved its key: let the user decide.
                        !dialedByLocal && e.peerKey != null ->
                            LinkEvent.ConnectionRequest(PeerInfo(e.peerKey, e.peerName.orEmpty(), remoteHost))
                        else -> LinkEvent.PeerRejected(remoteHost, e.message ?: "untrusted")
                    }
                    _events.tryEmit(event)
                }
                if (dialedByLocal) throw e
                log("inbound handshake failed: $e")
                null
            }
        }

        fun sendProbe(host: String, port: Int, nonce: Int) {
            runCatching { udp.send(Discovery.encodeProbe(nonce), host, port) }
        }

        private fun onDiscoveryDatagram(buffer: ByteArray, message: UdpMessage) {
            when (val m = Discovery.decode(buffer, message.length)) {
                is Discovery.Probe -> {
                    if (!discoverable || !mayAnswer(message.host)) return
                    val reply = Discovery.encodeReply(m.nonce, avatarId, boundTcpPort, identity.publicKey, displayName)
                    runCatching { udp.send(reply, message.host, message.port) }
                }
                is Discovery.Reply -> discoveryReplies.tryEmit(message.host to m)
                null -> Unit
            }
        }

        /** One answer per source per 800 ms: a chatty or hostile peer cannot make us flood the network. */
        private fun mayAnswer(host: String): Boolean = synchronized(lastProbeAnswer) {
            val now = clock()
            val last = lastProbeAnswer[host]
            if (last != null && now - last < 800L) return false
            if (lastProbeAnswer.size > 256) lastProbeAnswer.clear()
            lastProbeAnswer[host] = now
            true
        }

        private fun udpLoop() {
            val buffer = ByteArray(AudioPacket.MAX_DATAGRAM + 64)
            while (scope.isActive) {
                val message = try {
                    udp.receive(buffer)
                } catch (e: IOException) {
                    if (udp.isClosed) return
                    continue
                }
                val packet = AudioPacket.decode(buffer, message.length)
                if (packet == null) {
                    onDiscoveryDatagram(buffer, message)
                    continue
                }
                val token = activeAudioToken ?: continue
                if (packet.audioToken != token) continue
                receiver.onPacket(packet)
            }
        }

        private suspend fun dialLoop() {
            var attempt = 0
            var lastError: String? = null
            while (scope.isActive) {
                val input = dialerInput.first { it.config?.host != null && !it.sessionActive }
                val config = input.config ?: continue
                val host = config.host ?: continue
                val target = "$host:${config.port}"
                attempt++
                post(Cmd.DialStatus(LinkState.Connecting(target, attempt)))

                var sessionLastedMs = 0L
                var socket: TcpStream? = null
                try {
                    socket = transport.connectTcp(host, config.port, timing.connectTimeoutMs)
                    resolvedHosts += socket.remoteHost
                    val conn = authenticate(socket, dialedByLocal = true)
                    if (conn != null) {
                        conn.closed.await()
                        sessionLastedMs = clock() - conn.openedAtMs
                    } else {
                        lastError = "connection not accepted"
                    }
                } catch (e: Exception) {
                    runCatching { socket?.close() }
                    lastError = e.message ?: e.javaClass.simpleName
                    log("dial $target failed: $lastError")
                }

                if (sessionLastedMs >= timing.stableSessionMs) {
                    attempt = 0
                    continue
                }
                // Back off, unless someone kicks us (network change, config change).
                val base = timing.backoffMs[(attempt - 1).coerceIn(0, timing.backoffMs.lastIndex)]
                val waitMs = (base * (0.8 + random.nextDouble() * 0.4)).toLong()
                if (!dialerInput.value.sessionActive) {
                    post(Cmd.DialStatus(LinkState.Reconnecting(target, attempt, waitMs, lastError)))
                }
                withTimeoutOrNull(waitMs) { kick.receive() }
            }
        }
    }
}
