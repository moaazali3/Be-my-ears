package eg.bemyears.service

import android.annotation.SuppressLint
import android.app.Activity
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioPlaybackCaptureConfiguration
import android.media.AudioRecord
import android.media.MediaRecorder
import android.media.projection.MediaProjection
import android.media.projection.MediaProjectionManager
import android.os.Build
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.os.Process
import androidx.core.app.NotificationCompat
import androidx.core.app.ServiceCompat
import eg.bemyears.MainActivity
import eg.bemyears.R
import eg.bemyears.audio.StreamAgc
import eg.bemyears.data.AppPrefs
import eg.bemyears.engine.AsrEngine
import eg.bemyears.engine.LiveSession
import eg.bemyears.engine.NativeDiarizer
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import org.json.JSONArray
import java.util.concurrent.LinkedBlockingQueue
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean
import kotlin.concurrent.thread

data class OverlayState(
    val isRunning: Boolean = false,
    val sourceMode: String = OverlayCaptionService.SOURCE_MEDIA,
    val error: String? = null
)

/**
 * Foreground service that renders a floating Braun caption overlay above other apps
 * and transcribes either:
 * - Internal app playback audio (TikTok, YouTube, Reels, media) via [AudioPlaybackCaptureConfiguration] (API 29+)
 * - Microphone audio via [AudioRecord] fallback
 */
class OverlayCaptionService : Service() {

    private val mainHandler = Handler(Looper.getMainLooper())
    private val running = AtomicBoolean(false)
    private var captureWorker: Thread? = null
    private var asrWorker: Thread? = null
    private var overlay: OverlayViewHolder? = null
    private var mediaProjection: MediaProjection? = null

