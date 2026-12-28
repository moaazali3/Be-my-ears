package eg.bemyears.service

import android.annotation.SuppressLint
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.media.AudioFormat
import android.media.AudioRecord
import android.media.MediaRecorder
import android.os.Build
import android.os.IBinder
import androidx.core.app.NotificationCompat
import androidx.core.app.ServiceCompat
import eg.bemyears.MainActivity
import eg.bemyears.engine.AsrEngine
import eg.bemyears.engine.LiveSession
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import org.json.JSONArray
import java.util.concurrent.atomic.AtomicBoolean
import kotlin.concurrent.thread
import kotlin.math.sqrt

data class LiveCaptionState(
    val isListening: Boolean = false,
    val isPreparing: Boolean = false,
    val amplitudes: List<Float> = List(METER_BARS) { 0f },
    val committedLines: List<String> = emptyList(),
    val partialText: String = "",
    val error: String? = null
) {
    val hasText: Boolean get() = committedLines.isNotEmpty() || partialText.isNotBlank()

    fun fullText(): String = buildString {
        committedLines.forEachIndexed { idx, line ->
            if (idx > 0) append('\n')
            append(line)
        }
        if (partialText.isNotBlank()) {
            if (isNotEmpty()) append('\n')
            append(partialText)
        }
    }.trim()

    companion object {
        const val METER_BARS = 32
    }
}

/**
 * Foreground service that captures live 16 kHz mono microphone audio via [AudioRecord]
 * and streams it directly into the native TinyASR [LiveSession].
 */
class LiveCaptionService : Service() {

