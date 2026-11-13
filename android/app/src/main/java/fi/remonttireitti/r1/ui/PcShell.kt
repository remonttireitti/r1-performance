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
 * Jokainen sivu sisältää vain oman aiheensa: mittaus, piirikaavio,
 * laskentatulokset, trendi, diagnoosi ja asetukset. Pieni näyttö ei mahdu
 * samaan ruutuun kuin kaikki näyt, joten ne on jaettu omiksi sivukseen.
 */
enum class AppTab(val label: String) {
    /** Mittaus: mittausnapit, projekti ja käsinsyöttö. */
    Measurement("MITTAUS"),

    /** Piirikaavio omana sivunaan, jaettuna piireittäin. */
    Schematic("KAAVIO"),

    /** Laskentatulokset omana sivunaan. */
    Results("LASKENNAT"),

    /** Trendikaavio omana sivunaan. */
    Trend("TRENDI"),

    /** Arvio ja diagnoosi omana sivunaan. */
    Diagnostics("DIAGNOSOOSI"),

    /** Asetukset: yhteydet, anturit, mittaus ja käyttäjä. */
    Settings("ASETUKSET"),
}

/**
 * Asetusten alinäkymät.
 *
 * Vastataan PC-sovelluksen asetusvälilehtiä. Tabletilla on lisänä kylmäaineen
 * ja raporttien näkymät, joita PC-sovelluksessa hoidetaan mittauksen yhteydessä.
 */
enum class SettingsTab(val label: String) {
    /** Testo, sähkömittaus ja pilvisynkki. */
    Connections("YHTEYDET"),

    /** Anturikanavat ja niiden roolit. */
    Sensors("ANTURIT"),

    /** Mittausasetukset ja laskennan lähteet. */
    Measurement("MITTAUS"),

    /** Kylmäaineen määrä. */
    Charge("KYLMÄAINE"),

    /** Tyhjennys- ja tiiveyskoe. */
    Reports("RAPORTIT"),

    /** Käyttäjä ja laite. */
    User("KÄYTTÄJÄ"),
}

/**
 * Yläreuna: logo, nimet, mittausprojekti ja tilanapit.
 *
 * Näyttää saman rakenteen kuin PC-sovelluksen yläreuna: vasemmalla logo ja
 * sovelluksen nimi, keskellä mittausprojekti, oikealla tallennus-, Testo-,
 * sähkö- ja pilvitilan napit.
 *
 * @param state sovelluksen tila
 * @param onSelectProject mittausprojektin valinta
 * @param onToggleRecording tallennuksen aloitus tai lopetus
 * @param onHeatingModeChange lämmitystoiminnon valinta
 */
