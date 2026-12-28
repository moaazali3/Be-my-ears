package eg.bemyears.service

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Color
import android.graphics.PixelFormat
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.text.SpannableStringBuilder
import android.text.Spanned
import android.text.style.ForegroundColorSpan
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.WindowManager
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import androidx.core.content.res.ResourcesCompat
import eg.bemyears.R
import kotlin.math.abs
import kotlin.math.roundToInt

/**
 * Draggable Braun Acoustic Instrument floating caption card rendered above
 * TikTok, YouTube, and other apps via [WindowManager] (`TYPE_APPLICATION_OVERLAY`).
 *
 * Uses the dark Braun palette for crisp contrast over colorful video feeds.
 */
class OverlayViewHolder(
    private val context: Context,
    private val modeLabel: String,
    private var fontSizeSp: Float,
    private var heightDp: Int,
    private var opacity: Float,
    private val onClose: () -> Unit
) {
    private val wm = context.getSystemService(Context.WINDOW_SERVICE) as WindowManager
    private var rootView: LinearLayout? = null
    private var params: WindowManager.LayoutParams? = null
    private var captionScroll: ScrollView? = null
    private var captionView: TextView? = null
    private var meterBars: List<View> = emptyList()
    private var collapseBtn: TextView? = null
    private var collapsed = false

    private val regularTypeface: Typeface? =
        ResourcesCompat.getFont(context, R.font.ibm_plex_sans_arabic_regular)
    private val mediumTypeface: Typeface? =
        ResourcesCompat.getFont(context, R.font.ibm_plex_sans_arabic_medium)

    private val signalOrange = Color.parseColor("#E65100")
    private val idleBarColor = Color.parseColor("#3E3E38")
    private val inkPrimary = Color.parseColor("#F5F4F0")
    private val inkPartial = Color.parseColor("#B5B3AA")
    private val hairline = Color.parseColor("#3A3A35")

    private fun dp(n: Int): Int = (n * context.resources.displayMetrics.density).roundToInt()

    @SuppressLint("ClickableViewAccessibility")
    fun attach() {
        if (rootView != null) return

        val screenW = context.resources.displayMetrics.widthPixels
        val cardW = (screenW * 0.92f).roundToInt()
        val alpha = (opacity.coerceIn(0.60f, 1.0f) * 255f).roundToInt()
        val bgColor = Color.argb(alpha, 0x1A, 0x1A, 0x18)

        val card = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            layoutDirection = View.LAYOUT_DIRECTION_RTL
            background = GradientDrawable().apply {
                setColor(bgColor)
                cornerRadius = dp(16).toFloat()
                setStroke(dp(1), hairline)
            }
            elevation = dp(12).toFloat()
            setPadding(dp(14), dp(8), dp(14), dp(10))
        }

        // Header strip: live dot + mode + compact meter | collapse + close
        val header = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            )
        }

        val liveDot = View(context).apply {
            background = GradientDrawable().apply {
                shape = GradientDrawable.OVAL
                setColor(signalOrange)
            }
            layoutParams = LinearLayout.LayoutParams(dp(8), dp(8)).apply {
                marginEnd = dp(8)
            }
        }
        header.addView(liveDot)

        val modeText = TextView(context).apply {
            text = modeLabel
            textSize = 12f
            setTextColor(inkPartial)
            typeface = mediumTypeface ?: Typeface.DEFAULT_BOLD
        }
        header.addView(modeText)

        // Compact 10-bar horizontal acoustic meter
        val meterRow = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            layoutParams = LinearLayout.LayoutParams(0, dp(16), 1f).apply {
                marginStart = dp(10)
                marginEnd = dp(8)
            }
        }
        val bars = ArrayList<View>(METER_COUNT)
        repeat(METER_COUNT) {
            val bar = View(context).apply {
                background = GradientDrawable().apply {
                    setColor(idleBarColor)
                    cornerRadius = dp(2).toFloat()
                }
                layoutParams = LinearLayout.LayoutParams(dp(3), dp(6)).apply {
                    marginEnd = dp(3)
                }
            }
            bars.add(bar)
            meterRow.addView(bar)
        }
        meterBars = bars
        header.addView(meterRow)

        val collapse = TextView(context).apply {
            text = "−"
            textSize = 18f
            setTextColor(inkPartial)
            gravity = Gravity.CENTER
            minWidth = dp(40)
            minHeight = dp(36)
            contentDescription = "تصغير الشريط"
            setOnClickListener { toggleCollapsed() }
        }
        collapseBtn = collapse
        header.addView(collapse)

        val close = TextView(context).apply {
            text = "×"
            textSize = 20f
            setTextColor(inkPrimary)
            gravity = Gravity.CENTER
            minWidth = dp(40)
            minHeight = dp(36)
            contentDescription = "إغلاق الشريط العائم"
            setOnClickListener { onClose() }
        }
        header.addView(close)

        card.addView(header)

        // Caption body inside a bounded ScrollView so the newest words always stay visible
        val overlaySp = fontSizeSp.coerceIn(14f, 28f)
        val caption = TextView(context).apply {
            text = "مستني الصوت…"
            textSize = overlaySp
            setTextColor(inkPartial)
            typeface = regularTypeface ?: Typeface.DEFAULT
            setLineSpacing(0f, 1.4f)
            gravity = Gravity.START
            setPadding(0, dp(4), 0, dp(2))
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            )
        }
        val scroll = ScrollView(context).apply {
            isVerticalScrollBarEnabled = false
            overScrollMode = View.OVER_SCROLL_NEVER
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                dp(heightDp.coerceIn(80, 200))
            ).apply {
                topMargin = dp(4)
            }
            addView(caption)
        }
        captionScroll = scroll
        captionView = caption
        card.addView(scroll)

        val lp = WindowManager.LayoutParams(
            cardW,
            WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
            PixelFormat.TRANSLUCENT
        ).apply {
            gravity = Gravity.TOP or Gravity.CENTER_HORIZONTAL
            x = 0
            y = dp(120)
        }

        // Smooth drag-to-move on the overlay card while keeping button clicks intact.
        var downRawX = 0f
        var downRawY = 0f
        var startX = 0
        var startY = 0
        var dragging = false

        card.setOnTouchListener { _, ev ->
            when (ev.actionMasked) {
                MotionEvent.ACTION_DOWN -> {
                    downRawX = ev.rawX
                    downRawY = ev.rawY
                    startX = lp.x
                    startY = lp.y
                    dragging = false
                    true
                }
                MotionEvent.ACTION_MOVE -> {
                    val dx = ev.rawX - downRawX
                    val dy = ev.rawY - downRawY
                    if (!dragging && (abs(dx) > 10 || abs(dy) > 10)) {
                        dragging = true
                    }
                    if (dragging) {
                        lp.x = startX + dx.roundToInt()
                        lp.y = (startY + dy.roundToInt()).coerceAtLeast(dp(24))
                        try {
                            wm.updateViewLayout(card, lp)
                        } catch (_: Throwable) {
                        }
                    }
                    true
                }
                else -> false
            }
        }

        rootView = card
        params = lp
        wm.addView(card, lp)
    }

    private fun toggleCollapsed() {
        collapsed = !collapsed
        captionScroll?.visibility = if (collapsed) View.GONE else View.VISIBLE
        collapseBtn?.text = if (collapsed) "+" else "−"
    }

    /**
     * Keeps only the newest tail window (~160 chars, cut cleanly on word boundaries)
     * prioritizing [partialText] so old captions roll off automatically.
     */
    private fun trimTailWords(text: String, maxChars: Int): String {
        val cleaned = text.trim()
        if (cleaned.length <= maxChars || maxChars <= 0) return cleaned
        val start = cleaned.length - maxChars
        val nextSpace = cleaned.indexOf(' ', start)
        return if (nextSpace in start until cleaned.length - 1) {
            cleaned.substring(nextSpace + 1).trim()
        } else {
            cleaned.substring(start).trim()
        }
    }

    fun updateAppearance(newFontSizeSp: Float, newHeightDp: Int, newOpacity: Float) {
        fontSizeSp = newFontSizeSp.coerceIn(14f, 28f)
        heightDp = newHeightDp.coerceIn(80, 200)
        opacity = newOpacity.coerceIn(0.60f, 1.0f)

        val alpha = (opacity * 255f).roundToInt()
        (rootView?.background as? GradientDrawable)?.setColor(Color.argb(alpha, 0x1A, 0x1A, 0x18))
        captionView?.textSize = fontSizeSp
        captionScroll?.let { sv ->
            val lp = sv.layoutParams
            val h = dp(heightDp)
            if (lp.height != h) {
                lp.height = h
                sv.layoutParams = lp
            }
        }
    }

    private fun currentMaxChars(): Int =
        ((heightDp / fontSizeSp.coerceAtLeast(14f)) * 26f).roundToInt().coerceIn(90, 280)

    fun updateCaption(committedLines: List<String>, partialText: String, level: Float) {
        // Update compact acoustic bars
        val litCount = (level.coerceIn(0f, 1f) * METER_COUNT).roundToInt()
        meterBars.forEachIndexed { idx, view ->
            val active = idx < litCount
            (view.background as? GradientDrawable)?.setColor(
                if (active) signalOrange else idleBarColor
            )
            val h = if (active) dp(6 + ((idx % 3) + 1) * 3) else dp(5)
            val lp = view.layoutParams
            if (lp.height != h) {
                lp.height = h
                view.layoutParams = lp
            }
        }

        val tv = captionView ?: return
        val maxChars = currentMaxChars()
        val trimmedPartial = trimTailWords(partialText, maxChars)
        val joinedCommitted = committedLines.joinToString("\n").trim()

        if (joinedCommitted.isEmpty() && trimmedPartial.isEmpty()) {
            tv.text = "مستني الصوت…"
            tv.setTextColor(inkPartial)
            return
        }

        // Budget remaining characters for committed text so newest partial always fits
        val committedBudget = (maxChars - trimmedPartial.length - 1).coerceAtLeast(0)
        val visibleCommitted = if (trimmedPartial.isEmpty()) {
            trimTailWords(joinedCommitted, maxChars)
        } else if (committedBudget >= 12) {
            trimTailWords(joinedCommitted, committedBudget)
        } else {
            ""
        }

        val ssb = SpannableStringBuilder()
        if (visibleCommitted.isNotEmpty()) {
            val start = ssb.length
            ssb.append(visibleCommitted)
            ssb.setSpan(
                ForegroundColorSpan(inkPrimary),
                start,
                ssb.length,
                Spanned.SPAN_EXCLUSIVE_EXCLUSIVE
            )
        }
        if (trimmedPartial.isNotEmpty()) {
            if (ssb.isNotEmpty()) ssb.append('\n')
            val start = ssb.length
            ssb.append(trimmedPartial)
            ssb.setSpan(
                ForegroundColorSpan(inkPartial),
                start,
                ssb.length,
                Spanned.SPAN_EXCLUSIVE_EXCLUSIVE
            )
        }
        tv.text = ssb
        captionScroll?.post { captionScroll?.fullScroll(View.FOCUS_DOWN) }
    }

    fun detach() {
        val view = rootView ?: return
        rootView = null
        params = null
        captionScroll = null
        captionView = null
        meterBars = emptyList()
        collapseBtn = null
        try {
            wm.removeView(view)
        } catch (_: Throwable) {
        }
    }

    companion object {
        private const val METER_COUNT = 10
    }
}
