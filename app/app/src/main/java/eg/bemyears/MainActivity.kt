package eg.bemyears

import android.app.Activity
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.content.res.Configuration
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.media.AudioFormat
import android.media.MediaCodec
import android.media.MediaExtractor
import android.media.MediaFormat
import android.net.Uri
import android.os.Bundle
import android.provider.OpenableColumns
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.webkit.JavascriptInterface
import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
import android.webkit.WebView
import android.webkit.WebViewClient
import android.widget.Button
import android.widget.LinearLayout
import android.widget.ProgressBar
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast
import org.json.JSONArray
import org.json.JSONObject
import java.io.ByteArrayInputStream
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.concurrent.thread
import kotlin.math.abs
import kotlin.math.min
import kotlin.math.sqrt

/**
 * Be My Ears — اقرا الفويس نوت بالمصري. v0.2
 * Engine (WebView + TinyASR WASM + loaded model) lives in a process-wide
 * singleton, so closing/reopening the screen or rotating does NOT reload
 * the model. Only a process death re-inits, and WebView's HTTP/code cache
 * makes that faster. State machine drives the UI so a shared voice note
 * immediately shows receiving/decoding/transcribing, never "share one".
 */
object Engine {
    var web: WebView? = null
    @Volatile var ready = false
    @Volatile var initMs = -1
    @Volatile var pcm: ByteArray? = null
    var listener: Listener? = null
    interface Listener {
        fun onStage(s: String); fun onReady(ms: Int); fun onProgress(p: Int)
        fun onPartial(t: String); fun onResult(t: String); fun onError(m: String)
    }
    // Strong reference: WebView holds JS-interface objects weakly.
    val bridge = object {
        @JavascriptInterface fun onStage(s: String) { listener?.onStage(s) }
        @JavascriptInterface fun onReady(ms: Int) { ready = true; initMs = ms; listener?.onReady(ms) }
        @JavascriptInterface fun onProgress(p: Int) { listener?.onProgress(p) }
        @JavascriptInterface fun onPartial(t: String) { listener?.onPartial(t) }
        @JavascriptInterface fun onResult(t: String) { listener?.onResult(t) }
        @JavascriptInterface fun onError(m: String) { listener?.onError(m) }
    }
    fun ensure(ctx: Context) {
        if (web != null) return
        val app = ctx.applicationContext
        web = WebView(app).apply {
            settings.javaScriptEnabled = true
            settings.cacheMode = android.webkit.WebSettings.LOAD_DEFAULT
            settings.domStorageEnabled = true
            addJavascriptInterface(bridge, "Android")
            webViewClient = object : WebViewClient() {
                override fun shouldInterceptRequest(view: WebView, req: WebResourceRequest): WebResourceResponse? {
                    if (req.url.host != "appassets") return null
                    val name = req.url.lastPathSegment ?: return null
                    if (name == "pcm.bin") {
                        val data = pcm ?: return null
                        return WebResourceResponse("application/octet-stream", null, 200, "OK",
                            mapOf("Access-Control-Allow-Origin" to "*", "Cache-Control" to "no-store"),
                            ByteArrayInputStream(data))
                    }
                    val mime = when {
                        name.endsWith(".wasm") -> "application/wasm"
                        name.endsWith(".html") -> "text/html"
                        else -> "application/octet-stream"
                    }
                    return try {
                        val enc = if (name.endsWith(".html")) "utf-8" else null
                        // Cacheable: repeat process starts reuse WebView cache
                        // (incl. compiled-WASM code cache) instead of re-reading.
                        WebResourceResponse(mime, enc, 200, "OK",
                            mapOf("Access-Control-Allow-Origin" to "*",
                                  "Cache-Control" to "public, max-age=31536000, immutable"),
                            app.assets.open(name))
                    } catch (e: Exception) { null }
                }
            }
            loadUrl("https://appassets/asr.html")
        }
    }
}

