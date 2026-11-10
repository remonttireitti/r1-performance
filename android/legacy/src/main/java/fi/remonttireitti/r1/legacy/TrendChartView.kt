package fi.remonttireitti.r1.legacy

import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Path
import android.util.AttributeSet
import android.view.View
import fi.remonttireitti.r1.measurement.HistoryPoint
import fi.remonttireitti.r1.measurement.TrendChartCopy
import fi.remonttireitti.r1.measurement.TrendMetric
import fi.remonttireitti.r1.measurement.TrendScale

/**
 * Mittauksen trendikaavio (vanha Android, ei AndroidX:ää).
 *
 * Näkymä on sama kuin bc-smartappin verkko-UI:ssa ja modernissa
 * sovelluksessa: neljä vaakaviivaa arvoineen vasemmalla, aikaleimat
 * alhaalla ja selkäteksti mittarista.
 */
class TrendChartView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null,
    defStyleAttr: Int = 0,
) : View(context, attrs, defStyleAttr) {

    private var points: List<HistoryPoint> = emptyList()
    private var metric: TrendMetric = TrendMetric.TSuctionC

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
        color = color(R.color.r1_primary)
    }

    private val pointPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
        color = color(R.color.r1_primary)
    }

    private val textPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
        color = color(R.color.r1_text_subtle)
        textSize = 11f * resources.displayMetrics.scaledDensity
    }

    /**
     * Asettaa piirrettävät pisteet ja mittarin.
     *
     * @param points mittauksen historia (vanhin ensin)
     * @param metric näytettävä mittari
     */
    fun setPoints(points: List<HistoryPoint>, metric: TrendMetric) {
        val changed = this.points != points || this.metric != metric
        this.points = points
        this.metric = metric
        if (changed) invalidate()
    }

    /** Asettaa näytettävän mittarin. */
    fun setMetric(metric: TrendMetric) {
        this.metric = metric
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

        if (points.isEmpty()) {
            canvas.drawText(
                TrendChartCopy.EMPTY,
                padding,
                height / 2f,
                textPaint,
            )
            return
        }

        val series = points.mapNotNull { point ->
            metric.value(point)?.let { point.tMillis to it }
        }
        if (series.isEmpty()) {
            canvas.drawText(TrendChartCopy.EMPTY_FOR_METRIC, padding, height / 2f, textPaint)
            return
        }

        val scale = TrendScale.of(series.map { it.second })
        val timeStart = series.first().first.toDouble()
        val timeEnd = series.last().first.toDouble()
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

        drawSeries(
            canvas = canvas,
            series = series,
            scale = scale,
            timeStart = timeStart,
            timeSpan = timeSpan,
            plotLeft = plotLeft,
            plotRight = plotRight,
            plotTop = plotTop,
            plotBottom = plotBottom,
        )

        // Aikaleimat: aloitusaika vasemmalla, lopputaika oikealla.
        val startText = TrendChartCopy.formatClock(series.first().first)
        canvas.drawText(startText, plotLeft, height - padding * 0.4f, textPaint)
        val endText = TrendChartCopy.formatClock(series.last().first)
        canvas.drawText(
            endText,
            plotRight - textPaint.measureText(endText),
            height - padding * 0.4f,
            textPaint,
        )
    }

    /** Piirtää sarjan: viiva ja pisteet. */
    private fun drawSeries(
        canvas: Canvas,
        series: List<Pair<Long, Double>>,
        scale: TrendScale,
        timeStart: Double,
        timeSpan: Double,
        plotLeft: Float,
        plotRight: Float,
        plotTop: Float,
        plotBottom: Float,
    ) {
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
        canvas.drawPath(path, linePaint)

        series.forEach { (time, value) ->
            val x = if (series.size == 1) {
                plotLeft + plotWidth / 2f
            } else {
                plotLeft + plotWidth * ((time - timeStart) / timeSpan).toFloat()
            }
            val y = plotBottom - plotHeight * ((value - scale.min) / scale.span).toFloat()
            canvas.drawCircle(x, y, 4f * resources.displayMetrics.density, pointPaint)
        }
    }
}
