package eg.bemyears.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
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
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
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
    onDiarizationChange: (Boolean) -> Unit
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
            // Font size control + live Arabic preview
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
            Spacer(Modifier.height(8.dp))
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
            Spacer(Modifier.height(8.dp))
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

            // Context Hint / Custom Vocabulary (wired directly to tinyasr set_context)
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
            Spacer(Modifier.height(20.dp))

            // Overlay opacity slider
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "شفافية الشريط العائم",
                    style = MaterialTheme.typography.titleMedium,
                    color = braun.ink
                )
                Text(
                    text = "${(settings.overlayOpacity * 100f).roundToInt()}٪",
                    style = MaterialTheme.typography.labelLarge,
                    color = braun.mutedInk
                )
            }
            Spacer(Modifier.height(8.dp))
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
                androidx.compose.material3.Switch(
                    checked = settings.diarizationEnabled,
                    onCheckedChange = onDiarizationChange,
                    colors = androidx.compose.material3.SwitchDefaults.colors(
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
            Spacer(Modifier.height(16.dp))
            Text(
                text = "Be My Ears 0.6.0 • أوفلاين بالكامل • GPL-3.0",
                style = MaterialTheme.typography.labelMedium,
                color = braun.mutedInk
            )
        }
    }
}