class MainActivity : Activity(), Engine.Listener {
    private enum class State { IDLE, PREPARING, RECEIVING, DECODING, TRANSCRIBING, DONE, ERROR }
    private var state = State.IDLE
    private lateinit var status: TextView
    private lateinit var result: TextView
    private lateinit var progress: ProgressBar
    private lateinit var historyBox: LinearLayout
    private lateinit var copyBtn: Button
    private lateinit var shareBtn: Button
    private var pendingUri: Uri? = null
    private var pendingName: String = ""
    private var currentName: String = ""
    private val dark get() = (resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK) ==
        Configuration.UI_MODE_NIGHT_YES
    private val bg get() = if (dark) Color.parseColor("#0E1517") else Color.parseColor("#F4F7F7")
    private val card get() = if (dark) Color.parseColor("#1A2629") else Color.WHITE
    private val ink get() = if (dark) Color.parseColor("#EDF4F4") else Color.parseColor("#12262A")
    private val muted get() = if (dark) Color.parseColor("#9FB3B5") else Color.parseColor("#5A6E71")
    private val teal = Color.parseColor("#0B6E6E")
    private val amber = Color.parseColor("#E8A020")

    private fun dp(n: Int) = (n * resources.displayMetrics.density).toInt()
    private fun rounded(c: Int, r: Int = 20) = GradientDrawable().apply {
        setColor(c); cornerRadius = dp(r).toFloat()
    }
    private fun label(t: String, size: Float, bold: Boolean = false, color: Int = ink) = TextView(this).apply {
        text = t; textSize = size; setTextColor(color)
        if (bold) typeface = Typeface.DEFAULT_BOLD
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        Engine.listener = this
        Engine.ensure(this)
        buildUi()
        renderHistory()
        when {
            intent?.action == Intent.ACTION_SEND || intent?.action == Intent.ACTION_VIEW ->
                handleIntent(intent)
            Engine.ready -> setState(State.IDLE)
            else -> setState(State.PREPARING)
        }
    }
    override fun onNewIntent(intent: Intent) { super.onNewIntent(intent); setIntent(intent); handleIntent(intent) }
    override fun onDestroy() { if (Engine.listener === this) Engine.listener = null; super.onDestroy() }

