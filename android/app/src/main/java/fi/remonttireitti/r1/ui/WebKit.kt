package fi.remonttireitti.r1.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import fi.remonttireitti.r1.ui.theme.R1Colors
import kotlin.math.floor

/**
 * Yhteiset käyttöliittymäelementit bc-smartappin verkkokäyttöliittymän mukaan.
 *
 * Verkkosivun rakenne on kopioitu tähän: valkoiset kortit ohuilla
 * ääriviivoilla, turkoosi tehosväri, pienet yläotsikot isoilla kirjasain
 * välillä ja pyöristetyt pillerit. Näin tabletin sivut näyttävät samalta
 * kuin verkkosivun R1-projektin sivut.
 */

/** Kapean puhelimen raja (Material compact). Tabletti jää tämän yläpuolelle. */
const val CompactWidthDp = 600

/** Matalan näytön raja: puhelimen vaakanäyttö, ei Galaxy Tab Active3. */
const val CompactHeightDp = 500

/** Leveysluokan raja medium -> expanded (Material window size class). */
const val ExpandedWidthDp = 840

/**
 * Näytön leveysluokka (Material window size class).
 *
 *  - [Compact] alle 600 dp: puhelin pystysuunnassa. Käytössä tiivis asettelu:
 *    paineet vierekkäin, kaksi saraketta, tiivis yläpalkki.
 *  - [Medium] 600-839 dp: iso puhelin vaakasuunnassa tai pieni tabletti.
 *  - [Expanded] vähintään 840 dp: tabletti (Galaxy Tab Active3) ja leveämmät.
 *
 * Medium ja Expanded käyttävät tabletin nykyistä asettelua.
 */
enum class WidthClass { Compact, Medium, Expanded }

/** Leveysluokka dp-leveydestä. */
fun widthClassOf(widthDp: Int): WidthClass = when {
    widthDp < CompactWidthDp -> WidthClass.Compact
    widthDp < ExpandedWidthDp -> WidthClass.Medium
    else -> WidthClass.Expanded
}

/** Nykyisen ikkunan leveysluokka. */
@Composable
@ReadOnlyComposable
fun currentWidthClass(): WidthClass = widthClassOf(LocalConfiguration.current.screenWidthDp)

/** Onko näyttö kapea puhelin, ei Galaxy Tab Active3. */
@Composable
@ReadOnlyComposable
fun isCompactWidth(): Boolean = currentWidthClass() == WidthClass.Compact

/** Onko näyttö matala (tyypillisesti puhelin vaakasuunnassa). */
@Composable
@ReadOnlyComposable
fun isCompactHeight(): Boolean = LocalConfiguration.current.screenHeightDp < CompactHeightDp

/** Tiivis asettelu: kapea puhelin tai matala (vaaka) näyttö. */
@Composable
@ReadOnlyComposable
fun isDense(): Boolean = isCompactWidth() || isCompactHeight()

/** Kortin pyöristys ja ääriviiva. */
val WebCardShape = RoundedCornerShape(18.dp)

/**
 * Verkkokäyttöliittymän kortti: vaalea pinta, näkyvä ääriviiva ja hienovarainen varjo.
 *
 * Tausta on tummempi kuin kortti ja kortissa on selkeä reunaviiva, joten
 * kortit erottuvat toisistaan myös kirkkaassa valossa.
 *
 * @param modifier sijainti ja koko
 * @param padding sisällön sisäinen marginaali
 * @param content kortin sisältö
 */
@Composable
fun WebCard(
    modifier: Modifier = Modifier,
    padding: androidx.compose.foundation.layout.PaddingValues =
        androidx.compose.foundation.layout.PaddingValues(if (isCompactWidth()) 12.dp else 16.dp),
    content: @Composable androidx.compose.foundation.layout.ColumnScope.() -> Unit,
) {
    Column(
        modifier = modifier
            .fillMaxWidth()
            .shadow(3.dp, WebCardShape, clip = false)
            .clip(WebCardShape)
            .background(R1Colors.BgSurface)
            .border(1.dp, R1Colors.Border, WebCardShape)
            .padding(padding),
        content = content,
    )
}

