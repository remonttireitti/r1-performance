package fi.remonttireitti.r1.legacy

import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Path
import android.util.AttributeSet
import android.view.View
import fi.remonttireitti.r1.measurement.HistoryPoint
import fi.remonttireitti.r1.measurement.TrendMetric
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * Mittauksen trendikaavio (vanha Android, ei AndroidX:ää).
 *
 * Piirtää mittauksen historian Canvasille: viiva, pisteet, vaakarajat sekä
 * arvojen ja ajan minimi-/maksimimerkinnät. Mittarin valitsee käyttäjä
 * painikkorivillä.
 */
class TrendChartView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null,
    defStyleAttr: Int = 0,
) : View(context, attrs, defStyleAttr) {

    private var points: List<HistoryPoint> = emptyList()
    private var metric: TrendMetric = TrendMetric.CoolingCapacity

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

    private val secondaryLinePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = 4f
        strokeJoin = Paint.Join.ROUND
        strokeCap = Paint.Cap.ROUND
        color = color(R.color.r1_accent)
    }

    private val secondaryPointPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
        color = color(R.color.r1_accent)
    }

    private val textPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
        color = color(R.color.r1_text_subtle)
        textSize = 11f * resources.displayMetrics.scaledDensity
    }

    private val timeFormat = SimpleDateFormat("HH:mm:ss", Locale.US)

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

        val padding = 8f * resources.displayMetrics.density
        val left = padding
        val right = width - padding
        val top = padding
        val bottom = height - padding - textPaint.textSize * 1.6f

        canvas.drawRect(0f, 0f, width.toFloat(), height.toFloat(), backgroundPaint)

        if (points.isEmpty()) {
            canvas.drawText(
                "Ei vielä mittauspisteitä - aloita mittaus",
                left,
                (height / 2f),
                textPaint,
            )
            return
        }

        val primary = points.mapNotNull { point ->
            metric.primary(point)?.let { point.tMillis to it }
        }
        val secondary = points.mapNotNull { point ->
            metric.secondary(point)?.let { point.tMillis to it }
        }
        if (primary.isEmpty()) {
            canvas.drawText("Ei mittauspisteitä valitulle mittarille", left, height / 2f, textPaint)
            return
        }

        val values = primary.map { it.second } + secondary.map { it.second }
        val minValue = values.min()
        val maxValue = values.max()
        val valueSpan = (maxValue - minValue).takeIf { it > 0.000001 } ?: 1.0

        val timeStart = primary.first().first.toDouble()
        val timeEnd = primary.last().first.toDouble()
        val timeSpan = (timeEnd - timeStart).takeIf { it > 0.0 } ?: 1.0

        // Vaakarajat.
        for (line in 1..3) {
            val y = top + (bottom - top) * line / 4f
            canvas.drawLine(left, y, right, y, gridPaint)
        }

        drawSeries(canvas, primary, minValue, valueSpan, timeStart, timeSpan, left, right, top, bottom, linePaint, pointPaint)
        if (secondary.isNotEmpty()) {
            drawSeries(
                canvas, secondary, minValue, valueSpan, timeStart, timeSpan,
                left, right, top, bottom, secondaryLinePaint, secondaryPointPaint,
            )
        }

        // Min/max ja aikaväli.
        canvas.drawText(
            "max ${format(maxValue)} ${metric.unit}".trim(),
            left,
            height - padding - textPaint.textSize * 0.4f,
            textPaint,
        )
        canvas.drawText(
            "min ${format(minValue)} ${metric.unit}".trim(),
            left,
            height - padding,
            textPaint,
        )
        canvas.drawText(
            timeFormat.format(Date(timeStart.toLong())),
            right - textPaint.measureText(timeFormat.format(Date(timeStart.toLong()))),
            height - padding,
            textPaint,
        )
        val endText = timeFormat.format(Date(timeEnd.toLong()))
        canvas.drawText(endText, right - textPaint.measureText(endText), height - padding - textPaint.textSize * 1.4f, textPaint)
    }

    /** Piirtää yhden sarjan: viiva ja pisteet. */
    private fun drawSeries(
        canvas: Canvas,
        series: List<Pair<Long, Double>>,
        minValue: Double,
        valueSpan: Double,
        timeStart: Double,
        timeSpan: Double,
        left: Float,
        right: Float,
        top: Float,
        bottom: Float,
        line: Paint,
        dot: Paint,
    ) {
        val path = Path()
        series.forEachIndexed { index, (time, value) ->
            val x = left + (right - left) * ((time - timeStart) / timeSpan).toFloat()
            val y = bottom - (bottom - top) * ((value - minValue) / valueSpan).toFloat()
            if (index == 0) path.moveTo(x, y) else path.lineTo(x, y)
        }
        canvas.drawPath(path, line)

        series.forEach { (time, value) ->
            val x = left + (right - left) * ((time - timeStart) / timeSpan).toFloat()
            val y = bottom - (bottom - top) * ((value - minValue) / valueSpan).toFloat()
            canvas.drawCircle(x, y, 4f * resources.displayMetrics.density, dot)
        }
    }

    /** Muotoilee luvun suomalaisella desimaalipilkulla. */
    private fun format(value: Double): String =
        String.format(Locale.US, "%.2f", value)
}
