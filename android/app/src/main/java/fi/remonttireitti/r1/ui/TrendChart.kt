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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExposedDropdownMenuBox
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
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
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.dp
import fi.remonttireitti.r1.measurement.HistoryPoint
import fi.remonttireitti.r1.measurement.TrendChartCopy
import fi.remonttireitti.r1.measurement.TrendMetric
import fi.remonttireitti.r1.measurement.TrendScale
import fi.remonttireitti.r1.ui.theme.R1Colors

/**
 * Mittauksen trendikaavio.
 *
 * Näkymä on sama kuin bc-smartappin verkko-UI:ssa: otsikko, selite,
 * mittarin valinta, neljä vaakaviivaa arvoineen, aikaleimat, selkäteksti ja
 * selitys. Mittarit ovat samat samoin nimillä ja yksiköillä.
 *
 * @param history mittauksen historia (vanhin ensin)
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun TrendChartCard(history: List<HistoryPoint>) {
    // Web-UI:n oletusmittari on imukaasun lämpötila.
    var metric by remember { mutableStateOf(TrendMetric.TSuctionC) }
    var metricOpen by remember { mutableStateOf(false) }

    PanelCard(title = TrendChartCopy.TITLE) {
        Text(
            TrendChartCopy.SUBTITLE,
            style = MaterialTheme.typography.bodySmall,
            color = R1Colors.TextMuted,
        )

        Spacer(modifier = Modifier.height(10.dp))

        MetricSelector(
            metric = metric,
            expanded = metricOpen,
            onExpandedChange = { metricOpen = it },
            onSelect = {
                metric = it
                metricOpen = false
            },
        )

        Spacer(modifier = Modifier.height(12.dp))

        // Sarja: valitun mittarin arvot niillä hetkillä, joissa arvo on olemassa.
        val series = history.mapNotNull { point ->
            metric.value(point)?.let { point.tMillis to it }
        }

        if (history.isEmpty()) {
            EmptyChart(TrendChartCopy.EMPTY)
            return@PanelCard
        }

        if (series.isEmpty()) {
            EmptyChart(TrendChartCopy.EMPTY_FOR_METRIC)
            return@PanelCard
        }

        TrendCanvas(series = series)

        Spacer(modifier = Modifier.height(8.dp))

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                TrendChartCopy.legend(metric, series.size),
                style = MaterialTheme.typography.labelSmall,
                color = R1Colors.TextSecondary,
            )
            Text(
                TrendChartCopy.sourceCount(history.size),
                style = MaterialTheme.typography.labelSmall,
                color = R1Colors.TextSubtle,
            )
        }

        Spacer(modifier = Modifier.height(6.dp))

        Text(
            TrendChartCopy.EXPLANATION,
            style = MaterialTheme.typography.bodySmall,
            color = R1Colors.TextSubtle,
        )
    }
}

/** Tyhjä kaavion alue selitteineen. */
@Composable
private fun EmptyChart(message: String) {
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .height(200.dp)
            .clip(RoundedCornerShape(10.dp))
            .background(R1Colors.BgMuted),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            message,
            style = MaterialTheme.typography.bodySmall,
            color = R1Colors.TextSubtle,
        )
    }
}

/**
 * Mittarin valinta.
 *
 * Pudotusvalikko, jossa mittarit ovet samassa järjestyksessä kuin
 * bc-smartappin verkko-UI:ssa.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun MetricSelector(
    metric: TrendMetric,
    expanded: Boolean,
    onExpandedChange: (Boolean) -> Unit,
    onSelect: (TrendMetric) -> Unit,
) {
    Column {
        Text(
            TrendChartCopy.METRIC_LABEL,
            style = MaterialTheme.typography.labelSmall,
            color = R1Colors.TextMuted,
        )
        Spacer(modifier = Modifier.height(4.dp))
        ExposedDropdownMenuBox(
            expanded = expanded,
            onExpandedChange = onExpandedChange,
        ) {
            OutlinedTextField(
                value = metric.label,
                onValueChange = {},
                readOnly = true,
                singleLine = true,
                modifier = Modifier
                    .fillMaxWidth()
                    .menuAnchor(),
            )
            ExposedDropdownMenu(
                expanded = expanded,
                onDismissRequest = { onExpandedChange(false) },
            ) {
                TrendMetric.entries.forEach { option ->
                    DropdownMenuItem(
                        text = { Text(option.label) },
                        onClick = { onSelect(option) },
                    )
                }
            }
        }
    }
}

/**
 * Kaavion piirto.
 *
 * @param series piirrettävät pisteet (aika, arvo)
 */
