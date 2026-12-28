package eg.bemyears.engine

import android.content.Context
import org.json.JSONArray
import java.io.File
import java.io.FileOutputStream
import kotlin.concurrent.thread
import kotlin.math.min

data class TranscriptTurn(
    val text: String,
    val speakerId: Int = 0
)

/**
 * Process-wide native TinyASR engine singleton.
 */
object AsrEngine {
    const val DEFAULT_LANG = "ar-EG"
    const val DEFAULT_BEAM = 4
    private const val SAMPLE_RATE = 16_000
    private const val CHUNK_SAMPLES = 32_000 // 2 s @ 16 kHz for smooth progress + partials
    private const val MODEL_ASSET = "ar.tzf"
    private const val VAD_ASSET = "silero_vad.onnx"

    @Volatile var ready: Boolean = false
        private set
    @Volatile var initMs: Long = -1L
        private set
    @Volatile var initError: String? = null
        private set
    @Volatile private var modelPtr: Long = 0L
    @Volatile private var initializing: Boolean = false
    @Volatile var listener: Listener? = null

    private val loadLock = Any()

    interface Listener {
        fun onStage(stage: String)
        fun onReady(initMs: Long)
        fun onProgress(percent: Int)
        fun onPartial(text: String)
        fun onResult(text: String)
        fun onError(message: String)
    }

    fun ensure(ctx: Context) {
        if (ready || modelPtr != 0L) return
        val appCtx = ctx.applicationContext
        synchronized(loadLock) {
            if (ready || modelPtr != 0L || initializing) return
            initializing = true
            initError = null
        }

        thread(name = "tinyasr-init") {
            val t0 = System.currentTimeMillis()
            try {
                listener?.onStage("extract")
                val asrFile = ensureAssetCopied(appCtx, MODEL_ASSET)
                val vadFile = ensureAssetCopied(appCtx, VAD_ASSET)

                listener?.onStage("model")
                val threads = Runtime.getRuntime().availableProcessors().coerceIn(2, 4)
                val ptr = NativeTinyAsr.nativeLoad(asrFile.absolutePath, vadFile.absolutePath, threads)
                if (ptr == 0L) {
                    throw IllegalStateException("فشل تحميل الموديل (ptr=0)")
                }

                val elapsed = System.currentTimeMillis() - t0
                synchronized(loadLock) {
                    modelPtr = ptr
                    ready = true
                    initMs = elapsed
                    initializing = false
                }
                listener?.onReady(elapsed)
            } catch (e: Throwable) {
                val msg = e.message ?: e.javaClass.simpleName
                synchronized(loadLock) {
                    initializing = false
                    initError = msg
                }
                listener?.onError("تعذّر تجهيز محرك الصوت: $msg")
            }
        }
    }

    /**
     * Runs a chunked full-context file transcription on a background thread.
     * When [diarize] is true, slices each decoded piece's audio interval and tags
     * turns with speaker IDs (only when multiple speakers are actually detected).
     */
    fun transcribeFile(
        pcm: FloatArray,
        lang: String = DEFAULT_LANG,
        beam: Int = DEFAULT_BEAM,
        contextHint: String? = null,
        diarize: Boolean = true
    ) {
        val ptr = modelPtr
        if (ptr == 0L || !ready) {
            listener?.onError("الموديل لسه بيتجهّز، جرب تاني بعد لحظة.")
            return
        }

        thread(name = "tinyasr-file") {
            var filePtr = 0L
            var diarizer: NativeDiarizer? = null
            try {
                filePtr = NativeTinyAsr.nativeFileNew(ptr, lang, beam, contextHint)
                if (filePtr == 0L) {
                    throw IllegalStateException("تعذّر بدء جلسة التفريغ")
                }

                if (diarize) {
                    diarizer = createDiarizer(maxSpeakers = 4, threshold = 0.80f)
                }

                val turns = ArrayList<TranscriptTurn>()

                fun handleSegmentsJson(json: String) {
                    val arr = try {
                        JSONArray(json)
                    } catch (_: Exception) {
                        return
                    }
                    var updated = false
                    for (i in 0 until arr.length()) {
                        val obj = arr.optJSONObject(i) ?: continue
                        val text = cleanSpacing(obj.optString("text"))
                        if (text.isEmpty()) continue
                        val spk = if (diarizer != null) {
                            val sIdx = (obj.optDouble("start", 0.0) * SAMPLE_RATE).toInt()
                                .coerceIn(0, pcm.size)
                            val eIdx = (obj.optDouble("end", 0.0) * SAMPLE_RATE).toInt()
                                .coerceIn(sIdx, pcm.size)
                            if (eIdx > sIdx) diarizer!!.identify(pcm.copyOfRange(sIdx, eIdx)) else 1
                        } else {
                            0
                        }
                        turns.add(TranscriptTurn(text = text, speakerId = spk))
                        updated = true
                    }
                    if (updated) {
                        listener?.onPartial(formatTurns(turns))
                    }
                }

                var off = 0
                while (off < pcm.size) {
                    val end = min(off + CHUNK_SAMPLES, pcm.size)
                    val chunk = pcm.copyOfRange(off, end)
                    handleSegmentsJson(NativeTinyAsr.nativeFilePushSegments(filePtr, chunk))
                    val pct = min(100, ((end.toLong() * 100L) / pcm.size.toLong()).toInt())
                    listener?.onProgress(pct)
                    off = end
                }

                handleSegmentsJson(NativeTinyAsr.nativeFileFinishSegments(filePtr))
                listener?.onResult(formatTurns(turns))
            } catch (e: Throwable) {
                listener?.onError("مشكلة أثناء التفريغ: ${e.message ?: e.javaClass.simpleName}")
            } finally {
                diarizer?.close()
                if (filePtr != 0L) {
                    NativeTinyAsr.nativeFileFree(filePtr)
                }
            }
        }
    }

