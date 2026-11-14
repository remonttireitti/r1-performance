package fi.remonttireitti.r1.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import androidx.compose.ui.window.Dialog
import fi.remonttireitti.r1.data.R1Project
import fi.remonttireitti.r1.data.supportsHeatingMode
import fi.remonttireitti.r1.measurement.Assessment
import fi.remonttireitti.r1.measurement.DeviceType
import fi.remonttireitti.r1.measurement.ElectricalSource
import fi.remonttireitti.r1.measurement.ManualSensorKey
import fi.remonttireitti.r1.measurement.ReliabilityNotice
import fi.remonttireitti.r1.ui.theme.R1Colors
import java.text.DecimalFormat
import java.text.DecimalFormatSymbols
import java.util.Locale

/**
 * Sovelluksen päänäkymät.
 *
 * Jokainen sivu sisältää vain oman aiheensa. Etusivulla ovat mittauspisteet
 * ja tallennusnapit, trendit, log p-h -kaavio, arvio ja diagnoosi, mittarit
 * sekä asetukset omilla sivullaan. Kaaviota ei ole.
 */
enum class AppTab(val label: String) {
    /** Etusivu: projektin mittauspisteet ja tallennuksen aloitus. */
    Live("LIVE"),

    /** Trendikaavio omana sivunaan. */
    Trends("TRENDIT"),

    /** Log p-h -kaavio omana sivunaan. */
    LogPh("LOG P-H"),

    /** Arvio ja diagnoosi omana sivunaan. */
    Assessment("ARVIO"),

    /** Laitteet ja anturit omana sivunaan. */
    Meters("LAITTEET"),

    /** Asetukset: mittaus, kylmäaine, raportit ja käyttäjä. */
    Settings("ASETUKSET"),
}

/**
 * Asetusten alinäkymät.
 *
 * Vastataan PC-sovelluksen asetusväliblehtiä. Tabletilla on lisänä kylmäaineen
 * ja raporttien näkymät, joita PC-sovelluksessa hoidetaan mittauksen yhteydessä.
 */
enum class SettingsTab(val label: String) {
    /** Mittausasetukset ja laskennan lähteet. */
    Measurement("MITTAUS"),

    /** Kylmäaineen määrä: vaaka, lisäykset ja talteenotot. */
    Charge("MÄÄRÄ"),

    /** Tyhjennys- ja tiiveyskoe. */
    Reports("RAPORTIT"),

    /** Käyttäjä ja laite. */
    User("KÄYTTÄJÄ"),
}

/**
 * Sovelluksen asennettu versio.
 *
 * Näytetään otsikossa, jotta käyttäjä näkee mikä versio on asennettu.
 *
 * @return versionumeron teksti
 */
@Composable
fun rememberAppVersion(): String {
    val context = LocalContext.current
    return remember(context) {
        try {
            val info = if (android.os.Build.VERSION.SDK_INT >= 33) {
                context.packageManager.getPackageInfo(
                    context.packageName,
                    android.content.pm.PackageManager.PackageInfoFlags.of(0L),
                )
            } else {
                @Suppress("DEPRECATION")
                context.packageManager.getPackageInfo(context.packageName, 0)
            }
            info.versionName ?: ""
        } catch (e: Exception) {
            ""
        }
    }
}

/**
 * Asetusten alinäkymien valikko.
 *
 * @param selected valittu alinäkymä
 * @param onSelect alinäkymän vaihto
 */
@Composable
fun SettingsTabStrip(selected: SettingsTab, onSelect: (SettingsTab) -> Unit) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(CircleShape)
            .background(R1Colors.BgSubtle)
            .padding(4.dp),
        horizontalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        SettingsTab.entries.forEach { entry ->
            val active = entry == selected
            Text(
                entry.label,
                style = MaterialTheme.typography.labelSmall.copy(
                    fontWeight = if (active) FontWeight.Bold else FontWeight.Medium,
                    letterSpacing = 0.05.em,
                ),
                color = if (active) R1Colors.PrimaryText else R1Colors.TextMuted,
                modifier = Modifier
                    .clip(CircleShape)
                    .background(if (active) R1Colors.BgSurface else Color.Transparent)
                    .clickable { onSelect(entry) }
                    .padding(horizontal = 14.dp, vertical = 9.dp),
            )
        }
    }
}