@Composable
private fun TrendCanvas(series: List<Pair<Long, Double>>) {
    val textMeasurer = rememberTextMeasurer()
    val axisStyle = MaterialTheme.typography.labelSmall.copy(color = R1Colors.TextSubtle)
    val timeStyle = MaterialTheme.typography.labelSmall.copy(color = R1Colors.TextSubtle)

    val scale = TrendScale.of(series.map { it.second })
    val timeStart = series.first().first.toDouble()
    val timeEnd = series.last().first.toDouble()
    val timeSpan = (timeEnd - timeStart).takeIf { it > 0.0 } ?: 1.0

    Canvas(
        modifier = Modifier
            .fillMaxWidth()
            .height(220.dp)
            .clip(RoundedCornerShape(10.dp))
            .background(R1Colors.BgMuted),
    ) {
        // Arvot vasemmalla, kuten verkko-UI:ssa.
        val labelWidth = 52.dp.toPx()
        val bottomHeight = 18.dp.toPx()
        val plotLeft = labelWidth
        val plotRight = size.width
        val plotTop = 6.dp.toPx()
        val plotBottom = size.height - bottomHeight

        // Neljä vaakaviivaa ja niiden arvot (ylhäältä alas).
        for (index in 0..TrendScale.GRIDLINES) {
            val y = plotTop + (plotBottom - plotTop) * index / TrendScale.GRIDLINES
            drawLine(
                color = R1Colors.Border,
                start = Offset(plotLeft, y),
                end = Offset(plotRight, y),
                strokeWidth = 1f,
            )
            val text = TrendChartCopy.formatAxisValue(scale.gridValue(index))
            val layout = textMeasurer.measure(text, axisStyle)
            drawText(
                textLayoutResult = layout,
                topLeft = Offset(
                    x = (plotLeft - 6.dp.toPx() - layout.size.width).coerceAtLeast(0f),
                    y = y - layout.size.height / 2f,
                ),
            )
        }

        drawSeries(series, scale, timeStart, timeSpan, plotLeft, plotRight, plotTop, plotBottom)

        // Aikaleimat: aloitusaika vasemmalla, lopputaika oikealla.
        val startText = TrendChartCopy.formatClock(series.first().first)
        val startLayout = textMeasurer.measure(startText, timeStyle)
        drawText(
            textLayoutResult = startLayout,
            topLeft = Offset(plotLeft, plotBottom + 2.dp.toPx()),
        )
        val endText = TrendChartCopy.formatClock(series.last().first)
        val endLayout = textMeasurer.measure(endText, timeStyle)
        drawText(
            textLayoutResult = endLayout,
            topLeft = Offset(
                x = (plotRight - endLayout.size.width).coerceAtLeast(plotLeft),
                y = plotBottom + 2.dp.toPx(),
            ),
        )
    }
}

/** Piirtää sarjan: viiva ja pisteet. */
private fun DrawScope.drawSeries(
    series: List<Pair<Long, Double>>,
    scale: TrendScale,
    timeStart: Double,
    timeSpan: Double,
    plotLeft: Float,
    plotRight: Float,
    plotTop: Float,
    plotBottom: Float,
) {
    if (series.isEmpty()) return

    val plotWidth = plotRight - plotLeft
    val plotHeight = plotBottom - plotTop

    val path = Path()
    series.forEachIndexed { index, (time, value) ->
        // Yksittäinen piste sijoitetaan keskelle, jotta kaavio ei näytä
        // tyhjältä (sama kuin verkko-UI:ssa).
        val x = if (series.size == 1) {
            plotLeft + plotWidth / 2f
        } else {
            plotLeft + plotWidth * ((time - timeStart) / timeSpan).toFloat()
        }
        val y = plotBottom - plotHeight * ((value - scale.min) / scale.span).toFloat()
        if (index == 0) path.moveTo(x, y) else path.lineTo(x, y)
    }
    drawPath(path, color = R1Colors.Primary, style = Stroke(width = 3f))

    series.forEach { (time, value) ->
        val x = if (series.size == 1) {
            plotLeft + plotWidth / 2f
        } else {
            plotLeft + plotWidth * ((time - timeStart) / timeSpan).toFloat()
        }
        val y = plotBottom - plotHeight * ((value - scale.min) / scale.span).toFloat()
        drawCircle(color = R1Colors.Primary, radius = 3.5f, center = Offset(x, y))
    }
}