    private val projectionCallback = object : MediaProjection.Callback() {
        override fun onStop() {
            stopCaptureAndDetach()
            stopSelf()
        }
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        ensureNotificationChannel()
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_REFRESH_APPEARANCE -> {
                val s = AppPrefs.load(this)
                mainHandler.post {
                    overlay?.updateAppearance(s.overlayFontSizeSp, s.overlayHeightDp, s.overlayOpacity)
                }
                return START_NOT_STICKY
            }
            ACTION_STOP -> {
                stopCaptureAndDetach()
                stopSelf()
                return START_NOT_STICKY
            }
            ACTION_START_MEDIA -> {
                val resultCode = intent.getIntExtra(EXTRA_RESULT_CODE, Activity.RESULT_CANCELED)
                @Suppress("DEPRECATION")
                val data = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                    intent.getParcelableExtra(EXTRA_PROJECTION_DATA, Intent::class.java)
                } else {
                    intent.getParcelableExtra(EXTRA_PROJECTION_DATA)
                }
                val hint = intent.getStringExtra(EXTRA_CONTEXT_HINT)?.takeIf { it.isNotBlank() }

                if (Build.VERSION.SDK_INT < Build.VERSION_CODES.Q || data == null || resultCode != Activity.RESULT_OK) {
                    _state.update {
                        it.copy(isRunning = false, error = "تعذّر بدء التقاط صوت التطبيقات")
                    }
                    stopSelf()
                    return START_NOT_STICKY
                }

                // Android 14+ requires startForeground(MEDIA_PROJECTION) BEFORE getMediaProjection().
                startForegroundTyped(ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PROJECTION, "صوت التطبيقات")
                val mpm = getSystemService(Context.MEDIA_PROJECTION_SERVICE) as MediaProjectionManager
                val projection = mpm.getMediaProjection(resultCode, data)
                if (projection == null) {
                    _state.update {
                        it.copy(isRunning = false, error = "رفض النظام التقاط صوت الشاشة")
                    }
                    stopSelf()
                    return START_NOT_STICKY
                }
                projection.registerCallback(projectionCallback, mainHandler)
                mediaProjection = projection

                attachOverlay("صوت التطبيقات")
                startCapture(SOURCE_MEDIA, projection, hint)
            }
            ACTION_START_MIC -> {
                val hint = intent.getStringExtra(EXTRA_CONTEXT_HINT)?.takeIf { it.isNotBlank() }
                startForegroundTyped(ServiceInfo.FOREGROUND_SERVICE_TYPE_MICROPHONE, "المايكروفون")
                attachOverlay("المايك")
                startCapture(SOURCE_MIC, null, hint)
            }
        }
        return START_NOT_STICKY
    }

    override fun onDestroy() {
        stopCaptureAndDetach()
        super.onDestroy()
    }

    private fun startForegroundTyped(fgType: Int, modeLabel: String) {
        val notification = buildNotification(modeLabel)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            ServiceCompat.startForeground(this, NOTIFICATION_ID, notification, fgType)
        } else {
            startForeground(NOTIFICATION_ID, notification)
        }
    }

    private fun ensureNotificationChannel() {
        val nm = getSystemService(NotificationManager::class.java)
        val channel = NotificationChannel(
            CHANNEL_ID,
            "الشريط العائم للترجمة",
            NotificationManager.IMPORTANCE_LOW
        ).apply {
            description = "إشعار دائم أثناء عرض الترجمة العائمة فوق التطبيقات"
            setSound(null, null)
            enableVibration(false)
        }
        nm.createNotificationChannel(channel)
    }

    private fun buildNotification(modeLabel: String): Notification {
        val openIntent = PendingIntent.getActivity(
            this,
            0,
            Intent(this, MainActivity::class.java).apply {
                flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
            },
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        val stopIntent = PendingIntent.getService(
            this,
            1,
            Intent(this, OverlayCaptionService::class.java).apply { action = ACTION_STOP },
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        return NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_stat_bemyears)
            .setContentTitle("Be My Ears — الشريط العائم ($modeLabel)")
            .setContentText("شغّال أوفلاين فوق التطبيقات")
            .setOngoing(true)
            .setSilent(true)
            .setContentIntent(openIntent)
            .addAction(0, "إيقاف", stopIntent)
            .build()
    }

    private fun attachOverlay(modeLabel: String) {
        val settings = AppPrefs.load(this)
        mainHandler.post {
            overlay?.detach()
            overlay = OverlayViewHolder(
                context = this,
                modeLabel = modeLabel,
                fontSizeSp = settings.overlayFontSizeSp,
                heightDp = settings.overlayHeightDp,
                opacity = settings.overlayOpacity,
                onClose = {
                    stopCaptureAndDetach()
                    stopSelf()
                }
            ).apply { attach() }
        }
    }

    @SuppressLint("MissingPermission")
    private fun startCapture(
        sourceMode: String,
        projection: MediaProjection?,
        contextHint: String?
    ) {
        if (!running.compareAndSet(false, true)) return
        _state.value = OverlayState(isRunning = true, sourceMode = sourceMode, error = null)

        asrWorker = thread(name = "overlay-asr-worker") {
            var recorder: AudioRecord? = null
            var session: LiveSession? = null
            var diarizer: NativeDiarizer? = null
            val ring = FloatRingBuffer(SAMPLE_RATE * 10)
            val diarizeEnabled = AppPrefs.load(applicationContext).diarizationEnabled
            val committed = ArrayList<CaptionTurn>()
            var partial = ""
            var lastCaptionUpdateMs = 0L
            val queue = LinkedBlockingQueue<Pair<FloatArray, Float>>(48) // ~15 s headroom

            try {
                AsrEngine.ensure(applicationContext)
                var waited = 0
                while (running.get() && !AsrEngine.ready && waited < 200) {
                    if (AsrEngine.initError != null) {
                        throw IllegalStateException(AsrEngine.initError)
                    }
                    Thread.sleep(100)
                    waited++
                }
                if (!running.get()) return@thread
                if (!AsrEngine.ready) {
                    throw IllegalStateException("الموديل لسه بيتجهّز، جرب تاني بعد لحظة.")
                }

                session = AsrEngine.createLiveSession(
                    lang = AsrEngine.DEFAULT_LANG,
                    beam = AsrEngine.DEFAULT_BEAM,
                    lowCpu = false,
                    contextHint = contextHint
                ) ?: throw IllegalStateException("تعذّر بدء جلسة الترجمة العائمة")

                if (diarizeEnabled) {
                    diarizer = AsrEngine.createDiarizer(maxSpeakers = 4, threshold = 0.80f)
                }

                val minBuf = AudioRecord.getMinBufferSize(
                    SAMPLE_RATE,
                    AudioFormat.CHANNEL_IN_MONO,
                    AudioFormat.ENCODING_PCM_16BIT
                ).coerceAtLeast(CHUNK_SAMPLES * 2)
                // At least 2 s PCM buffer so capture never overruns
                val recBufBytes = maxOf(minBuf * 4, SAMPLE_RATE * 2 * 2)

                recorder = if (sourceMode == SOURCE_MEDIA && Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q && projection != null) {
                    val config = AudioPlaybackCaptureConfiguration.Builder(projection)
                        .addMatchingUsage(AudioAttributes.USAGE_MEDIA)
                        .addMatchingUsage(AudioAttributes.USAGE_GAME)
                        .addMatchingUsage(AudioAttributes.USAGE_UNKNOWN)
                        .build()
                    val format = AudioFormat.Builder()
                        .setEncoding(AudioFormat.ENCODING_PCM_16BIT)
                        .setSampleRate(SAMPLE_RATE)
                        .setChannelMask(AudioFormat.CHANNEL_IN_MONO)
                        .build()
                    AudioRecord.Builder()
                        .setAudioPlaybackCaptureConfig(config)
                        .setAudioFormat(format)
                        .setBufferSizeInBytes(recBufBytes)
                        .build()
                } else {
                    AudioRecord(
                        MediaRecorder.AudioSource.VOICE_RECOGNITION,
                        SAMPLE_RATE,
                        AudioFormat.CHANNEL_IN_MONO,
                        AudioFormat.ENCODING_PCM_16BIT,
                        recBufBytes
                    )
                }

                if (recorder.state != AudioRecord.STATE_INITIALIZED) {
                    throw IllegalStateException(
                        if (sourceMode == SOURCE_MEDIA) "تعذّر التقاط صوت التطبيقات"
                        else "تعذّر فتح المايكروفون"
                    )
                }

                val activeRecorder = recorder
                activeRecorder.startRecording()

                // Producer thread: ONLY drains AudioRecord + AGC; never blocks on TinyASR.
                captureWorker = thread(name = "overlay-audio-capture") {
                    Process.setThreadPriority(Process.THREAD_PRIORITY_AUDIO)
                    val shortBuf = ShortArray(CHUNK_SAMPLES)
                    val floatBuf = FloatArray(CHUNK_SAMPLES)
                    val agc = StreamAgc()
                    while (running.get()) {
                        val read = activeRecorder.read(shortBuf, 0, CHUNK_SAMPLES, AudioRecord.READ_BLOCKING)
                        if (read <= 0) continue
                        for (i in 0 until read) {
                            floatBuf[i] = shortBuf[i] / 32768f
                        }
                        val level = agc.process(floatBuf, read)
                        val chunkCopy = floatBuf.copyOf(read)
                        queue.offer(chunkCopy to level)
                    }
                }

                // Consumer loop: feeds buffered PCM chunks into TinyASR beam=4 live session.
                while (running.get() || queue.isNotEmpty()) {
                    val item = queue.poll(120, TimeUnit.MILLISECONDS) ?: continue
                    val (chunk, level) = item
                    ring.push(chunk)
                    val json = session.push(chunk)
                    val now = System.currentTimeMillis()
                    if (lastCaptionUpdateMs > 0L && now - lastCaptionUpdateMs > STALE_CLEAR_MS && json != "[]") {
                        committed.clear()
                        partial = ""
                    }
                    val changed = applyEvents(json, committed, ring, diarizer) { newPartial -> partial = newPartial }
                    if (changed) {
                        lastCaptionUpdateMs = now
                    }
                    if (changed || level > 0.05f || partial.isNotEmpty()) {
                        val snapshotLines = formatOverlayLines(committed.takeLast(2))
                        val snapshotPartial = partial
                        mainHandler.post {
                            overlay?.updateCaption(snapshotLines, snapshotPartial, level)
                        }
                    }
                }
            } catch (e: Throwable) {
                if (running.get()) {
                    _state.update {
                        it.copy(
                            isRunning = false,
                            error = e.message ?: "حصلت مشكلة في الشريط العائم"
                        )
                    }
                }
            } finally {
                running.set(false)
                try { recorder?.stop() } catch (_: Throwable) {}
                captureWorker?.let { t ->
                    try { t.join(1000) } catch (_: InterruptedException) {}
                }
                captureWorker = null
                try { recorder?.release() } catch (_: Throwable) {}
                try { session?.close() } catch (_: Throwable) {}
                try { diarizer?.close() } catch (_: Throwable) {}
                try {
                    mediaProjection?.unregisterCallback(projectionCallback)
                    mediaProjection?.stop()
                } catch (_: Throwable) {}
                mediaProjection = null
                mainHandler.post {
                    overlay?.detach()
                    overlay = null
                }
                _state.update { it.copy(isRunning = false) }
            }
        }
    }

    private fun stopCaptureAndDetach() {
        running.set(false)
        captureWorker?.let { t ->
            try { t.join(1000) } catch (_: InterruptedException) {}
        }
        captureWorker = null
        asrWorker?.let { t ->
            try { t.join(2500) } catch (_: InterruptedException) {}
        }
        asrWorker = null
        mainHandler.post {
            overlay?.detach()
            overlay = null
        }
        try {
            mediaProjection?.unregisterCallback(projectionCallback)
            mediaProjection?.stop()
        } catch (_: Throwable) {}
        mediaProjection = null
        _state.update { it.copy(isRunning = false) }
    }

    private fun formatOverlayLines(turns: List<CaptionTurn>): List<String> {
        val multi = turns.map { it.speakerId }.filter { it > 0 }.toSet().size > 1
        if (!multi) return turns.map { it.text }
        var lastSpk = -1
        return turns.map { t ->
            if (t.speakerId > 0 && t.speakerId != lastSpk) {
                lastSpk = t.speakerId
                "م${t.speakerId}: ${t.text}"
            } else {
                t.text
            }
        }
    }

    private fun applyEvents(
        json: String,
        committed: MutableList<CaptionTurn>,
        ring: FloatRingBuffer,
        diarizer: NativeDiarizer?,
        onPartial: (String) -> Unit
    ): Boolean {
        val arr = try {
            JSONArray(json)
        } catch (_: Exception) {
            return false
        }
        var changed = false
        for (i in 0 until arr.length()) {
            val ev = arr.optJSONObject(i) ?: continue
            when (ev.optString("type")) {
                "commit" -> {
                    val wordsArr = ev.optJSONArray("words")
                    val text = joinWords(wordsArr)
                    if (text.isNotEmpty()) {
                        val spk = if (diarizer != null) {
                            val firstStart = wordsArr?.optJSONObject(0)?.optDouble("start", 0.0) ?: 0.0
                            val lastEnd = wordsArr?.optJSONObject((wordsArr.length() - 1).coerceAtLeast(0))
                                ?.optDouble("end", firstStart) ?: firstStart
                            val durSamples = ((lastEnd - firstStart).coerceIn(0.8, 9.0) * SAMPLE_RATE).toInt()
                            diarizer.identify(ring.tail(durSamples))
                        } else {
                            0
                        }
                        committed.add(CaptionTurn(text = text, speakerId = spk))
                        if (committed.size > 12) committed.removeAt(0)
                        onPartial("")
                        changed = true
                    }
                }
                "replace" -> {
                    val text = joinWords(ev.optJSONArray("words"))
                    if (text.isNotEmpty()) {
                        committed.clear()
                        committed.addAll(
                            text.split('\n').map { it.trim() }.filter { it.isNotEmpty() }
                                .map { CaptionTurn(text = it, speakerId = 0) }
                        )
                        onPartial("")
                        changed = true
                    }
                }
                "partial" -> {
                    val open = joinWords(ev.optJSONArray("open"))
                    val tail = joinWords(ev.optJSONArray("tail"))
                    val combined = listOf(open, tail)
                        .filter { it.isNotEmpty() }
                        .joinToString(" ")
                        .trim()
                    onPartial(combined)
                    changed = true
                }
            }
        }
        return changed
    }

    private fun joinWords(words: JSONArray?): String {
        if (words == null || words.length() == 0) return ""
        val sb = StringBuilder()
        for (i in 0 until words.length()) {
            val w = words.optJSONObject(i) ?: continue
            val t = w.optString("text")
            if (t.isEmpty()) continue
            val join = w.optBoolean("join", false)
            if (sb.isNotEmpty() && !join) sb.append(' ')
            sb.append(t)
        }
        return sb.toString()
            .replace(Regex("\\s+([،.؟!])"), "$1")
            .replace(Regex(" {2,}"), " ")
            .trim()
    }

    companion object {
        private const val CHANNEL_ID = "overlay_caption"
        private const val NOTIFICATION_ID = 1002
        private const val SAMPLE_RATE = 16_000
        private const val CHUNK_SAMPLES = 5_120 // 320 ms @ 16 kHz
        private const val STALE_CLEAR_MS = 5_000L

        const val SOURCE_MEDIA = "media"
        const val SOURCE_MIC = "mic"

        const val ACTION_START_MEDIA = "eg.bemyears.action.START_OVERLAY_MEDIA"
        const val ACTION_START_MIC = "eg.bemyears.action.START_OVERLAY_MIC"
        const val ACTION_STOP = "eg.bemyears.action.STOP_OVERLAY"
        const val ACTION_REFRESH_APPEARANCE = "eg.bemyears.action.REFRESH_OVERLAY"

        const val EXTRA_RESULT_CODE = "result_code"
        const val EXTRA_PROJECTION_DATA = "projection_data"
        const val EXTRA_CONTEXT_HINT = "context_hint"

        private val _state = MutableStateFlow(OverlayState())
        val state: StateFlow<OverlayState> = _state.asStateFlow()

        fun startMedia(ctx: Context, resultCode: Int, data: Intent, contextHint: String) {
            val intent = Intent(ctx, OverlayCaptionService::class.java).apply {
                action = ACTION_START_MEDIA
                putExtra(EXTRA_RESULT_CODE, resultCode)
                putExtra(EXTRA_PROJECTION_DATA, data)
                putExtra(EXTRA_CONTEXT_HINT, contextHint)
            }
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                ctx.startForegroundService(intent)
            } else {
                ctx.startService(intent)
            }
        }

        fun startMic(ctx: Context, contextHint: String) {
            val intent = Intent(ctx, OverlayCaptionService::class.java).apply {
                action = ACTION_START_MIC
                putExtra(EXTRA_CONTEXT_HINT, contextHint)
            }
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                ctx.startForegroundService(intent)
            } else {
                ctx.startService(intent)
            }
        }

        fun stop(ctx: Context) {
            ctx.startService(
                Intent(ctx, OverlayCaptionService::class.java).apply { action = ACTION_STOP }
            )
        }

        fun refreshAppearance(ctx: Context) {
            if (!_state.value.isRunning) return
            ctx.startService(
                Intent(ctx, OverlayCaptionService::class.java).apply {
                    action = ACTION_REFRESH_APPEARANCE
                }
            )
        }
    }
}
