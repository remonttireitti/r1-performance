package fi.remonttireitti.r1.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.unit.dp
import fi.remonttireitti.r1.measurement.ManualSensorKey
import fi.remonttireitti.r1.schematic.HydronicAnchored
import fi.remonttireitti.r1.schematic.HydronicAnchoredCanvas
import fi.remonttireitti.r1.schematic.HydronicDrawing
import fi.remonttireitti.r1.schematic.HydronicLayoutInput
import fi.remonttireitti.r1.schematic.HydronicOptions
import fi.remonttireitti.r1.schematic.HydronicPoint
import fi.remonttireitti.r1.ui.theme.R1Colors
import java.util.Locale
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin

/**
 * Piirikaavion anturitunnisteen kiinnityskohta.
 */
enum class SchematicAnchor {
    /** Höyrystin. */
    EVAPORATOR,

    /** Lauhdutin. */
    CONDENSER,

    /** Imukaasu (kompressorin ja höyrystimen välissä). */
    SUCTION,

    /** Kuumakaasu (kompressorin ja lauhduttimen välissä). */
    DISCHARGE,

    /** Nestelinja (paisuntaventtiilin jälkeen). */
    LIQUID,

    /** Kompressori. */
    COMPRESSOR,

    /** Paisuntaventtiilin jälkeen (nestelinja höyrystimen puolella). */
    EXPANSION_OUT,
}

/**
 * Yksi anturitunniste piirikaaviossa.
 *
 * @param label tunnisteen nimi
 * @param value mitattu arvo (null = ei mitattu)
 * @param anchor mihin kohtaan tunniste kiinnitetään
 * @param manualKey käsinsyöttöön liittyvä mittauspiste
 * @param measured onko anturilta tullut lukema
 */
data class SchematicProbe(
    val label: String,
    val value: Double?,
    val anchor: SchematicAnchor,
    /** Mittauspiste, johon tunnisteen arvo syötetään käsin. */
    val manualKey: ManualSensorKey? = null,
    /** Onko anturilta tullut lukema (jos ei, tunniste avaa käsinsyötön). */
    val measured: Boolean = true,
)

/**
 * Lämmönvaihtimen puolen mittausarvot.
 *
 * @param medium väliaine (water, glycol, brine, air)
 * @param inValue tulo (lämpötila)
 * @param outValue lähtö (lämpötila)
 * @param coilValue kennon lämpötila
 * @param flowValue virtaama
 * @param flowUnit virtaaman yksikkö
 * @param flowCaption virtaaman otsikko
 */
data class SchematicSidePanel(
    val medium: String,
    val inValue: Double?,
    val outValue: Double?,
    val coilValue: Double? = null,
    val flowValue: Double? = null,
    val flowUnit: String = "l/min",
    val flowCaption: String = "VIRTAAMA",
)

/**
 * Piirikaavion syötteet.
 *
 * @param fluid kylmäaine
 * @param lowPressureBarG matalapaine (bar(g))
 * @param highPressureBarG korkeapaine (bar(g))
 * @param electricalPowerW sähköteho (W)
 * @param cop laskettu COP
 * @param coolingKw jäähdytysteho (kW)
 * @param heatingKw lämpöteho (kW)
 * @param probes anturitunnisteet
 * @param saturationAtGauge kyllästyslämpö paineelle (bar(g), high = lauhdutus)
 */
data class SchematicInput(
    val fluid: String = "R410A",
    val lowPressureBarG: Double? = null,
    val highPressureBarG: Double? = null,
    val electricalPowerW: Double? = null,
    val cop: Double? = null,
    val coolingKw: Double? = null,
    val heatingKw: Double? = null,
    val probes: List<SchematicProbe> = emptyList(),
    val saturationAtGauge: ((barGauge: Double, high: Boolean) -> Double?)? = null,
    /** Höyrystinpuolen väliaine (water, glycol, brine, air). */
    val evapSide: String = "air",
    /** Laitetyyppi: piirit päätetään sen mukaan kuten verkkokäyttöliittymässä. */
    val equipmentType: String? = null,
    /** Lauhdutinpuolen väliaine (water, glycol, brine, air). */
    val condSide: String = "water",
    /** Mitattu vaihtovirtavirta (A). */
    val electricalCurrentA: Double? = null,
    /** Onko kokonaisteho arvioitu yhdestä mitatusta vaiheesta. */
    val electricalPhaseEstimate: Boolean = false,
    /** Höyrystinpuolen mittausarvot (liouksen lämpötilat ja virtaama). */
    val evapPanel: SchematicSidePanel? = null,
    /** Lauhdutinpuolen mittausarvot (liouksen lämpötilat ja virtaama). */
    val condPanel: SchematicSidePanel? = null,
    /**
     * Laskettu kyllästyslämpötila imupaineesta (°C).
     *
     * Tämä on kylmäaineen lämpötila höyrystimen puolella: imukaasun lämpötila
     * lasketaan paineesta eikä sitä mitata putkesta.
     */
    val evaporationTempC: Double? = null,
    /** Laskettu lauhdumislämpötila korkeapaineesta (°C). */
    val condensingTempC: Double? = null,
    /** Tulistus: mitattu imuputken lämpötila miinus kyllästyslämpötila (K). */
    val superheatK: Double? = null,
    /** Alijäähdytys: lauhdumislämpötila miinus mitattu nestelinjan lämpötila (K). */
    val subcoolingK: Double? = null,
    /**
     * Mitataanko lämmitystoimintoa.
     *
     * Lämmityksessä hyödyllinen lämpöteho mitataan lauhduttimen puolelta,
     * koska sieltä lämpö siirtyy lämmitysverkkoon.
     */
    val heatingMode: Boolean = false,
    /** Onko sähkötehoa mitattu: jos ei, sähkölaatikko avaa käsinsyötön. */
    val electricalMissing: Boolean = false,
)

/**
 * Piirikaavion näkymä.
 *
 * Näkymä määrää, mitkä piirit kaaviossa näkyvät. Kylmäainepiiri sisältää
 * myös mittarit, anturitunnisteet ja sähkölaatikon.
 */
