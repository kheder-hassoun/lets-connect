package pro.devapp.walkietalkiek.link

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import timber.log.Timber
import java.security.KeyStore
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

/**
 * The audio-encryption switch and its passphrase. The passphrase is stored encrypted with an
 * AES-GCM key that lives in the Android Keystore (like the device identity), so the plain text
 * is never written to disk and cannot be restored onto another phone.
 */
/**
 * The passphrase every install starts with, so audio is encrypted from the first call and two fresh
 * phones can already hear each other. It is public (it is in the app), so it only keeps casual
 * listeners out: people who want privacy set their own and share it in the chat.
 */
const val DEFAULT_AUDIO_PASSPHRASE = "shared-key-with-friend"

class AudioSecretStore(context: Context) {
    private val prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    private val _enabled = MutableStateFlow(prefs.getBoolean(KEY_ENABLED, true))
    val enabled: StateFlow<Boolean> = _enabled.asStateFlow()

    /** The saved one, or [DEFAULT_AUDIO_PASSPHRASE] when none was ever saved. Never empty. */
    private val _passphrase = MutableStateFlow(load())
    val passphrase: StateFlow<String> = _passphrase.asStateFlow()

    fun setEnabled(value: Boolean) {
        _enabled.value = value
        prefs.edit().putBoolean(KEY_ENABLED, value).apply()
    }

    fun setPassphrase(value: String) {
        val cleaned = value.trim()
        _passphrase.value = cleaned.ifEmpty { DEFAULT_AUDIO_PASSPHRASE }
        val editor = prefs.edit()
        if (cleaned.isEmpty()) {
            editor.remove(KEY_SECRET).remove(KEY_IV)
        } else {
            val cipher = Cipher.getInstance(TRANSFORMATION).apply { init(Cipher.ENCRYPT_MODE, key()) }
            editor
                .putString(KEY_SECRET, Base64.encodeToString(cipher.doFinal(cleaned.toByteArray(Charsets.UTF_8)), Base64.NO_WRAP))
                .putString(KEY_IV, Base64.encodeToString(cipher.iv, Base64.NO_WRAP))
        }
        editor.apply()
    }

    private fun load(): String {
        val secret = prefs.getString(KEY_SECRET, null) ?: return DEFAULT_AUDIO_PASSPHRASE
        val iv = prefs.getString(KEY_IV, null) ?: return DEFAULT_AUDIO_PASSPHRASE
        return runCatching {
            val cipher = Cipher.getInstance(TRANSFORMATION).apply {
                init(Cipher.DECRYPT_MODE, key(), GCMParameterSpec(128, Base64.decode(iv, Base64.NO_WRAP)))
            }
            String(cipher.doFinal(Base64.decode(secret, Base64.NO_WRAP)), Charsets.UTF_8)
        }.onFailure { Timber.w(it, "audio passphrase could not be decrypted; ignoring it") }.getOrDefault(DEFAULT_AUDIO_PASSPHRASE)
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

    private companion object {
        const val PREFS = "link_audio"
        const val KEY_ENABLED = "enabled"
        const val KEY_SECRET = "secret"
        const val KEY_IV = "iv"
        const val KEY_ALIAS = "link_audio_wrap"
        const val ANDROID_KEYSTORE = "AndroidKeyStore"
        const val TRANSFORMATION = "AES/GCM/NoPadding"
    }
}
