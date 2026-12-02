package fi.remonttireitti.r1.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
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
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import fi.remonttireitti.r1.measurement.HistoryPoint
import fi.remonttireitti.r1.measurement.TrendChartCopy
import fi.remonttireitti.r1.measurement.TrendCombined
import fi.remonttireitti.r1.measurement.TrendCombinedSeries
import fi.remonttireitti.r1.ui.theme.R1Colors
import android.graphics.Color as AndroidColor

/**
 * Mittauksen trendikaavio: kaikki mittarit samassa kaaviossa.
 *
 * Näkymä on kopio bc-smartappin verkko-UI:n yhdistetystä trendikaaviosta:
 * jokainen mittari on oma viiva omalla värillään, mittarit skaalautuvat
 * omilleen ja yläreunassa on mittaripalkit, joissa näkyy viimeisin arvo.
 * Mittaripalkkia painamalla vain valittu mittari korostuu.
 *
 * @param history mittauksen historia (vanhin ensin)
 */
@Composable
fun TrendCombinedChartCard(
    history: List<HistoryPoint>,
    allowedKeys: Set<String>? = null,
) {
    PanelCard(title = TrendChartCopy.TITLE) {
        WebHintText(
            TrendChartCopy.SUBTITLE_COMBINED,
            style = MaterialTheme.typography.bodySmall,
            color = R1Colors.TextMuted,
        )

        Spacer(modifier = Modifier.height(10.dp))

        val series = remember(history, allowedKeys) {
            val all = TrendCombined.build(history)
            if (allowedKeys == null) all else all.filter { it.key in allowedKeys }
        }

        if (series.isEmpty()) {
            EmptyCombinedChart(TrendChartCopy.EMPTY)
            return@PanelCard
        }

        var focus by remember { mutableStateOf<String?>(null) }

        TrendMetricChips(
            series = series,
            focus = focus,
            onSelect = { key -> focus = if (focus == key) null else key },
        )

        Spacer(modifier = Modifier.height(8.dp))

        TrendCombinedCanvas(series = series, focus = focus)

        Spacer(modifier = Modifier.height(6.dp))

        val sampleCount = series.sumOf { item -> item.points.size }
        Text(
            TrendChartCopy.summaryCombined(sampleCount, series.size),
            style = MaterialTheme.typography.labelSmall,
            color = R1Colors.TextSecondary,
        )

        Spacer(modifier = Modifier.height(4.dp))

        WebHintText(
            TrendChartCopy.EXPLANATION_COMBINED,
            style = MaterialTheme.typography.bodySmall,
            color = R1Colors.TextSubtle,
        )
    }
}

/**
 * Mittaripalkit: viimeisin arvo, yksikkö ja mittarin nimi.
 *
 * @param series kaavion mittarit
 * @param focus valittu mittarin avain
 * @param onSelect valinnan vaihto
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun TrendMetricChips(
    series: List<TrendCombinedSeries>,
    focus: String?,
    onSelect: (String) -> Unit,
) {
    FlowRow(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(14.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        series.forEach { item ->
            val color = trendColor(item.color)
            val selected = focus == item.key
            Column(
                modifier = Modifier
                    .clickable { onSelect(item.key) }
                    .padding(vertical = 2.dp),
                horizontalAlignment = Alignment.Start,
            ) {
                Box(
                    modifier = Modifier
                        .border(1.dp, color, RoundedCornerShape(4.dp))
                        .background(if (selected) color else R1Colors.BgSurface, RoundedCornerShape(4.dp))
                        .padding(horizontal = 7.dp, vertical = 2.dp),
                ) {
                    Text(
                        TrendCombined.valueText(item.last),
                        color = if (selected) Color.White else color,
                        fontSize = 15.sp,
                        fontWeight = FontWeight.Bold,
                    )
                }
                Spacer(modifier = Modifier.size(2.dp))
                Text(item.unit, fontSize = 10.sp, color = color)
                Text(item.label, fontSize = 11.sp, fontWeight = FontWeight.SemiBold, color = color)
            }
        }
    }
}

/**
 * Kaavion piirto: kaikki mittarit omilla skaaloillaan.
 *
 * @param series kaavion mittarit
 * @param focus valittu mittarin avain
 */
