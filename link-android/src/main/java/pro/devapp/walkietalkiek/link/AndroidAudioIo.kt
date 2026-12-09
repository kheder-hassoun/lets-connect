package pro.devapp.walkietalkiek.link

import android.annotation.SuppressLint
import android.media.AudioAttributes
import android.media.AudioFormat as AndroidAudioFormat
import android.media.AudioRecord
import android.media.AudioTrack
import android.media.MediaRecorder
import android.media.audiofx.AcousticEchoCanceler
import android.media.audiofx.AudioEffect
import android.media.audiofx.AutomaticGainControl
import android.media.audiofx.NoiseSuppressor
import android.os.Build
import android.os.Process
import pro.devapp.walkietalkiek.engine.AudioFormat
import pro.devapp.walkietalkiek.engine.AudioIo
import timber.log.Timber
import kotlin.concurrent.thread

/**
 * [AudioIo] on AudioRecord/AudioTrack, 16 kHz mono PCM, one dedicated thread each.
 * Start/stop calls never block the caller; a new thread waits for its predecessor
 * to release the hardware before opening it again.
 */
class AndroidAudioIo(private val routes: AudioRouteManager) : AudioIo {

    private val lock = Any()

    // Capture
    @Volatile private var captureSink: ((ShortArray) -> Unit)? = null
    @Volatile private var captureGeneration = 0
    private var captureThread: Thread? = null

    // Playback
    @Volatile private var playbackSource: (() -> ShortArray?)? = null
    @Volatile private var playbackGeneration = 0
    private var playbackThread: Thread? = null

    override fun startCapture(sink: (ShortArray) -> Unit) = synchronized(lock) {
        captureSink = sink
        val generation = ++captureGeneration
        val previous = captureThread
        captureThread = thread(name = "lc-capture-$generation", isDaemon = true) {
            previous?.join(JOIN_TIMEOUT_MS)
            captureLoop(generation)
        }
    }

    override fun stopCapture() = synchronized(lock) {
        captureGeneration++
        captureSink = null
    }

    override fun startPlayback(source: () -> ShortArray?) = synchronized(lock) {
        playbackSource = source
        if (playbackThread?.isAlive == true && playbackGeneration == runningPlaybackGeneration) return
        val generation = ++playbackGeneration
        val previous = playbackThread
        playbackThread = thread(name = "lc-playback-$generation", isDaemon = true) {
            previous?.join(JOIN_TIMEOUT_MS)
            playbackLoop(generation)
        }
    }

    override fun stopPlayback() = synchronized(lock) {
        playbackGeneration++
        playbackSource = null
    }

    @Volatile private var runningPlaybackGeneration = -1

    @SuppressLint("MissingPermission") // The service only runs once RECORD_AUDIO is granted.
    private fun captureLoop(generation: Int) {
        Process.setThreadPriority(Process.THREAD_PRIORITY_URGENT_AUDIO)
        val frameBytes = AudioFormat.FRAME_SAMPLES * 2
        val minBuffer = AudioRecord.getMinBufferSize(
            AudioFormat.SAMPLE_RATE, AndroidAudioFormat.CHANNEL_IN_MONO, AndroidAudioFormat.ENCODING_PCM_16BIT
        )
        val record = try {
            AudioRecord(
                MediaRecorder.AudioSource.VOICE_COMMUNICATION,
                AudioFormat.SAMPLE_RATE,
                AndroidAudioFormat.CHANNEL_IN_MONO,
                AndroidAudioFormat.ENCODING_PCM_16BIT,
                maxOf(minBuffer, frameBytes * 4)
            )
        } catch (e: Exception) {
            Timber.e(e, "AudioRecord creation failed")
            return
        }
        if (record.state != AudioRecord.STATE_INITIALIZED) {
            Timber.e("AudioRecord not initialized (16 kHz mono unsupported?)")
            record.release()
            return
        }
        routes.acquire()
        val effects = enableEffects(record.audioSessionId)
        try {
            record.startRecording()
            val frame = ShortArray(AudioFormat.FRAME_SAMPLES)
            while (captureGeneration == generation) {
                var filled = 0
                while (filled < frame.size && captureGeneration == generation) {
                    val read = record.read(frame, filled, frame.size - filled)
                    if (read < 0) {
                        Timber.w("AudioRecord read error %d", read)
                        return
                    }
                    filled += read
                }
                if (filled == frame.size) captureSink?.invoke(frame.copyOf())
            }
        } catch (e: Exception) {
            Timber.e(e, "capture loop failed")
        } finally {
            runCatching { record.stop() }
            effects.forEach { runCatching { it.release() } }
            record.release()
            routes.release()
        }
    }

    private fun enableEffects(sessionId: Int): List<AudioEffect> {
        val effects = mutableListOf<AudioEffect>()
        fun add(available: Boolean, create: () -> AudioEffect?) {
            if (!available) return
            runCatching { create()?.also { it.enabled = true; effects += it } }
        }
        add(AcousticEchoCanceler.isAvailable()) { AcousticEchoCanceler.create(sessionId) }
        add(NoiseSuppressor.isAvailable()) { NoiseSuppressor.create(sessionId) }
        add(AutomaticGainControl.isAvailable()) { AutomaticGainControl.create(sessionId) }
        return effects
    }

    private fun playbackLoop(generation: Int) {
        runningPlaybackGeneration = generation
        Process.setThreadPriority(Process.THREAD_PRIORITY_URGENT_AUDIO)
        val frameBytes = AudioFormat.FRAME_SAMPLES * 2
        val minBuffer = AudioTrack.getMinBufferSize(
            AudioFormat.SAMPLE_RATE, AndroidAudioFormat.CHANNEL_OUT_MONO, AndroidAudioFormat.ENCODING_PCM_16BIT
        )
        val builder = AudioTrack.Builder()
            .setAudioAttributes(
                AudioAttributes.Builder()
                    .setUsage(AudioAttributes.USAGE_VOICE_COMMUNICATION)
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
            .setBufferSizeInBytes(maxOf(minBuffer, frameBytes * 3))
            .setTransferMode(AudioTrack.MODE_STREAM)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            builder.setPerformanceMode(AudioTrack.PERFORMANCE_MODE_LOW_LATENCY)
        }
        val track = try {
            builder.build()
        } catch (e: Exception) {
            Timber.e(e, "AudioTrack creation failed")
            runningPlaybackGeneration = -1
            return
        }
        routes.acquire()
        try {
            track.play()
            while (playbackGeneration == generation) {
                val source = playbackSource ?: break
                val pcm = source()
                if (pcm == null) {
                    // Burst over. Exit unless a new source replaced this one meanwhile.
                    synchronized(lock) {
                        if (playbackSource === source) {
                            playbackSource = null
                            playbackGeneration++
                        }
                    }
                    continue
                }
                track.write(pcm, 0, pcm.size) // blocking: paces the loop in real time
            }
        } catch (e: Exception) {
            Timber.e(e, "playback loop failed")
        } finally {
            runningPlaybackGeneration = -1
            runCatching { track.stop() }
            track.release()
            routes.release()
        }
    }

    private companion object {
        const val JOIN_TIMEOUT_MS = 300L
    }
}
