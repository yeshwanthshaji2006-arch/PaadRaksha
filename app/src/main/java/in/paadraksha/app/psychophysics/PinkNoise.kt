package `in`.paadraksha.app.psychophysics

import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioTrack
import kotlin.random.Random

/**
 * Pink (1/f) noise generator: white noise through a sum of first-order low-pass sections
 * (the widely published "Paul Kellet economy" filter, ±0.5 dB from 9 Hz to Nyquist at 44.1 kHz).
 * Pure Kotlin, testable on the JVM.
 */
class PinkNoise(private val random: Random = Random.Default) {
    private var b0 = 0.0
    private var b1 = 0.0
    private var b2 = 0.0

    fun next(): Double {
        val white = random.nextDouble(-1.0, 1.0)
        b0 = 0.99765 * b0 + white * 0.0990460
        b1 = 0.96300 * b1 + white * 0.2965164
        b2 = 0.57000 * b2 + white * 1.0526913
        return (b0 + b1 + b2 + white * 0.1848) * 0.11 // scaled to roughly ±1
    }

    fun fill(out: ShortArray, gain: Double) {
        for (i in out.indices) {
            out[i] = (next() * gain * Short.MAX_VALUE).toInt().coerceIn(-32767, 32767).toShort()
        }
    }
}

/**
 * Plays continuous pink noise through earphones so the patient cannot hear the motor.
 * A static-mode AudioTrack with a looped 2 s buffer: the CPU generates noise once, then the
 * audio hardware loops it, which keeps battery and heat low during a test.
 */
class MaskingPlayer {
    private var track: AudioTrack? = null

    val isPlaying: Boolean get() = track?.playState == AudioTrack.PLAYSTATE_PLAYING

    fun start(volume: Float = 0.5f) {
        if (track != null) return
        val rate = 44_100
        val buffer = ShortArray(rate * 2)
        PinkNoise().fill(buffer, gain = 0.8)
        // Fade the loop edges to avoid a click at the loop point.
        val fade = 441
        for (i in 0 until fade) {
            val f = i.toDouble() / fade
            buffer[i] = (buffer[i] * f).toInt().toShort()
            buffer[buffer.size - 1 - i] = (buffer[buffer.size - 1 - i] * f).toInt().toShort()
        }
        val t = AudioTrack.Builder()
            .setAudioAttributes(
                AudioAttributes.Builder()
                    .setUsage(AudioAttributes.USAGE_MEDIA)
                    .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                    .build(),
            )
            .setAudioFormat(
                AudioFormat.Builder()
                    .setEncoding(AudioFormat.ENCODING_PCM_16BIT)
                    .setSampleRate(rate)
                    .setChannelMask(AudioFormat.CHANNEL_OUT_MONO)
                    .build(),
            )
            .setBufferSizeInBytes(buffer.size * 2)
            .setTransferMode(AudioTrack.MODE_STATIC)
            .build()
        t.write(buffer, 0, buffer.size)
        t.setLoopPoints(0, buffer.size, -1)
        t.setVolume(volume)
        t.play()
        track = t
    }

    fun stop() {
        track?.let {
            runCatching { it.stop() }
            it.release()
        }
        track = null
    }
}
