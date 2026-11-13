package fi.remonttireitti.r1.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import fi.remonttireitti.r1.measurement.ProbeRole
import fi.remonttireitti.r1.measurement.ProjectRequirements
import fi.remonttireitti.r1.measurement.SensorStatus
import fi.remonttireitti.r1.testo.ChannelKind
import fi.remonttireitti.r1.ui.theme.R1Colors
import java.time.Duration
import java.time.Instant

/**
 * Tablet-sovelluksen etusivu.
 *
 * Etusivu on mittaussovellusten tapaan live-näkymä: projektin mittauspisteet
 * omina kortteinaan, paineet ympyrämittareina ja lämpötilat numeroina.
 * Alhaalla on yksi iso nappi, jolla tallennusjakso aloitetaan ja lopetetaan.
 *
 * Mittauspisteet tulevat projektista, joten sama sovellus näyttää aina
 * juuri kohteen mittauspisteet. Kaaviota ei ole: kaikki mitattu näkyy
 * suoraan näytöllä.
 *
 * @param state sovelluksen tila
 * @param onStartRecording tallennuksen aloitus
 * @param onStopRecording tallennuksen lopetus
 */
@Composable
fun LivePage(
    state: AppState,
    onStartRecording: () -> Unit,
    onStopRecording: () -> Unit,
) {
    val project = state.projects.firstOrNull { it.id == state.projectId }
    val requirements = project?.let { ProjectRequirements.required(it) }.orEmpty()

    // Mittauspisteet: projektin vaatimukset, ja ilman projektia perusjoukko.
    val roles: List<ProbeRole> = if (requirements.isNotEmpty()) {
        requirements.map { it.role }
    } else {
        listOf(
            ProbeRole.LowPressure,
            ProbeRole.HighPressure,
            ProbeRole.SuctionTemperature,
            ProbeRole.DischargeTemperature,
            ProbeRole.LiquidTemperature,
            ProbeRole.ElectricalPower,
        )
    }

    val sensors = state.effectiveSensors
    val points = roles.map { role ->
        LivePoint(
            role = role,
            label = requirements.firstOrNull { it.role == role }?.label ?: role.label,
            value = SensorStatus.valueOf(role, sensors),
            unit = unitFor(role),
            channel = channelLabel(state, role),
        )
    }
    val gauges = points.filter { it.range() != null }
    val numbers = points.filter { it.range() == null }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 14.dp, vertical = 10.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        LiveHeader(state = state)

        if (gauges.isNotEmpty()) {
            GaugeGrid(points = gauges)
        }

        if (numbers.isNotEmpty()) {
            NumberGrid(points = numbers)
        }

        // Tulokset: COP, lämpötehot ja kylmäaineen tila.
        ResultsPanel(state = state)

        Button(
            onClick = { if (state.recordingActive) onStopRecording() else onStartRecording() },
            colors = ButtonDefaults.buttonColors(
                containerColor = if (state.recordingActive) R1Colors.Danger else R1Colors.Primary,
                contentColor = Color.White,
            ),
            shape = RoundedCornerShape(10.dp),
            modifier = Modifier
                .fillMaxWidth()
                .height(58.dp),
        ) {
            Text(
                if (state.recordingActive) "LOPETA TALLENNUS" else "ALOITA TALLENNUS",
                style = MaterialTheme.typography.titleMedium,
            )
        }

        state.recordingError?.let { message ->
            Text(message, style = MaterialTheme.typography.bodySmall, color = R1Colors.Danger)
        }
    }
}

/**
 * Etusivun yläreuna: projekti, tallennuksen tila ja yhteydet.
 *
 * @param state sovelluksen tila
 */
