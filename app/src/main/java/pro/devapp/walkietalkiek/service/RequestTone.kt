package pro.devapp.walkietalkiek.service

import android.content.Context
import android.media.AudioAttributes
import android.media.Ringtone
import android.media.RingtoneManager
import android.net.Uri
import android.os.Build
import timber.log.Timber

/**
 * The sound for an incoming session request, taken from the phone's own sounds. [pref] is what the user chose:
 * null = the default ringtone, "" = silent, otherwise the uri of a sound. It follows the phone's ringer mode.
 */
class RequestTone(private val context: Context) {
    private var playing: Ringtone? = null

    fun start(pref: String?) {
        stop()
        if (pref == "") return
        val ringtone = runCatching { RingtoneManager.getRingtone(context, uriOf(pref)) }.getOrNull() ?: return
        runCatching {
            ringtone.audioAttributes = AudioAttributes.Builder()
                .setUsage(AudioAttributes.USAGE_NOTIFICATION_RINGTONE)
                .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                .build()
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) ringtone.isLooping = true
            ringtone.play()
            playing = ringtone
        }.onFailure { Timber.w(it, "request tone failed") }
    }

    fun stop() {
        runCatching { playing?.stop() }
        playing = null
    }

    companion object {
        fun uriOf(pref: String?): Uri =
            pref?.takeIf { it.isNotEmpty() }?.let(Uri::parse) ?: RingtoneManager.getDefaultUri(RingtoneManager.TYPE_RINGTONE)

        /** The sound's name for the settings row. */
        fun title(context: Context, pref: String?, silent: String, default: String): String = when {
            pref == "" -> silent
            pref == null -> default
            else -> runCatching { RingtoneManager.getRingtone(context, Uri.parse(pref))?.getTitle(context) }.getOrNull() ?: default
        }
    }
}
