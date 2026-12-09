package pro.devapp.walkietalkiek.link

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.FlowPreview
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import pro.devapp.walkietalkiek.core.settings.AppSettingsRepository
import pro.devapp.walkietalkiek.engine.LinkEngine
import pro.devapp.walkietalkiek.engine.LinkEvent
import pro.devapp.walkietalkiek.engine.LinkState
import pro.devapp.walkietalkiek.engine.LinkStats
import pro.devapp.walkietalkiek.protocol.FloorFailure
import pro.devapp.walkietalkiek.protocol.FloorState
import pro.devapp.walkietalkiek.protocol.Identity
import pro.devapp.walkietalkiek.protocol.ProtocolInfo
import timber.log.Timber
import java.io.IOException

data class ChatMessage(
    val id: Long,
    val text: String,
    val incoming: Boolean,
    val timestampMs: Long,
    val status: Status
) {
    enum class Status { SENDING, DELIVERED, FAILED, RECEIVED }
}

/** Things the UI should tell the user about once (snackbars). */
sealed interface LinkNotice {
    data class FloorFailed(val reason: FloorFailure) : LinkNotice
    data class Paired(val name: String) : LinkNotice
    data class RejectedPeer(val address: String) : LinkNotice
    data object RejectedByPeer : LinkNotice
    data object PortInUse : LinkNotice
    data object NotConnected : LinkNotice
}

/**
 * The app's single entry point to the link: owns the [LinkEngine], persists pairing,
 * keeps chat history for the session and turns engine events into UI notices.
 * Online/offline is driven by the foreground service.
 */
