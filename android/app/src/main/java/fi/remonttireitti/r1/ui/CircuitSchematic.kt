package fi.remonttireitti.r1.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.input.pointer.pointerInput
import fi.remonttireitti.r1.measurement.Hydronic
import fi.remonttireitti.r1.measurement.HydronicCircuit
import fi.remonttireitti.r1.measurement.HydronicSymbolKind
import fi.remonttireitti.r1.measurement.ManualSensorKey
import java.util.Locale
import kotlin.math.cos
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
 * Kylmäpiirin piirikaavio.
 *
 * Sama vektoriporttaus kuin R1 Mittari PC -sovelluksessa: kompressori,
 * höyrystin, lauhdutin, paisuntaventtiili, virtasuunnat, painemittarit,
 * sähkömittari ja anturitunnisteet.
 *
 * Anturitunnistetta, josta anturi ei lähetä lukemaa, voi painaa: painallus
 * avaa kyseisen mittauspisteen käsinsyötön.
 *
 * @param input kaavion arvot
 * @param modifier asettelu
 * @param fill täyttääkö kaavio koko alueen
 * @param onProbeTap käsinsyötön avaus painetusta
 */
@Composable
fun CircuitSchematic(
    input: SchematicInput,
    modifier: Modifier = Modifier,
    fill: Boolean = false,
    onProbeTap: (ManualSensorKey) -> Unit = {},
    onElectricalTap: () -> Unit = {},
) {
    val width = 1004.0
    val hydronic = Hydronic.build(input.equipmentType, input.evapSide, input.condSide, width)
    val height = 590.0 + hydronic.size * Hydronic.BLOCK_HEIGHT
    val canvasModifier = if (fill) {
        modifier.fillMaxSize()
    } else {
        modifier.fillMaxWidth().aspectRatio(width.toFloat() / height.toFloat())
    }
    Canvas(
        modifier = canvasModifier.pointerInput(input.probes, input.electricalMissing) {
            detectTapGestures { offset ->
                val scale = minOf(size.width / width.toFloat(), size.height / height.toFloat())
                if (scale <= 0f) return@detectTapGestures
                val dx = (size.width - width * scale) / 2f
                val dy = (size.height - height * scale) / 2f
                val x = (offset.x - dx) / scale
                val y = (offset.y - dy) / scale
                val hit = input.probes.hitProbe(x, y)
                if (hit != null) {
                    hit.manualKey?.let(onProbeTap)
                    return@detectTapGestures
                }
                // Sähkölaatikon painallus avaa sähkötehon käsinsyötön.
                if (input.electricalMissing) {
                    val (left, top, boxWidth) = electricalRect()
                    val boxHeight = if (input.electricalCurrentA != null || input.electricalPhaseEstimate) 104.0 else 92.0
                    val rect = Rect(left.toFloat(), top.toFloat(), (left + boxWidth).toFloat(), (top + boxHeight).toFloat())
                    if (rect.contains(Offset(x.toFloat(), y.toFloat()))) onElectricalTap()
                }
            }
        },
    ) {
        val scale = minOf(size.width / width.toFloat(), size.height / height.toFloat())
        if (scale <= 0f) return@Canvas
        drawContext.canvas.save()
        drawContext.canvas.translate(((size.width - width * scale) / 2f).toFloat(), ((size.height - height * scale) / 2f).toFloat())
        drawContext.canvas.scale(scale, scale)
        drawSchematic(input)
        hydronic.forEach { drawHydronic(it, 590.0) }
        drawContext.canvas.restore()
    }
}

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

/** Piirikaavion värit (samat kuin PC-sovelluksessa). */
private val Ink = Color(0xFF24343C)
private val Paper = Color(0xFFFBFAF7)
private val Muted = Color(0xFF6A767C)
private val Line = Color(0xFFCBD2D6)
private val LowColor = Color(0xFF3D6F8A)
private val HighColor = Color(0xFF8F4D3A)
private val LiquidColor = Color(0xFF8A6A32)
private val SecondaryColor = Color(0xFF3F6F66)
private val SupplyColor = Color(0xFFB4472F)
private val ReturnColor = Color(0xFF2F628F)
private val BandColor = Color(0xFFEAF1F6)