enum class SchematicScope {
    /** Kylmäainepiiri: mittarit, kompressori, höyrystin, lauhdutin, paisuntaventtiili, sähkömittari. */
    Refrigerant,

    /** Lämmityspiiri: lauhduttimen vesipuolen kierto. */
    Heating,

    /** Keruupiiri: höyrystimen puolen kierto. */
    Collection,

    /** Koko laite yhtenä näkymänä (nykyinen toiminta). */
    All,
}

/**
 * Piirikaavion näkymän sisältö ja rajat.
 *
 * @param minX näkymän vasen reuna kaavion koordinaateissa
 * @param maxX näkymän oikea reuna kaavion koordinaateissa
 * @param height näkymän korkeus kaavion koordinaateissa
 * @param anchored lämmitys- ja keruupiirin piirustus (null = piirejä ei ole)
 * @param showRefrigerant piirretäänkö kylmäainepiiri
 */
data class SchematicScene(
    val minX: Double,
    val maxX: Double,
    val height: Double,
    val anchored: HydronicDrawing?,
    val showRefrigerant: Boolean,
)

/**
 * Piirikaavion näkymä kaavion arvojen perusteella.
 *
 * Lämmitys- ja kerunäkymä rajautuvat piirin omaan alueeseen. Jos laitetyyppi
 * ei mahdu kyseiseen piiriin, näkymäksi tulee koko laite.
 *
 * @param input kaavion arvot
 * @param scope näkymä
 * @return näkymän sisältö ja rajat
 */
fun schematicScene(input: SchematicInput, scope: SchematicScope): SchematicScene {
    val (heating, collection) = HydronicAnchored.policy(input.equipmentType)
    return when (scope) {
        SchematicScope.Refrigerant -> SchematicScene(
            minX = 0.0,
            maxX = RefrigerantWidth,
            height = RefrigerantHeight,
            anchored = null,
            showRefrigerant = true,
        )
        SchematicScope.Heating -> if (heating) {
            input.hydronicScene(heating = true, collection = false)
        } else {
            input.allScene()
        }
        SchematicScope.Collection -> if (collection) {
            input.hydronicScene(heating = false, collection = true)
        } else {
            input.allScene()
        }
        SchematicScope.All -> input.allScene()
    }
}

/**
 * Koko laitteen näkymä: kylmäainepiiri ja hydroniset piirit yhdessä.
 *
 * @return näkymän sisältö ja rajat
 */
private fun SchematicInput.allScene(): SchematicScene {
    val anchored = anchoredHydronic()
    // Lämmitys- ja keruupiiri voi ulottua kylmäpiirin ohi, joten kaavion
    // leveys lasketaan koko sisällön mukaan kuten PC-sovelluksessa.
    val minX = min(0.0, anchored?.minX ?: 0.0)
    val maxX = max(RefrigerantWidth, anchored?.maxX ?: 0.0)
    val height = max(RefrigerantHeight, (anchored?.maxY ?: 0.0) + HydronicBottomMargin)
    return SchematicScene(minX, maxX, height, anchored, showRefrigerant = true)
}

/**
 * Yhden hydronisen piirin näkymä: rajaus piirin oman alueen mukaan.
 *
 * @param heating lämmityspiiri
 * @param collection keruupiiri
 * @return näkymän sisältö ja rajat
 */
private fun SchematicInput.hydronicScene(heating: Boolean, collection: Boolean): SchematicScene {
    val drawing = hydronicDrawing(heating, collection) ?: return allScene()
    return SchematicScene(
        minX = drawing.minX,
        maxX = drawing.maxX,
        height = drawing.maxY + SceneMargin,
        anchored = drawing,
        showRefrigerant = false,
    )
}

/**
 * Kylmäpiirin piirikaavio.
 *
 * Sama vektoriporttaus kuin R1 Mittari PC -sovelluksessa: kompressori,
 * höyrystin, lauhdutin, paisuntaventtiili, virtasuunnat, painemittarit,
 * sähkömittari ja anturitunnisteet.
 *
 * Anturitunnistetta, josta anturi ei lähetä lukemaa, voi painaa: painallus
 * avaa kyseisen mittauspisteen käsinsyötön. Lämmitys- ja kerunäkymässä
 * kylmäainepiiriä ei piirretä eikä käsinsyöttö ole käytössä.
 *
 * @param input kaavion arvot
 * @param modifier asettelu
 * @param fill täyttääkö kaavio koko alueen
 * @param scope näkymä
 * @param showZoomControls näytetäänkö zoomaus- ja panohjaimet
 * @param onProbeTap käsinsyötön avaus painetusta
 * @param onElectricalTap sähkötehon käsinsyötön avaus painetusta
 */
