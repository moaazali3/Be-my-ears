package eg.bemyears.ui.components

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.unit.dp
import eg.bemyears.ui.theme.LocalBraun

/**
 * Braun-inspired segmented vertical acoustic bar meter.
 * Gives deaf and hard-of-hearing users immediate visual feedback when speech
 * is being captured before recognized words appear.
 */
@Composable
fun AcousticMeter(
    amplitudes: List<Float>,
    isListening: Boolean,
    modifier: Modifier = Modifier
) {
    val braun = LocalBraun.current

    Canvas(
        modifier = modifier
            .fillMaxWidth()
            .height(44.dp)
    ) {
        val count = amplitudes.size.coerceAtLeast(1)
        val totalW = size.width
        val totalH = size.height
        val slotW = totalW / count
        val barW = (slotW * 0.44f).coerceAtLeast(3.dp.toPx())
        val radius = CornerRadius(barW / 2f, barW / 2f)
        val minBarH = totalH * 0.16f

        for (i in 0 until count) {
            val raw = amplitudes[i].coerceIn(0f, 1f)
            val amp = if (isListening) raw else 0f
            val barH = minBarH + (totalH - minBarH) * amp
            val x = i * slotW + (slotW - barW) / 2f
            val y = (totalH - barH) / 2f
            val color = if (isListening && amp >= 0.22f) braun.signalOrange else braun.idleBar
            drawRoundRect(
                color = color,
                topLeft = Offset(x, y),
                size = Size(barW, barH),
                cornerRadius = radius
            )
        }
    }
}
