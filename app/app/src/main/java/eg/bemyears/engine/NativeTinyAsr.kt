package eg.bemyears.engine

/**
 * Low-level JNI bindings to `libbemyears_jni.so` (Rust wrapper over TinyASR).
 *
 * Lifetime invariant:
 * - Free every `filePtr` and `sessionPtr` before calling [nativeFree] on its `modelPtr`.
 * - A single `filePtr` or `sessionPtr` must not be used concurrently from multiple threads.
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

    external fun nativeFileFree(filePtr: Long)

    // Live streaming session API (Phase 2: Live Mic / Phase 3: Overlay)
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
}