@Composable
fun CircuitSchematic(
    input: SchematicInput,
    modifier: Modifier = Modifier,
    fill: Boolean = false,
    scope: SchematicScope = SchematicScope.All,
    portrait: Boolean = false,
    showZoomControls: Boolean = false,
    onProbeTap: (ManualSensorKey) -> Unit = {},
    onElectricalTap: () -> Unit = {},
) {
    val scene = remember(input, scope) { schematicScene(input, scope) }
    var zoom by remember { mutableFloatStateOf(1f) }
    var pan by remember { mutableStateOf(Offset.Zero) }
    // Käsinsyötön avaukset käyttävät aina uusinta kutsua.
    val currentProbeTap by rememberUpdatedState(onProbeTap)
    val currentElectricalTap by rememberUpdatedState(onElectricalTap)
    // Näkymän vaihtuessa kaavio palautetaan kokonaisuudessa.
    LaunchedEffect(scope) {
        zoom = MinZoom
        pan = Offset.Zero
    }
    val totalWidth = scene.maxX - scene.minX
    val height = scene.height
    val sceneAspect = totalWidth.toFloat() / height.toFloat()
    // Pystytyssä tabletilla piirros täyttää sivun leveyden, jolloin se on
    // selvästi luettavissa ja sivua vieritetään tarvittaessa. Vaakassa
    // näkymä mahtuu kokonaan näytölle.
    val boxModifier = when {
        portrait -> Modifier.fillMaxWidth().aspectRatio(sceneAspect)
        fill -> Modifier.fillMaxSize()
        else -> Modifier.fillMaxWidth().aspectRatio(sceneAspect)
    }
    Column(modifier = modifier.fillMaxWidth()) {
        Box(modifier = boxModifier) {
            Canvas(
                modifier = Modifier
                    .fillMaxSize()
                    // Pan on käytössä vain suurennuksessa: muuten sormenveto jää
                    // vanhempien vierityskestien käyttöön.
                    .then(
                        if (zoom > MinZoom) {
                            Modifier.pointerInput(Unit) {
                                detectDragGestures { _, dragAmount ->
                                    pan += dragAmount
                                }
                            }
                        } else {
                            Modifier
                        },
                    )
                    .pointerInput(
                        scene,
                        input.probes,
                        input.electricalMissing,
                        input.electricalCurrentA,
                        input.electricalPhaseEstimate,
                    ) {
                        detectTapGestures { offset ->
                            val scale = minOf(size.width / totalWidth.toFloat(), size.height / height.toFloat()) * zoom
                            if (scale <= 0f) return@detectTapGestures
                            val dx = (size.width - totalWidth * scale) / 2f + pan.x
                            val dy = (size.height - height * scale) / 2f + pan.y
                            val x = (offset.x - dx) / scale + scene.minX
                            val y = (offset.y - dy) / scale
                            // Kylmäainepiirin tunnisteet ja sähkölaatikko eivät ole
                            // lämmitys- eikä kerunäkymässä käytössä.
                            if (!scene.showRefrigerant) return@detectTapGestures
                            val hit = input.probes.hitProbe(x, y)
                            if (hit != null) {
                                hit.manualKey?.let { currentProbeTap(it) }
                                return@detectTapGestures
                            }
                            // Sähkölaatikon painallus avaa sähkötehon käsinsyötön.
                            if (input.electricalMissing) {
                                val (left, top, boxWidth) = electricalRect()
                                val boxHeight = if (input.electricalCurrentA != null || input.electricalPhaseEstimate) 104.0 else 92.0
                                val rect = Rect(left.toFloat(), top.toFloat(), (left + boxWidth).toFloat(), (top + boxHeight).toFloat())
                                if (rect.contains(Offset(x.toFloat(), y.toFloat()))) currentElectricalTap()
                            }
                        }
                    },
            ) {
                // Tausta täyttää koko canvasta myös suurennuksessa.
                drawRect(color = Background)
                val fit = minOf(size.width / totalWidth.toFloat(), size.height / height.toFloat())
                if (fit <= 0f) return@Canvas
                val scale = fit * zoom
                val dx = (size.width - totalWidth * scale) / 2f + pan.x
                val dy = (size.height - height * scale) / 2f + pan.y
                drawContext.canvas.save()
                drawContext.canvas.translate(dx.toFloat(), dy.toFloat())
                drawContext.canvas.scale(scale, scale)
                drawContext.canvas.translate((-scene.minX).toFloat(), 0f)
                if (scene.showRefrigerant) {
                    drawSchematic(input, scene.anchored)
                }
                scene.anchored?.let { drawAnchoredHydronic(it, input) }
                drawContext.canvas.restore()
            }
        }
        // Zoomausnapit ovat piirroksen vieressä, jotta ne löytyvät myös
        // pystytyssä näkymässä, jossa piirros on sivun levyinen.
        if (showZoomControls) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 6.dp),
                horizontalArrangement = Arrangement.End,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                SchematicControl("−") { zoom = (zoom - ZoomStep).coerceAtLeast(MinZoom) }
                SchematicControl(zoomLabel(zoom)) { zoom = if (zoom > 1.5f) MinZoom else 2f }
                SchematicControl("+") { zoom = (zoom + ZoomStep).coerceAtMost(MaxZoom) }
                SchematicControl("KOKO") {
                    zoom = MinZoom
                    pan = Offset.Zero
                }
            }
        }
    }
}

/**
 * Kaavion ohjaimen painike.
 *
 * @param label painikkeen teksti
 * @param onClick painalluksen käsittely
 */
@Composable
private fun SchematicControl(label: String, onClick: () -> Unit) {
    Box(
        modifier = Modifier
            .clip(RoundedCornerShape(4.dp))
            .background(R1Colors.BgSurface)
            .border(1.dp, R1Colors.Border, RoundedCornerShape(4.dp))
            .clickable(onClick = onClick)
            .padding(horizontal = 10.dp, vertical = 6.dp),
    ) {
        Text(label, color = R1Colors.Text, style = MaterialTheme.typography.labelSmall)
    }
}

/**
 * Zoomauskertoimen teksti.
 *
 * @param zoom kerroin
 * @return teksti, esimerkiksi 1,5x
 */
private fun zoomLabel(zoom: Float): String {
    val rounded = Math.round(zoom * 10f) / 10f
    val number = if (rounded == rounded.toInt().toFloat()) {
        rounded.toInt().toString()
    } else {
        String.format(Locale("fi", "FI"), "%.1f", rounded)
    }
    return "$number×"
}

/**
 * Lämmitys- ja keruupiirin kiinnitys kylmäainepiiriin.
 *
 * Sama politiikka kuin verkkokäyttöliittymässä ja PC-sovelluksessa:
 * lämmityspiiri on MLP:llä, ILP:llä ja PILP:llä, keruupiiri vain MLP:llä.
 *
 * @return piirustus tai null, jos piirejä ei ole
 */
private fun SchematicInput.anchoredHydronic(): HydronicDrawing? {
    val (heating, collection) = HydronicAnchored.policy(equipmentType)
    if (!heating && !collection) return null
    return hydronicDrawing(heating, collection)
}

/**
 * Lämmitys- ja keruupiirin piirustus kylmäainepiirin koordinaateissa.
 *
 * @param heating piirretäänkö lämmityspiiri
 * @param collection piirretäänkö keruupiiri
 * @return piirustus tai null, jos piirejä ei ole
 */