@Composable
fun PcHeader(
    state: AppState,
    onSelectProject: (String?) -> Unit = {},
    onToggleRecording: () -> Unit = {},
    onHeatingModeChange: (Boolean) -> Unit = {},
    expanded: Boolean = true,
    onToggleExpanded: () -> Unit = {},
    statusExpanded: Boolean = true,
    onToggleStatus: () -> Unit = {},
) {
    val version = rememberAppVersion()
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .background(R1Colors.Header)
            .padding(horizontal = 16.dp, vertical = 10.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(
                modifier = Modifier
                    .size(34.dp)
                    .clip(RoundedCornerShape(8.dp))
                    .background(R1Colors.Primary),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    "R1",
                    style = MaterialTheme.typography.labelSmall,
                    color = Color.White,
                    fontWeight = FontWeight.Bold,
                )
            }
            Spacer(modifier = Modifier.width(10.dp))
            Column {
                Text(
                    "R1 MITTARI",
                    style = MaterialTheme.typography.titleMedium,
                    color = R1Colors.HeaderText,
                )
                Text(
                    "MITTAUSASEMA / $version",
                    style = MaterialTheme.typography.labelSmall,
                    color = R1Colors.HeaderSub,
                )
            }

            Spacer(modifier = Modifier.weight(1f))

            // Yläreunan rivi (projekti ja tilapainikkeet) voidaan piilottaa,
            // jotta kaavio saa enemmän tilaa.
            HeaderToggle(
                label = if (expanded) "VALIKKO ▲" else "VALIKKO ▼",
                onClick = onToggleExpanded,
            )
            Spacer(modifier = Modifier.width(6.dp))
            HeaderToggle(
                label = if (statusExpanded) "TILA ▲" else "TILA ▼",
                onClick = onToggleStatus,
            )
        }

        if (expanded) {
            Spacer(modifier = Modifier.height(10.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                // Mittausprojekti: sama valinta kuin PC-sovelluksen yläreunassa.
                ProjectSelector(
                    projects = state.projects,
                    selectedId = state.projectId,
                    onSelect = onSelectProject,
                )
                Spacer(modifier = Modifier.width(10.dp))

                // Tallennuksen tila: painallus aloittaa tai lopettaa tallennuksen.
                HeaderChip(
                    label = "Tallennus",
                    detail = if (state.recordingActive) "käynnissä" else "ei käynnissä",
                    ok = state.recordingActive,
                    onClick = onToggleRecording,
                )
                Spacer(modifier = Modifier.width(6.dp))

                // Lämmitystoiminto vain ilmalämpöpumpuissa, kuten PC-sovelluksessa.
                if (state.projects.firstOrNull { it.id == state.projectId }?.supportsHeatingMode() == true) {
                    HeaderChip(
                        label = "Toiminto",
                        detail = if (state.heatingMode) "lämmitys" else "jäähdytys",
                        ok = state.heatingMode,
                        onClick = { onHeatingModeChange(!state.heatingMode) },
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                }

                HeaderChip(
                    label = "Testo",
                    detail = state.testoStatusText,
                    ok = state.testoConnected,
                )
                Spacer(modifier = Modifier.width(6.dp))
                HeaderChip(
                    label = "Sähkö",
                    detail = if (state.powerConnected) "kytketty" else "ei yhteyttä",
                    ok = state.powerConnected,
                )
                Spacer(modifier = Modifier.width(6.dp))
                HeaderChip(
                    label = "Pilvi",
                    detail = if (state.cloudConnected) "yhteydessä" else "ei yhteyttä",
                    ok = state.cloudConnected,
                )
            }
        }
    }
}

/**
 * Yläreunan piilotuspainike.
 *
 * @param label painikkeen teksti
 * @param onClick painallus
 */