/**
 * Mukautuva ruudukko.
 *
 * Sarakkeiden määrä määräytyy käytettävissä olevan leveyden mukaan, joten
 * sisältö täyttää tilan systemaattisesti: kapealla puhelimella yksi sarake,
 * tabletilla kolme ja leveällä näytöllä enemmän. Näin kortit eivät jää
 * harvoiksi eivätkä lue liian tiukasti.
 *
 * @param items näytettävät kohteet
 * @param minColumnWidth yhden sarakkeen vähimmäisleveys
 * @param gap rivien ja sarakkeiden väli
 * @param minColumns sarakkeiden vähimmäismäärä (puhelimella 2, jotta esimerkiksi
 *   matala- ja korkeapaine ovat vierekkäin)
 * @param content yhden kohteen sisältö
 */
@Composable
fun <T> WebResponsiveGrid(
    items: List<T>,
    minColumnWidth: Dp,
    gap: Dp,
    modifier: Modifier = Modifier,
    minColumns: Int = 1,
    content: @Composable (T) -> Unit,
) {
    BoxWithConstraints(modifier = modifier.fillMaxWidth()) {
        val widthColumns = floor((maxWidth + gap) / (minColumnWidth + gap)).toInt()
            .coerceAtLeast(minColumns.coerceAtLeast(1))
        // Tyhjät solut näyttävät epätasaisilta, joten sarakkeita ei ole
        // enempää kuin kohteita on.
        val columns = minOf(widthColumns, items.size.coerceAtLeast(1))
        Column(verticalArrangement = Arrangement.spacedBy(gap)) {
            items.chunked(columns).forEach { row ->
                Row(horizontalArrangement = Arrangement.spacedBy(gap)) {
                    row.forEach { item ->
                        Box(modifier = Modifier.weight(1f)) { content(item) }
                    }
                    // Viimeisen rivin tyhjät solut täytetään, jotta rivin
                    // kortit eivät veny päätä leveiksi.
                    repeat(columns - row.size) {
                        Spacer(modifier = Modifier.weight(1f))
                    }
                }
            }
        }
    }
}

/**
 * Pieni yläotsikko, kuten verkkosivulla (esimerkiksi "SHELLY PRO 3EM").
 *
 * @param text otsikon teksti
 */
@Composable
fun WebKicker(text: String, modifier: Modifier = Modifier, color: Color = R1Colors.PrimaryText) {
    Text(
        text = text.uppercase(),
        style = MaterialTheme.typography.labelSmall,
        color = color,
        modifier = modifier,
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
    )
}

/**
 * Osaston otsikko: kicker, nimi ja vapaaehtoinen kuvaus.
 *
 * @param kicker pieni yläotsikko
 * @param title osaston nimi
 * @param subtitle lisätieto (puhelimella info-painikkeen takana)
 * @param alwaysShowSubtitle näytä lisätieto aina, myös puhelimella (esimerkiksi asennettu versio)
 * @param trailing oikean puolen sisältö (esimerkiksi nappi)
 */
@Composable
fun WebSectionHead(
    kicker: String,
    title: String,
    modifier: Modifier = Modifier,
    subtitle: String? = null,
    alwaysShowSubtitle: Boolean = false,
    trailing: @Composable (() -> Unit)? = null,
) {
    // Puhelimella (compact) selitteet ovat tiiviin info-painikkeen takana,
    // jotta mittarit ja kaaviot saavat tilan. Teksti avautuu napautuksella;
    // mitään tietoa ei poisteta. Tabletilla selite näkyy kuten ennen.
    val compact = isDense()
    val hasInfo = compact && !alwaysShowSubtitle && !subtitle.isNullOrBlank()
    var infoOpen by remember { mutableStateOf(false) }
    Column(modifier = modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalAlignment = Alignment.Top,
        ) {
            Column(modifier = Modifier.weight(1f)) {
                if (!compact) {
                    WebKicker(kicker)
                    Spacer(modifier = Modifier.height(3.dp))
                }
                Text(
                    text = title,
                    style = if (compact) MaterialTheme.typography.titleMedium else MaterialTheme.typography.titleLarge,
                    color = R1Colors.Text,
                )
                if ((!compact || alwaysShowSubtitle) && !subtitle.isNullOrBlank()) {
                    Spacer(modifier = Modifier.height(3.dp))
                    Text(text = subtitle, style = MaterialTheme.typography.bodySmall, color = R1Colors.TextMuted)
                }
            }
            if (hasInfo) {
                Box(
                    modifier = Modifier
                        .size(40.dp)
                        .clip(CircleShape)
                        .clickable { infoOpen = !infoOpen },
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        imageVector = Icons.Outlined.Info,
                        contentDescription = if (infoOpen) "Piilota selite" else "Näytä selite",
                        tint = if (infoOpen) R1Colors.PrimaryText else R1Colors.TextMuted,
                        modifier = Modifier.size(22.dp),
                    )
                }
            }
            trailing?.invoke()
        }
        if (hasInfo && infoOpen) {
            Text(
                text = "$kicker · $subtitle",
                style = MaterialTheme.typography.bodySmall,
                color = R1Colors.TextMuted,
            )
        }
    }
}