private fun SchematicInput.hydronicDrawing(heating: Boolean, collection: Boolean): HydronicDrawing? =
    HydronicAnchored.layout(
        HydronicLayoutInput(
            heating = heating,
            collection = collection,
            options = HydronicOptions.Default,
            evapOut = HydronicPoint(EvapX - 34, 348.0),
            evapIn = HydronicPoint(EvapX - 34, 292.0),
            evapFaceX = EvapX,
            condOut = HydronicPoint(CondX + 136 + 34, 348.0),
            condIn = HydronicPoint(CondX + 136 + 34, 292.0),
            condFaceX = CondX + 136,
            heatingMedium = "VESI",
            collectionMedium = if (evapSide == "brine") "KERUULIUOS" else "VESI",
        ),
    )

/**
 * Piirtää lämmitys- ja keruupiirin kylmäainepiirin päälle.
 *
 * @param drawing piirustus
 * @param input kaavion arvot
 */
private fun DrawScope.drawAnchoredHydronic(drawing: HydronicDrawing, input: SchematicInput) {
    drawIntoCanvas { canvas ->
        HydronicAnchoredCanvas.draw(canvas.nativeCanvas, drawing, input.hydronicValues())
    }
}

/**
 * Piirin arvolaatikkojen arvot.
 *
 * @return arvot avaimen mukaan
 */
private fun SchematicInput.hydronicValues(): Map<String, Double?> = mapOf(
    "cond_out_c" to condPanel?.outValue,
    "cond_in_c" to condPanel?.inValue,
    "cond_flow" to condPanel?.flowValue,
    "evap_out_c" to evapPanel?.outValue,
    "evap_in_c" to evapPanel?.inValue,
    // Keruupiirin virtaama on liuksen virtaama, ei ilman.
    "evap_flow" to evapPanel?.flowValue?.takeIf { evapPanel?.flowUnit == "l/min" },
    "heat_circuit_flow" to condPanel?.flowValue,
    "dhw_supply_c" to null,
)

/**
 * Anturitunnisteen kiinnityskohta kaavion koordinaateissa.
 *
 * @return x, y ja tieto siitä, piirretäänkö tunniste alaspäin
 */
private fun SchematicAnchor.position(): Triple<Double, Double, Boolean> = when (this) {
    SchematicAnchor.SUCTION -> Triple(388.0, PipeY, false)
    SchematicAnchor.DISCHARGE -> Triple(622.0, PipeY, false)
    SchematicAnchor.LIQUID -> Triple(578.0, BottomY, true)
    SchematicAnchor.EVAPORATOR -> Triple(150.0, 292.0, false)
    SchematicAnchor.CONDENSER -> Triple(880.0, 292.0, false)
    SchematicAnchor.COMPRESSOR -> Triple(CompX + 36, CompY + 36, false)
    SchematicAnchor.EXPANSION_OUT -> Triple(300.0, BottomY, true)
}

/**
 * Anturitunnisteen tekstilaatikon alue.
 *
 * @param probe anturitunniste
 * @return alue kaavion koordinaateissa
 */
private fun probeTagRect(probe: SchematicProbe): Rect {
    val (x, y, below) = probe.anchor.position()
    val tagY = if (below) y + 22 else y - 62
    return Rect((x - 43.0).toFloat(), tagY.toFloat(), (x + 43.0).toFloat(), (tagY + 30.0).toFloat())
}

/**
 * Etsii painetun käsinsyöttöön avaavan anturitunnisteen.
 *
 * Vain tunnisteet, joista anturi ei lähetä lukemaa, avaavat käsinsyötön.
 * Jos tunnisteita on päällekkäin, valitaan lähin.
 *
 * @param x painokohdan x kaavion koordinaateissa
 * @param y painokohdan y kaavion koordinaateissa
 * @return tunniste tai null
 */
private fun List<SchematicProbe>.hitProbe(x: Double, y: Double): SchematicProbe? =
    filter { it.manualKey != null && !it.measured }
        .map { it to probeTagRect(it) }
        .filter { (_, rect) -> rect.contains(Offset(x.toFloat(), y.toFloat())) }
        .minByOrNull { (_, rect) ->
            val dx = rect.center.x - x
            val dy = rect.center.y - y
            dx * dx + dy * dy
        }
        ?.first

/**
 * Piirikaavion värit (samat kuin PC-sovelluksessa).
 *
 * Tumma SCADA-tyylinen teema: tausta #12151C, komponenttilaatikot #1C212B,
 * pääteksti valkoinen, matalapaine sininen ja korkeapaine oranssi. Näin kaavio
 * sulautuu sovelluksen tummaan käyttöliittymään ja mittarilukemat erottuvat
 * myös kirkkaassa valossa kenttäkäytössä.
 */
private val Ink = Color(0xFFFFFFFF)
private val Background = Color(0xFF12151C)
private val Surface = Color(0xFF1C212B)
private val Readout = Color(0xFF0F172A)
private val Muted = Color(0xFFA0AAB8)
private val Line = Color(0xFF475569)
private val Outline = Color(0xFF64748B)
private val LowColor = Color(0xFF38BDF8)
private val HighColor = Color(0xFFF97316)
private val LiquidColor = Color(0xFFE0B252)
private val SecondaryColor = Color(0xFF2DD4BF)
private val SupplyColor = Color(0xFFEF4444)
private val ReturnColor = Color(0xFF38BDF8)

/** Piirikaavion mitat (PC-sovelluksen koordinaattitila). */
private const val EvapX = 168.0
private const val CompX = 472.0
private const val CondX = 700.0
private const val PipeY = 318.0
private const val BottomY = 494.0
private const val CompY = 282.0

/** Kylmäainepiirin leveys kaavion koordinaateissa. */
private const val RefrigerantWidth = 1004.0

/** Kylmäainepiirin peruskorkeus kaavion koordinaateissa. */
private const val RefrigerantHeight = 590.0

/** Tila hydronisen piirin alle koko näkymässä. */
private const val HydronicBottomMargin = 92.0

/** Marginaali hydronisen piirin rajauksen ympärillä. */
private const val SceneMargin = 8.0

/** Zoomauskerroksen askel. */
private const val ZoomStep = 0.5f

