package eg.bemyears.audio

import kotlin.math.abs
import kotlin.math.min
import kotlin.math.sqrt

/**
 * Lightweight streaming Automatic Gain Control (AGC) for 16 kHz mono float32 PCM chunks.
 *
 * Brings quiet AudioPlaybackCapture / distant microphone speech up toward the ~0.11 RMS
 * level expected by Silero VAD and TinyASR without amplifying silence or clipping peaks.
 *
 * Uses instant snap-on-onset after silence so the very first words of a sentence or voice
 * note (e.g. "السلام عليكم ورحمة الله وبركاته") are not dropped while waiting for gain ramp-up.
 */
class StreamAgc(
    private val targetRms: Float = 0.11f,
    private val noiseFloorRms: Float = 0.004f,
    private val minGain: Float = 0.5f,
    private val maxGain: Float = 6.0f
) {
    private var currentGain = 1.0f
    private var envRms = targetRms
    private var silentChunks = REARM_SILENT_CHUNKS

    /**
     * Normalizes [samples] in-place and returns a visual meter level in `[0f, 1f]`.
     */
    fun process(samples: FloatArray, count: Int = samples.size): Float {
        if (count <= 0) return 0f

        var sq = 0.0
        var peak = 0f
        for (i in 0 until count) {
            val s = samples[i]
            val a = abs(s)
            if (a > peak) peak = a
            sq += s * s
        }
        val rms = sqrt(sq / count).toFloat()

        val prevGain: Float
        val nextGain: Float

        if (rms > noiseFloorRms) {
            val peakLimit = if (peak > 0.001f) 0.89f / peak else maxGain
            if (silentChunks >= REARM_SILENT_CHUNKS) {
                // Snap immediately on speech onset after silence so opening words are never dropped
                envRms = rms
                val desired = (targetRms / envRms.coerceAtLeast(noiseFloorRms))
                    .coerceIn(minGain, maxGain)
                nextGain = min(desired, peakLimit).coerceIn(minGain, maxGain)
                prevGain = nextGain
            } else {
                // Responsive envelope during continuous speech
                val alpha = if (rms > envRms) 0.25f else 0.18f
                envRms = envRms + alpha * (rms - envRms)
                val desired = (targetRms / envRms.coerceAtLeast(noiseFloorRms))
                    .coerceIn(minGain, maxGain)
                nextGain = min(desired, peakLimit).coerceIn(minGain, maxGain)
                prevGain = currentGain
            }
            silentChunks = 0
        } else {
            // Do not boost background noise during silence
            prevGain = currentGain
            nextGain = currentGain
            silentChunks++
        }

        // Smooth linear ramp across the chunk to prevent audible gain-step clicks
        val invCount = 1f / count
        for (i in 0 until count) {
            val g = prevGain + (nextGain - prevGain) * (i * invCount)
            samples[i] = (samples[i] * g).coerceIn(-1f, 1f)
        }
        currentGain = nextGain

        val postRms = (rms * nextGain).coerceAtLeast(0f)
        return ((postRms - 0.008f) / 0.14f).coerceIn(0f, 1f)
    }

    companion object {
        // ~1.6 s of silence (5 × 320 ms chunks) rearms instant onset snap
        private const val REARM_SILENT_CHUNKS = 5
    }
}
