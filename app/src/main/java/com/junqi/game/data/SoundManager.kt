package com.junqi.game.data

import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioManager
import android.media.AudioTrack
import java.util.concurrent.Executors
import kotlin.math.PI
import kotlin.math.exp
import kotlin.math.sin
import kotlin.random.Random

/**
 * Offline procedural PCM sound effects synthesizer requiring zero bundled audio assets.
 */
class SoundManager {

    @Volatile
    var enabled: Boolean = true

    private val executor = Executors.newSingleThreadExecutor()

    private val selectTone by lazy { synthesizeTone(freqStart = 760.0, freqEnd = 620.0, durationMs = 45, amp = 0.25) }
    private val moveTone by lazy { synthesizeTone(freqStart = 240.0, freqEnd = 135.0, durationMs = 85, amp = 0.35) }
    private val flipTone by lazy { synthesizeTone(freqStart = 420.0, freqEnd = 780.0, durationMs = 70, amp = 0.30) }
    private val clashWinTone by lazy {
        synthesizeSequence(
            listOf(
                ToneSpec(360.0, 440.0, 80, 0.35),
                ToneSpec(580.0, 620.0, 120, 0.38)
            )
        )
    }
    private val clashLossTone by lazy {
        synthesizeSequence(
            listOf(
                ToneSpec(260.0, 170.0, 120, 0.38),
                ToneSpec(150.0, 110.0, 130, 0.30)
            )
        )
    }
    private val explosionTone by lazy { synthesizeExplosion(durationMs = 240) }
    private val victoryTone by lazy {
        synthesizeSequence(
            listOf(
                ToneSpec(523.25, 523.25, 110, 0.35),
                ToneSpec(659.25, 659.25, 110, 0.35),
                ToneSpec(783.99, 783.99, 130, 0.38),
                ToneSpec(1046.5, 1046.5, 240, 0.40)
            )
        )
    }
    private val defeatTone by lazy {
        synthesizeSequence(
            listOf(
                ToneSpec(392.0, 370.0, 180, 0.35),
                ToneSpec(293.66, 260.0, 280, 0.35)
            )
        )
    }

    fun playSelect() = playAsync(selectTone)
    fun playMove() = playAsync(moveTone)
    fun playFlip() = playAsync(flipTone)
    fun playClashWin() = playAsync(clashWinTone)
    fun playClashLoss() = playAsync(clashLossTone)
    fun playExplosion() = playAsync(explosionTone)
    fun playVictory() = playAsync(victoryTone)
    fun playDefeat() = playAsync(defeatTone)

    fun release() {
        executor.shutdownNow()
    }

    private fun playAsync(samples: ShortArray) {
        if (!enabled) return
        executor.execute {
            var track: AudioTrack? = null
            try {
                val minBuffer = AudioTrack.getMinBufferSize(
                    SAMPLE_RATE,
                    AudioFormat.CHANNEL_OUT_MONO,
                    AudioFormat.ENCODING_PCM_16BIT
                ).coerceAtLeast(2048)

                val attributes = AudioAttributes.Builder()
                    .setUsage(AudioAttributes.USAGE_GAME)
                    .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                    .build()

                val format = AudioFormat.Builder()
                    .setEncoding(AudioFormat.ENCODING_PCM_16BIT)
                    .setSampleRate(SAMPLE_RATE)
                    .setChannelMask(AudioFormat.CHANNEL_OUT_MONO)
                    .build()

                track = AudioTrack(
                    attributes,
                    format,
                    maxOf(samples.size * 2, minBuffer),
                    AudioTrack.MODE_STREAM,
                    AudioManager.AUDIO_SESSION_ID_GENERATE
                )
                if (track.state == AudioTrack.STATE_INITIALIZED) {
                    track.play()
                    track.write(samples, 0, samples.size)
                    track.stop()
                }
            } catch (_: Throwable) {
                // Ignore audio output errors on headless/muted devices
            } finally {
                try {
                    track?.release()
                } catch (_: Throwable) {
                }
            }
        }
    }

    private data class ToneSpec(
        val freqStart: Double,
        val freqEnd: Double,
        val durationMs: Int,
        val amp: Double
    )

    private fun synthesizeTone(
        freqStart: Double,
        freqEnd: Double,
        durationMs: Int,
        amp: Double
    ): ShortArray {
        val count = (SAMPLE_RATE * durationMs) / 1000
        val out = ShortArray(count)
        var phase = 0.0
        for (i in 0 until count) {
            val t = i.toDouble() / count
            val freq = freqStart + (freqEnd - freqStart) * t
            phase += 2.0 * PI * freq / SAMPLE_RATE
            val env = exp(-4.5 * t) * (1.0 - exp(-60.0 * t))
            val sample = (sin(phase) * env * amp * Short.MAX_VALUE).toInt()
            out[i] = sample.coerceIn(Short.MIN_VALUE.toInt(), Short.MAX_VALUE.toInt()).toShort()
        }
        return out
    }

    private fun synthesizeSequence(specs: List<ToneSpec>): ShortArray {
        val segments = specs.map { synthesizeTone(it.freqStart, it.freqEnd, it.durationMs, it.amp) }
        val total = segments.sumOf { it.size }
        val out = ShortArray(total)
        var offset = 0
        for (seg in segments) {
            seg.copyInto(out, offset)
            offset += seg.size
        }
        return out
    }

    private fun synthesizeExplosion(durationMs: Int): ShortArray {
        val count = (SAMPLE_RATE * durationMs) / 1000
        val out = ShortArray(count)
        val rng = Random(42)
        var lowPass = 0.0
        for (i in 0 until count) {
            val t = i.toDouble() / count
            val noise = rng.nextDouble(-1.0, 1.0)
            lowPass = lowPass * 0.72 + noise * 0.28
            val punch = sin(2.0 * PI * (120.0 - 70.0 * t) * (i.toDouble() / SAMPLE_RATE)) * 0.4
            val env = exp(-5.0 * t)
            val sample = ((lowPass * 0.8 + punch) * env * 0.5 * Short.MAX_VALUE).toInt()
            out[i] = sample.coerceIn(Short.MIN_VALUE.toInt(), Short.MAX_VALUE.toInt()).toShort()
        }
        return out
    }

    companion object {
        private const val SAMPLE_RATE = 44100
    }
}
