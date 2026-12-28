package eg.bemyears.engine

import android.content.Context
import java.io.File
import java.io.FileOutputStream
import kotlin.concurrent.thread
import kotlin.math.min

/**
 * Process-wide native TinyASR engine singleton.
 *
 * Replaces the v0.2 WebView + WASM engine:
 * - Loads `ar.tzf` and `silero_vad.onnx` directly from app internal storage
 *   (copied once from assets on first run).
 * - Multi-threaded ARM SIMD inference via Rust `cargo-ndk`.
 * - Stays alive across activity recreation and ready for ForegroundServices
 *   (Phase 2 Live Mic & Phase 3 AudioPlaybackCapture Overlay).
 */
object AsrEngine {
    const val DEFAULT_LANG = "ar-EG"
    const val DEFAULT_BEAM = 4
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

    /**
     * Ensures the native model is extracted from assets and loaded into memory.
     * Safe to call repeatedly from any Activity or Service.
     */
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
     * Streams partial updates and progress percentages to [listener].
     */
    fun transcribeFile(
        pcm: FloatArray,
        lang: String = DEFAULT_LANG,
        beam: Int = DEFAULT_BEAM,
        contextHint: String? = null
    ) {
        val ptr = modelPtr
        if (ptr == 0L || !ready) {
            listener?.onError("الموديل لسه بيتجهّز، جرب تاني بعد لحظة.")
            return
        }

        thread(name = "tinyasr-file") {
            var filePtr = 0L
            try {
                filePtr = NativeTinyAsr.nativeFileNew(ptr, lang, beam, contextHint)
                if (filePtr == 0L) {
                    throw IllegalStateException("تعذّر بدء جلسة التفريغ")
                }

                val acc = StringBuilder()
                fun appendText(piece: String) {
                    val trimmed = piece.trim()
                    if (trimmed.isEmpty()) return
                    if (acc.isNotEmpty()) acc.append(' ')
                    acc.append(trimmed)
                    listener?.onPartial(cleanSpacing(acc.toString()))
                }

                var off = 0
                while (off < pcm.size) {
                    val end = min(off + CHUNK_SAMPLES, pcm.size)
                    val chunk = pcm.copyOfRange(off, end)
                    appendText(NativeTinyAsr.nativeFilePush(filePtr, chunk))
                    val pct = min(100, ((end.toLong() * 100L) / pcm.size.toLong()).toInt())
                    listener?.onProgress(pct)
                    off = end
                }

                appendText(NativeTinyAsr.nativeFileFinish(filePtr))
                listener?.onResult(cleanSpacing(acc.toString()))
            } catch (e: Throwable) {
                listener?.onError("مشكلة أثناء التفريغ: ${e.message ?: e.javaClass.simpleName}")
            } finally {
                if (filePtr != 0L) {
                    NativeTinyAsr.nativeFileFree(filePtr)
                }
            }
        }
    }

    /**
     * Creates a native streaming session for real-time audio (mic or playback capture).
     * Caller must call [LiveSession.close] when done.
     */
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

/**
 * Wrapper around a native `tinyasr::Session` for live audio streaming.
 * Returns JSON arrays of events (`commit`, `partial`, `eou`).
 */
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