    fun createLiveSession(
        lang: String = DEFAULT_LANG,
        beam: Int = DEFAULT_BEAM,
        lowCpu: Boolean = false,
        contextHint: String? = null
    ): LiveSession? {
        val ptr = modelPtr
        if (ptr == 0L || !ready) return null
        val sessionPtr = NativeTinyAsr.nativeSessionNew(ptr, lang, beam, lowCpu, contextHint)
        return if (sessionPtr != 0L) LiveSession(sessionPtr) else null
    }

    fun createDiarizer(maxSpeakers: Int = 4, threshold: Float = 0.80f): NativeDiarizer? {
        val ptr = NativeTinyAsr.nativeDiarizerNew(maxSpeakers, threshold)
        return if (ptr != 0L) NativeDiarizer(ptr) else null
    }

    private fun formatTurns(turns: List<TranscriptTurn>): String {
        if (turns.isEmpty()) return ""
        val distinctSpeakers = turns.map { it.speakerId }.filter { it > 0 }.toSet()
        if (distinctSpeakers.size <= 1) {
            return cleanSpacing(turns.joinToString(" ") { it.text })
        }
        val sb = StringBuilder()
        var lastSpk = -1
        for (turn in turns) {
            if (turn.speakerId > 0 && turn.speakerId != lastSpk) {
                if (sb.isNotEmpty()) sb.append("\n\n")
                sb.append("المتحدث ").append(turn.speakerId).append(": ")
                lastSpk = turn.speakerId
            } else if (sb.isNotEmpty()) {
                sb.append(' ')
            }
            sb.append(turn.text)
        }
        return sb.toString().trim()
    }

    private fun ensureAssetCopied(ctx: Context, name: String): File {
        val outDir = File(ctx.filesDir, "models").apply { mkdirs() }
        val outFile = File(outDir, name)
        if (outFile.exists() && outFile.length() > 0L) {
            return outFile
        }
        val tmpFile = File(outDir, "$name.tmp")
        ctx.assets.open(name).use { input ->
            FileOutputStream(tmpFile).use { output ->
                input.copyTo(output, bufferSize = 64 * 1024)
            }
        }
        if (outFile.exists()) outFile.delete()
        if (!tmpFile.renameTo(outFile)) {
            tmpFile.copyTo(outFile, overwrite = true)
            tmpFile.delete()
        }
        return outFile
    }

    private fun cleanSpacing(s: String): String =
        s.replace(Regex("\\s+([،.؟!])"), "$1")
            .replace(Regex(" {2,}"), " ")
            .trim()
}

class LiveSession internal constructor(private var ptr: Long) : AutoCloseable {
    fun push(pcm: FloatArray): String {
        val p = ptr
        if (p == 0L) return "[]"
        return NativeTinyAsr.nativeSessionPush(p, pcm)
    }

    fun finish(): String {
        val p = ptr
        if (p == 0L) return "[]"
        return NativeTinyAsr.nativeSessionFinish(p)
    }

    override fun close() {
        val p = ptr
        if (p != 0L) {
            ptr = 0L
            NativeTinyAsr.nativeSessionFree(p)
        }
    }
}

class NativeDiarizer internal constructor(private var ptr: Long) : AutoCloseable {
    fun identify(pcm: FloatArray): Int {
        val p = ptr
        if (p == 0L || pcm.isEmpty()) return 1
        return NativeTinyAsr.nativeDiarizerIdentify(p, pcm)
    }

    fun reset() {
        val p = ptr
        if (p != 0L) NativeTinyAsr.nativeDiarizerReset(p)
    }

    override fun close() {
        val p = ptr
        if (p != 0L) {
            ptr = 0L
            NativeTinyAsr.nativeDiarizerFree(p)
        }
    }
}
