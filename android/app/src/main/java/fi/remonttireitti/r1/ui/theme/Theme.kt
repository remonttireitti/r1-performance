package fi.remonttireitti.r1.ui.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp

/**
 * Sovelluksen värit ja typografia.
 *
 * Ulkoasu on sama kuin bc-smartappin verkkokäyttöliittymässä: vaalea tausta,
 * valkoiset kortit ohuilla ääriviivoilla, turkoosi tehosväri ja tiivis,
 * pieni kirjasain. Näin tabletti, mittausasema ja verkko näyttävät samalta.
 *
 * Verkkokäyttöliittymän arvot (bc-smartapp: src/index.css):
 *   sivu       #f4f8fa       kortti        #ffffff -> #f7fbfc
 *   viiva      #dce7eb       teksti        #102f40
 *   himmeä     #627b88      tehosväri     #176d83
 *   kicker     #347c90      ongelma       #f97316
 */
object R1Colors {
    /** Sovelluksen tausta. */
    val BgPage = Color(0xFFF4F8FA)

    /** Korttien tausta. */
    val BgSurface = Color(0xFFFFFFFF)

    /** Pehmeä upotus (korttien sisäiset alueet). */
    val BgMuted = Color(0xFFF7FBFC)

    /** Hieman tummempi pinta (pillerit, tunnisteet). */
    val BgSubtle = Color(0xFFEDF3F5)

    /** Syvin upotus (kentät, taustapaneelit). */
    val BgInset = Color(0xFFF1F6F8)

    /** Korttien ääriviiva. */
    val Border = Color(0xFFDCE7EB)

    /** Korostettu ääriviiva. */
    val BorderStrong = Color(0xFFC6D7DD)

    /** Pääteksti. */
    val Text = Color(0xFF102F40)

    /** Korostettu otsikko. */
    val TextSecondary = Color(0xFF173247)

    /** Toissijainen teksti. */
    val TextMuted = Color(0xFF627B88)

    /** Hiljaisin teksti. */
    val TextSubtle = Color(0xFF8AA0AB)

    /** Tehosväri: turkoosi. */
    val Primary = Color(0xFF176D83)

    /** Tehosväri hiirellä. */
    val PrimaryHover = Color(0xFF105A70)

    /** Tehosväriin liittyvä teksti. */
    val PrimaryText = Color(0xFF14657A)

    /** Onnistuminen ja livenäyttö. */
    val Success = Color(0xFF15966B)

    /** Varoitus. */
    val Warning = Color(0xFFF97316)

    /** Virhe. */
    val Danger = Color(0xFFE05A4C)

    /** Rajoitus ja varoitus taustana. */
    val Limitation = Color(0xFFD9A441)

    /** Tilojen taustavärit ("pillerit"). */
    val OkBg = Color(0xFFE7F5EF)
    val WarnBg = Color(0xFFFFF3E8)
    val BadBg = Color(0xFFFDECEA)

    /** Yläreunan alue. */
    val Header = Color(0xFFFFFFFF)
    val HeaderSub = Color(0xFF627B88)
    val HeaderText = Color(0xFF102F40)
    val HeaderTextSoft = Color(0xFF173247)
    val HeaderSurface = Color(0xFFF7FBFC)

    /** Brändimerkki: vaalea vinogradientti turkoosilla reunuksilla. */
    val BrandGradient = Brush.linearGradient(listOf(Color(0xFFF1FBFD), Color(0xFFE4F2F6)))
    val BrandBorder = Color(0xFFD1E8EE)
    val BrandInk = Color(0xFF14657A)

    /** Korttien hienovarainen varjo. */
    val CardShadow = Color(0x0F133849)

    /**
     * Piirikaavion värit.
     *
     * Kaavio jää tabletilla pois, mutta log p-h -piirros ja mittauskortit
     * käyttävät samoja tehosävyjä kuin verkko.
     */
    val Paper = Color(0xFFFBFDFE)
    val PaperBorder = Color(0xFFDCE7EB)
    val Ink = Color(0xFF102F40)
    val InkMuted = Color(0xFF627B88)
    val InkLine = Color(0xFFC9D8DE)

    /** Kylmäpiirin värit. */
    val Suction = Color(0xFF1689C3)
    val Discharge = Color(0xFFE35C42)
    val Liquid = Color(0xFFC0872A)
    val Neutral = Color(0xFF94A3B8)
}

private val R1Typography = Typography(
    headlineSmall = TextStyle(
        fontSize = 24.sp,
        lineHeight = 30.sp,
        fontWeight = FontWeight.SemiBold,
        letterSpacing = (-0.02f).em,
        color = R1Colors.Text,
    ),
    titleLarge = TextStyle(
        fontSize = 18.sp,
        lineHeight = 24.sp,
        fontWeight = FontWeight.SemiBold,
        letterSpacing = (-0.01f).em,
        color = R1Colors.Text,
    ),
    titleMedium = TextStyle(
        fontSize = 15.sp,
        lineHeight = 21.sp,
        fontWeight = FontWeight.SemiBold,
        color = R1Colors.Text,
    ),
    titleSmall = TextStyle(
        fontSize = 13.5.sp,
        lineHeight = 19.sp,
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
        lineHeight = 18.sp,
        color = R1Colors.TextMuted,
    ),
    labelLarge = TextStyle(
        fontSize = 14.sp,
        lineHeight = 18.sp,
        fontWeight = FontWeight.Medium,
    ),
    labelSmall = TextStyle(
        fontSize = 11.sp,
        lineHeight = 15.sp,
        fontWeight = FontWeight.Bold,
        letterSpacing = 0.09f.em,
        color = R1Colors.TextMuted,
    ),
)

private val R1ColorScheme = lightColorScheme(
    primary = R1Colors.Primary,
    onPrimary = Color.White,
    primaryContainer = R1Colors.BgSubtle,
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
 * Värit ja typografia ovat samat kuin bc-smartappin verkkokäyttöliittymässä,
 * jotta tabletti näyttää samalta kuin verkko ja mittausasema.
 */
@Composable
fun R1Theme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = R1ColorScheme,
        typography = R1Typography,
        content = content,
    )
}