/**
 * Tilan pilleri (esimerkiksi "Yhdistetty" tai "3 vaihetta").
 *
 * @param text pillerin teksti
 * @param tone pillerin sävy
 */
enum class WebTone { Neutral, Ok, Warn, Danger, Accent }

/**
 * Pyöristetty pilleri.
 *
 * @param text pillerin teksti
 * @param tone pillerin sävy
 */
@Composable
fun WebPill(text: String, tone: WebTone = WebTone.Neutral, modifier: Modifier = Modifier) {
    val (background, foreground) = when (tone) {
        WebTone.Neutral -> R1Colors.BgSubtle to R1Colors.TextMuted
        WebTone.Ok -> R1Colors.OkBg to R1Colors.Success
        WebTone.Warn -> R1Colors.WarnBg to R1Colors.Warning
        WebTone.Danger -> R1Colors.BadBg to R1Colors.Danger
        WebTone.Accent -> R1Colors.BgSubtle to R1Colors.PrimaryText
    }
    Text(
        text = text,
        style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold, letterSpacing = 0.04f.em),
        color = foreground,
        maxLines = 1,
        modifier = modifier
            .clip(CircleShape)
            .background(background)
            .padding(horizontal = 10.dp, vertical = 5.dp),
    )
}

/**
 * Tilan piste (vihreä = yhteys, harmaa = ei yhteyttä).
 *
 * @param online onko yhteys olemassa
 * @param size pisteen koko
 */
@Composable
fun WebDot(online: Boolean, size: Int = 10) {
    Box(
        modifier = Modifier
            .size(size.dp)
            .clip(CircleShape)
            .background(if (online) R1Colors.Success else R1Colors.Neutral),
    )
}

/**
 * Mittarituloksen kortti: nimi, arvo ja yksikkö.
 *
 * @param label mittauspisteen nimi
 * @param value arvo tai null, jos arvoa ei ole mitattu
 * @param unit yksikkö
 * @param accent arvon väri
 */
@Composable
fun WebMetric(
    label: String,
    value: String,
    unit: String,
    modifier: Modifier = Modifier,
    accent: Color = R1Colors.Text,
) {
    Column(modifier = modifier) {
        Text(
            text = label.uppercase(),
            style = MaterialTheme.typography.labelSmall,
            color = R1Colors.TextMuted,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
        )
        Spacer(modifier = Modifier.height(4.dp))
        Row(verticalAlignment = Alignment.Bottom) {
            Text(text = value, style = MaterialTheme.typography.headlineSmall, color = accent)
            if (unit.isNotBlank()) {
                Spacer(modifier = Modifier.width(4.dp))
                Text(text = unit, style = MaterialTheme.typography.bodySmall, color = R1Colors.TextMuted)
            }
        }
    }
}

/**
 * Päätoimintonappi (turkoosi) tai vaaratoiminto (punainen).
 *
 * @param text napin teksti
 * @param onClick napsautus
 * @param danger onko kyseessä pysäyttävä toiminto
 * @param enabled onko nappi käytettävissä
 * @param modifier sijainti ja koko
 */