/** Piirikaavion mitat (PC-sovelluksen koordinaattitila). */
private const val EvapX = 168.0
private const val CompX = 472.0
private const val CondX = 700.0
private const val PipeY = 318.0
private const val BottomY = 494.0
private const val CompY = 282.0

/**
 * Piirtää koko kaavion.
 *
 * @param input kaavion arvot
 */
private fun DrawScope.drawSchematic(input: SchematicInput) {
    drawRect(color = Paper)

    // Putkisto: imukaasu, kuumakaasu ja nestelinja.
    segment(304.0, PipeY, CompX, PipeY, LowColor, 2f)
    segment(CompX + 72, PipeY, CondX, PipeY, HighColor, 2f)
    segment(CondX + 68, 396.0, CondX + 68, BottomY, LiquidColor, 2f)
    segment(CondX + 68, BottomY, 236.0, BottomY, LiquidColor, 2f)
    segment(236.0, BottomY, 236.0, 396.0, LiquidColor, 2f)

    // Sivuputkien liitännät (höyrystin ja lauhdutin).
    segment(134.0, 292.0, EvapX, 292.0, Muted, 1.5f)
    segment(EvapX, 348.0, 134.0, 348.0, Muted, 1.5f)
    segment(CondX + 170, 292.0, CondX + 136, 292.0, Muted, 1.5f)
    segment(CondX + 136, 348.0, CondX + 170, 348.0, Muted, 1.5f)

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
    input.evapPanel?.let { sidePanel(80.0, it) }
    input.condPanel?.let { sidePanel(CondX + 218.0, it) }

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
 */
private fun DrawScope.sidePanel(x: Double, panel: SchematicSidePanel) {
    val medium = when (panel.medium) {
        "water" -> "VESI"
        "glycol" -> "GLYKOLI"
        "brine" -> "KERUULIUOS"
        else -> "ILMA"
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
        color = Paper,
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
        color = Paper,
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
    drawPath(coil, color = Ink, style = Stroke(width = 1.15f))
    text(name, x + 68, y + 23, 11f, Muted)
}

/** Piirtää kompressorin. */
private fun DrawScope.compressor(x: Double, y: Double) {
    val center = Offset((x + 36).toFloat(), (y + 36).toFloat())
    drawCircle(color = Paper, radius = 26f, center = center)
    drawCircle(color = Ink, radius = 26f, center = center, style = Stroke(width = 1.15f))
    val triangle = Path().apply {
        moveTo((x + 24).toFloat(), (y + 22).toFloat())
        lineTo((x + 52).toFloat(), (y + 36).toFloat())
        lineTo((x + 24).toFloat(), (y + 50).toFloat())
        close()
    }
    drawPath(triangle, color = Ink, style = Stroke(width = 1.15f))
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
    drawPath(left, color = Paper, style = Stroke(width = 1.15f))
    drawPath(right, color = Paper, style = Stroke(width = 1.15f))
    segment(x + 34, y + 36, x + 34, y + 46, Ink, 1.15f)
    drawCircle(color = Paper, radius = 3.2f, center = Offset((x + 34).toFloat(), (y + 49).toFloat()))
    drawCircle(color = Ink, radius = 3.2f, center = Offset((x + 34).toFloat(), (y + 49).toFloat()), style = Stroke(width = 1.15f))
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
            text("${saturation.toInt()}°", innerLabel.first, innerLabel.second, 9f, Muted)
        }
        mark += step
    }

    // Neula.
    if (value != null) {
        val ratio = (value / max).coerceIn(0.0, 1.0)
        val tip = polar(cx, cy, radius - 16, ratio)
        segment(cx, cy, tip.first, tip.second, Ink, 1.5f)
    }
    drawCircle(color = Ink, radius = 3.2f, center = Offset(cx.toFloat(), cy.toFloat()))
    drawCircle(color = Ink, radius = 6.2f, center = Offset(cx.toFloat(), cy.toFloat()), style = Stroke(width = 0.8f))

    // Arvo ja kyllästyslämpö.
    drawRect(
        color = Paper,
        topLeft = Offset((cx - 42).toFloat(), (cy + 12).toFloat()),
        size = Size(84f, 23f),
        style = Stroke(width = 0.8f),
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
        color = Paper,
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
 * Piirtää lämmitys- tai lähtevän piirin kylmäpiirin alalaidalle.
 *
 * @param circuit piiri ja sen osien paikat
 * @param baseY kylmäpiirin alareunan koordinaatti
 */
private fun DrawScope.drawHydronic(circuit: HydronicCircuit, baseY: Double) {
    // Piirin taustavyöhyke.
    drawRoundRect(
        color = BandColor,
        topLeft = Offset(0f, (baseY + circuit.bandTop).toFloat()),
        size = Size(circuit.width.toFloat(), circuit.bandHeight.toFloat()),
        cornerRadius = androidx.compose.ui.geometry.CornerRadius(10f, 10f),
    )
    text(circuit.title, circuit.titleX + circuit.title.length * 3.2, baseY + circuit.top, 10f, Ink, bold = true)
    textLeft(
        circuit.medium,
        circuit.titleX + circuit.title.length * 6.4 + 10,
        baseY + circuit.top,
        9f,
        Muted,
    )
    val supply = circuit.symbols.filter { it.line == "supply" }
    val returned = circuit.symbols.filter { it.line == "return" }
    val endX = circuit.supplyEndX
    val cornerX = maxOf(endX - 14.0, circuit.supplyStartX + 60.0)
    // Lämmin lähtöputki: katkeaa osien kohdalla, jotta osat näkyvät.
    for (segment in Hydronic.pipeSegments(circuit.supplyStartX, cornerX, supply)) {
        segment(
            segment.first,
            baseY + circuit.supplyY,
            segment.second,
            baseY + circuit.supplyY,
            SupplyColor,
            1.6f,
        )
    }
    corner(cornerX, baseY + circuit.supplyY, endX, baseY + circuit.returnY, 14.0, SupplyColor)
    // Viileä paluuputki.
    for (segment in Hydronic.pipeSegments(circuit.returnStartX, cornerX, returned)) {
        segment(
            segment.first,
            baseY + circuit.returnY,
            segment.second,
            baseY + circuit.returnY,
            ReturnColor,
            1.6f,
        )
    }
    arrow(cornerX - 8.0, baseY + circuit.supplyY, SupplyColor)
    arrow(circuit.returnStartX + 8.0, baseY + circuit.returnY, ReturnColor, left = true)
    textLeft(circuit.supplyLabel, circuit.supplyStartX, baseY + circuit.supplyY - 12, 8f, Muted)
    textLeft(circuit.returnLabel, circuit.returnStartX, baseY + circuit.returnY - 12, 8f, Muted)
    textLeft(circuit.endLabel, circuit.endLabelX, baseY + circuit.supplyY + 3, 9f, Ink)
    circuit.symbols.forEach { symbol ->
        drawContext.canvas.save()
        drawContext.canvas.translate(symbol.x.toFloat(), (baseY + symbol.y).toFloat())
        hydronicSymbol(symbol.kind)
        drawContext.canvas.restore()
        text(
            symbol.label,
            symbol.x + symbol.w / 2,
            baseY + symbol.y + if (symbol.labelAbove) -6.0 else symbol.h + 12.0,
            8f,
            Muted,
        )
    }
}

/**
 * Putken kaarre: vaakasuora osuus muuttuu pystyksi ja takaisin.
 */
private fun DrawScope.corner(x1: Double, y1: Double, x2: Double, y2: Double, radius: Double, color: Color) {
    val path = Path().apply {
        moveTo(x1.toFloat(), y1.toFloat())
        quadraticTo(x2.toFloat(), y1.toFloat(), x2.toFloat(), (y1 + radius).toFloat())
        lineTo(x2.toFloat(), (y2 - radius).toFloat())
        quadraticTo(x2.toFloat(), y2.toFloat(), x1.toFloat(), y2.toFloat())
    }
    drawPath(path, color = color, style = Stroke(width = 1.6f))
}

/**
 * Piirtää piirin osan symbolin omassa koordinaatistossa.
 *
 * @param kind osan laji
 */
private fun DrawScope.hydronicSymbol(kind: HydronicSymbolKind) {
    when (kind) {
        HydronicSymbolKind.CIRCULATION_PUMP -> {
            drawCircle(color = BandColor, radius = 16f, center = Offset(19f, 19f))
            drawCircle(
                color = Ink,
                radius = 16f,
                center = Offset(19f, 19f),
                style = Stroke(width = 1.15f),
            )
            val rotor = Path().apply {
                moveTo(12f, 11f)
                lineTo(27f, 19f)
                lineTo(12f, 27f)
                close()
            }
            drawPath(rotor, color = Ink, style = Stroke(width = 1.15f))
        }

        HydronicSymbolKind.THREE_WAY_VALVE -> {
            val bowtie = Path().apply {
                moveTo(4f, 7f)
                lineTo(24f, 15f)
                lineTo(4f, 23f)
                close()
                moveTo(44f, 7f)
                lineTo(24f, 15f)
                lineTo(44f, 23f)
                close()
            }
            drawPath(bowtie, color = BandColor)
            drawPath(bowtie, color = Ink, style = Stroke(width = 1.15f))
            segment(24.0, 15.0, 24.0, 2.0, Ink, 1.15f)
            // Kolmas portti ylös ja sekoitussuunta.
            segment(20.0, 6.0, 24.0, 2.0, Ink, 1.15f)
            segment(28.0, 6.0, 24.0, 2.0, Ink, 1.15f)
        }

        HydronicSymbolKind.FLOW_RESISTANCE -> {
            val bowtie = Path().apply {
                moveTo(4f, 7f)
                lineTo(24f, 15f)
                lineTo(4f, 23f)
                close()
                moveTo(44f, 7f)
                lineTo(24f, 15f)
                lineTo(44f, 23f)
                close()
            }
            drawPath(bowtie, color = BandColor)
            drawPath(bowtie, color = Ink, style = Stroke(width = 1.15f))
            segment(8.0, 24.0, 40.0, 6.0, Ink, 0.9f)
            segment(40.0, 6.0, 33.0, 8.0, Ink, 0.9f)
            segment(40.0, 6.0, 38.0, 12.0, Ink, 0.9f)
        }

        else -> {
            drawRoundRect(
                color = BandColor,
                topLeft = Offset(4f, 4f),
                size = Size(46f, 72f),
                cornerRadius = androidx.compose.ui.geometry.CornerRadius(23f, 23f),
            )
            drawRoundRect(
                color = Ink,
                topLeft = Offset(4f, 4f),
                size = Size(46f, 72f),
                cornerRadius = androidx.compose.ui.geometry.CornerRadius(23f, 23f),
                style = Stroke(width = 1.15f),
            )
            if (kind == HydronicSymbolKind.DHW_TANK) {
                // Käyttöveden varaajassa on lämpöristukia.
                segment(6.0, 34.0, 48.0, 34.0, Ink, 0.9f)
                segment(6.0, 46.0, 48.0, 46.0, Ink, 0.9f)
            } else {
                // Paisuntunesäiliössä on ilmakolmio.
                segment(6.0, 26.0, 48.0, 26.0, Ink, 0.9f)
            }
        }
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
    drawCircle(color = Paper, radius = 3.4f, center = dot)
    drawCircle(color = Ink, radius = 3.4f, center = dot, style = Stroke(width = 1.15f))
    drawRect(
        color = Paper,
        topLeft = Offset((x - 43).toFloat(), tagY.toFloat()),
        size = Size(86f, 30f),
        style = Stroke(width = 0.8f),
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
 * Piirtää tekstin vasemman reunan mukaan.
 *
 * @param value teksti
 * @param x vasen reuna
 * @param y y-taso
 * @param size koko pikseleinä
 * @param color väri
 */
private fun DrawScope.textLeft(
    value: String,
    x: Double,
    y: Double,
    size: Float,
    color: Color,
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
        typeface = android.graphics.Typeface.create("sans-serif", android.graphics.Typeface.NORMAL)
        textAlign = android.graphics.Paint.Align.LEFT
    }
    drawContext.canvas.nativeCanvas.drawText(value, x.toFloat(), y.toFloat(), paint)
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
