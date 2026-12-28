package eg.bemyears.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import eg.bemyears.data.AppSettings
import eg.bemyears.ui.theme.IbmPlexArabic
import eg.bemyears.ui.theme.LocalBraun
import kotlin.math.roundToInt

@Composable
fun SettingsScreen(
    settings: AppSettings,
    onFontSizeChange: (Float) -> Unit,
    onThemeModeChange: (String) -> Unit,
    onContextHintChange: (String) -> Unit,
    onOverlayOpacityChange: (Float) -> Unit,
    onOverlayFontSizeChange: (Float) -> Unit,
    onOverlayHeightChange: (Int) -> Unit,
    onDiarizationChange: (Boolean) -> Unit,
    onShowOnboarding: () -> Unit
) {
    val braun = LocalBraun.current

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(braun.ground)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .height(56.dp)
                .padding(horizontal = 20.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = "الإعدادات",
                style = MaterialTheme.typography.titleMedium,
                color = braun.ink
            )
        }
        HorizontalDivider(thickness = 1.dp, color = braun.hairline)

        Column(
            modifier = Modifier
                .weight(1f)
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 24.dp, vertical = 20.dp)
        ) {
            // Main reading font size + live preview
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "حجم خط القراءة",
                    style = MaterialTheme.typography.titleMedium,
                    color = braun.ink
                )
                Text(
                    text = "${settings.fontSizeSp.roundToInt()} sp",
                    style = MaterialTheme.typography.labelLarge,
                    color = braun.mutedInk
                )
            }
            Spacer(Modifier.height(6.dp))
            Slider(
                value = settings.fontSizeSp,
                onValueChange = onFontSizeChange,
                valueRange = 18f..36f,
                colors = SliderDefaults.colors(
                    thumbColor = braun.signalOrange,
                    activeTrackColor = braun.ink,
                    inactiveTrackColor = braun.hairline
                )
            )
            Spacer(Modifier.height(6.dp))
            Text(
                text = "الموعد اتغيّر لبكرة الساعة خمسة في العيادة.",
                fontFamily = IbmPlexArabic,
                fontSize = settings.fontSizeSp.sp,
                lineHeight = (settings.fontSizeSp * 1.55f).sp,
                color = braun.ink,
                modifier = Modifier
                    .fillMaxWidth()
                    .background(braun.surface, RoundedCornerShape(12.dp))
                    .padding(16.dp)
            )

            Spacer(Modifier.height(24.dp))
            HorizontalDivider(thickness = 1.dp, color = braun.hairline)
            Spacer(Modifier.height(20.dp))

            // Overlay customization with live interactive preview
            Text(
                text = "تخصيص الشريط العائم",
                style = MaterialTheme.typography.titleMedium,
                color = braun.ink
            )
            Spacer(Modifier.height(4.dp))
            Text(
                text = "جرّب حجم الشريط والخط والشفافية وشوف الشكل لايف قبل ما تفتح TikTok أو YouTube.",
                style = MaterialTheme.typography.bodyMedium,
                color = braun.mutedInk
            )
            Spacer(Modifier.height(14.dp))

            OverlayLivePreview(
                fontSizeSp = settings.overlayFontSizeSp,
                heightDp = settings.overlayHeightDp,
                opacity = settings.overlayOpacity
            )

            Spacer(Modifier.height(16.dp))

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "حجم خط الشريط العائم",
                    style = MaterialTheme.typography.bodyLarge,
                    color = braun.ink
                )
                Text(
                    text = "${settings.overlayFontSizeSp.roundToInt()} sp",
                    style = MaterialTheme.typography.labelLarge,
                    color = braun.mutedInk
                )
            }
            Slider(
                value = settings.overlayFontSizeSp,
                onValueChange = onOverlayFontSizeChange,
                valueRange = 14f..28f,
                colors = SliderDefaults.colors(
                    thumbColor = braun.signalOrange,
                    activeTrackColor = braun.ink,
                    inactiveTrackColor = braun.hairline
                )
            )

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "ارتفاع الشريط العائم",
                    style = MaterialTheme.typography.bodyLarge,
                    color = braun.ink
                )
                Text(
                    text = "${settings.overlayHeightDp} dp",
                    style = MaterialTheme.typography.labelLarge,
                    color = braun.mutedInk
                )
            }
            Slider(
                value = settings.overlayHeightDp.toFloat(),
                onValueChange = { onOverlayHeightChange(it.roundToInt()) },
                valueRange = 80f..200f,
                colors = SliderDefaults.colors(
                    thumbColor = braun.signalOrange,
                    activeTrackColor = braun.ink,
                    inactiveTrackColor = braun.hairline
                )
            )

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "شفافية الشريط العائم",
                    style = MaterialTheme.typography.bodyLarge,
                    color = braun.ink
                )
                Text(
                    text = "${(settings.overlayOpacity * 100f).roundToInt()}٪",
                    style = MaterialTheme.typography.labelLarge,
                    color = braun.mutedInk
                )
            }
            Slider(
                value = settings.overlayOpacity,
                onValueChange = onOverlayOpacityChange,
                valueRange = 0.60f..1.0f,
                colors = SliderDefaults.colors(
                    thumbColor = braun.signalOrange,
                    activeTrackColor = braun.ink,
                    inactiveTrackColor = braun.hairline
                )
            )

            Spacer(Modifier.height(20.dp))
            HorizontalDivider(thickness = 1.dp, color = braun.hairline)
            Spacer(Modifier.height(20.dp))

            // Theme selector
            Text(
                text = "المظهر",
                style = MaterialTheme.typography.titleMedium,
                color = braun.ink
            )
            Spacer(Modifier.height(10.dp))
            Row(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                val options = listOf(
                    AppSettings.THEME_SYSTEM to "تلقائي",
                    AppSettings.THEME_LIGHT to "فاتح",
                    AppSettings.THEME_DARK to "داكن"
                )
                options.forEach { (mode, label) ->
                    FilterChip(
                        selected = settings.themeMode == mode,
                        onClick = { onThemeModeChange(mode) },
                        label = { Text(label, fontFamily = IbmPlexArabic) },
                        colors = FilterChipDefaults.filterChipColors(
                            selectedContainerColor = braun.primaryBtnBg,
                            selectedLabelColor = braun.primaryBtnFg,
                            labelColor = braun.ink
                        ),
                        border = FilterChipDefaults.filterChipBorder(
                            enabled = true,
                            selected = settings.themeMode == mode,
                            borderColor = braun.hairline,
                            selectedBorderColor = braun.primaryBtnBg
                        )
                    )
                }
            }

            Spacer(Modifier.height(24.dp))
            HorizontalDivider(thickness = 1.dp, color = braun.hairline)
            Spacer(Modifier.height(20.dp))

            // Speaker Diarization switch
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Column(modifier = Modifier.weight(1f).padding(end = 12.dp)) {
                    Text(
                        text = "تقسيم المتحدثين (1 / 2)",
                        style = MaterialTheme.typography.titleMedium,
                        color = braun.ink
                    )
                    Text(
                        text = "يفرّق بين الأصوات في الاستماع المباشر والفويس نوتس أوفلاين",
                        style = MaterialTheme.typography.bodyMedium,
                        color = braun.mutedInk
                    )
                }
                Switch(
                    checked = settings.diarizationEnabled,
                    onCheckedChange = onDiarizationChange,
                    colors = SwitchDefaults.colors(
                        checkedThumbColor = braun.primaryBtnFg,
                        checkedTrackColor = braun.signalOrange,
                        uncheckedThumbColor = braun.mutedInk,
                        uncheckedTrackColor = braun.surface,
                        uncheckedBorderColor = braun.hairline
                    )
                )
            }

            Spacer(Modifier.height(24.dp))
            HorizontalDivider(thickness = 1.dp, color = braun.hairline)
            Spacer(Modifier.height(20.dp))

            // Context Hint / Custom Vocabulary
            Text(
                text = "قاموس الكلمات الخاصة",
                style = MaterialTheme.typography.titleMedium,
                color = braun.ink
            )
            Spacer(Modifier.height(4.dp))
            Text(
                text = "اكتب أسماء أو مصطلحات صعبة عشان المحرك يلقطها أدق (في الفويس نوتس والاستماع المباشر).",
                style = MaterialTheme.typography.bodyMedium,
                color = braun.mutedInk
            )
            Spacer(Modifier.height(12.dp))
            OutlinedTextField(
                value = settings.contextHint,
                onValueChange = onContextHintChange,
                placeholder = {
                    Text(
                        "مثال: فانتازي، فري هيت، فالديمارسون، بيسا",
                        fontFamily = IbmPlexArabic,
                        color = braun.mutedInk
                    )
                },
                minLines = 3,
                maxLines = 5,
                shape = RoundedCornerShape(12.dp),
                colors = OutlinedTextFieldDefaults.colors(
                    focusedBorderColor = braun.ink,
                    unfocusedBorderColor = braun.hairline,
                    focusedTextColor = braun.ink,
                    unfocusedTextColor = braun.ink,
                    cursorColor = braun.signalOrange,
                    focusedContainerColor = braun.surface,
                    unfocusedContainerColor = braun.surface
                ),
                modifier = Modifier.fillMaxWidth()
            )

            Spacer(Modifier.height(24.dp))
            HorizontalDivider(thickness = 1.dp, color = braun.hairline)
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable(onClick = onShowOnboarding)
                    .padding(vertical = 16.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "الجولة التعريفية",
                        style = MaterialTheme.typography.titleMedium,
                        color = braun.ink
                    )
                    Text(
                        text = "راجع طريقة استخدام الاستماع المباشر والشريط العائم وفويس نوتس واتساب",
                        style = MaterialTheme.typography.bodyMedium,
                        color = braun.mutedInk
                    )
                }
            }
            HorizontalDivider(thickness = 1.dp, color = braun.hairline)
            Spacer(Modifier.height(16.dp))
            Text(
                text = "Be My Ears 0.6.2 • أوفلاين بالكامل • GPL-3.0",
                style = MaterialTheme.typography.labelMedium,
                color = braun.mutedInk
            )
        }
    }
}

