package pro.devapp.walkietalkiek.link

import android.content.Context
import android.os.Build
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import pro.devapp.walkietalkiek.engine.PeerConfig
import pro.devapp.walkietalkiek.protocol.Identity
import pro.devapp.walkietalkiek.protocol.ProtocolInfo
import timber.log.Timber
import java.security.KeyStore
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

/**
 * Loads this device's Ed25519 identity, creating it on first run. The 32-byte seed is
 * stored encrypted with an AES-GCM key that lives in the Android Keystore and never
 * leaves it. If the Keystore key is gone (e.g. data restored to another phone), a new
 * identity is created: peers will then need to pair again, which is intended.
 */
class IdentityStore(context: Context) {
    private val prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    fun loadOrCreate(): Identity {
        val stored = prefs.getString(KEY_SEED, null)
        val iv = prefs.getString(KEY_IV, null)
        if (stored != null && iv != null) {
            val seed = runCatching { decrypt(Base64.decode(stored, Base64.NO_WRAP), Base64.decode(iv, Base64.NO_WRAP)) }
                .onFailure { Timber.w(it, "identity could not be decrypted; creating a new one") }
                .getOrNull()
            if (seed != null) return Identity.fromSeed(seed)
        }
        val identity = Identity.generate()
        val (cipherText, newIv) = encrypt(identity.exportSeed())
        prefs.edit()
            .putString(KEY_SEED, Base64.encodeToString(cipherText, Base64.NO_WRAP))
            .putString(KEY_IV, Base64.encodeToString(newIv, Base64.NO_WRAP))
            .apply()
        Timber.i("created new device identity %s", Identity.fingerprint(identity.publicKey))
        return identity
    }

    private fun key(): SecretKey {
        val keyStore = KeyStore.getInstance(ANDROID_KEYSTORE).apply { load(null) }
        (keyStore.getKey(KEY_ALIAS, null) as? SecretKey)?.let { return it }
        val generator = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, ANDROID_KEYSTORE)
        generator.init(
            KeyGenParameterSpec.Builder(KEY_ALIAS, KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT)
                .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                .setKeySize(256)
                .build()
        )
        return generator.generateKey()
    }

    private fun encrypt(plain: ByteArray): Pair<ByteArray, ByteArray> {
        val cipher = Cipher.getInstance(TRANSFORMATION)
        cipher.init(Cipher.ENCRYPT_MODE, key())
        return cipher.doFinal(plain) to cipher.iv
    }

    private fun decrypt(cipherText: ByteArray, iv: ByteArray): ByteArray {
        val cipher = Cipher.getInstance(TRANSFORMATION)
        cipher.init(Cipher.DECRYPT_MODE, key(), GCMParameterSpec(128, iv))
        return cipher.doFinal(cipherText)
    }

    private companion object {
        const val PREFS = "link_identity"
        const val KEY_SEED = "seed"
        const val KEY_IV = "iv"
        const val KEY_ALIAS = "link_identity_wrap"
        const val ANDROID_KEYSTORE = "AndroidKeyStore"
        const val TRANSFORMATION = "AES/GCM/NoPadding"
    }
}

/** The paired device, as remembered between launches. */
data class SavedPeer(
    val host: String,
    val port: Int,
    val keyHex: String?,
    val name: String?
) {
    val fingerprint: String? get() = keyHex?.let { Identity.fingerprint(Identity.fromHex(it)) }

    /** Stable identity of a contact: its key once known, its address before that. */
    val id: String get() = keyHex ?: "$host:$port"

    fun toJson(): org.json.JSONObject = org.json.JSONObject()
        .put("host", host).put("port", port).put("key", keyHex ?: org.json.JSONObject.NULL).put("name", name ?: org.json.JSONObject.NULL)

    companion object {
        fun fromJson(o: org.json.JSONObject) = SavedPeer(
            host = o.getString("host"),
            port = o.optInt("port", ProtocolInfo.DEFAULT_PORT),
            keyHex = if (o.isNull("key")) null else o.getString("key"),
            name = if (o.isNull("name")) null else o.getString("name")
        )
    }

    fun toConfig() = PeerConfig(host = host, port = port, pinnedKey = keyHex?.let(Identity::fromHex))
}

class LinkPreferences(context: Context) {
    private val prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    private val _contacts = MutableStateFlow(loadContacts())
    // Nobody is selected when the app starts: the user picks who to talk to each time.
    private val _selectedId = MutableStateFlow<String?>(null)