    private val running = AtomicBoolean(false)
    private var worker: Thread? = null

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        ensureNotificationChannel()
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_STOP -> {
                stopCapture()
                stopSelf()
                return START_NOT_STICKY
            }
            ACTION_START, null -> {
                val hint = intent?.getStringExtra(EXTRA_CONTEXT_HINT)?.takeIf { it.isNotBlank() }
                startForegroundWithNotification()
                startCapture(hint)
            }
        }
        return START_NOT_STICKY
    }

    override fun onDestroy() {
        stopCapture()
        super.onDestroy()
    }

    private fun startForegroundWithNotification() {
        val notification = buildNotification()
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            ServiceCompat.startForeground(
                this,
                NOTIFICATION_ID,
                notification,
                ServiceInfo.FOREGROUND_SERVICE_TYPE_MICROPHONE
            )
        } else {
            startForeground(NOTIFICATION_ID, notification)
        }
    }

    private fun ensureNotificationChannel() {
        val nm = getSystemService(NotificationManager::class.java)
        val channel = NotificationChannel(
            CHANNEL_ID,
            "الاستماع المباشر",
            NotificationManager.IMPORTANCE_LOW
        ).apply {
            description = "إشعار دائم أثناء تشغيل الترجمة المباشرة من المايك"
            setSound(null, null)
            enableVibration(false)
        }
        nm.createNotificationChannel(channel)
    }

    private fun buildNotification(): Notification {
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
            Intent(this, LiveCaptionService::class.java).apply { action = ACTION_STOP },
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        return NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(android.R.drawable.ic_btn_speak_now)
            .setContentTitle("Be My Ears — مباشر")
            .setContentText("بيسمع ويكتب الكلام أوفلاين")
            .setOngoing(true)
            .setSilent(true)
            .setContentIntent(openIntent)
            .addAction(0, "إيقاف", stopIntent)
            .build()
    }

    @SuppressLint("MissingPermission")
    private fun startCapture(contextHint: String?) {
        if (!running.compareAndSet(false, true)) return

        _state.update {
            it.copy(
                isListening = true,
                isPreparing = !AsrEngine.ready,
                error = null
            )
        }

        worker = thread(name = "live-caption-audio") {
            var recorder: AudioRecord? = null
            var session: LiveSession? = null
            try {
                AsrEngine.ensure(applicationContext)
                // Wait up to ~20s for model initialization on cold start.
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

                _state.update { it.copy(isPreparing = false) }

                session = AsrEngine.createLiveSession(
                    lang = AsrEngine.DEFAULT_LANG,
                    beam = AsrEngine.DEFAULT_BEAM,
                    lowCpu = false,
                    contextHint = contextHint
                ) ?: throw IllegalStateException("تعذّر بدء جلسة الاستماع المباشر")

                val minBuf = AudioRecord.getMinBufferSize(
                    SAMPLE_RATE,
                    AudioFormat.CHANNEL_IN_MONO,
                    AudioFormat.ENCODING_PCM_16BIT
                ).coerceAtLeast(CHUNK_SAMPLES * 2)

                recorder = AudioRecord(
                    MediaRecorder.AudioSource.VOICE_RECOGNITION,
                    SAMPLE_RATE,
                    AudioFormat.CHANNEL_IN_MONO,
                    AudioFormat.ENCODING_PCM_16BIT,
                    minBuf * 2
                )
                if (recorder.state != AudioRecord.STATE_INITIALIZED) {
                    throw IllegalStateException("تعذّر فتح المايكروفون")
                }

                recorder.startRecording()
                val shortBuf = ShortArray(CHUNK_SAMPLES)
                val floatBuf = FloatArray(CHUNK_SAMPLES)

                while (running.get()) {
                    val read = recorder.read(shortBuf, 0, CHUNK_SAMPLES, AudioRecord.READ_BLOCKING)
                    if (read <= 0) continue

                    var sq = 0.0
                    for (i in 0 until read) {
                        val v = shortBuf[i] / 32768f
                        floatBuf[i] = v
                        sq += v * v
                    }
                    val rms = sqrt(sq / read).toFloat()
                    // Map speech RMS (~0.005..0.18) smoothly to 0..1 for the visual meter.
                    val level = ((rms - 0.004f) / 0.14f).coerceIn(0f, 1f)

                    val chunk = if (read == CHUNK_SAMPLES) floatBuf else floatBuf.copyOf(read)
                    val eventsJson = session.push(chunk)
                    applyEvents(eventsJson, level)
                }

                // Flush trailing words cleanly on stop.
                val finalJson = session.finish()
                applyEvents(finalJson, 0f)
            } catch (e: Throwable) {
                if (running.get()) {
                    _state.update {
                        it.copy(
                            isListening = false,
                            isPreparing = false,
                            error = e.message ?: "حصلت مشكلة في المايك"
                        )
                    }
                }
            } finally {
                running.set(false)
                try { recorder?.stop() } catch (_: Throwable) {}
                try { recorder?.release() } catch (_: Throwable) {}
                try { session?.close() } catch (_: Throwable) {}
                _state.update {
                    it.copy(
                        isListening = false,
                        isPreparing = false,
                        amplitudes = List(LiveCaptionState.METER_BARS) { 0f },
                        partialText = ""
                    )
                }
            }
        }
    }

    private fun stopCapture() {
        running.set(false)
        worker?.let { t ->
            try { t.join(2500) } catch (_: InterruptedException) {}
        }
        worker = null
    }

    private fun applyEvents(json: String, level: Float) {
        val arr = try {
            JSONArray(json)
        } catch (_: Exception) {
            JSONArray()
        }
        var newCommits = emptyList<String>()
        var replaceAll: List<String>? = null
        var newPartial: String? = null

        for (i in 0 until arr.length()) {
            val ev = arr.optJSONObject(i) ?: continue
            when (ev.optString("type")) {
                "commit" -> {
                    val text = joinWords(ev.optJSONArray("words"))
                    if (text.isNotEmpty()) {
                        newCommits = newCommits + text
                    }
                }
                "replace" -> {
                    val text = joinWords(ev.optJSONArray("words"))
                    if (text.isNotEmpty()) {
                        replaceAll = text.split('\n').map { it.trim() }.filter { it.isNotEmpty() }
                    }
                }
                "partial" -> {
                    val open = joinWords(ev.optJSONArray("open"))
                    val tail = joinWords(ev.optJSONArray("tail"))
                    newPartial = listOf(open, tail)
                        .filter { it.isNotEmpty() }
                        .joinToString(" ")
                        .trim()
                }
            }
        }

        _state.update { cur ->
            val shifted = cur.amplitudes.drop(1) + level
            val lines = when {
                replaceAll != null -> replaceAll!!
                newCommits.isNotEmpty() -> cur.committedLines + newCommits
                else -> cur.committedLines
            }
            cur.copy(
                amplitudes = shifted,
                committedLines = lines,
                partialText = newPartial ?: if (newCommits.isNotEmpty()) "" else cur.partialText
            )
        }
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
        private const val CHANNEL_ID = "live_caption"
        private const val NOTIFICATION_ID = 1001
        private const val SAMPLE_RATE = 16_000
        private const val CHUNK_SAMPLES = 5_120 // 320 ms @ 16 kHz

        const val ACTION_START = "eg.bemyears.action.START_LIVE"
        const val ACTION_STOP = "eg.bemyears.action.STOP_LIVE"
        const val EXTRA_CONTEXT_HINT = "context_hint"

        private val _state = MutableStateFlow(LiveCaptionState())
        val state: StateFlow<LiveCaptionState> = _state.asStateFlow()

        fun start(ctx: Context, contextHint: String) {
            val intent = Intent(ctx, LiveCaptionService::class.java).apply {
                action = ACTION_START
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
                Intent(ctx, LiveCaptionService::class.java).apply { action = ACTION_STOP }
            )
        }

        fun clear() {
            _state.update {
                it.copy(committedLines = emptyList(), partialText = "", error = null)
            }
        }
    }
}