@Composable
private fun OverlayLivePreview(
    fontSizeSp: Float,
    heightDp: Int,
    opacity: Float
) {
    val cardBg = Color(0xFF1A1A18).copy(alpha = opacity.coerceIn(0.60f, 1.0f))
    val inkPrimary = Color(0xFFF5F4F0)
    val inkPartial = Color(0xFFB5B3AA)
    val hairline = Color(0xFF3A3A35)
    val signalOrange = Color(0xFFE65100)
    val idleBar = Color(0xFF3E3E38)

    // Subtle simulated video backdrop so opacity slider shows a clear real-world preview
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(16.dp))
            .background(
                Brush.linearGradient(
                    colors = listOf(Color(0xFF4A6B78), Color(0xFF8C6B53), Color(0xFF2D434A))
                )
            )
            .padding(14.dp)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(16.dp))
                .background(cardBg)
                .border(1.dp, hairline, RoundedCornerShape(16.dp))
                .padding(horizontal = 14.dp, vertical = 10.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Box(
                    modifier = Modifier
                        .size(8.dp)
                        .clip(CircleShape)
                        .background(signalOrange)
                )
                Spacer(Modifier.width(8.dp))
                Text(
                    text = "معاينة الشريط العائم",
                    fontFamily = IbmPlexArabic,
                    fontWeight = FontWeight.Medium,
                    fontSize = 12.sp,
                    color = inkPartial
                )
                Spacer(Modifier.width(10.dp))
                Row(
                    modifier = Modifier.weight(1f),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(3.dp)
                ) {
                    val heights = listOf(6, 10, 14, 9, 13, 6, 5, 5, 5, 5)
                    heights.forEachIndexed { idx, h ->
                        Box(
                            modifier = Modifier
                                .width(3.dp)
                                .height(h.dp)
                                .clip(RoundedCornerShape(2.dp))
                                .background(if (idx < 5) signalOrange else idleBar)
                        )
                    }
                }
                Text("−", color = inkPartial, fontSize = 16.sp, modifier = Modifier.padding(horizontal = 8.dp))
                Text("×", color = inkPrimary, fontSize = 16.sp, modifier = Modifier.padding(start = 4.dp))
            }

            Spacer(Modifier.height(6.dp))

            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(heightDp.coerceIn(80, 200).dp),
                contentAlignment = Alignment.TopStart
            ) {
                val sample = buildAnnotatedString {
                    withStyle(SpanStyle(color = inkPrimary)) {
                        append("ده شكل الترجمة فوق الفيديو، تقدر تتحكم في الحجم والارتفاع والشفافية.\n")
                    }
                    withStyle(SpanStyle(color = inkPartial)) {
                        append("الكلام الجديد بيظهر هنا فورًا…")
                    }
                }
                Text(
                    text = sample,
                    fontFamily = IbmPlexArabic,
                    fontSize = fontSizeSp.coerceIn(14f, 28f).sp,
                    lineHeight = (fontSizeSp.coerceIn(14f, 28f) * 1.4f).sp,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
    }
}
