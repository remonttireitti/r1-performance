package fi.remonttireitti.r1.ui.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp

/**
 * Sovelluksen värit ja typografia.
 *
 * Värit on koottu yhteen palettiin, jota voi vaihtaa ajon aikana. Aiemmin
 * värit olivat hajautettuina yhteen luokkaan, jolloin tumman teeman
 * lisääminen olisi ollut mahdotonta ja vaalea teema jäi liian hailuksi:
 * kortit eivät erottuneet taustasta eikä mittareiden kisko ollut näkyvä.
 *
 * Paletti sisältää kaksi vaihtoehtoa:
 *  - vaalea: verkkosivun kaltainen, mutta selvästi kontrastisempi
 *  - tumma:  PC-sovelluksen tapaan, hyvä kirkkaassa ja hämärässä kohteessa
 *
 * Molemmissa teemoissa kortit erottuvat taustasta reunaviivalla ja
 * varjolla, teksti on tumma tai vaalea riippuen taustasta ja tehosväri
 * säilyttää kontrastinsa.
 */
data class R1Palette(
    /** Sovelluksen tausta. */
    val bgPage: Color,
    /** Korttien pinta. */
    val bgSurface: Color,
    /** Pehmeä upotus (korttien sisäiset alueet). */
    val bgMuted: Color,
    /** Tummempi pinta (pillerit, tunnisteet). */
    val bgSubtle: Color,
    /** Syvin upotus (kentät, taustapaneelit). */
    val bgInset: Color,
    /** Korttien ääriviiva. */
    val border: Color,
    /** Korostettu ääriviiva. */
    val borderStrong: Color,
    /** Pääteksti. */
    val text: Color,
    /** Korostettu otsikko. */
    val textSecondary: Color,
    /** Toissijainen teksti. */
    val textMuted: Color,
    /** Hiljaisin teksti. */
    val textSubtle: Color,
    /** Tehosväri. */
    val primary: Color,
    /** Tehosväri hiirellä. */
    val primaryHover: Color,
    /** Tehosväriin liittyvä teksti. */
    val primaryText: Color,
    /** Onnistuminen ja livenäyttö. */
    val success: Color,
    /** Varoitus. */
    val warning: Color,
    /** Virhe. */
    val danger: Color,
    /** Rajoitus ja varoitus. */
    val limitation: Color,
    /** Tilojen taustavärit ("pillerit"). */
    val okBg: Color,
    val warnBg: Color,
    val badBg: Color,
    /** Yläreunan alue. */
    val header: Color,
    val headerSub: Color,
    val headerText: Color,
    val headerTextSoft: Color,
    val headerSurface: Color,
    /** Brändimerkin värit. */
    val brandBorder: Color,
    val brandInk: Color,
    /** Korttien varjon väri. */
    val cardShadow: Color,
    /** Paperin värit (log p-h -piirros). */
    val paper: Color,
    val paperBorder: Color,
    val ink: Color,
    val inkMuted: Color,
    val inkLine: Color,
    /** Kylmäpiirin värit. */
    val suction: Color,
    val discharge: Color,
    val liquid: Color,
    val neutral: Color,
) {
    /** Brändimerkin vinogradientti. */
    val brandGradient: Brush
        get() = Brush.linearGradient(listOf(brandGradientStart, brandGradientEnd))

    /** Brändimerkin vaalean reunuksen väri. */
    val brandGradientStart: Color
        get() = brandBorder.copy(alpha = 0.45f).compositeOver(bgSurface)

    /** Brändimerkin tummemman reunuksen väri. */
    val brandGradientEnd: Color
        get() = brandBorder.copy(alpha = 0.9f).compositeOver(bgSurface)
}

/**
 * Yhdistää kaksi väriä päällekkäin.
 *
 * @param top päällä oleva väri
 * @param bottom alla oleva väri
 */
private fun Color.compositeOver(bottom: Color): Color {
    val alpha = this.alpha
    val r = red * alpha + bottom.red * (1 - alpha)
    val g = green * alpha + bottom.green * (1 - alpha)
    val b = blue * alpha + bottom.blue * (1 - alpha)
    return Color(r, g, b, 1f)
}