/** Välilehkipainike. */
@Composable
private fun TabButton(label: String, active: Boolean, onClick: () -> Unit) {
    val underline = if (active) R1Colors.Primary else Color.Transparent
    Column(
        modifier = Modifier
            .clip(RoundedCornerShape(8.dp))
            .background(if (active) R1Colors.BgSubtle else Color.Transparent)
            .clickable(onClick = onClick)
            .padding(horizontal = 16.dp, vertical = 10.dp),
    ) {
        // Alleviiva piirretään tekstin alle: se on yhtä leveä kuin teksti,
        // jotta välilehdet eivät vie koko rivin leveyttä.
        Text(
            label,
            style = MaterialTheme.typography.labelLarge,
            color = if (active) R1Colors.PrimaryText else R1Colors.TextMuted,
            fontWeight = if (active) FontWeight.SemiBold else FontWeight.Normal,
            modifier = Modifier.drawBehind {
                val thickness = 2.dp.toPx()
                drawRect(
                    color = underline,
                    topLeft = Offset(0f, size.height - thickness),
                    size = Size(size.width, thickness),
                )
            },
        )
    }
}

/**
 * Laskentatulokset.
 *
 * Samat rivit kuin PC-sovelluksessa: sähköteho, COP, tulistus, alijäähdytys,
 * höyrystyminen, lauhtuminen, massavirta ja kylmäteho.
 *
 * @param state sovelluksen tila
 * @param modifier asettelu
 */
@Composable
fun ResultsPanel(state: AppState, modifier: Modifier = Modifier) {
    val cop = state.cop
    // Sähköteho: mitattu tai käsinsyötetty. COP: kylmäaineen tilasta laskettu
    // arvo tai lämpötehosta laskettu arvo.
    val powerKw = state.effectivePowerKw
    val sideCop = if (state.heatingMode) state.condSideCop else state.sideCop
    val effectiveCop = cop?.cop ?: sideCop
    val rows = listOf(
        "Sähköteho" to (powerKw?.let { "${fiNumber(it, 2)} kW" } ?: "—"),
        "COP" to (effectiveCop?.let { fiNumber(it, 2) + if (cop == null) " (lämpötehosta)" else "" } ?: "—"),
        "Tulistus" to (cop?.superheatK?.let { "${fiNumber(it, 2)} K" } ?: "—"),
        "Alijäähdytys" to (cop?.subcoolingK?.let { "${fiNumber(it, 2)} K" } ?: "—"),
        "Höyrystyminen" to (cop?.evaporationTempC?.let { "${fiNumber(it, 2)} °C" } ?: "—"),
        "Lauhtuminen" to (cop?.condensingTempC?.let { "${fiNumber(it, 2)} °C" } ?: "—"),
        "Massavirta" to (cop?.massFlowKgS?.let { "${fiNumber(it, 4)} kg/s" } ?: "—"),
        "Kylmäteho" to (cop?.coolingCapacityKw?.let { "${fiNumber(it, 2)} kW" } ?: "—"),
        "Ilmapuolen teho" to (state.evapCapacityKw?.let { "${fiNumber(it, 2)} kW" } ?: "—"),
        "Ilmapuolen COP" to (state.sideCop?.let { fiNumber(it, 2) } ?: "—"),
        "Lauhdutinpuolen teho" to (state.condCapacityKw?.let { "${fiNumber(it, 2)} kW" } ?: "—"),
        "Lähestymislämpö höyrystin" to
            (state.analysis.approach.evaporatorK?.let { "${fiNumber(it, 1)} K" } ?: "—"),
        "Lähestymislämpö lauhdutin" to
            (state.analysis.approach.condenserK?.let { "${fiNumber(it, 1)} K" } ?: "—"),
        "Energiatasapainon poikkeama" to
            (state.analysis.balance.deviationPct?.let { "${fiNumber(it, 1)} %" } ?: "—"),
        "Energiatasapaino (kylmäaine / liuos)" to energyBalanceText(state),
        "Kylmäainemäärä" to chargeText(state),
    )

    WebCard(modifier = modifier) {
        WebSectionHead(
            kicker = "Laskenta",
            title = "Laskentatulokset",
            subtitle = state.evapCapacityMethod?.let { "Höyrystin: $it" }?.plus(
                state.condCapacityMethod?.let { " · Lauhdutin: $it" } ?: "",
            ),
        )
        Spacer(modifier = Modifier.height(8.dp))
        rows.forEach { (label, value) ->
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(vertical = 5.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    label,
                    style = MaterialTheme.typography.bodySmall,
                    color = R1Colors.TextMuted,
                    modifier = Modifier.weight(1.5f),
                )
                Text(
                    value,
                    style = MaterialTheme.typography.bodyMedium,
                    color = R1Colors.Text,
                    fontFamily = FontFamily.Monospace,
                    modifier = Modifier.weight(1f),
                    textAlign = androidx.compose.ui.text.style.TextAlign.End,
                )
            }
        }
        // Antureiden luotettavuus: Testo-lämpötiloilla tulos on yli 80 %.
        if (ReliabilityNotice.testoTemperatureConnected(state.channelRoles, state.sensors)) {
            Spacer(modifier = Modifier.height(10.dp))
            Text(
                ReliabilityNotice.TESTO,
                style = MaterialTheme.typography.bodySmall,
                color = R1Colors.TextMuted,
            )
        }
    }
}