@Composable
private fun HeaderToggle(label: String, onClick: () -> Unit) {
    Text(
        label,
        style = MaterialTheme.typography.labelSmall,
        color = R1Colors.HeaderText,
        fontWeight = FontWeight.SemiBold,
        modifier = Modifier
            .clip(RoundedCornerShape(8.dp))
            .background(R1Colors.HeaderSurface)
            .border(1.dp, R1Colors.Border, RoundedCornerShape(8.dp))
            .clickable(onClick = onClick)
            .padding(horizontal = 10.dp, vertical = 8.dp),
    )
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

/** Yläreunan tilanappi (Testo, sähkö, pilvi, tallennus). */
@Composable
private fun HeaderChip(
    label: String,
    detail: String,
    ok: Boolean,
    onClick: (() -> Unit)? = null,
) {
    Column(
        modifier = Modifier
            .clip(RoundedCornerShape(8.dp))
            .background(R1Colors.HeaderSurface)
            .border(1.dp, R1Colors.Border, RoundedCornerShape(8.dp))
            .then(if (onClick != null) Modifier.clickable { onClick() } else Modifier)
            .padding(horizontal = 10.dp, vertical = 5.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Text(
            label,
            style = MaterialTheme.typography.labelSmall,
            color = if (ok) R1Colors.PrimaryText else R1Colors.HeaderSub,
            fontWeight = FontWeight.SemiBold,
        )
        Text(
            detail,
            style = MaterialTheme.typography.labelSmall,
            color = R1Colors.HeaderSub,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

/**
 * Mittausprojektin valinta yläreunassa.
 *
 * Sama paikka kuin PC-sovelluksessa: valinta on aina näkyvissä, eikä mittaus
 * mene väärään projektiin.
 *
 * @param projects käyttäjän mittausprojektit
 * @param selectedId valittu projekti
 * @param onSelect valinnan vaihto
 */
@Composable
private fun ProjectSelector(
    projects: List<R1Project>,
    selectedId: String?,
    onSelect: (String?) -> Unit,
) {
    var open by remember { mutableStateOf(false) }
    val selected = projects.firstOrNull { it.id == selectedId }
    Box {
        Column(
            modifier = Modifier
                .clip(RoundedCornerShape(8.dp))
                .background(R1Colors.HeaderSurface)
                .border(1.dp, R1Colors.Border, RoundedCornerShape(8.dp))
                .clickable { open = true }
                .padding(horizontal = 12.dp, vertical = 5.dp),
        ) {
            Text(
                "MITTAUS / PROJEKTI",
                style = MaterialTheme.typography.labelSmall,
                color = R1Colors.HeaderSub,
            )
            Text(
                selected?.name ?: "Ei mittausprojektia",
                style = MaterialTheme.typography.labelLarge,
                color = R1Colors.HeaderText,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        DropdownMenu(expanded = open, onDismissRequest = { open = false }) {
            if (projects.isEmpty()) {
                DropdownMenuItem(
                    text = { Text("Ei avoimia mittausprojekteja") },
                    onClick = { open = false },
                )
            }
            projects.forEach { project ->
                DropdownMenuItem(
                    text = { Text(project.name) },
                    onClick = {
                        onSelect(project.id)
                        open = false
                    },
                )
            }
        }
    }
}

/**
 * Päänäkymän välilehdet.
 *
 * @param selected valittu välilehti
 * @param onSelect välilehden vaihto
 */
@Composable
fun PcTabStrip(selected: AppTab, onSelect: (AppTab) -> Unit) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .background(R1Colors.BgSurface)
            // Pystysuunnassa välilehdet eivät mahdu leveydelle, joten rivi
            // vieritetään tarvittaessa.
            .horizontalScroll(rememberScrollState()),
    ) {
        AppTab.entries.forEach { entry ->
            TabButton(
                label = entry.label,
                active = entry == selected,
                onClick = { onSelect(entry) },
            )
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
            .clip(RoundedCornerShape(10.dp))
            .background(R1Colors.BgSurface)
            .border(1.dp, R1Colors.Border, RoundedCornerShape(10.dp))
            .padding(4.dp),
        horizontalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        SettingsTab.entries.forEach { entry ->
            TabButton(
                label = entry.label,
                active = entry == selected,
                onClick = { onSelect(entry) },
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
 * Alareuna: mittauksen tila ja kello.
 *
 * @param state sovelluksen tila
 */
@Composable
fun PcStatusBar(state: AppState) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .background(R1Colors.BgSurface)
            .border(1.dp, R1Colors.Border, RoundedCornerShape(0.dp))
            .padding(horizontal = 16.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            if (state.measuring) "Mittaus käynnissä" else "Ei mittausta",
            style = MaterialTheme.typography.bodySmall,
            color = if (state.measuring) R1Colors.PrimaryText else R1Colors.TextMuted,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f),
        )
        // Kertoo, jakaako laite tietoja juuri nyt.
        val sharing = state.shareStatusText.startsWith("Jakaa")
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.padding(end = 14.dp),
        ) {
            Box(
                modifier = Modifier
                    .size(8.dp)
                    .clip(RoundedCornerShape(4.dp))
                    .background(if (sharing) R1Colors.Success else R1Colors.Border),
            )
            Spacer(modifier = Modifier.width(6.dp))
            Text(
                state.shareStatusText,
                style = MaterialTheme.typography.labelSmall,
                color = if (sharing) R1Colors.Success else R1Colors.TextMuted,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        Text(
            state.clockText,
            style = MaterialTheme.typography.labelSmall,
            color = R1Colors.HeaderSub,
            fontFamily = FontFamily.Monospace,
        )
    }
}

/**
 * Piirikaavio.
 *
 * Vaalea "paperi" -alue, kuten PC-sovelluksessa.
 *
 * @param state sovelluksen tila
 * @param modifier asettelu
 * @param scope näytettävä piiri
 * @param fill täyttääkö kaavio koko alueen
 * @param onProbeTap käsinsyötön avaus painetusta
 */
@Composable
fun SchematicPanel(
    state: AppState,
    modifier: Modifier = Modifier,
    scope: SchematicScope = SchematicScope.All,
    fill: Boolean = false,
    portrait: Boolean = false,
    onProbeTap: (ManualSensorKey) -> Unit = {},
    onElectricalTap: () -> Unit = {},
) {
    var fullscreen by remember { mutableStateOf(false) }
    Card(
        shape = RoundedCornerShape(10.dp),
        colors = CardDefaults.cardColors(containerColor = R1Colors.Paper),
        border = BorderStroke(1.dp, R1Colors.PaperBorder),
        modifier = modifier,
    ) {
        Column(modifier = Modifier.padding(8.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.End,
            ) {
                TextButton(onClick = { fullscreen = true }) {
                    Text("KAAVIO KOKONAISUUDESSA", color = R1Colors.Ink, style = MaterialTheme.typography.labelSmall)
                }
            }
            CircuitSchematic(
                input = schematicInput(state),
                fill = fill,
                scope = scope,
                portrait = portrait,
                showZoomControls = fill,
                onProbeTap = onProbeTap,
                onElectricalTap = onElectricalTap,
            )
        }
    }
    // Kaavio kokonaissuudessa: koko näyttö kaavioon, sulku oikeassa yläkulmassa.
    if (fullscreen) {
        Dialog(onDismissRequest = { fullscreen = false }) {
            Surface(color = R1Colors.Paper, modifier = Modifier.fillMaxSize()) {
                Column(modifier = Modifier.padding(8.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.End,
                    ) {
                        TextButton(onClick = { fullscreen = false }) {
                            Text("SULJE", color = R1Colors.Ink, style = MaterialTheme.typography.labelSmall)
                        }
                    }
                    CircuitSchematic(input = schematicInput(state), fill = true, onProbeTap = onProbeTap, onElectricalTap = onElectricalTap)
                }
            }
        }
    }
}

/**
 * Kaavonäkymän suomenkielinen nimi.
 *
 * @return näkymän nimi välilehden painikkeessa
 */
fun SchematicScope.label(): String = when (this) {
    SchematicScope.Refrigerant -> "KYLMÄAINE"
    SchematicScope.Heating -> "LÄMMITYS"
    SchematicScope.Collection -> "KERUU"
    SchematicScope.All -> "KOKO LAITE"
}

/**
 * Kaavion piirikohtainen valikko.
 *
 * Kaavio piirretään yhdellä kertaa joko kylmäainepiirinä tai yhtenä
 * hydronisena piirinä, jotta se täyttää koko sivun selvästi.
 *
 * @param selected valittu näkymä
 * @param scopes näytettävät näkymät laitetyypin mukaan
 * @param onSelect näkymän vaihto
 */
@Composable
fun SchematicScopeStrip(
    selected: SchematicScope,
    scopes: List<SchematicScope>,
    onSelect: (SchematicScope) -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(10.dp))
            .background(R1Colors.BgSurface)
            .border(1.dp, R1Colors.Border, RoundedCornerShape(10.dp))
            .padding(4.dp),
        horizontalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        scopes.forEach { entry ->
            ScopeButton(
                label = entry.label(),
                active = entry == selected,
                onClick = { onSelect(entry) },
            )
        }
    }
}

/** Piirikohtaisen valikon painike. */
@Composable
private fun ScopeButton(label: String, active: Boolean, onClick: () -> Unit) {
    val underline = if (active) R1Colors.Primary else Color.Transparent
    Column(
        modifier = Modifier
            .clip(RoundedCornerShape(8.dp))
            .background(if (active) R1Colors.BgSubtle else Color.Transparent)
            .clickable(onClick = onClick)
            .padding(horizontal = 14.dp, vertical = 8.dp),
    ) {
        // Alleviiva piirretään tekstin alle: se on yhtä leveä kuin teksti,
        // jotta napit eivät vie koko rivin leveyttä.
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
 * Piirikaavion syötteet sovelluksen tilasta.
 *
 * @param state sovelluksen tila
 */
fun schematicInput(state: AppState): SchematicInput {
    // Kaavio näyttää myös käsin syötetyt arvot: ne täydentävät antureita.
    val sensors = state.effectiveSensors
    // Antureista tulleet arvot erotetaan käsinarvoista: kun anturilta ei
    // tule lukemaa, tunniste avaa käsinsyötön painalluksella.
    val raw = state.sensors
    val cop = state.cop
    // Liousten lämpötilat näkyvät kaavion puolipaneeleissa, joten ne eivät
    // ole enää erillisiä anturitunnisteita.
    val probes = listOf(
        SchematicProbe("IMUPAINE", null, SchematicAnchor.SUCTION, ManualSensorKey.LowPressure, raw.pLowBarG != null),
        SchematicProbe("IMUPUTKI", sensors.tSuctionC, SchematicAnchor.SUCTION, ManualSensorKey.Suction, raw.tSuctionC != null),
        SchematicProbe("KUUMAKAASU", sensors.tDischargeC, SchematicAnchor.DISCHARGE, ManualSensorKey.Discharge, raw.tDischargeC != null),
        SchematicProbe("NESTELINJA", sensors.tLiquidC, SchematicAnchor.LIQUID, ManualSensorKey.Liquid, raw.tLiquidC != null),
        SchematicProbe("TXV JÄLKEEN", sensors.tExpansionOutC, SchematicAnchor.EXPANSION_OUT, ManualSensorKey.ExpansionOut, raw.tExpansionOutC != null),
    )
    // Piirit (lämmitys, keruu) päätetään projektin laitetyypistä.
    val equipment = state.projects.firstOrNull { it.id == state.projectId }?.equipmentType
    // Höyrystinpuolen väliaine: maalämpöpumpulla se on keruuliuos, muuten
    // ilma tai vesi laitteen mukaan.
    val evapSide = when {
        equipment == "ground_source_hp" -> "brine"
        state.deviceType == DeviceType.WaterToWater -> "water"
        else -> "air"
    }
    val evapAir = evapSide == "air"
    // Sähköteho lasketaan aina, kun se on saatavilla: mitattu arvo tai
    // käsinsyötetty teho. Sähkötehoa ei ole lainkaan: laatikko avaa
    // käsinsyötön painalluksella.
    val powerKw = state.effectivePowerKw
    val electricalMissing = powerKw == null
    // COP: kylmäaineen tilasta laskettu arvo tai lämpötehosta laskettu arvo.
    val sideCop = if (state.heatingMode) state.condSideCop else state.sideCop
    val effectiveCop = cop?.cop ?: sideCop
    return SchematicInput(
        fluid = state.refrigerant,
        lowPressureBarG = sensors.pLowBarG,
        highPressureBarG = sensors.pHighBarG,
        electricalPowerW = powerKw?.times(1000.0),
        cop = effectiveCop,
        coolingKw = cop?.coolingCapacityKw,
        heatingKw = state.condCapacityKw,
        probes = probes,
        saturationAtGauge = state.saturationAtGauge,
        // Kylmäaineen lämpötilat lasketaan paineista: ne ovat kaavion
        // referenssiarvoja, joiden yläpuolella näkyy tulistus ja alijäähdytys.
        evaporationTempC = cop?.evaporationTempC,
        condensingTempC = cop?.condensingTempC,
        superheatK = cop?.superheatK,
        subcoolingK = cop?.subcoolingK,
        evapSide = evapSide,
        // Piirit (lämmitys, keruu) päätetään projektin laitetyypistä.
        equipmentType = equipment,
        condSide = "water",
        electricalCurrentA = sensors.electricalCurrentA,
        electricalPhaseEstimate = state.electricalSource == ElectricalSource.Testo &&
            state.supplyPhase.usesThreeMeters,
        evapPanel = SchematicSidePanel(
            medium = evapSide,
            inValue = if (evapAir) sensors.evapAirInC else sensors.evapInC,
            outValue = if (evapAir) sensors.evapAirOutC else sensors.evapOutC,
            coilValue = sensors.evapCoilC ?: sensors.tCoilC,
            flowValue = if (evapAir) sensors.evapAirFlowM3h else sensors.evapWaterFlowLpm,
            flowUnit = if (evapAir) "m³/h" else "l/min",
            flowCaption = if (evapAir) "ILMAMÄÄRÄ" else "VIRTAAMA",
        ),
        condPanel = SchematicSidePanel(
            medium = "water",
            inValue = sensors.condInC,
            outValue = sensors.condOutC,
            coilValue = sensors.condCoilC,
            flowValue = sensors.condWaterFlowLpm,
            flowUnit = "l/min",
            flowCaption = "VIRTAAMA",
        ),
        heatingMode = state.heatingMode,
        electricalMissing = electricalMissing,
    )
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

    Card(
        shape = RoundedCornerShape(10.dp),
        colors = CardDefaults.cardColors(containerColor = R1Colors.BgSurface),
        border = BorderStroke(1.dp, R1Colors.Border),
        modifier = modifier,
    ) {
        Column(modifier = Modifier.padding(12.dp)) {
            Text(
                "LASKENTATULOKSET",
                style = MaterialTheme.typography.labelLarge,
                color = R1Colors.Text,
            )
            val methods = listOfNotNull(
                state.evapCapacityMethod?.let { "Höyrystin: $it" },
                state.condCapacityMethod?.let { "Lauhdutin: $it" },
            )
            if (methods.isNotEmpty()) {
                Spacer(modifier = Modifier.height(4.dp))
                Text(
                    methods.joinToString(" · "),
                    style = MaterialTheme.typography.labelSmall,
                    color = R1Colors.TextSubtle,
                )
            }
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
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                "ARVIO / DIAGNOOSI",
                style = MaterialTheme.typography.labelLarge,
                color = R1Colors.Text,
            )
            Spacer(modifier = Modifier.weight(1f))
            Text(
                "Suuntaa antava · ei valmistajan säätö- tai täyttöohje",
                style = MaterialTheme.typography.labelSmall,
                color = R1Colors.HeaderSub,
            )
        }
        if (source.isNotBlank()) {
            Spacer(modifier = Modifier.height(4.dp))
            Text(
                source,
                style = MaterialTheme.typography.labelSmall,
                color = R1Colors.HeaderSub,
            )
        }
        Spacer(modifier = Modifier.height(8.dp))
        assessments.forEach { assessment ->
            Card(
                shape = RoundedCornerShape(8.dp),
                colors = CardDefaults.cardColors(containerColor = R1Colors.BgSurface),
                border = BorderStroke(3.dp, parseHex(assessment.accent)),
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(bottom = 8.dp),
            ) {
                Column(modifier = Modifier.padding(10.dp)) {
                    Text(
                        assessment.severity,
                        style = MaterialTheme.typography.labelSmall,
                        color = parseHex(assessment.accent),
                    )
                    if (assessment.problemKind.isNotBlank()) {
                        Text(
                            assessment.problemKind,
                            style = MaterialTheme.typography.labelSmall,
                            color = R1Colors.HeaderSub,
                        )
                    }
                    Spacer(modifier = Modifier.height(2.dp))
                    Text(
                        assessment.title,
                        style = MaterialTheme.typography.bodyMedium,
                        color = R1Colors.Text,
                        fontWeight = FontWeight.SemiBold,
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
 * @param hex heksaväri, esimerkiksi "#D3A176"
 */
fun parseHex(hex: String): Color = try {
    Color(android.graphics.Color.parseColor(hex))
} catch (error: IllegalArgumentException) {
    R1Colors.TextMuted
}

/**
 * Muotoilee luvun suomalaisella tavalla (pilkku desimaalierottimena).
 *
 * @param value arvo
 * @param digits desimaalit
 */
fun fiNumber(value: Double, digits: Int): String {
    val symbols = DecimalFormatSymbols(Locale("fi", "FI"))
    val format = DecimalFormat("0." + "0".repeat(digits), symbols)
    return format.format(value)
}