/**
 * Vaalea teema: verkkosivun kaltainen, mutta selvästi kontrastisempi.
 *
 * Tausta on tummempi kuin kortit, reunaviiva näkyy ja teksti on tarpeeksi
 * tumma. Näin osat erottuvat toisistaan myös kirkkaassa valossa.
 */
val R1LightPalette = R1Palette(
    bgPage = Color(0xFFE9F1F5),
    bgSurface = Color(0xFFFFFFFF),
    bgMuted = Color(0xFFF4F9FB),
    bgSubtle = Color(0xFFE2EDF2),
    bgInset = Color(0xFFEBF3F7),
    border = Color(0xFFC6D8E0),
    borderStrong = Color(0xFFA3BECC),
    text = Color(0xFF0B2230),
    textSecondary = Color(0xFF122E3D),
    textMuted = Color(0xFF4C6A79),
    textSubtle = Color(0xFF76909C),
    primary = Color(0xFF0E6C8A),
    primaryHover = Color(0xFF0A5168),
    primaryText = Color(0xFF0B5A73),
    success = Color(0xFF0E8A5F),
    warning = Color(0xFFE1680B),
    danger = Color(0xFFD23F2E),
    limitation = Color(0xFFC79415),
    okBg = Color(0xFFE0F4EB),
    warnBg = Color(0xFFFDEEDF),
    badBg = Color(0xFFFBE8E5),
    header = Color(0xFFFFFFFF),
    headerSub = Color(0xFF4C6A79),
    headerText = Color(0xFF0B2230),
    headerTextSoft = Color(0xFF122E3D),
    headerSurface = Color(0xFFF4F9FB),
    brandBorder = Color(0xFFBBD9E4),
    brandInk = Color(0xFF0B5A73),
    cardShadow = Color(0x14103349),
    paper = Color(0xFFFFFFFF),
    paperBorder = Color(0xFFC6D8E0),
    ink = Color(0xFF0B2230),
    inkMuted = Color(0xFF4C6A79),
    inkLine = Color(0xFFB7CBD5),
    suction = Color(0xFF0E7FB8),
    discharge = Color(0xFFD9482F),
    liquid = Color(0xFFB0761B),
    neutral = Color(0xFF8497A3),
)

/**
 * Tummä teema: PC-sovelluksen tapaan.
 *
 * Tausta on syvä, kortit nousevat siitä hieman kirkkaampina ja teksti on
 * vaalea. Tehosväri on kirkkaampi kuin vaaleassa teemassa, jotta se erottuu
 * taustasta.
 */
val R1DarkPalette = R1Palette(
    bgPage = Color(0xFF0A1A22),
    bgSurface = Color(0xFF122833),
    bgMuted = Color(0xFF16303C),
    bgSubtle = Color(0xFF1E3B49),
    bgInset = Color(0xFF0E2029),
    border = Color(0xFF27444F),
    borderStrong = Color(0xFF376070),
    text = Color(0xFFE9F3F7),
    textSecondary = Color(0xFFC9DCE4),
    textMuted = Color(0xFF97B2BE),
    textSubtle = Color(0xFF73909D),
    primary = Color(0xFF2AA0C4),
    primaryHover = Color(0xFF4FB8D8),
    primaryText = Color(0xFF63C6E0),
    success = Color(0xFF35B480),
    warning = Color(0xFFF59A45),
    danger = Color(0xFFE8695C),
    limitation = Color(0xFFD9AC4A),
    okBg = Color(0xFF123A2E),
    warnBg = Color(0xFF3B2B16),
    badBg = Color(0xFF3A1F1C),
    header = Color(0xFF0E2029),
    headerSub = Color(0xFF97B2BE),
    headerText = Color(0xFFE9F3F7),
    headerTextSoft = Color(0xFFC9DCE4),
    headerSurface = Color(0xFF16303C),
    brandBorder = Color(0xFF2C5A6B),
    brandInk = Color(0xFF63C6E0),
    cardShadow = Color(0x33000000),
    paper = Color(0xFF122833),
    paperBorder = Color(0xFF27444F),
    ink = Color(0xFFE9F3F7),
    inkMuted = Color(0xFF97B2BE),
    inkLine = Color(0xFF2C4B58),
    suction = Color(0xFF35A7DC),
    discharge = Color(0xFFEE6A50),
    liquid = Color(0xFFD9A441),
    neutral = Color(0xFF90A6B2),
)

