package fi.remonttireitti.r1.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import fi.remonttireitti.r1.cop.LogPhDiagram
import fi.remonttireitti.r1.cop.RefrigerantProperties
import fi.remonttireitti.r1.cop.RefrigerantTableLoader
import fi.remonttireitti.r1.measurement.LogPhAvailability
import fi.remonttireitti.r1.ui.theme.R1Colors
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlin.math.log10

/**
 * Log p - h -kaavio omana sivuna.
 *
 * Kaavio näyttää kylmäaineen tilan kierroksen: imukaasu (1), kuumakaasu (2),
 * nestelinja (3) ja paisuntaventtiilin jälkeen (4). Pisteiden entalpiat
 * antavat ominaisjäähdytystehon, puristustyön ja ominaislauhdutustehon sekä
 * piirin COPit.
 *
 * @param state sovelluksen tila
 */
@Composable
fun LogPhPage(state: AppState) {
    val fluid = state.refrigerant
    val context = LocalContext.current
    var curves by remember { mutableStateOf<List<LogPhDiagram.Point>>(emptyList()) }
    var properties by remember { mutableStateOf<RefrigerantProperties?>(null) }

    LaunchedEffect(fluid) {
        val loaded = withContext(Dispatchers.IO) {
            val tables = RefrigerantTableLoader.load(context)
            RefrigerantProperties(tables) to LogPhDiagram.buildCurves(fluid, RefrigerantProperties(tables))
        }
        properties = loaded.first
        curves = loaded.second
    }

    val sensors = state.effectiveSensors
    val pLow = sensors.pLowBarG
    val pHigh = sensors.pHighBarG
    val tSuction = sensors.tSuctionC
    val tDischarge = sensors.tDischargeC

    val props = properties
    val measured: List<LogPhDiagram.Point> = remember(props, pLow, pHigh, tSuction, tDischarge) {
        if (props == null || pLow == null || pHigh == null || tSuction == null || tDischarge == null) {
            emptyList()
        } else {
            val lowAbs = pLow + 1.01325
            val highAbs = pHigh + 1.01325
            val dewLow = props.saturationTemperature(fluid, lowAbs, bubble = false)
            val dewHigh = props.saturationTemperature(fluid, highAbs, bubble = false)
            val h1 = props.superheatedEnthalpy(fluid, lowAbs, tSuction - dewLow)
            val h2 = props.superheatedEnthalpy(fluid, highAbs, tDischarge - dewHigh)
            val h3 = props.saturatedLiquidEnthalpy(fluid, highAbs)
            listOf(
                LogPhDiagram.Point(h1, lowAbs, onSaturationCurve = false, label = "1 Imukaasu"),
                LogPhDiagram.Point(h2, highAbs, onSaturationCurve = false, label = "2 Kuumakaasu"),
                LogPhDiagram.Point(h3, highAbs, onSaturationCurve = false, label = "3 Nestelinja"),
                LogPhDiagram.Point(h3, lowAbs, onSaturationCurve = false, label = "4 Paisuntaventtiilin jälkeen"),
            )
        }
    }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 14.dp, vertical = 10.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Card(
            shape = RoundedCornerShape(12.dp),
            colors = CardDefaults.cardColors(containerColor = R1Colors.BgSurface),
            modifier = Modifier.fillMaxWidth(),
        ) {
            Column(modifier = Modifier.padding(14.dp)) {
                Text(
                    "Log p-h -kaavio",
                    style = MaterialTheme.typography.titleMedium,
                    color = R1Colors.Text,
                )
                WebHintText(
                    "Pystyakselilla paine logaritmisella asteikolla, vaakakselilla entalpia. " +
                        "Pisteet: 1 imukaasu, 2 kuumakaasu, 3 nestelinja, 4 paisuntaventtiilin jälkeen.",
                    style = MaterialTheme.typography.bodySmall,
                    color = R1Colors.TextMuted,
                )
                Spacer(modifier = Modifier.height(10.dp))
                if (curves.isEmpty() || measured.isEmpty()) {
                    val missing = LogPhAvailability.missing(sensors)
                    Text(
                        if (missing.isEmpty()) {
                            "Kaavio odottaa kylmäaineen ominaisuuksia."
                        } else {
                            "Kaavion piirtämiseen tarvitaan: ${missing.joinToString(", ")}."
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = R1Colors.TextSubtle,
                    )
                } else {
                    LogPhCanvas(curves = curves, measured = measured)
                }
            }
        }

        val h1 = measured.getOrNull(0)?.enthalpyKjKg
        val h2 = measured.getOrNull(1)?.enthalpyKjKg
        val h3 = measured.getOrNull(2)?.enthalpyKjKg
        if (h1 != null && h2 != null && h3 != null) {
            val q0 = h1 - h3
            val work = h2 - h1
            val qc = h2 - h3
            Card(
                shape = RoundedCornerShape(12.dp),
                colors = CardDefaults.cardColors(containerColor = R1Colors.BgSurface),
                modifier = Modifier.fillMaxWidth(),
            ) {
                Column(modifier = Modifier.padding(14.dp)) {
                    Text("Piirin suureet", style = MaterialTheme.typography.titleMedium, color = R1Colors.Text)
                    Spacer(modifier = Modifier.height(8.dp))
                    Row(modifier = Modifier.fillMaxWidth()) {
                        LogPhValue("Ominaisjäähdytysteho q0", "${fiNumber(q0, 1)} kJ/kg", Modifier.weight(1f))
                        LogPhValue("Ominaispuristustyö w", "${fiNumber(work, 1)} kJ/kg", Modifier.weight(1f))
                    }
                    Spacer(modifier = Modifier.height(8.dp))
                    Row(modifier = Modifier.fillMaxWidth()) {
                        LogPhValue("Ominaislauhdutusteho qc", "${fiNumber(qc, 1)} kJ/kg", Modifier.weight(1f))
                        LogPhValue(
                            "Jäähdytys-COP",
                            if (work > 0) fiNumber(q0 / work, 2) else "—",
                            Modifier.weight(1f),
                        )
                    }
                    Spacer(modifier = Modifier.height(8.dp))
                    Row(modifier = Modifier.fillMaxWidth()) {
                        LogPhValue(
                            "Lämmitys-COP",
                            if (work > 0) fiNumber(qc / work, 2) else "—",
                            Modifier.weight(1f),
                        )
                        LogPhValue(
                            "Mitattu COP",
                            state.cop?.cop?.let { fiNumber(it, 2) } ?: "—",
                            Modifier.weight(1f),
                        )
                    }
                }
            }
        }
    }
}