@Composable
private fun LiveHeader(state: AppState) {
    val project = state.projects.firstOrNull { it.id == state.projectId }
    Card(
        shape = RoundedCornerShape(12.dp),
        colors = CardDefaults.cardColors(containerColor = R1Colors.BgSurface),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(modifier = Modifier.padding(14.dp)) {
            Text(
                project?.name ?: "Ei valittua projektia",
                style = MaterialTheme.typography.titleLarge,
                color = R1Colors.Text,
            )
            val details = listOfNotNull(
                project?.siteLabel?.takeIf { it.isNotBlank() },
                project?.equipmentType?.takeIf { it.isNotBlank() },
                project?.refrigerant?.takeIf { it.isNotBlank() } ?: state.refrigerant,
            )
            if (details.isNotEmpty()) {
                Text(
                    details.joinToString(" · "),
                    style = MaterialTheme.typography.bodySmall,
                    color = R1Colors.TextMuted,
                )
            }
            Spacer(modifier = Modifier.height(10.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                StatusChip(
                    label = if (state.recordingActive) "TALLENNAUS" else "VALMIINA",
                    ok = state.recordingActive,
                    detail = elapsedText(state.recordingStartedAt),
                )
                StatusChip(label = "TESTO", ok = state.testoConnected, detail = state.testoStatusText)
                StatusChip(label = "SÄHKÖ", ok = state.powerConnected, detail = "mittari")
                StatusChip(label = "PILVI", ok = state.cloudConnected, detail = state.shareStatusText)
            }
        }
    }
}

/**
 * Tilan merkki etusivulla.
 *
 * @param label merkin nimi
 * @param ok onko tila kunnossa
 * @param detail lisätieto
 */
@Composable
private fun StatusChip(label: String, ok: Boolean, detail: String) {
    val color = if (ok) R1Colors.Success else R1Colors.TextSubtle
    Column(
        modifier = Modifier
            .clip(RoundedCornerShape(8.dp))
            .background(R1Colors.BgSubtle)
            .padding(horizontal = 10.dp, vertical = 6.dp),
    ) {
        Text(label, style = MaterialTheme.typography.labelSmall, color = color)
        Text(
            detail,
            style = MaterialTheme.typography.labelSmall,
            color = R1Colors.TextMuted,
            maxLines = 1,
        )
    }
}

/**
 * Painemittareiden ruudukka.
 *
 * @param points näytettävät painepisteet
 */
@Composable
private fun GaugeGrid(points: List<LivePoint>) {
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        points.chunked(2).forEach { row ->
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                row.forEach { point ->
                    GaugeCard(point = point, modifier = Modifier.weight(1f))
                }
                if (row.size == 1) Spacer(modifier = Modifier.weight(1f))
            }
        }
    }
}

/**
 * Yksi painemittari.
 *
 * @param point näytettävä piste
 * @param modifier asettelu
 */
@Composable
private fun GaugeCard(point: LivePoint, modifier: Modifier = Modifier) {
    val range = point.range() ?: return
    val fraction = if (range.second > range.first) {
        ((point.value ?: range.first) - range.first) / (range.second - range.first)
    } else {
        0.0
    }
    val shown = fraction.coerceIn(0.0, 1.0).toFloat()
    val valueColor = if (point.value == null) R1Colors.TextSubtle else R1Colors.PrimaryText

    Card(
        shape = RoundedCornerShape(12.dp),
        colors = CardDefaults.cardColors(containerColor = R1Colors.BgSurface),
        modifier = modifier,
    ) {
        Column(modifier = Modifier.padding(12.dp)) {
            Text(
                point.label,
                style = MaterialTheme.typography.bodyMedium,
                color = R1Colors.Text,
                maxLines = 1,
            )
            if (point.channel.isNotBlank()) {
                Text(
                    point.channel,
                    style = MaterialTheme.typography.labelSmall,
                    color = R1Colors.TextSubtle,
                    maxLines = 1,
                )
            }
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .aspectRatio(1.35f),
                contentAlignment = Alignment.Center,
            ) {
                Canvas(modifier = Modifier.fillMaxWidth().aspectRatio(1f)) {
                    val stroke = 12.dp.toPx()
                    val inset = stroke / 2f
                    val arcSize = Size(size.width - stroke, size.height - stroke)
                    drawArc(
                        color = R1Colors.BgSubtle,
                        startAngle = 135f,
                        sweepAngle = 270f,
                        useCenter = false,
                        topLeft = Offset(inset, inset),
                        size = arcSize,
                        style = Stroke(width = stroke, cap = StrokeCap.Round),
                    )
                    drawArc(
                        color = valueColor,
                        startAngle = 135f,
                        sweepAngle = 270f * shown,
                        useCenter = false,
                        topLeft = Offset(inset, inset),
                        size = arcSize,
                        style = Stroke(width = stroke, cap = StrokeCap.Round),
                    )
                }
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Text(
                        point.value?.let { fiNumber(it, 2) } ?: "—",
                        style = MaterialTheme.typography.headlineSmall,
                        color = R1Colors.Text,
                        fontFamily = FontFamily.Monospace,
                    )
                    Text(point.unit, style = MaterialTheme.typography.labelSmall, color = R1Colors.TextMuted)
                }
            }
            Row(modifier = Modifier.fillMaxWidth()) {
                Text(
                    fiNumber(range.first, 0),
                    style = MaterialTheme.typography.labelSmall,
                    color = R1Colors.TextSubtle,
                    modifier = Modifier.weight(1f),
                )
                Text(
                    fiNumber(range.second, 0),
                    style = MaterialTheme.typography.labelSmall,
                    color = R1Colors.TextSubtle,
                    textAlign = TextAlign.End,
                    modifier = Modifier.weight(1f),
                )
            }
        }
    }
}

/**
 * Muiden mittauspisteiden ruudukka: lämpötilat, virtaukset ja sähkö.
 *
 * @param points näytettävät pisteet
 */
