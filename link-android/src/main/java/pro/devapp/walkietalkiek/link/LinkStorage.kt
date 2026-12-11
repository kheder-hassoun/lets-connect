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

    fun toConfig() = PeerConfig(host = host, port = port, pinnedKey = keyHex?.let(Identity::fromHex))
}

class LinkPreferences(context: Context) {
    private val prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    private val _peer = MutableStateFlow(loadPeer())
    val peer: StateFlow<SavedPeer?> = _peer.asStateFlow()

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

    private val _speakerEnabled = MutableStateFlow(prefs.getBoolean(KEY_SPEAKER, true))
    val speakerEnabled: StateFlow<Boolean> = _speakerEnabled.asStateFlow()

    fun savePeer(peer: SavedPeer?) {
        _peer.value = peer
        prefs.edit().apply {
            if (peer == null) {
                remove(KEY_PEER_HOST); remove(KEY_PEER_PORT); remove(KEY_PEER_KEY); remove(KEY_PEER_NAME)
            } else {
                putString(KEY_PEER_HOST, peer.host)
                putInt(KEY_PEER_PORT, peer.port)
                putString(KEY_PEER_KEY, peer.keyHex)
                putString(KEY_PEER_NAME, peer.name)
            }
        }.apply()
    }

    fun setDeviceName(name: String) {
        val cleaned = name.trim().take(MAX_NAME).ifEmpty { defaultDeviceName() }
        _deviceName.value = cleaned
        prefs.edit().putString(KEY_DEVICE_NAME, cleaned).apply()
    }

    fun setSpeakerEnabled(enabled: Boolean) {
        _speakerEnabled.value = enabled
        prefs.edit().putBoolean(KEY_SPEAKER, enabled).apply()
    }

    private fun loadPeer(): SavedPeer? {
        val host = prefs.getString(KEY_PEER_HOST, null) ?: return null
        return SavedPeer(
            host = host,
            port = prefs.getInt(KEY_PEER_PORT, ProtocolInfo.DEFAULT_PORT),
            keyHex = prefs.getString(KEY_PEER_KEY, null),
            name = prefs.getString(KEY_PEER_NAME, null)
        )
    }

    private fun defaultDeviceName(): String =
        "${Build.MANUFACTURER.replaceFirstChar { it.uppercase() }} ${Build.MODEL}".take(MAX_NAME)

    private companion object {
        const val PREFS = "link_prefs"
        const val KEY_PEER_HOST = "peer_host"
        const val KEY_PEER_PORT = "peer_port"
        const val KEY_PEER_KEY = "peer_key"
        const val KEY_PEER_NAME = "peer_name"
        const val KEY_DEVICE_NAME = "device_name"
        const val KEY_SPEAKER = "speaker"
        const val KEY_ENABLED = "enabled"
        const val MAX_NAME = 40
    }
}