/** Pienin zoomauskerroin. */
private const val MinZoom = 1f

/** Suurin zoomauskerroin. */
private const val MaxZoom = 4f

/**
 * Piirtää koko kaavion.
 *
 * @param input kaavion arvot
 * @param anchored lämmitys- ja keruupiirin piirustus (null = piirejä ei ole)
 */
private fun DrawScope.drawSchematic(input: SchematicInput, anchored: HydronicDrawing?) {
    drawRect(color = Background)

    // Putkisto: imukaasu, kuumakaasu ja nestelinja.
    segment(304.0, PipeY, CompX, PipeY, LowColor, 2f)
    segment(CompX + 72, PipeY, CondX, PipeY, HighColor, 2f)
    segment(CondX + 68, 396.0, CondX + 68, BottomY, LiquidColor, 2f)
    segment(CondX + 68, BottomY, 236.0, BottomY, LiquidColor, 2f)
    segment(236.0, BottomY, 236.0, 396.0, LiquidColor, 2f)

    // Sivuputkien liitännät (höyrystin ja lauhdutin).
    segment(134.0, 292.0, EvapX, 292.0, Line, 1.5f)
    segment(EvapX, 348.0, 134.0, 348.0, Line, 1.5f)
    segment(CondX + 170, 292.0, CondX + 136, 292.0, Line, 1.5f)
    segment(CondX + 136, 348.0, CondX + 170, 348.0, Line, 1.5f)

    // Kierto- ja virtasuuntanuolet.
    arrow(326.0, PipeY, LowColor)
    arrow(CompX + 94, PipeY, HighColor)
    arrow(CondX + 68, BottomY, LiquidColor, left = true)

    // Höyrystin, kompressori, lauhdutin ja paisuntaventtiili.
    // Kylmäainekierros piirtyy aina samalla tavalla: lämmitystoiminnossa
    // siseyksikkö toimii lauhduttimena (ja ulkoyksikkö höyrystimenä), joten
    // vain mitattujen arvojen paikka vaihtuu.
    coil(EvapX, 240.0, "Höyrystin")
    compressor(CompX, CompY)
    coil(CondX, 240.0, "Lauhdutin")
    expansionValve(468.0, 468.0)
    text("TXV", 502.0, 468.0 + 52 + 15, 10f, Muted)

    // Mittarit.
    gauge(340.0, 112.0, "IMUPAINE", input.lowPressureBarG, high = false, input)
    gauge(676.0, 112.0, "KORKEAPAINE", input.highPressureBarG, high = true, input)

    // Anturitunnisteet.
    input.probes.forEach { probe ->
        val anchor = probe.anchor.position()
        probe(
            probe.label,
            probe.value,
            anchor.first,
            anchor.second,
            anchor.third,
            tappable = probe.manualKey != null && !probe.measured,
        )
    }

    // Sähkömittari.
    electrical(input, tappable = input.electricalMissing)

    // Lämmönvaihtimien puolipaneelit: liousten lämpötilat ja virtaama.
    // Kun lämmitys- tai kerupiiri on kiinnitetty lämpönvaihdimeen, sen puolen
    // lämpötilat näytetään piirin arvolaatikoissa: sivupaneeli jätetään silloin
    // pois, kuten verkkokäyttöliittymässä ja PC-sovelluksessa.
    input.evapPanel?.let { sidePanel(80.0, it, anchored?.collection == true) }
    input.condPanel?.let { sidePanel(CondX + 218.0, it, anchored?.heating == true) }

    // Yläreunan teksti: kylmäaine ja yksiköt.
    text("${input.fluid} · bar(g) / °C", 502.0, 21.0, 11f, Muted, bold = true)

    // Lämmitystoiminnossa lämpöteho mitataan lauhduttimen puolelta.
    if (input.heatingMode) {
        text("LÄMMITYSTOIMINTO", 502.0, 40.0, 11f, HighColor, bold = true)
        text(
            "Lämpöteho mitataan lauhduttimen puolelta",
            502.0,
            57.0,
            9.5f,
            Muted,
        )
    }
}

/**
 * Piirtää lämmönvaihtimen puolen mittauspaneelin.
 *
 * Sama paikka ja mitat kuin PC-sovelluksessa ja verkkokäyttöliittymässä.
 *
 * @param x paneelin keskipiste
 * @param panel puolen mittausarvot
 * @param owned true, kun puolen piiri on kiinnitetty lämpönvaihdimeen: silloin
 *   lämpötilat näytetään piirin arvolaatikoissa ja paneelissa on vain kennon lämpö
 */
private fun DrawScope.sidePanel(x: Double, panel: SchematicSidePanel, owned: Boolean = false) {
    val medium = when (panel.medium) {
        "water" -> "VESI"
        "glycol" -> "GLYKOLI"
        "brine" -> "KERUULIUOS"
        else -> "ILMA"
    }
    if (owned) {
        text("KENNON LÄMPÖTILA", x, 376.0, 8.5f, Muted)
        text(
            panel.coilValue?.let { "${fmt(it, 1)} °C" } ?: "ei mitattu",
            x,
            392.0,
            if (panel.coilValue == null) 10f else 13f,
            if (panel.coilValue == null) Muted else Ink,
            mono = true,
        )
        return
    }
    text(medium, x, 247.0, 10f, Muted, bold = true)
    temperatureBox(x, "SISÄÄN", panel.inValue, 272.0)
    temperatureBox(x, "ULOS", panel.outValue, 328.0)
    text("KENNON LÄMPÖTILA", x, 418.0, 9.5f, Muted)
    text(
        panel.coilValue?.let { "${fmt(it, 1)} °C" } ?: "ei mitattu",
        x,
        434.0,
        if (panel.coilValue == null) 10f else 14f,
        if (panel.coilValue == null) Muted else Ink,
        mono = true,
    )
    text(panel.flowCaption, x, 464.0, 8.5f, Muted)
    text(
        panel.flowValue?.let { "${fmt(it, if (panel.flowUnit == "m³/h") 0 else 1)} ${panel.flowUnit}" } ?: "ei mitattu",
        x,
        479.0,
        if (panel.flowValue == null) 10f else 12f,
        if (panel.flowValue == null) Muted else Ink,
        mono = true,
    )
}