/**
 * Nykyinen paletti.
 *
 * Paletti luetaan aina koostumuksesta, joten teeman vaihtuessa kaikki
 * värit päivittyvät kerralla ilman erillistä päivitystä jokaiselle
 * käyttöliittymän osalle.
 */
val LocalR1Palette = staticCompositionLocalOf { R1LightPalette }

/**
 * Sovelluksen värit.
 *
 * Ominaisuudet luetaan aktiivisesta paletista, joten samaa koodia voi käyttää
 * sekä vaaleassa että tummassa teemassa.
 */
object R1Colors {

    /** Aktiivinen paletti. */
    val current: R1Palette
        @Composable @ReadOnlyComposable get() = LocalR1Palette.current

    val BgPage: Color @Composable @ReadOnlyComposable get() = current.bgPage
    val BgSurface: Color @Composable @ReadOnlyComposable get() = current.bgSurface
    val BgMuted: Color @Composable @ReadOnlyComposable get() = current.bgMuted
    val BgSubtle: Color @Composable @ReadOnlyComposable get() = current.bgSubtle
    val BgInset: Color @Composable @ReadOnlyComposable get() = current.bgInset
    val Border: Color @Composable @ReadOnlyComposable get() = current.border
    val BorderStrong: Color @Composable @ReadOnlyComposable get() = current.borderStrong
    val Text: Color @Composable @ReadOnlyComposable get() = current.text
    val TextSecondary: Color @Composable @ReadOnlyComposable get() = current.textSecondary
    val TextMuted: Color @Composable @ReadOnlyComposable get() = current.textMuted
    val TextSubtle: Color @Composable @ReadOnlyComposable get() = current.textSubtle
    val Primary: Color @Composable @ReadOnlyComposable get() = current.primary
    val PrimaryHover: Color @Composable @ReadOnlyComposable get() = current.primaryHover
    val PrimaryText: Color @Composable @ReadOnlyComposable get() = current.primaryText
    val Success: Color @Composable @ReadOnlyComposable get() = current.success
    val Warning: Color @Composable @ReadOnlyComposable get() = current.warning
    val Danger: Color @Composable @ReadOnlyComposable get() = current.danger
    val Limitation: Color @Composable @ReadOnlyComposable get() = current.limitation
    val OkBg: Color @Composable @ReadOnlyComposable get() = current.okBg
    val WarnBg: Color @Composable @ReadOnlyComposable get() = current.warnBg
    val BadBg: Color @Composable @ReadOnlyComposable get() = current.badBg
    val Header: Color @Composable @ReadOnlyComposable get() = current.header
    val HeaderSub: Color @Composable @ReadOnlyComposable get() = current.headerSub
    val HeaderText: Color @Composable @ReadOnlyComposable get() = current.headerText
    val HeaderTextSoft: Color @Composable @ReadOnlyComposable get() = current.headerTextSoft
    val HeaderSurface: Color @Composable @ReadOnlyComposable get() = current.headerSurface
    val BrandGradient: Brush @Composable @ReadOnlyComposable get() = current.brandGradient
    val BrandBorder: Color @Composable @ReadOnlyComposable get() = current.brandBorder
    val BrandInk: Color @Composable @ReadOnlyComposable get() = current.brandInk
    val CardShadow: Color @Composable @ReadOnlyComposable get() = current.cardShadow
    val Paper: Color @Composable @ReadOnlyComposable get() = current.paper
    val PaperBorder: Color @Composable @ReadOnlyComposable get() = current.paperBorder
    val Ink: Color @Composable @ReadOnlyComposable get() = current.ink
    val InkMuted: Color @Composable @ReadOnlyComposable get() = current.inkMuted
    val InkLine: Color @Composable @ReadOnlyComposable get() = current.inkLine
    val Suction: Color @Composable @ReadOnlyComposable get() = current.suction
    val Discharge: Color @Composable @ReadOnlyComposable get() = current.discharge
    val Liquid: Color @Composable @ReadOnlyComposable get() = current.liquid
    val Neutral: Color @Composable @ReadOnlyComposable get() = current.neutral
}

