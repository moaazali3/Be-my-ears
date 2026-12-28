package eg.bemyears.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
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
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowForward
import androidx.compose.material.icons.outlined.GraphicEq
import androidx.compose.material.icons.outlined.Share
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import eg.bemyears.ui.theme.IbmPlexArabic
import eg.bemyears.ui.theme.LocalBraun
import kotlinx.coroutines.launch

@Composable
fun OnboardingScreen(
    onFinish: () -> Unit
) {
    val braun = LocalBraun.current
    val pagerState = rememberPagerState(pageCount = { 4 })
    val scope = rememberCoroutineScope()
    val isLastPage = pagerState.currentPage == 3

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(braun.ground)
            .safeDrawingPadding()
    ) {
        // Minimal top row: step counter + Skip
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .height(56.dp)
                .padding(horizontal = 16.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Text(
                text = "${pagerState.currentPage + 1} / 4",
                style = MaterialTheme.typography.labelLarge,
                color = braun.mutedInk
            )
            TextButton(
                onClick = onFinish,
                modifier = Modifier.height(48.dp)
            ) {
                Text(
                    text = if (isLastPage) "إنهاء" else "تخطي",
                    fontFamily = IbmPlexArabic,
                    fontWeight = FontWeight.Medium,
                    fontSize = 15.sp,
                    color = braun.mutedInk
                )
            }
        }

        HorizontalDivider(thickness = 1.dp, color = braun.hairline)

        HorizontalPager(
            state = pagerState,
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
        ) { page ->
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(horizontal = 28.dp),
                verticalArrangement = Arrangement.Center,
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                when (page) {
                    0 -> WelcomeVisual()
                    1 -> LiveCaptionVisual()
                    2 -> OverlayVisual()
                    else -> VoiceNotesVisual()
                }

                Spacer(Modifier.height(36.dp))

                val (title, body) = when (page) {
                    0 -> "أهلاً بيك في Be My Ears" to
                        "بيحوّل كل حاجة حواليك لنص بالعربي المصري لايف — كلام الناس، فيديوهات السوشيال ميديا، وفويس نوتس واتساب. أوفلاين 100% من غير إنترنت ولا حساب."
                    1 -> "استماع مباشر وتقسيم أصوات" to
                        "افتح تاب «مباشر» واضغط ابدأ الاستماع. مؤشر الصوت بيتحرك فورًا مع الكلام، ولو أكتر من شخص بيتكلم بيفرّق بينهم (المتحدث 1 / 2)."
                    2 -> "شريط عائم فوق كل التطبيقات" to
                        "اضغط «شريط عائم» واختار صوت التطبيقات عشان تشوف ترجمة فيديوهات TikTok و YouTube و Facebook لحظة بلحظة فوق الشاشة — وتقدر تعدّل حجمه وشفافيته من الإعدادات."
                    else -> "فويس نوتس واتساب وقاموسك" to
                        "في واتساب اضغط مطولًا على الفويس نوت ← مشاركة ← Be My Ears. ومن الإعدادات ضيف أسماء أو مصطلحات صعبة في «قاموس الكلمات الخاصة» عشان يلقطها أدق."
                }

                Text(
                    text = title,
                    fontFamily = IbmPlexArabic,
                    fontWeight = FontWeight.SemiBold,
                    fontSize = 24.sp,
                    lineHeight = 36.sp,
                    color = braun.ink,
                    textAlign = TextAlign.Center
                )
                Spacer(Modifier.height(12.dp))
                Text(
                    text = body,
                    fontFamily = IbmPlexArabic,
                    fontWeight = FontWeight.Normal,
                    fontSize = 16.sp,
                    lineHeight = 28.sp,
                    color = braun.mutedInk,
                    textAlign = TextAlign.Center
                )
            }
        }

        // Bottom dots + single primary pill button
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 24.dp, vertical = 22.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Row(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                repeat(4) { idx ->
                    val active = pagerState.currentPage == idx
                    Box(
                        modifier = Modifier
                            .height(6.dp)
                            .width(if (active) 24.dp else 6.dp)
                            .clip(CircleShape)
                            .background(if (active) braun.signalOrange else braun.hairline)
                    )
                }
            }

            Spacer(Modifier.height(20.dp))

            Button(
                onClick = {
                    if (isLastPage) {
                        onFinish()
                    } else {
                        scope.launch { pagerState.animateScrollToPage(pagerState.currentPage + 1) }
                    }
                },
                shape = RoundedCornerShape(999.dp),
                colors = ButtonDefaults.buttonColors(
                    containerColor = braun.primaryBtnBg,
                    contentColor = braun.primaryBtnFg
                ),
                contentPadding = PaddingValues(horizontal = 32.dp, vertical = 14.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .height(54.dp)
            ) {
                Text(
                    text = if (isLastPage) "ابدأ الآن" else "التالي",
                    fontFamily = IbmPlexArabic,
                    fontWeight = FontWeight.SemiBold,
                    fontSize = 16.sp
                )
            }
        }
    }
}

