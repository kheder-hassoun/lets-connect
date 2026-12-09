package pro.devapp.walkietalkiek.link

import android.content.Context
import android.media.AudioAttributes
import android.media.SoundPool
import timber.log.Timber

/** Short PTT cues: "talk permit" when the floor is granted, "roger" when the peer finishes. */
class TonePlayer(context: Context) {
    private val pool = SoundPool.Builder()
        .setMaxStreams(2)
        .setAudioAttributes(
            AudioAttributes.Builder()
                .setUsage(AudioAttributes.USAGE_VOICE_COMMUNICATION_SIGNALLING)
                .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                .build()
        )
        .build()
    private val loaded = mutableSetOf<Int>()
    private val talkPermit = pool.load(context, R.raw.talk_permit, 1)
    private val roger = pool.load(context, R.raw.roger, 1)

    @Volatile
    var enabled: Boolean = true

    init {
        pool.setOnLoadCompleteListener { _, sampleId, status ->
            if (status == 0) synchronized(loaded) { loaded += sampleId }
        }
    }

    fun playTalkPermit() = play(talkPermit, 0.6f)

    fun playRoger() = play(roger, 0.5f)

    private fun play(sampleId: Int, volume: Float) {
        if (!enabled) return
        if (synchronized(loaded) { sampleId !in loaded }) return
        runCatching { pool.play(sampleId, volume, volume, 1, 0, 1f) }
            .onFailure { Timber.w(it, "tone failed") }
    }
}
