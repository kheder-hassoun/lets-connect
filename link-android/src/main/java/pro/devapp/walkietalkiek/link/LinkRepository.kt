package pro.devapp.walkietalkiek.link

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.FlowPreview
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.SharingStarted
import pro.devapp.walkietalkiek.engine.PeerInfo
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import pro.devapp.walkietalkiek.core.settings.AppSettingsRepository
import pro.devapp.walkietalkiek.engine.DiscoveredPeer
import pro.devapp.walkietalkiek.engine.LinkEngine
import pro.devapp.walkietalkiek.link.db.LinkDatabase
import pro.devapp.walkietalkiek.link.db.MessageEntity
import pro.devapp.walkietalkiek.link.db.TransmissionEntity
import pro.devapp.walkietalkiek.engine.SocketTransport
import pro.devapp.walkietalkiek.engine.Transport
import pro.devapp.walkietalkiek.engine.LinkEvent
import pro.devapp.walkietalkiek.engine.LinkState
import pro.devapp.walkietalkiek.engine.LinkStats
import pro.devapp.walkietalkiek.protocol.Avatars
import pro.devapp.walkietalkiek.protocol.ContactCard
import pro.devapp.walkietalkiek.protocol.FloorFailure
import pro.devapp.walkietalkiek.protocol.FloorState
import pro.devapp.walkietalkiek.protocol.Identity
import pro.devapp.walkietalkiek.protocol.ProtocolInfo
import kotlinx.coroutines.flow.mapLatest
import kotlinx.coroutines.withContext
import pro.devapp.walkietalkiek.engine.AudioSecurity
import pro.devapp.walkietalkiek.engine.CallOutcome
import pro.devapp.walkietalkiek.engine.RecordedBurst
import pro.devapp.walkietalkiek.protocol.AudioCipher
import timber.log.Timber
import java.io.IOException

data class ChatMessage(
    val id: Long,
    val text: String,
    val incoming: Boolean,
    val timestampMs: Long,
    val status: Status,
    /** Set for a saved push-to-talk recording shown in the chat; [text] is empty then. */
    val voice: VoiceClip? = null,
    val kind: Kind = Kind.TEXT
) {
    /** Stored by ordinal: only ever append. The key entries carry no text and never the key itself. */
    enum class Kind { TEXT, KEY_SENT, KEY_RECEIVED }

    /**
     * Stored by ordinal: only ever append. Outgoing: SENT (handed to the link) -> DELIVERED (the
     * other device has it) -> READ (they opened the chat). Incoming: RECEIVED (unread) -> READ.
     */
    enum class Status { SENDING, DELIVERED, FAILED, RECEIVED, SENT, READ }
}

/** A saved push-to-talk recording: the file in the recordings folder and how long it is. */
data class VoiceClip(val file: String, val durationMs: Long)

/** A message from the other device, for notifications. */
data class IncomingText(val from: String, val text: String)

/** One push-to-talk burst, as shown in the history. */
data class Transmission(
    val id: Long,
    /** true = this phone talked, false = the other device did. */
    val outgoing: Boolean,
    val startedAtMs: Long,
    val durationMs: Long,
    /** Who it was with: the contact's key and name (blank when unknown). */
    val peerKey: String = "",
    val peerName: String = ""
)

/** One chat in the conversation list: a contact, its last message and how many are unread. */
data class Conversation(
    val key: String,
    val name: String,
    val last: ChatMessage?,
    val unread: Int
)

/** An unknown device that proved its identity and asked to connect. The user accepts or declines. */
data class ConnectionRequest(
    val keyHex: String,
    val name: String,
    val address: String,
    val atMs: Long
) {
    val fingerprint: String get() = Identity.fingerprint(Identity.fromHex(keyHex))
}

/** Things the UI should tell the user about once (snackbars). */
sealed interface LinkNotice {
    data class FloorFailed(val reason: FloorFailure) : LinkNotice
    data class Paired(val name: String) : LinkNotice
    data class RejectedPeer(val address: String) : LinkNotice
    data object RejectedByPeer : LinkNotice
    data class RemovedByPeer(val name: String) : LinkNotice
    data object PortInUse : LinkNotice
    data object NotConnected : LinkNotice

