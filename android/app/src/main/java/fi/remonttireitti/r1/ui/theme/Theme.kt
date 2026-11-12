package fi.remonttireitti.r1.ui.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp

/**
 * Sovelluksen värit.
 *
 * Värit ovat samat kuin R1 Mittari PC -sovelluksessa, jotta tabletti ja
 * mittausasema näyttävät samalta:
 *
 *   --bg-page: #10161B   --bg-surface: #191F25   --border: #343D46
 *   --text: #E5EBEF      --muted: #9BAAB6        --accent: #176D83
 */
object R1Colors {
    /** Ikkunan tausta. */
    val BgPage = Color(0xFF10161B)

    /** Paneelien tausta. */
    val BgSurface = Color(0xFF191F25)

    /** Upotettu alue (kortit, syöttökentät). */
    val BgMuted = Color(0xFF141A20)

    /** Hieman vaaleampi pinta. */
    val BgSubtle = Color(0xFF1E262E)

    /** Syvimmät upotukset. */
    val BgInset = Color(0xFF0C1014)

    val Border = Color(0xFF343D46)
    val BorderStrong = Color(0xFF48545D)

    val Text = Color(0xFFE5EBEF)
    val TextSecondary = Color(0xFFCFD8DE)
    val TextMuted = Color(0xFF9BAAB6)
    val TextSubtle = Color(0xFF8DA0AD)

    /** Tehosväri: sama turkoosi kuin PC-sovelluksessa. */
    val Primary = Color(0xFF176D83)
    val PrimaryHover = Color(0xFF1E8499)
    val PrimaryText = Color(0xFF65B8AA)

    val Success = Color(0xFF65B8AA)
    val Warning = Color(0xFFD3A176)
    val Danger = Color(0xFFD65B55)

    /** Tilojen taustavärit ("pillerit"). */
    val OkBg = Color(0xFF17302B)
    val WarnBg = Color(0xFF33291C)
    val BadBg = Color(0xFF3A2220)

    /** Yläreunan tumma alue. */
    val Header = Color(0xFF0B0F13)
    val HeaderSub = Color(0xFF8DA0AD)
    val HeaderText = Color(0xFFE5EBEF)
    val HeaderTextSoft = Color(0xFFCFD8DE)
    val HeaderSurface = Color(0xFF191F25)

    /**
     * Piirikaavion värit (tumma SCADA-teema).
     *
     * Kaavio piirtyy sovelluksen tumman käyttöliittymän päälle, joten tausta
     * on syvä tummanharmaa, pääteksti valkoinen ja putkistot teemavärillä.
     */
    val Paper = Color(0xFF12151C)
    val PaperBorder = Color(0xFF48545D)
    val Ink = Color(0xFFFFFFFF)
    val InkMuted = Color(0xFFA0AAB8)
    val InkLine = Color(0xFF475569)

    /** Kylmäpiirin värit (kaavion osalta). */
    val Suction = Color(0xFF38BDF8)
    val Discharge = Color(0xFFF97316)
    val Liquid = Color(0xFFE0B252)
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

private val R1ColorScheme = darkColorScheme(
    primary = R1Colors.Primary,
    onPrimary = Color.White,
    primaryContainer = Color(0xFF13414F),
    onPrimaryContainer = R1Colors.PrimaryText,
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
 * Värit ja typografia ovat samat kuin R1 Mittari PC -sovelluksessa, jotta
 * tabletti ja mittausasema näyttävät samalta.
 */
@Composable
fun R1Theme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = R1ColorScheme,
        typography = R1Typography,
        content = content,
    )
}
