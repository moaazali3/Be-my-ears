package eg.bemyears.engine

/**
 * Low-level JNI bindings to `libbemyears_jni.so` (Rust wrapper over TinyASR
 * plus lightweight offline acoustic speaker diarization).
 *
 * Lifetime invariant:
 * - Free every `filePtr` and `sessionPtr` before calling [nativeFree] on its `modelPtr`.
 * - A single `filePtr`, `sessionPtr`, or `diarizerPtr` must not be used concurrently from multiple threads.
 * - `modelPtr` may serve multiple sequential or concurrent sessions/files.
 */
object NativeTinyAsr {
    init {
        System.loadLibrary("bemyears_jni")
    }

    external fun nativeVersion(): Int

    external fun nativeLoad(asrPath: String, vadPath: String, threads: Int): Long

    external fun nativeFree(modelPtr: Long)

    // File transcription API (chunked full-context second pass)
    external fun nativeFileNew(
        modelPtr: Long,
        lang: String,
        beam: Int,
        contextHint: String?
    ): Long

    external fun nativeFilePush(filePtr: Long, pcm: FloatArray): String

    external fun nativeFileFinish(filePtr: Long): String

    // Segment-aware file API returning JSON [{"text","start","end"}] for speaker diarization
    external fun nativeFilePushSegments(filePtr: Long, pcm: FloatArray): String

    external fun nativeFileFinishSegments(filePtr: Long): String

    external fun nativeFileFree(filePtr: Long)

    // Live streaming session API (Live Mic / Floating Overlay)
    external fun nativeSessionNew(
        modelPtr: Long,
        lang: String,
        beam: Int,
        lowCpu: Boolean,
        contextHint: String?
    ): Long

    external fun nativeSessionPush(sessionPtr: Long, pcm: FloatArray): String

    external fun nativeSessionFinish(sessionPtr: Long): String

    external fun nativeSessionFree(sessionPtr: Long)

    // Lightweight offline acoustic speaker diarizer (0 MB extra model download)
    external fun nativeDiarizerNew(maxSpeakers: Int, threshold: Float): Long

    external fun nativeDiarizerIdentify(diarizerPtr: Long, pcm: FloatArray): Int

    external fun nativeDiarizerReset(diarizerPtr: Long)

    external fun nativeDiarizerFree(diarizerPtr: Long)
}