/**
 * Piirtää lämpötilalaatikon paneeliin.
 *
 * @param x laatikon keskipiste
 * @param caption otsikko
 * @param value lämpötila
 * @param top laatikon yläreuna
 */
private fun DrawScope.temperatureBox(x: Double, caption: String, value: Double?, top: Double) {
    drawRect(
        color = Surface,
        topLeft = Offset((x - 63).toFloat(), top.toFloat()),
        size = Size(126f, 35f),
    )
    drawRect(
        color = Line,
        topLeft = Offset((x - 63).toFloat(), top.toFloat()),
        size = Size(126f, 35f),
        style = Stroke(width = 0.8f),
    )
    text(caption, x, top + 13.0, 9.5f, Muted)
    text(
        value?.let { "${fmt(it, 1)} °C" } ?: "ei mitattu",
        x,
        top + 29.0,
        if (value == null) 10f else 14f,
        if (value == null) Muted else Ink,
        mono = true,
    )
}

/**
 * Piirtää kelkan (höyrystin tai lauhdutin).
 *
 * @param x vasen reuna
 * @param y yläreuna
 * @param name otsikko
 */
private fun DrawScope.coil(x: Double, y: Double, name: String) {
    drawRect(
        color = Surface,
        topLeft = Offset((x + 1).toFloat(), (y + 1).toFloat()),
        size = Size(134f, 154f),
    )
    drawRect(
        color = Outline,
        topLeft = Offset((x + 1).toFloat(), (y + 1).toFloat()),
        size = Size(134f, 154f),
        style = Stroke(width = 1.15f),
    )
    val coil = Path().apply {
        moveTo((x + 18).toFloat(), (y + 36).toFloat())
        lineTo((x + 118).toFloat(), (y + 36).toFloat())
        lineTo((x + 118).toFloat(), (y + 52).toFloat())
        lineTo((x + 18).toFloat(), (y + 52).toFloat())
        lineTo((x + 18).toFloat(), (y + 68).toFloat())
        lineTo((x + 118).toFloat(), (y + 68).toFloat())
        lineTo((x + 118).toFloat(), (y + 84).toFloat())
        lineTo((x + 18).toFloat(), (y + 84).toFloat())
        lineTo((x + 18).toFloat(), (y + 100).toFloat())
        lineTo((x + 118).toFloat(), (y + 100).toFloat())
    }
    drawPath(coil, color = Outline, style = Stroke(width = 1.15f))
    text(name, x + 68, y + 23, 11f, Muted)
}

/** Piirtää kompressorin. */
private fun DrawScope.compressor(x: Double, y: Double) {
    val center = Offset((x + 36).toFloat(), (y + 36).toFloat())
    drawCircle(color = Surface, radius = 26f, center = center)
    drawCircle(color = Outline, radius = 26f, center = center, style = Stroke(width = 1.15f))
    val triangle = Path().apply {
        moveTo((x + 24).toFloat(), (y + 22).toFloat())
        lineTo((x + 52).toFloat(), (y + 36).toFloat())
        lineTo((x + 24).toFloat(), (y + 50).toFloat())
        close()
    }
    drawPath(triangle, color = Outline, style = Stroke(width = 1.15f))
    text("Kompressori", x + 36, y + 72 + 15, 10f, Muted)
}

/** Piirtää paisuntaventtiilin (TXV). */
private fun DrawScope.expansionValve(x: Double, y: Double) {
    val left = Path().apply {
        moveTo((x + 8).toFloat(), (y + 16).toFloat())
        lineTo((x + 34).toFloat(), (y + 26).toFloat())
        lineTo((x + 8).toFloat(), (y + 36).toFloat())
        close()
    }
    val right = Path().apply {
        moveTo((x + 60).toFloat(), (y + 16).toFloat())
        lineTo((x + 34).toFloat(), (y + 26).toFloat())
        lineTo((x + 60).toFloat(), (y + 36).toFloat())
        close()
    }
    drawPath(left, color = Outline, style = Stroke(width = 1.15f))
    drawPath(right, color = Outline, style = Stroke(width = 1.15f))
    segment(x + 34, y + 36, x + 34, y + 46, Outline, 1.15f)
    drawCircle(color = Surface, radius = 3.2f, center = Offset((x + 34).toFloat(), (y + 49).toFloat()))
    drawCircle(color = Outline, radius = 3.2f, center = Offset((x + 34).toFloat(), (y + 49).toFloat()), style = Stroke(width = 1.15f))
}

/**
 * Piirtää painemittarin.
 *
 * @param cx keskipiste x
 * @param cy keskipiste y
 * @param caption otsikko
 * @param value paine (bar(g))
 * @param high true, kun kyseessä on korkeapaine
 * @param input kaavion arvot
 */
