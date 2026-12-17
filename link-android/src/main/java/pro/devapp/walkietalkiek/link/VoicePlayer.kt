package pro.devapp.walkietalkiek.link

import android.content.Context
import android.media.AudioAttributes
import android.media.AudioTrack
import android.media.PlaybackParams
import android.media.AudioFormat as AndroidAudioFormat
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import pro.devapp.walkietalkiek.engine.AudioFormat
import pro.devapp.walkietalkiek.engine.OpusFrameDecoder
import timber.log.Timber
import java.util.concurrent.ConcurrentHashMap
import kotlin.math.abs
import kotlin.math.sqrt

/**
 * Plays saved voice recordings, one at a time, on the normal media output.
 *
 * Like on the radio, a clip you sent starts with the "talk permit" beep you heard, and a clip you
 * received ends with the "roger" beep (unless tones are off in the settings).
 */
class VoicePlayer(
    private val context: Context,
    private val store: RecordingStore,
    private val tones: TonePlayer
) {

    /** The recording being played and how far in it is. */
    data class Playing(val file: String, val positionMs: Long)

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val _playing = MutableStateFlow<Playing?>(null)
    val playing: StateFlow<Playing?> = _playing.asStateFlow()

    private val _speed = MutableStateFlow(1f)

    /** Playback speed: 1, 1.5 or 2. Applies at once and to the next clips. */
    val speed: StateFlow<Float> = _speed.asStateFlow()

    private var job: Job? = null
    @Volatile private var track: AudioTrack? = null
    private val waveforms = ConcurrentHashMap<String, FloatArray>()
    private val toneCache = ConcurrentHashMap<Int, ShortArray>()

    fun cycleSpeed() {
        _speed.value = when (_speed.value) {
            1f -> 1.5f
            1.5f -> 2f
            else -> 1f
        }
        track?.let { applySpeed(it) }
    }

    /** Starts [file], or stops it if it is the one already playing. [outgoing]: this phone recorded it from its own mic. */
    fun toggle(file: String, outgoing: Boolean) {
        if (_playing.value?.file == file) stop() else play(file, outgoing, 0f)
    }

    /** Plays [file] from [fraction] (0..1) of its length. */
    fun seek(file: String, outgoing: Boolean, fraction: Float) = play(file, outgoing, fraction.coerceIn(0f, 1f))

    fun stop() {
        job?.cancel()
        job = null
        _playing.value = null
    }

    /**
     * About [bars] loudness values (0..1) for drawing the clip, from the audio itself. Computed once per
     * file; empty if the file cannot be read.
     */
    suspend fun waveform(file: String, bars: Int = BARS): FloatArray = withContext(Dispatchers.IO) {
        waveforms[file]?.let { return@withContext it }
        val frames = store.load(file)
        val result = if (frames.isNullOrEmpty()) FloatArray(0) else computeWaveform(frames, bars)
        if (result.isNotEmpty()) waveforms[file] = result
        result
    }

    private fun computeWaveform(frames: List<ByteArray>, bars: Int): FloatArray = runCatching {
        val decoder = OpusFrameDecoder()
        val peaks = FloatArray(frames.size) { i ->
            val pcm = runCatching { if (frames[i].isEmpty()) decoder.conceal() else decoder.decode(frames[i]) }.getOrNull()
            if (pcm == null) 0f else {
                var sum = 0.0
                for (v in pcm) sum += v.toDouble() * v
                sqrt(sum / pcm.size).toFloat() / 32768f
            }
        }
        val out = FloatArray(bars) { b ->
            val from = b * peaks.size / bars
            val to = maxOf(from + 1, (b + 1) * peaks.size / bars).coerceAtMost(peaks.size)
            var m = 0f
            for (i in from until to) if (peaks[i] > m) m = peaks[i]
            m
        }
        val top = out.maxOrNull()?.takeIf { it > 0f } ?: return@runCatching out
        // Square root evens out loud and quiet parts, so quiet speech still draws visible bars.
        FloatArray(bars) { sqrt(out[it] / top) }
    }.getOrElse { FloatArray(0) }

    private fun play(file: String, outgoing: Boolean, fraction: Float) {
        job?.cancel()
        _playing.value = Playing(file, 0)
        job = scope.launch {
            val frames = store.load(file)
            if (frames == null || frames.isEmpty()) {
                _playing.value = null
                return@launch
            }
            val audioTrack = buildTrack()
            if (audioTrack == null) {
                _playing.value = null
                return@launch
            }
            track = audioTrack
            try {
                val decoder = OpusFrameDecoder()
                val start = (frames.size * fraction).toInt().coerceIn(0, frames.size - 1)
                audioTrack.play()
                applySpeed(audioTrack)
                var written = 0L
                // A clip you sent starts with the beep you heard when the floor was yours.
                if (outgoing && start == 0 && tones.enabled) written += writeTone(audioTrack, R.raw.talk_permit, 0.6f)
                for (index in start until frames.size) {
                    ensureActive()
                    val frame = frames[index]
                    val pcm = runCatching { if (frame.isEmpty()) decoder.conceal() else decoder.decode(frame) }
                        .getOrElse { ShortArray(AudioFormat.FRAME_SAMPLES) }
                    audioTrack.write(pcm, 0, pcm.size) // blocks: paces playback in real time
                    written += pcm.size
                    _playing.value = Playing(file, (index + 1L) * AudioFormat.FRAME_MS)
                }
                // A clip you received ends with the "roger" beep.
                if (!outgoing && tones.enabled) written += writeTone(audioTrack, R.raw.roger, 0.5f)
                // Let the last buffered samples finish before the track is released.
                var waited = 0
                while (isActive && audioTrack.playbackHeadPosition < written && waited < DRAIN_MAX_MS) {
                    delay(20)
                    waited += 20
                }
            } catch (e: Exception) {
                Timber.w(e, "voice playback failed")
            } finally {
                if (track === audioTrack) track = null
                runCatching { audioTrack.stop() }
                audioTrack.release()
                if (_playing.value?.file == file) _playing.value = null
            }
        }
    }

    private fun applySpeed(t: AudioTrack) {
        runCatching { t.playbackParams = PlaybackParams().setSpeed(_speed.value).setPitch(1f) }
    }

    /** Writes a beep scaled by [volume]; returns how many samples it was. */
    private fun writeTone(t: AudioTrack, resId: Int, volume: Float): Int {
        val pcm = tone(resId) ?: return 0
        val scaled = ShortArray(pcm.size) { (pcm[it] * volume).toInt().coerceIn(-32768, 32767).toShort() }
        var offset = 0
        while (offset < scaled.size) {
            if (!job.let { it?.isActive ?: false }) break
            val n = minOf(1600, scaled.size - offset)
            t.write(scaled, offset, n)
            offset += n
        }
        return scaled.size
    }

    /** The bundled beep as 16 kHz mono samples (cached). Null if it cannot be read. */
    private fun tone(resId: Int): ShortArray? = toneCache[resId] ?: runCatching {
        val bytes = context.resources.openRawResource(resId).use { it.readBytes() }
        decodeWav(bytes)
    }.onFailure { Timber.w(it, "tone could not be read") }.getOrNull()?.also { toneCache[resId] = it }

    private fun buildTrack(): AudioTrack? = try {
        val frameBytes = AudioFormat.FRAME_SAMPLES * 2
        val min = AudioTrack.getMinBufferSize(
            AudioFormat.SAMPLE_RATE, AndroidAudioFormat.CHANNEL_OUT_MONO, AndroidAudioFormat.ENCODING_PCM_16BIT
        )
        AudioTrack.Builder()
            .setAudioAttributes(
                AudioAttributes.Builder()
                    .setUsage(AudioAttributes.USAGE_MEDIA)
                    .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
                    .build()
            )
            .setAudioFormat(
                AndroidAudioFormat.Builder()
                    .setEncoding(AndroidAudioFormat.ENCODING_PCM_16BIT)
                    .setSampleRate(AudioFormat.SAMPLE_RATE)
                    .setChannelMask(AndroidAudioFormat.CHANNEL_OUT_MONO)
                    .build()
            )
            .setBufferSizeInBytes(maxOf(min, frameBytes * 5))
            .setTransferMode(AudioTrack.MODE_STREAM)
            .build()
    } catch (e: Exception) {
        Timber.e(e, "AudioTrack creation failed")
        null
    }

    companion object {
        const val BARS = 44
        private const val DRAIN_MAX_MS = 1_500

        /** PCM 16-bit WAV (mono or stereo, any rate) to 16 kHz mono. Null if it is not that format. */
        internal fun decodeWav(bytes: ByteArray): ShortArray? {
            fun u16(o: Int) = (bytes[o].toInt() and 0xFF) or ((bytes[o + 1].toInt() and 0xFF) shl 8)
            fun u32(o: Int) = u16(o) or (u16(o + 2) shl 16)
            if (bytes.size < 44 || String(bytes, 0, 4) != "RIFF" || String(bytes, 8, 4) != "WAVE") return null
            var pos = 12
            var channels = 0
            var rate = 0
            var bits = 0
            while (pos + 8 <= bytes.size) {
                val id = String(bytes, pos, 4)
                val size = u32(pos + 4)
                val body = pos + 8
                if (id == "fmt ") {
                    if (u16(body) != 1) return null // not plain PCM
                    channels = u16(body + 2)
                    rate = u32(body + 4)
                    bits = u16(body + 14)
                } else if (id == "data") {
                    if (bits != 16 || channels !in 1..2 || rate <= 0) return null
                    val end = minOf(bytes.size, body + size.coerceAtLeast(0))
                    val count = (end - body) / (2 * channels)
                    val mono = ShortArray(count) { i ->
                        var sum = 0
                        for (c in 0 until channels) {
                            val o = body + (i * channels + c) * 2
                            sum += (bytes[o].toInt() and 0xFF or (bytes[o + 1].toInt() shl 8)).toShort().toInt()
                        }
                        (sum / channels).toShort()
                    }
                    return resample(mono, rate, AudioFormat.SAMPLE_RATE)
                }
                pos = body + size + (size and 1)
            }
            return null
        }

        private fun resample(input: ShortArray, from: Int, to: Int): ShortArray {
            if (from == to || input.isEmpty()) return input
            val outSize = (input.size.toLong() * to / from).toInt()
            return ShortArray(outSize) { i ->
                val pos = i.toDouble() * from / to
                val i0 = pos.toInt().coerceAtMost(input.size - 1)
                val i1 = (i0 + 1).coerceAtMost(input.size - 1)
                val frac = pos - i0
                (input[i0] * (1 - frac) + input[i1] * frac).toInt().toShort()
            }
        }
    }
}