@Composable
private fun TrendCombinedCanvas(series: List<TrendCombinedSeries>, focus: String?) {
    val textMeasurer = rememberTextMeasurer()

    val times = series.flatMap { item -> item.points.map { it.tMillis } }
    val timeStart = times.minOrNull() ?: 0L
    val timeEnd = times.maxOrNull() ?: 1L
    val timeSpan = (timeEnd - timeStart).coerceAtLeast(1L)

    val axisStyle = MaterialTheme.typography.labelSmall
    val nameStyle = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold)
    val timeStyle = MaterialTheme.typography.labelSmall.copy(color = R1Colors.TextSubtle)
    val gridColor = R1Colors.Border

    Canvas(
        modifier = Modifier
            .fillMaxWidth()
            .height(240.dp)
            .clip(RoundedCornerShape(10.dp))
            .background(R1Colors.BgMuted),
    ) {
        val plotLeft = 44.dp.toPx()
        val plotRight = size.width - 44.dp.toPx()
        val plotTop = 16.dp.toPx()
        val plotBottom = size.height - 26.dp.toPx()
        val plotHeight = plotBottom - plotTop
        val plotWidth = plotRight - plotLeft

        // Vasen akseli on valittu mittari tai ensimmäinen, oikea viimeinen.
        val leftAxis = focus?.let { key -> series.firstOrNull { it.key == key } } ?: series.firstOrNull()
        val rightAxis = if (series.size > 1) {
            val last = series.last()
            if (leftAxis != null && last.key == leftAxis.key) series[series.size - 2] else last
        } else {
            null
        }

        fun xOf(time: Long): Float {
            if (timeSpan == 1L) return plotLeft + plotWidth / 2f
            return plotLeft + plotWidth * ((time - timeStart).toFloat() / timeSpan.toFloat())
        }

        // Vaakaviivat.
        for (level in 0..3) {
            val y = plotTop + plotHeight * level / 3f
            drawLine(
                color = gridColor,
                start = Offset(plotLeft, y),
                end = Offset(plotRight, y),
                strokeWidth = 1f,
            )
        }

        // Akselilukemat: vasemmella oman mittarin värissä, oikealla omansa.
        leftAxis?.let { item ->
            val scale = TrendCombined.scale(item.points.map { it.value })
            val style = axisStyle.copy(color = trendColor(item.color))
            for (level in 0..3) {
                val y = plotTop + plotHeight * level / 3f
                val layout = textMeasurer.measure(TrendCombined.valueText(scale.gridValue(level)), style)
                drawText(
                    textLayoutResult = layout,
                    topLeft = Offset(
                        x = (plotLeft - 6.dp.toPx() - layout.size.width).coerceAtLeast(0f),
                        y = y - layout.size.height / 2f,
                    ),
                )
            }
        }

        rightAxis?.let { item ->
            val scale = TrendCombined.scale(item.points.map { it.value })
            val style = axisStyle.copy(color = trendColor(item.color))
            for (level in 0..3) {
                val y = plotTop + plotHeight * level / 3f
                val layout = textMeasurer.measure(TrendCombined.valueText(scale.gridValue(level)), style)
                drawText(
                    textLayoutResult = layout,
                    topLeft = Offset(
                        x = (plotRight + 6.dp.toPx()).coerceAtMost(size.width - layout.size.width),
                        y = y - layout.size.height / 2f,
                    ),
                )
            }
        }

        // Akselien nimet yläreunassa.
        leftAxis?.let { item ->
            val layout = textMeasurer.measure(item.label, nameStyle.copy(color = trendColor(item.color)))
            drawText(
                textLayoutResult = layout,
                topLeft = Offset(
                    x = (plotLeft - 6.dp.toPx() - layout.size.width).coerceAtLeast(0f),
                    y = plotTop - 14.dp.toPx(),
                ),
            )
        }
        rightAxis?.let { item ->
            val layout = textMeasurer.measure(item.label, nameStyle.copy(color = trendColor(item.color)))
            drawText(
                textLayoutResult = layout,
                topLeft = Offset(
                    x = (plotRight + 6.dp.toPx()).coerceAtMost(size.width - layout.size.width),
                    y = plotTop - 14.dp.toPx(),
                ),
            )
        }

        // Mittariviivat.
        series.forEach { item ->
            val dimmed = focus != null && focus != item.key
            val color = trendColor(item.color).copy(alpha = if (dimmed) 0.16f else 1f)
            val scale = TrendCombined.scale(item.points.map { it.value })

            fun yOf(value: Double): Float =
                plotBottom - plotHeight * ((value - scale.min) / scale.span).toFloat()

            TrendCombined.segments(item.points).forEach { line ->
                if (line.size == 1) {
                    val point = line.first()
                    drawCircle(
                        color = color,
                        radius = 2f,
                        center = Offset(xOf(point.tMillis), yOf(point.value)),
                    )
                } else {
                    val path = Path()
                    line.forEachIndexed { index, point ->
                        val x = xOf(point.tMillis)
                        val y = yOf(point.value)
                        if (index == 0) path.moveTo(x, y) else path.lineTo(x, y)
                    }
                    drawPath(
                        path = path,
                        color = color,
                        style = Stroke(
                            width = 1.8f,
                            cap = StrokeCap.Round,
                            join = StrokeJoin.Round,
                        ),
                    )
                }
            }

            if (item.points.size <= 400) {
                item.points.forEach { point ->
                    drawCircle(
                        color = color,
                        radius = 2f,
                        center = Offset(xOf(point.tMillis), yOf(point.value)),
                    )
                }
            }
        }

        // Aikaleimat alla.
        TrendCombined.ticks(timeStart, timeEnd).forEach { tick ->
            val layout = textMeasurer.measure(TrendCombined.tickLabel(tick, timeSpan), timeStyle)
            val x = xOf(tick)
            val y = plotBottom + 3.dp.toPx()
            rotate(degrees = -40f, pivot = Offset(x, y)) {
                drawText(textLayoutResult = layout, topLeft = Offset(x, y))
            }
        }
    }
}

/** Tyhjä kaavion alue selitteineen. */
@Composable
private fun EmptyCombinedChart(message: String) {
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

/** Muuntaa heksavärin Compose-väriksi. */
private fun trendColor(hex: String): Color = Color(AndroidColor.parseColor(hex))
