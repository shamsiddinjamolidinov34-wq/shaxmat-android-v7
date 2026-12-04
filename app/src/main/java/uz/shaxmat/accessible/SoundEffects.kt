package uz.shaxmat.accessible

import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioTrack
import kotlin.concurrent.thread
import kotlin.math.PI
import kotlin.math.exp
import kotlin.math.sin
import kotlin.random.Random

/**
 * High-Fidelity 44.1 kHz Acoustic Sound Synthesizer (No electronic beeps)
 * - playPiecesPour(): Realistic cascade of wooden chess pieces settling on a table
 * - playWoodMove(): Dry, resonant "taq" of a wooden chess piece placed on a wooden board
 * - playWoodCapture(): Crisp double wooden clack for captures
 * - playClockTick(): Alternating mechanical analog timer escapement "tik - tok"
 */
object SoundEffects {
    private const val SAMPLE_RATE = 44100
    private var tickToggle = false

    private val pourSamples: ShortArray by lazy { generatePiecesPour() }
    private val moveSamples: ShortArray by lazy { generateWoodTap(1.0) }
    private val captureSamples: ShortArray by lazy { generateWoodCapture() }
    private val tikSamples: ShortArray by lazy { generateMechanicalTick(isTik = true) }
    private val tokSamples: ShortArray by lazy { generateMechanicalTick(isTik = false) }

    fun playPiecesPour() = playAsync(pourSamples)
    fun playWoodMove() = playAsync(moveSamples)
    fun playWoodCapture() = playAsync(captureSamples)

    fun playClockTick() {
        tickToggle = !tickToggle
        playAsync(if (tickToggle) tikSamples else tokSamples)
    }

    private fun playAsync(samples: ShortArray) {
        thread(isDaemon = true) {
            try {
                val track = AudioTrack.Builder()
                    .setAudioAttributes(
                        AudioAttributes.Builder()
                            .setUsage(AudioAttributes.USAGE_GAME)
                            .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                            .build()
                    )
                    .setAudioFormat(
                        AudioFormat.Builder()
                            .setSampleRate(SAMPLE_RATE)
                            .setEncoding(AudioFormat.ENCODING_PCM_16BIT)
                            .setChannelMask(AudioFormat.CHANNEL_OUT_MONO)
                            .build()
                    )
                    .setBufferSizeInBytes(samples.size * 2)
                    .setTransferMode(AudioTrack.MODE_STATIC)
                    .build()

                track.write(samples, 0, samples.size)
                track.play()
                Thread.sleep((samples.size * 1000L / SAMPLE_RATE) + 50)
                track.stop()
                track.release()
            } catch (_: Exception) {
            }
        }
    }

    // Simple 1-pole low-pass filtered noise for natural wood grain impact
    private fun generateWoodTap(gain: Double, pitchScale: Double = 1.0): ShortArray {
        val durationSec = 0.065
        val n = (SAMPLE_RATE * durationSec).toInt()
        val out = ShortArray(n)
        val rng = Random(System.nanoTime())
        var lp1 = 0.0
        var lp2 = 0.0

        for (i in 0 until n) {
            val t = i.toDouble() / SAMPLE_RATE

            // Sharp 1.5ms contact transient (wood-on-wood impact)
            val white = rng.nextDouble() * 2.0 - 1.0
            lp1 = 0.72 * lp1 + 0.28 * white
            lp2 = 0.88 * lp2 + 0.12 * white
            val impactNoise = lp1 * exp(-t * 480.0) * 0.85

            // Hollow wooden board cavity thump (~115 Hz, fast decay so zero musical pitch)
            val boardThump = sin(2.0 * PI * (115.0 * pitchScale) * t) * exp(-t * 95.0) * 0.55

            // Inharmonic wooden piece body modes (fast damping, non-musical)
            val woodMode1 = sin(2.0 * PI * (310.0 * pitchScale) * t) * exp(-t * 165.0) * 0.28
            val woodMode2 = sin(2.0 * PI * (685.0 * pitchScale) * t) * exp(-t * 240.0) * 0.16
            val woodRattle = lp2 * exp(-t * 110.0) * 0.25

            val raw = (impactNoise + boardThump + woodMode1 + woodMode2 + woodRattle) * gain
            val clipped = raw.coerceIn(-1.0, 1.0)
            out[i] = (clipped * Short.MAX_VALUE).toInt().toShort()
        }
        return out
    }

    private fun generateWoodCapture(): ShortArray {
        val first = generateWoodTap(0.95, 1.12)
        val second = generateWoodTap(0.85, 0.92)
        val gap = (SAMPLE_RATE * 0.032).toInt()
        val out = ShortArray(gap + second.size)
        for (i in first.indices) {
            if (i < out.size) out[i] = first[i]
        }
        for (i in second.indices) {
            val idx = gap + i
            val mixed = (out[idx].toInt() + second[i].toInt()).coerceIn(Short.MIN_VALUE.toInt(), Short.MAX_VALUE.toInt())
            out[idx] = mixed.toShort()
        }
        return out
    }

    // Dry mechanical analog timer escapement click ("tik" / "tok"), zero sine-beep
    private fun generateMechanicalTick(isTik: Boolean): ShortArray {
        val n = (SAMPLE_RATE * 0.018).toInt()
        val out = ShortArray(n)
        val rng = Random(if (isTik) 101 else 202)
        var lp = 0.0
        val centerFreq = if (isTik) 1180.0 else 890.0

        for (i in 0 until n) {
            val t = i.toDouble() / SAMPLE_RATE
            val noise = rng.nextDouble() * 2.0 - 1.0
            lp = 0.55 * lp + 0.45 * noise

            // Primary gear tooth click (0ms) + tiny secondary escapement bounce (3.5ms)
            val env1 = exp(-t * 620.0)
            val t2 = (t - 0.0035).coerceAtLeast(0.0)
            val env2 = if (t >= 0.0035) exp(-t2 * 700.0) * 0.55 else 0.0

            val body = sin(2.0 * PI * centerFreq * t) * exp(-t * 520.0) * 0.25
            val sample = ((lp * (env1 + env2) * 0.9 + body) * 0.52).coerceIn(-1.0, 1.0)
            out[i] = (sample * Short.MAX_VALUE).toInt().toShort()
        }
        return out
    }

    private fun generatePiecesPour(): ShortArray {
        val totalSamples = (SAMPLE_RATE * 1.1).toInt()
        val mix = DoubleArray(totalSamples)
        val rng = Random(77)

        for (k in 0 until 24) {
            val startSec = 0.02 + k * 0.038 + rng.nextDouble() * 0.024
            val startIdx = (startSec * SAMPLE_RATE).toInt()
            val pitchScale = 0.8 + rng.nextDouble() * 0.55
            val amp = (0.65 - k * 0.018).coerceAtLeast(0.22)
            val tap = generateWoodTap(amp, pitchScale)
            for (i in tap.indices) {
                val idx = startIdx + i
                if (idx < totalSamples) {
                    mix[idx] += tap[i].toDouble() / Short.MAX_VALUE
                }
            }
        }

        val out = ShortArray(totalSamples)
        for (i in 0 until totalSamples) {
            out[i] = (mix[i].coerceIn(-1.0, 1.0) * Short.MAX_VALUE).toInt().toShort()
        }
        return out
    }
}