@Composable
private fun NumberGrid(points: List<LivePoint>) {
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        points.chunked(2).forEach { row ->
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                row.forEach { point ->
                    NumberCard(point = point, modifier = Modifier.weight(1f))
                }
                if (row.size == 1) Spacer(modifier = Modifier.weight(1f))
            }
        }
    }
}

/**
 * Yksi arvokortti.
 *
 * @param point näytettävä piste
 * @param modifier asettelu
 */
@Composable
private fun NumberCard(point: LivePoint, modifier: Modifier = Modifier) {
    Card(
        shape = RoundedCornerShape(12.dp),
        colors = CardDefaults.cardColors(containerColor = R1Colors.BgSurface),
        modifier = modifier,
    ) {
        Column(modifier = Modifier.padding(12.dp)) {
            Text(
                point.label,
                style = MaterialTheme.typography.bodyMedium,
                color = R1Colors.Text,
                maxLines = 2,
            )
            if (point.channel.isNotBlank()) {
                Text(
                    point.channel,
                    style = MaterialTheme.typography.labelSmall,
                    color = R1Colors.TextSubtle,
                    maxLines = 1,
                )
            }
            Spacer(modifier = Modifier.height(6.dp))
            Row(verticalAlignment = Alignment.Bottom) {
                Text(
                    point.value?.let { fiNumber(it, 2) } ?: "—",
                    style = MaterialTheme.typography.headlineSmall,
                    color = if (point.value == null) R1Colors.TextSubtle else R1Colors.Text,
                    fontFamily = FontFamily.Monospace,
                )
                Spacer(modifier = Modifier.width(4.dp))
                Text(point.unit, style = MaterialTheme.typography.labelSmall, color = R1Colors.TextMuted)
            }
        }
    }
}

/**
 * Etusivun mittauspiste.
 *
 * @param role anturin rooli
 * @param label mittauspisteen nimi
 * @param value mitattu arvo
 * @param unit yksikkö
 * @param channel anturin tunniste
 */
private data class LivePoint(
    val role: ProbeRole,
    val label: String,
    val value: Double?,
    val unit: String,
    val channel: String,
) {
    /**
     * Mittarin ala- ja yläraja.
     *
     * Paineille näytetään ympyrämittari, muille pelkkä luku.
     */
    fun range(): Pair<Double, Double>? = when (role) {
        ProbeRole.LowPressure -> 0.0 to 15.0
        ProbeRole.HighPressure -> 0.0 to 40.0
        ProbeRole.VacuumPressure -> -1.0 to 0.0
        else -> null
    }
}

/**
 * Mittauspisteen yksikkö.
 *
 * @param role anturin rooli
 */
private fun unitFor(role: ProbeRole): String = when (role) {
    ProbeRole.AirVolumeFlow, ProbeRole.CondAirVolumeFlow -> "m³/h"
    ProbeRole.WaterFlow, ProbeRole.CondWaterFlow -> "l/min"
    ProbeRole.AirVelocity, ProbeRole.CondAirVelocity -> "m/s"
    ProbeRole.ElectricalPower -> "kW"
    ProbeRole.ElectricalCurrent -> "A"
    ProbeRole.ElectricalVoltage -> "V"
    ProbeRole.ElectricalPowerFactor -> ""
    else -> when (role.kind) {
        ChannelKind.Pressure -> "bar"
        ChannelKind.Temperature -> "°C"
        ChannelKind.Velocity -> "m/s"
        ChannelKind.VolumeFlow -> "m³/h"
        ChannelKind.Humidity -> "%"
        ChannelKind.DewPoint -> "°C"
        ChannelKind.Power -> "kW"
        ChannelKind.Current -> "A"
        ChannelKind.Voltage -> "V"
        ChannelKind.PowerFactor -> ""
        else -> ""
    }
}

/**
 * Anturin tunniste mittauspisteen otsikon alle.
 *
 * @param state sovelluksen tila
 * @param role anturin rooli
 */
private fun channelLabel(state: AppState, role: ProbeRole): String {
    val key = state.channelRoles.entries.firstOrNull { it.value == role }?.key ?: return ""
    val serial = key.substringBefore('#')
    val channel = key.substringAfter('#')
    val model = state.testoProbes.firstOrNull { it.serial == serial }?.model
    return if (model.isNullOrBlank()) channel else "$model · $channel"
}

/**
 * Tallennuksen kulunut aika.
 *
 * @param started aloitusaika
 */
private fun elapsedText(started: Instant?): String {
    if (started == null) return "00:00:00"
    val seconds = Duration.between(started, Instant.now()).seconds.coerceAtLeast(0)
    return "%02d:%02d:%02d".format(seconds / 3600, (seconds % 3600) / 60, seconds % 60)
}