private fun DrawScope.gauge(
    cx: Double,
    cy: Double,
    caption: String,
    value: Double?,
    high: Boolean,
    input: SchematicInput,
) {
    val accent = if (high) HighColor else LowColor
    val max = if (high) 50.0 else 12.0
    val step = if (high) 10.0 else 2.0
    val radius = 68.0

    text(caption, cx, cy - radius - 24, 11f, Muted, bold = true)

    // Kaaret.
    arc(cx, cy, radius, Line, 1f)
    arc(cx, cy, radius - 10, accent, 1f)

    // Asteikko.
    var mark = 0.0
    val innerLabels = mutableListOf<Triple<Double, Double, String>>()
    while (mark <= max + 0.001) {
        val ratio = mark / max
        val outer = polar(cx, cy, radius + 1, ratio)
        val inner = polar(cx, cy, radius - 7, ratio)
        segment(inner.first, inner.second, outer.first, outer.second, Ink, 1f)
        val label = polar(cx, cy, radius + 13, ratio)
        text(mark.toInt().toString(), label.first, label.second, 11f, Ink)
        val saturation = input.saturationAtGauge?.invoke(mark, high)
        if (saturation != null && ratio > 0.08 && ratio < 0.92) {
            val innerLabel = polar(cx, cy, radius - 20, ratio)
            innerLabels.add(Triple(innerLabel.first, innerLabel.second, "${saturation.toInt()}°"))
        }
        mark += step
    }

    // Neula: valkoinen viisari ja teemavärinen keskiympyrä.
    if (value != null) {
        val ratio = (value / max).coerceIn(0.0, 1.0)
        val tip = polar(cx, cy, radius - 16, ratio)
        segment(cx, cy, tip.first, tip.second, Ink, 1.5f)
    }
    drawCircle(color = accent, radius = 3.2f, center = Offset(cx.toFloat(), cy.toFloat()))
    drawCircle(color = Ink, radius = 6.2f, center = Offset(cx.toFloat(), cy.toFloat()), style = Stroke(width = 0.8f))

    // Asteikon sisällä olevat kyllästyslämpötilat piirretään viimeisenä ja
    // taustanvärillä korostettuna, jotta ne eivät sulaudu asteikkoviivoihin.
    innerLabels.forEach { (x, y, label) -> textHalo(label, x, y, 12f, Muted) }

    // Arvo ja kyllästyslämpö: tumma laatikko ja ohut reunaviiva teemavärillä.
    drawRect(
        color = Readout,
        topLeft = Offset((cx - 42).toFloat(), (cy + 12).toFloat()),
        size = Size(84f, 23f),
    )
    drawRect(
        color = accent,
        topLeft = Offset((cx - 42).toFloat(), (cy + 12).toFloat()),
        size = Size(84f, 23f),
        style = Stroke(width = 1f),
    )
    text(value?.let { "${fmt(it, 2)} bar" } ?: "—", cx, cy + 24, 15f, Ink, mono = true, bold = true)
    // Laskettu kylmäaineen lämpötila paineen mukaan on referenssi, jonka yläpuolella
    // näkyy tulistus tai alijäähdytys.
    val reference = if (high) input.condensingTempC else input.evaporationTempC
    val derived = if (high) input.subcoolingK else input.superheatK
    text(
        (if (high) "LAUHDUMISLÄMPÖ " else "KYLLÄISLÄMPÖ ") + (reference?.let { "${fmt(it, 1)} °C" } ?: "—"),
        cx,
        cy + radius + 22,
        10f,
        Muted,
    )
    text(
        (if (high) "Alijäähdytys " else "Tulistus ") + (derived?.let { "${fmt(it, 1)} K" } ?: "—"),
        cx,
        cy + radius + 36,
        10f,
        Muted,
    )
}

/**
 * Sähkömittarin alueen koordinaatit.
 *
 * @return vasen yläkulma, leveys ja korkeus
 */
private fun electricalRect(): Triple<Double, Double, Double> {
    val cx = CompX + 36
    return Triple(cx - 126, 378.0, 252.0)
}

/**
 * Piirtää sähkömittarin alueen.
 *
 * @param input kaavion arvot
 * @param tappable true, kun laatikko avaa sähkötehon käsinsyötön
 */
private fun DrawScope.electrical(input: SchematicInput, tappable: Boolean = false) {
    val cx = CompX + 36
    val extra = input.electricalCurrentA != null || input.electricalPhaseEstimate
    drawRect(
        color = Surface,
        topLeft = Offset((cx - 126).toFloat(), 378f),
        size = Size(252f, if (extra) 104f else 92f),
    )
    drawRect(
        color = Line,
        topLeft = Offset((cx - 126).toFloat(), 378f),
        size = Size(252f, if (extra) 104f else 92f),
        style = Stroke(width = 0.8f),
    )
    // Käsinsyötöön avautuva laatikko korostetaan.
    if (tappable) {
        drawRect(
            color = SupplyColor,
            topLeft = Offset((cx - 126).toFloat(), 378f),
            size = Size(252f, if (extra) 104f else 92f),
            style = Stroke(width = 1.4f),
        )
    }
    text("SÄHKÖ", cx, 387.0, 11f, Muted, bold = true)
    val kw = input.electricalPowerW?.let { it / 1000.0 }
    text(
        kw?.let { "${fmt(it, 2)} kW" } ?: "ei mitattu",
        cx,
        402.0,
        13f,
        if (kw == null) Muted else Ink,
        mono = true,
    )
    var y = 416.0
    input.electricalCurrentA?.let {
        text("I ${fmt(it, 1)} A", cx, y, 12f, Ink, mono = true)
        y += 13.0
    }
    text(
        if (input.cop != null) "COP ${fmt(input.cop, 2)}" else "COP ei mitattu",
        cx,
        y,
        11f,
        if (input.cop == null) Muted else Ink,
        mono = true,
    )
    y += 13.0
    text(
        if (input.coolingKw != null) "Jäähdytysteho ${fmt(input.coolingKw, 2)} kW" else "Jäähdytysteho ei mitattu",
        cx,
        y,
        11f,
        if (input.coolingKw == null) Muted else Ink,
        mono = true,
    )
    y += 13.0
    text(
        if (input.heatingKw != null) "Lämpöteho ${fmt(input.heatingKw, 2)} kW" else "Lämpöteho ei mitattu",
        cx,
        y,
        11f,
        if (input.heatingKw == null) Muted else Ink,
        mono = true,
    )
    if (input.electricalPhaseEstimate) {
        text("arvio: 3 × vaiheen teho (±5 %)", cx, y + 13.0, 10f, Muted)
    }
}

/**
 * Piirtää anturitunnisteen.
 *
 * @param label tunnisteen nimi
 * @param value arvo (null = ei mitattu)
 * @param x kiinnityskohta x
 * @param y kiinnityskohta y
 * @param below true, kun tunniste piirretään alaspäin
 * @param tappable true, kun tunniste avaa käsinsyötön painalluksella
 */