class LinkRepository(
    private val identityStore: IdentityStore,
    private val prefs: LinkPreferences,
    private val settings: AppSettingsRepository,
    private val networkMonitor: NetworkMonitor,
    private val tones: TonePlayer,
    private val routes: AudioRouteManager
) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)

    private val identity: Identity by lazy { identityStore.loadOrCreate() }

    private val engine: LinkEngine by lazy {
        LinkEngine(
            identity = identity,
            displayName = prefs.deviceName.value,
            audioIo = AndroidAudioIo(routes),
            listenPort = ProtocolInfo.DEFAULT_PORT,
            log = { Timber.tag("Link").i(it) }
        ).also(::observe)
    }

    val state: StateFlow<LinkState> get() = engine.state
    val peer: StateFlow<SavedPeer?> = prefs.peer
    val deviceName: StateFlow<String> = prefs.deviceName
    val speakerEnabled: StateFlow<Boolean> = prefs.speakerEnabled
    val fingerprint: String get() = Identity.fingerprint(identity.publicKey)
    val port: Int get() = ProtocolInfo.DEFAULT_PORT

    private val _online = MutableStateFlow(false)
    val online: StateFlow<Boolean> = _online.asStateFlow()

    private val _pairingMode = MutableStateFlow(false)
    val pairingMode: StateFlow<Boolean> = _pairingMode.asStateFlow()

    private val _messages = MutableStateFlow<List<ChatMessage>>(emptyList())
    val messages: StateFlow<List<ChatMessage>> = _messages.asStateFlow()

    private val _notices = MutableSharedFlow<LinkNotice>(extraBufferCapacity = 16)
    val notices: SharedFlow<LinkNotice> = _notices.asSharedFlow()

    private val networkChanges = MutableSharedFlow<Unit>(extraBufferCapacity = 1)
    private val lastNoticeAt = mutableMapOf<Class<*>, Long>()

    // ------------------------------------------------------------------ lifecycle

    /** Starts listening/dialing. Returns false if the port could not be bound. */
    @Synchronized
    fun goOnline(): Boolean {
        if (_online.value) return true
        engine.setPeer(prefs.peer.value?.toConfig())
        engine.setAcceptNewPeers(_pairingMode.value)
        try {
            engine.start()
        } catch (e: IOException) {
            Timber.e(e, "could not start link")
            notice(LinkNotice.PortInUse)
            return false
        }
        networkMonitor.start { networkChanges.tryEmit(Unit) }
        _online.value = true
        return true
    }

    @Synchronized
    fun goOffline() {
        if (!_online.value) return
        networkMonitor.stop()
        engine.stop()
        _online.value = false
        failPendingMessages()
    }

    // ------------------------------------------------------------------ pairing

    fun connectTo(host: String, port: Int = ProtocolInfo.DEFAULT_PORT) {
        val saved = SavedPeer(host = host.trim(), port = port, keyHex = null, name = null)
        prefs.savePeer(saved)
        engine.setPeer(saved.toConfig())
    }

    fun forgetPeer() {
        prefs.savePeer(null)
        engine.setPeer(null)
        _messages.value = emptyList()
    }

    fun setPairingMode(enabled: Boolean) {
        _pairingMode.value = enabled
        engine.setAcceptNewPeers(enabled)
    }

    fun localAddresses(): List<LocalAddress> = networkMonitor.localAddresses()

    // ------------------------------------------------------------------ talk & chat

    fun pressTalk() = engine.pressTalk()

    fun releaseTalk() = engine.releaseTalk()

    fun sendText(text: String): Boolean {
        val trimmed = text.trim()
        if (trimmed.isEmpty()) return false
        val id = engine.sendText(trimmed)
        if (id == null) {
            notice(LinkNotice.NotConnected)
            return false
        }
        addMessage(ChatMessage(id, trimmed, incoming = false, System.currentTimeMillis(), ChatMessage.Status.SENDING))
        return true
    }

    fun setDeviceName(name: String) = prefs.setDeviceName(name)

    fun setSpeakerEnabled(enabled: Boolean) = prefs.setSpeakerEnabled(enabled)

    fun stats(): LinkStats = engine.stats()

    // ------------------------------------------------------------------ internals

    @OptIn(FlowPreview::class)
    private fun observe(engine: LinkEngine) {
        scope.launch { engine.events.collect(::onEvent) }
        scope.launch {
            settings.settings.collect {
                engine.setMaxTalkMs(it.talkDurationSeconds * 1_000L)
                tones.enabled = it.toneEnabled
            }
        }
        scope.launch { prefs.deviceName.collect(engine::setDisplayName) }
        scope.launch { prefs.speakerEnabled.collect { routes.speakerEnabled = it } }
        scope.launch { networkChanges.debounce(NETWORK_DEBOUNCE_MS).collect { engine.onNetworkChanged() } }
        scope.launch {
            var previous: FloorState = FloorState.Idle
            engine.state.collect { state ->
                val floor = (state as? LinkState.Connected)?.floor ?: FloorState.Idle
                when {
                    previous is FloorState.Requesting && floor is FloorState.Talking -> tones.playTalkPermit()
                    previous is FloorState.Listening && floor == FloorState.Idle -> tones.playRoger()
                }
                previous = floor
                if (state is LinkState.Connected) refreshPeerName(state.peer.displayName)
            }
        }
    }

    private fun onEvent(event: LinkEvent) {
        when (event) {
            is LinkEvent.PeerTrusted -> {
                val current = prefs.peer.value
                prefs.savePeer(
                    SavedPeer(
                        host = current?.host ?: event.peer.address,
                        port = current?.port ?: ProtocolInfo.DEFAULT_PORT,
                        keyHex = event.peer.keyHex,
                        name = event.peer.displayName
                    )
                )
                setPairingMode(false)
                notice(LinkNotice.Paired(event.peer.displayName), throttle = false)
            }
            is LinkEvent.TextReceived -> addMessage(
                ChatMessage(event.messageId, event.text, incoming = true, System.currentTimeMillis(), ChatMessage.Status.RECEIVED)
            )
            is LinkEvent.TextDelivered -> _messages.update { list ->
                list.map { if (!it.incoming && it.id == event.messageId) it.copy(status = ChatMessage.Status.DELIVERED) else it }
            }
            is LinkEvent.FloorFailed -> notice(LinkNotice.FloorFailed(event.reason), throttle = false)
            is LinkEvent.PeerRejected -> notice(LinkNotice.RejectedPeer(event.address))
            is LinkEvent.RejectedByPeer -> notice(LinkNotice.RejectedByPeer)
            is LinkEvent.Disconnected -> failPendingMessages()
        }
    }

    private fun refreshPeerName(name: String) {
        val saved = prefs.peer.value ?: return
        if (saved.name != name) prefs.savePeer(saved.copy(name = name))
    }

    private fun addMessage(message: ChatMessage) = _messages.update { (it + message).takeLast(MAX_MESSAGES) }

    private fun failPendingMessages() = _messages.update { list ->
        list.map { if (it.status == ChatMessage.Status.SENDING) it.copy(status = ChatMessage.Status.FAILED) else it }
    }

    /** Repeated connection-level notices (e.g. a forgotten peer that keeps dialing) are rate-limited. */
    private fun notice(notice: LinkNotice, throttle: Boolean = true) {
        if (throttle) {
            val now = System.currentTimeMillis()
            synchronized(lastNoticeAt) {
                val last = lastNoticeAt[notice.javaClass]
                if (last != null && now - last < NOTICE_THROTTLE_MS) return
                lastNoticeAt[notice.javaClass] = now
            }
        }
        _notices.tryEmit(notice)
    }

    private companion object {
        const val MAX_MESSAGES = 500
        const val NETWORK_DEBOUNCE_MS = 400L
        const val NOTICE_THROTTLE_MS = 30_000L
    }
}
