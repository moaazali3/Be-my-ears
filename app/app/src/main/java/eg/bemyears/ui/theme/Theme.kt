package eg.bemyears.ui.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp
import eg.bemyears.R
import eg.bemyears.data.AppSettings

val IbmPlexArabic = FontFamily(
    Font(R.font.ibm_plex_sans_arabic_regular, FontWeight.Normal),
    Font(R.font.ibm_plex_sans_arabic_medium, FontWeight.Medium),
    Font(R.font.ibm_plex_sans_arabic_semibold, FontWeight.SemiBold),
    Font(R.font.ibm_plex_sans_arabic_bold, FontWeight.Bold)
)

@Immutable
data class BraunTokens(
    val ground: Color,
    val surface: Color,
    val ink: Color,
    val mutedInk: Color,
    val hairline: Color,
    val idleBar: Color,
    val signalOrange: Color,
    val navIndicator: Color,
    val primaryBtnBg: Color,
    val primaryBtnFg: Color
)

private val LightTokens = BraunTokens(
    ground = Color(0xFFECEBE6),
    surface = Color(0xFFF5F4F0),
    ink = Color(0xFF1A1A18),
    mutedInk = Color(0xFF6E6D68),
    hairline = Color(0xFFD2D0C8),
    idleBar = Color(0xFFD4D2CA),
    signalOrange = Color(0xFFE65100),
    navIndicator = Color(0xFFE2DFD7),
    primaryBtnBg = Color(0xFF1A1A18),
    primaryBtnFg = Color(0xFFF5F4F0)
)

private val DarkTokens = BraunTokens(
    ground = Color(0xFF161614),
    surface = Color(0xFF20201D),
    ink = Color(0xFFECEBE6),
    mutedInk = Color(0xFF9B9A93),
    hairline = Color(0xFF2F2F2A),
    idleBar = Color(0xFF32322D),
    signalOrange = Color(0xFFFF6D1A),
    navIndicator = Color(0xFF2B2B26),
    primaryBtnBg = Color(0xFFECEBE6),
    primaryBtnFg = Color(0xFF161614)
)

val LocalBraun = staticCompositionLocalOf { LightTokens }

private val BraunLightScheme = lightColorScheme(
    primary = Color(0xFF1A1A18),
    onPrimary = Color(0xFFF5F4F0),
    secondary = Color(0xFFE65100),
    onSecondary = Color(0xFFFFFFFF),
    background = Color(0xFFECEBE6),
    onBackground = Color(0xFF1A1A18),
    surface = Color(0xFFF5F4F0),
    onSurface = Color(0xFF1A1A18),
    surfaceVariant = Color(0xFFE2DFD7),
    onSurfaceVariant = Color(0xFF6E6D68),
    outline = Color(0xFFD2D0C8),
    outlineVariant = Color(0xFFDAD8D0),
    secondaryContainer = Color(0xFFE2DFD7),
    onSecondaryContainer = Color(0xFF1A1A18),
    error = Color(0xFFB3261E),
    onError = Color(0xFFFFFFFF)
)

private val BraunDarkScheme = darkColorScheme(
    primary = Color(0xFFECEBE6),
    onPrimary = Color(0xFF161614),
    secondary = Color(0xFFFF6D1A),
    onSecondary = Color(0xFF161614),
    background = Color(0xFF161614),
    onBackground = Color(0xFFECEBE6),
    surface = Color(0xFF20201D),
    onSurface = Color(0xFFECEBE6),
    surfaceVariant = Color(0xFF2B2B26),
    onSurfaceVariant = Color(0xFF9B9A93),
    outline = Color(0xFF3E3E38),
    outlineVariant = Color(0xFF2F2F2A),
    secondaryContainer = Color(0xFF2B2B26),
    onSecondaryContainer = Color(0xFFECEBE6),
    error = Color(0xFFF2B8B5),
    onError = Color(0xFF601410)
)

private val BraunTypography = Typography(
    headlineSmall = TextStyle(
        fontFamily = IbmPlexArabic,
        fontWeight = FontWeight.Medium,
        fontSize = 24.sp,
        lineHeight = 36.sp
    ),
    titleMedium = TextStyle(
        fontFamily = IbmPlexArabic,
        fontWeight = FontWeight.SemiBold,
        fontSize = 16.sp,
        lineHeight = 24.sp
    ),
    bodyLarge = TextStyle(
        fontFamily = IbmPlexArabic,
        fontWeight = FontWeight.Normal,
        fontSize = 16.sp,
        lineHeight = 26.sp
    ),
    bodyMedium = TextStyle(
        fontFamily = IbmPlexArabic,
        fontWeight = FontWeight.Normal,
        fontSize = 14.sp,
        lineHeight = 22.sp
    ),
    labelLarge = TextStyle(
        fontFamily = IbmPlexArabic,
        fontWeight = FontWeight.Medium,
        fontSize = 14.sp,
        lineHeight = 20.sp
    ),
    labelMedium = TextStyle(
        fontFamily = IbmPlexArabic,
        fontWeight = FontWeight.Medium,
        fontSize = 12.sp,
        lineHeight = 16.sp
    ),
    labelSmall = TextStyle(
        fontFamily = IbmPlexArabic,
        fontWeight = FontWeight.Medium,
        fontSize = 11.sp,
        lineHeight = 16.sp
    )
)

@Composable
fun BeMyEarsTheme(
    themeMode: String = AppSettings.THEME_SYSTEM,
    content: @Composable () -> Unit
) {
    val useDark = when (themeMode) {
        AppSettings.THEME_DARK -> true
        AppSettings.THEME_LIGHT -> false
        else -> isSystemInDarkTheme()
    }
    val tokens = if (useDark) DarkTokens else LightTokens
    val scheme = if (useDark) BraunDarkScheme else BraunLightScheme

    CompositionLocalProvider(LocalBraun provides tokens) {
        MaterialTheme(
            colorScheme = scheme,
            typography = BraunTypography,
            content = content
        )
    }
}
