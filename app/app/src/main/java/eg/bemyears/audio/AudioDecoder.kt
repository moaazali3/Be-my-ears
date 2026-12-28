package eg.bemyears.audio

import android.content.Context
import android.media.AudioFormat
import android.media.MediaCodec
import android.media.MediaExtractor
import android.media.MediaFormat
import android.net.Uri
import java.nio.ByteOrder
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.min
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * Growable primitive float buffer (~4 bytes/sample instead of ~24 bytes/sample boxed Float).
 * Prevents OOM and GC stalls when decoding long voice notes on low-RAM phones.
 */
private class PrimitiveFloatList(initialCapacity: Int = 1 shl 18) {
    var data = FloatArray(initialCapacity)
        private set
    var size: Int = 0
        private set

    fun add(v: Float) {
        if (size == data.size) {
            data = data.copyOf(data.size + (data.size ushr 1).coerceAtLeast(1024))
        }
        data[size++] = v
    }

    fun isEmpty(): Boolean = size == 0
}

/**
 * Decodes compressed audio files (ogg/opus/m4a/mp3/wav) into 16 kHz mono float32 PCM
 * in [-1, 1], with gentle loudness normalization, windowed-sinc anti-aliased resampling,
 * and 0.3 s silence padding on both ends for Silero VAD edges.
 */
object AudioDecoder {
    const val TARGET_SAMPLE_RATE = 16_000
    private const val EDGE_PAD_SAMPLES = 4_800 // 0.3 s @ 16 kHz

    fun decodeTo16kMono(ctx: Context, uri: Uri): FloatArray {
        val extractor = MediaExtractor()
        ctx.contentResolver.openFileDescriptor(uri, "r")!!.use {
            extractor.setDataSource(it.fileDescriptor)
        }
        var track = -1
        var format: MediaFormat? = null
        for (i in 0 until extractor.trackCount) {
            val f = extractor.getTrackFormat(i)
            if (f.getString(MediaFormat.KEY_MIME)?.startsWith("audio/") == true) {
                track = i
                format = f
                break
            }
        }
        require(track >= 0 && format != null) { "no audio track" }
        extractor.selectTrack(track)

        val mime = format.getString(MediaFormat.KEY_MIME)!!
        val srcRate = format.getInteger(MediaFormat.KEY_SAMPLE_RATE)
        val channels = format.getInteger(MediaFormat.KEY_CHANNEL_COUNT)
        val codec = MediaCodec.createDecoderByType(mime)
        codec.configure(format, null, null, 0)
        codec.start()

        val samples = PrimitiveFloatList(1 shl 18)
        val info = MediaCodec.BufferInfo()
        var inputDone = false
        var outputDone = false
        var pcmFloat = false

        try {
            while (!outputDone) {
                if (!inputDone) {
                    val idx = codec.dequeueInputBuffer(10_000)
                    if (idx >= 0) {
                        val buf = codec.getInputBuffer(idx)!!
                        val n = extractor.readSampleData(buf, 0)
                        if (n < 0) {
                            codec.queueInputBuffer(idx, 0, 0, 0, MediaCodec.BUFFER_FLAG_END_OF_STREAM)
                            inputDone = true
                        } else {
                            codec.queueInputBuffer(idx, 0, n, extractor.sampleTime, 0)
                            extractor.advance()
                        }
                    }
                }
                val outIdx = codec.dequeueOutputBuffer(info, 10_000)
                if (outIdx >= 0) {
                    val buf = codec.getOutputBuffer(outIdx)!!
                    buf.position(info.offset)
                    buf.limit(info.offset + info.size)
                    buf.order(ByteOrder.LITTLE_ENDIAN)
                    if (pcmFloat) {
                        val fb = buf.asFloatBuffer()
                        val rem = fb.remaining()
                        var i = 0
                        while (i < rem) {
                            var sum = 0f
                            for (c in 0 until channels) {
                                if (i + c < rem) sum += fb.get(i + c)
                            }
                            samples.add(sum / channels)
                            i += channels
                        }
                    } else {
                        val sb = buf.asShortBuffer()
                        val rem = sb.remaining()
                        var i = 0
                        while (i < rem) {
                            var sum = 0f
                            for (c in 0 until channels) {
                                if (i + c < rem) sum += sb.get(i + c) / 32768f
                            }
                            samples.add(sum / channels)
                            i += channels
                        }
                    }
                    codec.releaseOutputBuffer(outIdx, false)
                    if (info.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM != 0) outputDone = true
                } else if (outIdx == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED) {
                    val of = codec.outputFormat
                    if (of.containsKey(MediaFormat.KEY_PCM_ENCODING)) {
                        pcmFloat = of.getInteger(MediaFormat.KEY_PCM_ENCODING) == AudioFormat.ENCODING_PCM_FLOAT
                    }
                }
            }
        } finally {
            try { codec.stop() } catch (_: Throwable) {}
            try { codec.release() } catch (_: Throwable) {}
            try { extractor.release() } catch (_: Throwable) {}
        }

        require(!samples.isEmpty()) { "empty audio" }

        val n = samples.size
        val raw = samples.data

        // Gentle loudness normalization: quiet voice notes lose words.
        var peak = 0f
        var sq = 0.0
        for (i in 0 until n) {
            val s = raw[i]
            peak = maxOf(peak, abs(s))
            sq += s * s
        }
        val rms = sqrt(sq / n).toFloat()
        val gain = if (peak > 0.001f) {
            min(0.89f / peak, 0.12f / maxOf(rms, 0.001f)).coerceIn(0.5f, 4f)
        } else {
            1f
        }

        // Fast path when already 16 kHz.
        if (srcRate == TARGET_SAMPLE_RATE) {
            val out = FloatArray(n + EDGE_PAD_SAMPLES * 2)
            for (i in 0 until n) {
                out[EDGE_PAD_SAMPLES + i] = (raw[i] * gain).coerceIn(-1f, 1f)
            }
            return out
        }

        // Windowed-sinc anti-aliased resampling to 16 kHz.
        val ratio = srcRate / TARGET_SAMPLE_RATE.toDouble()
        val outLen = (n / ratio).toInt()
        val out = FloatArray(outLen + EDGE_PAD_SAMPLES * 2)
        val half = 16
        val cutoff = min(1.0, 1.0 / ratio) * 0.92
        for (i in 0 until outLen) {
            val pos = i * ratio
            val center = pos.toInt()
            var acc = 0.0
            var wsum = 0.0
            for (j in center - half..center + half) {
                if (j < 0 || j >= n) continue
                val d = (pos - j) * cutoff
                val sinc = if (abs(d) < 1e-9) 1.0 else sin(Math.PI * d) / (Math.PI * d)
                val win = 0.5 + 0.5 * cos(Math.PI * (pos - j) / half)
                val w = sinc * win
                acc += raw[j] * w
                wsum += w
            }
            val v = if (wsum != 0.0) (acc / wsum * gain).toFloat() else 0f
            out[EDGE_PAD_SAMPLES + i] = v.coerceIn(-1f, 1f)
        }
        return out
    }
}
