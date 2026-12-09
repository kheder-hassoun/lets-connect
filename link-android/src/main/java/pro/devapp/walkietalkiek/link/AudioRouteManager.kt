package pro.devapp.walkietalkiek.link

import android.content.Context
import android.media.AudioDeviceInfo
import android.media.AudioManager
import android.os.Build
import android.os.Handler
import android.os.Looper
import timber.log.Timber

/**
 * Puts the phone in voice-communication mode while audio flows (enables the platform echo
 * canceller) and routes it to: headset if connected, else loudspeaker or earpiece.
 * Reference-counted; restores the previous mode shortly after the last user releases,
 * so back-to-back bursts don't flap the audio route.
 */
class AudioRouteManager(context: Context) {
    private val audioManager = context.getSystemService(Context.AUDIO_SERVICE) as AudioManager
    private val handler = Handler(Looper.getMainLooper())
    private val lock = Any()
    private var users = 0
    private var active = false
    private var previousMode = AudioManager.MODE_NORMAL
    private var previousSpeakerphone = false

    @Volatile
    var speakerEnabled: Boolean = true
        set(value) {
            field = value
            synchronized(lock) { if (active) applyRoute() }
        }

    private val restore = Runnable {
        synchronized(lock) {
            if (users == 0 && active) deactivate()
        }
    }

    fun acquire() = synchronized(lock) {
        users++
        handler.removeCallbacks(restore)
        if (!active) activate()
    }

    fun release() = synchronized(lock) {
        users = (users - 1).coerceAtLeast(0)
        if (users == 0) handler.postDelayed(restore, RESTORE_DELAY_MS)
    }

    private fun activate() {
        runCatching {
            previousMode = audioManager.mode
            @Suppress("DEPRECATION")
            previousSpeakerphone = audioManager.isSpeakerphoneOn
            audioManager.mode = AudioManager.MODE_IN_COMMUNICATION
            applyRoute()
            active = true
        }.onFailure { Timber.w(it, "audio route activate failed") }
    }

    private fun deactivate() {
        runCatching {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                audioManager.clearCommunicationDevice()
            } else {
                @Suppress("DEPRECATION")
                audioManager.isSpeakerphoneOn = previousSpeakerphone
            }
            audioManager.mode = previousMode
        }.onFailure { Timber.w(it, "audio route restore failed") }
        active = false
    }

    private fun applyRoute() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            val devices = audioManager.availableCommunicationDevices
            val headset = devices.firstOrNull { it.type in HEADSET_TYPES }
            val target = headset ?: devices.firstOrNull {
                it.type == if (speakerEnabled) AudioDeviceInfo.TYPE_BUILTIN_SPEAKER else AudioDeviceInfo.TYPE_BUILTIN_EARPIECE
            }
            if (target != null) audioManager.setCommunicationDevice(target)
        } else {
            val headsetConnected = audioManager.getDevices(AudioManager.GET_DEVICES_OUTPUTS)
                .any { it.type in HEADSET_TYPES }
            @Suppress("DEPRECATION")
            audioManager.isSpeakerphoneOn = speakerEnabled && !headsetConnected
        }
    }

    private companion object {
        const val RESTORE_DELAY_MS = 3_000L
        val HEADSET_TYPES = setOf(
            AudioDeviceInfo.TYPE_WIRED_HEADSET,
            AudioDeviceInfo.TYPE_WIRED_HEADPHONES,
            AudioDeviceInfo.TYPE_USB_HEADSET,
            AudioDeviceInfo.TYPE_BLUETOOTH_SCO,
            26 // AudioDeviceInfo.TYPE_BLE_HEADSET (API 31)
        )
    }
}
