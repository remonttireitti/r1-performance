package fi.remonttireitti.r1.legacy

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.util.AttributeSet
import android.view.View
import fi.remonttireitti.r1.measurement.TrendChartCopy
import fi.remonttireitti.r1.measurement.TrendGroup
import fi.remonttireitti.r1.measurement.TrendGroups
import fi.remonttireitti.r1.measurement.TrendScale
import fi.remonttireitti.r1.measurement.TrendSeries

/**
 * Mittauksen trendikaavio (vanha Android, ei AndroidX:ää).
 *
 * Näkymä on sama kuin bc-smartappin verkko-UI:ssa ja modernissa
 * sovelluksessa: mittarit on jaettu ryhmiin, joissa on sama yksikkö, ja
 * jokainen ryhmä piirtyy omana kaaviovirranaan. Kaaviossa on neljä
 * vaakaviivaa arvoineen vasemmalla, aikaleimat alhaalla ja väritetyt viivat.
 */
class TrendChartView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null,
    defStyleAttr: Int = 0,
) : View(context, attrs, defStyleAttr) {

    private var group: TrendGroup? = null

    private val backgroundPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
        color = color(R.color.r1_surface_alt)
    }

    private val gridPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = 1f
        color = color(R.color.r1_border)
    }

    private val linePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = 4f
        strokeJoin = Paint.Join.ROUND
        strokeCap = Paint.Cap.ROUND
    }

    private val pointPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
    }

    private val textPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
        color = color(R.color.r1_text_subtle)
        textSize = 11f * resources.displayMetrics.scaledDensity
    }

    /**
     * Asettaa piirrettävän ryhmän.
     *
     * @param group ryhmä, jonka mittarit piirtyvät (null = ei mitään)
     */
    fun setGroup(group: TrendGroup?) {
        this.group = group
        invalidate()
    }

    @Suppress("DEPRECATION")
    private fun color(id: Int): Int = resources.getColor(id)

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)

        val density = resources.displayMetrics.density
        val padding = 8f * density
        val labelWidth = 52f * density
        val bottomHeight = 18f * density
        val plotLeft = padding + labelWidth
        val plotRight = width - padding
        val plotTop = padding
        val plotBottom = height - padding - bottomHeight

        canvas.drawRect(0f, 0f, width.toFloat(), height.toFloat(), backgroundPaint)

        val group = this.group
        val points = group?.allPoints().orEmpty()
        if (group == null || points.isEmpty()) {
            canvas.drawText(
                TrendChartCopy.EMPTY,
                padding,
                height / 2f,
                textPaint,
            )
            return
        }

        val scale = TrendScale.of(points.map { it.value })
        val timeStart = points.first().tMillis.toDouble()
        val timeEnd = points.last().tMillis.toDouble()
        val timeSpan = (timeEnd - timeStart).takeIf { it > 0.0 } ?: 1.0

        // Neljä vaakaviivaa ja niiden arvot vasemmalla (ylhäältä alas).
        for (index in 0..TrendScale.GRIDLINES) {
            val y = plotTop + (plotBottom - plotTop) * index / TrendScale.GRIDLINES
            canvas.drawLine(plotLeft, y, plotRight, y, gridPaint)
            val text = TrendChartCopy.formatAxisValue(scale.gridValue(index))
            canvas.drawText(
                text,
                plotLeft - 6f * density - textPaint.measureText(text),
                y + textPaint.textSize * 0.35f,
                textPaint,
            )
        }

        group.series.forEachIndexed { index, series ->
            drawSeries(
                canvas = canvas,
                series = series,
                color = Color.parseColor(TrendGroups.colorFor(index)),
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
        canvas.drawText(startText, plotLeft, height - padding * 0.4f, textPaint)
        val endText = TrendChartCopy.formatClock(points.last().tMillis)
        canvas.drawText(
            endText,
            plotRight - textPaint.measureText(endText),
            height - padding * 0.4f,
            textPaint,
        )
    }

    /**
     * Piirtää sarjan: viiva ja pisteet.
     *
     * @param canvas piirtoalusta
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
    private fun drawSeries(
        canvas: Canvas,
        series: fi.remonttireitti.r1.measurement.TrendSeries,
        color: Int,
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

        linePaint.color = color
        pointPaint.color = color

        val path = Path()
        points.forEachIndexed { index, point ->
            val x = xOf(point.tMillis)
            val y = yOf(point.value)
            if (index == 0) path.moveTo(x, y) else path.lineTo(x, y)
        }
        canvas.drawPath(path, linePaint)

        points.forEach { point ->
            canvas.drawCircle(xOf(point.tMillis), yOf(point.value), 4f * resources.displayMetrics.density, pointPaint)
        }
    }
}
