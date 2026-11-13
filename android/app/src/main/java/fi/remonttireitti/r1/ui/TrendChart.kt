package fi.remonttireitti.r1.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.dp
import fi.remonttireitti.r1.measurement.HistoryPoint
import fi.remonttireitti.r1.measurement.TrendChartCopy
import fi.remonttireitti.r1.measurement.TrendGroup
import fi.remonttireitti.r1.measurement.TrendGroups
import fi.remonttireitti.r1.measurement.TrendScale
import fi.remonttireitti.r1.measurement.TrendSeries
import fi.remonttireitti.r1.ui.theme.R1Colors
import android.graphics.Color as AndroidColor

/**
 * Mittauksen trendikaavio.
 *
 * Näkymä on sama kuin bc-smartappin verkko-UI:ssa: kaikki online-mittarit
 * näkyvät automaattisesti, myös lasketut arvot. Mittarit on jaettu
 * mittausryhmiin (kylmäaine, höyrystinpuoli, lauhdutinpuoli, sähkö, laskenta)
 * ja jokainen ryhmä piirtyy omana kaaviovirranaan. Käsin syötetyt arvot eivät
 * kuulu trendiin.
 *
 * @param history mittauksen historia (vanhin ensin)
 */
@Composable
fun TrendChartCard(history: List<HistoryPoint>) {
    PanelCard(title = TrendChartCopy.TITLE) {
        Text(
            TrendChartCopy.SUBTITLE,
            style = MaterialTheme.typography.bodySmall,
            color = R1Colors.TextMuted,
        )

        Spacer(modifier = Modifier.height(10.dp))

        val groups = remember(history) { TrendGroups.build(history) }

        if (history.isEmpty()) {
            EmptyChart(TrendChartCopy.EMPTY)
            return@PanelCard
        }

        if (groups.isEmpty()) {
            EmptyChart(TrendChartCopy.EMPTY_GROUP)
            return@PanelCard
        }

        groups.forEach { group ->
            TrendGroupChart(group = group)
            Spacer(modifier = Modifier.height(14.dp))
        }

        val sampleCount = groups.sumOf { group -> group.allPoints().size }
        Text(
            TrendChartCopy.summary(sampleCount, groups.size),
            style = MaterialTheme.typography.labelSmall,
            color = R1Colors.TextSecondary,
        )

        Spacer(modifier = Modifier.height(6.dp))

        Text(
            TrendChartCopy.EXPLANATION,
            style = MaterialTheme.typography.bodySmall,
            color = R1Colors.TextSubtle,
        )
    }
}

/**
 * Yksi ryhmäkaavio: samassa yksikössä olevat mittarit omassa kaaviossa.
 *
 * Jokainen ryhmä saa oman pystyscale, koska yksiköt eivät ole verrattavissa
 * keskenään.
 *
 * @param group piirrettävä ryhmä
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun TrendGroupChart(group: TrendGroup) {
    Column(modifier = Modifier.fillMaxWidth()) {
        Text(
            group.heading(),
            style = MaterialTheme.typography.labelLarge,
            color = R1Colors.TextSecondary,
        )

        Spacer(modifier = Modifier.height(4.dp))

        FlowRow(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
            verticalArrangement = Arrangement.spacedBy(2.dp),
        ) {
            group.series.forEachIndexed { index, series ->
                LegendItem(
                    label = series.label(),
                    color = trendColor(TrendGroups.colorFor(index)),
                )
            }
        }

        Spacer(modifier = Modifier.height(6.dp))

        TrendCanvas(group = group)

        Spacer(modifier = Modifier.height(4.dp))

        Text(
            TrendChartCopy.groupLegend(group),
            style = MaterialTheme.typography.labelSmall,
            color = R1Colors.TextSubtle,
        )
    }
}

/**
 * Selkätekstin väritetty merkki.
 *
 * @param label mittarin nimi
 * @param color viivan väri
 */