/**
 * Yksi arvo log p - h -kaavion yhteydessä.
 *
 * @param label arvon nimi
 * @param value arvo
 * @param modifier asettelu
 */
@Composable
private fun LogPhValue(label: String, value: String, modifier: Modifier = Modifier) {
    Column(modifier = modifier.padding(vertical = 2.dp)) {
        Text(label, style = MaterialTheme.typography.labelSmall, color = R1Colors.TextMuted)
        Text(value, style = MaterialTheme.typography.bodyLarge, color = R1Colors.Text, fontFamily = FontFamily.Monospace)
    }
}

/**
 * Kaavion piirto.
 *
 * @param curves kylläinen kaari ja ylikuuma käyrä
 * @param measured mitatut pisteet
 */
@Composable
private fun LogPhCanvas(
    curves: List<LogPhDiagram.Point>,
    measured: List<LogPhDiagram.Point>,
) {
    val saturation = curves.filter { it.onSaturationCurve }.chunked(2).filter { it.size == 2 }
    val superheat = curves.filter { !it.onSaturationCurve }
    val all = curves + measured

    val hMin = all.minOf { it.enthalpyKjKg }
    val hMax = all.maxOf { it.enthalpyKjKg }
    val pMin = all.minOf { it.pressureBarAbs }.coerceAtLeast(0.1)
    val pMax = all.maxOf { it.pressureBarAbs }
    val logMin = log10(pMin)
    val logMax = log10(pMax.coerceAtLeast(pMin * 1.5))

    // Värit nostetaan ennen piirrostä: piirroslohko ei ole @Composable.
    val domeColor = R1Colors.BgSubtle
    val superheatColor = R1Colors.Border
    val cycleColor = R1Colors.PrimaryText

    Box(
        modifier = Modifier
            .fillMaxWidth()
            .height(320.dp)
            .clip(RoundedCornerShape(10.dp))
            .background(R1Colors.BgInset),
    ) {
        Canvas(modifier = Modifier.fillMaxWidth().height(320.dp)) {
            val width = size.width
            val height = size.height
            val hSpan = (hMax - hMin).takeIf { it > 0 } ?: 1.0

            fun xOf(enthalpy: Double): Float =
                (12f + ((enthalpy - hMin) / hSpan) * (width - 24f)).toFloat()

            fun yOf(pressure: Double): Float {
                val ratio = (logMax - log10(pressure.coerceAtLeast(0.1))) / (logMax - logMin)
                return (12f + ratio * (height - 24f)).toFloat()
            }

            // Kylläinen kaari: vasemmalla kylläinen neste, oikealla kylläinen höyry.
            if (saturation.isNotEmpty()) {
                val dome = Path()
                dome.moveTo(xOf(saturation.first()[0].enthalpyKjKg), yOf(saturation.first()[0].pressureBarAbs))
                saturation.forEach { pair ->
                    dome.lineTo(xOf(pair[0].enthalpyKjKg), yOf(pair[0].pressureBarAbs))
                }
                saturation.reversed().forEach { pair ->
                    dome.lineTo(xOf(pair[1].enthalpyKjKg), yOf(pair[1].pressureBarAbs))
                }
                dome.close()
                drawPath(dome, color = domeColor)
            }

            // Ylikuuma käyrä.
            if (superheat.size > 1) {
                val path = Path()
                superheat.forEachIndexed { index, point ->
                    val x = xOf(point.enthalpyKjKg)
                    val y = yOf(point.pressureBarAbs)
                    if (index == 0) path.moveTo(x, y) else path.lineTo(x, y)
                }
                drawPath(path, color = superheatColor, style = Stroke(width = 2f))
            }

            // Mitattu kierto: 1 -> 2 -> 3 -> 4.
            if (measured.size >= 4) {
                val cycle = Path()
                measured.forEachIndexed { index, point ->
                    val x = xOf(point.enthalpyKjKg)
                    val y = yOf(point.pressureBarAbs)
                    if (index == 0) cycle.moveTo(x, y) else cycle.lineTo(x, y)
                }
                cycle.close()
                drawPath(cycle, color = cycleColor, style = Stroke(width = 4f, cap = StrokeCap.Round))
                measured.forEach { point ->
                    drawCircle(
                        color = cycleColor,
                        radius = 7f,
                        center = Offset(xOf(point.enthalpyKjKg), yOf(point.pressureBarAbs)),
                    )
                }
            }
        }
    }
}
