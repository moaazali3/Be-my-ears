package eg.bemyears

import android.app.Activity
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Intent
import android.graphics.Typeface
import android.media.MediaCodec
import android.media.MediaExtractor
import android.media.MediaFormat
import android.net.Uri
import android.os.Bundle
import android.util.Base64
import android.view.Gravity
import android.view.View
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
import java.io.ByteArrayOutputStream
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.concurrent.thread

/**
 * Be My Ears — اقرا الفويس نوت بالمصري.
 * Share a WhatsApp voice note here; it is decoded on-device (MediaCodec ->
 * 16 kHz mono PCM) and transcribed offline by TinyASR (ar-EG) running as
 * WebAssembly in a hidden WebView. TODO(v2): native JNI via cargo-ndk.
 */
class MainActivity : Activity() {
    private lateinit var status: TextView
    private lateinit var result: TextView
    private lateinit var progress: ProgressBar
    private lateinit var web: WebView
    @Volatile private var engineReady = false
    @Volatile private var pendingUri: Uri? = null
    // Strong reference: WebView holds JS-interface objects weakly; an
    // inline Bridge() can be GC'd during model load -> 'Error invoking
    // onReady: Java object is gone'.
    private val bridge = Bridge()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val pad = (20 * resources.displayMetrics.density).toInt()
        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            layoutDirection = View.LAYOUT_DIRECTION_RTL
            setPadding(pad, pad, pad, pad)
        }
        root.addView(TextView(this).apply {
            text = "Be My Ears\nاقرا الفويس نوت بالمصري"
            textSize = 28f; typeface = Typeface.DEFAULT_BOLD; gravity = Gravity.CENTER
        })
        status = TextView(this).apply {
            text = "بنجهّز الموديل… شارك فويس نوت من واتساب أو اختار ملف صوت."
            textSize = 18f; gravity = Gravity.CENTER; setPadding(0, pad, 0, pad)
        }
        root.addView(status)
        progress = ProgressBar(this, null, android.R.attr.progressBarStyleHorizontal).apply {
            max = 100; visibility = View.GONE
        }
        root.addView(progress)
        result = TextView(this).apply {
            textSize = 24f; setLineSpacing(0f, 1.5f)
            setTextIsSelectable(true); gravity = Gravity.START
        }
        root.addView(ScrollView(this).apply {
            addView(result)
            layoutParams = LinearLayout.LayoutParams(-1, 0, 1f)
        })
        val row = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        row.addView(Button(this).apply {
            text = "اختار ملف صوت"; textSize = 18f
            layoutParams = LinearLayout.LayoutParams(0, -2, 1f)
            setOnClickListener {
                startActivityForResult(Intent(Intent.ACTION_OPEN_DOCUMENT).apply {
                    type = "audio/*"; addCategory(Intent.CATEGORY_OPENABLE)
                }, 1)
            }
        })
        row.addView(Button(this).apply {
            text = "انسخ النص"; textSize = 18f
            layoutParams = LinearLayout.LayoutParams(0, -2, 1f)
            setOnClickListener {
                val t = result.text.toString()
                if (t.isNotEmpty()) {
                    (getSystemService(CLIPBOARD_SERVICE) as ClipboardManager)
                        .setPrimaryClip(ClipData.newPlainText("transcript", t))
                    Toast.makeText(this@MainActivity, "اتنسخ ✓", Toast.LENGTH_SHORT).show()
                }
            }
        })
        row.addView(Button(this).apply {
            text = "شارك النص"; textSize = 18f
            layoutParams = LinearLayout.LayoutParams(0, -2, 1f)
            setOnClickListener {
                val t = result.text.toString()
                if (t.isNotEmpty()) startActivity(Intent.createChooser(
                    Intent(Intent.ACTION_SEND).apply {
                        type = "text/plain"; putExtra(Intent.EXTRA_TEXT, t)
                    }, "شارك النص"))
            }
        })
        root.addView(row)
        web = WebView(this).apply { visibility = View.INVISIBLE }
        web.layoutParams = LinearLayout.LayoutParams(1, 1)
        root.addView(web)
        setContentView(root)
        setupEngine()
        handleIntent(intent)
    }

    override fun onNewIntent(intent: Intent) { super.onNewIntent(intent); handleIntent(intent) }

    private fun handleIntent(intent: Intent?) {
        val uri: Uri? = when (intent?.action) {
            Intent.ACTION_SEND -> intent.getParcelableExtra(Intent.EXTRA_STREAM, Uri::class.java)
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

    private fun setupEngine() {
        web.settings.javaScriptEnabled = true
        web.addJavascriptInterface(bridge, "Android")
        web.webViewClient = object : WebViewClient() {
            override fun shouldInterceptRequest(
                view: WebView, request: WebResourceRequest
            ): WebResourceResponse? {
                val name = request.url.lastPathSegment ?: return null
                if (request.url.host != "appassets") return null
                val mime = when {
                    name.endsWith(".wasm") -> "application/wasm"
                    name.endsWith(".html") -> "text/html"
                    else -> "application/octet-stream"
                }
                return try {
                    val stream = assets.open(name)
                    // Binary assets must pass null encoding (utf-8 corrupts
                    // wasm/model bytes in some WebViews); html keeps utf-8.
                    val enc = if (name.endsWith(".html")) "utf-8" else null
                    WebResourceResponse(mime, enc, 200, "OK",
                        mapOf("Access-Control-Allow-Origin" to "*",
                              "Cache-Control" to "no-store"), stream)
                } catch (e: Exception) { null }
            }
        }
        web.loadUrl("https://appassets/asr.html")
    }

    inner class Bridge {
        @JavascriptInterface fun onReady() {
            engineReady = true
            runOnUiThread { status.text = "جاهز. شارك فويس نوت من واتساب أو اختار ملف صوت." }
            pendingUri?.let { pendingUri = null; startTranscription(it) }
        }
        @JavascriptInterface fun onProgress(p: Int) =
            runOnUiThread { progress.progress = p }
        @JavascriptInterface fun onResult(text: String) = runOnUiThread {
            progress.visibility = View.GONE
            status.text = if (text.isEmpty()) "ما سمعناش كلام واضح في الملف ده." else "ده النص:"
            result.text = text
        }
        @JavascriptInterface fun onError(msg: String) = runOnUiThread {
            progress.visibility = View.GONE
            status.textSize = 14f
            status.gravity = Gravity.START
            status.layoutDirection = View.LAYOUT_DIRECTION_LTR
            status.text = "حصلت مشكلة:\n$msg"
        }
    }

    private fun startTranscription(uri: Uri) {
        if (!engineReady) {
            pendingUri = uri
            status.text = "بنجهّز الموديل… ثواني."
            return
        }
        status.text = "بنقرا الصوت وبنفرّغه بالمصري…"
        result.text = ""
        progress.visibility = View.VISIBLE; progress.progress = 0
        thread {
            try {
                val pcm = decodeTo16kMono(uri)
                val b64 = Base64.encodeToString(pcm, Base64.NO_WRAP)
                runOnUiThread { web.evaluateJavascript("transcribe('$b64')", null) }
            } catch (e: Exception) {
                runOnUiThread {
                    progress.visibility = View.GONE
                    status.text = "مش قادرين نقرا الملف ده: ${e.message}"
                }
            }
        }
    }

    /** Decode ogg/opus/m4a/mp3/wav via MediaCodec -> float32 LE 16 kHz mono PCM. */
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
        var inputDone = false; var outputDone = false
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
                val shorts = buf.order(ByteOrder.LITTLE_ENDIAN).asShortBuffer()
                var i = 0
                while (i < shorts.remaining()) {
                    var sum = 0f
                    for (c in 0 until channels) {
                        if (i + c < shorts.remaining()) sum += shorts.get(i + c) / 32768f
                    }
                    samples.add(sum / channels)
                    i += channels
                }
                codec.releaseOutputBuffer(outIdx, false)
                if (info.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM != 0) outputDone = true
            }
        }
        codec.stop(); codec.release(); extractor.release()
        // Linear resample to 16 kHz.
        val ratio = srcRate / 16000.0
        val outLen = (samples.size / ratio).toInt()
        val out = ByteBuffer.allocate(outLen * 4).order(ByteOrder.LITTLE_ENDIAN)
        for (i in 0 until outLen) {
            val pos = i * ratio
            val j = pos.toInt().coerceAtMost(samples.size - 1)
            val frac = (pos - j).toFloat()
            val a = samples[j]
            val b = if (j + 1 < samples.size) samples[j + 1] else a
            out.putFloat(a + (b - a) * frac)
        }
        return out.array()
    }
}
