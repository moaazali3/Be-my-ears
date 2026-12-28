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
import android.os.Process
import androidx.core.app.NotificationCompat
import androidx.core.app.ServiceCompat
import eg.bemyears.MainActivity
import eg.bemyears.R
import eg.bemyears.audio.StreamAgc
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

data class CaptionTurn(
    val text: String,
    val speakerId: Int = 0
)

data class LiveCaptionState(
    val isListening: Boolean = false,
    val isPreparing: Boolean = false,
    val amplitudes: List<Float> = List(METER_BARS) { 0f },
    val committedTurns: List<CaptionTurn> = emptyList(),
    val partialText: String = "",
    val error: String? = null
) {
    val hasText: Boolean get() = committedTurns.isNotEmpty() || partialText.isNotBlank()

    fun fullText(): String = buildString {
        var lastSpk = -1
        val multiSpeaker = committedTurns.map { it.speakerId }.filter { it > 0 }.toSet().size > 1
        committedTurns.forEachIndexed { idx, turn ->
            if (idx > 0) append('\n')
            if (multiSpeaker && turn.speakerId > 0 && turn.speakerId != lastSpk) {
                append("المتحدث ").append(turn.speakerId).append(": ")
                lastSpk = turn.speakerId
            }
            append(turn.text)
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

internal class FloatRingBuffer(private val capacity: Int) {
    private val data = FloatArray(capacity)
    private var writePos = 0
    private var size = 0

    fun push(chunk: FloatArray) {
        for (sample in chunk) {
            data[writePos] = sample
            writePos = (writePos + 1) % capacity
            if (size < capacity) size++
        }
    }

    fun tail(n: Int): FloatArray {
        val count = n.coerceIn(0, size)
        val out = FloatArray(count)
        var readPos = (writePos - count + capacity) % capacity
        for (i in 0 until count) {
            out[i] = data[readPos]
            readPos = (readPos + 1) % capacity
        }
        return out
    }
}

class LiveCaptionService : Service() {

    private val running = AtomicBoolean(false)
    private var captureWorker: Thread? = null
    private var asrWorker: Thread? = null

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
                val diarize = intent?.getBooleanExtra(EXTRA_DIARIZE, true) ?: true
                startForegroundWithNotification()
                startCapture(hint, diarize)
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
            .setSmallIcon(R.drawable.ic_stat_bemyears)
            .setContentTitle("Be My Ears — مباشر")
            .setContentText("بيسمع ويكتب الكلام أوفلاين")
            .setOngoing(true)
            .setSilent(true)
            .setContentIntent(openIntent)
            .addAction(0, "إيقاف", stopIntent)
            .build()
    }

    @SuppressLint("MissingPermission")
    private fun startCapture(contextHint: String?, diarize: Boolean) {
        if (!running.compareAndSet(false, true)) return

        _state.update {
            it.copy(
                isListening = true,
                isPreparing = !AsrEngine.ready,
                error = null
            )
        }

        asrWorker = thread(name = "live-asr-worker") {
            var recorder: AudioRecord? = null
            var session: LiveSession? = null
            var diarizer: NativeDiarizer? = null
            val ring = FloatRingBuffer(SAMPLE_RATE * 12)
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

                _state.update { it.copy(isPreparing = false) }

                session = AsrEngine.createLiveSession(
                    lang = AsrEngine.DEFAULT_LANG,
                    beam = AsrEngine.DEFAULT_BEAM,
                    lowCpu = false,
                    contextHint = contextHint
                ) ?: throw IllegalStateException("تعذّر بدء جلسة الاستماع المباشر")

                if (diarize) {
                    diarizer = AsrEngine.createDiarizer(maxSpeakers = 4, threshold = 0.80f)
                }

                val minBuf = AudioRecord.getMinBufferSize(
                    SAMPLE_RATE,
                    AudioFormat.CHANNEL_IN_MONO,
                    AudioFormat.ENCODING_PCM_16BIT
                ).coerceAtLeast(CHUNK_SAMPLES * 2)
                // At least 2 s PCM buffer so capture never overruns
                val recBufBytes = maxOf(minBuf * 4, SAMPLE_RATE * 2 * 2)

                recorder = AudioRecord(
                    MediaRecorder.AudioSource.VOICE_RECOGNITION,
                    SAMPLE_RATE,
                    AudioFormat.CHANNEL_IN_MONO,
                    AudioFormat.ENCODING_PCM_16BIT,
                    recBufBytes
                )
                if (recorder.state != AudioRecord.STATE_INITIALIZED) {
                    throw IllegalStateException("تعذّر فتح المايكروفون")
                }

                val activeRecorder = recorder
                activeRecorder.startRecording()

                // Producer thread: ONLY drains AudioRecord + AGC; never blocks on TinyASR.
                captureWorker = thread(name = "live-audio-capture") {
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
                    val eventsJson = session.push(chunk)
                    applyEvents(eventsJson, level, ring, diarizer)
                }

                val finalJson = session.finish()
                applyEvents(finalJson, 0f, ring, diarizer)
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
                captureWorker?.let { t ->
                    try { t.join(1000) } catch (_: InterruptedException) {}
                }
                captureWorker = null
                try { recorder?.release() } catch (_: Throwable) {}
                try { session?.close() } catch (_: Throwable) {}
                try { diarizer?.close() } catch (_: Throwable) {}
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
        captureWorker?.let { t ->
            try { t.join(1000) } catch (_: InterruptedException) {}
        }
        captureWorker = null
        asrWorker?.let { t ->
            try { t.join(2500) } catch (_: InterruptedException) {}
        }
        asrWorker = null
    }

    private fun applyEvents(
        json: String,
        level: Float,
        ring: FloatRingBuffer,
        diarizer: NativeDiarizer?
    ) {
        val arr = try {
            JSONArray(json)
        } catch (_: Exception) {
            JSONArray()
        }
        var newCommits = emptyList<CaptionTurn>()
        var replaceAll: List<CaptionTurn>? = null
        var newPartial: String? = null

        for (i in 0 until arr.length()) {
            val ev = arr.optJSONObject(i) ?: continue
            when (ev.optString("type")) {
                "commit" -> {
                    val wordsArr = ev.optJSONArray("words")
                    val text = joinWords(wordsArr)
                    if (text.isNotEmpty()) {
                        val spk = if (diarizer != null) {
                            val durSamples = estimateCommitSamples(wordsArr)
                            diarizer.identify(ring.tail(durSamples))
                        } else {
                            0
                        }
                        newCommits = newCommits + CaptionTurn(text = text, speakerId = spk)
                    }
                }
                "replace" -> {
                    val text = joinWords(ev.optJSONArray("words"))
                    if (text.isNotEmpty()) {
                        val lines = text.split('\n').map { it.trim() }.filter { it.isNotEmpty() }
                        replaceAll = lines.map { CaptionTurn(text = it, speakerId = 0) }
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
            val turns = when {
                replaceAll != null -> replaceAll!!
                newCommits.isNotEmpty() -> cur.committedTurns + newCommits
                else -> cur.committedTurns
            }
            cur.copy(
                amplitudes = shifted,
                committedTurns = turns,
                partialText = newPartial ?: if (newCommits.isNotEmpty()) "" else cur.partialText
            )
        }
    }

    private fun estimateCommitSamples(words: JSONArray?): Int {
        if (words == null || words.length() == 0) return SAMPLE_RATE * 2
        val firstStart = words.optJSONObject(0)?.optDouble("start", 0.0) ?: 0.0
        val lastEnd = words.optJSONObject(words.length() - 1)?.optDouble("end", firstStart) ?: firstStart
        val durSec = (lastEnd - firstStart).coerceIn(0.8, 10.0)
        return (durSec * SAMPLE_RATE).toInt()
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
        const val EXTRA_DIARIZE = "diarize"

        private val _state = MutableStateFlow(LiveCaptionState())
        val state: StateFlow<LiveCaptionState> = _state.asStateFlow()

        fun start(ctx: Context, contextHint: String, diarize: Boolean = true) {
            val intent = Intent(ctx, LiveCaptionService::class.java).apply {
                action = ACTION_START
                putExtra(EXTRA_CONTEXT_HINT, contextHint)
                putExtra(EXTRA_DIARIZE, diarize)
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
                it.copy(committedTurns = emptyList(), partialText = "", error = null)
            }
        }
    }
}
