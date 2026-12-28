package eg.bemyears.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.AudioFile
import androidx.compose.material.icons.outlined.ContentCopy
import androidx.compose.material.icons.outlined.Share
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import eg.bemyears.data.HistoryItem
import eg.bemyears.ui.theme.IbmPlexArabic
import eg.bemyears.ui.theme.LocalBraun
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

data class VoiceNoteUiState(
    val statusText: String = "شارك فويس نوت من واتساب أو اختار ملف صوت",
    val fileName: String = "",
    val transcript: String = "",
    val isBusy: Boolean = false,
    val isIndeterminate: Boolean = false,
    val progressPercent: Int = 0,
    val error: String? = null
)

@Composable
fun VoiceNotesScreen(
    state: VoiceNoteUiState,
    history: List<HistoryItem>,
    fontSizeSp: Float,
    onPickAudio: () -> Unit,
    onCopy: (String) -> Unit,
    onShare: (String) -> Unit,
    onSelectHistory: (HistoryItem) -> Unit
) {
    val braun = LocalBraun.current
    val fmt = remember { SimpleDateFormat("d/M HH:mm", Locale.forLanguageTag("ar")) }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(braun.ground)
    ) {
        // Clean top row with contextual Copy/Share actions
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .height(56.dp)
                .padding(horizontal = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Text(
                text = if (state.fileName.isNotBlank()) state.fileName else "فويس نوتس",
                style = MaterialTheme.typography.titleMedium,
                color = braun.ink,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier
                    .weight(1f)
                    .padding(horizontal = 8.dp)
            )
            if (state.transcript.isNotBlank()) {
                Row {
                    IconButton(
                        onClick = { onCopy(state.transcript) },
                        modifier = Modifier.size(48.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.ContentCopy,
                            contentDescription = "نسخ النص",
                            tint = braun.ink
                        )
                    }
                    IconButton(
                        onClick = { onShare(state.transcript) },
                        modifier = Modifier.size(48.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.Share,
                            contentDescription = "مشاركة النص",
                            tint = braun.ink
                        )
                    }
                }
            }
        }

        if (state.isBusy) {
            if (state.isIndeterminate) {
                LinearProgressIndicator(
                    modifier = Modifier.fillMaxWidth(),
                    color = braun.signalOrange,
                    trackColor = braun.hairline
                )
            } else {
                LinearProgressIndicator(
                    progress = { state.progressPercent.coerceIn(0, 100) / 100f },
                    modifier = Modifier.fillMaxWidth(),
                    color = braun.signalOrange,
                    trackColor = braun.hairline
                )
            }
        } else {
            HorizontalDivider(thickness = 1.dp, color = braun.hairline)
        }

        LazyColumn(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth(),
            contentPadding = PaddingValues(horizontal = 24.dp, vertical = 20.dp)
        ) {
            // Active status + transcript area
            item(key = "active") {
                Text(
                    text = state.error ?: state.statusText,
                    style = MaterialTheme.typography.bodyMedium,
                    color = if (state.error != null) MaterialTheme.colorScheme.error else braun.mutedInk
                )
                if (state.transcript.isNotBlank()) {
                    Spacer(Modifier.height(14.dp))
                    Text(
                        text = state.transcript,
                        fontFamily = IbmPlexArabic,
                        fontSize = fontSizeSp.sp,
                        lineHeight = (fontSizeSp * 1.55f).sp,
                        color = braun.ink
                    )
                }
                Spacer(Modifier.height(24.dp))
                HorizontalDivider(thickness = 1.dp, color = braun.hairline)
                Spacer(Modifier.height(16.dp))
                Text(
                    text = "السجل",
                    style = MaterialTheme.typography.labelLarge,
                    color = braun.mutedInk
                )
                Spacer(Modifier.height(8.dp))
            }

            if (history.isEmpty()) {
                item(key = "empty-history") {
                    Text(
                        text = "لسه مفيش نصوص محفوظة.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = braun.mutedInk,
                        modifier = Modifier.padding(vertical = 12.dp)
                    )
                }
            } else {
                items(history, key = { "${it.time}-${it.name}" }) { item ->
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable { onSelectHistory(item) }
                            .padding(vertical = 14.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = item.name,
                                style = MaterialTheme.typography.labelLarge,
                                color = braun.ink,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f)
                            )
                            Spacer(Modifier.width(12.dp))
                            Text(
                                text = fmt.format(Date(item.time)),
                                style = MaterialTheme.typography.labelMedium,
                                color = braun.mutedInk
                            )
                        }
                        Spacer(Modifier.height(4.dp))
                        Text(
                            text = item.text,
                            style = MaterialTheme.typography.bodyMedium,
                            color = braun.mutedInk,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                    HorizontalDivider(thickness = 1.dp, color = braun.hairline)
                }
            }
        }

        // Single primary pill button in bottom thumb zone
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .padding(bottom = 22.dp, top = 8.dp),
            contentAlignment = Alignment.Center
        ) {
            Button(
                onClick = onPickAudio,
                shape = RoundedCornerShape(999.dp),
                colors = ButtonDefaults.buttonColors(
                    containerColor = braun.primaryBtnBg,
                    contentColor = braun.primaryBtnFg
                ),
                contentPadding = PaddingValues(horizontal = 28.dp, vertical = 14.dp),
                modifier = Modifier.height(54.dp)
            ) {
                Icon(
                    imageVector = Icons.Outlined.AudioFile,
                    contentDescription = null,
                    modifier = Modifier.size(20.dp)
                )
                Spacer(Modifier.width(10.dp))
                Text(
                    text = "اختار فويس نوت",
                    fontFamily = IbmPlexArabic,
                    fontWeight = FontWeight.SemiBold,
                    fontSize = 16.sp
                )
            }
        }
    }
}
