package eg.bemyears.ui.screens

import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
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
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.BookmarkBorder
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.outlined.Mic
import androidx.compose.material.icons.outlined.PictureInPictureAlt
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import eg.bemyears.service.LiveCaptionState
import eg.bemyears.ui.components.AcousticMeter
import eg.bemyears.ui.theme.IbmPlexArabic
import eg.bemyears.ui.theme.LocalBraun

@Composable
fun LiveCaptionScreen(
    state: LiveCaptionState,
    engineReady: Boolean,
    isOverlayRunning: Boolean,
    fontSizeSp: Float,
    onToggleListening: () -> Unit,
    onClear: () -> Unit,
    onSave: () -> Unit,
    onOverlayClick: () -> Unit
) {
    val braun = LocalBraun.current
    val listState = rememberLazyListState()

    val itemCount = state.committedTurns.size + if (state.partialText.isNotBlank()) 1 else 0
    LaunchedEffect(itemCount, state.partialText) {
        if (itemCount > 0) {
            listState.animateScrollToItem(itemCount - 1)
        }
    }

    val pulse = rememberInfiniteTransition(label = "live-dot")
    val dotAlpha by pulse.animateFloat(
        initialValue = 1f,
        targetValue = 0.35f,
        animationSpec = infiniteRepeatable(tween(900), RepeatMode.Reverse),
        label = "live-dot-alpha"
    )

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(braun.ground)
    ) {
        // Minimal top status row (no marketing banner)
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .height(56.dp)
                .padding(horizontal = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.padding(start = 8.dp)
            ) {
                Box(
                    modifier = Modifier
                        .size(8.dp)
                        .alpha(if (state.isListening) dotAlpha else 1f)
                        .clip(CircleShape)
                        .background(if (state.isListening) braun.signalOrange else braun.mutedInk)
                )
                Spacer(Modifier.width(8.dp))
                val statusLabel = when {
                    state.isPreparing -> "بنجهّز المحرك…"
                    state.isListening -> "مباشر • أوفلاين"
                    engineReady -> "جاهز • أوفلاين"
                    else -> "بنجهّز الموديل…"
                }
                Text(
                    text = statusLabel,
                    style = MaterialTheme.typography.bodyMedium,
                    color = braun.mutedInk
                )
            }

            Row(verticalAlignment = Alignment.CenterVertically) {
                if (state.hasText) {
                    IconButton(
                        onClick = onSave,
                        modifier = Modifier.size(48.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.BookmarkBorder,
                            contentDescription = "حفظ في السجل",
                            tint = braun.ink
                        )
                    }
                    IconButton(
                        onClick = onClear,
                        modifier = Modifier.size(48.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.DeleteOutline,
                            contentDescription = "مسح النص",
                            tint = braun.mutedInk
                        )
                    }
                }
                Surface(
                    onClick = onOverlayClick,
                    shape = RoundedCornerShape(999.dp),
                    color = if (isOverlayRunning) braun.surface else braun.ground,
                    border = BorderStroke(
                        width = 1.dp,
                        color = if (isOverlayRunning) braun.signalOrange else braun.hairline
                    ),
                    modifier = Modifier.height(40.dp)
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 14.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        if (isOverlayRunning) {
                            Box(
                                modifier = Modifier
                                    .size(8.dp)
                                    .clip(CircleShape)
                                    .background(braun.signalOrange)
                            )
                        } else {
                            Icon(
                                imageVector = Icons.Outlined.PictureInPictureAlt,
                                contentDescription = null,
                                tint = braun.ink,
                                modifier = Modifier.size(18.dp)
                            )
                        }
                        Spacer(Modifier.width(6.dp))
                        Text(
                            text = if (isOverlayRunning) "الشريط شغّال" else "شريط عائم",
                            fontFamily = IbmPlexArabic,
                            fontWeight = FontWeight.Medium,
                            fontSize = 13.sp,
                            color = braun.ink
                        )
                    }
                }
            }
        }

        HorizontalDivider(thickness = 1.dp, color = braun.hairline)

        // Braun segmented acoustic level meter
        AcousticMeter(
            amplitudes = state.amplitudes,
            isListening = state.isListening,
            modifier = Modifier.padding(horizontal = 20.dp, vertical = 14.dp)
        )

        HorizontalDivider(thickness = 1.dp, color = braun.hairline)

        // Main reading canvas (content-first, generous breathing room)
        Box(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
        ) {
            if (!state.hasText) {
                Column(
                    modifier = Modifier
                        .align(Alignment.Center)
                        .padding(horizontal = 32.dp),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    val emptyMsg = when {
                        state.error != null -> state.error
                        state.isPreparing -> "بنجهّز محرك الصوت لأول مرة…"
                        state.isListening -> "سامعك… اتكلم وهتلاقي الكلام هنا فورًا."
                        else -> "اضغط ابدأ الاستماع عشان الكلام اللي حواليك يتكتب هنا مباشر."
                    }
                    Text(
                        text = emptyMsg,
                        fontFamily = IbmPlexArabic,
                        fontSize = 18.sp,
                        lineHeight = 30.sp,
                        color = if (state.error != null) MaterialTheme.colorScheme.error else braun.mutedInk,
                        textAlign = TextAlign.Center
                    )
                }
            } else {
                LazyColumn(
                    state = listState,
                    modifier = Modifier.fillMaxSize(),
                    contentPadding = PaddingValues(horizontal = 24.dp, vertical = 24.dp)
                ) {
                    val hasMultipleSpeakers =
                        state.committedTurns.map { it.speakerId }.filter { it > 0 }.toSet().size > 1
                    itemsIndexed(state.committedTurns) { idx, turn ->
                        val prevSpk = if (idx > 0) state.committedTurns[idx - 1].speakerId else -1
                        if (hasMultipleSpeakers && turn.speakerId > 0 && turn.speakerId != prevSpk) {
                            val dotColor = when (turn.speakerId) {
                                1 -> braun.ink
                                2 -> braun.signalOrange
                                3 -> androidx.compose.ui.graphics.Color(0xFF3E6259)
                                else -> androidx.compose.ui.graphics.Color(0xFF8C6D3F)
                            }
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                modifier = Modifier.padding(bottom = 6.dp)
                            ) {
                                Box(
                                    modifier = Modifier
                                        .size(6.dp)
                                        .clip(CircleShape)
                                        .background(dotColor)
                                )
                                Spacer(Modifier.width(6.dp))
                                Text(
                                    text = "المتحدث ${turn.speakerId}",
                                    style = MaterialTheme.typography.labelMedium,
                                    color = braun.mutedInk
                                )
                            }
                        }
                        Text(
                            text = turn.text,
                            fontFamily = IbmPlexArabic,
                            fontWeight = FontWeight.Normal,
                            fontSize = fontSizeSp.sp,
                            lineHeight = (fontSizeSp * 1.55f).sp,
                            color = braun.ink,
                            modifier = Modifier.fillMaxWidth()
                        )
                        if (idx < state.committedTurns.lastIndex || state.partialText.isNotBlank()) {
                            HorizontalDivider(
                                thickness = 1.dp,
                                color = braun.hairline,
                                modifier = Modifier.padding(vertical = 18.dp)
                            )
                        }
                    }

                    if (state.partialText.isNotBlank()) {
                        item(key = "partial") {
                            Text(
                                text = state.partialText,
                                fontFamily = IbmPlexArabic,
                                fontWeight = FontWeight.Normal,
                                fontSize = fontSizeSp.sp,
                                lineHeight = (fontSizeSp * 1.55f).sp,
                                color = braun.mutedInk,
                                modifier = Modifier.fillMaxWidth()
                            )
                        }
                    }
                }
            }
        }

        // Single primary pill control in the bottom thumb zone
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .padding(bottom = 22.dp, top = 8.dp),
            contentAlignment = Alignment.Center
        ) {
            Button(
                onClick = onToggleListening,
                shape = RoundedCornerShape(999.dp),
                colors = ButtonDefaults.buttonColors(
                    containerColor = braun.primaryBtnBg,
                    contentColor = braun.primaryBtnFg
                ),
                contentPadding = PaddingValues(horizontal = 28.dp, vertical = 14.dp),
                modifier = Modifier.height(54.dp)
            ) {
                if (state.isListening) {
                    Box(
                        modifier = Modifier
                            .size(12.dp)
                            .clip(RoundedCornerShape(3.dp))
                            .background(braun.signalOrange)
                    )
                    Spacer(Modifier.width(12.dp))
                    Text(
                        text = "إيقاف",
                        fontFamily = IbmPlexArabic,
                        fontWeight = FontWeight.SemiBold,
                        fontSize = 16.sp
                    )
                } else {
                    Icon(
                        imageVector = Icons.Outlined.Mic,
                        contentDescription = null,
                        modifier = Modifier.size(20.dp)
                    )
                    Spacer(Modifier.width(10.dp))
                    Text(
                        text = "ابدأ الاستماع",
                        fontFamily = IbmPlexArabic,
                        fontWeight = FontWeight.SemiBold,
                        fontSize = 16.sp
                    )
                }
            }
        }
    }
}