    /** A call or session ended or never started. [name] is the contact it concerned. */
    data class CallEnded(val outcome: CallOutcome, val name: String) : LinkNotice

    /** The contact cannot be switched while a request or session is open. */
    data object EndSessionFirst : LinkNotice

    /** Connected, but the end-to-end key is missing: still setting up, or the other phone is an older version. */
    data object ChatNotSecure : LinkNotice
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
    private val routes: AudioRouteManager,
    private val database: LinkDatabase,
    private val audioSecrets: AudioSecretStore,
    private val recordings: RecordingStore
) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)

    init {
        // A message that was still "sending" when the app or link went away never completed.
        scope.launch(Dispatchers.IO) {
            database.messages().failAllSending(ChatMessage.Status.SENDING.ordinal, ChatMessage.Status.FAILED.ordinal)
        }
    }

    private val identity: Identity by lazy { identityStore.loadOrCreate() }

    private val engine: LinkEngine by lazy {
        LinkEngine(
            identity = identity,
            displayName = prefs.deviceName.value,
            audioIo = AndroidAudioIo(routes),
            listenPort = ProtocolInfo.DEFAULT_PORT,
            log = { Timber.tag("Link").i(it) },
            manualSessions = true
        ).also(::observe).also { it.setAvatar(myAvatarId.value) }
    }

    val state: StateFlow<LinkState> get() = engine.state

    // ------------------------------------------------------------------ audio encryption

    val recordAudio: StateFlow<Boolean> = prefs.recordAudio
    fun setRecordAudio(value: Boolean) = prefs.setRecordAudio(value)

    /** Sound for an incoming session request: null = phone default, "" = silent, else a uri. */
    val requestTone: StateFlow<String?> = prefs.requestTone
    fun setRequestTone(value: String?) = prefs.setRequestTone(value)

    /** True while the built-in shared passphrase is in use (nobody set their own). */
    val usingDefaultAudioKey: StateFlow<Boolean> = audioSecrets.passphrase
        .map { it == DEFAULT_AUDIO_PASSPHRASE }
        .stateIn(scope, SharingStarted.Eagerly, true)

    val audioEncryptionEnabled: StateFlow<Boolean> = audioSecrets.enabled
    val audioPassphrase: StateFlow<String> = audioSecrets.passphrase

    /** The key derived from the saved passphrase (null if none or too short). Derivation is slow, so it runs off the main thread. */
    @OptIn(kotlinx.coroutines.ExperimentalCoroutinesApi::class)
    private val derivedKey: StateFlow<ByteArray?> = audioSecrets.passphrase
        .mapLatest { p ->
            if (p.length >= AudioCipher.MIN_PASSPHRASE) withContext(Dispatchers.Default) { AudioCipher.deriveKey(p) } else null
        }
        .stateIn(scope, SharingStarted.Eagerly, null)

    /** Four characters the owners compare to confirm both typed the same passphrase. Null without a valid passphrase. */
    val audioCheckCode: StateFlow<String?> = derivedKey
        .map { key -> key?.let(AudioCipher::checkCode) }
        .stateIn(scope, SharingStarted.Eagerly, null)

    /** OFF, ON, or MISMATCH (audio arrived that this phone cannot read). */
    val audioSecurity: StateFlow<AudioSecurity> get() = engine.audioSecurity

    fun setAudioEncryption(enabled: Boolean) = audioSecrets.setEnabled(enabled)
    fun setAudioPassphrase(passphrase: String) = audioSecrets.setPassphrase(passphrase)

    init {
        // Keep the engine's key in step with the switch and the passphrase.
        scope.launch {
            combine(audioSecrets.enabled, derivedKey) { on, key -> if (on) key else null }
                .collect { engine.setAudioKey(it) }
        }
    }
    val peer: StateFlow<SavedPeer?> = prefs.peer

    /** Everyone saved; [peer] is the selected one. */
    val contacts: StateFlow<List<SavedPeer>> = prefs.contacts
    val onboardingDone: StateFlow<Boolean> = prefs.onboardingDone
    fun setOnboardingDone(value: Boolean) = prefs.setOnboardingDone(value)
    val deviceName: StateFlow<String> = prefs.deviceName
    val speakerEnabled: StateFlow<Boolean> = prefs.speakerEnabled

    // ------------------------------------------------------------------ discovery

    /** Whether other phones on the network may find this one. */
    val discoverable: StateFlow<Boolean> = prefs.discoverable
    fun setDiscoverable(value: Boolean) = prefs.setDiscoverable(value)

    /**
     * Asks the phones at [hosts] who they are. Returns the ones that answered, without those that are
     * already contacts. Only works while the link engine is running.
     */
    suspend fun discover(hosts: List<String>): List<DiscoveredPeer> {
        val known = contacts.value.mapNotNull { it.keyHex }.toSet()
        return engine.discover(hosts).filter { it.keyHex !in known }
    }

    /** Adds a discovered phone as a contact. Its key is pinned, so the first connection is verified. */
    fun addDiscovered(peer: DiscoveredPeer) =
        addContact(ContactCard(name = peer.name, host = peer.host, port = peer.port, keyHex = peer.keyHex))

    /** The master switch (persisted). The service follows it; see [setEnabled]. */
    val enabled: StateFlow<Boolean> = prefs.enabled

    /** Records the user's choice. Starting/stopping the service is the caller's job. */
    fun setEnabled(value: Boolean) = prefs.setEnabled(value)
    val fingerprint: String get() = Identity.fingerprint(identity.publicKey)
    val port: Int get() = ProtocolInfo.DEFAULT_PORT

    private val _online = MutableStateFlow(false)
    val online: StateFlow<Boolean> = _online.asStateFlow()

    private val _pairingMode = MutableStateFlow(false)
    val pairingMode: StateFlow<Boolean> = _pairingMode.asStateFlow()

    /** The paired device's key, or null before pairing. History is kept per device. */
    private val peerKey: String? get() = prefs.peer.value?.keyHex

    private val peerKeys = prefs.peer.map { it?.keyHex }.distinctUntilChanged()

    /** Chat with the paired device, stored on this phone so it survives restarts. */
    @OptIn(ExperimentalCoroutinesApi::class)
    val messages: StateFlow<List<ChatMessage>> = peerKeys
        .flatMapLatest { key ->
            if (key == null) flowOf(emptyList())
            else database.messages().observe(key, MAX_MESSAGES).map { rows -> rows.map { it.toChat() } }
        }
        .stateIn(scope, SharingStarted.Eagerly, emptyList())

    /** Talks with everyone, newest first. Names follow the contact list; removed contacts keep the name they had. */
    val history: StateFlow<List<Transmission>> =
        combine(prefs.contacts, database.transmissions().observeAll(MAX_HISTORY)) { contacts, rows ->
            val names = contactNames(contacts)
            rows.map {
                Transmission(it.rowId, it.outgoing, it.startedAtMs, it.durationMs, it.peerKey, names[it.peerKey] ?: it.peerName.ifBlank { shortKey(it.peerKey) })
            }
        }.stateIn(scope, SharingStarted.Eagerly, emptyList())

    /** Every contact that has a key, plus anyone with saved messages, newest conversation first. */
    val conversations: StateFlow<List<Conversation>> =
        combine(prefs.contacts, database.messages().observeRecent(MAX_ALL_MESSAGES)) { contacts, rows ->
            val names = contactNames(contacts)
            val byKey = rows.groupBy { it.peerKey }
            (names.keys + byKey.keys).map { key ->
                val msgs = byKey[key].orEmpty()
                Conversation(
                    key = key,
                    name = names[key] ?: shortKey(key),
                    last = msgs.firstOrNull()?.toChat(),
                    unread = msgs.count { it.incoming && it.status == ChatMessage.Status.RECEIVED.ordinal }
                )
            }.sortedByDescending { it.last?.timestampMs ?: 0L }
        }.stateIn(scope, SharingStarted.Eagerly, emptyList())

    /** The chat with one contact (any contact, connected or not). */
    fun messagesWith(key: String): kotlinx.coroutines.flow.Flow<List<ChatMessage>> =
        combine(
            database.messages().observe(key, MAX_MESSAGES),
            database.transmissions().observeWithAudio(key, MAX_MESSAGES)
        ) { texts, talks ->
            val voices = talks.mapNotNull { t ->
                val file = t.audioFile ?: return@mapNotNull null
                // Negative ids cannot clash with message ids.
                ChatMessage(-t.rowId - 1, "", !t.outgoing, t.startedAtMs, ChatMessage.Status.READ, VoiceClip(file, t.durationMs))
            }
            (texts.map { it.toChat() } + voices).sortedBy { it.timestampMs }
        }

    private fun contactNames(contacts: List<SavedPeer>): Map<String, String> =
        contacts.mapNotNull { c -> c.keyHex?.let { it to (c.name?.takeIf(String::isNotBlank) ?: shortKey(it)) } }.toMap()

    private fun shortKey(key: String): String =
        if (key.isBlank()) "" else runCatching { Identity.fingerprint(Identity.fromHex(key)) }.getOrDefault(key.take(8))

    /** True while the chat screen is on screen and the app is in the foreground. */
    val chatVisible = MutableStateFlow(false)

    /** Received messages that have not been seen yet (drives the badge). */
    val unreadCount: StateFlow<Int> = conversations
        .map { list -> list.sumOf { it.unread } }
        .stateIn(scope, SharingStarted.Eagerly, 0)

    /** The conversation currently open on screen (a contact's key), or null on the list. */
    val openChat = MutableStateFlow<String?>(null)

    init {
        // Looking at a chat marks its incoming messages as read, including ones that arrive meanwhile.
        scope.launch {
            combine(chatVisible, openChat, unreadCount) { visible, key, unread -> if (visible && unread > 0) key else null }
                .collect { key -> if (key != null) markRead(key) }
        }
    }

    private val _incoming = MutableSharedFlow<IncomingText>(extraBufferCapacity = 16)

    /** One event per message from the other device; the service turns these into notifications. */
    val incomingMessages: SharedFlow<IncomingText> = _incoming.asSharedFlow()

    private val _rejections = MutableSharedFlow<FloorFailure>(extraBufferCapacity = 8)

    /** The other device is talking (or won the race), so our press was refused. Drives the shake. */
    val floorRejections: SharedFlow<FloorFailure> = _rejections.asSharedFlow()

    private val _notices = MutableSharedFlow<LinkNotice>(extraBufferCapacity = 16)
    val notices: SharedFlow<LinkNotice> = _notices.asSharedFlow()

    private val networkChanges = MutableSharedFlow<Unit>(extraBufferCapacity = 1)
    private val lastNoticeAt = mutableMapOf<Class<*>, Long>()

    // ------------------------------------------------------------------ lifecycle

    /** Starts listening/dialing. Returns false if the port could not be bound. */
    @Synchronized
    fun goOnline(transport: Transport = SocketTransport()): Boolean {
        if (_online.value) return true
        engine.setPeer(prefs.peer.value?.toConfig())
        engine.setAcceptNewPeers(_pairingMode.value)
        try {
            engine.start(transport)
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

    /** Adds a contact the user typed by address. Its key is learned (and pinned) on the first connection. */
    fun addManualContact(host: String, port: Int = ProtocolInfo.DEFAULT_PORT, name: String? = null) {
        select(SavedPeer(host = host.trim(), port = port, keyHex = null, name = name?.trim()?.takeIf { it.isNotEmpty() }))
    }

    /** Adds a contact from a scanned or imported code. The key is already known, so it is pinned from the start. */
    fun addContact(card: ContactCard) {
        if (card.keyHex == Identity.toHex(identity.publicKey)) return // that is this phone
        select(SavedPeer(host = card.host, port = card.port, keyHex = card.keyHex, name = card.name.ifEmpty { null }))
    }

    /** Switches to a saved contact: from now on it is the only device we dial and accept. */
    fun selectContact(id: String) {
        // With a request or session open the selected contact is the one in it.
        if (engine.state.value.isEngaged() && prefs.peer.value?.id != id) {
            notice(LinkNotice.EndSessionFirst)
            return
        }
        prefs.selectContact(id)
        engine.setPeer(prefs.peer.value?.toConfig())
    }

    /** Removes a contact. Its chat and talk history stay in the database and come back if it is added again. */
    fun removeContact(id: String) {
        val removedKey = prefs.contacts.value.firstOrNull { it.id == id }?.keyHex?.let(Identity::fromHex)
        removedKey?.let { prefs.removeContactAvatar(Identity.toHex(it)) }
        prefs.removeContact(id)
        // If we are connected to it, it is told first so it can drop us too and stop dialling.
        engine.removePeer(removedKey, prefs.peer.value?.toConfig())
    }

    // ------------------------------------------------------------------ avatars

    /** The avatar this phone shows and announces: the chosen one, else one derived from our key. */
    val myAvatarId: StateFlow<Int> = prefs.myAvatar
        .map { chosen -> if (Avatars.isValid(chosen)) chosen else Avatars.forKey(Identity.toHex(identity.publicKey)) }
        .stateIn(scope, SharingStarted.Eagerly, 0)

    /** What each contact told us it uses, by key. Missing = derive from the contact's key. */
    val contactAvatars: StateFlow<Map<String, Int>> = prefs.contactAvatars

    /** Picks one of the built-in avatars; the connected contact is told right away. */
    fun setMyAvatar(id: Int) {
        if (!Avatars.isValid(id)) return
        prefs.setMyAvatar(id)
        engine.setAvatar(id)
    }

    // ------------------------------------------------------------------ connection requests

    private val _requests = MutableStateFlow<List<ConnectionRequest>>(emptyList())

    /** Devices waiting for the user's answer, oldest first. */
    val requests: StateFlow<List<ConnectionRequest>> = _requests.asStateFlow()

    /** Keys the user declined, ignored until the time stored here (so a retrying phone does not nag). */
    private val declinedUntil = HashMap<String, Long>()

    private fun onConnectionRequest(peer: PeerInfo) {
        val now = System.currentTimeMillis()
        if ((declinedUntil[peer.keyHex] ?: 0L) > now) return
        val existing = _requests.value.firstOrNull { it.keyHex == peer.keyHex }
        val request = ConnectionRequest(peer.keyHex, peer.displayName, peer.address, now)
        if (existing != null) {
            // Same phone retrying: keep one entry, but remember its latest address.
            _requests.value = _requests.value.map { if (it.keyHex == peer.keyHex) request.copy(atMs = existing.atMs) else it }
        } else {
            _requests.value = (_requests.value + request).takeLast(MAX_REQUESTS)
            _requestArrived.tryEmit(request)
        }
    }

    private val _requestArrived = MutableSharedFlow<ConnectionRequest>(extraBufferCapacity = 8)

    /** Emits once per new request, for the notification. */
    val requestArrived: SharedFlow<ConnectionRequest> = _requestArrived.asSharedFlow()

    /** Adds the requester as a contact and switches to it; its next attempt then connects. */
    fun acceptRequest(keyHex: String) {
        val request = _requests.value.firstOrNull { it.keyHex == keyHex } ?: return
        _requests.value = _requests.value.filterNot { it.keyHex == keyHex }
        declinedUntil.remove(keyHex)
        val existing = prefs.contacts.value.firstOrNull { it.keyHex == keyHex }
        val contact = SavedPeer(
            host = request.address,
            port = existing?.port ?: ProtocolInfo.DEFAULT_PORT,
            keyHex = keyHex,
            name = request.name.ifBlank { existing?.name }
        )
        prefs.addContact(contact)
        engine.setPeer(contact.toConfig())
        notice(LinkNotice.Paired(request.name.ifBlank { request.address }), throttle = false)
    }

    fun declineRequest(keyHex: String) {
        _requests.value = _requests.value.filterNot { it.keyHex == keyHex }
        declinedUntil[keyHex] = System.currentTimeMillis() + DECLINE_QUIET_MS
    }

    /** Removes the selected contact. */
    fun forgetPeer() {
        prefs.peer.value?.let { removeContact(it.id) }
    }

    private fun select(peer: SavedPeer) {
        prefs.addContact(peer)
        engine.setPeer(peer.toConfig())
    }

    /** The code another phone scans to add this one. [host] is this phone's reachable address. */
    fun myCard(host: String): ContactCard =
        ContactCard(prefs.deviceName.value, host, ProtocolInfo.DEFAULT_PORT, Identity.toHex(identity.publicKey))

    /** Deletes the talk history and the saved voice recordings. Text chats are kept. */
    fun clearHistory() {
        scope.launch(Dispatchers.IO) {
            recordings.delete(database.transmissions().audioFiles())
            database.transmissions().clearAll()
        }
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
            notice(if (engine.state.value is LinkState.Connected) LinkNotice.ChatNotSecure else LinkNotice.NotConnected)
            return false
        }
        addMessage(ChatMessage(id, trimmed, incoming = false, System.currentTimeMillis(), ChatMessage.Status.SENT))
        return true
    }

    // ------------------------------------------------------------------ sessions

    /** Asks the selected contact to open a session. */
    fun call() = engine.call()

    /** Withdraws our request. The other phone is told. */
    fun cancelCall() = engine.cancelCall()

    fun acceptCall() = engine.acceptCall()
    fun declineCall() = engine.declineCall()

    /** Ends the open session. The contact stays. */
    fun endSession() = engine.endSession()

    /** Who is asking for a session with us right now, if anyone. */
    val ringing: StateFlow<PeerInfo?> = engine.state
        .map { (it as? LinkState.Ringing)?.peer }
        .distinctUntilChanged { a, b -> a?.keyHex == b?.keyHex }
        .stateIn(scope, SharingStarted.Eagerly, null)

    private fun LinkState.isEngaged() =
        this is LinkState.Calling || this is LinkState.Ringing || this is LinkState.Connected || this is LinkState.Connecting

    /** The name to show for [peer]: what the user saved it as, else what it calls itself. */
    fun contactName(peer: PeerInfo?): String = nameOf(peer)

    private fun nameOf(peer: PeerInfo?): String {
        val key = peer?.keyHex ?: prefs.peer.value?.keyHex
        val saved = prefs.contacts.value.firstOrNull { it.keyHex != null && it.keyHex == key } ?: prefs.peer.value
        return saved?.name?.takeIf { it.isNotBlank() } ?: peer?.displayName?.takeIf { it.isNotBlank() } ?: saved?.host.orEmpty()
    }

    // ------------------------------------------------------------------ end-to-end chat and key sharing

    /** The end-to-end code of the current connection (same on both phones), or null when not connected or not ready. */
    val chatCode: StateFlow<String?> = engine.state
        .map { (it as? LinkState.Connected)?.chatCode }
        .distinctUntilChanged()
        .stateIn(scope, SharingStarted.Eagerly, null)

    private val _keyOffers = MutableStateFlow<Map<String, String>>(emptyMap())

    /** Contacts (by key) that offered their audio passphrase and are waiting for an answer. Kept in memory only. */
    val keyOffered: StateFlow<Set<String>> = _keyOffers
        .map { it.keys }
        .stateIn(scope, SharingStarted.Eagerly, emptySet())

    /** True if there is a passphrase that could be shared. */
    val canShareAudioKey: StateFlow<Boolean> = audioSecrets.passphrase
        .map { it.length >= AudioCipher.MIN_PASSPHRASE && it != DEFAULT_AUDIO_PASSPHRASE }
        .stateIn(scope, SharingStarted.Eagerly, false)

    /** Sends the audio passphrase to the connected contact, inside the end-to-end encrypted chat. */
    fun shareAudioKey(): Boolean {
        val passphrase = audioSecrets.passphrase.value
        if (passphrase.length < AudioCipher.MIN_PASSPHRASE || passphrase == DEFAULT_AUDIO_PASSPHRASE) return false
        val sent = engine.sendAudioKey(passphrase)
        if (!sent) {
            notice(if (engine.state.value is LinkState.Connected) LinkNotice.ChatNotSecure else LinkNotice.NotConnected)
            return false
        }
        val now = System.currentTimeMillis()
        addMessage(ChatMessage(-now, "", incoming = false, now, ChatMessage.Status.SENT, kind = ChatMessage.Kind.KEY_SENT))
        return true
    }

    /** Uses the passphrase a contact offered and turns audio encryption on. */
    fun acceptAudioKey(contactKey: String) {
        val passphrase = _keyOffers.value[contactKey] ?: return
        audioSecrets.setPassphrase(passphrase)
        audioSecrets.setEnabled(true)
        _keyOffers.value = _keyOffers.value - contactKey
    }

    fun dismissAudioKey(contactKey: String) {
        _keyOffers.value = _keyOffers.value - contactKey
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
        scope.launch { prefs.discoverable.collect { engine.discoverable = it } }
        scope.launch { prefs.recordAudio.collect { engine.recordAudio = it } }
        // Every saved contact may call us, not only the selected one.
        scope.launch {
            prefs.contacts.collect { list ->
                engine.setTrustedKeys(list.mapNotNull { c -> c.keyHex?.let { runCatching { Identity.fromHex(it) }.getOrNull() } })
            }
        }
        scope.launch { engine.bursts.collect(::onBurst) }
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
                val known = prefs.contacts.value.firstOrNull { it.keyHex == event.peer.keyHex }
                when {
                    // First connection to a contact added by address: pin its key.
                    current != null && current.keyHex == null ->
                        prefs.savePeer(current.copy(keyHex = event.peer.keyHex, name = event.peer.displayName))
                    // Someone we already know connected during pairing: just switch to them.
                    known != null -> {
                        prefs.selectContact(known.id)
                        engine.setPeer(prefs.peer.value?.toConfig())
                        setPairingMode(false)
                        return
                    }
                    // A new device admitted while the add-contact screen was open.
                    else -> prefs.addContact(
                        SavedPeer(event.peer.address, ProtocolInfo.DEFAULT_PORT, event.peer.keyHex, event.peer.displayName)
                    )
                }
                setPairingMode(false)
                notice(LinkNotice.Paired(event.peer.displayName), throttle = false)
            }
            is LinkEvent.TextReceived -> {
                addMessage(
                    ChatMessage(event.messageId, event.text, incoming = true, System.currentTimeMillis(), ChatMessage.Status.RECEIVED),
                    event.from.keyHex
                )
                _incoming.tryEmit(IncomingText(event.from.displayName, event.text))
            }
            is LinkEvent.AudioKeyReceived -> {
                val phrase = event.passphrase.trim()
                // Only from a trusted contact (the engine only connects to one) and only a sane passphrase.
                if (phrase.length in AudioCipher.MIN_PASSPHRASE..MAX_SHARED_PASSPHRASE) {
                    _keyOffers.value = _keyOffers.value + (event.peer.keyHex to phrase)
                    val now = System.currentTimeMillis()
                    addMessage(
                        ChatMessage(-now, "", incoming = true, now, ChatMessage.Status.RECEIVED, kind = ChatMessage.Kind.KEY_RECEIVED),
                        event.peer.keyHex
                    )
                }
            }
            is LinkEvent.TextDelivered -> setOutgoing(event.messageId, ChatMessage.Status.DELIVERED)
            is LinkEvent.TextRead -> setOutgoing(event.messageId, ChatMessage.Status.READ)
            is LinkEvent.FloorFailed -> when (event.reason) {
                // Shown as a shake and a buzz on the button, not as words.
                FloorFailure.BUSY, FloorFailure.COLLISION_LOST -> _rejections.tryEmit(event.reason)
                else -> notice(LinkNotice.FloorFailed(event.reason), throttle = false)
            }
            is LinkEvent.ConnectionRequest -> onConnectionRequest(event.peer)
            is LinkEvent.PeerAvatar ->
                if (Avatars.isValid(event.avatarId)) prefs.setContactAvatar(event.peer.keyHex, event.avatarId)
                else prefs.removeContactAvatar(event.peer.keyHex) // unknown to this version: use the derived one
            is LinkEvent.RemovedByPeer -> {
                // The other phone removed us: drop it too, so we stop dialling someone who refuses us.
                val contact = prefs.contacts.value.firstOrNull { it.keyHex == event.peer.keyHex }
                if (contact != null) {
                    prefs.removeContactAvatar(event.peer.keyHex)
                    prefs.removeContact(contact.id)
                    engine.setPeer(prefs.peer.value?.toConfig())
                }
                notice(LinkNotice.RemovedByPeer(contact?.name?.takeIf { it.isNotBlank() } ?: event.peer.displayName), throttle = false)
            }
            is LinkEvent.PeerRejected -> notice(LinkNotice.RejectedPeer(event.address))
            is LinkEvent.RejectedByPeer -> notice(LinkNotice.RejectedByPeer)
            is LinkEvent.Disconnected -> failPendingMessages()
            is LinkEvent.CallEnded -> notice(LinkNotice.CallEnded(event.outcome, nameOf(event.peer)), throttle = false)
            is LinkEvent.IncomingCall -> Unit // shown from [ringing]
        }
    }

    private fun setOutgoing(messageId: Long, status: ChatMessage.Status) {
        val key = peerKey ?: return
        scope.launch(Dispatchers.IO) {
            database.messages().setOutgoingStatus(key, messageId, status.ordinal)
        }
    }

    /** The user is looking at the chat: everything received so far counts as read, and the peer is told. */
    fun markRead(key: String) {
        val connectedKey = peerKey
        scope.launch(Dispatchers.IO) {
            val dao = database.messages()
            val ids = dao.unreadIds(key, ChatMessage.Status.RECEIVED.ordinal)
            if (ids.isEmpty()) return@launch
            dao.markIncomingRead(key, ChatMessage.Status.RECEIVED.ordinal, ChatMessage.Status.READ.ordinal)
            // Only the selected contact can be told; the others are not connected.
            if (key == connectedKey) ids.forEach { engine.sendRead(it) }
        }
    }

    private fun refreshPeerName(name: String) {
        val saved = prefs.peer.value ?: return
        if (saved.name != name) prefs.savePeer(saved.copy(name = name))
    }

    private fun addMessage(message: ChatMessage, forKey: String? = null) {
        val key = forKey ?: peerKey ?: return
        scope.launch(Dispatchers.IO) {
            database.messages().insert(
                MessageEntity(
                    peerKey = key,
                    messageId = message.id,
                    text = message.text,
                    incoming = message.incoming,
                    timestampMs = message.timestampMs,
                    status = message.status.ordinal,
                    kind = message.kind.ordinal
                )
            )
        }
    }

    private fun failPendingMessages() {
        scope.launch(Dispatchers.IO) {
            database.messages().failAllSending(ChatMessage.Status.SENDING.ordinal, ChatMessage.Status.FAILED.ordinal)
        }
    }

    /** A push-to-talk burst ended: log it, and keep its audio so it shows up in the conversation. */
    private fun onBurst(burst: RecordedBurst) {
        if (burst.durationMs < MIN_RECORDED_MS) return
        val name = prefs.contacts.value.firstOrNull { it.keyHex == burst.peerKey }?.name?.takeIf(String::isNotBlank)
            ?: (engine.state.value as? LinkState.Connected)?.peer?.takeIf { it.keyHex == burst.peerKey }?.displayName.orEmpty()
        scope.launch(Dispatchers.IO) {
            val file = burst.frames?.takeIf { it.isNotEmpty() }?.let(recordings::save)
            database.transmissions().insert(
                TransmissionEntity(
                    peerKey = burst.peerKey,
                    outgoing = burst.outgoing,
                    startedAtMs = burst.startedAtMs,
                    durationMs = burst.durationMs,
                    peerName = name,
                    audioFile = file
                )
            )
        }
    }

    private fun MessageEntity.toChat() = ChatMessage(
        id = messageId,
        text = text,
        incoming = incoming,
        timestampMs = timestampMs,
        status = ChatMessage.Status.entries[status.coerceIn(0, ChatMessage.Status.entries.lastIndex)],
        kind = ChatMessage.Kind.entries[kind.coerceIn(0, ChatMessage.Kind.entries.lastIndex)]
    )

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
        const val MAX_SHARED_PASSPHRASE = 128
        const val MAX_ALL_MESSAGES = 3000
        const val MAX_REQUESTS = 5
        const val DECLINE_QUIET_MS = 10 * 60 * 1000L
        const val MAX_HISTORY = 200
        const val MIN_RECORDED_MS = 300L
        const val NETWORK_DEBOUNCE_MS = 400L
        const val NOTICE_THROTTLE_MS = 30_000L
    }
}