private fun DrawScope.probe(
    label: String,
    value: Double?,
    x: Double,
    y: Double,
    below: Boolean,
    tappable: Boolean = false,
) {
    val tagY = if (below) y + 22 else y - 62
    val tone = if (below) LiquidColor else LowColor
    segment(x, y, x, if (below) tagY else tagY + 28, tone, 1f)
    val dot = Offset(x.toFloat(), (if (below) y + 8 else y - 8).toFloat())
    drawCircle(color = Surface, radius = 3.4f, center = dot)
    drawCircle(color = Outline, radius = 3.4f, center = dot, style = Stroke(width = 1.15f))
    drawRect(
        color = Surface,
        topLeft = Offset((x - 43).toFloat(), tagY.toFloat()),
        size = Size(86f, 30f),
    )
    drawRect(
        color = tone,
        topLeft = Offset((x - 43).toFloat(), tagY.toFloat()),
        size = Size(86f, 30f),
        style = Stroke(width = 1f),
    )
    // Käsinsyöttöön avautuvat tunnisteet korostetaan: ne on tarkoitus painaa.
    if (tappable) {
        drawRect(
            color = SupplyColor,
            topLeft = Offset((x - 43).toFloat(), tagY.toFloat()),
            size = Size(86f, 30f),
            style = Stroke(width = 1.4f),
        )
    }
    text(label, x, tagY + 9, 10f, if (tappable) SupplyColor else Muted)
    text(
        value?.let { "${fmt(it, 1)} °C" } ?: "ei mitattu",
        x,
        tagY + 23,
        if (value == null) 12f else 15f,
        if (value == null) Muted else Ink,
        mono = true,
    )
}

/**
 * Piirtää viivan.
 *
 * @param x1 alku x
 * @param y1 alku y
 * @param x2 loppu x
 * @param y2 loppu y
 * @param color väri
 * @param width leveys
 */
private fun DrawScope.segment(x1: Double, y1: Double, x2: Double, y2: Double, color: Color, width: Float) {
    drawLine(
        color = color,
        start = Offset(x1.toFloat(), y1.toFloat()),
        end = Offset(x2.toFloat(), y2.toFloat()),
        strokeWidth = width,
    )
}

/**
 * Piirtää virtasuuntanuolen.
 *
 * @param x sijainti x
 * @param y sijainti y
 * @param color väri
 * @param left true, kun nuoli osoittaa vasemmalle
 */
private fun DrawScope.arrow(x: Double, y: Double, color: Color, left: Boolean = false) {
    val path = Path().apply {
        moveTo((x + if (left) 5 else -5).toFloat(), (y - 3).toFloat())
        lineTo((x + if (left) -5 else 5).toFloat(), y.toFloat())
        lineTo((x + if (left) 5 else -5).toFloat(), (y + 3).toFloat())
        close()
    }
    drawPath(path, color = color)
}

/**
 * Piirtää mittarin kaaren.
 *
 * @param cx keskipiste x
 * @param cy keskipiste y
 * @param radius säde
 * @param color väri
 * @param width leveys
 */
private fun DrawScope.arc(cx: Double, cy: Double, radius: Double, color: Color, width: Float) {
    val start = polar(cx, cy, radius, 0.0)
    val end = polar(cx, cy, radius, 1.0)
    val path = Path().apply {
        moveTo(start.first.toFloat(), start.second.toFloat())
        lineTo(end.first.toFloat(), end.second.toFloat())
    }
    drawPath(path, color = color, style = Stroke(width = width))
}

/**
 * Kaaren piste (asteikon suunta).
 *
 * @param cx keskipiste x
 * @param cy keskipiste y
 * @param radius säde
 * @param ratio 0..1 (0 = alhaalla oikealla, 1 = ylhään vasemmalla)
 */
private fun polar(cx: Double, cy: Double, radius: Double, ratio: Double): Pair<Double, Double> {
    val angle = (225.0 - 270.0 * ratio) * Math.PI / 180.0
    return Pair(cx + radius * cos(angle), cy - radius * sin(angle))
}

/**
 * Piirtää tekstin (keskitetty).
 *
 * @param value teksti
 * @param x keskipiste x
 * @param y keskipiste y
 * @param size koko pikseleinä
 * @param color väri
 * @param mono true, kun käytetään monospace-fonttia
 * @param bold true, kun käytetään lihavointia
 */
private fun DrawScope.text(
    value: String,
    x: Double,
    y: Double,
    size: Float,
    color: Color,
    mono: Boolean = false,
    bold: Boolean = false,
) {
    val paint = android.graphics.Paint().apply {
        isAntiAlias = true
        textSize = size
        this.color = android.graphics.Color.argb(
            (color.alpha * 255).toInt(),
            (color.red * 255).toInt(),
            (color.green * 255).toInt(),
            (color.blue * 255).toInt(),
        )
        typeface = android.graphics.Typeface.create(
            if (mono) "monospace" else "sans-serif",
            if (bold) android.graphics.Typeface.BOLD else android.graphics.Typeface.NORMAL,
        )
        textAlign = android.graphics.Paint.Align.CENTER
    }
    drawContext.canvas.nativeCanvas.drawText(value, x.toFloat(), y.toFloat(), paint)
}

/**
 * Piirtää tekstin taustanvärillä korostettuna, jotta viivat eivät peitä lukemaa.
 *
 * @param value teksti
 * @param x keskipiste x
 * @param y perustaso y
 * @param size koko pikseleinä
 * @param color väri
 */
private fun DrawScope.textHalo(
    value: String,
    x: Double,
    y: Double,
    size: Float,
    color: Color,
) {
    val paint = android.graphics.Paint().apply {
        isAntiAlias = true
        textSize = size
        typeface = android.graphics.Typeface.create("sans-serif", android.graphics.Typeface.BOLD)
        textAlign = android.graphics.Paint.Align.CENTER
    }
    val width = paint.measureText(value)
    drawRect(
        color = Background,
        topLeft = Offset((x - width / 2 - 2).toFloat(), (y - size).toFloat()),
        size = Size((width + 4).toFloat(), (size * 1.3f).toFloat()),
    )
    text(value, x, y, size, color, bold = true)
}

/**
 * Muotoilee luvun suomalaisella desimaalipilkulla.
 *
 * @param value arvo
 * @param digits desimaalit
 */
private fun fmt(value: Double, digits: Int): String {
    val safe = if (value.isFinite()) value else 0.0
    return String.format(Locale("fi", "FI"), "%.${digits}f", safe)
}