/**
 * Teeman valinta.
 *
 * Käyttäjä valitsee teeman asetusnäkymästä, ja valinta tallennetaan
 * laitteelle, joten se säilyy käynnistysten yli.
 */
enum class ThemeMode {
    /** Vaalea teema: verkkosivun kaltainen, mutta kontrastisempi. */
    LIGHT,

    /** Tumma teema: PC-sovelluksen tapaan. */
    DARK,
    ;

    /** Onko teema tumma. */
    val isDark: Boolean get() = this == DARK

    companion object {
        /**
         * Lukee teeman tallennetusta arvosta.
         *
         * Tuntematon arvo tulkitaan vaaleana teemana.
         *
         * @param value tallennettu arvo
         */
        fun fromName(value: String?): ThemeMode =
            entries.firstOrNull { it.name.equals(value, ignoreCase = true) } ?: LIGHT
    }
}

/**
 * Sovelluksen typografia.
 *
 * Tekstivärit otetaan aktiivisesta paletista, joten sama typografia toimii
 * sekä vaaleassa että tummassa teemassa.
 *
 * @param palette aktiivinen paletti
 */
private fun r1Typography(palette: R1Palette) = Typography(
    headlineSmall = TextStyle(
        fontSize = 26.sp,
        lineHeight = 32.sp,
        fontWeight = FontWeight.SemiBold,
        letterSpacing = (-0.02f).em,
        color = palette.text,
    ),
    titleLarge = TextStyle(
        fontSize = 19.sp,
        lineHeight = 25.sp,
        fontWeight = FontWeight.SemiBold,
        letterSpacing = (-0.01f).em,
        color = palette.text,
    ),
    titleMedium = TextStyle(
        fontSize = 15.sp,
        lineHeight = 21.sp,
        fontWeight = FontWeight.SemiBold,
        color = palette.text,
    ),
    titleSmall = TextStyle(
        fontSize = 14.sp,
        lineHeight = 20.sp,
        fontWeight = FontWeight.Medium,
        color = palette.textSecondary,
    ),
    bodyLarge = TextStyle(
        fontSize = 15.sp,
        lineHeight = 21.sp,
        color = palette.text,
    ),
    bodyMedium = TextStyle(
        fontSize = 14.sp,
        lineHeight = 20.sp,
        color = palette.text,
    ),
    bodySmall = TextStyle(
        fontSize = 12.5.sp,
        lineHeight = 18.sp,
        color = palette.textMuted,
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
        letterSpacing = 0.08f.em,
        color = palette.textMuted,
    ),
)

/**
 * Sovelluksen teema.
 *
 * @param dark käytetäänkö tummaa teemaa
 * @param content sisältö
 */
@Composable
fun R1Theme(
    dark: Boolean = false,
    content: @Composable () -> Unit,
) {
    val palette = if (dark) R1DarkPalette else R1LightPalette
    val colorScheme = if (dark) {
        darkColorScheme(
            primary = palette.primary,
            onPrimary = Color.White,
            primaryContainer = palette.bgSubtle,
            onPrimaryContainer = palette.primaryText,
            secondary = palette.textSecondary,
            onSecondary = Color.White,
            background = palette.bgPage,
            onBackground = palette.text,
            surface = palette.bgSurface,
            onSurface = palette.text,
            surfaceVariant = palette.bgMuted,
            onSurfaceVariant = palette.textMuted,
            outline = palette.border,
            outlineVariant = palette.bgSubtle,
            error = palette.danger,
            onError = Color.White,
        )
    } else {
        lightColorScheme(
            primary = palette.primary,
            onPrimary = Color.White,
            primaryContainer = palette.bgSubtle,
            onPrimaryContainer = palette.primaryText,
            secondary = palette.textSecondary,
            onSecondary = Color.White,
            background = palette.bgPage,
            onBackground = palette.text,
            surface = palette.bgSurface,
            onSurface = palette.text,
            surfaceVariant = palette.bgMuted,
            onSurfaceVariant = palette.textMuted,
            outline = palette.border,
            outlineVariant = palette.bgSubtle,
            error = palette.danger,
            onError = Color.White,
        )
    }
    CompositionLocalProvider(LocalR1Palette provides palette) {
        MaterialTheme(
            colorScheme = colorScheme,
            typography = r1Typography(palette),
            content = content,
        )
    }
}
