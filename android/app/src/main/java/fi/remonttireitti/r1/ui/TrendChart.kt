package fi.remonttireitti.r1.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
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
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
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
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.unit.dp
import fi.remonttireitti.r1.measurement.HistoryPoint
import fi.remonttireitti.r1.measurement.TrendMetric
import fi.remonttireitti.r1.ui.theme.R1Colors
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter

/**
 * Mittauksen trendikaavio.
 *
 * Näyttää mittauksen aikana kerätyt pisteet viivakkona. Käyttäjä valitsee
 * näytettävän mittarin napista; ilman lämpötiloissa näkyvät molemmat puolet
 * (sisään ja ulos).
 *
 * @param history mittauksen historia (vanhin ensin)
 */
@Composable
fun TrendChartCard(history: List<HistoryPoint>) {
    var metric by remember { mutableStateOf(TrendMetric.CoolingCapacity) }

    PanelCard(title = "Käyrä") {
        MetricSelector(metric = metric, onSelect = { metric = it })

        Spacer(modifier = Modifier.height(12.dp))

        val primary = history.mapNotNull { point ->
            metric.primary(point)?.let { point.tMillis to it }
        }
        val secondary = history.mapNotNull { point ->
            metric.secondary(point)?.let { point.tMillis to it }
        }

        if (primary.isEmpty()) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(200.dp)
                    .clip(RoundedCornerShape(10.dp))
                    .background(R1Colors.BgMuted),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    "Ei vielä mittauspisteitä - aloita mittaus",
                    style = MaterialTheme.typography.bodySmall,
                    color = R1Colors.TextSubtle,
                )
            }
            return@PanelCard
        }

        val values = primary.map { it.second } + secondary.map { it.second }
        val minValue = values.min()
        val maxValue = values.max()

        TrendCanvas(primary = primary, secondary = secondary)

        Spacer(modifier = Modifier.height(8.dp))

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Text(
                "max ${formatNumber(maxValue, 2)} ${metric.unit}".trim(),
                style = MaterialTheme.typography.labelSmall,
                color = R1Colors.TextSubtle,
            )
            Text(
                "min ${formatNumber(minValue, 2)} ${metric.unit}".trim(),
                style = MaterialTheme.typography.labelSmall,
                color = R1Colors.TextSubtle,
            )
        }

        Spacer(modifier = Modifier.height(2.dp))

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Text(
                formatClock(primary.first().first),
                style = MaterialTheme.typography.labelSmall,
                color = R1Colors.TextSubtle,
            )
            Text(
                formatClock(primary.last().first),
                style = MaterialTheme.typography.labelSmall,
                color = R1Colors.TextSubtle,
            )
        }

        if (metric.secondaryLabel() != null) {
            Spacer(modifier = Modifier.height(6.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                LegendDot(color = R1Colors.Primary, text = "${metric.primaryLabel()}")
                LegendDot(color = R1Colors.Success, text = "${metric.secondaryLabel()}")
            }
        }
    }
}

/** Mittarin valintapainikot. */
@Composable
private fun MetricSelector(metric: TrendMetric, onSelect: (TrendMetric) -> Unit) {
    val metrics = TrendMetric.entries
    Column {
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            metrics.take(3).forEach { entry ->
                MetricButton(entry, metric, onSelect)
            }
        }
        Spacer(modifier = Modifier.height(6.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            metrics.drop(3).forEach { entry ->
                MetricButton(entry, metric, onSelect)
            }
        }
    }
}

/** Yksi mittarin valintapainike. */
@Composable
private fun MetricButton(
    entry: TrendMetric,
    selected: TrendMetric,
    onSelect: (TrendMetric) -> Unit,
) {
    val active = entry == selected
    Text(
        entry.label,
        style = MaterialTheme.typography.labelSmall,
        color = if (active) Color.White else R1Colors.TextSecondary,
        modifier = Modifier
            .clip(RoundedCornerShape(14.dp))
            .background(if (active) R1Colors.Primary else R1Colors.BgMuted)
            .border(
                1.dp,
                if (active) R1Colors.Primary else R1Colors.Border,
                RoundedCornerShape(14.dp),
            )
            .clickable { onSelect(entry) }
            .padding(horizontal = 12.dp, vertical = 7.dp),
    )
}

/** Värikuvake: kertoo käyttäjälle, mikä sarja on kumpi. */
@Composable
private fun LegendDot(color: Color, text: String) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Box(
            modifier = Modifier
                .width(10.dp)
                .height(10.dp)
                .clip(RoundedCornerShape(5.dp))
                .background(color),
        )
        Spacer(modifier = Modifier.width(5.dp))
        Text(
            text,
            style = MaterialTheme.typography.labelSmall,
            color = R1Colors.TextSubtle,
        )
    }
}

/**
 * Kaavion piirto.
 *
 * @param primary ensimmäinen sarja (aika, arvo)
 * @param secondary toinen sarja (aika, arvo), voi olla tyhjä
 */
@Composable
private fun TrendCanvas(
    primary: List<Pair<Long, Double>>,
    secondary: List<Pair<Long, Double>>,
) {
    val allValues = primary.map { it.second } + secondary.map { it.second }
    val minValue = allValues.min()
    val maxValue = allValues.max()
    val valueSpan = (maxValue - minValue).takeIf { it > 0.000001 } ?: 1.0

    val timeStart = primary.first().first.toDouble()
    val timeEnd = primary.last().first.toDouble()
    val timeSpan = (timeEnd - timeStart).takeIf { it > 0.0 } ?: 1.0

    Canvas(
        modifier = Modifier
            .fillMaxWidth()
            .height(200.dp)
            .clip(RoundedCornerShape(10.dp))
            .background(R1Colors.BgMuted),
    ) {
        // Vaakarajat helpottavat arvojen lukemista.
        for (line in 1..3) {
            val y = size.height * line / 4f
            drawLine(
                color = R1Colors.Border,
                start = Offset(0f, y),
                end = Offset(size.width, y),
                strokeWidth = 1f,
            )
        }

        drawSeries(primary, minValue, valueSpan, timeStart, timeSpan, R1Colors.Primary)
        if (secondary.isNotEmpty()) {
            drawSeries(secondary, minValue, valueSpan, timeStart, timeSpan, R1Colors.Success)
        }
    }
}

/** Piirtää yhden sarjan: viiva ja pisteet. */
private fun DrawScope.drawSeries(
    points: List<Pair<Long, Double>>,
    minValue: Double,
    valueSpan: Double,
    timeStart: Double,
    timeSpan: Double,
    color: Color,
) {
    if (points.isEmpty()) return

    val path = Path()
    points.forEachIndexed { index, (time, value) ->
        val x = size.width * ((time - timeStart) / timeSpan).toFloat()
        val y = size.height * (1f - ((value - minValue) / valueSpan).toFloat())
        if (index == 0) path.moveTo(x, y) else path.lineTo(x, y)
    }
    drawPath(path, color = color, style = Stroke(width = 3f))

    points.forEach { (time, value) ->
        val x = size.width * ((time - timeStart) / timeSpan).toFloat()
        val y = size.height * (1f - ((value - minValue) / valueSpan).toFloat())
        drawCircle(color = color, radius = 3.5f, center = Offset(x, y))
    }
}

/** Muotoilee kellonajan (HH:mm:ss). */
private fun formatClock(millis: Long): String =
    DateTimeFormatter.ofPattern("HH:mm:ss")
        .withZone(ZoneId.systemDefault())
        .format(Instant.ofEpochMilli(millis))