    /** Everyone this phone can talk to. */
    val contacts: StateFlow<List<SavedPeer>> = _contacts.asStateFlow()

    private val _peer = MutableStateFlow(computeSelected())

    /** The selected contact: the only device this phone dials and accepts calls from. */
    val peer: StateFlow<SavedPeer?> = _peer.asStateFlow()

    private fun computeSelected(): SavedPeer? =
        _contacts.value.firstOrNull { it.id == _selectedId.value }

    /** Writes the list and selection, and refreshes [contacts] and [peer]. */
    private fun commit(contacts: List<SavedPeer>, selectedId: String?) {
        val unique = contacts.distinctBy { it.id }
        _contacts.value = unique
        _selectedId.value = selectedId?.takeIf { id -> unique.any { it.id == id } }
        _peer.value = computeSelected()
        prefs.edit()
            .putString(KEY_CONTACTS, org.json.JSONArray(unique.map { it.toJson() }).toString())
            .apply()
    }

    /** Adds [peer] (or updates the one with the same id) and selects it. */
    fun addContact(peer: SavedPeer) {
        commit(_contacts.value.filterNot { it.id == peer.id } + peer, peer.id)
    }

    fun selectContact(id: String) {
        if (_contacts.value.any { it.id == id }) commit(_contacts.value, id)
    }

    fun removeContact(id: String) {
        val remaining = _contacts.value.filterNot { it.id == id }
        commit(remaining, if (_selectedId.value == id) null else _selectedId.value)
    }

    /**
     * Replaces the selected contact (e.g. when its key becomes known or its name changes).
     * With null the selected contact is removed.
     */
    fun savePeer(peer: SavedPeer?) {
        val selected = _selectedId.value
        if (peer == null) {
            if (selected != null) removeContact(selected)
            return
        }
        val replaced = _contacts.value.map { if (it.id == selected) peer else it }
        commit(if (replaced.any { it.id == peer.id }) replaced else replaced + peer, peer.id)
    }

    /** First-run guide finished (or skipped). */
    private val _onboardingDone = MutableStateFlow(prefs.getBoolean(KEY_ONBOARDING, _contacts.value.isNotEmpty()))
    val onboardingDone: StateFlow<Boolean> = _onboardingDone.asStateFlow()

    fun setOnboardingDone(value: Boolean) {
        _onboardingDone.value = value
        prefs.edit().putBoolean(KEY_ONBOARDING, value).apply()
    }

    private val _deviceName = MutableStateFlow(
        prefs.getString(KEY_DEVICE_NAME, null) ?: defaultDeviceName()
    )
    val deviceName: StateFlow<String> = _deviceName.asStateFlow()

    /**
     * The user's master switch: should the app be connecting at all? Persisted, so "off"
     * stays off after the app or phone restarts. Not the same as [LinkRepository.online],
     * which is whether the engine is actually running right now.
     */
    private val _enabled = MutableStateFlow(prefs.getBoolean(KEY_ENABLED, true))
    val enabled: StateFlow<Boolean> = _enabled.asStateFlow()

    fun setEnabled(value: Boolean) {
        _enabled.value = value
        prefs.edit().putBoolean(KEY_ENABLED, value).apply()
    }

    private val _discoverable = MutableStateFlow(prefs.getBoolean(KEY_DISCOVERABLE, true))
    /** Other phones on the same NetBird network may find this one (name, avatar, public key). */
    val discoverable: StateFlow<Boolean> = _discoverable.asStateFlow()

    fun setDiscoverable(value: Boolean) {
        _discoverable.value = value
        prefs.edit().putBoolean(KEY_DISCOVERABLE, value).apply()
    }

    private val _recordAudio = MutableStateFlow(prefs.getBoolean(KEY_RECORD_AUDIO, true))

    /** Keep the push-to-talk audio (sent and received) in the conversation on this phone. */
    val recordAudio: StateFlow<Boolean> = _recordAudio.asStateFlow()

    fun setRecordAudio(value: Boolean) {
        _recordAudio.value = value
        prefs.edit().putBoolean(KEY_RECORD_AUDIO, value).apply()
    }

    private val _requestTone = MutableStateFlow(prefs.getString(KEY_REQUEST_TONE, null))