@Composable
fun WebPrimaryButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    danger: Boolean = false,
    enabled: Boolean = true,
) {
    Button(
        onClick = onClick,
        enabled = enabled,
        shape = RoundedCornerShape(12.dp),
        colors = ButtonDefaults.buttonColors(
            containerColor = if (danger) R1Colors.Danger else R1Colors.Primary,
            contentColor = Color.White,
        ),
        modifier = modifier.heightIn(min = if (isCompactHeight()) 44.dp else 56.dp),
    ) {
        Text(
            text = text,
            style = MaterialTheme.typography.labelLarge,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

/**
 * Toissijainen nappi: valkoinen pinta ja ääriviiva.
 *
 * @param text napin teksti
 * @param onClick napsautus
 * @param modifier sijainti ja koko
 */
@Composable
fun WebGhostButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
) {
    OutlinedButton(
        onClick = onClick,
        enabled = enabled,
        shape = RoundedCornerShape(12.dp),
        border = BorderStroke(1.dp, R1Colors.Border),
        colors = ButtonDefaults.outlinedButtonColors(contentColor = R1Colors.PrimaryText),
        modifier = modifier.height(48.dp),
    ) {
        Text(text = text, style = MaterialTheme.typography.labelLarge)
    }
}

/**
 * Brändimerkki: turkoosi "R1" neliö, kuten verkkosivulla.
 *
 * @param size merkin koko
 */
@Composable
fun WebBrandMark(size: Int = 44, modifier: Modifier = Modifier) {
    Box(
        modifier = modifier
            .size(size.dp)
            .clip(RoundedCornerShape(14.dp))
            .background(R1Colors.BrandGradient)
            .border(1.dp, R1Colors.BrandBorder, RoundedCornerShape(14.dp)),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = "R1",
            style = MaterialTheme.typography.titleMedium.copy(
                fontWeight = FontWeight.Black,
                letterSpacing = 0.06f.em,
            ),
            color = R1Colors.BrandInk,
        )
    }
}

/**
 * Alapalkin navigointi (tabletilla sivut vaihtuvat täältä).
 *
 * @param selected valittu sivu
 * @param onSelect sivun vaihto
 * @param tabs sivut
 */
@Composable
fun WebBottomNav(
    selected: AppTab,
    onSelect: (AppTab) -> Unit,
    tabs: List<AppTab> = AppTab.entries.toList(),
    modifier: Modifier = Modifier,
) {
    val compactH = isCompactHeight()
    Row(
        modifier = modifier
            .fillMaxWidth()
            .background(R1Colors.BgSurface)
            .border(1.dp, R1Colors.Border, RoundedCornerShape(topStart = 18.dp, topEnd = 18.dp))
            .padding(horizontal = 8.dp, vertical = if (compactH) 2.dp else 8.dp),
        horizontalArrangement = Arrangement.SpaceEvenly,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        tabs.forEach { tab ->
            val active = tab == selected
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.Center,
                modifier = Modifier
                    .heightIn(min = if (compactH) 48.dp else 56.dp)
                    .weight(1f)
                    .clip(RoundedCornerShape(12.dp))
                    .clickable { onSelect(tab) }
                    .padding(horizontal = 6.dp, vertical = if (compactH) 4.dp else 8.dp),
            ) {
                Box(
                    modifier = Modifier
                        .height(3.dp)
                        .width(22.dp)
                        .clip(CircleShape)
                        .background(if (active) R1Colors.Primary else Color.Transparent),
                )
                Spacer(modifier = Modifier.height(5.dp))
                Text(
                    text = tab.label,
                    style = (if (isCompactWidth()) MaterialTheme.typography.labelMedium else MaterialTheme.typography.labelLarge).copy(
                        fontWeight = if (active) FontWeight.Bold else FontWeight.Medium,
                    ),
                    color = if (active) R1Colors.PrimaryText else R1Colors.TextMuted,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
}

/**
 * Selitysteksti, joka tabletilla näkyy sellaisenaan.
 *
 * Puhelimella (compact) teksti on tiiviin info-painikkeen takana ja avautuu
 * napautuksella, jotta mittarit ja kaaviot saavat tilan. Tietoa ei poisteta.
 *
 * @param text selitys
 * @param modifier asettelu
 * @param style tekstityyli
 * @param color tekstin väri
 */
@Composable
fun WebHintText(
    text: String,
    modifier: Modifier = Modifier,
    style: androidx.compose.ui.text.TextStyle = MaterialTheme.typography.bodySmall,
    color: Color = R1Colors.TextMuted,
) {
    if (!isDense()) {
        Text(text = text, style = style, color = color, modifier = modifier)
        return
    }
    var open by remember { mutableStateOf(false) }
    Column(modifier = modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier
                .heightIn(min = 40.dp)
                .clip(CircleShape)
                .clickable { open = !open }
                .padding(end = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            Box(modifier = Modifier.size(40.dp), contentAlignment = Alignment.Center) {
                Icon(
                    imageVector = Icons.Outlined.Info,
                    contentDescription = null,
                    tint = if (open) R1Colors.PrimaryText else R1Colors.TextMuted,
                    modifier = Modifier.size(22.dp),
                )
            }
            Text(
                text = if (open) "Piilota selite" else "Selite",
                style = MaterialTheme.typography.labelLarge,
                color = R1Colors.TextMuted,
            )
        }
        if (open) Text(text = text, style = style, color = color)
    }
}