@Composable
private fun LegendItem(label: String, color: Color) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Box(
            modifier = Modifier
                .size(8.dp)
                .clip(CircleShape)
                .background(color),
        )
        Spacer(modifier = Modifier.size(5.dp))
        Text(
            label,
            style = MaterialTheme.typography.labelSmall,
            color = R1Colors.TextSecondary,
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
 * Kaavion piirto.
 *
 * @param group piirrettävä ryhmä
 */
@Composable
private fun TrendCanvas(group: TrendGroup) {
    val textMeasurer = rememberTextMeasurer()
    val axisStyle = MaterialTheme.typography.labelSmall.copy(color = R1Colors.TextSubtle)
    val timeStyle = MaterialTheme.typography.labelSmall.copy(color = R1Colors.TextSubtle)
    val gridColor = R1Colors.Border

    val points = group.allPoints()
    val scale = TrendScale.of(points.map { it.value })
    val timeStart = points.first().tMillis.toDouble()
    val timeEnd = points.last().tMillis.toDouble()
    val timeSpan = (timeEnd - timeStart).takeIf { it > 0.0 } ?: 1.0

    Canvas(
        modifier = Modifier
            .fillMaxWidth()
            .height(200.dp)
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
                color = gridColor,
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

        group.series.forEachIndexed { index, series ->
            drawSeries(
                series = series,
                color = trendColor(TrendGroups.colorFor(index)),
                scale = scale,
                timeStart = timeStart,
                timeSpan = timeSpan,
                plotLeft = plotLeft,
                plotRight = plotRight,
                plotTop = plotTop,
                plotBottom = plotBottom,
            )
        }

        // Aikaleimat: aloitusaika vasemmalla, lopputaika oikealla.
        val startText = TrendChartCopy.formatClock(points.first().tMillis)
        val startLayout = textMeasurer.measure(startText, timeStyle)
        drawText(
            textLayoutResult = startLayout,
            topLeft = Offset(plotLeft, plotBottom + 2.dp.toPx()),
        )
        val endText = TrendChartCopy.formatClock(points.last().tMillis)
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

/**
 * Piirtää sarjan: viiva ja pisteet.
 *
 * @param series piirrettävä sarja
 * @param color viivan väri
 * @param scale pysty-akselin asteikko
 * @param timeStart ensimmäisen pisteen ajankohta
 * @param timeSpan aikaikkunan pituus millisekunteina
 * @param plotLeft piirtoalueen vasen reuna
 * @param plotRight piirtoalueen oikea reuna
 * @param plotTop piirtoalueen yläreuna
 * @param plotBottom piirtoalueen alareuna
 */
private fun DrawScope.drawSeries(
    series: TrendSeries,
    color: Color,
    scale: TrendScale,
    timeStart: Double,
    timeSpan: Double,
    plotLeft: Float,
    plotRight: Float,
    plotTop: Float,
    plotBottom: Float,
) {
    val points = series.points
    if (points.isEmpty()) return

    val plotWidth = plotRight - plotLeft
    val plotHeight = plotBottom - plotTop

    fun xOf(time: Long): Float = if (points.size == 1) {
        plotLeft + plotWidth / 2f
    } else {
        plotLeft + plotWidth * ((time - timeStart) / timeSpan).toFloat()
    }

    fun yOf(value: Double): Float =
        plotBottom - plotHeight * ((value - scale.min) / scale.span).toFloat()

    val path = Path()
    points.forEachIndexed { index, point ->
        val x = xOf(point.tMillis)
        val y = yOf(point.value)
        if (index == 0) path.moveTo(x, y) else path.lineTo(x, y)
    }
    drawPath(path, color = color, style = Stroke(width = 3f))

    points.forEach { point ->
        drawCircle(color = color, radius = 3.5f, center = Offset(xOf(point.tMillis), yOf(point.value)))
    }
}

/** Muuntaa heksavärin Compose-väriksi. */
private fun trendColor(hex: String): Color = Color(AndroidColor.parseColor(hex))
