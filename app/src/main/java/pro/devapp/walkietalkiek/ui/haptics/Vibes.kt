package pro.devapp.walkietalkiek.ui.haptics

import android.content.Context
import android.os.Build
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalContext

/**
 * The vibration vocabulary of the walkie-talkie, so each event feels different without
 * looking at the screen:
 *
 *  - [press]    finger down on the button
 *  - [granted]  you have the floor, start talking (two quick pulses)
 *  - [release]  finger up
 *  - [incoming] the other device starts talking (soft tick)
 *  - [rejected] refused: the other device is talking (buzz-buzz-buzz)
 */
class Vibes(private val vibrator: Vibrator?, private val enabled: Boolean) {

    fun press() = pulse(18, 120)

    fun release() = pulse(14, 70)

    fun incoming() = pulse(12, 60)

    fun granted() = pattern(longArrayOf(0, 24, 50, 34), intArrayOf(0, 140, 0, 220))

    fun rejected() = pattern(longArrayOf(0, 70, 55, 70, 55, 120), intArrayOf(0, 255, 0, 255, 0, 200))

    private fun pulse(ms: Long, amplitude: Int) {
        val v = vibrator ?: return
        if (!enabled) return
        runCatching {
            v.vibrate(
                VibrationEffect.createOneShot(ms, if (v.hasAmplitudeControl()) amplitude else VibrationEffect.DEFAULT_AMPLITUDE)
            )
        }
    }

    private fun pattern(timings: LongArray, amplitudes: IntArray) {
        val v = vibrator ?: return
        if (!enabled) return
        runCatching {
            v.vibrate(
                if (v.hasAmplitudeControl()) VibrationEffect.createWaveform(timings, amplitudes, -1)
                else VibrationEffect.createWaveform(timings, -1)
            )
        }
    }
}

@Composable
fun rememberVibes(enabled: Boolean): Vibes {
    val context = LocalContext.current
    return remember(context, enabled) {
        val vibrator = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            (context.getSystemService(Context.VIBRATOR_MANAGER_SERVICE) as? VibratorManager)?.defaultVibrator
        } else {
            @Suppress("DEPRECATION")
            context.getSystemService(Context.VIBRATOR_SERVICE) as? Vibrator
        }
        Vibes(vibrator?.takeIf { it.hasVibrator() }, enabled)
    }
}