@Composable
private fun WelcomeVisual() {
    val braun = LocalBraun.current
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        // Braun geometric mark rendered natively on Canvas
        Box(
            modifier = Modifier
                .size(104.dp)
                .clip(RoundedCornerShape(26.dp))
                .background(Color(0xFF1A1A18)),
            contentAlignment = Alignment.Center
        ) {
            Canvas(modifier = Modifier.size(72.dp)) {
                val w = size.width
                val h = size.height
                val stroke = Stroke(width = w * 0.045f, cap = StrokeCap.Round)
                val white = Color(0xFFF5F4F0)
                // 3 concentric acoustic arcs (top-left)
                val cx = w * 0.48f
                val cy = h * 0.48f
                listOf(0.32f, 0.22f, 0.12f).forEach { rFrac ->
                    val r = w * rFrac
                    drawArc(
                        color = white,
                        startAngle = 180f,
                        sweepAngle = 90f,
                        useCenter = false,
                        topLeft = Offset(cx - r, cy - r),
                        size = Size(r * 2, r * 2),
                        style = stroke
                    )
                }
                // 4 horizontal reading bars (bottom-right)
                listOf(0.74f to 0.54f, 0.80f to 0.64f, 0.77f to 0.74f, 0.66f to 0.84f)
                    .forEach { (endX, yFrac) ->
                        drawLine(
                            color = white,
                            start = Offset(w * 0.48f, h * yFrac),
                            end = Offset(w * endX, h * yFrac),
                            strokeWidth = w * 0.045f,
                            cap = StrokeCap.Round
                        )
                    }
                // Signal-orange live dot
                drawCircle(
                    color = Color(0xFFE65100),
                    radius = w * 0.075f,
                    center = Offset(w * 0.69f, h * 0.30f)
                )
            }
        }

        Spacer(Modifier.height(18.dp))

        Surface(
            shape = RoundedCornerShape(999.dp),
            color = braun.surface,
            border = BorderStroke(1.dp, braun.hairline)
        ) {
            Row(
                modifier = Modifier.padding(horizontal = 14.dp, vertical = 7.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Box(
                    modifier = Modifier
                        .size(7.dp)
                        .clip(CircleShape)
                        .background(braun.signalOrange)
                )
                Spacer(Modifier.width(8.dp))
                Text(
                    text = "أوفلاين 100% • بدون إنترنت",
                    fontFamily = IbmPlexArabic,
                    fontWeight = FontWeight.Medium,
                    fontSize = 13.sp,
                    color = braun.ink
                )
            }
        }
    }
}

@Composable
private fun LiveCaptionVisual() {
    val braun = LocalBraun.current
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(20.dp))
            .background(braun.surface)
            .border(1.dp, braun.hairline, RoundedCornerShape(20.dp))
            .padding(18.dp)
    ) {
        // Mini 20-bar acoustic meter
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .height(34.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            val heights = listOf(8, 14, 24, 18, 30, 22, 10, 8, 20, 28, 16, 8, 8, 14, 26, 20, 12, 8, 8, 8)
            heights.forEachIndexed { idx, h ->
                val active = idx in listOf(2, 3, 4, 5, 8, 9, 10, 14, 15)
                Box(
                    modifier = Modifier
                        .width(4.dp)
                        .height(h.dp)
                        .clip(RoundedCornerShape(2.dp))
                        .background(if (active) braun.signalOrange else braun.idleBar)
                )
            }
        }
        Spacer(Modifier.height(14.dp))
        HorizontalDivider(thickness = 1.dp, color = braun.hairline)
        Spacer(Modifier.height(14.dp))

        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(
                modifier = Modifier
                    .size(6.dp)
                    .clip(CircleShape)
                    .background(braun.ink)
            )
            Spacer(Modifier.width(6.dp))
            Text("المتحدث 1", style = MaterialTheme.typography.labelMedium, color = braun.mutedInk)
        }
        Spacer(Modifier.height(4.dp))
        Text(
            text = "إزيك يا معاذ، الموعد بكرة الساعة خمسة؟",
            fontFamily = IbmPlexArabic,
            fontSize = 16.sp,
            color = braun.ink
        )
        Spacer(Modifier.height(12.dp))
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(
                modifier = Modifier
                    .size(6.dp)
                    .clip(CircleShape)
                    .background(braun.signalOrange)
            )
            Spacer(Modifier.width(6.dp))
            Text("المتحدث 2", style = MaterialTheme.typography.labelMedium, color = braun.mutedInk)
        }
        Spacer(Modifier.height(4.dp))
        Text(
            text = "آه تمام، هستناك هناك…",
            fontFamily = IbmPlexArabic,
            fontSize = 16.sp,
            color = braun.mutedInk
        )
    }
}

