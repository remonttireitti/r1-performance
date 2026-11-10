package fi.remonttireitti.r1.ui.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp

/**
 * Sovelluksen värit.
 *
 * Värit on haettu bc-smartappin verkkosovelluksen teemasta, jotta tabletti
 * ja työpöytä näyttävät samalta:
 *
 *   --bg-page: #e2e8f0   --bg-surface: #ffffff   --bg-muted: #f1f5f9
 *   --border: #b8c5d6   --text: #0f172a         --primary: #2563eb
 */
object R1Colors {
    val BgPage = Color(0xFFE2E8F0)
    val BgSurface = Color(0xFFFFFFFF)
    val BgMuted = Color(0xFFF1F5F9)
    val BgSubtle = Color(0xFFE8EEF5)
    val BgInset = Color(0xFFDDE4EE)

    val Border = Color(0xFFB8C5D6)
    val BorderStrong = Color(0xFF94A3B8)

    val Text = Color(0xFF0F172A)
    val TextSecondary = Color(0xFF1E293B)
    val TextMuted = Color(0xFF475569)
    val TextSubtle = Color(0xFF64748B)

    val Primary = Color(0xFF2563EB)
    val PrimaryHover = Color(0xFF1D4ED8)

    val Success = Color(0xFF15803D)
    val Warning = Color(0xFFC2410C)
    val Danger = Color(0xFFDC2626)

    /** Tilojen taustavärit ("pillerit"). */
    val OkBg = Color(0xFFE7F6EC)
    val WarnBg = Color(0xFFFDF1DC)
    val BadBg = Color(0xFFFDECEC)

    /** Tumma otsikko- ja navigointialue. */
    val Header = Color(0xFF12263F)
    val HeaderSub = Color(0xFF9DB4CE)
    val HeaderText = Color(0xFFFFFFFF)
    val HeaderTextSoft = Color(0xFFCBD5E1)
    val HeaderSurface = Color(0xFF1B3355)

    /** Kylmäpiirin värit (kaavion osalta). */
    val Suction = Color(0xFF2563EB)
    val Discharge = Color(0xFFDC2626)
    val Liquid = Color(0xFF0D9488)
    val Neutral = Color(0xFF64748B)
}

private val R1Typography = Typography(
    headlineSmall = TextStyle(
        fontSize = 22.sp,
        lineHeight = 28.sp,
        fontWeight = FontWeight.SemiBold,
        color = R1Colors.Text,
    ),
    titleLarge = TextStyle(
        fontSize = 19.sp,
        lineHeight = 25.sp,
        fontWeight = FontWeight.SemiBold,
        color = R1Colors.Text,
    ),
    titleMedium = TextStyle(
        fontSize = 16.sp,
        lineHeight = 22.sp,
        fontWeight = FontWeight.SemiBold,
        color = R1Colors.Text,
    ),
    titleSmall = TextStyle(
        fontSize = 14.sp,
        lineHeight = 20.sp,
        fontWeight = FontWeight.Medium,
        color = R1Colors.TextSecondary,
    ),
    bodyLarge = TextStyle(
        fontSize = 15.sp,
        lineHeight = 21.sp,
        color = R1Colors.Text,
    ),
    bodyMedium = TextStyle(
        fontSize = 14.sp,
        lineHeight = 20.sp,
        color = R1Colors.Text,
    ),
    bodySmall = TextStyle(
        fontSize = 12.5.sp,
        lineHeight = 17.sp,
        color = R1Colors.TextMuted,
    ),
    labelLarge = TextStyle(
        fontSize = 14.sp,
        lineHeight = 18.sp,
        fontWeight = FontWeight.Medium,
    ),
    labelSmall = TextStyle(
        fontSize = 11.5.sp,
        lineHeight = 15.sp,
        fontWeight = FontWeight.Medium,
        color = R1Colors.TextMuted,
    ),
)

private val R1ColorScheme = lightColorScheme(
    primary = R1Colors.Primary,
    onPrimary = Color.White,
    primaryContainer = Color(0xFFDBEAFE),
    onPrimaryContainer = R1Colors.PrimaryHover,
    secondary = R1Colors.TextSecondary,
    onSecondary = Color.White,
    background = R1Colors.BgPage,
    onBackground = R1Colors.Text,
    surface = R1Colors.BgSurface,
    onSurface = R1Colors.Text,
    surfaceVariant = R1Colors.BgMuted,
    onSurfaceVariant = R1Colors.TextMuted,
    outline = R1Colors.Border,
    outlineVariant = R1Colors.BgSubtle,
    error = R1Colors.Danger,
    onError = Color.White,
)

/**
 * Sovelluksen teema.
 *
 * Tablettia käytetään hyvin valossa ympäristössä, joten käytetään aina
 * kirkasta teemaa – sama kuin bc-smartappin verkko-UI.
 */
@Composable
fun R1Theme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = R1ColorScheme,
        typography = R1Typography,
        content = content,
    )
}