    private fun buildUi() {
        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            layoutDirection = View.LAYOUT_DIRECTION_RTL
            setBackgroundColor(bg)
            setPadding(dp(18), dp(18), dp(18), dp(14))
        }
        // Header card
        val header = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL; gravity = Gravity.CENTER
            background = rounded(teal, 24); setPadding(dp(16), dp(18), dp(16), dp(18))
        }
        header.addView(label("👂  Be My Ears", 30f, true, Color.WHITE).apply { gravity = Gravity.CENTER })
        header.addView(label("اقرا الفويس نوت بالمصري — من غير إنترنت", 17f, false,
            Color.parseColor("#D7ECEC")).apply { gravity = Gravity.CENTER; setPadding(0, dp(4), 0, 0) })
        root.addView(header)

        status = label("", 19f, true).apply {
            gravity = Gravity.CENTER; setPadding(dp(8), dp(16), dp(8), dp(4))
        }
        root.addView(status)
        progress = ProgressBar(this, null, android.R.attr.progressBarStyleHorizontal).apply {
            max = 100; visibility = View.GONE
            progressDrawable?.setTint(amber)
        }
        root.addView(progress)

        // Transcript card
        val cardBox = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL; background = rounded(card, 24)
            setPadding(dp(18), dp(16), dp(18), dp(16))
            layoutParams = LinearLayout.LayoutParams(-1, 0, 1f).apply { topMargin = dp(10) }
        }
        result = label("", 25f).apply {
            setLineSpacing(0f, 1.55f); setTextIsSelectable(true); gravity = Gravity.START
        }
        cardBox.addView(ScrollView(this).apply {
            addView(result); layoutParams = LinearLayout.LayoutParams(-1, -1)
        })
        root.addView(cardBox)

        fun actionBtn(t: String, primary: Boolean, fn: () -> Unit) = Button(this).apply {
            text = t; textSize = 18f; isAllCaps = false
            setTextColor(if (primary) Color.WHITE else ink)
            background = rounded(if (primary) teal else card, 16)
            layoutParams = LinearLayout.LayoutParams(0, dp(56), 1f).apply {
                marginStart = dp(4); marginEnd = dp(4); topMargin = dp(12)
            }
            setOnClickListener { fn() }
        }
        val row = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        row.addView(actionBtn("🎧 اختار فويس نوت", true) {
            startActivityForResult(Intent(Intent.ACTION_OPEN_DOCUMENT).apply {
                type = "audio/*"; addCategory(Intent.CATEGORY_OPENABLE)
            }, 1)
        })
        copyBtn = actionBtn("نسخ", false) {
            val t = result.text.toString()
            if (t.isNotEmpty()) {
                (getSystemService(CLIPBOARD_SERVICE) as ClipboardManager)
                    .setPrimaryClip(ClipData.newPlainText("transcript", t))
                Toast.makeText(this, "اتنسخ ✓", Toast.LENGTH_SHORT).show()
            }
        }
        shareBtn = actionBtn("مشاركة", false) {
            val t = result.text.toString()
            if (t.isNotEmpty()) startActivity(Intent.createChooser(
                Intent(Intent.ACTION_SEND).apply {
                    type = "text/plain"; putExtra(Intent.EXTRA_TEXT, t)
                }, "شارك النص"))
        }
        row.addView(copyBtn); row.addView(shareBtn)
        root.addView(row)

        root.addView(label("آخر النصوص", 17f, true, muted).apply { setPadding(dp(4), dp(16), 0, dp(6)) })
        historyBox = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        root.addView(ScrollView(this).apply {
            addView(historyBox)
            layoutParams = LinearLayout.LayoutParams(-1, dp(150))
        })
        // Retained engine WebView: 1x1, never recreated with the activity.
        Engine.web?.let { w ->
            (w.parent as? ViewGroup)?.removeView(w)
            w.visibility = View.INVISIBLE
            w.layoutParams = LinearLayout.LayoutParams(1, 1)
            root.addView(w)
        }
        setContentView(root)
    }

    private fun setState(s: State, extra: String = "") {
        state = s
        runOnUiThread {
            val busy = s in listOf(State.PREPARING, State.RECEIVING, State.DECODING, State.TRANSCRIBING)
            progress.visibility = if (busy) View.VISIBLE else View.GONE
            if (s == State.PREPARING || s == State.RECEIVING) {
                progress.isIndeterminate = true
            } else if (busy) progress.isIndeterminate = false
            status.text = when (s) {
                State.IDLE -> "جاهز ✓  شارك فويس نوت من واتساب، أو اختار ملف صوت"
                State.PREPARING -> "بنجهّز الموديل… $extra"
                State.RECEIVING -> "وصلنا الفويس نوت ✓  بنجهّز الموديل عشان نفرّغها…"
                State.DECODING -> "بنقرا الصوت: $extra"
                State.TRANSCRIBING -> "بنفرّغ الكلام بالمصري… $extra"
                State.DONE -> "خلصنا ✓ ده النص:"
                State.ERROR -> extra
            }
        }
    }

    private fun handleIntent(intent: Intent?) {
        val uri: Uri? = when (intent?.action) {
            Intent.ACTION_SEND -> @Suppress("DEPRECATION") intent.getParcelableExtra(Intent.EXTRA_STREAM) as? Uri
            Intent.ACTION_VIEW -> intent.data
            else -> null
        }
        if (uri != null) startTranscription(uri)
    }
    @Deprecated("simple picker")
    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        super.onActivityResult(requestCode, resultCode, data)
        if (requestCode == 1 && resultCode == RESULT_OK) data?.data?.let { startTranscription(it) }
    }

    private fun displayName(uri: Uri): String {
        try {
            contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use {
                if (it.moveToFirst()) return it.getString(0) ?: "فويس نوت"
            }
        } catch (e: Exception) { }
        return uri.lastPathSegment ?: "فويس نوت"
    }

    private fun startTranscription(uri: Uri) {
        currentName = displayName(uri)
        result.text = ""
        if (!Engine.ready) {
            pendingUri = uri; pendingName = currentName
            setState(State.RECEIVING)
            return
        }
        decodeAndRun(uri)
    }
    private fun decodeAndRun(uri: Uri) {
        setState(State.DECODING, currentName)
        thread {
            try {
                Engine.pcm = decodeTo16kMono(uri)
                runOnUiThread {
                    setState(State.TRANSCRIBING)
                    progress.progress = 0
                    Engine.web?.evaluateJavascript("transcribe()", null)
                }
            } catch (e: Exception) {
                setState(State.ERROR, "مش قادرين نقرا الملف ده: ${e.message}")
            }
        }
    }

    // Engine.Listener (called from JS bridge thread)
    override fun onStage(s: String) {
        if (state == State.PREPARING)
            setState(State.PREPARING, if (s == "model") "(تحميل الموديل)" else "(تجهيز المحرك)")
    }
    override fun onReady(ms: Int) {
        val p = pendingUri
        if (p != null) { pendingUri = null; currentName = pendingName; decodeAndRun(p) }
        else if (state == State.PREPARING || state == State.RECEIVING) setState(State.IDLE)
    }
    override fun onProgress(p: Int) = runOnUiThread {
        if (state == State.TRANSCRIBING) {
            progress.progress = p
            status.text = "بنفرّغ الكلام بالمصري… $p٪"
        }
    }
    override fun onPartial(t: String) = runOnUiThread { if (t.isNotEmpty()) result.text = t }
    override fun onResult(t: String) = runOnUiThread {
        if (t.isEmpty()) setState(State.ERROR, "ما سمعناش كلام واضح في الملف ده.")
        else {
            result.text = t; setState(State.DONE); saveHistory(currentName, t); renderHistory()
        }
    }
    override fun onError(m: String) = runOnUiThread {
        status.textSize = 14f; setState(State.ERROR, "حصلت مشكلة:\n$m")
    }

    private fun saveHistory(name: String, text: String) {
        val prefs = getSharedPreferences("history", MODE_PRIVATE)
        val arr = try { JSONArray(prefs.getString("items", "[]")) } catch (e: Exception) { JSONArray() }
        val out = JSONArray()
        out.put(JSONObject().put("name", name).put("text", text)
            .put("time", System.currentTimeMillis()))
        for (i in 0 until min(arr.length(), 19)) out.put(arr.getJSONObject(i))
        prefs.edit().putString("items", out.toString()).apply()
    }
    private fun renderHistory() {
        historyBox.removeAllViews()
        val prefs = getSharedPreferences("history", MODE_PRIVATE)
        val arr = try { JSONArray(prefs.getString("items", "[]")) } catch (e: Exception) { JSONArray() }
        if (arr.length() == 0) {
            historyBox.addView(label("لسه مفيش نصوص محفوظة.", 15f, false, muted))
            return
        }
        val fmt = SimpleDateFormat("d/M HH:mm", Locale("ar"))
        for (i in 0 until arr.length()) {
            val o = arr.getJSONObject(i)
            val item = LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL; background = rounded(card, 14)
                setPadding(dp(14), dp(10), dp(14), dp(10))
                layoutParams = LinearLayout.LayoutParams(-1, -2).apply { bottomMargin = dp(8) }
                setOnClickListener {
                    result.text = o.optString("text"); currentName = o.optString("name")
                    setState(State.DONE)
                }
            }
            item.addView(label("${o.optString("name")}  ·  ${fmt.format(Date(o.optLong("time")))}",
                14f, true, teal))
            item.addView(label(o.optString("text").take(120), 16f, false, muted).apply {
                maxLines = 2; ellipsize = android.text.TextUtils.TruncateAt.END
            })
            historyBox.addView(item)
        }
    }

    /** Decode ogg/opus/m4a/mp3/wav -> float32 LE 16 kHz mono, loudness-normalised. */
    private fun decodeTo16kMono(uri: Uri): ByteArray {
        val extractor = MediaExtractor()
        contentResolver.openFileDescriptor(uri, "r")!!.use { extractor.setDataSource(it.fileDescriptor) }
        var track = -1; var format: MediaFormat? = null
        for (i in 0 until extractor.trackCount) {
            val f = extractor.getTrackFormat(i)
            if (f.getString(MediaFormat.KEY_MIME)?.startsWith("audio/") == true) {
                track = i; format = f; break
            }
        }
        require(track >= 0 && format != null) { "no audio track" }
        extractor.selectTrack(track)
        val mime = format.getString(MediaFormat.KEY_MIME)!!
        val srcRate = format.getInteger(MediaFormat.KEY_SAMPLE_RATE)
        val channels = format.getInteger(MediaFormat.KEY_CHANNEL_COUNT)
        val codec = MediaCodec.createDecoderByType(mime)
        codec.configure(format, null, null, 0); codec.start()
        val samples = ArrayList<Float>(1 shl 20)
        val info = MediaCodec.BufferInfo()
        var inputDone = false; var outputDone = false; var pcmFloat = false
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
                buf.position(info.offset); buf.limit(info.offset + info.size)
                buf.order(ByteOrder.LITTLE_ENDIAN)
                if (pcmFloat) {
                    val fb = buf.asFloatBuffer(); var i = 0
                    while (i < fb.remaining()) {
                        var sum = 0f
                        for (c in 0 until channels) if (i + c < fb.remaining()) sum += fb.get(i + c)
                        samples.add(sum / channels); i += channels
                    }
                } else {
                    val sb = buf.asShortBuffer(); var i = 0
                    while (i < sb.remaining()) {
                        var sum = 0f
                        for (c in 0 until channels) if (i + c < sb.remaining()) sum += sb.get(i + c) / 32768f
                        samples.add(sum / channels); i += channels
                    }
                }
                codec.releaseOutputBuffer(outIdx, false)
                if (info.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM != 0) outputDone = true
            } else if (outIdx == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED) {
                val of = codec.outputFormat
                if (of.containsKey(MediaFormat.KEY_PCM_ENCODING))
                    pcmFloat = of.getInteger(MediaFormat.KEY_PCM_ENCODING) == AudioFormat.ENCODING_PCM_FLOAT
            }
        }
        codec.stop(); codec.release(); extractor.release()
        require(samples.isNotEmpty()) { "empty audio" }

        // Gentle loudness normalisation: quiet voice notes lose words.
        var peak = 0f; var sq = 0.0
        for (s in samples) { peak = maxOf(peak, abs(s)); sq += s * s }
        val rms = sqrt(sq / samples.size).toFloat()
        val gain = if (peak > 0.001f) min(0.89f / peak, 0.12f / maxOf(rms, 0.001f)) else 1f
            .coerceIn(0.5f, 4f)

        // Resample to 16 kHz with a windowed-sinc (anti-aliased), not plain
        // linear interpolation, which aliases 48 kHz phone audio.
        val ratio = srcRate / 16000.0
        val outLen = (samples.size / ratio).toInt()
        val pad = 4800 // 0.3 s silence each side: VAD edges
        val out = ByteBuffer.allocate((outLen + pad * 2) * 4).order(ByteOrder.LITTLE_ENDIAN)
        repeat(pad) { out.putFloat(0f) }
        val half = 16
        val cutoff = min(1.0, 1.0 / ratio) * 0.92
        for (i in 0 until outLen) {
            val pos = i * ratio
            val center = pos.toInt()
            var acc = 0.0; var wsum = 0.0
            for (j in center - half..center + half) {
                if (j < 0 || j >= samples.size) continue
                val d = (pos - j) * cutoff
                val sinc = if (abs(d) < 1e-9) 1.0 else Math.sin(Math.PI * d) / (Math.PI * d)
                val win = 0.5 + 0.5 * Math.cos(Math.PI * (pos - j) / half)
                val w = sinc * win
                acc += samples[j] * w; wsum += w
            }
            val v = if (wsum != 0.0) (acc / wsum * gain).toFloat() else 0f
            out.putFloat(v.coerceIn(-1f, 1f))
        }
        repeat(pad) { out.putFloat(0f) }
        return out.array()
    }
}