@Composable
private fun OverlayVisual() {
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(20.dp))
            .background(
                Brush.linearGradient(
                    colors = listOf(Color(0xFF4A6B78), Color(0xFF8C6B53), Color(0xFF2D434A))
                )
            )
            .padding(16.dp)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(16.dp))
                .background(Color(0xE61A1A18))
                .border(1.dp, Color(0xFF3A3A35), RoundedCornerShape(16.dp))
                .padding(horizontal = 14.dp, vertical = 12.dp)
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(
                    modifier = Modifier
                        .size(8.dp)
                        .clip(CircleShape)
                        .background(Color(0xFFE65100))
                )
                Spacer(Modifier.width(8.dp))
                Text(
                    text = "صوت التطبيقات",
                    fontFamily = IbmPlexArabic,
                    fontSize = 12.sp,
                    color = Color(0xFFB5B3AA)
                )
                Spacer(Modifier.weight(1f))
                Text("−", color = Color(0xFFB5B3AA), fontSize = 16.sp, modifier = Modifier.padding(horizontal = 8.dp))
                Text("×", color = Color(0xFFF5F4F0), fontSize = 16.sp)
            }
            Spacer(Modifier.height(8.dp))
            Text(
                text = buildAnnotatedString {
                    withStyle(SpanStyle(color = Color(0xFFF5F4F0))) {
                        append("اقرا أي فيديو على TikTok أو YouTube أو Facebook ")
                    }
                    withStyle(SpanStyle(color = Color(0xFFB5B3AA))) {
                        append("فوق الشاشة لايف…")
                    }
                },
                fontFamily = IbmPlexArabic,
                fontSize = 16.sp,
                lineHeight = 26.sp
            )
        }
    }
}

@Composable
private fun VoiceNotesVisual() {
    val braun = LocalBraun.current
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(20.dp))
            .background(braun.surface)
            .border(1.dp, braun.hairline, RoundedCornerShape(20.dp))
            .padding(horizontal = 16.dp, vertical = 26.dp),
        horizontalArrangement = Arrangement.SpaceEvenly,
        verticalAlignment = Alignment.CenterVertically
    ) {
        StepChip("فويس نوت", Icons.Outlined.GraphicEq)
        Icon(
            imageVector = Icons.AutoMirrored.Outlined.ArrowForward,
            contentDescription = null,
            tint = braun.mutedInk,
            modifier = Modifier.size(18.dp)
        )
        StepChip("مشاركة", Icons.Outlined.Share)
        Icon(
            imageVector = Icons.AutoMirrored.Outlined.ArrowForward,
            contentDescription = null,
            tint = braun.mutedInk,
            modifier = Modifier.size(18.dp)
        )
        Box(
            modifier = Modifier
                .clip(RoundedCornerShape(14.dp))
                .background(Color(0xFF1A1A18))
                .padding(horizontal = 14.dp, vertical = 12.dp),
            contentAlignment = Alignment.Center
        ) {
            Text(
                text = "Be My Ears",
                fontFamily = IbmPlexArabic,
                fontWeight = FontWeight.SemiBold,
                fontSize = 13.sp,
                color = Color(0xFFF5F4F0)
            )
        }
    }
}

@Composable
private fun StepChip(label: String, icon: androidx.compose.ui.graphics.vector.ImageVector) {
    val braun = LocalBraun.current
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        Box(
            modifier = Modifier
                .size(44.dp)
                .clip(CircleShape)
                .background(braun.ground)
                .border(1.dp, braun.hairline, CircleShape),
            contentAlignment = Alignment.Center
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = braun.ink,
                modifier = Modifier.size(20.dp)
            )
        }
        Spacer(Modifier.height(6.dp))
        Text(
            text = label,
            fontFamily = IbmPlexArabic,
            fontSize = 12.sp,
            color = braun.mutedInk
        )
    }
}