/**
 * Energiatasapainon lämpötehot tulostusnäkymässä.
 *
 * Kylmäainepuolen ja liuospuolen lämpöteho rinnakkain, kuten PC-sovelluksessa.
 *
 * @param state sovelluksen tila
 */
private fun energyBalanceText(state: AppState): String {
    val balance = state.analysis.balance
    val refrigerant = balance.refrigerantKw
    val fluid = balance.fluidKw
    if (refrigerant == null || fluid == null) return "—"
    return "${fiNumber(refrigerant, 2)} kW / ${fiNumber(fluid, 2)} kW"
}

/**
 * Kylmäaineen määrän tila tulostusnäkymässä.
 *
 * @param state sovelluksen tila
 */
private fun chargeText(state: AppState): String = when {
    state.analysis.charge.undercharged -> "liian vähän"
    state.analysis.charge.overcharged -> "liikaa"
    else -> "—"
}

/**
 * Arvio ja diagnoosi.
 *
 * Samat arviot kuin PC-sovelluksessa: vakavuus, käsinarvot ja mittauksen
 * rajaukset. Analyysi tulee palvelimelta, jossa lasketaan samaan tapaan kuin
 * verkkokäyttöliittymässä.
 *
 * @param assessments arviot
 * @param source arvion lähde (palvelin tai oma pikakartoitus)
 * @param modifier asettelu
 */
@Composable
fun DiagnosticsPanel(
    assessments: List<Assessment>,
    source: String = "",
    modifier: Modifier = Modifier,
) {
    Column(modifier = modifier) {
        WebSectionHead(
            kicker = "Arvio",
            title = "Arvio ja diagnoosi",
            subtitle = "Suuntaa antava · ei valmistajan säätö- tai täyttöohje",
        )
        if (source.isNotBlank()) {
            Spacer(modifier = Modifier.height(4.dp))
            Text(
                source,
                style = MaterialTheme.typography.labelSmall,
                color = R1Colors.TextMuted,
            )
        }
        Spacer(modifier = Modifier.height(10.dp))
        assessments.forEach { assessment ->
            val accent = parseHex(assessment.accent)
            // Havainto näytetään verkkosivun tapaan: kortti, jonka vasemmalla
            // reunalla on havainnon tason väri.
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(bottom = 8.dp)
                    .clip(WebCardShape)
                    .background(R1Colors.BgSurface)
                    .border(1.dp, R1Colors.Border, WebCardShape),
            ) {
                Box(
                    modifier = Modifier
                        .width(5.dp)
                        .height(112.dp)
                        .background(accent),
                )
                Column(modifier = Modifier.padding(12.dp)) {
                    Text(
                        assessment.severity,
                        style = MaterialTheme.typography.labelSmall,
                        color = accent,
                    )
                    if (assessment.problemKind.isNotBlank()) {
                        Text(
                            assessment.problemKind,
                            style = MaterialTheme.typography.labelSmall,
                            color = R1Colors.TextMuted,
                        )
                    }
                    Spacer(modifier = Modifier.height(2.dp))
                    Text(
                        assessment.title,
                        style = MaterialTheme.typography.titleSmall,
                        color = R1Colors.Text,
                    )
                    Spacer(modifier = Modifier.height(3.dp))
                    Text(
                        assessment.explanation,
                        style = MaterialTheme.typography.bodySmall,
                        color = R1Colors.TextMuted,
                    )
                }
            }
        }
    }
}

/**
 * Muuntaa heksavärin Compose-väriksi.
 *
 * Varaväri luetaan aktiivisesta paletista, joten se toimii sekä vaaleassa
 * että tummassa teemassa.
 *
 * @param hex heksaväri, esimerkiksi "#D3A176"
 */
@Composable
fun parseHex(hex: String): Color = try {
    Color(android.graphics.Color.parseColor(hex))
} catch (error: IllegalArgumentException) {
    R1Colors.TextMuted
}

/**
 * Muotoilee luvun suomalaisella tavalla (pilkku desimaalierottimena).
 *
 * Nolla desimaalia ei tuota desimaalipilkua, joten luvut näkyvät "0"
 * eivätkä "0." -muodossa.
 *
 * @param value arvo
 * @param digits desimaalit
 */
fun fiNumber(value: Double, digits: Int): String {
    val symbols = DecimalFormatSymbols(Locale("fi", "FI"))
    val pattern = if (digits <= 0) "0" else "0." + "0".repeat(digits)
    val format = DecimalFormat(pattern, symbols)
    return format.format(value)
}