    /** The sound for an incoming session request: null = the phone's default ringtone, "" = silent, else a sound's uri. */
    val requestTone: StateFlow<String?> = _requestTone.asStateFlow()

    fun setRequestTone(value: String?) {
        _requestTone.value = value
        prefs.edit().apply { if (value == null) remove(KEY_REQUEST_TONE) else putString(KEY_REQUEST_TONE, value) }.apply()
    }

    private val _speakerEnabled = MutableStateFlow(prefs.getBoolean(KEY_SPEAKER, true))
    val speakerEnabled: StateFlow<Boolean> = _speakerEnabled.asStateFlow()

    private val _myAvatar = MutableStateFlow(prefs.getInt(KEY_AVATAR, -1))

    /** The avatar the user picked, or -1 if none (then one is derived from the identity key). */
    val myAvatar: StateFlow<Int> = _myAvatar.asStateFlow()

    fun setMyAvatar(id: Int) {
        _myAvatar.value = id
        prefs.edit().putInt(KEY_AVATAR, id).apply()
    }

    private val _contactAvatars = MutableStateFlow(loadContactAvatars())

    /** The avatar each contact told us it uses, by key (hex). */
    val contactAvatars: StateFlow<Map<String, Int>> = _contactAvatars.asStateFlow()

    fun setContactAvatar(keyHex: String, id: Int) = updateAvatars { it + (keyHex to id) }

    fun removeContactAvatar(keyHex: String) = updateAvatars { it - keyHex }

    private fun updateAvatars(change: (Map<String, Int>) -> Map<String, Int>) {
        val next = change(_contactAvatars.value)
        if (next == _contactAvatars.value) return
        _contactAvatars.value = next
        prefs.edit().putString(KEY_CONTACT_AVATARS, org.json.JSONObject(next).toString()).apply()
    }

    private fun loadContactAvatars(): Map<String, Int> = runCatching {
        val json = org.json.JSONObject(prefs.getString(KEY_CONTACT_AVATARS, "{}") ?: "{}")
        json.keys().asSequence().associateWith { json.getInt(it) }
    }.getOrDefault(emptyMap())

    fun setDeviceName(name: String) {
        val cleaned = name.trim().take(MAX_NAME).ifEmpty { defaultDeviceName() }
        _deviceName.value = cleaned
        prefs.edit().putString(KEY_DEVICE_NAME, cleaned).apply()
    }

    fun setSpeakerEnabled(enabled: Boolean) {
        _speakerEnabled.value = enabled
        prefs.edit().putBoolean(KEY_SPEAKER, enabled).apply()
    }

    private fun loadContacts(): List<SavedPeer> {
        prefs.getString(KEY_CONTACTS, null)?.let { json ->
            runCatching {
                val array = org.json.JSONArray(json)
                return (0 until array.length()).map { SavedPeer.fromJson(array.getJSONObject(it)) }
            }
        }
        // Older versions kept a single peer.
        val host = prefs.getString(KEY_PEER_HOST, null) ?: return emptyList()
        return listOf(
            SavedPeer(
                host = host,
                port = prefs.getInt(KEY_PEER_PORT, ProtocolInfo.DEFAULT_PORT),
                keyHex = prefs.getString(KEY_PEER_KEY, null),
                name = prefs.getString(KEY_PEER_NAME, null)
            )
        )
    }

    private fun defaultDeviceName(): String =
        "${Build.MANUFACTURER.replaceFirstChar { it.uppercase() }} ${Build.MODEL}".take(MAX_NAME)

    private companion object {
        const val PREFS = "link_prefs"
        const val KEY_CONTACTS = "contacts"
        const val KEY_AVATAR = "avatar"
        const val KEY_CONTACT_AVATARS = "contact_avatars"
        const val KEY_SELECTED = "selected_contact"
        const val KEY_ONBOARDING = "onboarding_done"
        const val KEY_PEER_HOST = "peer_host"
        const val KEY_PEER_PORT = "peer_port"
        const val KEY_PEER_KEY = "peer_key"
        const val KEY_PEER_NAME = "peer_name"
        const val KEY_DEVICE_NAME = "device_name"
        const val KEY_SPEAKER = "speaker"
        const val KEY_DISCOVERABLE = "discoverable"
        const val KEY_RECORD_AUDIO = "record_audio"
        const val KEY_REQUEST_TONE = "request_tone"
        const val KEY_ENABLED = "enabled"
        const val MAX_NAME = 40
    }
}
